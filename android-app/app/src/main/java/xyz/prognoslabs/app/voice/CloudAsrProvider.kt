package xyz.prognoslabs.app.voice

import android.os.Build
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import xyz.prognoslabs.app.data.HttpClients
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.voiceLanguageForLocale
import xyz.prognoslabs.app.data.voiceLanguageSupported
import xyz.prognoslabs.app.ui.AsrProvider
import xyz.prognoslabs.app.ui.AsrTranscript

/**
 * The cloud speech model, reached only through the Prognos Labs server
 * proxy at https://prognoslabs.xyz/asr.php.
 *
 * The app never holds a provider key and never calls the provider
 * directly. It sends the captured audio to the proxy, and the proxy
 * calls the provider with the key from config.php on the server. No audio is stored by the app, no device
 * identifier is sent, only the language code and the audio.
 *
 * Routing, automatic, no user toggle: VoiceEngine sends every language
 * to this provider first (v1.1.18, by product decision), because the on-device
 * tiny model keeps mishearing him and the cloud recognizer heard him
 * perfectly in the
 * live test. Everything else stays on-device only as the fallback when
 * the cloud misses. Igbo is never sent here: the cloud model has no Igbo, so
 * transcribe returns null for "ig" and the caller falls back to
 * on-device English.
 *
 * v1.1.23: the language is a hint, not a lock. Only Yoruba, Hausa and
 * Filipino get one, because the provider cannot detect them on its
 * own (real
 * FLEURS speech, 26 Nov: auto-detect heard nothing in Hausa and
 * hallucinated English in Yoruba, while the hint brought both back).
 * Every other language is sent with no hint, so the provider detects
 * what was
 * actually spoken and the app hears any language, not just the one set
 * in Settings. The proxy needs asr.php v3 for that: the old proxy
 * rejects a missing language, and then transcribe returns null and the
 * caller falls back to on-device, so nothing breaks before v3 is live.
 *
 * v1.1.52: the upload rides the shared HTTP client (one connection
 * pool for speech, markets, and trading), and the audio goes up as
 * Ogg Opus at 24 kbit/s when the device has an Opus encoder: about
 * a tenth of the WAV bytes, so the upload stops dominating the wait
 * on a slow uplink. WAV stays the fallback for older devices, a
 * missing encoder, any encoding failure, and calls that force it.
 * prewarm opens the connection while the user is still speaking.
 *
 * Any failure returns null. The caller must fall back to the
 * on-device recognizer
 * on null, never show a cloud error to the user, and never retry in a loop.
 *  */
