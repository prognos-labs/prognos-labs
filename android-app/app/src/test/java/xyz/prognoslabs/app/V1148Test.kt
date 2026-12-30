package xyz.prognoslabs.app

import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.CertificatePins
import xyz.prognoslabs.app.data.ClientOrderIds
import xyz.prognoslabs.app.data.OrderFillOutcome
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.VoiceConfirmation
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceQuestion
import xyz.prognoslabs.app.data.buildPlaceOrderBody
import xyz.prognoslabs.app.data.cleanRecognizedText
import xyz.prognoslabs.app.data.isAcceptableLinkedReturn
import xyz.prognoslabs.app.data.isLinkedReturnUrl
import xyz.prognoslabs.app.data.normalizedWalletAddress
import xyz.prognoslabs.app.data.normalizeHeard
import xyz.prognoslabs.app.data.orderAmountError
import xyz.prognoslabs.app.data.orderAmountErrorForBalance
import xyz.prognoslabs.app.data.orderFillOutcome
import xyz.prognoslabs.app.data.orderResultFromJson
import xyz.prognoslabs.app.data.parseConfirmation
import xyz.prognoslabs.app.data.parseConfirmationForOrder
import xyz.prognoslabs.app.data.parseLinkedReturn
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.spokenSide
import xyz.prognoslabs.app.data.trimVoicedPcm
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.voice.CloudAsrProvider
import xyz.prognoslabs.app.voice.SpeechModelManager
import xyz.prognoslabs.app.voice.VoiceGate

/**
 * v1.1.48: the audit fix build. Voice side logic (last word wins,
 * negation flips, a sell verb with an Up side asks instead of
 * trading), the spoken yes parsed in the order language, price
 * and chart routing, gentler capture trim and gate, order truth
 * (no order id is a failure, fills are proven before success
 * wording), one client order id per confirmed intent, amount
 * validation before the biometric prompt, certificate pinning,
 * and the Solana address case fix.
 */
