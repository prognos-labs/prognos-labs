package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.platformAnswer
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.42: Flint's Yoruba phone test (1 Dec, v1.1.41) said "Sole si
 * tradi Ethereum" ("Enter a trade on Ethereum"). The app wrote
 * "Wallis, C-Trade, Ethereum" and answered with the settlement
 * explainer instead of starting a trade. Three faults, all in the
 * parser, none in the recognizer:
 *
 * 1. The Yoruba settlement trigger "ere" (reward) matched as a
 * substring inside "ethereum", so every Ethereum turn in Yoruba
 * came back with the 30-day settlement explainer. Short triggers
 * now match whole words.
 * 2. "trade" was not a Yoruba trade word, so the order verb was
 * invisible and the turn fell to the question path. Yoruba now
 * lists the "trade" loanword, like Spanish and Filipino already do.
 * 3. A trade verb with a named coin and nothing else was sent to
 * the question path by the v1.1.29 gate. It now starts the order
 * by asking up or down, and a side-only answer ("down") carries
 * the order instead of dying with "say it again".
 *
 * The recognizer fault (the cloud recognizer hearing Yoruba as
 * English words) is unchanged: the "yo" language hint is already
 * sent by asr.php v5, and hearing Yoruba better needs the planned
 * recognizer swap, which is gated on the paid-key decision. This fix makes the app do the right
 * thing with the words it does hear.
 */
