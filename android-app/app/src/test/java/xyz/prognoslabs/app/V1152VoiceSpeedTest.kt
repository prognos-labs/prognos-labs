package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.ui.AnswerCard
import xyz.prognoslabs.app.ui.VoiceEngine
import xyz.prognoslabs.app.ui.VoiceRetryAction
import xyz.prognoslabs.app.ui.VoiceSheet
import xyz.prognoslabs.app.ui.freshnessAgeSeconds
import xyz.prognoslabs.app.ui.isWeakVoiceParse
import xyz.prognoslabs.app.ui.voiceRetryDecision
import xyz.prognoslabs.app.ui.voiceTimingParams
import xyz.prognoslabs.app.ui.withFreshnessNote
import xyz.prognoslabs.app.data.VoiceParseResult

/**
 * v1.1.52: voice speed. Adaptive endpointing lives in
 * VoiceGateTest; this file pins the speculative-start decision,
 * the parse-first retry decision, the freshness label, the
 * timing buckets, the new vocab lines, and the wiring that
 * makes the sheet react the moment speech ends.
 */
class V1152VoiceSpeedTest {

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
    fun versionIs1152() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
        assertEquals("1.1.81", BuildConfig.VERSION_NAME)
    }

    // ---- Speculative start ----

    @Test
    fun speculativeFiresOnlyOnLongTurnPause() {
        // Span under 2.5 s: never fires, the 450 ms endpoint
        // lands first anyway.
        assertFalse(VoiceEngine.shouldFireSpeculative(true, 2499L, 900L, alreadyFired = false))
        // Long span but the pause is still short.
        assertFalse(VoiceEngine.shouldFireSpeculative(true, 2500L, 599L, alreadyFired = false))
        // Long span, 600 ms of silence: fire.
        assertTrue(VoiceEngine.shouldFireSpeculative(true, 2500L, 600L, alreadyFired = false))
        assertTrue(VoiceEngine.shouldFireSpeculative(true, 8000L, 650L, alreadyFired = false))
        // One speculative call per turn.
        assertFalse(VoiceEngine.shouldFireSpeculative(true, 8000L, 650L, alreadyFired = true))
        // No speech heard: nothing to speculate on.
        assertFalse(VoiceEngine.shouldFireSpeculative(false, 8000L, 650L, alreadyFired = false))
    }

    @Test
    fun speculativeResultDiesWhenSpeechResumes() {
        // No speech after the speculative call: usable.
        assertTrue(VoiceEngine.speculativeStillValid(5000L, 5000L))
        // Speech resumed after it fired: discarded for good.
        assertFalse(VoiceEngine.speculativeStillValid(5000L, 6200L))
        // Never fired.
        assertFalse(VoiceEngine.speculativeStillValid(-1L, 5000L))
    }

    @Test
    fun speculativeWiringIsInTheCaptureLoop() {
        val engine = readSource("app/src/main/java/xyz/prognoslabs/app/ui/VoiceEngine.kt")
        assertTrue(engine.contains("speculative = true"))
        assertTrue(engine.contains("speculativeStillValid(speculativeFiredLastSpeechMs, captureEndLastSpeechMs)"))
        assertTrue(engine.contains("fun retryTranscribe(pcm: ShortArray, languageCode: String, forceWav: Boolean)"))
        assertTrue(engine.contains("fun prewarm()"))
        // The pre-parse forced retry is gone: the engine emits
        // the first transcript with its server flags and lets
        // the parser decide.
        assertTrue(engine.contains("serverRetried = result?.serverRetried ?: false"))
        assertTrue(engine.contains("usedOpus = result?.usedOpus ?: false"))
        assertFalse(engine.contains("if (detected != null && detected != lang"))
    }

    // ---- Parse-first retry ----

    @Test
    fun retryDecisionTable() {
        val en = VoiceLanguage.ENGLISH
        val pt = VoiceLanguage.PORTUGUESE
        // A clean parse never retries, whatever the flags say.
        assertEquals(
            VoiceRetryAction.NONE,
            voiceRetryDecision(false, usedOpus = true, serverRetried = false, pt, en)
        )
        assertEquals(
            VoiceRetryAction.NONE,
            voiceRetryDecision(false, usedOpus = false, serverRetried = false, pt, en)
        )
        // Weak parse after Opus: retry once as WAV, even when
        // the server also retried (the WAV retry is about the
        // encoding, not the language).
        assertEquals(
            VoiceRetryAction.FORCE_WAV,
            voiceRetryDecision(true, usedOpus = true, serverRetried = false, en, en)
        )
        assertEquals(
            VoiceRetryAction.FORCE_WAV,
            voiceRetryDecision(true, usedOpus = true, serverRetried = true, pt, en)
        )
        // Weak parse, language mismatch, server did not retry:
        // force the Settings language once.
        assertEquals(
            VoiceRetryAction.FORCE_LANGUAGE,
            voiceRetryDecision(true, usedOpus = false, serverRetried = false, pt, en)
        )
        // The server already retried: never stack a third call.
        assertEquals(
            VoiceRetryAction.NONE,
            voiceRetryDecision(true, usedOpus = false, serverRetried = true, pt, en)
        )
        // Weak parse in the Settings language: nothing to force.
        assertEquals(
            VoiceRetryAction.NONE,
            voiceRetryDecision(true, usedOpus = false, serverRetried = false, en, en)
        )
        // No detected language: nothing to force.
        assertEquals(
            VoiceRetryAction.NONE,
            voiceRetryDecision(true, usedOpus = false, serverRetried = false, null, en)
        )
    }

    @Test
    fun weakParseIsAskAgainOrOutOfScope() {
        assertTrue(isWeakVoiceParse(VoiceParseResult.AskAgain("Say it again.")))
        assertTrue(isWeakVoiceParse(VoiceParseResult.OutOfScope("Out of scope.")))
        assertFalse(isWeakVoiceParse(VoiceParseResult.ClearMemory))
    }

    @Test
    fun retryRunsAfterParsingNotBefore() {
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("voiceRetryDecision("))
        assertTrue(vm.contains("voiceEngine.retryTranscribe(event.pcm, retryLangCode, forceWav)"))
        // The confirm card gets the same treatment before an
        // unclear try is counted.
        assertTrue(vm.contains("applyConfirmationResult(retryResult)"))
    }

    // ---- Processing state and watchdog ----

    @Test
    fun processingSheetExistsWithStillWorkingFlag() {
        val fresh = VoiceSheet.Processing()
        assertFalse(fresh.stillWorking)
        assertNull(fresh.previousText)
        val held = VoiceSheet.Processing(stillWorking = true, previousText = "BTC is $97,000.00.")
        assertTrue(held.stillWorking)
        assertEquals("BTC is $97,000.00.", held.previousText)
    }

    @Test
    fun transcribingSwitchesTheSheetAtOnce() {
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("is VoiceSheet.Listening -> _voiceSheet.value = VoiceSheet.Processing()"))
        assertTrue(vm.contains("VoiceSheet.Processing(previousText = sheet.text)"))
        assertTrue(vm.contains("startTranscriptionWatchdog(session)"))
        // Five seconds to the note, fourteen to ask-again.
        assertTrue(vm.contains("delay(5_000L)"))
        assertTrue(vm.contains("sheet.copy(stillWorking = true)"))
        assertTrue(vm.contains("onTranscriptionTimeout(session)"))
        // The capture watchdog keeps its 35 seconds.
        assertTrue(vm.contains("delay(35_000L)"))
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/VoiceScreens.kt")
        assertTrue(screens.contains("VoiceProcessingContent("))
        assertTrue(screens.contains("processingLine"))
        assertTrue(screens.contains("stillWorkingLine"))
    }

    // ---- Tap-to-send ----

    @Test
    fun tapToSendStopsCaptureOnly() {
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        val start = vm.indexOf("fun sendVoiceNow()")
        assertTrue(start > 0)
        val body = vm.substring(start, (start + 600).coerceAtMost(vm.length))
        assertTrue(body.contains("voiceEngine.stopVoiceCapture()"))
        // No session increment: the result lands on this turn.
        assertFalse(body.contains("voiceSession++"))
        // The tab-bar and header mic route through onMicTapped,
        // which sends now while a listen is live.
        assertTrue(vm.contains("sheet is VoiceSheet.Listening || sheet is VoiceSheet.Conversation"))
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/VoiceScreens.kt")
        assertTrue(screens.contains("onMicTap = { vm.sendVoiceNow() }"))
        assertTrue(screens.contains("onClickLabel = \"Send now\""))
    }

    // ---- Prefetch and freshness ----

    @Test
    fun micTapPrefetchesAndPrewarms() {
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        val start = vm.indexOf("private fun startVoiceListening()")
        assertTrue(start > 0)
        val body = vm.substring(start, (start + 1400).coerceAtMost(vm.length))
        assertTrue(body.contains("refreshTrading(force = true)"))
        assertTrue(body.contains("repo.loadTicker()"))
        assertTrue(body.contains("voiceEngine.prewarm()"))
        assertTrue(vm.contains("balanceUpdatedAtMsInternal = System.currentTimeMillis()"))
        assertTrue(vm.contains("tickerUpdatedAtMs = System.currentTimeMillis()"))
    }

    @Test
    fun freshnessNoteThreshold() {
        assertNull(freshnessAgeSeconds(0L, 100_000L))
        assertNull(freshnessAgeSeconds(100_000L, 100_000L))
        // Exactly 15 seconds old: still fresh, no note.
        assertNull(freshnessAgeSeconds(85_000L, 100_000L))
        // Past 15 seconds: the age shows.
        assertEquals(15, freshnessAgeSeconds(84_999L, 100_000L))
        assertEquals(40, freshnessAgeSeconds(60_000L, 100_000L))
        val vocab = vocabFor(VoiceLanguage.ENGLISH)
        assertEquals(
            "Your trading balance is $10.00.",
            withFreshnessNote("Your trading balance is $10.00.", 95_000L, 100_000L, vocab)
        )
        assertEquals(
            "Your trading balance is $10.00. Updated 40 seconds ago.",
            withFreshnessNote("Your trading balance is $10.00.", 60_000L, 100_000L, vocab)
        )
    }

    // ---- Answer cards ----

    @Test
    fun answerCardsCarryTheBigNumber() {
        val balance = AnswerCard.Balance("$1,234.56")
        assertEquals("$1,234.56", balance.amountText)
        val price = AnswerCard.Price("Bitcoin", "$97,000.00")
        assertEquals("Bitcoin", price.label)
        assertEquals("$97,000.00", price.priceText)
        // A plain conversation carries no card.
        assertNull(VoiceSheet.Conversation("Hello.").card)
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/VoiceScreens.kt")
        assertTrue(screens.contains("VoiceAnswerCard(card)"))
    }

    // ---- Fill polling ----

    @Test
    fun fillPollingStartsFast() {
        val vm = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("listOf(400L, 400L, 1500L, 1500L, 1500L, 1500L)"))
    }

    // ---- Timing buckets ----

    @Test
    fun timingBuckets() {
        assertEquals("na", VoiceEngine.timingBucketMs(-1L))
        assertEquals("lt500", VoiceEngine.timingBucketMs(0L))
        assertEquals("lt500", VoiceEngine.timingBucketMs(499L))
        assertEquals("500_1000", VoiceEngine.timingBucketMs(500L))
        assertEquals("1000_1500", VoiceEngine.timingBucketMs(1200L))
        assertEquals("1500_2000", VoiceEngine.timingBucketMs(1999L))
        assertEquals("2000_3000", VoiceEngine.timingBucketMs(2500L))
        assertEquals("3000_5000", VoiceEngine.timingBucketMs(4999L))
        assertEquals("gt5000", VoiceEngine.timingBucketMs(9000L))
        val params = voiceTimingParams(1800L, 1200L)
        assertEquals("total_1500_2000", params["type"])
        assertEquals("asr_1000_1500", params["method"])
    }

    // ---- Vocab ----

    @Test
    fun everyLanguageHasTheNewLines() {
        for (language in VoiceLanguage.entries) {
            val vocab = vocabFor(language)
            assertTrue("$language processingLine", vocab.processingLine.isNotBlank())
            assertTrue("$language stillWorkingLine", vocab.stillWorkingLine.isNotBlank())
            assertTrue("$language updatedAgoSeconds", vocab.updatedAgoSeconds.contains("{seconds}"))
        }
    }
}
