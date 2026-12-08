package xyz.prognoslabs.app

import kotlinx.coroutines.runBlocking
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import xyz.prognoslabs.app.data.HttpClients
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.voice.AsrAudioFormat
import xyz.prognoslabs.app.voice.CloudAsrProvider
import xyz.prognoslabs.app.voice.OggOpusWriter
import xyz.prognoslabs.app.voice.OpusEncoder
import xyz.prognoslabs.app.voice.chooseFormat
import java.net.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * v1.1.52 voice transport: the shared HTTP client, the Ogg Opus
 * writer, the format decision, the extended response parsing,
 * and the upload shapes against a local server.
 */
class V1152VoiceTransportTest {

    // ---- Ogg page parsing helpers (independent of the writer) ----

    private data class Page(
        val headerType: Int,
        val granule: Long,
        val serial: Int,
        val sequence: Int,
        val crc: Int,
        val segments: List<Int>,
        val body: ByteArray,
        val raw: ByteArray
    )

    private fun parsePages(stream: ByteArray): List<Page> {
        val pages = mutableListOf<Page>()
        var offset = 0
        while (offset < stream.size) {
            assertTrue("page header truncated", offset + 27 <= stream.size)
            assertEquals("OggS", String(stream, offset, 4, Charsets.US_ASCII))
            val header = ByteBuffer.wrap(stream, offset, 27).order(ByteOrder.LITTLE_ENDIAN)
            header.position(offset + 4)
            assertEquals("stream version", 0, header.get().toInt())
            val headerType = header.get().toInt() and 0xff
            val granule = header.long
            val serial = header.int
            val sequence = header.int
            val crc = header.int
            val segmentCount = header.get().toInt() and 0xff
            val segments = (0 until segmentCount).map { stream[offset + 27 + it].toInt() and 0xff }
            val bodySize = segments.sum()
            val pageSize = 27 + segmentCount + bodySize
            val raw = stream.copyOfRange(offset, offset + pageSize)
            val body = stream.copyOfRange(offset + 27 + segmentCount, offset + pageSize)
            pages += Page(headerType, granule, serial, sequence, crc, segments, body, raw)
            offset += pageSize
        }
        assertEquals("trailing bytes after last page", stream.size, offset)
        return pages
    }

    /** The Ogg CRC32 computed bit by bit from the specification:
     * polynomial 0x04c11db7, initial value 0, no reflection, no
     * final XOR. Independent of the writer's table. */
    private fun oggCrcBitwise(data: ByteArray): Int {
        var crc = 0
        for (byte in data) {
            crc = crc xor ((byte.toInt() and 0xff) shl 24)
            repeat(8) {
                crc = if (crc and Int.MIN_VALUE != 0) (crc shl 1) xor 0x04c11db7 else crc shl 1
            }
        }
        return crc
    }

    private fun assertPageCrcValid(page: Page) {
        val zeroed = page.raw.copyOf()
        for (i in 22..25) zeroed[i] = 0
        assertEquals("page ${page.sequence} CRC", page.crc, oggCrcBitwise(zeroed))
    }

    private fun reassemblePackets(pages: List<Page>): List<ByteArray> {
        val packets = mutableListOf<ByteArray>()
        var current = mutableListOf<Byte>()
        for (page in pages) {
            var bodyOffset = 0
            for (segmentSize in page.segments) {
                for (i in 0 until segmentSize) current += page.body[bodyOffset + i]
                bodyOffset += segmentSize
                if (segmentSize < 255) {
                    packets += current.toByteArray()
                    current = mutableListOf()
                }
            }
        }
        assertTrue("stream ends mid-packet", current.isEmpty())
        return packets
    }

    private fun MutableList<Byte>.toByteArray(): ByteArray {
        val out = ByteArray(size)
        for (i in indices) out[i] = this[i]
        return out
    }

    private fun writerWithPackets(packets: List<ByteArray>, serial: Int = 42): ByteArray {
        val writer = OggOpusWriter(serial)
        writer.writeOpusHead(inputSampleRate = 16_000)
        writer.writeOpusTags()
        var granule = 0L
        for (packet in packets) {
            granule += 960
            writer.writeAudioPacket(packet, granule)
        }
        return writer.finish(granule)
    }

