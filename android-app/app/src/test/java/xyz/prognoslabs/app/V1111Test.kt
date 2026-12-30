package xyz.prognoslabs.app

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import xyz.prognoslabs.app.data.GREETING_HELLO_ANSWER
import xyz.prognoslabs.app.data.GREETING_HOW_ARE_YOU_ANSWER
import xyz.prognoslabs.app.data.VoiceHistoryEntry
import xyz.prognoslabs.app.data.VoiceHistoryOutcome
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceQuestion
import xyz.prognoslabs.app.data.VoiceStore
import xyz.prognoslabs.app.data.addVoiceHistory
import xyz.prognoslabs.app.data.label
import xyz.prognoslabs.app.data.looksTruncated
import xyz.prognoslabs.app.data.parseBestVoiceUtterance
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.11: Device testing of v1.1.9 showed the voice failed
 * five ways: it cut off mid-sentence and answered out of scope,
 * "hello" got a "how are you" reply, enrollment was the same three
 * phrases for everyone, a recording of those phrases could pass
 * the voice check, and voice could not do anything in the app.
 * Each fault gets its fix and its test here. Pure JVM tests except
 * the store test, which runs under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
class V1111Test {

    private fun testMarket(id: String, question: String, slug: String, vol24: Any? = null): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = vol24, last = null,
            bid = null, ask = null, p0 = 0.5, p1 = 0.5,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btc90k = testMarket("btc-90k", "Will BTC close above \$90k?", "btc", vol24 = "1500000")
    private val btc80k = testMarket("btc-80k", "Will BTC close above \$80k?", "btc", vol24 = "800000")
    private val eth3k = testMarket("eth-3k", "Will ETH close below \$3,000?", "eth", vol24 = "400000")
    private val markets = listOf(btc90k, btc80k, eth3k)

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

    private fun appContext() =
        RuntimeEnvironment.getApplication().applicationContext

    @Test
    fun versionIs1123() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    // ---- 1. Listening cuts off mid-sentence ----

