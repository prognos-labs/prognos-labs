package xyz.prognoslabs.app.ui

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.cleanRecognizedText
import xyz.prognoslabs.app.data.trimVoicedPcm
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.data.voiceLanguageForLocale
import xyz.prognoslabs.app.data.voiceLanguageSupported
import xyz.prognoslabs.app.data.speechCodeFor
import xyz.prognoslabs.app.voice.VoiceGate
import xyz.prognoslabs.app.voice.SpeechModelManager
import xyz.prognoslabs.app.voice.SpeechNative
import xyz.prognoslabs.app.voice.OnDeviceRecognizer

/**
 * Result of one recognition pass: the text, plus the language the
 * recognizer reported for that turn, if any. Null when the recognizer
 * did not report a language, and the caller falls back to the set
 * language in Settings.
 */
data class AsrTranscript(
    val text: String,
    val detectedLanguage: VoiceLanguage? = null,
    /** The server ran a second upstream call for this turn (its
     * "retried" or "retry" flag). The caller uses this to avoid
     * paying for another retry on top of the server's. */
    val serverRetried: Boolean = false,
    /** The server marked this transcript clean: non-empty text, a
     * known language, and no retry ran. A hint only; the parser
     * still decides what the words mean. */
    val serverClean: Boolean = false,
    /** The audio went up as Ogg Opus instead of WAV. */
    val usedOpus: Boolean = false
)

/**
 * Optional cloud speech provider for languages where the bundled
 * on-device model has low accuracy (e.g. Igbo, Yoruba, Hausa,
 * Filipino).
 */
interface AsrProvider {
    /**
     * Transcribes captured audio. [languageCode] is a hint for the
     * recognizer: blank means detect the spoken language, a code
     * pins it. Igbo is never transcribed: the provider returns null
     * and the caller falls back to on-device English.
     * [speculative] marks a call started before the turn ended;
     * its result is used only when no more speech arrives.
     * [forceWav] sends WAV even when Opus encoding is available.
     */
    suspend fun transcribe(
        pcm: ShortArray,
        sampleRate: Int,
        languageCode: String,
        speculative: Boolean = false,
        forceWav: Boolean = false
    ): AsrTranscript?

    /**
     * Warms the network connection so the first transcription does
     * not pay DNS, TCP, and TLS inside the measured wait. Fire and
     * forget: it must never block the caller or surface an error.
     */
    fun prewarm() {}
}

