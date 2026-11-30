package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.VoiceFeatures
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceProfile
import xyz.prognoslabs.app.data.challengeMatches
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.voiceMatches
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.34: Flint tested v1.1.33 on his phone (voice call 29 Nov
 * ~23:47 WAT) and it still mishears him, but the bigger problem he
 * named is the conversation itself:
 *
 * 1. It does not continue. He says "buy a market for me", the app
 *    asks which market, he says the market, and it resets instead
 *    of continuing the order.
 * 2. After he tells it to buy, the call sometimes just hangs up.
 *    The challenge phrase and the voice check fail first, and the
 *    order is cancelled with a dead-end message, so he never
 *    reaches the biometric prompt at all.
 * 3. It says "wrong voice" for his own voice: the challenge phrase
 *    must match word for word through the same recognizer that
 *    mishears him, and the voiceprint limits reject his own
 *    readings.
 * 4. Saying yes on the read-back when trading is not ready dies
 *    silently: no biometric, no message, nothing.
 *
 * Fixes, all proven here through the pure parser and the pure
 * voice functions, plus source checks for the ViewModel flow.
 * The real proof is still device testing.
 */
class V1134Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btc5m = testMarket(
        "btc-5m-1835", "Bitcoin Up or Down - November 27, 6:35PM-6:40PM ET", "btc"
    )
    private val markets = listOf(btc5m)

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
    fun versionIs1134() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 46"))
        assertTrue(gradle.contains("versionName = \"1.1.36\""))
    }

    @Test
    fun askMarketCarriesTheOrder() {
        // "Buy a market for me" names no coin. The question must
        // carry the order so far (side up from the verb), so the
        // answer can continue it instead of starting over.
        val parsed = parseVoiceUtterance("buy a market for me", markets, null, VoiceLanguage.ENGLISH)
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val pending = (parsed as VoiceParseResult.AskAgain).pending
        assertTrue(pending != null)
        assertEquals(null, pending!!.asset)
        assertEquals(TradeSide.UP, pending.side)
    }

    @Test
    fun bareMarketNameContinuesTheOrder() {
        // The exact reported flow: the app asked which market, the
        // user answered "Bitcoin". With the side known and the
        // amount missing, the app must ask for the amount, carrying
        // the market, not reset the conversation.
        val pending = PendingDisambiguation(
            asset = null, side = TradeSide.UP, amountUsd = null, candidateIds = emptyList()
        )
        val parsed = parseVoiceUtterance("Bitcoin", markets, null, VoiceLanguage.ENGLISH, pending)
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val next = (parsed as VoiceParseResult.AskAgain).pending
        assertTrue(next != null)
        assertEquals("btc-5m-1835", next!!.marketId)
        assertEquals(50.0, next.suggestedAmountUsd)
    }

    @Test
    fun bareMarketNameWithAmountBuildsTheOrder() {
        // Side and amount already known: naming the market finishes
        // the order with the same read-back as the main path.
        val pending = PendingDisambiguation(
            asset = null, side = TradeSide.UP, amountUsd = 50.0, candidateIds = emptyList()
        )
        val parsed = parseVoiceUtterance("Bitcoin", markets, null, VoiceLanguage.ENGLISH, pending)
        assertTrue(parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-5m-1835", order.marketId)
        assertEquals(TradeSide.UP, order.side)
        assertEquals(50.0, order.amountUsd, 0.001)
        assertTrue(order.readback.contains("Buy"))
    }

    @Test
    fun challengePhraseToleratesOneWrongWord() {
        // The recognizer mishears words, so the phrase need not
        // match exactly. One wrong word in four still passes; a
        // mostly different phrase does not.
        assertTrue(challengeMatches("say the blue river slowly", "say the blue river slowly"))
        assertTrue(challengeMatches("say the blue mountain slowly", "say the blue river slowly"))
        assertTrue(!challengeMatches("say green mountain quickly", "say the blue river slowly"))
        assertTrue(!challengeMatches("hello", "say the blue river slowly"))
    }

    @Test
    fun voiceprintLooserLimitsAcceptTheSameVoice() {
        // Every feature sits 2.5 standard deviations from the
        // enrolled profile. The old limits (pitch under 2.5, mean
        // under 2.0) rejected this reading; the new limits (3.5
        // and 3.0) accept it, because a real voice moves that much
        // between readings.
        val means = VoiceFeatures(120.0, 20.0, 2000.0, 0.10, -20.0, 2.5)
        val stds = VoiceFeatures(12.0, 8.0, 120.0, 0.02, 3.0, 0.5)
        val profile = VoiceProfile(means, stds, 3)
        val features = VoiceFeatures(150.0, 40.0, 2300.0, 0.15, -12.5, 3.75)
        assertTrue(voiceMatches(profile, features))
    }

    @Test
    fun voiceCheckFailureRetriesWithTheOrderIntact() {
        // A failed voice check retries the phrase with the order
        // intact, up to three tries. The pending order is only
        // cleared when the check passes or finally fails, never
        // before the check runs.
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        assertTrue(vm.contains("fun retryVoiceCheck"))
        assertTrue(vm.contains("voiceCheckAttempts >= 3"))
        val handle = vm.indexOf("fun handleVoiceCheckResult")
        val onOrder = vm.indexOf("fun onVoiceOrder")
        assertTrue(handle > 0)
        assertTrue(onOrder > handle)
        val handleBody = vm.substring(handle, onOrder)
        assertTrue(!handleBody.contains("voicePendingOrder = null"))
    }

    @Test
    fun confirmSaysWhyWhenTradingIsNotReady() {
        // Saying yes on the read-back when trading is not ready
        // used to die silently: no biometric, no message. It must
        // say why, naming the wallet link or the launch date.
        // v1.1.36: the reasons are vocab references in the order's
        // language; the English words live in the vocab.
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        val start = vm.indexOf("fun confirmVoiceOrder()")
        assertTrue(start > 0)
        val body = vm.substring(start, (start + 2500).coerceAtMost(vm.length))
        assertTrue(body.contains("vocabFor(order.language).linkWalletFirst"))
        assertTrue(body.contains("vocabFor(order.language).tradingNotOpen"))
        assertTrue(body.contains("VoiceSheet.Message(reason"))
        val vocab = readSource(
            "app/src/main/java/xyz/prognoslabs/app/data/VoiceLanguage.kt"
        )
        assertTrue(vocab.contains("Please link your wallet to Prognos Labs first."))
        assertTrue(vocab.contains("Trading opens 2 December."))
    }
}