class V1142Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val ethSingle = testMarket("eth-above-60k", "Will ETH close above 60k?", "eth")
    private val eth630 = testMarket(
        "eth-dec1-630", "Ethereum Up or Down - December 1, 6:30PM-6:35PM ET", "eth"
    )
    private val eth635 = testMarket(
        "eth-dec1-635", "Ethereum Up or Down - December 1, 6:35PM-6:40PM ET", "eth"
    )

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
    fun versionIs1142() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    /** Flint's exact turn: the misheard Yoruba order asks up or down. */
    @Test
    fun yorubaTradeEthereumAsksSide() {
        val result = parseVoiceUtterance(
            "Wallis, C-Trade, Ethereum", listOf(ethSingle),
            language = VoiceLanguage.YORUBA
        )
        assertTrue(result is VoiceParseResult.AskAgain)
        val ask = result as VoiceParseResult.AskAgain
        assertEquals("ETH", ask.pending?.asset)
        assertNull(ask.pending?.side)
        assertTrue(ask.pending?.candidateIds?.contains(ethSingle.id) == true)
    }

    /** "ethereum" must never again trigger the settlement explainer. */
    @Test
    fun yorubaEthereumDoesNotTriggerSettlement() {
        assertNull(platformAnswer("wallis, c-trade, ethereum", VoiceLanguage.YORUBA))
        assertNull(platformAnswer("ethereum", VoiceLanguage.YORUBA))
    }

    /** A real settlement question in Yoruba still gets the answer. */
    @Test
    fun yorubaSettlementQuestionStillAnswers() {
        val answer = platformAnswer("nigbawo ni a n san ere", VoiceLanguage.YORUBA)
        assertTrue(answer != null && answer.contains("ọjọ 30"))
    }

    /** The full Yoruba order completes: side, then amount, then read-back. */
    @Test
    fun yorubaTradeEthereumCompletes() {
        val first = parseVoiceUtterance(
            "Wallis, C-Trade, Ethereum", listOf(ethSingle),
            language = VoiceLanguage.YORUBA
        ) as VoiceParseResult.AskAgain
        val second = parseVoiceUtterance(
            "down", listOf(ethSingle),
            language = VoiceLanguage.YORUBA, pending = first.pending
        )
        assertTrue(second is VoiceParseResult.AskAgain)
        val askAmount = second as VoiceParseResult.AskAgain
        assertEquals(TradeSide.DOWN, askAmount.pending?.side)
        assertEquals(ethSingle.id, askAmount.pending?.marketId)
        val third = parseVoiceUtterance(
            "50", listOf(ethSingle),
            language = VoiceLanguage.YORUBA, pending = askAmount.pending
        )
        assertTrue(third is VoiceParseResult.Order)
        val order = (third as VoiceParseResult.Order).order
        assertEquals(ethSingle.id, order.marketId)
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(50.0, order.amountUsd, 0.001)
        assertEquals("Ra 50 No lori ETH close above 60k", order.readback)
    }

    /** Side and amount in one breath complete the order at once. */
    @Test
    fun yorubaSideAndAmountInOneBreath() {
        val first = parseVoiceUtterance(
            "Wallis, C-Trade, Ethereum", listOf(ethSingle),
            language = VoiceLanguage.YORUBA
        ) as VoiceParseResult.AskAgain
        val result = parseVoiceUtterance(
            "down 50", listOf(ethSingle),
            language = VoiceLanguage.YORUBA, pending = first.pending
        )
        assertTrue(result is VoiceParseResult.Order)
        val order = (result as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(50.0, order.amountUsd, 0.001)
    }

    /** With two windows open, the side answer asks which time. */
    @Test
    fun yorubaTwoWindowsAskWhichTime() {
        val markets = listOf(eth630, eth635)
        val first = parseVoiceUtterance(
            "Wallis, C-Trade, Ethereum", markets,
            language = VoiceLanguage.YORUBA
        ) as VoiceParseResult.AskAgain
        val second = parseVoiceUtterance(
            "down", markets,
            language = VoiceLanguage.YORUBA, pending = first.pending
        )
        assertTrue(second is VoiceParseResult.AskAgain)
        val askTime = second as VoiceParseResult.AskAgain
        assertTrue(askTime.message.contains("Akoko wo?"))
        assertEquals(TradeSide.DOWN, askTime.pending?.side)
        val third = parseVoiceUtterance(
            "6:35", markets,
            language = VoiceLanguage.YORUBA, pending = askTime.pending
        )
        assertTrue(third is VoiceParseResult.AskAgain)
        val askAmount = third as VoiceParseResult.AskAgain
        assertEquals(eth635.id, askAmount.pending?.marketId)
        val fourth = parseVoiceUtterance(
            "50", markets,
            language = VoiceLanguage.YORUBA, pending = askAmount.pending
        )
        assertTrue(fourth is VoiceParseResult.Order)
        assertEquals(eth635.id, (fourth as VoiceParseResult.Order).order.marketId)
    }

    /** The same verb-only order in English asks up or down too. */
    @Test
    fun englishTradeEthereumAsksSide() {
        val result = parseVoiceUtterance(
            "Trade Ethereum", listOf(ethSingle),
            language = VoiceLanguage.ENGLISH
        )
        assertTrue(result is VoiceParseResult.AskAgain)
        assertEquals("ETH", (result as VoiceParseResult.AskAgain).pending?.asset)
    }

    /** A real question still gets an answer, never an order question. */
    @Test
    fun englishQuestionStartersStayQuestions() {
        val canTrade = parseVoiceUtterance(
            "Can I trade Ethereum", listOf(ethSingle),
            language = VoiceLanguage.ENGLISH
        )
        assertTrue(canTrade is VoiceParseResult.Question)
        val isOpen = parseVoiceUtterance(
            "Is trading open", listOf(ethSingle),
            language = VoiceLanguage.ENGLISH
        )
        assertTrue(isOpen is VoiceParseResult.Question)
    }

    /** A named coin with no market open says so instead of guessing. */
    @Test
    fun tradeWithNoMarketOpenSaysSo() {
        val result = parseVoiceUtterance(
            "Trade Dogecoin", listOf(ethSingle),
            language = VoiceLanguage.YORUBA
        )
        assertTrue(result is VoiceParseResult.AskAgain)
        assertTrue((result as VoiceParseResult.AskAgain).message.contains("DOGE"))
        assertFalse(result.message.contains("ọjọ 30"))
    }

    /** "Can I trade" in any language stays a question, never an order.
     * These do not start with a question word in their language, so
     * only the canTradePhrases guard keeps them on the question path. */
    @Test
    fun canITradeStaysAQuestion() {
        val portuguese = parseVoiceUtterance(
            "Posso negociar Bitcoin?", listOf(ethSingle),
            language = VoiceLanguage.PORTUGUESE
        )
        assertTrue(portuguese is VoiceParseResult.Question)
        val yoruba = parseVoiceUtterance(
            "Ṣe mo le ṣowo Ethereum?", listOf(ethSingle),
            language = VoiceLanguage.YORUBA
        )
        assertTrue(yoruba is VoiceParseResult.Question)
    }
}