class CloudAsrProvider(
    private val proxyUrl: String = "https://prognoslabs.xyz/asr.php",
    private val client: OkHttpClient = HttpClients.asrClient(),
    private val encodeOpus: (ShortArray, Int) -> ByteArray? =
        { pcm, sampleRate -> OpusEncoder.encodeToOggOpus(pcm, sampleRate) },
    private val opusEncoderAvailable: () -> Boolean = { OpusEncoder.isEncoderAvailable() },
    private val sdkInt: Int = Build.VERSION.SDK_INT
) : AsrProvider {

    @Volatile
    private var lastPrewarmAtMs: Long = 0L

    companion object {
        const val CONNECT_TIMEOUT_MS = HttpClients.CONNECT_TIMEOUT_MS
        // v1.1.52: 12 seconds. The server budget is 7 seconds for
        // the upstream call plus upload time, so a longer read
        // only waits on a turn that has already failed; the
        // on-device fallback on the same audio is faster.
        const val READ_TIMEOUT_MS = HttpClients.ASR_READ_TIMEOUT_MS
        const val WRITE_TIMEOUT_MS = HttpClients.ASR_WRITE_TIMEOUT_MS
        const val PREWARM_INTERVAL_MS = 30_000L
        private const val MAX_TEXT_CHARS = 500

        private val WAV_MEDIA_TYPE = "audio/wav".toMediaType()
        private val OGG_MEDIA_TYPE = "audio/ogg".toMediaType()

        // Languages this provider can actually transcribe. Igbo is
        // deliberately absent: the cloud model has no Igbo.
        private val SUPPORTED = setOf(
            "en", "es", "fr", "pt", "de", "tr", "ar", "yo", "ha", "tl", "zh"
        )

        /**
         * The language header for one call. Blank means auto-detect:
         * no header is sent and the provider reports what it heard. A
         * code the provider cannot transcribe (Igbo) also means no
         * call at all.
         * Pure, so unit tests can pin it without a network.
         */
        fun cloudLanguageHeader(languageCode: String): String? {
            if (languageCode.isBlank()) return null
            return if (languageCode in SUPPORTED) languageCode else null
        }

        /** True when a prewarm may fire: the first one always, then
         * at most one per [PREWARM_INTERVAL_MS]. Pure. */
        fun shouldPrewarm(nowMs: Long, lastPrewarmMs: Long): Boolean =
            lastPrewarmMs <= 0L || nowMs - lastPrewarmMs >= PREWARM_INTERVAL_MS

        /**
         * Parses the JSON response from https://prognoslabs.xyz/asr.php.
         * The proxy returns the transcript as "text" and, when it knows it,
         * the detected language as "language" (for example "yo").
         * If "language" is absent or blank, detectedLanguage stays null and
         * the app falls back to the language set in Settings.
         * v1.1.52 reads the server's retry and clean flags too:
         * "retried" or "retry" true means the server already ran a
         * second upstream call, and "clean" true means a non-empty
         * transcript in a known language with no retry. Older
         * responses without the fields read as false, and the text
         * and language handling is unchanged.
         * Gson, not org.json: org.json is a stub in plain JVM unit tests.
         */
        fun parseCloudAsrResponse(jsonBody: String): AsrTranscript? {
            val root = runCatching { JsonParser.parseString(jsonBody).asJsonObject }.getOrNull() ?: return null
            val text = root.get("text")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            if (text.isEmpty()) return null
            val detected = parseDetectedLanguageCode(
                root.get("language")?.takeIf { it.isJsonPrimitive }?.asString
            )
            return AsrTranscript(
                text = text.take(MAX_TEXT_CHARS),
                detectedLanguage = detected,
                serverRetried = jsonBoolean(root, "retried") || jsonBoolean(root, "retry"),
                serverClean = jsonBoolean(root, "clean")
            )
        }

        /** A JSON boolean field, strictly: only a real JSON true
         * counts. A missing field, a string, or a number is false. */
        private fun jsonBoolean(root: JsonObject, name: String): Boolean {
            val element = root.get(name) ?: return false
            return element.isJsonPrimitive &&
                element.asJsonPrimitive.isBoolean &&
                element.asBoolean
        }

        /** 16-bit mono WAV for [pcm], byte for byte as the app has
         * always sent it. Internal so tests can pin the format. */
        internal fun pcmToWav(pcm: ShortArray, sampleRate: Int): ByteArray {
            val dataSize = pcm.size * 2
            val out = ByteArrayOutputStream(44 + dataSize)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(36 + dataSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16)
            header.putShort(1) // PCM
            header.putShort(1) // mono
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2)
            header.putShort(2) // block align
            header.putShort(16) // bits per sample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            out.write(header.array())
            val samples = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in pcm) samples.putShort(sample)
            out.write(samples.array())
            return out.toByteArray()
        }
    }

    override suspend fun transcribe(
        pcm: ShortArray,
        sampleRate: Int,
        languageCode: String,
        speculative: Boolean,
        forceWav: Boolean
    ): AsrTranscript? {
        // A language the provider cannot transcribe (Igbo) is refused
        // before any network: a blank code means auto-detect.
        if (languageCode.isNotBlank() && languageCode !in SUPPORTED) return null
        if (pcm.isEmpty() || sampleRate <= 0) return null

        val format = chooseFormat(sdkInt, opusEncoderAvailable(), forceWav)
        var usedOpus = false
        val audio: ByteArray
        val mediaType = if (format == AsrAudioFormat.OPUS) {
            val ogg = runCatching { encodeOpus(pcm, sampleRate) }.getOrNull()
            if (ogg != null && ogg.isNotEmpty()) {
                usedOpus = true
                audio = ogg
                OGG_MEDIA_TYPE
            } else {
                // No encoder output: WAV carries the turn instead.
                audio = pcmToWav(pcm, sampleRate)
                WAV_MEDIA_TYPE
            }
        } else {
            audio = pcmToWav(pcm, sampleRate)
            WAV_MEDIA_TYPE
        }

        val request = Request.Builder()
            .url(proxyUrl)
            .post(audio.toRequestBody(mediaType))
            .apply {
                cloudLanguageHeader(languageCode)?.let { header("X-Prognos-Language", it) }
                if (speculative) header("X-Prognos-Speculative", "1")
            }
            .build()
        val body = executeForBody(request) ?: return null
        return parseCloudAsrResponse(body)?.copy(usedOpus = usedOpus)
    }

    /**
     * Opens the connection to the proxy in the shared pool so the
     * first transcription skips DNS, TCP, and TLS. A GET earns a
     * 405 from the proxy, which spends no speech quota. Fire and
     * forget on the client's dispatcher, at most once per
     * [PREWARM_INTERVAL_MS], and every error is swallowed: a
     * failed prewarm only means the next call connects cold.
     */
    override fun prewarm() {
        val now = System.currentTimeMillis()
        if (!shouldPrewarm(now, lastPrewarmAtMs)) return
        lastPrewarmAtMs = now
        val request = Request.Builder().url(proxyUrl).get().build()
        runCatching {
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    // Swallowed: the next call connects cold.
                }

                override fun onResponse(call: Call, response: Response) {
                    // Close so the connection returns to the pool.
                    response.close()
                }
            })
        }
    }

    /**
     * Runs one call and returns the response body of a 200, or
     * null for any other outcome: a non-200 status, a network
     * failure, an unreadable body. Cancelling the coroutine
     * cancels the call, so a discarded speculative turn stops
     * uploading instead of running to completion.
     */
    private suspend fun executeForBody(request: Request): String? =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.success(null))
                }

                override fun onResponse(call: Call, response: Response) {
                    val body = try {
                        if (response.code == 200) response.body?.string() else null
                    } catch (e: Exception) {
                        null
                    } finally {
                        response.close()
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(body))
                }
            })
        }
}

