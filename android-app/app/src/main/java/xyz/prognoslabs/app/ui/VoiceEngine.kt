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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    val detectedLanguage: VoiceLanguage? = null
)

/**
 * Optional cloud speech provider for languages where the bundled
 * on-device model has low accuracy (e.g. Igbo, Yoruba, Hausa,
 * Filipino).
 */
fun interface AsrProvider {
    /**
     * Transcribes captured audio. [languageCode] is a hint for the
     * recognizer: blank means detect the spoken language, a code
     * pins it. Igbo is never transcribed: the provider returns null
     * and the caller falls back to on-device English.
     */
    suspend fun transcribe(pcm: ShortArray, sampleRate: Int, languageCode: String): AsrTranscript?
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
            val candidateLanguages: List<VoiceLanguage> = listOf()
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
        const val CAPTURE_SILENCE_TO_STOP_MS = 1200L
        /**
         * v1.1.35: a short answer ("yes", a time, the challenge
         * phrase) needs far less silence before the mic closes
         * than a full question. 700 ms is enough for the pause
         * between two short words, and it cuts about half a
         * second of dead air off every short turn, which felt as
         * the slow response in the device test. Full questions
         * keep 1200 ms
         * so a two-sentence question is not cut off mid-thought.
         */
        const val CAPTURE_SILENCE_TO_STOP_SHORT_MS = 700L
        const val CLOUD_MAX_SECONDS = 15

        /** A captured clip shorter than this is a fragment, not a
         * word: keep listening instead of transcribing it. */
        const val MIN_CAPTURE_SECONDS = 0.8

        fun shouldStopCapture(
            speechHeard: Boolean,
            silenceMs: Long,
            silenceToStopMs: Long = CAPTURE_SILENCE_TO_STOP_MS
        ): Boolean = speechHeard && silenceMs >= silenceToStopMs

        fun isStaleCaptureSession(session: Int, currentSession: Int): Boolean =
            session != currentSession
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
        startVoiceCapture(maxSeconds = CLOUD_MAX_SECONDS, shortAnswer = shortAnswer) { sample ->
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
                        val result = runCatching {
                            cloudAsr?.transcribe(pcm, sample.sampleRate, hintCode)
                        }.getOrNull()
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
                                    onEvent(Event.Final(local, listOf(local), pcm))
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
                            // The forced retry below is a second cloud
                            // call: it runs here on the IO scope, not
                            // on the main thread. Only the Final event
                            // is delivered on Main.
                            val detected = result?.detectedLanguage
                            // v1.1.28: the detector can mishear
                            // accented speech as another language
                            // entirely. the reported English "Open my
                            // portfolio now" came back as
                            // Portuguese "Ai, mas posso folio
                            // não", and the app refused it. When
                            // the detected language is not the
                            // one set in Settings, run the same
                            // audio once more forced to the
                            // Settings language, and hand both
                            // transcripts to the parser: it scores
                            // each in its own language and the
                            // better parse wins. A genuine turn
                            // in another language still wins its
                            // tie, because the auto transcript
                            // comes first. One extra call, only
                            // on a mismatch, so the extra call is
                            // not spent on ordinary turns.
                            var candidates = listOf(cleaned)
                            var candidateLanguages = listOf<VoiceLanguage>()
                            if (detected != null && detected != lang && lang != VoiceLanguage.IGBO) {
                                mainHandler.post { onEvent(Event.Transcribing) }
                                val forced = runCatching {
                                    cloudAsr?.transcribe(pcm, sample.sampleRate, lang.code)
                                }.getOrNull()
                                val forcedCleaned = forced?.text?.let { cleanRecognizedText(it) }
                                if (!forcedCleaned.isNullOrBlank() && forcedCleaned != cleaned) {
                                    candidates = listOf(cleaned, forcedCleaned)
                                    candidateLanguages = listOf(detected, lang)
                                }
                            }
                            withContext(Dispatchers.Main) {
                                onEvent(
                                    Event.Final(
                                        cleaned,
                                        candidates,
                                        pcm,
                                        detectedLanguage = detected,
                                        candidateLanguages = candidateLanguages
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

    fun startVoiceCapture(maxSeconds: Int, shortAnswer: Boolean = false, onResult: (VoiceSample) -> Unit) {
        captureSession++
        stopCaptureSignal()
        val session = captureSession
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
                runCapture(minBuf, maxSeconds, session, shortAnswer)
            } finally {
                captureDone.set(true)
            }
        }
    }

    fun stopVoiceCapture() {
        if (!capturing.get()) return
        stopCaptureSignal()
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
    private fun runCapture(minBuf: Int, maxSeconds: Int, session: Int, shortAnswer: Boolean = false) {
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
                if (shouldStopCapture(
                        speechHeard,
                        gate.silenceMs(nowMs),
                        if (shortAnswer) CAPTURE_SILENCE_TO_STOP_SHORT_MS else CAPTURE_SILENCE_TO_STOP_MS
                    )) break
                synchronized(captureLock) {
                    if (!isStaleCaptureSession(session, captureSession) && capturedBytes.size() < maxBytes) {
                        capturedBytes.write(buf, 0, minOf(read, maxBytes - capturedBytes.size()))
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