    @Test
    fun engineWaitsBeforeFinalizing() {
        // v1.1.16: the built-in recognizer's silence extras are
        // gone with it. v1.1.52: the silence that ends a segment
        // is adaptive in VoiceGate (400 ms short answers, 450 ms
        // short turns, 700 ms mid turns, 1000 ms long turns), so
        // a pause between two sentences survives on long turns
        // while short commands answer fast. Silence alone never
        // finalizes.
        val recognizer = readSource("app/src/main/java/xyz/prognoslabs/app/voice/OnDeviceRecognizer.kt")
        assertTrue(recognizer.contains("VoiceGate.LONG_TURN_SILENCE_MS"))
        assertTrue(
            "The finalize rule must need speech heard",
            recognizer.contains("speechHeard && silenceMs >= silenceToFinalMs")
        )
        assertTrue(
            "The default silence is the long-turn 1000 ms: the gate passes the adaptive value",
            recognizer.contains("silenceToFinalMs: Long = VoiceGate.LONG_TURN_SILENCE_MS")
        )
        assertTrue(recognizer.contains("gate.shouldFinalize(now, elapsedMs, shortAnswer)"))
        val gate = readSource("app/src/main/java/xyz/prognoslabs/app/voice/VoiceGate.kt")
        assertTrue(gate.contains("const val LONG_TURN_SILENCE_MS = 1000L"))
        assertTrue(gate.contains("const val SHORT_ANSWER_SILENCE_MS = 400L"))
        // Partials are still never acted on: only Final reaches the parser.
        // v1.1.14: a partial is cleaned first, so silence is never
        // shown as speech, then shown as the live words.
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("cleanRecognizedText(event.text)"))
        // v1.1.17: the live words are capped at 200 chars so the
        // sheet never fills with one run-on paragraph, but they are
        // still cleaned first.
        assertTrue(vm.contains("_voiceListeningText.value = (cleanRecognizedText(event.text)"))
        assertFalse("A partial must never reach processVoiceFinal", vm.contains("Partial -> processVoiceFinal"))
    }

    @Test
    fun truncatedFragmentAsksAgain() {
        assertTrue(looksTruncated("how are"))
        assertTrue(looksTruncated("hey how are"))
        assertTrue(looksTruncated("what is the"))
        for (fragment in listOf("how are", "hey how are", "what is the")) {
            val r = parseVoiceUtterance(fragment, markets)
            assertTrue("Fragment '$fragment' must ask again, got $r", r is VoiceParseResult.AskAgain)
        }
    }

    @Test
    fun completeQuestionStillRefused() {
        assertFalse(looksTruncated("what is the weather"))
        val r = parseVoiceUtterance("what is the weather", markets)
        assertTrue("A complete out-of-scope question keeps its refusal, got $r", r is VoiceParseResult.OutOfScope)
    }

    @Test
    fun fullGreetingStillParses() {
        val r = parseVoiceUtterance("hey how are you", markets)
        assertTrue(r is VoiceParseResult.Question)
        assertTrue(
            "Full greeting must parse as how-are-you, got ${(r as VoiceParseResult.Question).question}",
            (r as VoiceParseResult.Question).question is VoiceQuestion.GreetingHowAreYou
        )
    }

    // ---- 2. Greeting replies are wrong ----

    @Test
    fun helloGetsPlainHello() {
        for (word in listOf("hello", "hi", "hey", "hello there", "good morning")) {
            val r = parseVoiceUtterance(word, markets)
            assertTrue("'$word' must parse, got $r", r is VoiceParseResult.Question)
            val q = (r as VoiceParseResult.Question).question
            assertTrue("'$word' must be a plain hello, got $q", q is VoiceQuestion.GreetingHello)
            assertTrue("A hello keeps the session open", q.isConversational)
        }
    }

    @Test
    fun howAreYouGetsItsOwnAnswer() {
        for (phrase in listOf("how are you", "hey, how's it going?", "how's things")) {
            val r = parseVoiceUtterance(phrase, markets)
            assertTrue("'$phrase' must parse, got $r", r is VoiceParseResult.Question)
            val q = (r as VoiceParseResult.Question).question
            assertTrue("'$phrase' must be how-are-you, got $q", q is VoiceQuestion.GreetingHowAreYou)
            assertTrue("How-are-you keeps the session open", q.isConversational)
        }
    }

    @Test
    fun greetingAnswersAreDistinct() {
        assertEquals("Hi there. What would you like to do?", GREETING_HELLO_ANSWER)
        assertEquals("I'm doing well. What would you like to do?", GREETING_HOW_ARE_YOU_ANSWER)
        assertFalse("The hello answer must not contain 'how are you'", GREETING_HELLO_ANSWER.contains("how are you", ignoreCase = true))
        assertFalse("The hello answer must not claim to be fine", GREETING_HELLO_ANSWER.contains("I'm fine"))
        assertNotEquals(GREETING_HELLO_ANSWER, GREETING_HOW_ARE_YOU_ANSWER)
    }

    @Test
    fun viewModelAnswersGreetingsWithTheSplitAnswers() {
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("VoiceQuestion.GreetingHello ->"))
        assertTrue(vm.contains("GREETING_HELLO_ANSWER"))
        assertTrue(vm.contains("VoiceQuestion.GreetingHowAreYou ->"))
        assertTrue(vm.contains("GREETING_HOW_ARE_YOU_ANSWER"))
        assertFalse("The old wrong greeting reply must be gone", vm.contains("I'm fine, thank you"))
    }

    // ---- 3. Enrollment is the same 3 phrases for everyone ----





    // ---- 4. A stronger uniqueness check ----





    @Test
    fun noLivenessOrCryptoClaims() {
        val roots = listOf(
            "app/src/main/java/xyz/prognoslabs/app/data/VoiceTrim.kt",
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt",
            "app/src/main/java/xyz/prognoslabs/app/ui/VoiceScreens.kt"
        )
        for (relative in roots) {
            val src = readSource(relative)
            assertFalse("$relative must never claim cryptographic gating", src.contains("cryptographically gated"))
            assertFalse("$relative must never claim perfect liveness", src.contains("perfect liveness"))
            assertFalse("$relative must never claim liveness is guaranteed", src.contains("liveness guaranteed"))
            assertFalse("$relative must never claim the check cannot be fooled", src.contains("impossible to fool"))
        }
        // v1.1.48: the voiceprint machinery is removed, so no file
        // may claim a voice check at all. The trim file states the
        // removal and names the biometric gate instead.
        val trim = readSource("app/src/main/java/xyz/prognoslabs/app/data/VoiceTrim.kt")
        assertTrue("The removal must stay stated in the code", trim.contains("voiceprint enrollment and challenge machinery"))
        assertTrue(trim.contains("is removed"))
    }

    // ---- 5. Voice feels disconnected from the app ----

    @Test
    fun openMarketNavigatesToMostLiquid() {
        val r = parseVoiceUtterance("open bitcoin", markets)
        assertTrue("Open bitcoin must navigate, got $r", r is VoiceParseResult.Navigate)
        val nav = r as VoiceParseResult.Navigate
        assertEquals("market/btc-90k", nav.route)
        val eth = parseVoiceUtterance("show me the ethereum market", markets)
        assertTrue("Show ethereum must navigate, got $eth", eth is VoiceParseResult.Navigate)
        assertEquals("market/eth-3k", (eth as VoiceParseResult.Navigate).route)
    }

    @Test
    fun showBalanceNavigates() {
        val r = parseVoiceUtterance("show my balance", markets)
        assertTrue("Show my balance must navigate, got $r", r is VoiceParseResult.Navigate)
        assertEquals("dashboard", (r as VoiceParseResult.Navigate).route)
    }

    @Test
    fun goToScreensNavigate() {
        assertEquals(
            "markets",
            (parseVoiceUtterance("go to markets", markets) as VoiceParseResult.Navigate).route
        )
        assertEquals(
            "wallet",
            (parseVoiceUtterance("go to wallet", markets) as VoiceParseResult.Navigate).route
        )
        assertEquals(
            "wallet",
            (parseVoiceUtterance("show my positions", markets) as VoiceParseResult.Navigate).route
        )
        assertEquals(
            "dashboard",
            (parseVoiceUtterance("go to dashboard", markets) as VoiceParseResult.Navigate).route
        )
    }

    @Test
    fun balanceQuestionStillAnswers() {
        val r = parseVoiceUtterance("what is my balance", markets)
        assertTrue("What is my balance must stay a spoken answer, got $r", r is VoiceParseResult.Question)
        assertTrue(
            (r as VoiceParseResult.Question).question is VoiceQuestion.Balance
        )
    }

    @Test
    fun navigationIsScoredLikeAQuestion() {
        val (parsed, _) = parseBestVoiceUtterance(listOf("open bitcoin"), markets)
        assertTrue("Best parse of 'open bitcoin' must navigate, got $parsed", parsed is VoiceParseResult.Navigate)
    }

    @Test
    fun historyRecordsNavigation() {
        assertEquals("Opened", VoiceHistoryOutcome.NAVIGATED.label())
        val entries = addVoiceHistory(
            emptyList(),
            VoiceHistoryEntry("open bitcoin", VoiceHistoryOutcome.NAVIGATED, 0L)
        )
        assertEquals(1, entries.size)
        assertEquals(VoiceHistoryOutcome.NAVIGATED, entries[0].outcome)
        assertEquals("open bitcoin", entries[0].text)
    }

    @Test
    fun activityActsOnVoiceNavigation() {
        val main = readSource("app/src/main/java/xyz/prognoslabs/app/MainActivity.kt")
        assertTrue(main.contains("vm.voiceNavRequest.collect"))
        assertTrue(main.contains("nav.navigate(route)"))
        // D3 nav has no Markets tab: spoken markets opens Sports.
        assertTrue(main.contains("goTab(if (route == \"markets\") \"sports\" else route)"))
        assertTrue(main.contains("vm.clearVoiceNavRequest()"))
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        // Voice intent fix: voice routes translate in the
        // ViewModel (leaderboard opens the home tab, the
        // wallet flows open the wallet tab plus the website
        // flow), so the request is set from the route mapping.
        assertTrue(vm.contains("_voiceNavRequest.value = when (parsed.route)"))
        assertTrue(vm.contains("\"leaderboard\" ->"))
        assertTrue(vm.contains("\"wallet/withdraw\" ->"))
        assertTrue(vm.contains("\"wallet/deposit\" ->"))
        assertTrue(vm.contains("VoiceHistoryOutcome.NAVIGATED"))
    }
}