class VoiceEngine(
    private val context: Context,
    private val cloudAsr: AsrProvider? = null
) {
    sealed class Event {
        data class Level(val rmsNorm: Float) : Event()
        data class Partial(val text: String) : Event()
        data class Final(
            val text: String,
            val candidates: List<String> = listOf(text),
            val pcm: ShortArray = shortArrayOf(),
            val detectedLanguage: VoiceLanguage? = null,
            /**
             * The language each candidate was transcribed in, in
             * the same order as [candidates]. Empty means every
             * candidate is in the detected language (or the one set
             * in Settings): the old single-language path. v1.1.28
             * fills it when the cloud retry ran, so the parser can
             * score the auto-detected transcript in its language
             * and the forced retry in the Settings language.
             */
            val candidateLanguages: List<VoiceLanguage> = listOf(),
            /**
             * v1.1.52: the server flags from the first transcript,
             * so the caller can decide the one parse-first retry:
             * the server already retried, the server marked the
             * transcript clean, or the audio went up as Opus and a
             * weak parse may retry once as WAV.
             */
            val serverRetried: Boolean = false,
            val serverClean: Boolean = false,
            val usedOpus: Boolean = false,
            /** v1.1.52: this transcript came from the speculative
             * call fired during capture, not a call after it. */
            val speculativeUsed: Boolean = false,
            /**
             * v1.1.52: per-turn timing marks (uptime millis) for
             * the coarse VOICE_TIMING analytics buckets: when
             * capture stopped, and when transcription started and
             * ended. 0 when unknown. Never carries transcript text.
             */
            val captureStopAtMs: Long = 0L,
            val transcribeStartAtMs: Long = 0L,
            val transcribeEndAtMs: Long = 0L
        ) : Event()
        data class Error(val message: String, val silent: Boolean = false) : Event()
        object Unavailable : Event()

        /** Capture ended and transcription started. The caller
         * re-arms its watchdog for the transcription phase, so a
         * slow transcription is not cut off by the capture timer. */
        object Transcribing : Event()
    }

    companion object {
        val RECOGNITION_LOCALE: Locale = Locale.US
        const val CLOUD_MAX_SECONDS = 15

        /** A captured clip shorter than this is a fragment, not a
         * word: keep listening instead of transcribing it. */
        const val MIN_CAPTURE_SECONDS = 0.8

        /**
         * v1.1.52: the silence that stops capture is adaptive and
         * lives in VoiceGate (400 ms short answers, 450 ms short
         * turns, 700 ms mid turns, 1000 ms long turns, judged on
         * the speech span). The capture loop passes the gate's
         * threshold for the speech heard so far; this helper keeps
         * the long-turn value as its default only.
         */
        fun shouldStopCapture(
            speechHeard: Boolean,
            silenceMs: Long,
            silenceToStopMs: Long = VoiceGate.LONG_TURN_SILENCE_MS
        ): Boolean = speechHeard && silenceMs >= silenceToStopMs

        fun isStaleCaptureSession(session: Int, currentSession: Int): Boolean =
            session != currentSession

        /**
         * v1.1.52: speculative start. On a long turn (speech span
         * at least 2.5 s), once the silence reaches 600 ms the
         * audio so far goes to the cloud while capture keeps
         * listening for the adaptive endpoint (700 or 1000 ms on
         * these spans). One speculative call per turn at most.
         * Pure, so unit tests can pin the decision.
         */
        const val SPECULATIVE_MIN_SPAN_MS = 2500L
        const val SPECULATIVE_SILENCE_MS = 600L

        fun shouldFireSpeculative(
            speechHeard: Boolean,
            speechSpanMs: Long,
            silenceMs: Long,
            alreadyFired: Boolean
        ): Boolean =
            speechHeard && !alreadyFired &&
                speechSpanMs >= SPECULATIVE_MIN_SPAN_MS &&
                silenceMs >= SPECULATIVE_SILENCE_MS

        /**
         * A speculative result stays usable only when no speech
         * frame arrived after it fired: any later speech moves the
         * gate's last-speech mark past the mark at fire time, and
         * the speculative transcript no longer covers the turn.
         * Pure.
         */
        fun speculativeStillValid(firedLastSpeechMs: Long, currentLastSpeechMs: Long): Boolean =
            firedLastSpeechMs >= 0L && firedLastSpeechMs == currentLastSpeechMs

        /**
         * v1.1.52: coarse timing buckets for the VOICE_TIMING
         * analytics event. Buckets only, never raw timings tied
         * to a transcript, and never transcript text. Pure.
         */
        fun timingBucketMs(ms: Long): String = when {
            ms < 0L -> "na"
            ms < 500L -> "lt500"
            ms < 1000L -> "500_1000"
            ms < 1500L -> "1000_1500"
            ms < 2000L -> "1500_2000"
            ms < 3000L -> "2000_3000"
            ms < 5000L -> "3000_5000"
            else -> "gt5000"
        }
    }

    @Volatile
    private var overrideLanguage: VoiceLanguage? = null

    fun setLanguageOverride(language: VoiceLanguage?) {
        overrideLanguage = language
    }

    fun recognitionLocale(): Locale {
        overrideLanguage?.let { return Locale(it.code) }
        val device = Locale.getDefault()
        return if (voiceLanguageSupported(device)) device else RECOGNITION_LOCALE
    }

    fun voiceLanguage(): VoiceLanguage =
        overrideLanguage ?: voiceLanguageForLocale(recognitionLocale())

    fun deviceLanguageSupported(): Boolean =
        overrideLanguage != null || voiceLanguageSupported(Locale.getDefault())

    sealed class VoiceSample {
        data class Captured(val pcm: ShortArray, val sampleRate: Int) : VoiceSample()
        object Unavailable : VoiceSample()
        object NoAudio : VoiceSample()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sampleRate = 16_000
    private var captureExecutor: ExecutorService? = null
    private var audioRecord: AudioRecord? = null
    private val capturing = AtomicBoolean(false)
    private val captureDone = AtomicBoolean(true)
    private val capturedBytes = ByteArrayOutputStream()
    private val captureLock = Any()
    private var audioOk = false
    private var captureListener: ((VoiceSample) -> Unit)? = null
    private var captureListenerSession = -1

    @Volatile
    private var captureSession = 0
    private var onEvent: ((Event) -> Unit)? = null
    private var listening = false

    /**
     * v1.1.52: the speculative transcription for the capture in
     * flight, fired by the capture loop on a long turn's pause.
     * [speculativeFiredLastSpeechMs] is the gate's last-speech
     * mark when it fired; [captureEndLastSpeechMs] is the mark
     * when capture ended. The result is used only when the two
     * marks match (no speech arrived after the speculative call).
     * Reset at every capture start.
     */
    @Volatile
    private var speculativeDeferred: Deferred<AsrTranscript?>? = null

    @Volatile
    private var speculativeFiredLastSpeechMs = -1L

    @Volatile
    private var speculativeFiredAtMs = 0L

    @Volatile
    private var captureEndLastSpeechMs = -1L

    @Volatile
    private var captureStopAtMs = 0L

    private val speechModel = SpeechModelManager(
        context.filesDir,
        bundledModel = { context.assets.open(SpeechModelManager.MODEL_FILE_NAME) }
    )
    private var onDeviceRecognizer: OnDeviceRecognizer? = null
    private val speechScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        if (SpeechNative.isAvailable) {
            speechScope.launch { speechModel.ensureModel() }
        }
    }

    fun isAvailable(): Boolean =
        (cloudAsr != null && voiceLanguage() != VoiceLanguage.IGBO) ||
            speechModel.isModelReady() ||
            speechModel.hasBundledModel()

    /** v1.1.52: true while a listen is live (capture running,
     * before transcription). Tap-to-send checks this so a mic
     * tap after a silent miss restarts listening instead of
     * sending nothing. */
    fun isListening(): Boolean = listening

    fun startListening(onEvent: (Event) -> Unit, shortAnswer: Boolean = false) {
        this.onEvent = onEvent
        val lang = voiceLanguage()

        // Cloud transcriber runs first for every language except Igbo.
        if (lang != VoiceLanguage.IGBO && cloudAsr != null) {
            startCloudListening(lang, onEvent, shortAnswer)
            return
        }

        startOnDeviceListening(onEvent, shortAnswer = shortAnswer)
    }

    private fun startOnDeviceListening(onEvent: (Event) -> Unit, autoDetect: Boolean = false, shortAnswer: Boolean = false) {
        if (!SpeechNative.isAvailable) {
            onEvent(Event.Unavailable)
            return
        }
        if (speechModel.isModelReady()) {
            startRecognizerListening(onEvent, autoDetect, shortAnswer)
            return
        }
        speechScope.launch {
            val ready = speechModel.ensureModel()
            withContext(Dispatchers.Main) {
                if (ready) startRecognizerListening(onEvent, autoDetect, shortAnswer)
                else onEvent(Event.Unavailable)
            }
        }
    }

    private fun startCloudListening(lang: VoiceLanguage, onEvent: (Event) -> Unit, shortAnswer: Boolean = false) {
        stopListening()
        listening = true
        // Only Yoruba, Hausa, and Filipino send a language hint.
        val hintCode = when (lang) {
            VoiceLanguage.YORUBA, VoiceLanguage.HAUSA, VoiceLanguage.FILIPINO -> lang.code
            else -> ""
        }
        startVoiceCapture(maxSeconds = CLOUD_MAX_SECONDS, shortAnswer = shortAnswer, speculativeHint = hintCode) { sample ->
            listening = false
            when (sample) {
                is VoiceSample.Unavailable -> mainHandler.post { onEvent(Event.Unavailable) }
                is VoiceSample.NoAudio -> mainHandler.post {
                    // v1.1.40: the miss message answers in the spoken
                    // language instead of hardcoded English.
                    onEvent(Event.Error(vocabFor(lang).askAgain, silent = true))
                }
                is VoiceSample.Captured -> {
                    speechScope.launch {
                        // v1.1.35: send only the voice, not the
                        // silence around it. The capture is up to
                        // a second of pre-roll plus 1.2 seconds of
                        // silence after the words, and all of it
                        // was uploaded and transcribed before. A
                        // shorter upload is a faster answer.
                        val pcm = trimVoicedPcm(sample.pcm, sample.sampleRate)
                        // Transcription starts: the caller re-arms
                        // its watchdog for this phase.
                        mainHandler.post { onEvent(Event.Transcribing) }
                        // v1.1.52: a speculative call may already
                        // hold this turn's transcript, fired during
                        // capture on a long turn's pause. It counts
                        // only when no speech arrived after it
                        // fired; a discarded speculative result
                        // never reaches the parser. A blank
                        // speculative transcript falls through to
                        // the normal fresh call below.
                        var transcribeStartAtMs = SystemClock.uptimeMillis()
                        var usedSpeculative = false
                        val speculative = speculativeDeferred
                        var result: AsrTranscript? = null
                        if (speculative != null &&
                            speculativeStillValid(speculativeFiredLastSpeechMs, captureEndLastSpeechMs)
                        ) {
                            transcribeStartAtMs = speculativeFiredAtMs
                            result = runCatching { speculative.await() }.getOrNull()
                            usedSpeculative =
                                !result?.text?.let { cleanRecognizedText(it) }.isNullOrBlank()
                        }
                        if (!usedSpeculative) {
                            transcribeStartAtMs = SystemClock.uptimeMillis()
                            result = runCatching {
                                cloudAsr?.transcribe(
                                    pcm,
                                    sample.sampleRate,
                                    hintCode,
                                    speculative = false,
                                    forceWav = false
                                )
                            }.getOrNull()
                        }
                        val transcribeEndAtMs = SystemClock.uptimeMillis()
                        val cleaned = result?.text?.let { cleanRecognizedText(it) }
                        if (cleaned.isNullOrBlank()) {
                            // The cloud returned nothing for audio
                            // the user already spoke. Transcribe
                            // the SAME captured audio on-device
                            // before asking for a repeat: the
                            // words are in hand, and discarding
                            // them made the user say everything
                            // twice. Language auto-detects, since
                            // the cloud failure proves nothing
                            // about what was spoken.
                            val local = transcribeCapturedOnDevice(pcm)
                            withContext(Dispatchers.Main) {
                                if (!local.isNullOrBlank()) {
                                    onEvent(
                                        Event.Final(
                                            local,
                                            listOf(local),
                                            pcm,
                                            captureStopAtMs = captureStopAtMs,
                                            transcribeStartAtMs = transcribeStartAtMs,
                                            transcribeEndAtMs = SystemClock.uptimeMillis()
                                        )
                                    )
                                } else {
                                    // Nothing heard on either path.
                                    // Listen again on-device, keeping
                                    // the short-answer timing of this
                                    // turn.
                                    startOnDeviceListening(
                                        onEvent,
                                        autoDetect = true,
                                        shortAnswer = shortAnswer
                                    )
                                }
                            }
                        } else {
                            // v1.1.52: parse first. The old code ran
                            // a second cloud call here, forced to
                            // the Settings language, whenever the
                            // detected language differed, before
                            // the parser ever saw the first
                            // transcript. That stacked a full ASR
                            // round trip on every mismatch turn,
                            // even when the first transcript parsed
                            // cleanly (and on top of any server
                            // retry). Now the first transcript goes
                            // to the parser at once with the server
                            // flags attached; the caller retries
                            // once through retryTranscribe only
                            // when the parse comes back weak
                            // (AskAgain or OutOfScope). The v1.1.28
                            // mishearing case still retries, because
                            // its parse fails.
                            withContext(Dispatchers.Main) {
                                onEvent(
                                    Event.Final(
                                        cleaned,
                                        listOf(cleaned),
                                        pcm,
                                        detectedLanguage = result?.detectedLanguage,
                                        serverRetried = result?.serverRetried ?: false,
                                        serverClean = result?.serverClean ?: false,
                                        usedOpus = result?.usedOpus ?: false,
                                        speculativeUsed = usedSpeculative,
                                        captureStopAtMs = captureStopAtMs,
                                        transcribeStartAtMs = transcribeStartAtMs,
                                        transcribeEndAtMs = transcribeEndAtMs
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * v1.1.52: the one parse-first retry. The caller runs this
     * only when the first transcript parsed weak (AskAgain or
     * OutOfScope): [forceWav] re-sends the same audio as WAV when
     * the first call used Opus, otherwise [languageCode] pins the
     * Settings language. Returns the raw transcript; the caller
     * cleans and re-parses with both candidates.
     */
    suspend fun retryTranscribe(pcm: ShortArray, languageCode: String, forceWav: Boolean): AsrTranscript? =
        runCatching {
            cloudAsr?.transcribe(
                pcm,
                sampleRate,
                languageCode,
                speculative = false,
                forceWav = forceWav
            )
        }.getOrNull()

    /**
     * v1.1.52: warm the cloud connection while the user speaks,
     * so the first transcription does not pay the handshake
     * inside the measured wait. Fire and forget.
     */
    fun prewarm() {
        runCatching { cloudAsr?.prewarm() }
    }

    /**
     * Transcribes audio captured earlier on-device, for the cloud
     * blank path. Returns the cleaned text, or null when the model
     * is not ready or nothing was heard. Runs on the caller's IO
     * scope; the native call blocks.
     */
    private suspend fun transcribeCapturedOnDevice(pcm: ShortArray): String? {
        if (!SpeechNative.isAvailable) return null
        if (!speechModel.isModelReady() && !speechModel.ensureModel()) return null
        val rec = onDeviceRecognizer ?: OnDeviceRecognizer(
            modelManager = speechModel,
            languageCode = { speechCodeFor(voiceLanguage()) }
        ).also { onDeviceRecognizer = it }
        mainHandler.post { onEvent?.invoke(Event.Transcribing) }
        return runCatching { rec.transcribeCaptured(pcm, "auto") }.getOrNull()
    }

    private fun startRecognizerListening(onEvent: (Event) -> Unit, autoDetect: Boolean = false, shortAnswer: Boolean = false) {
        stopListening()
        val rec = onDeviceRecognizer ?: OnDeviceRecognizer(
            modelManager = speechModel,
            languageCode = { speechCodeFor(voiceLanguage()) }
        ).also { onDeviceRecognizer = it }
        // The language for this listen: "auto" when the cloud just
        // missed and nothing is known about what was spoken, so the
        // on-device recognizer detects it instead of forcing the
        // language set in Settings; otherwise the language set in
        // Settings, as before.
        rec.setLanguageCode(if (autoDetect) "auto" else speechCodeFor(voiceLanguage()))
        // v1.1.35: a short answer closes the mic sooner, same as
        // the cloud path, so the two paths do not drift apart.
        rec.shortAnswer = shortAnswer
        listening = true
        rec.start { event ->
            if (event is Event.Final || event is Event.Error || event is Event.Unavailable) {
                listening = false
            }
            mainHandler.post { this.onEvent?.invoke(event) }
        }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        try {
            onDeviceRecognizer?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        stopCaptureSignal()
    }

    fun startVoiceCapture(
        maxSeconds: Int,
        shortAnswer: Boolean = false,
        speculativeHint: String? = null,
        onResult: (VoiceSample) -> Unit
    ) {
        captureSession++
        stopCaptureSignal()
        val session = captureSession
        // v1.1.52: no speculative state survives into a new turn.
        speculativeDeferred = null
        speculativeFiredLastSpeechMs = -1L
        speculativeFiredAtMs = 0L
        captureEndLastSpeechMs = -1L
        captureStopAtMs = 0L
        synchronized(captureLock) {
            captureListener = onResult
            captureListenerSession = session
            capturedBytes.reset()
            audioOk = false
        }
        capturing.set(true)
        captureDone.set(false)
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            captureDone.set(true)
            deliverCapture(session, VoiceSample.Unavailable)
            return
        }
        captureExecutor().execute {
            try {
                runCapture(minBuf, maxSeconds, session, shortAnswer, speculativeHint)
            } finally {
                captureDone.set(true)
            }
        }
    }

    /**
     * v1.1.52: end capture now and transcribe what was said (the
     * tap-to-send path). The capture loop delivers the speech it
     * holds, or NoAudio when nothing was said yet. On the
     * on-device path the recognizer stops its segment the same
     * way, so the words in hand are transcribed instead of
     * waiting out the silence threshold.
     */
    fun stopVoiceCapture() {
        stopCaptureSignal()
        try {
            onDeviceRecognizer?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
    }

    fun destroy() {
        stopListening()
        stopVoiceCapture()
        speechScope.cancel()
        try {
            onDeviceRecognizer?.release()
        } catch (e: Exception) {
            // Already released.
        }
        onDeviceRecognizer = null
        captureExecutor?.shutdownNow()
        captureExecutor = null
    }

    private fun captureExecutor(): ExecutorService {
        var ex = captureExecutor
        if (ex == null || ex.isShutdown) {
            ex = Executors.newSingleThreadExecutor()
            captureExecutor = ex
        }
        return ex
    }

    /**
     * Captures audio through the shared speech gate (VoiceGate):
     * 250 ms calibration on quiet frames only, steady room noise
     * absorbed into the floor, and 2 consecutive active frames
     * before speech starts. Frames heard before speech is confirmed
     * are kept in a pre-roll buffer and prepended once speech is
     * confirmed, so a word spoken the moment the mic opens arrives
     * whole: v1.1.24 threw the first 250 ms away and needed two loud
     * frames before it wrote anything, so a short word arrived
     * truncated and the recognizer invented a sentence from the
     * fragment. Returns NoAudio if no real speech passed the gate,
     * or if the clip is shorter than a real word.
     */
    private fun runCapture(
        minBuf: Int,
        maxSeconds: Int,
        session: Int,
        shortAnswer: Boolean = false,
        speculativeHint: String? = null
    ) {
        if (isStaleCaptureSession(session, captureSession)) {
            deliverCapture(session, VoiceSample.NoAudio)
            return
        }
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            null
        } ?: try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            null
        }
        audioRecord = record
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            try {
                record?.release()
            } catch (e: Exception) {
                // Nothing to release.
            }
            deliverCapture(session, VoiceSample.Unavailable)
            return
        }
        try {
            record.startRecording()
        } catch (e: Exception) {
            record.release()
            deliverCapture(session, VoiceSample.Unavailable)
            return
        }
        audioOk = true
        val gate = VoiceGate()
        // 1024 samples (64 ms) per read, not the whole hardware
        // buffer: the gate judges frames, and a 250 ms hardware
        // frame smears a short leading word into the silence
        // around it. The AudioRecord buffer stays minBuf * 2.
        val buf = ByteArray(2048)
        val maxBytes = sampleRate * 2 * 30
        val preRollMaxBytes = sampleRate * 2
        val preRoll = ArrayDeque<ByteArray>()
        var preRollBytes = 0
        val startedMs = SystemClock.uptimeMillis()
        var speechHeard = false
        // v1.1.52: one speculative call per turn, cloud path only
        // (speculativeHint is set only there).
        var speculativeFired = false

        while (capturing.get()) {
            if (isStaleCaptureSession(session, captureSession)) break
            val nowMs = SystemClock.uptimeMillis()
            if (nowMs - startedMs >= maxSeconds * 1000L) break
            val read = try {
                record.read(buf, 0, buf.size)
            } catch (e: Exception) {
                break
            }
            if (read <= 0) break

            val shorts = bytesToShorts(buf, read)
            val rms = OnDeviceRecognizer.rmsOf(shorts)
            // The waveform reads this level, so the bars move with
            // the real voice and rest flat in silence.
            val normLevel = (rms / 4000.0).toFloat().coerceIn(0f, 1f)
            mainHandler.post { onEvent?.invoke(Event.Level(normLevel)) }
            val elapsedMs = nowMs - startedMs
            val wasHeard = speechHeard
            gate.onFrame(rms, nowMs, elapsedMs)
            speechHeard = gate.speechHeard

            if (speechHeard) {
                if (!wasHeard) {
                    // Speech just confirmed: the frames kept in the
                    // pre-roll are the start of this word, so they go
                    // into the capture first, then this frame.
                    synchronized(captureLock) {
                        if (!isStaleCaptureSession(session, captureSession)) {
                            for (frame in preRoll) {
                                if (capturedBytes.size() >= maxBytes) break
                                capturedBytes.write(frame, 0, minOf(frame.size, maxBytes - capturedBytes.size()))
                            }
                        }
                    }
                    preRoll.clear()
                    preRollBytes = 0
                }
                // v1.1.52: adaptive endpointing. The silence that
                // stops capture comes from the gate's speech span:
                // 400 ms short answers, 450 ms short turns, 700 ms
                // mid turns, 1000 ms long turns. Pre-roll and
                // calibration above are unchanged.
                if (shouldStopCapture(
                        speechHeard,
                        gate.silenceMs(nowMs),
                        gate.silenceThresholdMs(shortAnswer)
                    )) break
                synchronized(captureLock) {
                    if (!isStaleCaptureSession(session, captureSession) && capturedBytes.size() < maxBytes) {
                        capturedBytes.write(buf, 0, minOf(read, maxBytes - capturedBytes.size()))
                    }
                }
                // v1.1.52: speculative start. On a long turn's
                // pause, send the audio so far to the cloud while
                // capture keeps listening. If speech resumes, the
                // gate's last-speech mark moves and the result is
                // discarded at capture end; if it does not, the
                // transcript is already in flight when capture
                // stops and the endpoint wait is hidden.
                if (speculativeHint != null && cloudAsr != null &&
                    shouldFireSpeculative(
                        speechHeard,
                        gate.speechSpanMs,
                        gate.silenceMs(nowMs),
                        speculativeFired
                    )
                ) {
                    speculativeFired = true
                    speculativeFiredLastSpeechMs = gate.lastSpeechMs
                    speculativeFiredAtMs = nowMs
                    val snapshotBytes = synchronized(captureLock) { capturedBytes.toByteArray() }
                    val snapshotPcm = trimVoicedPcm(bytesToShorts(snapshotBytes), sampleRate)
                    val hint = speculativeHint
                    speculativeDeferred = speechScope.async {
                        runCatching {
                            cloudAsr?.transcribe(
                                snapshotPcm,
                                sampleRate,
                                hint,
                                speculative = true,
                                forceWav = false
                            )
                        }.getOrNull()
                    }
                }
            } else {
                preRoll.addLast(buf.copyOf(read))
                preRollBytes += read
                while (preRollBytes > preRollMaxBytes && preRoll.isNotEmpty()) {
                    preRollBytes -= preRoll.removeFirst().size
                }
            }
        }
        // v1.1.52: timing marks and the speculative validity
        // mark, read by the transcription step that follows.
        captureStopAtMs = SystemClock.uptimeMillis()
        captureEndLastSpeechMs = if (speechHeard) gate.lastSpeechMs else -1L
        try {
            record.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        record.release()
        val bytes = synchronized(captureLock) { capturedBytes.toByteArray() }
        val durationSec = bytes.size.toDouble() / (sampleRate * 2)
        if (audioOk && speechHeard && bytes.isNotEmpty() && durationSec >= MIN_CAPTURE_SECONDS) {
            deliverCapture(session, VoiceSample.Captured(bytesToShorts(bytes), sampleRate))
        } else {
            deliverCapture(session, VoiceSample.NoAudio)
        }
    }

    private fun deliverCapture(session: Int, sample: VoiceSample) {
        val listener = synchronized(captureLock) {
            if (captureListenerSession != session) null
            else {
                captureListenerSession = -1
                captureListener.also { captureListener = null }
            }
        } ?: return
        listener(sample)
    }

    private fun stopCaptureSignal() {
        capturing.set(false)
        try {
            audioRecord?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
    }

    private fun bytesToShorts(bytes: ByteArray): ShortArray = bytesToShorts(bytes, bytes.size)

    private fun bytesToShorts(bytes: ByteArray, length: Int): ShortArray {
        val out = ShortArray(length / 2)
        for (i in out.indices) {
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }
}
