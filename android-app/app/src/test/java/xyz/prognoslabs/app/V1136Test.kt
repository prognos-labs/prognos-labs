package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.36: Flint tested v1.1.34 in Yoruba (video, 30 Nov ~17:20 WAT)
 * and the reply came back in English:
 *
 * He said "Ra ... Bitcoin" in Yoruba. The app heard the Yoruba
 * words ("Ra Adola Bitcoin") and answered in English: "I found
 * more than one BTC market. Which time? 10:50AM to 10:55AM, or
 * 10:45AM to 11:00AM, or 10:45AM to 10:50AM?"
 *
 * The language routing already worked: the turn language is the
 * detected spoken language, and the vocab answers in it. But the
 * order path never used the vocab for its own sentences. The
 * disambiguation question, the read-back, the confirm screen, the
 * voice-check retry lines and the trading-not-ready reasons were
 * all hardcoded English strings.
 *
 * Fixes, proven here through the pure parser plus source checks
 * for the ViewModel and screen flow. The real proof is still
 * device testing: Flint speaks Yoruba and the app must answer
 * in Yoruba. v1.1.35 is superseded by this build before it was
 * ever delivered, so the v1.1.35 fixes ride along.
 */
class V1136Test {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 0, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.50,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    // The two windows the app offered Flint in the Yoruba video.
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
    fun versionIs1136() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    @Test
    fun yorubaDisambiguationIsYoruba() {
        // The exact reported turn: "Ra ... Bitcoin" in Yoruba, two
        // windows open, no time named. The question must come back
        // in Yoruba, with Yoruba time words and a Yoruba joiner.
        // Voice intent fix (Daniel's rule: never guess a
        // trade): the side is said ("Yes"), so the time
        // question is the one that remains.
        val parsed = parseVoiceUtterance("Ra Yes Bitcoin", twoWindows, null, VoiceLanguage.YORUBA)
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue("expected the Yoruba which-time question, got: $message", message.contains("Akoko wo"))
        assertTrue("expected the Yoruba time word, got: $message", message.contains(" si "))
        assertTrue("expected the Yoruba or-joiner, got: $message", message.contains("tabi"))
        assertFalse("reply must not be English, got: $message", message.contains("Which time"))
        assertFalse("reply must not be English, got: $message", message.contains("I found more than one"))
    }

    @Test
    fun yorubaReadbackIsYoruba() {
        // "Ra aadota Yes lori Bitcoin": buy fifty Yes on Bitcoin.
        val parsed = parseVoiceUtterance(
            "Ra aadota Yes lori Bitcoin", listOf(btc1050), null, VoiceLanguage.YORUBA
        )
        assertTrue(parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("Ra 50 Yes lori Bitcoin Up or Down - December 1, 10:50AM-10:55AM ET", order.readback)
        assertEquals(VoiceLanguage.YORUBA, order.language)
    }

    @Test
    fun englishReadbackUnchanged() {
        val parsed = parseVoiceUtterance(
            "Buy 50 Yes on Bitcoin", listOf(btc1050), null, VoiceLanguage.ENGLISH
        )
        assertTrue(parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals("Buy 50 Yes on Bitcoin Up or Down - December 1, 10:50AM-10:55AM ET", order.readback)
        assertEquals(VoiceLanguage.ENGLISH, order.language)
    }

    @Test
    fun yorubaSideAskIsYoruba() {
        // A trade verb and an amount but no side: the ask must be
        // Yoruba. "Sowo" is the Yoruba trade word; a bare coin and
        // amount with no verb takes the question path instead, so
        // the verb is what puts this on the order path.
        val parsed = parseVoiceUtterance("Sowo Bitcoin 50", twoWindows, null, VoiceLanguage.YORUBA)
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue("expected the Yoruba side ask, got: $message", message.contains("ra soke"))
        assertFalse("reply must not be English, got: $message", message.contains("buy up or sell down"))
    }

    @Test
    fun yorubaDateNoteIsYoruba() {
        // November 30 named, only December 1 markets open: the note
        // names both dates, in Yoruba.
        val parsed = parseVoiceUtterance(
            "Ra Yes Bitcoin November 30", twoWindows, null, VoiceLanguage.YORUBA
        )
        assertTrue(parsed is VoiceParseResult.AskAgain)
        val message = (parsed as VoiceParseResult.AskAgain).message
        assertTrue("expected the Yoruba date note, got: $message", message.contains("Mi o ri ọja"))
        assertTrue("expected the named date, got: $message", message.contains("November 30"))
        assertTrue("expected the next date, got: $message", message.contains("December 1"))
        assertFalse("reply must not be English, got: $message", message.contains("I don't see a"))
    }

    @Test
    fun allLanguagesHaveReplyStrings() {
        // Every language must carry all 30 reply strings, or a turn
        // in that language falls back to English mid-sentence.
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
    fun confirmScreenSpeaksOrderLanguage() {
        // The confirm screen reads its lines from the order's
        // language, not from hardcoded English.
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/VoiceScreens.kt")
        assertTrue(screens.contains("val confirmVocab = vocabFor(order.language)"))
        assertTrue(screens.contains("confirmVocab.sayYesToTrade"))
        assertTrue(screens.contains("confirmVocab.sayYesOrNo"))
        assertTrue(screens.contains("confirmVocab.linkWalletFirst"))
        val viewModel = readSource("app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        // v1.1.48: the not-ready reasons come from one helper in
        // the order language; the voice-miss notes went with the
        // removed voiceprint machinery.
        assertTrue(viewModel.contains("tradingNotReadyReason(order.language)"))
        assertTrue(viewModel.contains("vocabFor(language).linkWalletFirst"))
        assertTrue(viewModel.contains("buildReadback(vocabFor(turnLangCheck), pending.side"))
        assertTrue(viewModel.contains("closeOrderForPosition(it, marketForPosition(it)?.id, turnLang)"))
    }

    @Test
    fun orderPathHasNoHardcodedEnglishReplies() {
        // The order path must not build a reply out of English
        // literals any more: every user-facing line comes from vocab.
        val order = readSource("app/src/main/java/xyz/prognoslabs/app/data/VoiceOrder.kt")
        assertFalse(order.contains("I found more than one \$asset market"))
        assertFalse(order.contains("I did not catch whether to buy up or sell down"))
        assertFalse(order.contains("I could not find a \$asset market open right now"))
        assertFalse(order.contains("I don't see a \$namedText"))
        assertFalse(order.contains("\"Buy\" else \"Sell\""))
    }
}
