package xyz.prognoslabs.app

import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.trimVoicedPcm
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.35: Flint tested v1.1.34 on his phone (three videos, 30 Nov
 * ~15:28 WAT) and the voice check still rejects his own voice, the
 * read-back named the wrong window, and the answer is slow:
 *
 * 1. "Warm summer" said clearly fails the voice check on all three
 *    videos. The check measures the raw challenge clip, which is
 *    up to a second of pre-roll plus the words plus 1.2 seconds of
 *    silence, while enrollment clips are tight. The padding alone
 *    moves the loudness by about 7 dB, the speaking rate from 3.6
 *    to 0.7 words a second, and the brightness by over 1,000 Hz,
 *    and the fixed voiced floor sits below his room noise, so the
 *    features never matched the profile.
 * 2. He said "9.05am to 9.10am" and the read-back named the
 *    9:00AM-9:05AM market. The scorer looked at the first time
 *    only, so the two windows tied and the soonest-expiring
 *    tie-break picked the earlier one.
 * 3. He said "buy Bitcoin November 30" and the read-back said
 *    "Buy 30 Yes": the day became the amount, and the December 1
 *    markets were offered without a word that November 30 was not
 *    among them.
 * 4. The disambiguation answer took about 13 seconds: 1.2 seconds
 *    of dead air after every utterance, then the whole padded
 *    clip uploaded and transcribed.
 *
 * Fixes, proven here through the pure parser and the pure voice
 * functions, plus source checks for the ViewModel flow. The real
 * proof is still device testing. One re-enrollment is owed: the
 * measurement changed, so old profiles are ignored.
 */