class V1148Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btcWindow = testMarket(
        "btc-dec1-630", "Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", "btc"
    )
    private val btc95k = testMarket("btc-95k", "Will BTC close above 95k?", "btc")
    private val markets = listOf(btcWindow)

    private fun mainRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile
        }
        return dir
    }

    private fun readSource(relative: String): String =
        File(mainRoot(), relative).readText()

    private val gson = Gson()
    private fun json(text: String): JsonObject = gson.fromJson(text, JsonObject::class.java)

    @Test
    fun versionIs1148() {
        assertEquals(91, BuildConfig.VERSION_CODE)
        assertEquals("1.1.81", BuildConfig.VERSION_NAME)
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    // ---- Side logic: last word wins, negation flips ----

    @Test
    fun lastSideWordWins() {
        val vocab = vocabFor(VoiceLanguage.ENGLISH)
        assertEquals(TradeSide.UP, spokenSide("down up", vocab, VoiceLanguage.ENGLISH))
        assertEquals(TradeSide.DOWN, spokenSide("up down", vocab, VoiceLanguage.ENGLISH))
        assertEquals(TradeSide.UP, spokenSide("up", vocab, VoiceLanguage.ENGLISH))
        assertNull(spokenSide("bitcoin", vocab, VoiceLanguage.ENGLISH))
    }

    @Test
    fun negationFlipsTheSideWord() {
        val vocab = vocabFor(VoiceLanguage.ENGLISH)
        assertEquals(TradeSide.UP, spokenSide("up not down", vocab, VoiceLanguage.ENGLISH))
        assertEquals(TradeSide.DOWN, spokenSide("down not up", vocab, VoiceLanguage.ENGLISH))
        assertEquals(TradeSide.UP, spokenSide("no down", vocab, VoiceLanguage.ENGLISH))
        assertEquals(TradeSide.DOWN, spokenSide("not up", vocab, VoiceLanguage.ENGLISH))
    }

    @Test
    fun negatedOrderTradesTheSettledSide() {
        val up = parseVoiceUtterance("Buy 50 Bitcoin up not down", markets)
        assertTrue("Expected an Order, got $up", up is VoiceParseResult.Order)
        assertEquals(TradeSide.UP, (up as VoiceParseResult.Order).order.side)
        val down = parseVoiceUtterance("Buy 50 Bitcoin down not up", markets)
        assertTrue("Expected an Order, got $down", down is VoiceParseResult.Order)
        assertEquals(TradeSide.DOWN, (down as VoiceParseResult.Order).order.side)
    }

    @Test
    fun sellWithUpSideAsksInsteadOfTrading() {
        val parsed = parseVoiceUtterance("Sell 50 Yes on Bitcoin", markets)
        assertTrue("Sell plus Up must clarify, got $parsed", parsed is VoiceParseResult.AskAgain)
        val ask = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).clarifySellUp, ask.message)
        assertNull(ask.pending?.side)
        assertEquals(50.0, ask.pending?.amountUsd ?: 0.0, 0.0)
        // The one-word answer completes the order the clarify
        // question described: buying No with the carried amount.
        val answered = parseVoiceUtterance("No", markets, pending = ask.pending)
        assertTrue("Expected an Order, got $answered", answered is VoiceParseResult.Order)
        val order = (answered as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(50.0, order.amountUsd, 0.0)
        assertTrue(order.readback.contains("Buy 50 No"))
    }

    @Test
    fun buyWithDownSideStaysAValidOrder() {
        val parsed = parseVoiceUtterance("Buy 50 Bitcoin down", markets)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertTrue(order.readback.contains("Buy 50 No"))
    }

    @Test
    fun underMinimumAmountAsksForMore() {
        val parsed = parseVoiceUtterance("Buy 2 Bitcoin up", markets)
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        val ask = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).minAmountNote, ask.message)
        assertEquals(50.0, ask.pending?.suggestedAmountUsd ?: 0.0, 0.0)
    }

    // ---- Confirm parsing in the order language ----

    @Test
    fun yorubaYesConfirmsUnderEnglishSettings() {
        assertEquals(
            VoiceConfirmation.YES,
            parseConfirmationForOrder(listOf("beeni"), VoiceLanguage.YORUBA, VoiceLanguage.ENGLISH)
        )
        assertEquals(
            VoiceConfirmation.NO,
            parseConfirmationForOrder(listOf("rara"), VoiceLanguage.YORUBA, VoiceLanguage.ENGLISH)
        )
        // The old path parsed in the Settings language only, so the
        // same answer was unclear and the order never confirmed.
        assertEquals(VoiceConfirmation.UNCLEAR, parseConfirmation("beeni", VoiceLanguage.ENGLISH))
    }

    @Test
    fun aNoInAnyLanguageWinsOverYes() {
        assertEquals(
            VoiceConfirmation.NO,
            parseConfirmationForOrder(listOf("yes", "rara"), VoiceLanguage.YORUBA, VoiceLanguage.ENGLISH)
        )
        assertEquals(
            VoiceConfirmation.UNCLEAR,
            parseConfirmationForOrder(listOf("bitcoin"), VoiceLanguage.YORUBA, VoiceLanguage.ENGLISH)
        )
    }

    // ---- Price before balance, chart navigation ----

    @Test
    fun yorubaPriceQuestionAnswersPriceNotBalance() {
        val price = parseVoiceUtterance("Elo lo nibe Bitcoin", markets, null, VoiceLanguage.YORUBA)
        assertTrue("Expected a Question, got $price", price is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Price("BTC"), (price as VoiceParseResult.Question).question)
        val balance = parseVoiceUtterance("Elo lo wa ninu wallet mi", markets, null, VoiceLanguage.YORUBA)
        assertTrue("Expected a Question, got $balance", balance is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Balance, (balance as VoiceParseResult.Question).question)
    }

    @Test
    fun chartWordsNavigateToTheMarket() {
        val yoruba = parseVoiceUtterance("Ba mi wo chart lori Bitcoin", markets, null, VoiceLanguage.YORUBA)
        assertTrue("Expected Navigate, got $yoruba", yoruba is VoiceParseResult.Navigate)
        assertTrue((yoruba as VoiceParseResult.Navigate).route.startsWith("market/"))
        val portuguese = parseVoiceUtterance("Olha o chart do Bitcoin", markets, null, VoiceLanguage.PORTUGUESE)
        assertTrue("Expected Navigate, got $portuguese", portuguese is VoiceParseResult.Navigate)
        val english = parseVoiceUtterance("Show me the Bitcoin chart", markets)
        assertTrue("Expected Navigate, got $english", english is VoiceParseResult.Navigate)
        val bare = parseVoiceUtterance("Bitcoin chart", markets)
        assertTrue("Expected Navigate, got $bare", bare is VoiceParseResult.Navigate)
    }

    // ---- Numbers: decimal comma, whole-number market match ----

    @Test
    fun decimalCommaIsOneNumber() {
        assertTrue(normalizeHeard("buy 25,5 yes on bitcoin").contains("25.5"))
        assertTrue(normalizeHeard("above 90,000").contains("90,000"))
        val parsed = parseVoiceUtterance("Buy 25,5 Bitcoin up", markets)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        assertEquals(25.5, (parsed as VoiceParseResult.Order).order.amountUsd, 0.0)
    }

    @Test
    fun amountFiveIsNotThe95kMarketNumber() {
        val parsed = parseVoiceUtterance("Buy Bitcoin 5 up", listOf(btc95k))
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        assertEquals(5.0, (parsed as VoiceParseResult.Order).order.amountUsd, 0.0)
    }

    // ---- Capture trim and gate ----

    @Test
    fun trimKeepsSoftLeadingWords() {
        // 0.5s silence, 0.3s soft speech, 0.5s loud speech, 0.5s
        // silence. The old threshold (a quarter of the peak) cut
        // the soft part; the gentler threshold keeps it.
        val pcm = ShortArray(8000 + 4800 + 8000 + 8000)
        for (i in 8000 until 12800) pcm[i] = 3000
        for (i in 12800 until 20800) pcm[i] = 20000
        val trimmed = trimVoicedPcm(pcm, 16_000)
        assertTrue("Trimmed clip must keep the soft words, size ${trimmed.size}", trimmed.size > 21000)
        val firstSoft = trimmed.indexOfFirst { it.toInt() == 3000 }
        assertTrue("Soft speech must survive near the start, at $firstSoft", firstSoft in 0 until 6000)
    }

    @Test
    fun steadyFanNoiseNeverCountsAsSpeech() {
        val gate = VoiceGate()
        var now = 0L
        for (rms in listOf(100.0, 100.0, 100.0, 800.0, 810.0, 795.0, 805.0, 800.0, 810.0, 795.0, 805.0)) {
            gate.onFrame(rms, now, now)
            now += 100L
        }
        assertFalse(gate.speechHeard)
    }

    @Test
    fun softVaryingSpeechIsHeard() {
        val gate = VoiceGate()
        var now = 0L
        for (rms in listOf(100.0, 100.0, 100.0, 500.0, 560.0, 510.0, 570.0)) {
            gate.onFrame(rms, now, now)
            now += 100L
        }
        assertTrue(gate.speechHeard)
    }

    @Test
    fun silenceHallucinationsAreDropped() {
        assertNull(cleanRecognizedText("Thanks for watching."))
        assertNull(cleanRecognizedText("Please subscribe."))
        val kept = cleanRecognizedText("Buy 50 yes on bitcoin. Thanks for watching.")
        assertNotNull(kept)
        assertTrue(kept!!.contains("Buy 50 yes on bitcoin"))
        assertFalse(kept.contains("watching"))
    }

    // ---- Amount validation ----

    @Test
    fun amountValidationRejectsNonNumbers() {
        assertNotNull(orderAmountError("NaN"))
        assertNotNull(orderAmountError("Infinity"))
        assertNotNull(orderAmountError("-Infinity"))
        assertNotNull(orderAmountError("1e5"))
        assertNotNull(orderAmountError(""))
        assertNotNull(orderAmountError("0"))
        assertNotNull(orderAmountError("-5"))
        assertNull(orderAmountError("10.00"))
        assertNull(orderAmountError("5"))
    }

    @Test
    fun amountValidationChecksMinimumAndBalance() {
        assertEquals("Minimum trade is 3 USDT.", orderAmountErrorForBalance("2", 100.0))
        assertEquals(
            "That amount is above your trading balance.",
            orderAmountErrorForBalance("50", 20.0)
        )
        assertNull(orderAmountErrorForBalance("50", 100.0))
        assertNull(orderAmountErrorForBalance("50", null))
        // Close orders sell shares: no minimum, no balance check.
        assertNull(orderAmountErrorForBalance("3", 0.0, isClose = true))
    }

    // ---- Client order id ----

    @Test
    fun clientOrderIdIsStablePerIntent() {
        var next = 0
        val ids = ClientOrderIds { "id-${++next}" }
        val first = ids.idFor("m1|tok|UP|50")
        assertEquals(first, ids.idFor("m1|tok|UP|50"))
        assertTrue(ids.idFor("m1|tok|UP|60") != first)
        ids.clear()
        assertTrue(ids.idFor("m1|tok|UP|60") != first)
    }

    @Test
    fun placeOrderBodyCarriesTheClientOrderId() {
        val withId = buildPlaceOrderBody("0xabc", "sess", "tok", TradeSide.UP, "50", "prognos-1")
        assertEquals("prognos-1", withId["client_order_id"])
        val without = buildPlaceOrderBody("0xabc", "sess", "tok", TradeSide.UP, "50")
        assertFalse(without.containsKey("client_order_id"))
    }

    // ---- Order truth ----

    @Test
    fun replyWithoutOrderIdIsAFailure() {
        val result = orderResultFromJson(json("""{"code":0}"""))
        assertNotNull(result.error)
        assertTrue(result.ambiguous)
        assertEquals(OrderFillOutcome.FAILED, orderFillOutcome(result))
        val bareId = orderResultFromJson(json("""{"id":"x"}"""))
        assertNotNull("A bare id is not a recognised order id", bareId.error)
    }

    @Test
    fun zeroFillIsANoFill() {
        val result = orderResultFromJson(json("""{"order_id":"abc","filled_size":"0"}"""))
        assertNull(result.error)
        assertEquals(OrderFillOutcome.NO_FILL, orderFillOutcome(result))
    }

    @Test
    fun filledReplyReadsAsFilled() {
        val result = orderResultFromJson(json("""{"data":{"order_id":"abc","filled_size":"12.5"}}"""))
        assertEquals("abc", result.orderId)
        assertEquals(12.5, result.filledSize ?: 0.0, 0.0)
        assertEquals(OrderFillOutcome.FILLED, orderFillOutcome(result))
        val partial = orderResultFromJson(
            json("""{"order_id":"abc","filled_size":"3","status":"cancelled"}""")
        )
        assertEquals(OrderFillOutcome.PARTIAL, orderFillOutcome(partial))
        val accepted = orderResultFromJson(json("""{"order_id":"abc"}"""))
        assertEquals(OrderFillOutcome.ACCEPTED_UNCONFIRMED, orderFillOutcome(accepted))
    }

    // ---- Wallet addresses ----

    @Test
    fun solanaCaseIsPreserved() {
        val solana = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
        val session = "a".repeat(64)
        assertTrue(isAcceptableLinkedReturn(session, solana, solana, null))
        assertFalse(
            isAcceptableLinkedReturn(session, solana.replaceFirst("K", "k"), solana, null)
        )
        assertEquals(solana, normalizedWalletAddress(solana))
        val evm = "0x1234567890ABCDEF1234567890abcdef12345678"
        assertTrue(isAcceptableLinkedReturn(session, evm.lowercase(), evm, null))
        assertEquals(evm.lowercase(), normalizedWalletAddress(evm))
    }

    @Test
    fun linkedReturnSlashFragmentFormParses() {
        val session = "b".repeat(64)
        val address = "0x1234567890abcdef1234567890abcdef12345678"
        val url = "https://prognoslabs.xyz/linked/#session=$session&address=$address?x=1"
        assertTrue(isLinkedReturnUrl(url))
        val parsed = parseLinkedReturn(url)
        assertEquals(session, parsed.session)
        assertEquals(address, parsed.address)
    }

    // ---- Model hash, pins, timeouts ----

    @Test
    fun sameSizeCorruptModelIsReplaced() {
        runBlocking {
            val good = "good-model-bytes".toByteArray()
            val corrupt = "bad!-model-bytes".toByteArray()
            assertEquals(good.size, corrupt.size)
            val dir = File(System.getProperty("java.io.tmpdir"), "v1148-model-${System.nanoTime()}")
            val modelDir = File(dir, "speech")
            modelDir.mkdirs()
            File(modelDir, SpeechModelManager.MODEL_FILE_NAME).writeBytes(corrupt)
            val manager = SpeechModelManager(
                dir,
                bundledModel = { good.inputStream() },
                expectedSizeBytes = good.size.toLong(),
                expectedSha256 = SpeechModelManager.sha256Hex(good)
            )
            assertTrue(manager.ensureModel())
            assertTrue(manager.modelFile.readBytes().contentEquals(good))
            dir.deleteRecursively()
        }
    }

    @Test
    fun certificatePinsCoverBothRoots() {
        assertTrue(CertificatePins.PINS.contains("sha256/C5+lpZ7tcVwmwQIMcRtPbsQtWLABXhQzejna0wHFr8M="))
        assertTrue(CertificatePins.PINS.contains("sha256/diGVwiVYbubAI3RW4hB9xU8e/CH2GnkuvVFZE8zmgzI="))
        val nsc = readSource("app/src/main/res/xml/network_security_config.xml")
        assertTrue(nsc.contains("C5+lpZ7tcVwmwQIMcRtPbsQtWLABXhQzejna0wHFr8M="))
        assertTrue(nsc.contains("diGVwiVYbubAI3RW4hB9xU8e/CH2GnkuvVFZE8zmgzI="))
        val proguard = readSource("app/proguard-rules.pro")
        assertTrue(proguard.contains("xyz.prognoslabs.app.data.**"))
    }

    @Test
    fun cloudTimeoutsMatchTheWatchdog() {
        // v1.1.52: the read limit is 12s (server budget 7s plus
        // upload), still inside the 35s watchdog.
        assertEquals(12_000, CloudAsrProvider.READ_TIMEOUT_MS)
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("delay(35_000L)"))
        assertTrue(vm.contains("Event.Transcribing"))
        val engine = readSource("app/src/main/java/xyz/prognoslabs/app/ui/VoiceEngine.kt")
        assertTrue(engine.contains("transcribeCapturedOnDevice(pcm)"))
        assertTrue(engine.contains("shortAnswer = shortAnswer"))
    }
}
