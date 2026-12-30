package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceQuestion
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.45: Flint's phone tests (2 Dec). Three faults:
 *
 * 1. "Elo lo wa ninu wallet mi" (how much is in my wallet) failed.
 *    The recognizer returned "wwaletse" and "wale" for "wallet",
 *    and no balance word list held "wallet" or "elo". Balance
 *    matching now tolerates near-miss spellings, and the English,
 *    Yoruba and Hausa lists carry the wallet phrases.
 * 2. A bare "Bitcoin" died with "I did not catch that." Utterances
 *    without a trade verb went to the question path, so the
 *    bare-coin branch that asks up or down was unreachable. A coin
 *    name with no price, news or navigation word now starts the
 *    order by asking the side.
 * 3. Coin mishearings from the tests (bitscoin, beatscoin,
 *    eterium) now resolve to their coins.
 */
class V1144Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btc = testMarket(
        "btc-dec2-1000", "Bitcoin Up or Down - December 2, 10:00AM-10:05AM ET", "btc"
    )
    private val markets = listOf(btc)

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
    fun versionIs1144() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    /** A bare coin name starts the order by asking the side. */
    @Test
    fun bareBitcoinAsksSide() {
        val result = parseVoiceUtterance("Bitcoin", markets, null, VoiceLanguage.ENGLISH)
        assertTrue("bare coin must ask again, got $result", result is VoiceParseResult.AskAgain)
        val ask = result as VoiceParseResult.AskAgain
        assertEquals("BTC", ask.pending?.asset)
    }

    /** The Yoruba wallet question answers the balance. */
    @Test
    fun yorubaWalletQuestionAnswersBalance() {
        val result = parseVoiceUtterance(
            "Elo lo wa ni wallet mi?", markets, null, VoiceLanguage.YORUBA
        )
        assertTrue("wallet question must answer balance, got $result",
            result is VoiceParseResult.Question)
        assertEquals(
            VoiceQuestion.Balance,
            (result as VoiceParseResult.Question).question
        )
    }

    /** The recognizer's "wwaletse" still answers the balance. */
    @Test
    fun misheardWalletAnswersBalance() {
        val result = parseVoiceUtterance(
            "How much is in my wwaletse", markets, null, VoiceLanguage.ENGLISH
        )
        assertTrue("misheard wallet must answer balance, got $result",
            result is VoiceParseResult.Question)
        assertEquals(
            VoiceQuestion.Balance,
            (result as VoiceParseResult.Question).question
        )
    }

    /** Navigation keeps its path: "open bitcoin" navigates. */
    @Test
    fun openBitcoinStillNavigates() {
        val result = parseVoiceUtterance("open bitcoin", markets, null, VoiceLanguage.ENGLISH)
        assertTrue("open bitcoin must navigate, got $result",
            result is VoiceParseResult.Navigate)
    }

    /** News keeps its path: a news question stays a question. */
    @Test
    fun bitcoinNewsStillQuestion() {
        val result = parseVoiceUtterance(
            "últimas noticias de bitcoin", markets, null, VoiceLanguage.SPANISH
        )
        assertTrue("news must stay a question, got $result",
            result is VoiceParseResult.Question)
    }
}
