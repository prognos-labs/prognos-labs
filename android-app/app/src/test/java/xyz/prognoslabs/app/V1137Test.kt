package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.voice.CloudAsrProvider
import xyz.prognoslabs.app.voice.OnDeviceRecognizer
import xyz.prognoslabs.app.voice.parseDetectedLanguageCode

/**
 * v1.1.37: Flint asked for Hebrew to be replaced with a Philippine
 * language and picked Filipino (Tagalog). Hebrew is out of the app
 * entirely: the enum, the vocab, the word sets, the knowledge
 * answers, the cloud hint and the server allowlist. Filipino takes
 * its place with a full voice pack in the same shape as the other
 * 11 languages, so a Filipino turn is answered in Filipino.
 *
 * The real proof is still device testing: Flint speaks Filipino
 * and the app must answer in Filipino. v1.1.36 is superseded by
 * this build before it was ever delivered, so the v1.1.36 fixes
 * ride along.
 */
class V1137Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val btc1045 = testMarket(
        "btc-dec1-1045", "Bitcoin Up or Down - December 1, 10:45AM-10:50AM ET", "btc"
    )
    private val btc1050 = testMarket(
        "btc-dec1-1050", "Bitcoin Up or Down - December 1, 10:50AM-10:55AM ET", "btc"
    )
    private val twoWindows = listOf(btc1045, btc1050)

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
    fun versionIs1137() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    @Test
    fun stillTwelveLanguages() {
        assertEquals(12, VoiceLanguage.values().size)
        assertTrue(VoiceLanguage.values().any { it == VoiceLanguage.FILIPINO })
        assertFalse(VoiceLanguage.values().any { it.name == "HEBREW" })
    }

    @Test
    fun hebrewIsGone() {
        // Nothing in the app resolves Hebrew any more: the code,
        // the old speech code and the name all fall through.
        assertNull(parseDetectedLanguageCode("he"))
        assertNull(parseDetectedLanguageCode("iw"))
        assertNull(parseDetectedLanguageCode("hebrew"))
        assertNull(CloudAsrProvider.cloudLanguageHeader("he"))
        assertEquals("tl", CloudAsrProvider.cloudLanguageHeader("tl"))
        assertEquals(VoiceLanguage.FILIPINO, parseDetectedLanguageCode("tl"))
        assertEquals(VoiceLanguage.FILIPINO, parseDetectedLanguageCode("filipino"))
        assertEquals(VoiceLanguage.FILIPINO, parseDetectedLanguageCode("tagalog"))
    }

    @Test
    fun filipinoDisambiguationIsFilipino() {
        // "Bumili Bitcoin" in Filipino, two windows open, no time
        // named. The question must come back in Filipino.
        // Voice intent fix (Daniel's rule: never guess a
        // trade): the side is said ("Oo"), so the time
        // question is the one that remains.
        val parsed = parseVoiceUtterance("Bumili Oo Bitcoin", twoWindows, null, VoiceLanguage.FILIPINO)
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue("expected the Filipino which-time question, got: $message", message.contains("Anong oras"))
        assertTrue("expected the Filipino time word, got: $message", message.contains("hanggang"))
        assertTrue("expected the Filipino or-joiner, got: $message", message.contains(" o "))
        assertFalse("reply must not be English, got: $message", message.contains("Which time"))
        assertFalse("reply must not be English, got: $message", message.contains("I found more than one"))
    }

    @Test
    fun filipinoReadbackIsFilipino() {
        // "Bumili limampu Oo sa Bitcoin": buy fifty Yes on Bitcoin.
        val parsed = parseVoiceUtterance(
            "Bumili limampu Oo sa Bitcoin", listOf(btc1050), null, VoiceLanguage.FILIPINO
        )
        assertTrue(parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("Bumili 50 Oo sa Bitcoin Up or Down - December 1, 10:50AM-10:55AM ET", order.readback)
        assertEquals(VoiceLanguage.FILIPINO, order.language)
    }

    @Test
    fun filipinoJoinedBuyFormIsHeard() {
        // Neon's joined forms: "bilhinmo" is "bilhin mo" (buy it
        // for me) run together, the same whole-word trap as the
        // Yoruba "Bamire". It must reach the order path.
        // Voice intent fix (Daniel's rule: never guess a
        // trade): the side is said ("Oo"), so the joined buy
        // form completes the order.
        val parsed = parseVoiceUtterance(
            "Bilhinmo Bitcoin 50 Oo", listOf(btc1050), null, VoiceLanguage.FILIPINO
        )
        assertTrue(parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("Bumili 50 Oo sa Bitcoin Up or Down - December 1, 10:50AM-10:55AM ET", order.readback)
        assertEquals(VoiceLanguage.FILIPINO, order.language)
    }

    @Test
    fun filipinoSideAskIsFilipino() {
        // A trade verb and an amount but no side: the ask must be
        // Filipino.
        val parsed = parseVoiceUtterance("Mag-trade Bitcoin 50", twoWindows, null, VoiceLanguage.FILIPINO)
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue("expected the Filipino side ask, got: $message", message.contains("pataas"))
        assertTrue("expected the Filipino side ask, got: $message", message.contains("pababa"))
        assertFalse("reply must not be English, got: $message", message.contains("buy up or sell down"))
    }

    @Test
    fun filipinoDateNoteIsFilipino() {
        // November 30 named, only December 1 markets open: the note
        // names both dates, in Filipino.
        val parsed = parseVoiceUtterance(
            "Bumili Oo Bitcoin November 30", twoWindows, null, VoiceLanguage.FILIPINO
        )
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue("expected the Filipino date note, got: $message", message.contains("Wala akong nakikitang bukas na merkado"))
        assertTrue("expected the named date, got: $message", message.contains("November 30"))
        assertTrue("expected the next date, got: $message", message.contains("December 1"))
        assertFalse("reply must not be English, got: $message", message.contains("I don't see a"))
    }

    @Test
    fun allLanguagesHaveReplyStrings() {
        // Every language must carry all 30 reply strings, or a turn
        // in that language falls back to English mid-sentence.
        // This also proves the Filipino vocab is complete: it is
        // the newest block, so a missing field shows up here.
        val fields: List<(xyz.prognoslabs.app.data.LanguageVocab) -> String> = listOf(
            { it.askWhichTime }, { it.askWhichPrice }, { it.askWhichPriceOrTime },
            { it.askSide }, { it.answerNoMarketOpen }, { it.dateMismatchNote },
            { it.readbackOrder }, { it.verbBuy }, { it.verbSell },
            { it.sideYes }, { it.sideNo }, { it.aboveWord }, { it.belowWord },
            { it.timeToWord }, { it.orWord },
            { it.sayYesToTrade }, { it.sayYesOrNo },
            { it.voiceNotMatched }, { it.voiceCheckFailed }, { it.voiceWrongPhrase },
            { it.voicePhraseFailed }, { it.voicePhraseUnclear },
            { it.voiceMissNote }, { it.voiceUnavailableNote },
            { it.linkWalletFirst }, { it.noTradingSession }, { it.serverUnreachable },
            { it.tradingNotOpen }, { it.marketGone }, { it.readbackClose },
        )
        assertEquals(30, fields.size)
        for (language in VoiceLanguage.values()) {
            val vocab = vocabFor(language)
            for ((i, field) in fields.withIndex()) {
                val value = field(vocab)
                assertTrue("$language field $i is blank", value.isNotBlank())
            }
            assertTrue("$language readback needs a verb slot", vocab.readbackOrder.contains("{verb}"))
            assertTrue("$language readback needs an amount slot", vocab.readbackOrder.contains("{amount}"))
            assertTrue("$language readback needs a side slot", vocab.readbackOrder.contains("{side}"))
            assertTrue("$language readback needs a market slot", vocab.readbackOrder.contains("{market}"))
        }
    }

    @Test
    fun filipinoVocabIsComplete() {
        // The Filipino block must carry the words the parser needs:
        // buy and sell verbs, up and down words, number words, the
        // trade word and the enrollment phrases, in Filipino.
        val vocab = vocabFor(VoiceLanguage.FILIPINO)
        assertTrue(vocab.buyVerbs.contains("bumili"))
        assertTrue(vocab.buyVerbs.contains("ibilimo"))
        assertTrue(vocab.buyVerbs.contains("bilhinmo"))
        assertTrue(vocab.sellVerbs.contains("magbenta"))
        assertTrue(vocab.sellVerbs.contains("ibentamo"))
        assertTrue(vocab.upWords.contains("tumaas"))
        assertTrue(vocab.downWords.contains("bumaba"))
        assertEquals(50.0, vocab.numberWords["limampu"])
        assertEquals(5.0, vocab.numberWords["lima"])
        assertTrue(vocab.enrollPhrases.any { it.contains("Bumili") })
        assertTrue(vocab.challengePhrases.size == 8)
        assertEquals("Filipino", VoiceLanguage.FILIPINO.nativeName)
        assertEquals("tl", VoiceLanguage.FILIPINO.code)
        assertTrue(VoiceLanguage.FILIPINO.requiresCloudAsr)
    }

    @Test
    fun noHebrewLeftInAppSources() {
        // Hebrew is out of the app entirely. The check skips the
        // speech model binary, which carries language tokens.
        // It checks for Hebrew script itself, not just the word
        // "Hebrew": the v1.1.37 first build missed the profit word
        // "רווח" and the Hebrew-script coin names in ASSET_WORDS,
        // because neither contains the word Hebrew.
        val root = File(mainRoot(), "app/src/main/java/xyz/prognoslabs/app")
        val files = root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        assertTrue(files.isNotEmpty())
        for (file in files) {
            val text = file.readText()
            assertFalse("${file.name} still mentions Hebrew", text.contains("HEBREW"))
            assertFalse("${file.name} still mentions Hebrew", text.contains("Hebrew"))
            assertFalse("${file.name} still has Hebrew script", text.contains("עברית"))
            assertFalse(
                "${file.name} still has Hebrew script",
                text.any { it in '\u0590'..'\u05FF' }
            )
        }
    }

    @Test
    fun onDeviceRecognizerKnowsTagalog() {
        // The on-device fallback runs the recognizer in the phone's
        // language. Tagalog maps to the speech code "tl", and the
        // Android Filipino locale "fil" maps there too.
        assertEquals("tl", OnDeviceRecognizer.speechLanguageCode(java.util.Locale("tl")))
        assertEquals("tl", OnDeviceRecognizer.speechLanguageCode(java.util.Locale("fil")))
        assertEquals("en", OnDeviceRecognizer.speechLanguageCode(java.util.Locale("he")))
    }
}
