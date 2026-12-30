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
 * v1.1.38: two faults from Flint's 1 Dec phone video, in the exact
 * flow he recorded. He said "Buy Bitcoin down", answered the
 * which-time question with "6:30 p.m.", and the app read back
 * "Sell 6.3 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM
 * ET". Two faults in one line: the time 6:30 became the amount
 * 6.3, although he never said any amount, and the verb flipped
 * from Buy to Sell, although he said Buy.
 *
 * Fix A: a clock time is never an amount. The recognizer writes
 * times dotted ("6.30pm"), so the number reads as a decimal
 * (6.3); the amount fallback in the pending answer and in the
 * main parse now skips numbers that sit inside a time, the way
 * the v1.1.35 date fix skips numbers next to a month name.
 *
 * Fix B: the read-back verb follows the verb the user said. The
 * verb travels with the order and with the pending question, so
 * "Buy Bitcoin down" reads back as "Buy ... No" and "Sell
 * Bitcoin" still reads back as "Sell ... No". Opening a position
 * always buys a contract; only the word "sell" makes it a sale.
 */
class V1138Test {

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
    fun versionIs1138() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    private fun buyDownPending() = PendingDisambiguation(
        asset = "BTC",
        side = TradeSide.DOWN,
        amountUsd = null,
        candidateIds = listOf("btc-dec1-630", "btc-dec1-625"),
        verb = TradeVerb.BUY
    )

    @Test
    fun timeAnswerIsNeverTheAmount() {
        val parsed = parseVoiceUtterance("6:30 p.m.", twoWindows, null, VoiceLanguage.ENGLISH, buyDownPending())
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        val again = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askAmount, again.message)
        assertEquals(TradeSide.DOWN, again.pending?.side)
        assertEquals(TradeVerb.BUY, again.pending?.verb)
    }

    @Test
    fun dottedTimeIsNeverTheAmount() {
        val parsed = parseVoiceUtterance("6.30", twoWindows, null, VoiceLanguage.ENGLISH, buyDownPending())
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        val again = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askAmount, again.message)
    }

    @Test
    fun timeAnswerWithAmountReadsBackBuy() {
        val parsed = parseVoiceUtterance("6:30 p.m. 50", twoWindows, null, VoiceLanguage.ENGLISH, buyDownPending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-dec1-630", order.marketId)
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(50.0, order.amountUsd, 0.0)
        assertEquals(TradeVerb.BUY, order.verb)
        assertEquals("Buy 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun buyDownReadsBackBuyNotSell() {
        val parsed = parseVoiceUtterance("Buy Bitcoin down 50", oneWindow)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(TradeVerb.BUY, order.verb)
        assertEquals("Buy 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun sellStillReadsBackSell() {
        // Voice intent fix (Daniel's rule: never guess a trade): the
        // side must be said, so the phrase names it. A verb with no
        // direction word now asks up or down instead of guessing.
        val parsed = parseVoiceUtterance("Sell Bitcoin 50 No", oneWindow)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(TradeVerb.SELL, order.verb)
        assertEquals("Sell 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun oneTurnTimeIsNeverTheAmount() {
        // Voice intent fix (Daniel's rule: never guess a
        // trade): the side is said, so the missing amount is
        // the question that remains.
        val parsed = parseVoiceUtterance("Buy Bitcoin up 6.30", twoWindows)
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        val again = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askAmount, again.message)
    }

    @Test
    fun buyDownKeepsVerbThroughPending() {
        val first = parseVoiceUtterance("Buy Bitcoin down", twoWindows)
        assertTrue("Expected AskAgain, got $first", first is VoiceParseResult.AskAgain)
        val pending = (first as VoiceParseResult.AskAgain).pending
        assertEquals("BTC", pending?.asset)
        assertEquals(TradeSide.DOWN, pending?.side)
        assertEquals(TradeVerb.BUY, pending?.verb)
        val second = parseVoiceUtterance("6:30 p.m. 50", twoWindows, null, VoiceLanguage.ENGLISH, pending)
        assertTrue("Expected an Order, got $second", second is VoiceParseResult.Order)
        val order = (second as VoiceParseResult.Order).order
        assertEquals("Buy 50 No on Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun yorubaBuyDownReadsBackRa() {
        val parsed = parseVoiceUtterance("Ra Bitcoin isale 50", oneWindow, null, VoiceLanguage.YORUBA)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(TradeVerb.BUY, order.verb)
        assertEquals("Ra 50 No lori Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }

    @Test
    fun filipinoBuyDownReadsBackBumili() {
        val parsed = parseVoiceUtterance("Bumili Bitcoin baba 50", oneWindow, null, VoiceLanguage.FILIPINO)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(TradeVerb.BUY, order.verb)
        assertEquals("Bumili 50 Hindi sa Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", order.readback)
    }
}
