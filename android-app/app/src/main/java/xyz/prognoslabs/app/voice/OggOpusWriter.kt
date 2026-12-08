package xyz.prognoslabs.app.voice

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

/**
 * Writes an Ogg Opus stream (RFC 7845) from raw Opus packets.
 *
 * Pure Kotlin with no Android dependency, so the page structure,
 * granule positions, and checksums are unit tested on the JVM.
 * The writer owns the container only: the caller encodes Opus
 * packets and states each packet's end position in 48 kHz
 * samples, and the writer packs packets into Ogg pages, splits
 * packets across pages when a page fills, and stamps the Ogg
 * CRC32 on every page.
 *
 * Page layout: "OggS", version 0, header type flags (1 =
 * continuation, 2 = beginning of stream, 4 = end of stream),
 * granule position, stream serial, page sequence, CRC32,
 * segment count, segment table, body. A page's granule position
 * is the end position of the last packet that completes on the
 * page, or -1 when no packet completes there. The final page
 * may carry a smaller granule than the packet sum: that trims
 * encoder padding so the stream duration stays exact.
 */
class OggOpusWriter(
    private val serialNumber: Int = SecureRandom().nextInt()
) {

    /** One 255-byte-or-shorter slice of a packet. */
    private class Segment(
        val bytes: ByteArray,
        val startsPacket: Boolean,
        /** End position of the packet, when this segment ends it. */
        val endGranule: Long?
    )

    private val out = ByteArrayOutputStream()
    private val pending = ArrayDeque<Segment>()
    private var pendingPackets = 0
    private var pendingBodyBytes = 0
    private var sequence = 0
    private var lastEnqueuedEndedPacket = true
    private var lastPacketEndGranule = 0L
    private var lastEmittedGranule = 0L
    private var finished = false

    /** Writes the OpusHead packet alone on the first page, as
     * RFC 7845 requires. [inputSampleRate] is the rate of the
     * audio fed to the encoder; playback is always 48 kHz. */
    fun writeOpusHead(inputSampleRate: Int = 16_000, preSkip: Int = DEFAULT_PRE_SKIP) {
        check(!finished && sequence == 0) { "OpusHead must be the first page" }
        enqueuePacket(opusHeadPacket(preSkip = preSkip, inputSampleRate = inputSampleRate), endGranule = 0L)
        flushPage(endOfStream = false)
    }

    /** Writes the OpusTags packet on its own page. */
    fun writeOpusTags(vendor: String = "Prognos Labs") {
        check(!finished && sequence == 1) { "OpusTags must follow OpusHead" }
        enqueuePacket(opusTagsPacket(vendor), endGranule = 0L)
        flushPage(endOfStream = false)
    }

    /**
     * Adds one Opus packet. [endGranule48k] is the packet's end
     * position in 48 kHz samples from the start of the stream
     * (a 20 ms packet adds 960). Positions must not go backwards.
     */
    fun writeAudioPacket(packet: ByteArray, endGranule48k: Long) {
        check(!finished) { "Stream already finished" }
        require(packet.isNotEmpty()) { "Opus packet must not be empty" }
        require(endGranule48k >= lastPacketEndGranule) { "Granule position went backwards" }
        lastPacketEndGranule = endGranule48k
        enqueuePacket(packet, endGranule48k)
        if (pendingPackets >= MAX_PACKETS_PER_PAGE || pendingBodyBytes >= MAX_BODY_BYTES_PER_PAGE) {
            flushPage(endOfStream = false)
        }
    }

    /**
     * Flushes every remaining packet and closes the stream with
     * an end-of-stream page. [finalGranule48k], when given,
     * replaces the last page's granule position: pass pre-skip
     * plus the true sample count to trim encoder padding from
     * the end. It is clamped so granule positions never go
     * backwards.
     */
    fun finish(finalGranule48k: Long? = null): ByteArray {
        check(!finished) { "Stream already finished" }
        finished = true
        if (pending.isEmpty()) {
            emitPage(emptyList(), endOfStream = true, granuleOverride = finalGranule48k)
        } else {
            while (pending.isNotEmpty()) {
                val last = pending.size <= MAX_SEGMENTS_PER_PAGE
                flushPage(endOfStream = last, granuleOverride = if (last) finalGranule48k else null)
            }
        }
        return out.toByteArray()
    }

    private fun enqueuePacket(packet: ByteArray, endGranule: Long) {
        var offset = 0
        while (true) {
            val remaining = packet.size - offset
            val take = minOf(remaining, MAX_SEGMENT_BYTES)
            val endsPacket = take < MAX_SEGMENT_BYTES
            pending.addLast(
                Segment(
                    bytes = packet.copyOfRange(offset, offset + take),
                    startsPacket = lastEnqueuedEndedPacket,
                    endGranule = if (endsPacket) endGranule else null
                )
            )
            lastEnqueuedEndedPacket = endsPacket
            pendingBodyBytes += take
            offset += take
            if (endsPacket) break
            // A packet whose size is an exact multiple of 255
            // ends with a zero-length segment, handled by the
            // loop: remaining becomes 0 and take becomes 0.
            if (pending.size >= MAX_SEGMENTS_PER_PAGE) flushPage(endOfStream = false)
        }
        pendingPackets++
    }

    private fun flushPage(endOfStream: Boolean, granuleOverride: Long? = null) {
        val segments = mutableListOf<Segment>()
        while (pending.isNotEmpty() && segments.size < MAX_SEGMENTS_PER_PAGE) {
            segments += pending.removeFirst()
        }
        emitPage(segments, endOfStream, granuleOverride)
        pendingPackets = 0
        pendingBodyBytes = pending.sumOf { it.bytes.size }
    }

    private fun emitPage(segments: List<Segment>, endOfStream: Boolean, granuleOverride: Long?) {
        var headerType = 0
        if (segments.isNotEmpty() && !segments.first().startsPacket) headerType = headerType or 0x01
        if (sequence == 0) headerType = headerType or 0x02
        if (endOfStream) headerType = headerType or 0x04

        val completing = segments.mapNotNull { it.endGranule }
        var granule = if (completing.isEmpty()) -1L else completing.last()
        if (granuleOverride != null) {
            granule = maxOf(granuleOverride, lastEmittedGranule)
        }
        if (granule >= 0) lastEmittedGranule = granule

        val bodySize = segments.sumOf { it.bytes.size }
        val page = ByteBuffer.allocate(PAGE_HEADER_BYTES + segments.size + bodySize)
            .order(ByteOrder.LITTLE_ENDIAN)
        page.put("OggS".toByteArray(Charsets.US_ASCII))
        page.put(0) // stream structure version
        page.put(headerType.toByte())
        page.putLong(granule)
        page.putInt(serialNumber)
        page.putInt(sequence)
        page.putInt(0) // CRC placeholder, filled below
        page.put(segments.size.toByte())
        for (segment in segments) page.put(segment.bytes.size.toByte())
        for (segment in segments) page.put(segment.bytes)

        val bytes = page.array()
        val crc = oggCrc32(bytes)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(CRC_OFFSET, crc)
        out.write(bytes)
        sequence++
    }

    companion object {
        /** Encoder delay in 48 kHz samples for the Opus encoder
         * (6.5 ms of lookahead). Players discard this many
         * samples at the start. */
        const val DEFAULT_PRE_SKIP = 312

        private const val PAGE_HEADER_BYTES = 27
        private const val CRC_OFFSET = 22
        private const val MAX_SEGMENTS_PER_PAGE = 255
        private const val MAX_SEGMENT_BYTES = 255
        private const val MAX_PACKETS_PER_PAGE = 50
        private const val MAX_BODY_BYTES_PER_PAGE = 16_384

        /** The 19-byte OpusHead identification header (RFC 7845
         * section 5.1): version 1, one channel, the encoder
         * pre-skip, the input sample rate, zero output gain,
         * mapping family 0. */
        fun opusHeadPacket(preSkip: Int = DEFAULT_PRE_SKIP, inputSampleRate: Int = 16_000): ByteArray {
            val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
            head.put("OpusHead".toByteArray(Charsets.US_ASCII))
            head.put(1) // version
            head.put(1) // channel count: mono
            head.putShort(preSkip.toShort())
            head.putInt(inputSampleRate)
            head.putShort(0) // output gain
            head.put(0) // channel mapping family
            return head.array()
        }

        /** The OpusTags comment header (RFC 7845 section 5.2):
         * a vendor string and no user comments. */
        fun opusTagsPacket(vendor: String): ByteArray {
            val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
            val tags = ByteBuffer.allocate(8 + 4 + vendorBytes.size + 4).order(ByteOrder.LITTLE_ENDIAN)
            tags.put("OpusTags".toByteArray(Charsets.US_ASCII))
            tags.putInt(vendorBytes.size)
            tags.put(vendorBytes)
            tags.putInt(0) // no user comments
            return tags.array()
        }

        private val CRC_TABLE = IntArray(256) { i ->
            var r = i shl 24
            repeat(8) {
                r = if (r and Int.MIN_VALUE != 0) (r shl 1) xor 0x04c11db7 else r shl 1
            }
            r
        }

        /**
         * The Ogg CRC32: polynomial 0x04c11db7, initial value 0,
         * no bit reflection, no final XOR. This differs from
         * java.util.zip.CRC32, which reflects its input, so the
         * table is built here.
         */
        internal fun oggCrc32(data: ByteArray, offset: Int = 0, length: Int = data.size): Int {
            var crc = 0
            for (i in offset until offset + length) {
                crc = (crc shl 8) xor CRC_TABLE[((crc ushr 24) xor (data[i].toInt() and 0xff)) and 0xff]
            }
            return crc
        }
    }
}