    // ---- Ogg Opus writer ----

    @Test
    fun opusHeadAndTagsPagesAreExact() {
        val writer = OggOpusWriter(42)
        writer.writeOpusHead(inputSampleRate = 16_000)
        writer.writeOpusTags("Test Vendor")
        val stream = writer.finish(0)
        val pages = parsePages(stream)
        assertEquals(3, pages.size)

        val headPage = pages[0]
        assertTrue("first page is BOS", headPage.headerType and 0x02 != 0)
        assertEquals(0L, headPage.granule)
        assertEquals(listOf(19), headPage.segments)
        val head = ByteBuffer.wrap(headPage.body).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(8)
        head.get(magic)
        assertEquals("OpusHead", String(magic, Charsets.US_ASCII))
        assertEquals("version", 1, head.get().toInt())
        assertEquals("channels", 1, head.get().toInt())
        assertEquals("pre-skip", 312, head.short.toInt() and 0xffff)
        assertEquals("input rate", 16_000, head.int)
        assertEquals("output gain", 0, head.short.toInt())
        assertEquals("mapping family", 0, head.get().toInt())

        val tagsPage = pages[1]
        assertEquals(0L, tagsPage.granule)
        val tags = ByteBuffer.wrap(tagsPage.body).order(ByteOrder.LITTLE_ENDIAN)
        val tagsMagic = ByteArray(8)
        tags.get(tagsMagic)
        assertEquals("OpusTags", String(tagsMagic, Charsets.US_ASCII))
        val vendorLength = tags.int
        val vendor = ByteArray(vendorLength)
        tags.get(vendor)
        assertEquals("Test Vendor", String(vendor, Charsets.UTF_8))
        assertEquals("comment count", 0, tags.int)

        assertTrue("last page is EOS", pages[2].headerType and 0x04 != 0)
        pages.forEach { assertPageCrcValid(it) }
        assertEquals(listOf(0, 1, 2), pages.map { it.sequence })
        assertTrue(pages.all { it.serial == 42 })
    }

    @Test
    fun pageCrcAndPacketRoundTripAcrossSizes() {
        val random = Random(7)
        val packets = listOf(1, 60, 254, 255, 256, 510, 511, 1275).map { size ->
            ByteArray(size) { random.nextInt(256).toByte() }
        }
        val pages = parsePages(writerWithPackets(packets))
        pages.forEach { assertPageCrcValid(it) }
        val reassembled = reassemblePackets(pages).drop(2) // head and tags
        assertEquals(packets.size, reassembled.size)
        for (i in packets.indices) {
            assertTrue("packet $i round-trips", packets[i].contentEquals(reassembled[i]))
        }
        // BOS only on the first page, EOS only on the last.
        assertTrue(pages.first().headerType and 0x02 != 0)
        assertTrue(pages.drop(1).none { it.headerType and 0x02 != 0 })
        assertTrue(pages.last().headerType and 0x04 != 0)
        assertTrue(pages.dropLast(1).none { it.headerType and 0x04 != 0 })
    }

    @Test
    fun exactMultiplePacketEndsWithZeroSegment() {
        val pages = parsePages(writerWithPackets(listOf(ByteArray(510) { 0x55 })))
        val audioPage = pages.first { it.segments.contains(0) && it.granule == 960L }
        assertEquals(listOf(255, 255, 0), audioPage.segments)
    }

    @Test
    fun largePacketSpansPagesWithContinuation() {
        val big = ByteArray(70_000) { (it % 251).toByte() }
        val pages = parsePages(writerWithPackets(listOf(big)))
        pages.forEach { assertPageCrcValid(it) }
        val audioPages = pages.drop(2)
        assertTrue("packet spans pages", audioPages.size >= 2)
        assertEquals(255, audioPages[0].segments.size)
        assertEquals("no packet completes on the first spanned page", -1L, audioPages[0].granule)
        assertTrue("second page is a continuation", audioPages[1].headerType and 0x01 != 0)
        assertEquals(960L, audioPages.last().granule)
        val reassembled = reassemblePackets(pages).drop(2)
        assertEquals(1, reassembled.size)
        assertTrue(big.contentEquals(reassembled[0]))
    }

