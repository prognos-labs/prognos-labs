package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.TradeVerb
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.looksTruncated
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.40: Neon's deep code audit found two real bugs on main that
 * explain the native-language complaints (buy and sell work, other
 * words fail), plus two hardcoded English miss messages in the UI
 * layer.
 *
 * 1. Price disambiguation was English only. disambiguationScore and
 * the hasPriceWord gate in resolvePendingAnswer checked only
 * "above", "over", "below", "under". A Spanish "encima", Yoruba
 * "loke" or Filipino "mataas" answer was silently dropped, and the
 * bare-number branch could take its number as dollars. The limit
 * word sets already existed in every language; the two call sites
 * just never used them.
 * 2. looksTruncated split on whitespace and called anything under
 * 3 words truncated. Chinese has no spaces, so almost every
 * Chinese sentence was flagged truncated. Chinese is now judged by
 * character count and its trailing word.
 * 3. Two "I did not catch that. Say it again." lines were hardcoded
 * English in VoiceEngine and AppViewModel. Both now use the
 * spoken language's askAgain field.
 */
class V1140Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btcAbove = testMarket("btc-above-90", "Will BTC close above 90k?", "btc")
    private val btcBelow = testMarket("btc-below-90", "Will BTC close below 90k?", "btc")
    private val twoPrices = listOf(btcAbove, btcBelow)

    private val btc630 = testMarket(
        "btc-dec1-630", "Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", "btc"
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
    fun versionIs1140() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    /** Two price candidates, side and amount already settled. */
    private fun pricePending() = PendingDisambiguation(
        asset = "BTC",
        side = TradeSide.UP,
        amountUsd = 25.0,
        candidateIds = listOf("btc-above-90", "btc-below-90"),
        verb = TradeVerb.BUY
    )

    @Test
    fun spanishPriceAnswerSettlesAboveMarket() {
        val parsed = parseVoiceUtterance("encima 90", twoPrices, null, VoiceLanguage.SPANISH, pricePending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-above-90", order.marketId)
        assertEquals(25.0, order.amountUsd, 0.0)
    }

    @Test
    fun spanishPriceAnswerSettlesBelowMarket() {
        val parsed = parseVoiceUtterance("debajo 90", twoPrices, null, VoiceLanguage.SPANISH, pricePending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-below-90", order.marketId)
    }

    @Test
    fun yorubaPriceAnswerSettlesAboveMarket() {
        val parsed = parseVoiceUtterance("loke 90", twoPrices, null, VoiceLanguage.YORUBA, pricePending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-above-90", order.marketId)
    }

    @Test
    fun filipinoPriceAnswerSettlesAboveMarket() {
        val parsed = parseVoiceUtterance("mataas 90", twoPrices, null, VoiceLanguage.FILIPINO, pricePending())
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-above-90", order.marketId)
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

    @Test
    fun localizedPriceWordIsNotTheAmount() {
        val parsed = parseVoiceUtterance("encima 50", listOf(btc630), null, VoiceLanguage.SPANISH, amountPending())
        assertTrue("Expected no Order, got $parsed", parsed !is VoiceParseResult.Order)
    }

    @Test
    fun chineseSentenceIsNotTruncated() {
        assertFalse(looksTruncated("比特币多少钱", VoiceLanguage.CHINESE))
    }

    @Test
    fun chineseSingleCharacterIsTruncated() {
        assertTrue(looksTruncated("买", VoiceLanguage.CHINESE))
    }

    @Test
    fun chineseTrailingWordIsTruncated() {
        assertTrue(looksTruncated("买比特币的", VoiceLanguage.CHINESE))
    }

    @Test
    fun englishShortUtteranceIsStillTruncated() {
        assertTrue(looksTruncated("buy", VoiceLanguage.ENGLISH))
    }

    @Test
    fun englishFullSentenceIsNotTruncated() {
        assertFalse(looksTruncated("buy bitcoin down now", VoiceLanguage.ENGLISH))
    }

    @Test
    fun missMessagesUseTheSpokenLanguage() {
        val engine = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/VoiceEngine.kt"
        )
        assertFalse(engine.contains("\"I did not catch that. Say it again.\""))
        assertTrue(engine.contains("vocabFor(lang).askAgain"))
        val viewModel = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        assertFalse(viewModel.contains("\"I did not catch that. Say it again.\""))
        assertTrue(viewModel.contains("vocabFor(_voiceLanguage.value).askAgain"))
    }
}
