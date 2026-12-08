package xyz.prognoslabs.app.voice

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import java.nio.ByteOrder

/** The audio format one cloud speech call uploads. */
enum class AsrAudioFormat { OPUS, WAV }

/**
 * Which format a call uploads. Opus needs three things: the
 * caller did not force WAV, the device runs Android 10 or newer
 * (API 29, the first release whose MediaCodec ships an Opus
 * encoder), and an Opus encoder is actually present. Anything
 * else sends WAV, exactly as the app always has. Pure, so unit
 * tests pin every branch without a device.
 */
fun chooseFormat(sdkInt: Int, encoderAvailable: Boolean, forceWav: Boolean): AsrAudioFormat =
    if (!forceWav && sdkInt >= OpusEncoder.MIN_SDK && encoderAvailable) {
        AsrAudioFormat.OPUS
    } else {
        AsrAudioFormat.WAV
    }

/**
 * Encodes 16 kHz mono PCM to Ogg Opus at 24 kbit/s with the
 * platform MediaCodec Opus encoder: about 3 KB per second of
 * speech against WAV's 32 KB, which is the difference between a
 * fast upload and a slow one on a weak uplink.
 *
 * Every failure returns null and the caller sends WAV instead:
 * no encoder on the device, a codec error, a wrong sample rate.
 * The user never sees an encoding error. Audio is fed in 20 ms
 * frames (320 samples), the frame size Opus is built around, and
 * each output packet advances the stream position by 960 samples
 * at 48 kHz. The final granule trims the encoder's padding so
 * the stream duration matches the captured audio.
 */
object OpusEncoder {

    /** Android 10: the first release with a MediaCodec Opus encoder. */
    const val MIN_SDK = 29

    const val SAMPLE_RATE = 16_000
    const val BITRATE = 24_000

    /** Samples per 20 ms frame at 16 kHz. */
    const val FRAME_SAMPLES = 320

    /** Samples per 20 ms frame at the 48 kHz Opus clock. */
    const val FRAME_SAMPLES_48K = 960

    private const val DEQUEUE_TIMEOUT_US = 10_000L
    private const val MAX_ENCODE_MS = 5_000L

    @Volatile
    private var cachedEncoderName: String? = null

    @Volatile
    private var encoderChecked = false

    /** True when this device has a MediaCodec Opus encoder. The
     * answer is cached: encoders do not appear or vanish while
     * the app runs. */
    fun isEncoderAvailable(): Boolean {
        if (!encoderChecked) {
            cachedEncoderName = runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(opusFormat())
            }.getOrNull()
            encoderChecked = true
        }
        return cachedEncoderName != null
    }

    /**
     * Encodes [pcm] to a complete Ogg Opus stream, or null when
     * encoding is impossible or fails. Only 16 kHz mono is
     * supported; any other rate returns null and the caller
     * sends WAV, which carries any rate.
     */
    fun encodeToOggOpus(pcm: ShortArray, sampleRate: Int): ByteArray? {
        if (sampleRate != SAMPLE_RATE || pcm.isEmpty()) return null
        if (!isEncoderAvailable()) return null
        return runCatching { encode(pcm) }.getOrNull()
    }

    private fun opusFormat(): MediaFormat =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
        }

    private fun encode(pcm: ShortArray): ByteArray? {
        val codecName = cachedEncoderName ?: return null
        val totalSamples = pcm.size
        // Whole 20 ms frames, plus one more when the padding is
        // shorter than the encoder pre-skip: the final granule
        // (pre-skip plus the true sample count) must not point
        // past the last decoded sample.
        var frames = (totalSamples + FRAME_SAMPLES - 1) / FRAME_SAMPLES
        while (frames.toLong() * FRAME_SAMPLES_48K < totalSamples.toLong() * 3 + OggOpusWriter.DEFAULT_PRE_SKIP) {
            frames++
        }

        val codec = MediaCodec.createByCodecName(codecName)
        try {
            codec.configure(opusFormat(), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val writer = OggOpusWriter()
            writer.writeOpusHead(inputSampleRate = SAMPLE_RATE)
            writer.writeOpusTags()

            val info = MediaCodec.BufferInfo()
            val frame = ShortArray(FRAME_SAMPLES)
            var inputFrame = 0
            var outputPackets = 0
            var inputDone = false
            var outputDone = false
            val deadlineMs = System.currentTimeMillis() + MAX_ENCODE_MS
            var iterations = 0
            val maxIterations = frames * 16 + 256

            while (!outputDone) {
                if (++iterations > maxIterations || System.currentTimeMillis() > deadlineMs) return null

                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val buffer = codec.getInputBuffer(inputIndex) ?: return null
                        buffer.clear()
                        buffer.order(ByteOrder.LITTLE_ENDIAN)
                        frame.fill(0)
                        val start = inputFrame * FRAME_SAMPLES
                        val count = minOf(FRAME_SAMPLES, totalSamples - start).coerceAtLeast(0)
                        if (count > 0) pcm.copyInto(frame, 0, start, start + count)
                        buffer.asShortBuffer().put(frame)
                        val lastFrame = inputFrame == frames - 1
                        codec.queueInputBuffer(
                            inputIndex,
                            0,
                            FRAME_SAMPLES * 2,
                            inputFrame * 20_000L,
                            if (lastFrame) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                        )
                        inputFrame++
                        if (lastFrame) inputDone = true
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
                if (outputIndex >= 0) {
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0) {
                        val buffer = codec.getOutputBuffer(outputIndex) ?: return null
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val packet = ByteArray(info.size)
                        buffer.get(packet)
                        outputPackets++
                        writer.writeAudioPacket(packet, outputPackets.toLong() * FRAME_SAMPLES_48K)
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    codec.releaseOutputBuffer(outputIndex, false)
                }
            }

            if (outputPackets == 0) return null
            val finalGranule = minOf(
                OggOpusWriter.DEFAULT_PRE_SKIP + totalSamples.toLong() * 3,
                outputPackets.toLong() * FRAME_SAMPLES_48K
            )
            return writer.finish(finalGranule)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
    }
}