    @Test
    fun granulePositionsAreMonotonicAndFinalTrimApplies() {
        val writer = OggOpusWriter(9)
        writer.writeOpusHead()
        writer.writeOpusTags()
        // 130 packets of 20 ms: pages flush every 50 packets.
        for (i in 1..130) writer.writeAudioPacket(ByteArray(40) { 0x11 }, i * 960L)
        // 320 samples of true audio past the last whole frame:
        // final granule trims to pre-skip plus 320*3 samples.
        val pages = parsePages(writer.finish(312 + 130L * 960 - 640))
        val granules = pages.map { it.granule }.filter { it >= 0 }
        assertEquals(granules.sorted(), granules)
        assertEquals(312 + 130L * 960 - 640, pages.last().granule)
        pages.forEach { assertPageCrcValid(it) }
    }

    @Test
    fun crcTableMatchesBitwiseSpec() {
        val random = Random(1234)
        repeat(20) {
            val data = ByteArray(random.nextInt(0, 600)) { random.nextInt(256).toByte() }
            assertEquals(oggCrcBitwise(data), OggOpusWriter.oggCrc32(data))
        }
    }

    @Test
    fun writerRejectsBackwardsGranuleAndEmptyPacket() {
        val writer = OggOpusWriter(1)
        writer.writeOpusHead()
        writer.writeOpusTags()
        writer.writeAudioPacket(byteArrayOf(1), 960)
        try {
            writer.writeAudioPacket(byteArrayOf(1), 100)
            fail("backwards granule must throw")
        } catch (expected: IllegalArgumentException) {
        }
        try {
            writer.writeAudioPacket(ByteArray(0), 1920)
            fail("empty packet must throw")
        } catch (expected: IllegalArgumentException) {
        }
    }

    // ---- Format decision ----

    @Test
    fun chooseFormatMatrix() {
        assertEquals(AsrAudioFormat.OPUS, chooseFormat(29, encoderAvailable = true, forceWav = false))
        assertEquals(AsrAudioFormat.OPUS, chooseFormat(34, encoderAvailable = true, forceWav = false))
        assertEquals(AsrAudioFormat.WAV, chooseFormat(28, encoderAvailable = true, forceWav = false))
        assertEquals(AsrAudioFormat.WAV, chooseFormat(26, encoderAvailable = true, forceWav = false))
        assertEquals(AsrAudioFormat.WAV, chooseFormat(34, encoderAvailable = false, forceWav = false))
        assertEquals(AsrAudioFormat.WAV, chooseFormat(34, encoderAvailable = true, forceWav = true))
        assertEquals(AsrAudioFormat.WAV, chooseFormat(29, encoderAvailable = false, forceWav = true))
    }

    @Test
    fun opusEncoderRefusesWrongRateAndEmptyAudio() {
        // The rate and empty checks run before any platform call,
        // so they hold on the JVM too.
        assertNull(OpusEncoder.encodeToOggOpus(ShortArray(320), 8_000))
        assertNull(OpusEncoder.encodeToOggOpus(ShortArray(320), 44_100))
        assertNull(OpusEncoder.encodeToOggOpus(ShortArray(0), 16_000))
        // No MediaCodec exists on the unit-test JVM: availability
        // reads false instead of throwing.
        assertFalse(OpusEncoder.isEncoderAvailable())
    }

    // ---- Response parsing ----

    @Test
    fun oldShapeResponseDefaultsFlagsFalse() {
        val result = CloudAsrProvider.parseCloudAsrResponse(
            "{\"ok\":true,\"text\":\"hello\",\"language\":\"yo\"}"
        )
        assertNotNull(result)
        assertEquals("hello", result?.text)
        assertEquals(VoiceLanguage.YORUBA, result?.detectedLanguage)
        assertFalse(result!!.serverRetried)
        assertFalse(result.serverClean)
        assertFalse(result.usedOpus)
    }