/**
 * Maps a raw language code or name from the recognizer to one of the 12 supported
 * languages. Returns null when the code is missing, unknown, or not supported.
 * Never guesses from text.
 */
fun parseDetectedLanguageCode(raw: String?): VoiceLanguage? {
    val code = raw?.trim()?.lowercase(Locale.US).orEmpty()
    if (code.isEmpty()) return null
    return when (code) {
        "en", "english" -> VoiceLanguage.ENGLISH
        "es", "spanish" -> VoiceLanguage.SPANISH
        "fr", "french" -> VoiceLanguage.FRENCH
        "pt", "portuguese" -> VoiceLanguage.PORTUGUESE
        "de", "german" -> VoiceLanguage.GERMAN
        "tr", "turkish" -> VoiceLanguage.TURKISH
        "ar", "arabic" -> VoiceLanguage.ARABIC
        "ig", "igbo" -> VoiceLanguage.IGBO
        "yo", "yoruba" -> VoiceLanguage.YORUBA
        "ha", "hausa" -> VoiceLanguage.HAUSA
        "tl", "fil", "tagalog", "filipino" -> VoiceLanguage.FILIPINO
        "zh", "chinese" -> VoiceLanguage.CHINESE
        else -> {
            val locale = Locale(code)
            if (voiceLanguageSupported(locale)) voiceLanguageForLocale(locale) else null
        }
    }
}
