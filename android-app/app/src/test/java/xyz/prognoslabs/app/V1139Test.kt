package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.TradeVerb
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.39: the bare-number answer to "how much?". After the v1.1.38
 * fix, the app asks for the amount instead of inventing 6.3 from
 * the time, and suggests 50. The most natural answer to that
 * question is just the number: "50". Before this it fell to the
 * question path and died, so the order never completed. Only "yes"
 * to the suggested amount worked.
 *
 * Fix: in resolvePendingAnswer, when the market is already settled
 * (marketId set) and the amount is still missing, a bare number is
 * the amount. Times and dates can never land here, a price word
 * ("above 50") is a limit, and a different coin named in the
 * answer is a new order for the main path.
 */
class V1139Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btc630 = testMarket(
        "btc-dec1-630", "Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", "btc"
    )
    private val btc625 = testMarket(
        "btc-dec1-625", "Bitcoin Up or Down - December 1, 6:25PM-6:30PM ET", "btc"
    )
    private val twoWindows = listOf(btc630, btc625)
    private val oneWindow = listOf(btc630)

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

    @Test
    fun versionIs1139() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    /** The state the app leaves after asking "how much?" for one market. */
    private fun amountPending() = PendingDisambiguation(
        asset = "BTC",
        side = TradeSide.DOWN,
        amountUsd = null,
        candidateIds = listOf("btc-dec1-630"),
        suggestedAmountUsd = 50.0,
        marketId = "btc-dec1-630",
        verb = TradeVerb.BUY
    )

    private fun timePending() = PendingDisambiguation(
        asset = "BTC",
        side = TradeSide.DOWN,
        amountUsd = null,
        candidateIds = listOf("btc-dec1-630", "btc-dec1-625"),
        verb = TradeVerb.BUY
    )

    @Test
    fun bareNumberCompletesTheOrder() {
        val parsed = parseVoiceUtterance("50", oneWindow, null, VoiceLanguage.ENGLISH, amountPending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-dec1-630", order.marketId)
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(50.0, order.amountUsd, 0.0)
        assertEquals(TradeVerb.BUY, order.verb)
        assertEquals("Buy 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun bareNumberWordCompletesTheOrder() {
        val parsed = parseVoiceUtterance("fifty", oneWindow, null, VoiceLanguage.ENGLISH, amountPending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(50.0, order.amountUsd, 0.0)
        assertEquals("Buy 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun bareNumberWithDollarsCompletesTheOrder() {
        val parsed = parseVoiceUtterance("50 dollars", oneWindow, null, VoiceLanguage.ENGLISH, amountPending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(50.0, order.amountUsd, 0.0)
    }

    @Test
    fun bareNumberWhileAskingTimeDoesNotComplete() {
        val parsed = parseVoiceUtterance("50", twoWindows, null, VoiceLanguage.ENGLISH, timePending())
        assertTrue("Expected no Order, got $parsed", parsed !is VoiceParseResult.Order)
    }

    @Test
    fun bareTimeIsNotTheAmountAnswer() {
        val parsed = parseVoiceUtterance("6:30", oneWindow, null, VoiceLanguage.ENGLISH, amountPending())
        assertTrue("Expected no Order, got $parsed", parsed !is VoiceParseResult.Order)
    }

    @Test
    fun bareZeroAsksAgain() {
        val parsed = parseVoiceUtterance("0", oneWindow, null, VoiceLanguage.ENGLISH, amountPending())
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
    }

    @Test
    fun fullFlowBareNumberCompletes() {
        val first = parseVoiceUtterance("Buy Bitcoin down", twoWindows)
        assertTrue("Expected AskAgain, got $first", first is VoiceParseResult.AskAgain)
        val timePendingResult = (first as VoiceParseResult.AskAgain).pending
        val second = parseVoiceUtterance("6:30 p.m.", twoWindows, null, VoiceLanguage.ENGLISH, timePendingResult)
        assertTrue("Expected AskAgain, got $second", second is VoiceParseResult.AskAgain)
        val amountPendingResult = (second as VoiceParseResult.AskAgain).pending
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askAmount, (second as VoiceParseResult.AskAgain).message)
        assertEquals("btc-dec1-630", amountPendingResult?.marketId)
        val third = parseVoiceUtterance("50", twoWindows, null, VoiceLanguage.ENGLISH, amountPendingResult)
        assertTrue("Expected an Order, got $third", third is VoiceParseResult.Order)
        val order = (third as VoiceParseResult.Order).order
        assertEquals(50.0, order.amountUsd, 0.0)
        assertEquals("Buy 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun sameCoinNumberCompletes() {
        val parsed = parseVoiceUtterance("Bitcoin 50", oneWindow, null, VoiceLanguage.ENGLISH, amountPending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(50.0, order.amountUsd, 0.0)
    }

    @Test
    fun yorubaBareNumberCompletes() {
        val parsed = parseVoiceUtterance("50", oneWindow, null, VoiceLanguage.YORUBA, amountPending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(50.0, order.amountUsd, 0.0)
        assertEquals("Ra 50 No lori Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }
}