    @Test
    fun newShapeResponseReadsRetriedAndClean() {
        val result = CloudAsrProvider.parseCloudAsrResponse(
            "{\"ok\":true,\"text\":\"buy bitcoin up\",\"language\":\"en\"," +
                "\"retried\":true,\"clean\":false,\"retry\":true,\"speculative\":false," +
                "\"timing\":{\"total_ms\":900,\"upstream_ms\":800,\"provider\":\"gemini\",\"failover\":false}}"
        )
        assertEquals("buy bitcoin up", result?.text)
        assertEquals(VoiceLanguage.ENGLISH, result?.detectedLanguage)
        assertTrue(result!!.serverRetried)
        assertFalse(result.serverClean)
    }

    @Test
    fun retryFieldAloneCountsAsRetried() {
        val result = CloudAsrProvider.parseCloudAsrResponse(
            "{\"ok\":true,\"text\":\"hello\",\"retry\":true,\"clean\":true}"
        )
        assertTrue(result!!.serverRetried)
        assertTrue(result.serverClean)
    }

    @Test
    fun cleanTrueWithNoRetry() {
        val result = CloudAsrProvider.parseCloudAsrResponse(
            "{\"ok\":true,\"text\":\"hello\",\"language\":\"ha\",\"retried\":false,\"retry\":false,\"clean\":true}"
        )
        assertFalse(result!!.serverRetried)
        assertTrue(result.serverClean)
        assertEquals(VoiceLanguage.HAUSA, result.detectedLanguage)
    }

    @Test
    fun nonBooleanFlagsAreIgnored() {
        val result = CloudAsrProvider.parseCloudAsrResponse(
            "{\"ok\":true,\"text\":\"hello\",\"retried\":\"true\",\"clean\":1}"
        )
        assertFalse(result!!.serverRetried)
        assertFalse(result.serverClean)
    }

    @Test
    fun textTrimAndCapUnchanged() {
        val long = "  " + "a".repeat(600) + "  "
        val result = CloudAsrProvider.parseCloudAsrResponse(
            "{\"ok\":true,\"text\":\"$long\"}"
        )
        assertEquals(500, result?.text?.length)
        assertNull(CloudAsrProvider.parseCloudAsrResponse("{\"ok\":true,\"text\":\"   \"}"))
        assertNull(CloudAsrProvider.parseCloudAsrResponse("not json"))
    }

    // ---- WAV builder (unchanged bytes) ----