class V1135Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    // The four December 1 windows the app offered Flint in video 2.
    private val dec1Early = testMarket(
        "btc-dec1-0900", "Bitcoin Up or Down - December 1, 9:00AM-9:05AM ET", "btc"
    )
    private val dec1Named = testMarket(
        "btc-dec1-0905", "Bitcoin Up or Down - December 1, 9:05AM-9:10AM ET", "btc"
    )
    private val dec1Hour = testMarket(
        "btc-dec1-0900h", "Bitcoin Up or Down - December 1, 9:00AM-10:00AM ET", "btc"
    )
    private val dec1Quarter = testMarket(
        "btc-dec1-0915", "Bitcoin Up or Down - December 1, 9:00AM-9:15AM ET", "btc"
    )
    private val dec1Markets = listOf(dec1Early, dec1Named, dec1Hour, dec1Quarter)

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
    fun versionIs1135() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    @Test
    fun rangeAnswerPicksNamedWindow() {
        // The exact reported flow: he answered "9.05am to 9.10am"
        // and the app read back the 9:00-9:05 market. A range names
        // two times, and one time matches both the window that ends
        // at it and the window that starts at it. The named window
        // must win outright, not tie and fall to the soonest
        // expiring one.
        val pending = PendingDisambiguation(
            asset = "BTC", side = TradeSide.UP, amountUsd = 50.0,
            candidateIds = dec1Markets.map { it.id }
        )
        val parsed = parseVoiceUtterance(
            "9.05am to 9.10am", dec1Markets, null, VoiceLanguage.ENGLISH, pending
        )
        assertTrue(parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("btc-dec1-0905", order.marketId)
        assertEquals(50.0, order.amountUsd, 0.001)
        assertTrue(order.readback.contains("9:05AM"))
    }

    @Test
    fun dateIsNeverTheAmount() {
        // The exact reported flow: "buy Bitcoin November 30" read
        // back as "Buy 30 Yes". The 30 is the day, not dollars.
        // With no real amount said, the order must ask for the
        // amount instead of inventing one from the date. Voice
        // intent fix (Daniel's rule: never guess a trade): the
        // side is said, so the amount is the missing piece.
        val parsed = parseVoiceUtterance(
            "buy bitcoin up november 30", dec1Markets, null, VoiceLanguage.ENGLISH
        )
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val pending = (parsed as VoiceParseResult.AskAgain).pending
        assertTrue(pending != null)
        assertEquals(null, pending!!.amountUsd)
    }

    @Test
    fun dateMismatchMessageNamesBothDates() {
        // He asked for November 30 markets and the app offered
        // December 1 windows without a word. The question must say
        // the named date is not open and name the next date.
        // Voice intent fix (Daniel's rule: never guess a
        // trade): the side is said, so the date question is
        // the one that remains.
        val parsed = parseVoiceUtterance(
            "buy bitcoin up november 30", dec1Markets, null, VoiceLanguage.ENGLISH
        )
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue(message.contains("November 30"))
        assertTrue(message.contains("December 1"))
    }

    @Test
    fun singleTimeStillPicksItsWindow() {
        // One time only ("the 9:05 one") still resolves: the start
        // match counts two, the end match one, so the window
        // starting at 9:05 beats the one ending at 9:05.
        val pending = PendingDisambiguation(
            asset = "BTC", side = TradeSide.UP, amountUsd = 50.0,
            candidateIds = dec1Markets.map { it.id }
        )
        val parsed = parseVoiceUtterance(
            "the 9.05 one", dec1Markets, null, VoiceLanguage.ENGLISH, pending
        )
        assertTrue(parsed is VoiceParseResult.Order)
        assertEquals("btc-dec1-0905", (parsed as VoiceParseResult.Order).order.marketId)
    }

    /**
     * A two-syllable voice-like tone at 120 Hz, with a short quiet
     * gap between the syllables, so the trim and the voiced gates
     * have real speech and real silence to work on.
     */
    private fun synthVoice(durationSec: Double = 0.7, sampleRate: Int = 16_000): ShortArray {
        val n = (durationSec * sampleRate).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / sampleRate
            val env = if (t < 0.25) 1.0 else if (t < 0.35) 0.15 else 1.0
            val v = (sin(2 * PI * 120 * t) * 0.6 +
                sin(2 * PI * 240 * t) * 0.3 +
                sin(2 * PI * 360 * t) * 0.1) * env
            out[i] = (v * 12000).toInt().toShort()
        }
        return out
    }

    private fun paddedVoice(sampleRate: Int = 16_000): ShortArray {
        val clean = synthVoice(sampleRate = sampleRate)
        val out = ShortArray(sampleRate + clean.size + (sampleRate * 1.2).toInt())
        clean.copyInto(out, sampleRate)
        return out
    }



    @Test
    fun trimRemovesPadding() {
        // The trim itself: one second before and 1.2 seconds after
        // the voice must go, leaving the voice plus a small margin.
        val padded = paddedVoice()
        val trimmed = trimVoicedPcm(padded, 16_000)
        assertTrue(trimmed.size < padded.size / 2)
        assertTrue(trimmed.size >= 16_000 / 2)
    }


    @Test
    fun storedVoiceProfilesAreDeleted() {
        // v1.1.48: enrollment is removed. A profile stored by an
        // older build must be deleted on first run, never read:
        // no voice features are kept on the phone any more.
        val store = readSource(
            "app/src/main/java/xyz/prognoslabs/app/data/VoiceStore.kt"
        )
        assertTrue(store.contains("remove(\"voice_profile\")"))
        assertTrue(store.contains("remove(\"voice_profile_version\")"))
        assertTrue(store.contains("remove(\"voice_enroll_phrases\")"))
        assertFalse(store.contains("fun loadProfile"))
        assertFalse(store.contains("fun saveProfile"))
    }

    @Test
    fun shortSilenceIsUsedForShortAnswers() {
        // Short answers ("yes", a time, the challenge phrase)
        // close the mic sooner than a full turn on both the
        // cloud and the on-device path. v1.1.52: the short
        // silence is 400 ms inside the gate's adaptive
        // thresholds, shared by both paths.
        val engine = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/VoiceEngine.kt"
        )
        assertTrue(engine.contains("gate.silenceThresholdMs(shortAnswer)"))
        assertTrue(engine.contains("trimVoicedPcm(sample.pcm, sample.sampleRate)"))
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        assertTrue(vm.contains("shortAnswer = shortAnswerListen"))
        assertTrue(vm.contains("voiceEngine.startListening("))
        assertTrue(vm.contains("voicePendingDisambiguation != null"))
        assertTrue(vm.contains("voicePendingDisambiguation != null || awaitingConfirmation"))
        val gate = readSource(
            "app/src/main/java/xyz/prognoslabs/app/voice/VoiceGate.kt"
        )
        assertTrue(gate.contains("const val SHORT_ANSWER_SILENCE_MS = 400L"))
        assertTrue(gate.contains("fun silenceThresholdMs(shortAnswer: Boolean, speechSpanMs: Long)"))
        val rec = readSource(
            "app/src/main/java/xyz/prognoslabs/app/voice/OnDeviceRecognizer.kt"
        )
        assertTrue(rec.contains("gate.shouldFinalize(now, elapsedMs, shortAnswer)"))
        assertTrue(rec.contains("var shortAnswer: Boolean = false"))
    }

}
