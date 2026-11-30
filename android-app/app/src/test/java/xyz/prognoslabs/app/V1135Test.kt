package xyz.prognoslabs.app

import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PendingDisambiguation
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.VoiceFeatures
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceProfile
import xyz.prognoslabs.app.data.extractVoiceFeatures
import xyz.prognoslabs.app.data.trimVoicedPcm
import xyz.prognoslabs.app.data.voiceMatches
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
        assertTrue(gradle.contains("versionCode = 46"))
        assertTrue(gradle.contains("versionName = \"1.1.36\""))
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
        // amount instead of inventing one from the date.
        val parsed = parseVoiceUtterance(
            "buy bitcoin november 30", dec1Markets, null, VoiceLanguage.ENGLISH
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
        val parsed = parseVoiceUtterance(
            "buy bitcoin november 30", dec1Markets, null, VoiceLanguage.ENGLISH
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
    fun trimKeepsFeaturesStable() {
        // The same voice, once tight and once with a second of
        // pre-roll and 1.2 seconds of silence after it, exactly
        // what the cloud capture delivers. Before the fix the
        // loudness moved about 7 dB and the speaking rate from 3.6
        // to 0.7 words a second; after the trim the readings must
        // be close enough to be the same voice.
        val clean = synthVoice()
        val padded = paddedVoice()
        val cleanFeatures = extractVoiceFeatures(clean, 16_000, 2)
        val paddedFeatures = extractVoiceFeatures(padded, 16_000, 2)
        assertTrue(cleanFeatures != null)
        assertTrue(paddedFeatures != null)
        assertEquals(cleanFeatures!!.meanF0Hz, paddedFeatures!!.meanF0Hz, 5.0)
        assertEquals(cleanFeatures.spectralCentroidHz, paddedFeatures.spectralCentroidHz, 150.0)
        assertEquals(cleanFeatures.rmsDb, paddedFeatures.rmsDb, 2.0)
        assertEquals(cleanFeatures.wordsPerSecond, paddedFeatures.wordsPerSecond, 1.0)
    }

    @Test
    fun paddedReadingMatchesCleanProfile() {
        // A profile built from the tight clip must accept the
        // padded reading of the same voice: that is the enrollment
        // vs challenge pair that failed Flint three times.
        val clean = synthVoice()
        val padded = paddedVoice()
        val cleanFeatures = extractVoiceFeatures(clean, 16_000, 2)!!
        val paddedFeatures = extractVoiceFeatures(padded, 16_000, 2)!!
        // Two slightly different tight readings, so the profile
        // has real spreads, not floors only.
        val clean2 = extractVoiceFeatures(synthVoice(0.75), 16_000, 2)!!
        val means = VoiceFeatures(
            (cleanFeatures.meanF0Hz + clean2.meanF0Hz) / 2,
            (cleanFeatures.f0StdHz + clean2.f0StdHz) / 2,
            (cleanFeatures.spectralCentroidHz + clean2.spectralCentroidHz) / 2,
            (cleanFeatures.zeroCrossingRate + clean2.zeroCrossingRate) / 2,
            (cleanFeatures.rmsDb + clean2.rmsDb) / 2,
            (cleanFeatures.wordsPerSecond + clean2.wordsPerSecond) / 2
        )
        val stds = VoiceFeatures(
            kotlin.math.abs(cleanFeatures.meanF0Hz - clean2.meanF0Hz) / 2 + 1.0,
            kotlin.math.abs(cleanFeatures.f0StdHz - clean2.f0StdHz) / 2 + 1.0,
            kotlin.math.abs(cleanFeatures.spectralCentroidHz - clean2.spectralCentroidHz) / 2 + 10.0,
            kotlin.math.abs(cleanFeatures.zeroCrossingRate - clean2.zeroCrossingRate) / 2 + 0.005,
            kotlin.math.abs(cleanFeatures.rmsDb - clean2.rmsDb) / 2 + 0.5,
            kotlin.math.abs(cleanFeatures.wordsPerSecond - clean2.wordsPerSecond) / 2 + 0.1
        )
        val profile = VoiceProfile(means, stds, 2)
        assertTrue(voiceMatches(profile, paddedFeatures))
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
    fun voiceMissProceedsToConfirm() {
        // A voice check that fails three times used to cancel the
        // order with a dead-end message. It must now go to the
        // read-back with a note, so the fingerprint confirms it is
        // the user, and nothing is recorded as cancelled.
        // v1.1.36: the notes are vocab references in the order's
        // language; the English words live in the vocab.
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        assertTrue(vm.contains("fun proceedToConfirmAfterVoiceMiss"))
        val onOrder = vm.indexOf("fun onVoiceOrder")
        assertTrue(onOrder > 0)
        val body = vm.substring(onOrder, (onOrder + 4000).coerceAtMost(vm.length))
        assertTrue(body.contains("proceedToConfirmAfterVoiceMiss"))
        assertTrue(body.contains("VoiceSheet.Confirm(order, ready, note = note)"))
        assertTrue(body.contains("vocabFor(order.language).voiceMissNote"))
        assertTrue(body.contains("vocabFor(order.language).voiceUnavailableNote"))
        assertTrue(!body.contains("VoiceHistoryOutcome.CANCELLED"))
        val vocab = readSource(
            "app/src/main/java/xyz/prognoslabs/app/data/VoiceLanguage.kt"
        )
        assertTrue(vocab.contains("I could not match your voice this time, so your fingerprint will confirm it is you."))
        assertTrue(vocab.contains("I could not check your voice this time, so your fingerprint will confirm it is you."))
    }

    @Test
    fun shortSilenceIsUsedForShortAnswers() {
        // Short answers ("yes", a time, the challenge phrase) must
        // close the mic after 700 ms of silence instead of 1200 ms
        // on both the cloud and the on-device path.
        val engine = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/VoiceEngine.kt"
        )
        assertTrue(engine.contains("CAPTURE_SILENCE_TO_STOP_SHORT_MS = 700L"))
        assertTrue(engine.contains("if (shortAnswer) CAPTURE_SILENCE_TO_STOP_SHORT_MS else CAPTURE_SILENCE_TO_STOP_MS"))
        assertTrue(engine.contains("trimVoicedPcm(sample.pcm, sample.sampleRate)"))
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        assertTrue(vm.contains("shortAnswer = shortAnswerListen"))
        assertTrue(vm.contains("voiceEngine.startListening("))
        assertTrue(vm.contains("voicePendingDisambiguation != null"))
        assertTrue(vm.contains("awaitingChallengeWords || awaitingConfirmation"))
        val gate = readSource(
            "app/src/main/java/xyz/prognoslabs/app/voice/VoiceGate.kt"
        )
        assertTrue(gate.contains("var silenceToFinalMs: Long"))
        val rec = readSource(
            "app/src/main/java/xyz/prognoslabs/app/voice/WhisperRecognizer.kt"
        )
        assertTrue(rec.contains("SILENCE_TO_FINAL_SHORT_MS = 700L"))
        assertTrue(rec.contains("var shortAnswer: Boolean = false"))
    }

    @Test
    fun oldVoiceProfileIsIgnored() {
        // The measurement changed, so a profile built the old way
        // must not be compared against new readings. The store
        // keeps a version, and anything older is ignored, so the
        // user enrolls again once.
        val store = readSource(
            "app/src/main/java/xyz/prognoslabs/app/data/VoiceStore.kt"
        )
        assertTrue(store.contains("PROFILE_VERSION = 2"))
        assertTrue(store.contains("voice_profile_version"))
        assertTrue(store.contains("if (prefs.getInt(\"voice_profile_version\", 0) != PROFILE_VERSION) return null"))
    }
}