    @Test
    fun wavHeaderAndSamplesAreExact() {
        val wav = CloudAsrProvider.pcmToWav(shortArrayOf(0, 1, -1, 32767, -32768, 256), 16_000)
        assertEquals(44 + 12, wav.size)
        val header = ByteBuffer.wrap(wav, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
        val riff = ByteArray(4); header.get(riff)
        assertEquals("RIFF", String(riff, Charsets.US_ASCII))
        assertEquals(36 + 12, header.int)
        val wave = ByteArray(4); header.get(wave)
        assertEquals("WAVE", String(wave, Charsets.US_ASCII))
        val fmt = ByteArray(4); header.get(fmt)
        assertEquals("fmt ", String(fmt, Charsets.US_ASCII))
        assertEquals(16, header.int)
        assertEquals(1, header.short.toInt())
        assertEquals(1, header.short.toInt())
        assertEquals(16_000, header.int)
        assertEquals(32_000, header.int)
        assertEquals(2, header.short.toInt())
        assertEquals(16, header.short.toInt())
        val data = ByteArray(4); header.get(data)
        assertEquals("data", String(data, Charsets.US_ASCII))
        assertEquals(12, header.int)
        val expectedSamples = byteArrayOf(
            0x00, 0x00, 0x01, 0x00, 0xFF.toByte(), 0xFF.toByte(),
            0xFF.toByte(), 0x7F, 0x00, 0x80.toByte(), 0x00, 0x01
        )
        assertTrue(expectedSamples.contentEquals(wav.copyOfRange(44, wav.size)))
    }

    @Test
    fun wavOneSecondIs32044Bytes() {
        assertEquals(32_044, CloudAsrProvider.pcmToWav(ShortArray(16_000), 16_000).size)
    }

    // ---- Shared HTTP client ----

    @Test
    fun sharedClientPoolTimeoutsAndPins() {
        val asr = HttpClients.asrClient()
        val api = HttpClients.apiClient()
        assertSame(HttpClients.shared.connectionPool, asr.connectionPool)
        assertSame(HttpClients.shared.connectionPool, api.connectionPool)
        assertSame(HttpClients.shared.dispatcher, asr.dispatcher)
        assertSame(HttpClients.shared.dispatcher, api.dispatcher)

        assertEquals(5_000, HttpClients.shared.connectTimeoutMillis)
        assertEquals(5_000, asr.connectTimeoutMillis)
        assertEquals(12_000, asr.readTimeoutMillis)
        assertEquals(10_000, asr.writeTimeoutMillis)

        assertEquals(8_000, api.connectTimeoutMillis)
        assertEquals(10_000, api.readTimeoutMillis)
        assertEquals(10_000, api.writeTimeoutMillis)

        assertFalse(HttpClients.shared.certificatePinner === CertificatePinner.DEFAULT)
        assertFalse(asr.certificatePinner === CertificatePinner.DEFAULT)
        assertFalse(api.certificatePinner === CertificatePinner.DEFAULT)

        assertEquals(5_000, CloudAsrProvider.CONNECT_TIMEOUT_MS)
        assertEquals(12_000, CloudAsrProvider.READ_TIMEOUT_MS)
        assertEquals(10_000, CloudAsrProvider.WRITE_TIMEOUT_MS)
    }

    @Test
    fun prewarmThrottleLogic() {
        assertTrue(CloudAsrProvider.shouldPrewarm(1_000, 0))
        assertTrue(CloudAsrProvider.shouldPrewarm(31_000, 1_000))
        assertFalse(CloudAsrProvider.shouldPrewarm(30_999, 1_000))
        assertFalse(CloudAsrProvider.shouldPrewarm(500, 1_000))
    }

    // ---- Upload shapes against a local server ----

    private fun testClient(): OkHttpClient =
        OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()

    private fun fakeOgg(): ByteArray = writerWithPackets(listOf(ByteArray(60) { 0x2a }))

    private fun okResponse(body: String): MockResponse =
        MockResponse().setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(body)

    @Test
    fun wavUploadShapeOnOldDevice() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"hello\",\"language\":\"yo\"}"))
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                sdkInt = 28
            )
            val pcm = ShortArray(320) { 100 }
            val result = runBlocking { provider.transcribe(pcm, 16_000, "yo") }
            assertEquals("hello", result?.text)
            assertFalse(result!!.usedOpus)
            val request = server.takeRequest(2, TimeUnit.SECONDS)
            assertNotNull(request)
            assertEquals("POST", request!!.method)
            assertEquals("audio/wav", request.getHeader("Content-Type"))
            assertEquals("yo", request.getHeader("X-Prognos-Language"))
            assertNull(request.getHeader("X-Prognos-Speculative"))
            assertTrue(
                CloudAsrProvider.pcmToWav(pcm, 16_000).contentEquals(request.body.readByteArray())
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun opusUploadShapeWhenEncoderWorks() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                okResponse(
                    "{\"ok\":true,\"text\":\"buy bitcoin up\",\"language\":\"en\"," +
                        "\"clean\":true,\"retried\":false,\"retry\":false}"
                )
            )
            val ogg = fakeOgg()
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                encodeOpus = { _, _ -> ogg },
                opusEncoderAvailable = { true },
                sdkInt = 34
            )
            val result = runBlocking { provider.transcribe(ShortArray(320), 16_000, "") }
            assertEquals("buy bitcoin up", result?.text)
            assertTrue(result!!.usedOpus)
            assertTrue(result.serverClean)
            assertFalse(result.serverRetried)
            val request = server.takeRequest(2, TimeUnit.SECONDS)
            assertEquals("audio/ogg", request!!.getHeader("Content-Type"))
            assertNull(request.getHeader("X-Prognos-Language"))
            assertTrue(ogg.contentEquals(request.body.readByteArray()))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun opusFailureAndExceptionFallBackToWav() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"one\"}"))
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"two\"}"))
            val nullEncoder = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                encodeOpus = { _, _ -> null },
                opusEncoderAvailable = { true },
                sdkInt = 34
            )
            val throwingEncoder = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                encodeOpus = { _, _ -> throw IllegalStateException("codec gone") },
                opusEncoderAvailable = { true },
                sdkInt = 34
            )
            val first = runBlocking { nullEncoder.transcribe(ShortArray(320), 16_000, "") }
            val second = runBlocking { throwingEncoder.transcribe(ShortArray(320), 16_000, "") }
            assertFalse(first!!.usedOpus)
            assertFalse(second!!.usedOpus)
            assertEquals("audio/wav", server.takeRequest(2, TimeUnit.SECONDS)!!.getHeader("Content-Type"))
            assertEquals("audio/wav", server.takeRequest(2, TimeUnit.SECONDS)!!.getHeader("Content-Type"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun forceWavSkipsTheEncoder() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"hello\"}"))
            var encoderCalled = false
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                encodeOpus = { _, _ -> encoderCalled = true; fakeOgg() },
                opusEncoderAvailable = { true },
                sdkInt = 34
            )
            val result = runBlocking {
                provider.transcribe(ShortArray(320), 16_000, "", speculative = false, forceWav = true)
            }
            assertFalse(result!!.usedOpus)
            assertFalse("encoder must not run when WAV is forced", encoderCalled)
            assertEquals("audio/wav", server.takeRequest(2, TimeUnit.SECONDS)!!.getHeader("Content-Type"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun wrongSampleRateFallsBackToWavThroughRealEncoder() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"hello\"}"))
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                encodeOpus = { pcm, rate -> OpusEncoder.encodeToOggOpus(pcm, rate) },
                opusEncoderAvailable = { true },
                sdkInt = 34
            )
            val result = runBlocking { provider.transcribe(ShortArray(160), 8_000, "") }
            assertFalse(result!!.usedOpus)
            val request = server.takeRequest(2, TimeUnit.SECONDS)
            assertEquals("audio/wav", request!!.getHeader("Content-Type"))
            val wav = request.body.readByteArray()
            assertEquals(8_000, ByteBuffer.wrap(wav, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun speculativeHeaderIsSent() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"hello\"}"))
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                sdkInt = 28
            )
            runBlocking { provider.transcribe(ShortArray(320), 16_000, "", speculative = true) }
            assertEquals("1", server.takeRequest(2, TimeUnit.SECONDS)!!.getHeader("X-Prognos-Speculative"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failuresReturnNull() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(502).setBody("{\"ok\":false}"))
            server.enqueue(okResponse("{\"ok\":true,\"text\":\"\"}"))
            server.enqueue(okResponse("not json"))
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                sdkInt = 28
            )
            assertNull(runBlocking { provider.transcribe(ShortArray(320), 16_000, "") })
            assertNull(runBlocking { provider.transcribe(ShortArray(320), 16_000, "") })
            assertNull(runBlocking { provider.transcribe(ShortArray(320), 16_000, "") })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun igboAndEmptyAudioNeverReachTheNetwork() {
        val server = MockWebServer()
        server.start()
        try {
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                sdkInt = 34
            )
            assertNull(runBlocking { provider.transcribe(ShortArray(320), 16_000, "ig") })
            assertNull(runBlocking { provider.transcribe(ShortArray(0), 16_000, "") })
            assertNull(runBlocking { provider.transcribe(ShortArray(320), 0, "") })
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun prewarmFiresOneGetPerInterval() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(405))
            val provider = CloudAsrProvider(
                proxyUrl = server.url("/asr.php").toString(),
                client = testClient(),
                sdkInt = 34
            )
            provider.prewarm()
            val deadline = System.currentTimeMillis() + 2_000
            while (server.requestCount == 0 && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertEquals(1, server.requestCount)
            val request = server.takeRequest(2, TimeUnit.SECONDS)
            assertEquals("GET", request!!.method)
            assertEquals("/asr.php", request.path)
            provider.prewarm()
            Thread.sleep(300)
            assertEquals("second prewarm inside 30s must not fire", 1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
