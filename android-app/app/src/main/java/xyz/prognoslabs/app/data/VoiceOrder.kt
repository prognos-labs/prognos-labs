package xyz.prognoslabs.app.data

import xyz.prognoslabs.app.model.ASSET_LABELS
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.parseNum

/**
 * Voice orders, pure. No Android classes here, so unit tests can run on
 * the JVM. This is the only place a spoken sentence becomes a trade:
 * it pulls out the side, the market and the amount, and it never
 * guesses. Anything unclear comes back as [VoiceParseResult.AskAgain]
 * with a plain message, and the app asks the user to say it again.
 *
 * The spoken number is the USD amount in the same buy form the tap
 * buttons fill in: "buy 50 Yes on BTC above 90k" spends $50, and the
 * form shows the shares that buys at the live price. There is no
 * second trading path: a parsed order is confirmed by the user and
 * then goes through AppViewModel.placeOrder exactly like a tap.
 *
 * Scope rule (22 Nov): the voice only knows Prognos Labs
 * trading. A question that is not about Prognos Labs trading is not
 * answered; it comes back as OutOfScope with a short plain decline.
 */

/** v1.1.38: the action verb the user said: buying a contract or
 * selling one. The read-back says what the user said, so "Buy
 * Bitcoin down" reads back as "Buy ... No", never "Sell". The
 * side alone cannot carry this, because down is a direction,
 * not a sale. Opening a position always buys a contract (Yes or
 * No); only the word "sell" makes it a sale. */
enum class TradeVerb { BUY, SELL }

/** One parsed voice order, ready to fill the buy form. */
data class VoiceOrder(
    val marketId: String,
    val marketLabel: String,
    val side: TradeSide,
    /** The USDT amount for an open order. For a close order
     * ([isClose]) this holds the position quantity in shares
     * instead, because a close sells shares, not dollars. */
    val amountUsd: Double,
    /** Plain-words read-back, e.g. "Buy 50 Yes on BTC close above $90k". */
    val readback: String,
    /** v1.1.33: a close order sells an open position instead of opening one. */
    val isClose: Boolean = false,
    /** v1.1.33: the position token for a close order. */
    val tokenId: String? = null,
    /** v1.1.36: the language the order was spoken in, so the read-back
     * and the confirm screen answer in that language, not in English. */
    val language: VoiceLanguage = VoiceLanguage.ENGLISH,
    /** v1.1.38: the action verb the user said. Defaults to BUY:
     * opening a position buys a contract, and a close order never
     * renders through the open read-back. */
    val verb: TradeVerb = TradeVerb.BUY
)

/** What the voice assistant understood a spoken question to be about. */
sealed class VoiceQuestion {
    /** "What is the BTC price?" */
    data class Price(val asset: String) : VoiceQuestion()

    /** "How much is in my balance?" */
    object Balance : VoiceQuestion()

    /** "How do I buy?" */
    object HowToTrade : VoiceQuestion()

    /** "When does trading open?" */
    object TradingOpens : VoiceQuestion()

    /** "What is the BTC market?" */
    data class MarketInfo(val marketId: String) : VoiceQuestion()

    /** "Hello" or "hi": a plain hello back, never a "how are you"
     * in reply. A conversational turn: the voice answers and keeps
     * listening for the follow-up. */
    object GreetingHello : VoiceQuestion() {
        override val isConversational: Boolean = true
    }

    /** "How are you" or "how's it going": its own answer, never
     * given to a plain "hello". Also conversational. */
    object GreetingHowAreYou : VoiceQuestion() {
        override val isConversational: Boolean = true
    }

    /** "Can you hear me?" / "Are you listening?": the user checking
     * the mic is live. A plain yes back, never a refusal: refusing
     * it reads as the voice not working at all. Conversational. */
    object CheckIn : VoiceQuestion()

    /** "What is the most liquid market on Prognos Labs?" */
    object MostLiquid : VoiceQuestion()

    /** A question the platform knowledge base answers, in plain words. */
    data class Knowledge(val answer: String) : VoiceQuestion()

    /** "What is the latest news about Bitcoin?" */
    data class News(val asset: String) : VoiceQuestion()

    /** Voice intent fix: "How many points do I have?" The user's
     * own points total, answered from the points state. */
    object Points : VoiceQuestion()

    /** Voice intent fix: "Who is winning today?" Answered from
     * the Daily PnL board state. */
    object Leaderboard : VoiceQuestion()

    /**
     * True when the answer is a conversational turn: the voice
     * answers and keeps the session open for the follow-up, instead
     * of closing it. v1.1.14: every answered question keeps the
     * session open. The old rule closed the session after a
     * one-shot answer, so "Tell me about Prognos Labs" answered
     * and hung up on its own, and the next question was never
     * heard at all. A question is never the end of the call: the
     * user hangs up when they are done.
     */
    open val isConversational: Boolean get() = true
}

sealed class VoiceParseResult {
    data class Order(val order: VoiceOrder) : VoiceParseResult()
    data class Question(val question: VoiceQuestion, val heard: String) : VoiceParseResult()
    /** Voice navigation: open a market or a screen in the app. */
    data class Navigate(val route: String, val label: String) : VoiceParseResult()
    /** Unclear: the app must ask the user to say it again, never guess. */
    data class AskAgain(val message: String, val pending: PendingDisambiguation? = null) : VoiceParseResult()
    /** Not about Prognos Labs trading: the voice does not answer it. */
    data class OutOfScope(val message: String) : VoiceParseResult()
    /** v1.1.33: sell an open position, fast. */
    data class QuickSell(val asset: String?) : VoiceParseResult()
    /** v1.1.33: sell a position when its profit reaches the target. */
    data class ProfitSellRule(val asset: String?, val targetProfitUsd: Double) : VoiceParseResult()
    /** v1.1.33: cancel a saved sell-on-profit instruction. */
    object CancelProfitSell : VoiceParseResult()
    /** v1.1.33: clear the session conversation memory. */
    object ClearMemory : VoiceParseResult()
    /** Voice intent fix: the user stopped the trade ("don't buy",
     * or "cancel" / "stop" on a fresh turn). No order starts; the
     * app answers plainly and keeps listening. */
    data class Cancelled(val message: String) : VoiceParseResult()
}

/**
 * v1.1.31: what the app asked about when it could not tell two
 * markets apart: the coin, the side and the amount it already has,
 * and the markets it was choosing between. The next thing the user
 * says answers it ("Bitcoin above 58k", "the 6:35 one"), so the
 * follow-up is parsed against these markets instead of starting
 * fresh. the v1.1.30 device test video showed the loop this fixes: the app
 * asked "say the price", he said "Bitcoin above 58k", and the app
 * had already forgotten the question, so it answered "I did not
 * catch that" and asked for the price again. Single use: the
 * ViewModel clears it after one utterance unless the new answer
 * carries a fresh one.
 */
data class PendingDisambiguation(
    val asset: String?,
    val side: TradeSide?,
    val amountUsd: Double?,
    val candidateIds: List<String>,
    /** v1.1.33: the example amount the app suggested, so a yes can accept it. */
    val suggestedAmountUsd: Double? = null,
    /** v1.1.33: the market the suggested amount belongs to. */
    val marketId: String? = null,
    /** v1.1.38: the action verb the user said in the first turn,
     * so a follow-up answer keeps it: "Buy Bitcoin down" still
     * reads back as "Buy" after the time question is answered. */
    val verb: TradeVerb? = null
)

/** The answer to a plain "hello" or "hi". No "how are you" in it. */
const val GREETING_HELLO_ANSWER = "Hi there. What would you like to do?"

/**
 * A greeting in any of the app languages, checked whatever the
 * turn language is. "Bonjour" is a greeting even when the language
 * was not detected and the Settings language is English, so it must
 * never fall through to "say it again". Single words match the first
 * word only; phrases match anywhere in the sentence.
 */
val HELLO_WORDS_ANY_LANGUAGE: Set<String> = setOf(
    "bonjour", "salut", // French
    "hola", // Spanish
    "ciao", // Italian, widely used as a greeting
    "olá", "ola", "oi", // Portuguese
    "hallo", // German
    "merhaba", "selam", // Turkish
    "salam", "marhaba", // Arabic
    "kumusta", "kamusta", // Filipino
    "ni hao", // Chinese
    "bawo", // Yoruba
    "sannu", // Hausa
    "ndewo" // Igbo
)

/** The answer to "how are you" or "how's it going". */
const val GREETING_HOW_ARE_YOU_ANSWER = "I'm doing well. What would you like to do?"

/** The voice only answers questions about Prognos Labs trading. */
const val VOICE_OUT_OF_SCOPE =
    "I only answer questions about Prognos Labs trading."

/** One number heard in the text, with where it sits. */
data class SpokenNumber(val value: Double, val start: Int, val end: Int)

private data class WordTok(val word: String, val start: Int, val end: Int)

private fun tokenize(text: String): List<WordTok> {
    val out = mutableListOf<WordTok>()
    // Unicode letters, so Arabic and accented words tokenize too.
    val re = Regex("[\\p{L}\\p{N}.$]+")
    for (m in re.findAll(text)) out.add(WordTok(m.value, m.range.first, m.range.last + 1))
    return out
}

/** True when [lower] contains [word] as a whole word, or [phrase]
 * as a phrase. Single words never match inside another word, so
 * "no" does not fire on "know" and Turkish "al" does not fire on
 * "saldo". Phrases (two or more words) match as written. A hyphen
 * reads as a space, so French "vas-y" is the phrase "vas y". */
fun containsWord(lower: String, word: String): Boolean {
    val normLower = lower.replace('-', ' ')
    val normWord = word.replace('-', ' ')
    if (normWord.contains(' ')) return normLower.contains(normWord)
    // v1.1.27: Chinese has no spaces between words, so a single
    // Chinese word never equals a whole token: match it as a
    // substring instead. Every other language keeps whole-word
    // matching, so "no" never fires on "know".
    if (normWord.any { it in '\u4E00'..'\u9FFF' }) return normLower.contains(normWord)
    return tokenize(normLower).any { it.word.lowercase() == normWord }
}

fun containsAnyWord(lower: String, words: Iterable<String>): Boolean =
    words.any { containsWord(lower, it) }

/**
 * v1.1.44: balance words with a fuzzy fallback. The recognizer
 * returned "wwaletse" and "wale" for "wallet" in the 2026-12-02
 * phone tests, and exact matching missed both. A token of five or
 * more letters within two edits of "wallet" or "balance" counts.
 * Short tokens never fuzzy-match, so "wall" and "ball" stay out.
 */
fun hasBalanceWord(lower: String, vocab: LanguageVocab): Boolean {
    if (containsAnyWord(lower, vocab.balanceWords)) return true
    // Mishearings heard on the 2026-12-02 phone tests. "wwaletse"
    // sits four edits from "wallet", past the fuzzy limit below.
    val misheard = setOf("wwaletse", "wale", "walet", "walete", "etsimi")
    val targets = listOf("wallet", "balance")
    return tokenize(lower).any { tok ->
        val w = tok.word.lowercase()
        w in misheard ||
            (w.length >= 5 && targets.any { levenshtein(w, it) <= 2 })
    }
}

/** Words that negate the outcome word after them, per language.
 * "up not down" means up: the negation flips the side word it
 * stands before. Kept in the parser because negation is grammar,
 * not vocabulary. */
private fun negationWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("not", "no", "never")
    VoiceLanguage.SPANISH -> setOf("no", "nunca", "jamas", "jamás")
    VoiceLanguage.FRENCH -> setOf("non", "pas", "jamais", "ne")
    VoiceLanguage.PORTUGUESE -> setOf("nao", "não", "nunca", "jamais")
    VoiceLanguage.GERMAN -> setOf("nicht", "nie", "niemals", "kein", "keine", "nein")
    VoiceLanguage.TURKISH -> setOf("degil", "değil", "asla", "hayir", "hayır")
    VoiceLanguage.ARABIC -> setOf("لا", "ليس", "لن", "لم")
    VoiceLanguage.IGBO -> setOf("mba")
    VoiceLanguage.YORUBA -> setOf("rara", "rárá")
    VoiceLanguage.HAUSA -> setOf("ba", "babu")
    VoiceLanguage.FILIPINO -> setOf("hindi", "huwag", "wag")
    VoiceLanguage.CHINESE -> setOf("不", "不是", "不要")
}

/**
 * v1.1.48: the side the user actually settled on. The LAST outcome
 * word wins, and a negation in the two words before an outcome
 * word flips it: "up not down" is Up, "down not up" is Down, "no
 * down" is Up. The old check looked for down words first, so a
 * spoken correction flipped the trade direction. Words inside
 * [excludeStart]..[excludeEnd] (a price limit phrase such as
 * "below 35") never count. Returns null when no outcome word was
 * said.
 */
internal fun spokenSide(
    lower: String,
    vocab: LanguageVocab,
    language: VoiceLanguage,
    excludeStart: Int = -1,
    excludeEnd: Int = -1
): TradeSide? {
    val tokens = tokenize(lower)
    val negs = negationWords(language)
    data class Hit(val start: Int, val end: Int, val side: TradeSide)
    val hits = mutableListOf<Hit>()
    fun negatedBefore(charPos: Int): Boolean {
        if (language == VoiceLanguage.CHINESE) {
            val pre = lower.substring(maxOf(0, charPos - 3), charPos)
            return negs.any { pre.endsWith(it) }
        }
        val before = tokens.filter { it.end <= charPos }.takeLast(2)
        return before.any { it.word.lowercase() in negs }
    }
    fun addHit(start: Int, end: Int, side: TradeSide) {
        if (excludeStart >= 0 && start >= excludeStart && end <= excludeEnd) return
        val resolved = if (negatedBefore(start)) {
            if (side == TradeSide.UP) TradeSide.DOWN else TradeSide.UP
        } else side
        hits.add(Hit(start, end, resolved))
    }
    val upSingles = vocab.upWords.filter { !it.contains(' ') && !it.contains('-') }
    val downSingles = vocab.downWords.filter { !it.contains(' ') && !it.contains('-') }
    for (tok in tokens) {
        val w = tok.word.lowercase()
        if (w in upSingles) addHit(tok.start, tok.end, TradeSide.UP)
        if (w in downSingles) addHit(tok.start, tok.end, TradeSide.DOWN)
    }
    val normLower = lower.replace('-', ' ')
    for ((words, side) in listOf(vocab.upWords to TradeSide.UP, vocab.downWords to TradeSide.DOWN)) {
        for (word in words) {
            val isPhrase = word.contains(' ') || word.contains('-')
            val isCjk = word.any { it in '\u4E00'..'\u9FFF' }
            if (!isPhrase && !isCjk) continue
            val needle = word.replace('-', ' ')
            var from = 0
            while (true) {
                val idx = normLower.indexOf(needle, from)
                if (idx < 0) break
                addHit(idx, idx + needle.length, side)
                from = idx + needle.length
            }
        }
    }
    return hits.maxWithOrNull(compareBy<Hit> { it.start }.thenBy { it.end })?.side
}

/** Chart words per language: "show the Bitcoin chart" opens the
 * market, it never asks up or down. */
private fun chartWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("chart", "graph", "price chart")
    VoiceLanguage.SPANISH -> setOf("grafico", "gráfico", "grafica", "gráfica", "chart")
    VoiceLanguage.FRENCH -> setOf("graphique", "chart", "courbe")
    VoiceLanguage.PORTUGUESE -> setOf("grafico", "gráfico", "grafica", "chart")
    VoiceLanguage.GERMAN -> setOf("chart", "grafik", "diagramm")
    VoiceLanguage.TURKISH -> setOf("grafik", "chart")
    VoiceLanguage.ARABIC -> setOf("رسم بياني", "مخطط", "chart")
    VoiceLanguage.IGBO -> setOf("chart")
    VoiceLanguage.YORUBA -> setOf("chart")
    VoiceLanguage.HAUSA -> setOf("chart", "girafu")
    VoiceLanguage.FILIPINO -> setOf("chart", "graph")
    VoiceLanguage.CHINESE -> setOf("图表", "走势图", "k线", "chart")
}

/** "How much" cues that sit in the balance words of two languages:
 * with a coin named they ask the price, not the balance. */
private fun priceCueWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.YORUBA -> setOf("elo")
    VoiceLanguage.HAUSA -> setOf("nawa")
    else -> emptySet()
}

/** True when the sentence names the wallet or the account itself,
 * so a balance answer wins over a price answer. The bare "how
 * much" words (elo, nawa) do not count: with a coin named they
 * ask the price. */
private fun hasWalletCue(lower: String, vocab: LanguageVocab): Boolean {
    val ambiguous = setOf("elo", "nawa", "elo lo wa")
    if (vocab.balanceWords.any { it !in ambiguous && containsWord(lower, it) }) return true
    val misheard = setOf("wwaletse", "wale", "walet", "walete", "etsimi")
    return tokenize(lower).any { tok ->
        val w = tok.word.lowercase()
        w in misheard || (w.length >= 5 && levenshtein(w, "wallet") <= 2)
    }
}

/** The clarify question for a sell verb with an Up side: selling
 * Yes would buy No, the opposite of what the words say, so the
 * app asks instead of trading. The pending order carries the
 * amount and the market, so a one-word answer completes it. */
private fun clarifySellUpResult(
    vocab: LanguageVocab,
    market: Market,
    amount: Double
): VoiceParseResult.AskAgain = VoiceParseResult.AskAgain(
    vocab.clarifySellUp,
    PendingDisambiguation(
        asset = market.asset,
        side = null,
        amountUsd = amount,
        candidateIds = listOf(market.id),
        marketId = market.id,
        verb = TradeVerb.BUY
    )
)

private val ARABIC_INDIC_DIGITS = mapOf(
    '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
    '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
)

private fun digitNumber(tok: String): Double? {
    val t = tok.trimStart('$').map { ARABIC_INDIC_DIGITS[it] ?: it }.joinToString("")
    if (t.isEmpty()) return null
    val k = t.endsWith("k", ignoreCase = true)
    val core = if (k) t.dropLast(1) else t
    val v = core.toDoubleOrNull() ?: return null
    return if (k) v * 1000.0 else v
}

/** Words that join number words in one language: "fifty and five"
 * in English, "vingt et un" in French, "yirmi beş" needs none.
 * Kept in the parser (not the vocab) because they are grammar,
 * not commands. */
private fun numberConnectors(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("and", "a")
    VoiceLanguage.SPANISH -> setOf("y")
    VoiceLanguage.FRENCH -> setOf("et")
    VoiceLanguage.PORTUGUESE -> setOf("e")
    VoiceLanguage.GERMAN -> setOf("und")
    VoiceLanguage.TURKISH -> setOf("ve")
    VoiceLanguage.ARABIC -> setOf("و")
    VoiceLanguage.IGBO -> setOf("na")
    VoiceLanguage.YORUBA -> setOf("ati", "le")
    VoiceLanguage.HAUSA -> setOf("da")
    VoiceLanguage.FILIPINO -> setOf("at")
    VoiceLanguage.CHINESE -> emptySet()
}

/** The decimal word in one language: "fifty point five". */
private fun decimalWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("point")
    VoiceLanguage.SPANISH -> setOf("coma", "punto")
    VoiceLanguage.FRENCH -> setOf("virgule")
    VoiceLanguage.PORTUGUESE -> setOf("vírgula", "virgula", "ponto")
    VoiceLanguage.GERMAN -> setOf("komma")
    VoiceLanguage.TURKISH -> setOf("virgül", "virgul", "nokta")
    VoiceLanguage.ARABIC -> setOf("فاصلة", "نقطة")
    VoiceLanguage.IGBO -> setOf("point")
    VoiceLanguage.YORUBA -> setOf("point")
    VoiceLanguage.HAUSA -> setOf("point")
    VoiceLanguage.FILIPINO -> setOf("tuldok", "punto", "point")
    VoiceLanguage.CHINESE -> setOf("点")
}

/** The "how" word in one language, for "how do I buy". */
private fun howWord(language: VoiceLanguage): String = when (language) {
    VoiceLanguage.ENGLISH -> "how"
    VoiceLanguage.SPANISH -> "cómo"
    VoiceLanguage.FRENCH -> "comment"
    VoiceLanguage.PORTUGUESE -> "como"
    VoiceLanguage.GERMAN -> "wie"
    VoiceLanguage.TURKISH -> "nasıl"
    VoiceLanguage.ARABIC -> "كيف"
    VoiceLanguage.IGBO -> "kedu"
    VoiceLanguage.YORUBA -> "bawo"
    VoiceLanguage.HAUSA -> "yaya"
    VoiceLanguage.FILIPINO -> "paano"
    VoiceLanguage.CHINESE -> "怎么"
}

/** "Sell half" / "sell all" in one language: a fraction of the
 * balance, never a dollar amount, so the voice asks for the
 * amount instead of guessing against the balance. */
private fun fractionWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("half", "all")
    VoiceLanguage.SPANISH -> setOf("mitad", "todo")
    VoiceLanguage.FRENCH -> setOf("moitié", "moitie", "tout", "toute")
    VoiceLanguage.PORTUGUESE -> setOf("metade", "tudo")
    VoiceLanguage.GERMAN -> setOf("hälfte", "halfte", "alles")
    VoiceLanguage.TURKISH -> setOf("yarısı", "yarisi", "hepsi", "tamamı", "tamami")
    VoiceLanguage.ARABIC -> setOf("نصف", "كل", "كله")
    VoiceLanguage.IGBO -> setOf("ọkara", "okara", "niile", "half", "all")
    VoiceLanguage.YORUBA -> setOf("idaji", "gbogbo", "half", "all")
    VoiceLanguage.HAUSA -> setOf("rabi", "duka", "half", "all")
    VoiceLanguage.FILIPINO -> setOf("kalahati", "lahat", "half", "all")
    VoiceLanguage.CHINESE -> setOf("一半", "全部", "所有")
}

private fun isNumberWord(w: String, vocab: LanguageVocab): Boolean =
    vocab.numberWords.containsKey(w) || w in numberConnectors(vocab.language) ||
        w in decimalWords(vocab.language)

/**
 * Reads one number-word run starting at [i], in the caller's
 * language: "fifty five", "one hundred and fifty", "ninety
 * thousand", "fifty point five", "a hundred", "cinquante",
 * "quatre-vingt" (French: quatre + vingt is 80, not 24),
 * "einundzwanzig" (German: split in normalize first),
 * "veinticinco" (Spanish: split in normalize first). Returns the
 * value and the index just past the run.
 */
private fun readWordNumber(tokens: List<WordTok>, i: Int, vocab: LanguageVocab): Pair<Double, Int>? {
    val numbers = vocab.numberWords
    val language = vocab.language
    var idx = i
    var total = 0.0
    var current = 0.0
    var seen = false
    var decimal: Double? = null
    var decimalPlace = 0.1
    while (idx < tokens.size) {
        val w = tokens[idx].word.lowercase()
        when {
            w in numberConnectors(language) -> idx++
            // French: "quatre-vingt" is 80, "quatre-vingt-dix" 90.
            language == VoiceLanguage.FRENCH && w == "quatre" &&
                idx + 1 < tokens.size &&
                tokens[idx + 1].word.lowercase() in setOf("vingt", "vingts") && decimal == null -> {
                current += 80.0
                seen = true
                idx += 2
            }
            numbers.containsKey(w) && decimal == null -> {
                val v = numbers.getValue(w)
                when (v) {
                    100.0 -> {
                        current = (if (current == 0.0) 1.0 else current) * 100.0
                        seen = true
                    }
                    1000.0 -> {
                        total += (if (current == 0.0) 1.0 else current) * 1000.0
                        current = 0.0
                        seen = true
                    }
                    1_000_000.0 -> {
                        total += (if (current == 0.0) 1.0 else current) * 1_000_000.0
                        current = 0.0
                        seen = true
                    }
                    else -> {
                        current += v
                        seen = true
                    }
                }
                idx++
            }
            w in decimalWords(language) -> {
                if (decimal != null) break
                decimal = 0.0
                idx++
            }
            decimal != null && numbers.containsKey(w) -> {
                decimal += numbers.getValue(w) * decimalPlace
                decimalPlace /= 10.0
                seen = true
                idx++
            }
            else -> break
        }
    }
    if (!seen) return null
    val v = total + current + (decimal ?: 0.0)
    return v to idx
}

/** Every number in the text, digits and words, in order. */
fun spokenNumbers(text: String, language: VoiceLanguage = VoiceLanguage.ENGLISH): List<SpokenNumber> {
    // Voice intent fix: Chinese has no spaces, so the tokenizer
    // merges a whole sentence into one token and whole-token
    // number matching never sees 五十 or 50 inside it. Scan the
    // raw string for digit runs and number-word runs instead.
    if (language == VoiceLanguage.CHINESE) return spokenNumbersChinese(text)
    val vocab = vocabFor(language)
    val tokens = tokenize(text)
    val out = mutableListOf<SpokenNumber>()
    var i = 0
    while (i < tokens.size) {
        val tok = tokens[i]
        val digit = digitNumber(tok.word)
        if (digit != null) {
            out.add(SpokenNumber(digit, tok.start, tok.end))
            i++
            continue
        }
        if (isNumberWord(tok.word.lowercase(), vocab)) {
            val parsed = readWordNumber(tokens, i, vocab)
            if (parsed != null) {
                val (value, next) = parsed
                val end = tokens[next - 1].end
                out.add(SpokenNumber(value, tok.start, end))
                i = next
                continue
            }
        }
        i++
    }
    return out
}

/** Chinese number characters: digits, units and the decimal point. */
private val CHINESE_NUMBER_CHARS = setOf(
    '零', '一', '二', '两', '三', '四', '五', '六', '七', '八', '九',
    '十', '百', '千', '万', '点'
)

private val CHINESE_DIGITS = mapOf(
    '零' to 0.0, '一' to 1.0, '二' to 2.0, '两' to 2.0, '三' to 3.0,
    '四' to 4.0, '五' to 5.0, '六' to 6.0, '七' to 7.0, '八' to 8.0, '九' to 9.0
)

/** One Chinese number-word run composed with the usual rules:
 * 二十五 is 25, 一百五十 is 150, 五十点五 is 50.5. Null when the
 * run is not a number. */
private fun parseChineseNumber(run: String): Double? {
    if (run.isEmpty()) return null
    var result = 0.0
    var section = 0.0
    var pending: Double? = null
    var seen = false
    var decimalPlace: Double? = null
    var decimal = 0.0
    for (ch in run) {
        val place = decimalPlace
        if (place != null) {
            val d = CHINESE_DIGITS[ch] ?: return null
            decimal += d * place
            decimalPlace = place / 10.0
            seen = true
            continue
        }
        when (ch) {
            '点' -> decimalPlace = 0.1
            '十' -> { section += (pending ?: 1.0) * 10.0; pending = null; seen = true }
            '百' -> { section += (pending ?: 1.0) * 100.0; pending = null; seen = true }
            '千' -> { section += (pending ?: 1.0) * 1000.0; pending = null; seen = true }
            '万' -> {
                val base = section + (pending ?: 0.0)
                result += (if (base == 0.0) 1.0 else base) * 10_000.0
                section = 0.0
                pending = null
                seen = true
            }
            else -> {
                pending = CHINESE_DIGITS[ch] ?: return null
                seen = true
            }
        }
    }
    if (!seen) return null
    return result + section + (pending ?: 0.0) + decimal
}

/** Every number in a Chinese sentence: digit runs (50, ５０) and
 * number-word runs (五十, 二十五), in order, with char positions. */
private fun spokenNumbersChinese(text: String): List<SpokenNumber> {
    val out = mutableListOf<SpokenNumber>()
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        if (ch in '0'..'9' || ch in '０'..'９') {
            var j = i
            var seenDot = false
            while (j < text.length &&
                (text[j] in '0'..'9' || text[j] in '０'..'９' || (text[j] == '.' && !seenDot))
            ) {
                if (text[j] == '.') seenDot = true
                j++
            }
            val raw = text.substring(i, j).map { c ->
                if (c in '０'..'９') '0' + (c - '０') else c
            }.joinToString("")
            raw.toDoubleOrNull()?.let { out.add(SpokenNumber(it, i, j)) }
            i = j
            continue
        }
        if (ch in CHINESE_NUMBER_CHARS) {
            var j = i
            while (j < text.length && text[j] in CHINESE_NUMBER_CHARS) j++
            parseChineseNumber(text.substring(i, j))?.let { out.add(SpokenNumber(it, i, j)) }
            i = j
            continue
        }
        i++
    }
    return out
}

private val ASSET_WORDS = mapOf(
    "btc" to "BTC", "bitcoin" to "BTC", "bitcóin" to "BTC",
    // v1.1.44: mishearings from the 2026-12-02 phone tests.
    "bitscoin" to "BTC", "beatscoin" to "BTC", "bitcon" to "BTC",
    "eth" to "ETH", "ethereum" to "ETH", "ether" to "ETH",
    "eterium" to "ETH", "etherium" to "ETH", "ethirium" to "ETH",
    "xrp" to "XRP", "ripple" to "XRP",
    "sol" to "SOL", "solana" to "SOL",
    "doge" to "DOGE", "dogecoin" to "DOGE",
    "bnb" to "BNB", "binance" to "BNB",
    "hype" to "HYPE", "hyperliquid" to "HYPE",
    "zec" to "ZEC", "zcash" to "ZEC",
    // Arabic coin names, as the recognizer returns them.
    "بيتكوين" to "BTC",
    "إيثيريوم" to "ETH", "ايثيريوم" to "ETH", "إيثريوم" to "ETH",
    "سولانا" to "SOL", "دوجكوين" to "DOGE", "ريبل" to "XRP",
    "بينانس" to "BNB", "زدكاش" to "ZEC", "هايبرليكويد" to "HYPE",
)

/** Multi-word coin names, checked before single words. */
private val ASSET_PHRASES = mapOf(
    "bit coin" to "BTC",
    "زد كاش" to "ZEC",
    "بيت كوين" to "BTC",
    "比特币" to "BTC",
    "以太坊" to "ETH",
    "索拉纳" to "SOL",
    "狗狗币" to "DOGE",
    "币安币" to "BNB"
)

/** The answer when no market for the asset is loaded: a plain yes
 * that names the asset, in the turn language. */
fun assetAvailableAnswer(asset: String, language: VoiceLanguage = VoiceLanguage.ENGLISH): String {
    val name = ASSET_LABELS[asset] ?: asset
    return when (language) {
        VoiceLanguage.ENGLISH -> "Yes, $name can be traded on Prognos Labs."
        VoiceLanguage.FRENCH -> "Oui, on peut trader $name sur Prognos Labs."
        VoiceLanguage.SPANISH -> "Sí, $name se puede operar en Prognos Labs."
        VoiceLanguage.PORTUGUESE -> "Sim, $name pode ser negociado na Prognos Labs."
        VoiceLanguage.GERMAN -> "Ja, $name kann auf Prognos Labs gehandelt werden."
        VoiceLanguage.TURKISH -> "Evet, $name Prognos Labs'te alınıp satılabilir."
        VoiceLanguage.ARABIC -> "نعم، يمكن تداول $name على Prognos Labs."
        VoiceLanguage.YORUBA -> "Bẹẹni, a le ṣowo $name lori Prognos Labs."
        VoiceLanguage.HAUSA -> "Eh, ana iya ciniki $name a Prognos Labs."
        VoiceLanguage.FILIPINO -> "Oo, puwedeng i-trade ang $name sa Prognos Labs."
        VoiceLanguage.CHINESE -> "可以，${name}可以在Prognos Labs上交易。"
        VoiceLanguage.IGBO -> "Ee, a pụrụ ịzụ ahịa $name na Prognos Labs."
    }
}

/**
 * Words for trading itself in one language: the verb "to trade"
 * and the noun "trading", not the buy and sell verbs, which the
 * vocab already holds. A bare "can I trade Bitcoin" names no buy
 * or sell verb, so without these the question has no trading word
 * at all and falls through to the refusal. Each language lists its
 * own spellings, with and without accents, the way the vocab does.
 */
private fun tradeWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("trade", "trading")
    VoiceLanguage.FRENCH -> setOf("trader", "trading", "négocier", "negocier", "échanger", "echanger")
    VoiceLanguage.SPANISH -> setOf("operar", "comerciar", "negociar", "trade", "trading")
    VoiceLanguage.PORTUGUESE -> setOf("negociar", "operar", "trade", "trading")
    VoiceLanguage.GERMAN -> setOf("handeln", "traden", "trading", "tauschen")
    VoiceLanguage.TURKISH -> setOf("trade", "trading", "işlem", "islem", "alım satım", "alim satim", "al sat")
    VoiceLanguage.ARABIC -> setOf("تداول", "التداول", "أتداول", "اتداول", "تداولات")
    VoiceLanguage.YORUBA -> setOf("ṣowo", "sowo", "iṣowo", "isowo", "trade", "trading")
    // v1.1.42: Yoruba speakers say "trade" itself ("Ṣe trade
    // Ethereum", heard as "C-Trade"). Without the loanword the
    // trade verb was invisible in Yoruba and the order fell to
    // the question path.
    VoiceLanguage.HAUSA -> setOf("ciniki", "kasuwanci")
    VoiceLanguage.FILIPINO -> setOf("mag-trade", "magtrade", "itrade", "trade", "trading", "kalakalan")
    VoiceLanguage.CHINESE -> setOf("交易", "买卖")
    VoiceLanguage.IGBO -> setOf("ịzụ ahịa", "izu ahia", "ahịa", "ahia")
}

/** Words that set a price limit below a price, in each language. */
private fun limitBelowWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("below", "under", "beneath", "less", "lower")
    VoiceLanguage.SPANISH -> setOf("debajo", "por debajo", "menos")
    VoiceLanguage.FRENCH -> setOf("dessous", "au-dessous", "moins")
    VoiceLanguage.PORTUGUESE -> setOf("abaixo", "menos")
    VoiceLanguage.GERMAN -> setOf("unter", "unterhalb", "weniger")
    VoiceLanguage.TURKISH -> setOf("altında", "altinda", "aşağı", "asagi")
    VoiceLanguage.ARABIC -> setOf("أقل", "اقل", "تحت")
    VoiceLanguage.YORUBA -> setOf("lábẹ́", "labe")
    VoiceLanguage.HAUSA -> setOf("ƙasa", "kasa")
    VoiceLanguage.FILIPINO -> setOf("sa ibaba", "ibaba", "sa ilalim", "mababa", "mas mababa", "below")
    VoiceLanguage.CHINESE -> setOf("低于")
    VoiceLanguage.IGBO -> setOf("n'okpuru", "nokpuru")
}

/** Words that set a price limit above a price, in each language. */
private fun limitAboveWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("above", "over", "more", "higher")
    VoiceLanguage.SPANISH -> setOf("encima", "por encima", "más", "mas")
    VoiceLanguage.FRENCH -> setOf("au-dessus", "plus")
    VoiceLanguage.PORTUGUESE -> setOf("acima", "mais")
    VoiceLanguage.GERMAN -> setOf("über", "uber", "oberhalb", "mehr")
    VoiceLanguage.TURKISH -> setOf("üstünde", "ustunde", "yukarı", "yukari")
    VoiceLanguage.ARABIC -> setOf("فوق", "أعلى", "اعلى")
    VoiceLanguage.YORUBA -> setOf("lókè", "loke")
    VoiceLanguage.HAUSA -> setOf("sama")
    VoiceLanguage.FILIPINO -> setOf("sa itaas", "itaas", "mataas", "mas mataas", "above")
    VoiceLanguage.CHINESE -> setOf("高于")
    VoiceLanguage.IGBO -> setOf("n'elu", "nelu")
}

/**
 * A price the user named as a limit on a trade: "trade Bitcoin
 * below 35" wants the outcome at 0.35 or less, not $35. [start]
 * and [end] cover the whole limit phrase, so its words never
 * count as a direction; [numberStart] is the number itself, so
 * it never counts as the amount.
 */
private data class PriceLimit(
    val below: Boolean,
    val price: Double,
    val start: Int,
    val end: Int,
    val numberStart: Int
)

/**
 * Finds a price limit in the sentence, if any: a below/above word
 * with a number right after it. The number must read as an outcome
 * price (35 is 0.35, 0.35 stays 0.35); 100 or more is dollars or an
 * amount, never a Yes/No price. A number that belongs to a market's
 * own question ("above 90k") is the market, not a limit.
 */
private fun findPriceLimit(
    lower: String,
    candidates: List<Market>,
    language: VoiceLanguage
): PriceLimit? {
    val numbers = spokenNumbers(lower, language)
    if (numbers.isEmpty()) return null
    val tokens = tokenize(lower)
    for (n in numbers) {
        // v1.1.31: a number that follows another number is an
        // amount, not a limit. "Buy bitcoin above 58k 50" put the
        // 50 two tokens after "above", and the old two-token
        // lookback read it as a 0.50 limit and threw the $50 away.
        val immediate = tokens.filter { it.end <= n.start }.lastOrNull()
        if (immediate != null && digitNumber(immediate.word) != null) continue
        val before = tokens.filter { it.end <= n.start }.takeLast(2)
        for (tok in before) {
            val w = tok.word.lowercase()
            val below = w in limitBelowWords(language)
            val above = !below && w in limitAboveWords(language)
            if (!below && !above) continue
            val price = when {
                n.value > 0 && n.value < 1 -> n.value
                n.value >= 1 && n.value < 100 -> n.value / 100.0
                else -> continue
            }
            if (candidates.any { numberAppearsIn(it.question, n.value) }) continue
            return PriceLimit(below, price, tok.start, n.end, n.start)
        }
    }
    return null
}

private fun formatOutcomePrice(v: Double): String =
    String.format(java.util.Locale.US, "%.2f", v)

/**
 * "Can I trade" in one language, for the HowToTrade branch: the
 * question form that needs no "how" word. Each language brings
 * its own phrasing, with and without accents.
 */
private fun canTradePhrases(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("can i trade")
    VoiceLanguage.FRENCH -> setOf("puis-je trader", "puis je trader", "je peux trader", "peut-on trader", "on peut trader")
    VoiceLanguage.SPANISH -> setOf("puedo operar", "puedo comerciar", "puedo negociar", "se puede operar")
    VoiceLanguage.PORTUGUESE -> setOf("posso negociar", "posso operar", "posso trader", "consigo negociar")
    VoiceLanguage.GERMAN -> setOf("kann ich handeln", "kann ich traden", "kann man handeln")
    VoiceLanguage.TURKISH -> setOf("trade yapabilir miyim", "işlem yapabilir miyim", "islem yapabilir miyim", "al sat yapabilir miyim")
    VoiceLanguage.ARABIC -> setOf("هل يمكنني التداول", "هل أستطيع التداول", "هل استطيع التداول", "يمكنني التداول")
    VoiceLanguage.YORUBA -> setOf("ṣe mo le ṣowo", "se mo le sowo", "ṣe mo le ra", "se mo le ra")
    VoiceLanguage.HAUSA -> setOf("zan iya ciniki", "zan iya saya", "ina iya ciniki")
    VoiceLanguage.FILIPINO -> setOf("puwede ba akong mag-trade", "pwede ba akong mag-trade", "puwede ba akong magtrade", "pwede ba akong magtrade", "puwede bang mag-trade", "pwede bang mag-trade", "maaari ba akong mag-trade")
    VoiceLanguage.CHINESE -> setOf("我可以交易吗", "我可以交易", "可以交易吗")
    VoiceLanguage.IGBO -> setOf("enwere m ike ịzụ ahịa", "enwere m ike izu ahia", "m nwere ike ịzụ ahịa", "m nwere ike izu ahia")
}

/**
 * "In" or "on Prognos Labs" in one language. Matched as a plain
 * substring, because every phrase carries the brand name, so a
 * false hit is not possible. Turkish glues the
 * preposition onto the name, so those forms are listed as written.
 */
private fun inPrognosPhrases(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("in prognos", "on prognos")
    VoiceLanguage.FRENCH -> setOf("sur prognos", "dans prognos", "chez prognos")
    VoiceLanguage.SPANISH -> setOf("en prognos")
    VoiceLanguage.PORTUGUESE -> setOf("na prognos", "em prognos", "no prognos")
    VoiceLanguage.GERMAN -> setOf("bei prognos", "auf prognos", "in prognos")
    VoiceLanguage.TURKISH -> setOf("prognos'ta", "prognos’ta", "prognosta", "prognos'te", "prognoste", "prognos labs'ta", "prognos labs’ta", "prognos labs'te", "prognos labs’te")
    VoiceLanguage.ARABIC -> setOf("في prognos", "على prognos", "في بروغنوس", "على بروغنوس")
    VoiceLanguage.YORUBA -> setOf("ni prognos", "lori prognos", "ninu prognos")
    VoiceLanguage.HAUSA -> setOf("a prognos", "cikin prognos")
    VoiceLanguage.FILIPINO -> setOf("sa prognos", "ng prognos", "nasa prognos")
    VoiceLanguage.CHINESE -> setOf("在prognos", "在 prognos", "prognos上", "prognos上有")
    VoiceLanguage.IGBO -> setOf("na prognos", "n'ime prognos", "nime prognos")
}

/** The "is" / "are" question starter in one language, for "is X
 * on Prognos Labs". Chinese needs none: "in Prognos" already
 * catches it. */
private fun isAreStarters(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("is ", "are ")
    VoiceLanguage.FRENCH -> setOf("est-ce", "est-il", "est-elle", "est ")
    VoiceLanguage.SPANISH -> setOf("está ", "esta ", "hay ")
    VoiceLanguage.PORTUGUESE -> setOf("está ", "esta ", "há ", "ha ", "tem ")
    VoiceLanguage.GERMAN -> setOf("ist ", "gibt es ")
    VoiceLanguage.TURKISH -> setOf("var mı", "var mi")
    VoiceLanguage.ARABIC -> setOf("هل ")
    VoiceLanguage.YORUBA -> setOf("ṣe ", "se ", "ǹjẹ́ ", "nje ")
    VoiceLanguage.HAUSA -> setOf("shin ", "akwai ")
    VoiceLanguage.FILIPINO -> setOf("nasa ", "may ", "mayroon bang ", "meron bang ", "puwede ba ", "pwede ba ")
    VoiceLanguage.CHINESE -> emptySet()
    VoiceLanguage.IGBO -> setOf("ọ bụ ", "o bu ", "enwere ")
}

/**
 * "Tell me about" in one language, for the asset question branch:
 * "tell me about Ethereum" names the coin and asks about it. The
 * bare word "about" counts in English ("what about Bitcoin?"); in
 * the other languages only the full phrase counts, so a stray
 * "about" in another language cannot misfire.
 */
private fun tellAboutPhrases(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("tell me about", "what about", "about")
    VoiceLanguage.SPANISH -> setOf("háblame de", "hablame de", "qué hay de", "que hay de", "cuéntame de", "cuentame de")
    VoiceLanguage.FRENCH -> setOf("parle-moi de", "parle moi de", "dis-moi", "dis moi", "à propos de", "a propos de")
    VoiceLanguage.PORTUGUESE -> setOf("fale-me sobre", "fale me sobre", "me fale sobre", "me conta sobre", "sobre")
    VoiceLanguage.GERMAN -> setOf("erzähl mir über", "erzahl mir uber", "erzähle mir über", "was ist mit")
    VoiceLanguage.TURKISH -> setOf("hakkında anlat", "hakkinda anlat", "hakkında", "hakkinda")
    VoiceLanguage.ARABIC -> setOf("أخبرني عن", "اخبرني عن", "ماذا عن")
    VoiceLanguage.IGBO -> setOf("gwa m maka", "banyere")
    VoiceLanguage.YORUBA -> setOf("sọ fun mi nípa", "so fun mi nipa", "nípa", "nipa")
    VoiceLanguage.HAUSA -> setOf("faɗa mini game da", "fada mini game da", "game da")
    VoiceLanguage.FILIPINO -> setOf("sabihin mo sa akin ang tungkol sa", "sabihin mo sa akin", "tungkol sa", "ano ang tungkol sa")
    VoiceLanguage.CHINESE -> setOf("告诉我", "关于")
}

/**
 * v1.1.26: "Is Bitcoin in Prognos Labs?" and "Can I trade Bitcoin
 * on Prognos Labs?" were heard exactly right and still refused:
 * no branch answers whether an asset is on Prognos Labs, and the
 * price, news and market branches all need their own trigger
 * words. An asset is named and the sentence asks whether it can
 * be traded here or is on Prognos Labs.
 * v1.1.27: the same question in any of the 12 languages. The
 * v1.1.26 branch was English only, so a Portuguese "Posso
 * negociar Bitcoin?" still got the Portuguese refusal: no
 * translated knowledge topic catches a bare "can I trade" either.
 * A "how" question is not availability, it is HowToTrade, so it
 * is excluded here.
 */
private fun isAssetAvailabilityQuestion(
    lower: String,
    mention: Pair<String, Int>?,
    language: VoiceLanguage
): Boolean {
    if (mention == null) return false
    if (lower.contains(howWord(language))) return false
    if (containsAnyWord(lower, tradeWords(language))) return true
    if (inPrognosPhrases(language).any { lower.contains(it) }) return true
    val trimmed = lower.trim()
    if (isAreStarters(language).any { trimmed.startsWith(it) } && lower.contains("prognos")) return true
    return false
}

/** Where the first asset word sits in the text, if any. */
fun assetMention(text: String): Pair<String, Int>? {
    val lower = text.lowercase()
    for ((phrase, code) in ASSET_PHRASES) {
        val at = lower.indexOf(phrase)
        if (at >= 0) return code to at
    }
    val tokens = tokenize(text)
    for (tok in tokens) {
        val code = ASSET_WORDS[tok.word.lowercase()] ?: continue
        return code to tok.start
    }
    // v1.1.28: a misheard coin name must still count. The reported
    // \"Ethereum\" came back as "Ecterium" and the app refused the
    // question because no asset was named. A token that is close to
    // a coin name counts: edit distance 3 or less, at least 6
    // letters, same first and last letter, so the first and last
    // sounds the recognizer usually gets right still anchor it.
    // But never a word the parser already understands in any
    // language: "balance" is 2 edits from "binance", and "show my
    // balance" opened a BNB market instead of the dashboard. The
    // best match wins, and a tie is no match at all.
    var bestCode: String? = null
    var bestPos = -1
    var bestDist = Int.MAX_VALUE
    var tied = false
    for (tok in tokens) {
        val word = tok.word.lowercase()
        if (word.length < 6) continue
        if (word in KNOWN_VOICE_WORDS) continue
        for ((key, code) in ASSET_WORDS) {
            if (key.length < 5) continue
            if (word.first() != key.first() || word.last() != key.last()) continue
            val d = levenshtein(word, key)
            if (d <= 3 && d < bestDist) {
                bestDist = d
                bestCode = code
                bestPos = tok.start
                tied = false
            } else if (d <= 3 && d == bestDist && code != bestCode) {
                tied = true
            }
        }
    }
    if (bestCode != null && !tied) return bestCode to bestPos
    return null
}

/**
 * Every word the parser already understands, in every language:
 * greeting, question, trading, navigation and balance words. The
 * fuzzy asset match must never claim one of these as a coin.
 */
private val KNOWN_VOICE_WORDS: Set<String> by lazy {
    val words = mutableSetOf<String>()
    fun addAll(phrases: Iterable<String>) {
        for (phrase in phrases) {
            phrase.lowercase().split(' ', '-', '\'').forEach { w ->
                val clean = w.trim('.', '?', '!', ',', ';', ':')
                if (clean.isNotEmpty()) words += clean
            }
        }
    }
    for (language in VoiceLanguage.values()) {
        val v = vocabFor(language)
        addAll(v.yesWords)
        addAll(v.noWords)
        addAll(v.cancelWords)
        addAll(v.buyVerbs)
        addAll(v.sellVerbs)
        addAll(v.upWords)
        addAll(v.downWords)
        addAll(v.helloPhrases)
        addAll(v.howAreYouPhrases)
        addAll(v.checkInPhrases)
        addAll(v.questionStarters)
        addAll(v.priceWords)
        addAll(v.liquidWords)
        addAll(v.newsWords)
        addAll(v.balanceWords)
        addAll(v.marketWords)
        addAll(v.tradingOpenWords)
        addAll(v.navVerbs)
        addAll(v.navTargets.keys)
        addAll(v.numberWords.keys)
        addAll(v.truncatedTailWords)
        addAll(tellAboutPhrases(language))
    }
    words
}

/** Plain edit distance between two words, for the fuzzy asset
 * match above. Small and pure, so the unit tests can pin it. */
fun levenshtein(a: String, b: String): Int {
    if (a == b) return 0
    if (a.isEmpty()) return b.length
    if (b.isEmpty()) return a.length
    var prev = IntArray(b.length + 1) { it }
    var cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
        }
        val tmp = prev
        prev = cur
        cur = tmp
    }
    return prev[b.length]
}

/**
 * Fixes the usual mishearings of the trading words before parsing,
 * so one wrong sound does not lose the whole order. Each language
 * brings its own mishearings from its vocab; the English start-of
 * -sentence fix ("by 50 yes" is "buy 50 yes", "cell 20 no" is
 * "sell 20 no") stays English-only, and only when the next word
 * is an amount or a side, so "by when does trading open" is left
 * alone. Compound number words are split first: German
 * "einundzwanzig" is 21, Spanish "veinticinco" is 25, and the
 * Arabic "and" prefix و stuck to a number word ("وخمسون" is
 * "and fifty") is split only when the rest is a number word.
 */
fun normalizeHeard(text: String, language: VoiceLanguage = VoiceLanguage.ENGLISH): String {
    var t = text.trim()
    // v1.1.48: a decimal comma ("25,5" in European locales) is a
    // decimal point, not two numbers. Only a comma with one or two
    // digits after it converts; a thousands comma ("90,000") keeps
    // its shape for the market matchers.
    t = t.replace(Regex("(?<=\\d),(?=\\d{1,2}(?!\\d))"), ".")
    // v1.1.15: the recognizer writes a curly apostrophe ("What’s");
    // the matchers use a straight one. Normalise it first, so
    // "what's" matches in every branch that checks for it.
    t = t.replace('’', '\'').replace('‘', '\'')
    // v1.1.52 rehearsal fix: recognizer transcripts end with a
    // full stop ("Take me to the markets.", "Buy 25 dollars
    // Bitcoin up."). The stop stuck to the last word, so
    // whole-word matchers missed it and the parser asked
    // instead of acting. Strip sentence punctuation that ends
    // a word (followed by a space or the end of the text).
    // A dot or comma between digits ("2.5", "90,000") is not
    // followed by a space, so amounts keep their shape.
    t = t.replace(Regex("[.!?;:,،…。！？；：]+(?=\\s|$)"), "")
    t = t.replace(Regex("[\"«»]"), "")
    // Voice intent fix: Turkish dotted capital I. The root locale
    // lowercases İ to i plus a combining dot, so "İptal et" never
    // matched the cancel word "iptal". Map İ to i and I to ı first.
    if (language == VoiceLanguage.TURKISH) {
        t = t.replace('İ', 'i').replace('I', 'ı')
    }
    // Voice intent fix: "don't" tokenizes to "don" + "t", so the
    // negation was invisible to every matcher. Write the common
    // contractions out in full before parsing.
    t = t.replace(Regex("\\bdon't\\b", RegexOption.IGNORE_CASE), "do not")
        .replace(Regex("\\bdont\\b", RegexOption.IGNORE_CASE), "do not")
        .replace(Regex("\\bdoesn't\\b", RegexOption.IGNORE_CASE), "does not")
        .replace(Regex("\\bdoesnt\\b", RegexOption.IGNORE_CASE), "does not")
        .replace(Regex("\\bdidn't\\b", RegexOption.IGNORE_CASE), "did not")
        .replace(Regex("\\bdidnt\\b", RegexOption.IGNORE_CASE), "did not")
        .replace(Regex("\\bcan't\\b", RegexOption.IGNORE_CASE), "cannot")
        .replace(Regex("\\bcant\\b", RegexOption.IGNORE_CASE), "cannot")
    if (language == VoiceLanguage.GERMAN) {
        t = t.replace(
            Regex("(ein|zwei|drei|vier|fünf|sechs|sieben|acht|neun)und(zwanzig|dreißig|vierzig|fünfzig|sechzig|siebzig|achtzig|neunzig)", RegexOption.IGNORE_CASE),
            "$1 und $2"
        )
        t = t.replace(
            Regex("(ein|zwei|drei|vier|fünf|sechs|sieben|acht|neun)(hundert|tausend)", RegexOption.IGNORE_CASE),
            "$1 $2"
        )
    }
    if (language == VoiceLanguage.SPANISH) {
        t = t.replace(
            Regex("veinti(uno|dos|dós|tres|trés|cuatro|cinco|seis|siete|ocho|nueve)", RegexOption.IGNORE_CASE),
            "veinte y $1"
        )
    }
    if (language == VoiceLanguage.ARABIC) {
        // "بعشرة دولارات" (for ten dollars): the بـ prefix on a
        // number word is the preposition, not part of the number.
        // Strip it so the amount reader sees the number word.
        val arabicNums = vocabFor(language).numberWords.keys
        t = t.split(" ").joinToString(" ") { tok ->
            if (tok.length > 1 && tok.startsWith("ب") && tok.drop(1) in arabicNums) tok.drop(1) else tok
        }
        val nums = vocabFor(language).numberWords.keys
            .filter { it.length > 1 }.sortedByDescending { it.length }
        for (n in nums) {
            t = t.replace(Regex("(^|\\s)و" + Regex.escape(n)), "$1 $n")
        }
    }
    val vocab = vocabFor(language)
    for ((re, rep) in vocab.mishearings) t = re.replace(t, rep)
    if (language != VoiceLanguage.ENGLISH) return t
    // "by 50 yes..." and "cell 20 no..." at the start of a sentence:
    // the trade verbs, misheard. Only when the next word is an amount
    // or a side, so "by when does trading open" is left alone.
    val amountOrSide = Regex(
        "^(fifty|sixty|seventy|eighty|ninety|twenty|thirty|forty|ten|one|two|three|four|five|six|seven|eight|nine|eleven|twelve|hundred|thousand|\\d|yes|no|up|down|a\\b)",
        RegexOption.IGNORE_CASE
    )
    val first = t.trimStart()
    val startVerb = when {
        first.startsWith("by ", ignoreCase = true) || first.equals("by", ignoreCase = true) -> "by" to 2
        first.startsWith("bye ", ignoreCase = true) || first.equals("bye", ignoreCase = true) -> "bye" to 3
        first.startsWith("cell ", ignoreCase = true) || first.equals("cell", ignoreCase = true) -> "cell" to 4
        else -> null
    }
    if (startVerb != null) {
        val rest = first.substring(startVerb.second).trimStart()
        if (amountOrSide.containsMatchIn(rest)) {
            t = if (startVerb.first == "cell") "sell $rest" else "buy $rest"
        }
    }
    return t
}

/** How much a parse is worth when several recognition candidates
 * compete: an order beats a question, a question beats an
 * ask-again, and an ask-again beats a refusal. Shared by the
 * single-language and the multi-language scorers, so the two
 * cannot drift apart. */
internal fun parseScore(parsed: VoiceParseResult): Int = when (parsed) {
    is VoiceParseResult.Order -> 3
    is VoiceParseResult.QuickSell -> 3
    is VoiceParseResult.ProfitSellRule -> 3
    is VoiceParseResult.CancelProfitSell -> 3
    is VoiceParseResult.ClearMemory -> 3
    is VoiceParseResult.Cancelled -> 3
    is VoiceParseResult.Question -> 2
    is VoiceParseResult.Navigate -> 2
    is VoiceParseResult.AskAgain -> 1
    is VoiceParseResult.OutOfScope -> 0
}

/**
 * Scores every recognition candidate against what the app can
 * actually do, and takes the best parse instead of trusting the top
 * result blindly. An order beats a question, a question beats an
 * ask-again, and an ask-again beats a refusal; the recognizer order
 * breaks every tie, so the top result still wins when two candidates
 * parse equally well. Returns the winning parse and the (normalized)
 * words it came from, so the history and the voice check use what the
 * app understood, not a candidate it threw away. Never guesses: when
 * no candidate parses as anything, the answer is AskAgain.
 */
fun parseBestVoiceUtterance(
    candidates: List<String>,
    markets: List<Market>,
    currentMarketId: String? = null,
    language: VoiceLanguage = VoiceLanguage.ENGLISH,
    pending: PendingDisambiguation? = null,
    rememberedSide: TradeSide? = null
): Pair<VoiceParseResult, String> {
    var best: VoiceParseResult? = null
    var bestScore = -1
    var bestText = ""
    for (candidate in candidates) {
        val norm = normalizeHeard(candidate, language)
        val parsed = parseVoiceUtterance(norm, markets, currentMarketId, language, pending, rememberedSide)
        val score = parseScore(parsed)
        if (score > bestScore) {
            bestScore = score
            best = parsed
            bestText = norm
        }
    }
    if (bestScore <= 0) {
        // Nothing parsed as an order or a question. When none of the
        // candidates even looks like a question, this is noise the
        // recognizer misheard, not a question to refuse: ask the user
        // to repeat instead of guessing or refusing. A real
        // out-of-scope question ("what is the weather") keeps its
        // refusal.
        val questionWords = vocabFor(language).questionStarters
        val anyQuestionLike = candidates.any { c ->
            val l = normalizeHeard(c, language).lowercase()
            questionWords.any { l.contains(it) }
        }
        if (!anyQuestionLike) {
            return VoiceParseResult.AskAgain(vocabFor(language).askAgain) to bestText
        }
    }
    return (best ?: VoiceParseResult.AskAgain(vocabFor(language).askAgain)) to bestText
}

/**
 * v1.1.28: the same scoring, but every candidate is parsed in its
 * own language. The cloud recognizer can report two transcripts
 * for one turn: the auto-detected one, and a retry forced to the
 * language set in Settings, when the two disagree. The reported
 * accented English was detected as Portuguese, so the auto
 * transcript was Portuguese garbage and the forced English one
 * was the real sentence; parsing each in its own language lets
 * the better parse win instead of trusting the detector. The
 * winner's language comes back too, so the answer is spoken in
 * the language the winning words were actually in. The recognizer
 * order still breaks ties, so a genuine other-language turn wins
 * its tie against the forced retry.
 */
fun parseBestVoiceUtteranceMulti(
    candidates: List<Pair<String, VoiceLanguage>>,
    markets: List<Market>,
    currentMarketId: String? = null,
    pending: PendingDisambiguation? = null,
    rememberedSide: TradeSide? = null
): Triple<VoiceParseResult, String, VoiceLanguage> {
    var best: VoiceParseResult? = null
    var bestScore = -1
    var bestText = ""
    var bestLanguage = candidates.firstOrNull()?.second ?: VoiceLanguage.ENGLISH
    for ((candidate, language) in candidates) {
        val norm = normalizeHeard(candidate, language)
        val parsed = parseVoiceUtterance(norm, markets, currentMarketId, language, pending, rememberedSide)
        val score = parseScore(parsed)
        if (score > bestScore) {
            bestScore = score
            best = parsed
            bestText = norm
            bestLanguage = language
        }
    }
    if (bestScore <= 0) {
        val firstLanguage = candidates.firstOrNull()?.second ?: VoiceLanguage.ENGLISH
        val questionWords = vocabFor(firstLanguage).questionStarters
        val anyQuestionLike = candidates.any { (c, language) ->
            val l = normalizeHeard(c, language).lowercase()
            questionWords.any { l.contains(it) }
        }
        if (!anyQuestionLike) {
            return Triple(
                VoiceParseResult.AskAgain(vocabFor(firstLanguage).askAgain),
                bestText,
                bestLanguage
            )
        }
    }
    return Triple(
        best ?: VoiceParseResult.AskAgain(vocabFor(bestLanguage).askAgain),
        bestText,
        bestLanguage
    )
}
fun formatVoiceAmount(v: Double): String {
    // Plain decimal notation only: the server amount check rejects
    // scientific notation, and Double.toString emits it for very
    // large or small values.
    if (!v.isFinite()) return "0"
    return java.math.BigDecimal(v.toString()).stripTrailingZeros().toPlainString()
}

/** Short plain label for the confirm card, e.g. "BTC close above $90k". */
fun marketShortLabel(market: Market): String =
    market.question.removePrefix("Will ").removeSuffix("?").trim()

private fun numberAppearsIn(question: String, value: Double): Boolean {
    val q = question.lowercase()
    val candidates = mutableListOf<String>()
    if (value == value.toLong().toDouble()) {
        val whole = value.toLong().toString()
        candidates.add(whole)
        candidates.add(whole.replace(Regex("(\\d)(?=(\\d{3})+$)"), "$1,"))
        if (value >= 1000) {
            val k = value / 1000
            candidates.add("${if (k == k.toLong().toDouble()) k.toLong().toString() else k.toString()}k")
        }
        candidates.add("$$whole")
    }
    candidates.add(value.toString())
    // v1.1.29: a market question carries its window as a time
    // ("6:35PM-6:40PM"), and a bare substring match reads the
    // minutes as a price: "trade Bitcoin below 35" matched the 35
    // in "6:35PM", so the amount was thrown away as part of the
    // market. Times are never prices: strip them first.
    val qNoTimes = q.replace(Regex("\\d{1,2}:\\d{2}(\\s?[ap]m)?"), "")
    // v1.1.48: whole-number boundaries. A bare substring read the
    // amount 5 inside a 95k strike and threw a valid amount away.
    return candidates.filter { it.isNotBlank() }.any { candidate ->
        Regex("(?<![0-9])" + Regex.escape(candidate) + "(?![0-9])").containsMatchIn(qNoTimes)
    }
}

/** The time window inside a market question ("6:35PM-6:40PM ET"),
 * as the user would say it, or null when the market has none. */
private fun marketWindow(question: String, language: VoiceLanguage): String? {
    val m = Regex("""(\d{1,2}:\d{2}\s?[AP]M)\s*-\s*(\d{1,2}:\d{2}\s?[AP]M)""").find(question) ?: return null
    return "${m.groupValues[1]} ${vocabFor(language).timeToWord} ${m.groupValues[2]}"
}

/** The strike price inside a market question ("58k", "$90,000"),
 * as written there, or null when the market names no price. Times
 * are stripped first, so "6:35PM" never reads as a price. */
private fun marketStrike(question: String): String? {
    val q = question.replace(Regex("""\d{1,2}:\d{2}(\s?[ap]m)?"""), "")
    Regex("""\$?\d[\d,]*(\.\d+)?\s*k""").find(q)?.let { return it.value.trim() }
    Regex("""\$\d[\d,]*""").find(q)?.let { return it.value.trim() }
    return null
}

/** v1.1.38: the action verb in a sentence. A sell verb means
 * SELL; anything else opens as a BUY, because opening a position
 * always buys a contract (Yes or No) and only the word "sell"
 * makes it a sale. A bare "trade Bitcoin down" is a buy. */
private fun actionVerb(lower: String, language: VoiceLanguage): TradeVerb {
    val vocab = vocabFor(language)
    return if (containsAnyWord(lower, vocab.sellVerbs)) TradeVerb.SELL else TradeVerb.BUY
}

/** The spoken read-back in the language of the turn, e.g. Yoruba
 * "Ra 50 Yes lori Bitcoin". The verb and the side word come from
 * the vocab, so the sentence is never half English. */
fun buildReadback(vocab: LanguageVocab, side: TradeSide, amount: Double, marketLabel: String, verb: TradeVerb = TradeVerb.BUY): String {
    val verbWord = if (verb == TradeVerb.SELL) vocab.verbSell else vocab.verbBuy
    val sideWord = if (side == TradeSide.UP) vocab.sideYes else vocab.sideNo
    return fill(vocab.readbackOrder, "verb" to verbWord, "amount" to formatVoiceAmount(amount), "side" to sideWord, "market" to marketLabel)
}

/**
 * v1.1.31: the question the app asks when two markets for one coin
 * cannot be told apart. It asks for what actually differs between
 * them, and it names the real options instead of a made-up example.
 * The old text always said "for example above 90k", even when no
 * 90k market existed and the markets differed by time, not price,
 * so the user answered a price and the app asked for a price again.
 */
private fun disambiguationMessage(asset: String?, candidates: List<Market>, language: VoiceLanguage): String {
    val vocab = vocabFor(language)
    val windows = candidates.mapNotNull { marketWindow(it.question, language) }.distinct()
    if (windows.size >= 2) {
        val listed = windows.take(3).joinToString(", ${vocab.orWord} ")
        return fill(vocab.askWhichTime, "asset" to (asset ?: ""), "options" to listed)
    }
    val struck = candidates.firstOrNull { marketStrike(it.question) != null }
    if (struck != null) {
        val strike = marketStrike(struck.question)!!
        val dir = if (struck.question.lowercase().contains("below")) vocab.belowWord else vocab.aboveWord
        return fill(vocab.askWhichPrice, "asset" to (asset ?: ""), "dir" to dir, "strike" to strike)
    }
    return fill(vocab.askWhichPriceOrTime, "asset" to (asset ?: ""))
}

/** Month names, so a date is never mistaken for an amount: "buy
 * Bitcoin November 30" names the day, not $30. Full names and the
 * usual three-letter forms. */
private val MONTH_NAMES = setOf(
    "january", "jan", "february", "feb", "march", "mar", "april", "apr",
    "may", "june", "jun", "july", "jul", "august", "aug", "september",
    "sep", "sept", "october", "oct", "november", "nov", "december", "dec"
)

private val MONTH_FULL_NAMES = mapOf(
    "jan" to "january", "feb" to "february", "mar" to "march",
    "apr" to "april", "jun" to "june", "jul" to "july",
    "aug" to "august", "sep" to "september", "sept" to "september",
    "oct" to "october", "nov" to "november", "dec" to "december"
)

/** True when [number] is the day of a month ("November 30", "30
 * November"), not an amount or a price. The token right before or
 * right after the number must be a month name. */
private fun isDateNumber(text: String, number: SpokenNumber): Boolean {
    val tokens = tokenize(text)
    val before = tokens.filter { it.end <= number.start }.maxByOrNull { it.end }
    if (before != null && before.word.lowercase() in MONTH_NAMES) return true
    val after = tokens.filter { it.start >= number.end }.minByOrNull { it.start }
    if (after != null && after.word.lowercase() in MONTH_NAMES) return true
    return false
}

/** v1.1.38: true when [number] is part of a clock time ("6:30",
 * "6.30 pm"), not an amount or a price. The recognizer writes
 * times dotted ("6.30pm"), so the number reads as a decimal
 * (6.3). A time answer must never become the amount: in the
 * device test the which-time question was answered with
 * "6:30 p.m." and the app read back a $6.30 order never asked
 * for. A time-shaped
 * number sits inside a digits-colon-or-dot-digits match; the
 * number's span overlaps that match, whether the recognizer
 * wrote a colon ("6:30", two tokens) or a dot ("6.30", one). */
private fun isTimeNumber(text: String, number: SpokenNumber): Boolean {
    val re = Regex("""\d{1,2}[:.]\d{2}""")
    return re.findAll(text).any { it.range.first < number.end && number.start <= it.range.last }
}

/** The month and day the user named ("November 30"), with the month
 * in full, or null when the sentence names no date. */
private fun namedMonthDay(lower: String): Pair<String, Int>? {
    val tokens = tokenize(lower)
    for (i in tokens.indices) {
        val w = tokens[i].word.lowercase()
        if (w in MONTH_NAMES) {
            val full = MONTH_FULL_NAMES[w] ?: w
            val next = tokens.getOrNull(i + 1)?.word?.let { digitNumber(it)?.toInt() }
            if (next != null) return full to next
            val prev = tokens.getOrNull(i - 1)?.word?.let { digitNumber(it)?.toInt() }
            if (prev != null) return full to prev
        }
    }
    return null
}

/** The date inside a market question ("December 1"), or null when
 * the question names no date. */
private fun marketDate(question: String): String? {
    val m = Regex("""(january|february|march|april|may|june|july|august|september|october|november|december)\s+(\d{1,2})""", RegexOption.IGNORE_CASE)
        .find(question) ?: return null
    return "${m.groupValues[1].lowercase()} ${m.groupValues[2].toInt()}"
}

/**
 * v1.1.35: when the user names a date and no open market for the
 * coin is on that date, say so instead of silently offering another
 * date's windows. In the device test "November 30" was said
 * and the app offered
 * December 1 windows without a word, then read back a December 1
 * order. Empty when no date was named or the date matches.
 */
private fun dateMismatchNote(asset: String?, candidates: List<Market>, lower: String, language: VoiceLanguage): String {
    val vocab = vocabFor(language)
    val named = namedMonthDay(lower) ?: return ""
    val namedText = "${named.first.replaceFirstChar { it.uppercase() }} ${named.second}"
    if (candidates.any { it.question.lowercase().contains(namedText.lowercase()) }) return ""
    val next = candidates.firstNotNullOfOrNull { marketDate(it.question) } ?: return ""
    val nextText = next.replaceFirstChar { it.uppercase() }
    val coin = asset ?: "Bitcoin"
    return fill(vocab.dateMismatchNote, "date" to namedText, "coin" to coin, "next" to nextText)
}

/** One time of day as spoken or as written in a market question. */
private data class TimeOfDay(val hour: Int, val minute: Int, val ampm: String?)

/** True when two times name the same moment. A missing am/pm on
 * either side is a wildcard: "9.05" matches "9:05AM". */
private fun timesMatch(a: TimeOfDay, b: TimeOfDay): Boolean =
    a.hour == b.hour && a.minute == b.minute &&
        (a.ampm == null || b.ampm == null || a.ampm == b.ampm)

/** Every time in a sentence ("9.05am to 9.10am" gives two), in
 * order. The am/pm marker is optional. */
private fun namedTimes(lower: String): List<TimeOfDay> {
    val re = Regex("""(\d{1,2})[:.](\d{2})(?:\s*([ap])\.?\s*m\.?)?""")
    return re.findAll(lower).map {
        TimeOfDay(
            it.groupValues[1].toInt(),
            it.groupValues[2].toInt(),
            it.groupValues[3].takeIf { s -> s.isNotEmpty() }
        )
    }.toList()
}

/** The start and end of the time window in a market question
 * ("9:00AM-9:05AM"), or null when the question has no window. */
private fun marketWindowTimes(question: String): Pair<TimeOfDay, TimeOfDay>? {
    val times = namedTimes(question.lowercase())
    if (times.size < 2) return null
    return times[0] to times[1]
}

/**
 * v1.1.35: when several markets tie, prefer the one whose window
 * starts at the first time the user named. "9:05 to 9:10" must not
 * fall to the 9:00-9:05 window just because it expires sooner.
 */
private fun preferNamedWindow(tied: List<Market>, lower: String): Market? {
    val named = namedTimes(lower)
    if (named.isEmpty()) return null
    val starts = tied.filter { m ->
        val w = marketWindowTimes(m.question)
        w != null && timesMatch(named[0], w.first)
    }
    if (starts.isEmpty()) return null
    return starts.minByOrNull { if (it.end > 0) it.end else Long.MAX_VALUE }
}

/**
 * v1.1.31: one market's score when the user is picking between
 * markets for the same coin. A number from the market's own
 * question counts most; the above/below word counts a little; a
 * time the user named ("the 6:35 one") counts as much as the
 * number, because the 5-minute markets differ by time, not price.
 *
 * v1.1.35: a time range names TWO times, and one time matches both
 * the window that ends at it and the window that starts at it
 * ("9:05" is in "9:00AM-9:05AM" and in "9:05AM-9:10AM"). The old
 * score looked at the first time only, so "9.05am to 9.10am" tied
 * the two windows and the soonest-expiring tie-break picked the
 * 9:00-9:05 market, the wrong one. Score the whole range: the
 * start and the end each count, so the named window wins outright.
 */
private fun disambiguationScore(lower: String, market: Market, numbers: List<SpokenNumber>, language: VoiceLanguage = VoiceLanguage.ENGLISH): Int {
    var score = 0
    for (n in numbers) if (numberAppearsIn(market.question, n.value)) score += 2
    // v1.1.40: the user's direction word is in their own language,
    // not English. A Spanish "encima", French "au-dessus", Yoruba
    // "loke" or Filipino "mataas" must score the above market the
    // same way "above" does. The market question itself stays
    // English, because the questions come from the broker in
    // English. Only the spoken words are localized.
    val userAbove = limitAboveWords(language).any { lower.contains(it) } ||
        lower.contains("above") || lower.contains("over")
    val userBelow = limitBelowWords(language).any { lower.contains(it) } ||
        lower.contains("below") || lower.contains("under")
    if (userAbove && market.question.lowercase().contains("above")) score += 1
    if (userBelow && market.question.lowercase().contains("below")) score += 1
    val named = namedTimes(lower)
    val window = marketWindowTimes(market.question)
    if (named.isNotEmpty() && window != null) {
        if (timesMatch(named[0], window.first)) score += 2
        if (named.size >= 2 && timesMatch(named[1], window.second)) score += 2
        if (named.size == 1 && timesMatch(named[0], window.second)) score += 1
    }
    return score
}

/**
 * v1.1.31: the follow-up to a disambiguation question. Returns null
 * when the sentence is not a price or time answer at all, so the
 * normal parse runs instead. A price the user names settles the
 * market when it matches exactly one candidate; a time does the
 * same for the window markets. A number right after above/below is
 * the price, never the amount. When nothing matches, the question
 * is asked again with the real options, and the pending answer
 * stays live for one more try. The side and the amount come from
 * the first turn when the follow-up does not name them.
 */
private fun resolvePendingAnswer(
    clean: String,
    lower: String,
    markets: List<Market>,
    pending: PendingDisambiguation,
    language: VoiceLanguage
): VoiceParseResult? {
    val vocab = vocabFor(language)
    // v1.1.34: the app asked "Which market?" and the answer names
    // just the coin ("Bitcoin"). Continue the order the user already
    // started instead of resetting: the side and amount from the
    // pending carry over, and only the missing piece is asked next.
    val namedAsset = assetMention(clean)?.first
    if (pending.asset == null && namedAsset != null) {
        val named = markets.filter { it.asset == namedAsset }
        if (named.isEmpty()) return VoiceParseResult.AskAgain(vocab.askMarket, pending)
        if (named.size > 1) {
            return VoiceParseResult.AskAgain(
                disambiguationMessage(namedAsset, named, language),
                pending.copy(asset = namedAsset, candidateIds = named.map { it.id })
            )
        }
        val market = named.first()
        val side = pending.side ?: return VoiceParseResult.AskAgain(
            vocab.askSide,
            pending.copy(asset = namedAsset, candidateIds = listOf(market.id), marketId = market.id)
        )
        val amount = pending.amountUsd ?: return VoiceParseResult.AskAgain(
            vocab.askAmount,
            pending.copy(asset = namedAsset, side = side, candidateIds = listOf(market.id), marketId = market.id, suggestedAmountUsd = 50.0)
        )
        val amountErr = orderAmountError(formatVoiceAmount(amount))
        if (amountErr != null) return VoiceParseResult.AskAgain(amountErr, pending)
        if (amount <= 0) return VoiceParseResult.AskAgain(vocab.askAmount, pending)
        if (amount < MIN_BUY_USDT) return VoiceParseResult.AskAgain(
            vocab.minAmountNote,
            pending.copy(amountUsd = null, side = side, candidateIds = listOf(market.id), marketId = market.id, suggestedAmountUsd = 50.0)
        )
        val verb = pending.verb ?: actionVerb(lower, language)
        if (verb == TradeVerb.SELL && side == TradeSide.UP) return clarifySellUpResult(vocab, market, amount)
        val readback = buildReadback(vocab, side, amount, marketShortLabel(market), verb)
        return VoiceParseResult.Order(
            VoiceOrder(
                marketId = market.id,
                marketLabel = marketShortLabel(market),
                side = side,
                amountUsd = amount,
                readback = readback,
                language = language,
                verb = verb
            )
        )
    }
    val numbers = spokenNumbers(clean, language).filter { !isDateNumber(clean, it) && !isTimeNumber(clean, it) }
    // v1.1.40: a price word is in the spoken language, not English.
    // "encima 50" in Spanish, "loke 50" in Yoruba or "mataas 50" in
    // Filipino is a limit, never dollars. Before this the English
    // only check let a localized price word slip past, so the
    // bare-number branch below could take the 50 as the amount.
    val hasPriceWord = limitAboveWords(language).any { lower.contains(it) } ||
        limitBelowWords(language).any { lower.contains(it) } ||
        lower.contains("above") || lower.contains("over") ||
        lower.contains("below") || lower.contains("under")
    val timeRaw = Regex("""\d{1,2}[:.]\d{2}""").find(lower)?.value
    val time = timeRaw?.replace('.', ':')
    // v1.1.39: the app asked "how much?" for one market, and the
    // answer is just a number ("50", "fifty", "50 dollars"). A bare
    // number is the amount: it is the most natural answer to the
    // question, and before this it fell to the question path and
    // died. Only when the market is already settled (marketId set)
    // and the amount is still missing; a number while the app is
    // still asking which time never lands here, because that
    // pending has no marketId. A coin named in the answer must be
    // the pending coin, or it is a new order and the main path
    // takes it. Times and dates are already out of `numbers`, so
    // "6:30" can never become the amount, and a price word
    // ("above 50") is a limit, not dollars.
    if (pending.amountUsd == null && pending.marketId != null && pending.side != null &&
        time == null && !hasPriceWord
    ) {
        val side = pending.side
        val named = assetMention(clean)?.first
        if ((named == null || named == pending.asset) && numbers.size == 1) {
            val market = markets.firstOrNull { it.id == pending.marketId }
            if (market != null) {
                val amount = numbers.first().value
                val amountErr = orderAmountError(formatVoiceAmount(amount))
                if (amountErr != null) return VoiceParseResult.AskAgain(amountErr, pending)
                if (amount <= 0) return VoiceParseResult.AskAgain(vocab.askAmount, pending)
                if (amount < MIN_BUY_USDT) return VoiceParseResult.AskAgain(
                    vocab.minAmountNote,
                    pending.copy(suggestedAmountUsd = 50.0)
                )
                val verb = pending.verb ?: actionVerb(lower, language)
                if (verb == TradeVerb.SELL && side == TradeSide.UP) return clarifySellUpResult(vocab, market, amount)
                val readback = buildReadback(vocab, side, amount, marketShortLabel(market), verb)
                return VoiceParseResult.Order(
                    VoiceOrder(
                        marketId = market.id,
                        marketLabel = marketShortLabel(market),
                        side = side,
                        amountUsd = amount,
                        readback = readback,
                        language = language,
                        verb = verb
                    )
                )
            }
        }
    }
    // v1.1.42: the app asked "up or down?" for a named coin and the
    // answer is just the side ("down"). The coin and the verb carry
    // over from the pending; with the side settled, the amount is
    // asked next, or taken from the answer when it names one
    // ("down 50"). A price word ("loke 50") is a limit answer, not
    // a side, so it stays on the price path below. Before this the
    // side-only answer fell through to the question path and died
    // with "say it again", so a verb-only order could never
    // complete.
    if (pending.side == null && pending.asset != null && !hasPriceWord && time == null) {
        val sideWord = spokenSide(lower, vocab, language)
        if (sideWord != null) {
            val renamed = assetMention(clean)?.first
            if (renamed == null || renamed == pending.asset) {
                val marketId = pending.marketId ?: pending.candidateIds.singleOrNull()
                val market = marketId?.let { id -> markets.firstOrNull { it.id == id } }
                // The amount may already be carried by the pending
                // order (the clarify question keeps it), so a bare
                // side answer completes the order.
                val amount = numbers.firstOrNull()?.value ?: pending.amountUsd
                if (market != null && amount != null) {
                    val amountErr = orderAmountError(formatVoiceAmount(amount))
                    if (amountErr != null) return VoiceParseResult.AskAgain(amountErr, pending)
                    if (amount <= 0) return VoiceParseResult.AskAgain(vocab.askAmount, pending)
                    if (amount < MIN_BUY_USDT) return VoiceParseResult.AskAgain(
                        vocab.minAmountNote,
                        pending.copy(side = sideWord, amountUsd = null, marketId = market.id, candidateIds = listOf(market.id), suggestedAmountUsd = 50.0)
                    )
                    val verb = pending.verb ?: actionVerb(lower, language)
                    if (verb == TradeVerb.SELL && sideWord == TradeSide.UP) return clarifySellUpResult(vocab, market, amount)
                    val readback = buildReadback(vocab, sideWord, amount, marketShortLabel(market), verb)
                    return VoiceParseResult.Order(
                        VoiceOrder(
                            marketId = market.id,
                            marketLabel = marketShortLabel(market),
                            side = sideWord,
                            amountUsd = amount,
                            readback = readback,
                            language = language,
                            verb = verb
                        )
                    )
                }
                if (market != null) {
                    return VoiceParseResult.AskAgain(
                        vocab.askAmount,
                        pending.copy(side = sideWord, marketId = market.id, candidateIds = listOf(market.id), suggestedAmountUsd = 50.0)
                    )
                }
                val candidates = markets.filter { it.asset == pending.asset }
                if (candidates.isNotEmpty()) {
                    return VoiceParseResult.AskAgain(
                        disambiguationMessage(pending.asset, candidates, language),
                        pending.copy(side = sideWord, candidateIds = candidates.map { it.id })
                    )
                }
            }
        }
    }
    if (!hasPriceWord && time == null) return null
    val candidates = markets.filter { it.id in pending.candidateIds }
        .ifEmpty { markets.filter { it.asset == pending.asset } }
    if (candidates.isEmpty()) return null
    var best: Market? = null
    var bestScore = 0
    val tied = mutableListOf<Market>()
    for (m in candidates) {
        val score = disambiguationScore(lower, m, numbers, language)
        if (score > bestScore) {
            bestScore = score
            best = m
            tied.clear()
            tied.add(m)
        } else if (score == bestScore && score > 0) {
            tied.add(m)
        }
    }
    if (best == null || bestScore == 0) {
        return VoiceParseResult.AskAgain(
            dateMismatchNote(pending.asset, candidates, lower, language) +
                disambiguationMessage(pending.asset, candidates, language),
            pending
        )
    }
    if (tied.size > 1) {
        // Same price, different windows: the window that starts at
        // the time the user named first (v1.1.35), otherwise the
        // soonest-expiring market, and the read-back names its
        // window, so the user can still say no.
        best = preferNamedWindow(tied, lower)
            ?: tied.minByOrNull { if (it.end > 0) it.end else Long.MAX_VALUE } ?: best
    }
    val market = best!!
    // No limit phrase is stripped here: "above" in "above 58k"
    // is also the up word, exactly as the main order path reads
    // it when there is no price limit to hide inside.
    // Voice intent fix: never guess the side from the verb
    // here either. With no side settled, ask up or down with
    // the market already chosen, so the answer completes it.
    val side = pending.side ?: spokenSide(lower, vocab, language)
        ?: return VoiceParseResult.AskAgain(
            vocab.askSide,
            pending.copy(side = null, marketId = market.id, candidateIds = listOf(market.id))
        )
    val amount = pending.amountUsd ?: run {
        // The strike number is never the amount: a number right
        // after above/below, or one that appears in the market's
        // own question, is the price, not dollars.
        val strikeNumbers = numbers.filter { n ->
            val before = tokenize(lower).filter { it.end <= n.start }.takeLast(1)
            val w = before.firstOrNull()?.word?.lowercase().orEmpty()
            w in limitBelowWords(language) || w in limitAboveWords(language) ||
                numberAppearsIn(market.question, n.value)
        }.map { it.start }.toSet()
        numbers.firstOrNull { it.start !in strikeNumbers }?.value
    } ?: return VoiceParseResult.AskAgain(
        vocab.askAmount,
        pending.copy(side = side, suggestedAmountUsd = 50.0, marketId = market.id)
    )
    val amountErr = orderAmountError(formatVoiceAmount(amount))
    if (amountErr != null) return VoiceParseResult.AskAgain(amountErr, pending)
    if (amount <= 0) return VoiceParseResult.AskAgain(vocab.askAmount, pending)
    if (amount < MIN_BUY_USDT) return VoiceParseResult.AskAgain(
        vocab.minAmountNote,
        pending.copy(side = side, amountUsd = null, suggestedAmountUsd = 50.0, marketId = market.id)
    )
    val verb = pending.verb ?: actionVerb(lower, language)
    if (verb == TradeVerb.SELL && side == TradeSide.UP) return clarifySellUpResult(vocab, market, amount)
    val readback = buildReadback(vocab, side, amount, marketShortLabel(market), verb)
    return VoiceParseResult.Order(
        VoiceOrder(
            marketId = market.id,
            marketLabel = marketShortLabel(market),
            side = side,
            amountUsd = amount,
            readback = readback,
            language = language,
            verb = verb
        )
    )
}

/** Voice intent fix: words that negate a trade verb, per
 * language. The side-flip words plus the verb forms ("do not",
 * "cannot"). A negation standing before the trade verb stops
 * the trade; a negation before a side word still flips the
 * side ("up not down" stays Up). */
private fun verbNegationWords(language: VoiceLanguage): Set<String> =
    negationWords(language) + when (language) {
        VoiceLanguage.ENGLISH -> setOf("cannot", "do not", "does not", "did not")
        VoiceLanguage.FRENCH -> setOf("ne pas", "n")
        else -> emptySet()
    }

/** True when [tokens] at [i] starts one of the [verbs] (a single
 * word or a phrase). */
private fun verbStartsAt(tokens: List<WordTok>, i: Int, verbs: Set<String>): Boolean {
    for (verb in verbs) {
        val parts = verb.split(' ', '-').filter { it.isNotEmpty() }
        if (parts.isEmpty() || i + parts.size > tokens.size) continue
        var ok = true
        for (k in parts.indices) {
            if (tokens[i + k].word.lowercase() != parts[k]) { ok = false; break }
        }
        if (ok) return true
    }
    return false
}

/** Voice intent fix: true when a negation stands before the
 * trade verb ("don't buy", "never buy", "I do not want to
 * buy"), or right after it with no side word following
 * (German "kaufe nicht", French "achète pas"). Side
 * corrections keep working: in "buy up not down" the token
 * after the verb is the side word, so the guard stays off. */
private fun tradeVerbNegated(lower: String, language: VoiceLanguage): Boolean {
    val vocab = vocabFor(language)
    val negs = verbNegationWords(language)
    val verbs = vocab.buyVerbs + vocab.sellVerbs + tradeWords(language)
    if (language == VoiceLanguage.CHINESE) {
        var verbAt = -1
        for (v in verbs) {
            val at = lower.indexOf(v)
            if (at >= 0 && (verbAt < 0 || at < verbAt)) verbAt = at
        }
        if (verbAt < 0) return false
        val before = lower.substring(maxOf(0, verbAt - 4), verbAt)
        return negs.any { before.contains(it) }
    }
    val tokens = tokenize(lower)
    val verbIndex = tokens.indices.firstOrNull { verbStartsAt(tokens, it, verbs) } ?: return false
    val fillers = setOf(
        "to", "want", "wants", "do", "does", "did", "will", "would",
        "can", "could", "should", "please", "just", "ever", "going",
        "am", "is", "are", "quiero", "je", "veux", "ich", "a", "por", "favor"
    )
    // A side word is never verb negation: Turkish "25 Hayır
    // al" buys No (Hayır is the down word), and the verb sits
    // last, so the down word stands right before it.
    val sideWords = (vocab.upWords + vocab.downWords).filter { !it.contains(' ') }.toSet()
    var i = verbIndex - 1
    while (i >= 0) {
        val w = tokens[i].word.lowercase()
        if (w in negs && w !in sideWords) return true
        if (w !in fillers && w !in sideWords) break
        i--
    }
    val after = tokens.getOrNull(verbIndex + 1)?.word?.lowercase()
    if (after != null && after in negs && after !in sideWords) {
        val next = tokens.getOrNull(verbIndex + 2)?.word?.lowercase()
        if (next == null || next !in sideWords) return true
    }
    return false
}

/** Voice intent fix: copula words. A sentence with one is a
 * statement ("Bitcoin is down today"), not an order start. */
private fun copulaWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("is", "are", "was", "were")
    VoiceLanguage.SPANISH -> setOf("es", "está", "esta", "son", "están", "estan")
    VoiceLanguage.FRENCH -> setOf("est", "sont")
    VoiceLanguage.PORTUGUESE -> setOf("é", "está", "esta", "são", "sao")
    VoiceLanguage.GERMAN -> setOf("ist", "sind", "war")
    VoiceLanguage.TURKISH -> emptySet()
    VoiceLanguage.ARABIC -> emptySet()
    VoiceLanguage.IGBO -> setOf("bụ", "bu")
    VoiceLanguage.YORUBA -> setOf("ni", "jẹ", "je")
    VoiceLanguage.HAUSA -> setOf("ne", "ce")
    VoiceLanguage.FILIPINO -> setOf("ay")
    VoiceLanguage.CHINESE -> setOf("是")
}

/** Voice intent fix: withdraw words, per language. */
private fun withdrawWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("withdraw", "withdrawal", "withdrawals", "cash out")
    VoiceLanguage.SPANISH -> setOf("retirar", "retiro", "retirada")
    VoiceLanguage.FRENCH -> setOf("retirer", "retrait")
    VoiceLanguage.PORTUGUESE -> setOf("sacar", "saque", "retirar")
    VoiceLanguage.GERMAN -> setOf("abheben", "auszahlung", "auszahlen")
    VoiceLanguage.TURKISH -> setOf("para çek", "para cek", "çekme", "cekme")
    VoiceLanguage.ARABIC -> setOf("سحب", "اسحب")
    VoiceLanguage.IGBO -> setOf("wepụ ego", "wepu ego", "withdraw")
    VoiceLanguage.YORUBA -> setOf("yọ owo", "yo owo", "withdraw")
    VoiceLanguage.HAUSA -> setOf("cire kudi", "withdraw")
    VoiceLanguage.FILIPINO -> setOf("withdraw", "mag-withdraw", "magwithdraw")
    VoiceLanguage.CHINESE -> setOf("提现", "出金")
}

/** Voice intent fix: help words, per language. */
private fun helpWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("help")
    VoiceLanguage.SPANISH -> setOf("ayuda", "ayúdame", "ayudame")
    VoiceLanguage.FRENCH -> setOf("aide", "aide-moi", "aide moi")
    VoiceLanguage.PORTUGUESE -> setOf("ajuda", "me ajuda")
    VoiceLanguage.GERMAN -> setOf("hilfe", "hilf mir")
    VoiceLanguage.TURKISH -> setOf("yardım", "yardim", "yardım et")
    VoiceLanguage.ARABIC -> setOf("مساعدة", "ساعدني")
    VoiceLanguage.IGBO -> setOf("enyemaka", "nyere m aka", "help")
    VoiceLanguage.YORUBA -> setOf("iranlowo", "ran mi lowo", "help")
    VoiceLanguage.HAUSA -> setOf("taimako", "taimaka min", "help")
    VoiceLanguage.FILIPINO -> setOf("tulong", "tulungan mo ako", "help")
    VoiceLanguage.CHINESE -> setOf("帮助", "帮忙")
}

/** Voice intent fix: true when the user asks for their own
 * points total ("how many points do I have"), not what points
 * are. The explainer keeps the "what are points" question. */
private fun isPointsTotalQuestion(lower: String, language: VoiceLanguage): Boolean {
    val pointsWords = when (language) {
        VoiceLanguage.ENGLISH -> setOf("points", "point")
        VoiceLanguage.SPANISH -> setOf("puntos", "punto")
        VoiceLanguage.FRENCH -> setOf("points", "point")
        VoiceLanguage.PORTUGUESE -> setOf("pontos", "ponto")
        VoiceLanguage.GERMAN -> setOf("punkte", "punkt")
        VoiceLanguage.TURKISH -> setOf("puan", "puanım", "puanlarım")
        VoiceLanguage.ARABIC -> setOf("نقاط", "نقطة", "نقاطي")
        VoiceLanguage.IGBO -> setOf("isi", "points", "point")
        VoiceLanguage.YORUBA -> setOf("aaye", "points", "point")
        VoiceLanguage.HAUSA -> setOf("maki", "points", "point")
        VoiceLanguage.FILIPINO -> setOf("puntos", "points", "point")
        VoiceLanguage.CHINESE -> setOf("积分")
    }
    if (!containsAnyWord(lower, pointsWords)) return false
    val totalCues = when (language) {
        VoiceLanguage.ENGLISH -> setOf("how many", "do i have", "my points", "points total", "total", "have i", "i have", "earned")
        VoiceLanguage.SPANISH -> setOf("cuántos", "cuantos", "tengo", "mis puntos", "total")
        VoiceLanguage.FRENCH -> setOf("combien", "mes points", "j'ai", "total")
        VoiceLanguage.PORTUGUESE -> setOf("quantos", "tenho", "meus pontos", "total")
        VoiceLanguage.GERMAN -> setOf("wie viele", "habe ich", "meine punkte", "gesamt")
        VoiceLanguage.TURKISH -> setOf("kaç", "kac", "puanım", "puanlarım", "ne kadar")
        VoiceLanguage.ARABIC -> setOf("كم", "نقاطي", "لدي")
        VoiceLanguage.IGBO -> setOf("ole", "m nwere", "isi m")
        VoiceLanguage.YORUBA -> setOf("elo", "aaye mi", "mo ni")
        VoiceLanguage.HAUSA -> setOf("nawa", "makina", "ina da")
        VoiceLanguage.FILIPINO -> setOf("ilan", "puntos ko", "mayroon ako")
        VoiceLanguage.CHINESE -> setOf("多少", "我的积分")
    }
    return containsAnyWord(lower, totalCues)
}

/** Voice intent fix: leaderboard words, per language. */
private fun leaderboardWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("leaderboard", "leader board")
    VoiceLanguage.SPANISH -> setOf("clasificación", "clasificacion", "tabla de posiciones")
    VoiceLanguage.FRENCH -> setOf("classement")
    VoiceLanguage.PORTUGUESE -> setOf("ranking", "quadro de líderes", "quadro de lideres")
    VoiceLanguage.GERMAN -> setOf("rangliste", "bestenliste")
    VoiceLanguage.TURKISH -> setOf("liderlik tablosu", "sıralama", "siralama")
    VoiceLanguage.ARABIC -> setOf("لوحة المتصدرين", "المتصدرين")
    VoiceLanguage.IGBO -> setOf("leaderboard", "bọọdụ")
    VoiceLanguage.YORUBA -> setOf("leaderboard", "tabili")
    VoiceLanguage.HAUSA -> setOf("leaderboard")
    VoiceLanguage.FILIPINO -> setOf("leaderboard")
    VoiceLanguage.CHINESE -> setOf("排行榜")
}

/** Voice intent fix: "who is winning" words, per language.
 * These ask for the board answer; a bare board word opens it. */
private fun leaderboardWinningWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("winning", "who is winning", "who's winning", "on top", "top winner", "winning today")
    VoiceLanguage.SPANISH -> setOf("quién gana", "quien gana", "ganando", "va ganando")
    VoiceLanguage.FRENCH -> setOf("qui gagne", "gagnant", "en tête")
    VoiceLanguage.PORTUGUESE -> setOf("quem está ganhando", "quem esta ganhando", "ganhando")
    VoiceLanguage.GERMAN -> setOf("wer gewinnt", "gewinnt", "führt", "fuhrt")
    VoiceLanguage.TURKISH -> setOf("kim kazanıyor", "kim kazaniyor", "kazanan")
    VoiceLanguage.ARABIC -> setOf("من يفوز", "يفوز")
    VoiceLanguage.IGBO -> setOf("onye na-emeri", "na-emeri")
    VoiceLanguage.YORUBA -> setOf("ta ni n bori", "olubori", "n bori")
    VoiceLanguage.HAUSA -> setOf("wa ke cin nasara", "cin nasara")
    VoiceLanguage.FILIPINO -> setOf("sino ang nananalo", "nananalo")
    VoiceLanguage.CHINESE -> setOf("谁在赢", "赢家", "第一名")
}

/** Voice intent fix: "going up / going down" words, per
 * language, for direction questions. */
private fun goingWords(language: VoiceLanguage): Set<String> = when (language) {
    VoiceLanguage.ENGLISH -> setOf("going up", "going down", "going")
    VoiceLanguage.SPANISH -> setOf("subiendo", "bajando", "va a subir", "va a bajar")
    VoiceLanguage.FRENCH -> setOf("monte", "descend", "en hausse", "en baisse")
    VoiceLanguage.PORTUGUESE -> setOf("subindo", "caindo", "vai subir", "vai cair")
    VoiceLanguage.GERMAN -> setOf("steigt", "fällt", "fallt", "geht hoch", "geht runter")
    VoiceLanguage.TURKISH -> setOf("yükseliyor", "yukseliyor", "düşüyor", "dusuyor")
    VoiceLanguage.ARABIC -> setOf("يرتفع", "ينخفض", "صاعد", "هابط")
    VoiceLanguage.IGBO -> setOf("na-arị elu", "na-ada")
    VoiceLanguage.YORUBA -> setOf("n gun oke", "n sọkalẹ")
    VoiceLanguage.HAUSA -> setOf("yana hawa", "yana sauka")
    VoiceLanguage.FILIPINO -> setOf("tumataas", "bumababa", "pataas", "pababa")
    VoiceLanguage.CHINESE -> setOf("上涨", "下跌", "在涨", "在跌")
}

/**
 * Parses a spoken sentence against the live markets. [currentMarketId]
 * is the market open on screen, if any: when the user says "buy 50
 * Yes" with no coin named, the open market is the context, not a
 * guess. The amount is the first number before the coin is named;
 * numbers after the coin ("above 90k") belong to the market, not the
 * amount.
 */
fun parseVoiceUtterance(
    text: String,
    markets: List<Market>,
    currentMarketId: String? = null,
    language: VoiceLanguage = VoiceLanguage.ENGLISH,
    pending: PendingDisambiguation? = null,
    rememberedSide: TradeSide? = null
): VoiceParseResult {
    val parsed = parseVoiceUtteranceInLanguage(text, markets, currentMarketId, language, pending, rememberedSide)
    if (parsed !is VoiceParseResult.AskAgain) return parsed
    // Voice intent fix: cross-language info fallback. When the
    // single-language parse cannot settle the sentence and the
    // sentence carries no trade verb in that language, try the
    // other vocabs for a question or navigation answer only,
    // never an order from an undetected language. A German
    // price question parsed as English ("Wie viel kostet
    // Bitcoin") then answers the price instead of asking up
    // or down. An incomplete order in the turn language keeps
    // its ask: the trade-verb check above protects it.
    val lower = normalizeHeard(text, language).lowercase()
    val vocab = vocabFor(language)
    val hasTradeVerb = containsAnyWord(lower, vocab.buyVerbs) ||
        containsAnyWord(lower, vocab.sellVerbs) ||
        containsAnyWord(lower, tradeWords(language))
    if (hasTradeVerb) return parsed
    for (other in VoiceLanguage.entries) {
        if (other == language) continue
        val alt = parseVoiceUtteranceInLanguage(text, markets, currentMarketId, other, pending, rememberedSide)
        // Greetings never come from the fallback: the primary
        // parse already greets in any language, and a truncated
        // fragment ("hey how are") must stay an ask-again, not
        // become a greeting in a language whose question
        // starters do not cover the fragment.
        val isGreeting = alt is VoiceParseResult.Question && (
            alt.question is VoiceQuestion.GreetingHello ||
                alt.question is VoiceQuestion.GreetingHowAreYou ||
                alt.question is VoiceQuestion.CheckIn
            )
        if (!isGreeting && (alt is VoiceParseResult.Question || alt is VoiceParseResult.Navigate)) return alt
    }
    return parsed
}

private fun parseVoiceUtteranceInLanguage(
    text: String,
    markets: List<Market>,
    currentMarketId: String? = null,
    language: VoiceLanguage = VoiceLanguage.ENGLISH,
    pending: PendingDisambiguation? = null,
    rememberedSide: TradeSide? = null
): VoiceParseResult {
    val vocab = vocabFor(language)
    val clean = normalizeHeard(text, language).trim()
    if (clean.isEmpty()) return VoiceParseResult.AskAgain(vocab.askAgain)
    val lower = clean.lowercase()

    // v1.1.33: Igbo is not heard by the recognizer, so never act on
    // a false English parse of Igbo words ("Bia" heard as "Buy").
    if (language == VoiceLanguage.IGBO && (lower.startsWith("bia") || lower.contains("igbo"))) {
        return VoiceParseResult.Question(VoiceQuestion.Knowledge(IGBO_CANNOT_HEAR_YET), text)
    }

    // v1.1.33: "Forget that" clears the session memory.
    if (vocab.forgetPhrases.any { lower.contains(it) }) {
        return VoiceParseResult.ClearMemory
    }

    // v1.1.33: cancel a saved sell-on-profit instruction.
    if (vocab.cancelSellOrderPhrases.any { lower.contains(it) }) {
        return VoiceParseResult.CancelProfitSell
    }

    // Voice intent fix: a negated trade verb stops the trade.
    // "Don't buy 50 Bitcoin up" placed the order before this:
    // negation only flipped side words, never the verb. No
    // order starts, and the answer says so plainly.
    if (tradeVerbNegated(lower, language)) {
        return VoiceParseResult.Cancelled(vocab.tradeNegatedAnswer)
    }

    // Voice intent fix: a fresh cancel or stop word answers
    // plainly instead of "say it again". The confirm path
    // already treats cancel as no; this covers a fresh turn.
    // A cancel word inside a longer sentence is not a fresh
    // cancel: Portuguese and Spanish "para" (stop) is also
    // the word for "for", so "Como faço para negociar
    // Bitcoin" must not cancel. The turn must be short, the
    // "para" form must stand alone, and a complete order
    // sentence (verb, amount and coin) is an order, not a
    // cancel.
    val freshCancel = run {
        val tokens = tokenize(lower)
        val hit = vocab.cancelWords.any { word ->
            containsWord(lower, word) && (word != "para" || tokens.size == 1)
        }
        val completeOrder = (containsAnyWord(lower, vocab.buyVerbs) ||
            containsAnyWord(lower, vocab.sellVerbs)) &&
            spokenNumbers(clean, language).isNotEmpty() && assetMention(clean) != null
        hit && tokens.size <= 5 && !completeOrder
    }
    if (freshCancel) {
        return VoiceParseResult.Cancelled(vocab.cancelledAnswer)
    }

    // v1.1.33: sell on profit ("sell my Bitcoin when I am 20 dollars
    // in profit"). Profit words match as whole words only, so "ere"
    // never fires inside "here".
    val profitKeywords = setOf("profit", "ganancia", "bénéfice", "benefice", "lucro", "gewinn", "kâr", "kar", "ربح", "uru", "ere", "riba", "kita", "tubo", "盈利", "利润")
    if (containsAnyWord(lower, vocab.sellVerbs) && containsAnyWord(lower, profitKeywords)) {
        val target = spokenNumbers(clean, language).firstOrNull()?.value
        if (target != null && target > 0.0) {
            return VoiceParseResult.ProfitSellRule(assetMention(clean)?.first, target)
        }
    }

    // v1.1.33: quick sell ("sell my trade quickly", "close my trade").
    if (vocab.quickSellPhrases.any { lower.contains(it) }) {
        return VoiceParseResult.QuickSell(assetMention(clean)?.first)
    }

    val startsQuestion = vocab.questionStarters.any { lower.startsWith(it) }
    // v1.1.29: "trade" is an order verb too. "Trade Bitcoin for me
    // below 35" fell to the question path, because "trade" is in
    // neither the buy nor the sell verbs, and the asset-availability
    // branch answered it with the market info instead of starting
    // a trade. The price the user named was never used at all.
    val hasTradeVerb = containsAnyWord(lower, vocab.buyVerbs) ||
        containsAnyWord(lower, vocab.sellVerbs) ||
        containsAnyWord(lower, tradeWords(language))

    // v1.1.31: the follow-up to a disambiguation question has no
    // trade verb ("Bitcoin above 58k", "the 6:35 one"), so without
    // this it falls to the question path and dies with "I did not
    // catch that". A price or time answer goes to the pending
    // markets first; anything else falls through as before.
    if (pending != null && !hasTradeVerb) {
        resolvePendingAnswer(clean, lower, markets, pending, language)?.let { return it }
    }

    // Voice intent fix: navigation before trade verbs. "Take me
    // to the markets" asked "Which market?" because the buy verb
    // "take" sent it down the order path and navigation lived
    // only in the question path. A navigation verb with a
    // target or a chart word navigates first. "Take 50 Bitcoin
    // down" has no navigation target and still trades.
    parseNavigation(lower, markets, language, currentMarketId)?.let { return it }

    // v1.1.44: a bare coin name ("Bitcoin", "trade lori Bitcoin"
    // with the verb misheard) is the start of an order, not a
    // question. Without this it fell to the question path and died
    // with "I did not catch that" instead of asking up or down.
    // Price questions keep the question path.
    val assetMention0 = assetMention(clean)
    val assetOnlyStart = assetMention0 != null &&
        !containsAnyWord(lower, vocab.priceWords) &&
        !containsAnyWord(lower, vocab.newsWords) &&
        !containsAnyWord(lower, vocab.navVerbs) &&
        !containsAnyWord(lower, chartWords(language)) &&
        // Voice intent fix: a copula sentence is a statement
        // ("Bitcoin is down today"), not an order start. It
        // goes to the question path and answers with market
        // info. "Bitcoin up" with no copula stays an order.
        !containsAnyWord(lower, copulaWords(language)) &&
        !isAssetAvailabilityQuestion(lower, assetMention0, language)
    if (startsQuestion || (!hasTradeVerb && !assetOnlyStart)) {
        return parseVoiceQuestion(clean, markets, currentMarketId, language)
    }

    // ---- Order path ----
    // "Sell half" / "sell all": a fraction of the balance, never a
    // dollar amount. Ask for the amount instead of guessing
    // against the balance. This needs no market at all, so it runs
    // before the market lookup, as it did before v1.1.29 moved the
    // lookup up for the price limit.
    if (containsAnyWord(lower, fractionWords(language))) {
        return VoiceParseResult.AskAgain(vocab.askAmountFraction)
    }

    // The market first: the price limit below needs the candidates
    // to tell a limit from a market's own number ("above 90k" is
    // the market, "below 35" is a limit), and the side comes after
    // the limit, so a "below" that belongs to the limit never
    // counts as a down direction.
    val mention = assetMention(clean)
    val asset = mention?.first
    val assetPos = mention?.second
    val candidates: List<Market> = when {
        asset != null -> markets.filter { it.asset == asset }
        currentMarketId != null -> markets.filter { it.id == currentMarketId }
        else -> emptyList()
    }

    // v1.1.29: a named price limit ("trade Bitcoin below 35") is a
    // price, not an amount and not a direction. The number reads as
    // an outcome price (35 is 0.35 on a Yes/No market); a number
    // that belongs to a market's own question ("above 90k") is
    // never a limit.
    val limit = findPriceLimit(lower, candidates, language)

    // The side comes from the outcome word (Yes is up, No is
    // down). Whole-word matching, so "no" never fires on "know"
    // and Turkish "al" never fires on "saldo". Words inside the
    // limit phrase never count: "below" in "below 35" is the
    // limit, not a down direction. The side stays unknown here
    // when nothing names it; the limit can still settle it from
    // the prices, and otherwise the app asks.
    // v1.1.48: the last outcome word wins, with negation flips
    // ("up not down" is Up).
    // Voice intent fix: the verb never supplies the side. "Buy
    // 50 Bitcoin" guessed Up from the buy verb and reached the
    // confirm card as a trade the user never asked for. A
    // missing side asks up or down, with the asset, amount and
    // verb carried in the pending order. The remembered side
    // for the market already on screen is context the user
    // set, not a guess, so it stays.
    val side: TradeSide? = spokenSide(
        lower, vocab, language,
        excludeStart = limit?.start ?: -1,
        excludeEnd = limit?.end ?: -1
    ) ?: when {
        rememberedSide != null && mention == null && currentMarketId != null -> rememberedSide
        else -> null
    }

    // Voice intent fix: buy and sell verbs together with no
    // outcome word ("buy low sell high") are a slogan, not an
    // order. Ask again instead of starting one.
    if (side == null && limit == null &&
        containsAnyWord(lower, vocab.buyVerbs) && containsAnyWord(lower, vocab.sellVerbs)
    ) {
        return VoiceParseResult.AskAgain(vocab.askAgain)
    }

    // v1.1.29: the trade verb alone does not make an order. "Can I
    // trade Bitcoin" ("Posso negociar Bitcoin?", "Puis-je trader
    // le Bitcoin ?") names no price, no amount and no side, so it
    // is the availability question, and the question path answers
    // it. A sentence that starts with a question word never
    // reaches here: startsQuestion above already sent it to the
    // question path. What reaches here is an imperative with a
    // coin and nothing else, and that is an order missing its
    // side, not a question. A follow-up with no asset ("trade that
    // one") is different: the market is the one already on screen,
    // so with a current market it stays on the order path and the
    // app asks up or down.
    // v1.1.42: "Trade Ethereum" ("Sole si tradi Ethereum", heard
    // as "Wallis, C-Trade, Ethereum") used to fall to the question
    // path and come back with the settlement explainer. A trade
    // verb with a named coin now starts the order by asking up or
    // down, with the coin and the verb carried into the pending
    // answer. A bare "trade" with no coin stays a question, and
    // with no market open for the coin the answer says so instead
    // of guessing.
    if (limit == null && side == null &&
        spokenNumbers(clean, language).isEmpty() &&
        (mention != null || currentMarketId == null)
    ) {
        // v1.1.42: "can I trade" in any language is a question
        // about availability, not an order. "Posso negociar
        // Bitcoin?", "Puis-je trader le Bitcoin?", "Puedo operar
        // con Bitcoin" and "我可以交易比特币" do not start with a
        // question word in their language, so the startsQuestion
        // check above does not catch them. Without this they would
        // ask "up or down?" instead of answering with the market
        // info.
        if (containsAnyWord(lower, canTradePhrases(language))) {
            return parseVoiceQuestion(clean, markets, currentMarketId, language)
        }
        if (mention != null) {
            val namedAsset = mention.first
            if (candidates.isEmpty()) {
                return VoiceParseResult.AskAgain(fill(vocab.answerNoMarketOpen, "asset" to namedAsset))
            }
            // v1.1.65: "Buy Bitcoin" opens the Bitcoin market.
            // Voice never trades; tap confirm is on that screen.
            if (containsAnyWord(lower, vocab.buyVerbs)) {
                return VoiceParseResult.Navigate("market/" + candidates.first().id, namedAsset)
            }
            return VoiceParseResult.AskAgain(
                vocab.askSide,
                PendingDisambiguation(
                    asset = namedAsset,
                    side = null,
                    amountUsd = null,
                    candidateIds = candidates.map { it.id },
                    verb = actionVerb(lower, language)
                )
            )
        }
        // Voice intent fix: a buy or sell verb with no coin
        // named ("buy for me", "buy a market for me") starts
        // the order by asking which market, carrying the verb
        // in the pending order. The side stays unsettled: it
        // is asked after the market, never guessed from the
        // verb. A bare trade word with no buy or sell verb
        // stays a question.
        if (containsAnyWord(lower, vocab.buyVerbs) || containsAnyWord(lower, vocab.sellVerbs)) {
            return VoiceParseResult.AskAgain(
                vocab.askMarket,
                PendingDisambiguation(
                    asset = null,
                    side = null,
                    amountUsd = null,
                    candidateIds = emptyList(),
                    verb = actionVerb(lower, language)
                )
            )
        }
        return parseVoiceQuestion(clean, markets, currentMarketId, language)
    }

    // Voice intent fix: the amount and asset were said, the
    // side was not ("Buy 50 Bitcoin", "Get me 50 Bitcoin").
    // Ask up or down with the pending order carrying the
    // asset, amount and verb, so the one-word answer
    // completes the order the user started.
    if (limit == null && side == null) {
        if (candidates.isEmpty()) {
            return if (asset == null) {
                val saidAmount = spokenNumbers(clean, language)
                    .firstOrNull { !isDateNumber(clean, it) && !isTimeNumber(clean, it) }?.value
                VoiceParseResult.AskAgain(
                    vocab.askMarket,
                    PendingDisambiguation(asset = null, side = null, amountUsd = saidAmount, candidateIds = emptyList(), verb = actionVerb(lower, language))
                )
            } else {
                VoiceParseResult.AskAgain(fill(vocab.answerNoMarketOpen, "asset" to asset))
            }
        }
        val saidNumbers = spokenNumbers(clean, language)
            .filter { !isDateNumber(clean, it) && !isTimeNumber(clean, it) }
        val saidAmount = saidNumbers.firstOrNull { assetPos == null || it.end <= assetPos }?.value
            ?: saidNumbers.filter { n -> candidates.none { numberAppearsIn(it.question, n.value) } }
                .minByOrNull { it.value }?.value
        return VoiceParseResult.AskAgain(
            vocab.askSide,
            PendingDisambiguation(
                asset = asset ?: candidates.singleOrNull()?.asset,
                side = null,
                amountUsd = saidAmount,
                candidateIds = candidates.map { it.id },
                marketId = candidates.singleOrNull()?.id,
                verb = actionVerb(lower, language)
            )
        )
    }

    if (candidates.isEmpty()) {
        return if (asset == null) {
            // v1.1.34: the question carries the order so far, so the
            // answer ("Bitcoin") continues it instead of resetting.
            // The amount is the first number said, when no price
            // limit owns it; otherwise the amount is asked next.
            // v1.1.35: a date number is never an amount.
            val saidAmount = if (limit == null) spokenNumbers(clean, language)
                .firstOrNull { !isDateNumber(clean, it) && !isTimeNumber(clean, it) }?.value else null
            VoiceParseResult.AskAgain(
                vocab.askMarket,
                PendingDisambiguation(asset = null, side = side, amountUsd = saidAmount, candidateIds = emptyList(), verb = actionVerb(lower, language))
            )
        } else {
            VoiceParseResult.AskAgain(fill(vocab.answerNoMarketOpen, "asset" to asset))
        }
    }

    // A price limit settles the market and the side before the
    // amount is read. When no market is at the price yet, the
    // answer is the current prices against the limit, never a
    // silent trade above it. The limit number itself never becomes
    // the amount.
    var limitMarket: Market? = null
    var limitSide: TradeSide? = null
    if (limit != null) {
        val limitSides = when (side) {
            TradeSide.UP -> listOf(TradeSide.UP)
            TradeSide.DOWN -> listOf(TradeSide.DOWN)
            null -> listOf(TradeSide.UP, TradeSide.DOWN)
        }
        fun meets(m: Market, s: TradeSide): Boolean {
            val p = if (s == TradeSide.UP) m.p0 else m.p1
            return p != null && if (limit.below) p <= limit.price else p >= limit.price
        }
        val meeting = candidates.filter { m -> limitSides.any { meets(m, it) } }
        if (meeting.isEmpty()) {
            val m = candidates[0]
            val yes = m.p0?.let { formatOutcomePrice(it) } ?: "-"
            val no = m.p1?.let { formatOutcomePrice(it) } ?: "-"
            val marketLine = fill(vocab.answerMarket, "question" to m.question, "yes" to yes, "no" to no)
            val limitLine = fill(
                if (limit.below) vocab.answerLimitBelow else vocab.answerLimitAbove,
                "limit" to formatOutcomePrice(limit.price)
            )
            return VoiceParseResult.Question(VoiceQuestion.Knowledge("$marketLine $limitLine"), text)
        }
        // v1.1.48: several markets can meet the limit. Score them
        // with the same matcher the disambiguation path uses and
        // take the best; a tie settles on the soonest expiry, and
        // the read-back names its window.
        limitMarket = if (meeting.size == 1) meeting[0] else {
            val limitNumbers = spokenNumbers(clean, language)
                .filter { !isDateNumber(clean, it) && !isTimeNumber(clean, it) }
            meeting.maxWithOrNull(
                compareBy<Market> { disambiguationScore(lower, it, limitNumbers, language) }
                    .thenBy { if (it.end > 0) -it.end else Long.MIN_VALUE }
            ) ?: meeting[0]
        }
        limitSide = side ?: when {
            meets(limitMarket, TradeSide.UP) && !meets(limitMarket, TradeSide.DOWN) -> TradeSide.UP
            meets(limitMarket, TradeSide.DOWN) && !meets(limitMarket, TradeSide.UP) -> TradeSide.DOWN
            else -> return VoiceParseResult.AskAgain(
                vocab.askSide,
                PendingDisambiguation(
                    asset = asset,
                    side = null,
                    amountUsd = null,
                    candidateIds = candidates.map { it.id },
                    marketId = limitMarket.id,
                    verb = actionVerb(lower, language)
                )
            )
        }
    }

    val resolvedSide = side ?: limitSide
        ?: return VoiceParseResult.AskAgain(
            vocab.askSide,
            PendingDisambiguation(
                asset = asset,
                side = null,
                amountUsd = null,
                candidateIds = candidates.map { it.id },
                verb = actionVerb(lower, language)
            )
        )

    // The amount is read before the market is picked, so the
    // disambiguation question can carry it into the next turn:
    // "buy BTC down, 90k, 0.5k" already said $500, and the
    // follow-up ("the 6:35 one") should not have to say it again.
    // A price limit's number never counts as the amount either:
    // "below 35" is the price, not $35.
    val numbers = spokenNumbers(clean, language).filter { n ->
        (limit == null || n.start != limit.numberStart) && !isDateNumber(clean, n) && !isTimeNumber(clean, n)
    }
    // v1.1.31: the fallback is the smallest number that is not part
    // of any market's price, not the first. "Buy BTC down, 90k,
    // 0.5k" names a big price and a smaller amount in one breath,
    // and the first number (90k) is the price, not $90,000.
    val amountNumber = numbers.firstOrNull { assetPos == null || it.end <= assetPos }
        ?: numbers.filter { n -> candidates.none { numberAppearsIn(it.question, n.value) } }
            .minByOrNull { it.value }

    val market: Market = limitMarket ?: if (candidates.size == 1) {
        candidates[0]
    } else {
        // More than one market for the coin: use the price, the
        // direction or the time the user named. A tie is settled
        // by the soonest-expiring market, and the read-back names
        // its window, so the user can still say no. When nothing
        // matches at all, the question names the real options
        // (times or prices) and remembers the side and the amount
        // for the follow-up.
        val afterAsset = numbers.filter { assetPos == null || it.start > assetPos }
        var best: Market? = null
        var bestScore = 0
        val tied = mutableListOf<Market>()
        for (m in candidates) {
            val score = disambiguationScore(lower, m, afterAsset, language)
            if (score > bestScore) {
                bestScore = score
                best = m
                tied.clear()
                tied.add(m)
            } else if (score == bestScore && score > 0) {
                tied.add(m)
            }
        }
        if (best == null || bestScore == 0) {
            return VoiceParseResult.AskAgain(
                dateMismatchNote(asset, candidates, lower, language) +
                    disambiguationMessage(asset, candidates, language),
                PendingDisambiguation(asset, resolvedSide, amountNumber?.value, candidates.map { it.id }, verb = actionVerb(lower, language))
            )
        }
        if (tied.size > 1) {
            // v1.1.35: the window that starts at the time the user
            // named first; the soonest-expiring one is only the
            // fallback, so "9:05 to 9:10" does not land on 9:00-9:05.
            best = preferNamedWindow(tied, lower)
                ?: tied.minByOrNull { if (it.end > 0) it.end else Long.MAX_VALUE } ?: best
        }
        best
    }

    // The amount is the first number before the coin is named. When the
    // market came from the open screen (no coin named), it is the first
    // number anywhere. Otherwise a number after the coin counts as the
    // amount only when it is not part of the market's price: "buy
    // bitcoin 50" is $50, "buy bitcoin above 90k" is not $90,000.
    val amount = (amountNumber ?: return VoiceParseResult.AskAgain(
        vocab.askAmount,
        PendingDisambiguation(
            asset = market.asset,
            side = resolvedSide,
            amountUsd = null,
            candidateIds = listOf(market.id),
            suggestedAmountUsd = 50.0,
            marketId = market.id,
            verb = actionVerb(lower, language)
        )
    )).value
    val amountErr = orderAmountError(formatVoiceAmount(amount))
    if (amountErr != null) return VoiceParseResult.AskAgain(amountErr)
    if (amount <= 0) return VoiceParseResult.AskAgain(vocab.askAmount)
    if (amount < MIN_BUY_USDT) return VoiceParseResult.AskAgain(
        vocab.minAmountNote,
        PendingDisambiguation(
            asset = market.asset,
            side = resolvedSide,
            amountUsd = null,
            candidateIds = listOf(market.id),
            suggestedAmountUsd = 50.0,
            marketId = market.id,
            verb = actionVerb(lower, language)
        )
    )

    val verb = actionVerb(lower, language)
    // v1.1.48: a sell verb with an Up side would buy Yes, the
    // opposite of selling. Ask instead of trading. A buy verb with
    // a Down side buys No, exactly what the read-back states, so
    // it stays a valid order.
    if (verb == TradeVerb.SELL && resolvedSide == TradeSide.UP) {
        return clarifySellUpResult(vocab, market, amount)
    }
    val readback = buildReadback(vocab, resolvedSide, amount, marketShortLabel(market), verb)
    return VoiceParseResult.Order(
        VoiceOrder(
            marketId = market.id,
            marketLabel = marketShortLabel(market),
            side = resolvedSide,
            amountUsd = amount,
            readback = readback,
            language = language,
            verb = verb
        )
    )
}

private fun parseVoiceQuestion(
    text: String,
    markets: List<Market>,
    currentMarketId: String?,
    language: VoiceLanguage = VoiceLanguage.ENGLISH
): VoiceParseResult {
    val vocab = vocabFor(language)
    val lower = text.lowercase()
    val mention = assetMention(text)
    val currentMarket = currentMarketId?.let { id -> markets.find { it.id == id } }
    val mentionedMarket = mention?.first?.let { code -> markets.firstOrNull { it.asset == code } }

    // v1.1.65: "What is Bitcoin" opens the Bitcoin market.
    // It was refused as out of scope. Price questions keep
    // the price answer below.
    if (mention != null && mentionedMarket != null &&
        !containsAnyWord(lower, vocab.priceWords) &&
        (lower.contains("what is") || lower.contains("what's") ||
            containsAnyWord(lower, tellAboutPhrases(language)))
    ) {
        return VoiceParseResult.Navigate("market/" + mentionedMarket.id, mention.first)
    }

    // Greetings are split: a plain hello gets a plain hello back,
    // "how are you" gets its own answer. A plain "hello" never gets
    // a "how are you" reply. Both are conversational turns: the
    // voice answers and keeps listening for the follow-up. Short
    // greeting words only match at the start, so a sentence that
    // happens to contain one is not mistaken for a greeting.
    // v1.1.15: the recognizer punctuates ("Hello."), so a plain
    // hello never equalled "hello" and fell through to "say it
    // again" instead of being answered. Short greeting words are
    // matched on the first word, punctuation stripped, so "Hello."
    // and "Hello. Thank you." both greet.
    // v1.1.25: a greeting in any language counts, even when the
    // language was not detected and the Settings language is
    // English: "bonjour" is a greeting, not a word to refuse. The
    // answer still comes back in the turn language, so a detected
    // French greeting gets a French answer.
    val trimmed = lower.trim().trimEnd('.', '?', '!', ',')
    val firstWord = trimmed.split(Regex("\\s+")).firstOrNull()
        ?.trimEnd('.', '?', '!', ',')
    val howAreYou = vocab.howAreYouPhrases.any { lower.contains(it) }
    if (howAreYou) return VoiceParseResult.Question(VoiceQuestion.GreetingHowAreYou, text)
    val helloAnyLanguage = HELLO_WORDS_ANY_LANGUAGE.any { word ->
        if (word.length <= 5) firstWord == word
        else lower.contains(word)
    }
    val hello = helloAnyLanguage || vocab.helloPhrases.any { phrase ->
        if (phrase.length <= 5) firstWord == phrase
        else lower.contains(phrase)
    }
    // A hello that continues into a question is the question, not
    // the greeting. v1.1.28: "Good morning. Tell me about Prognos
    // Labs." was answered with a greeting and the question was
    // never answered, because the greeting branch fired first and
    // the rest of the sentence was thrown away. Strip the greeting
    // and parse the rest: a question, an order or a navigation in
    // the tail wins. An unclear tail ("hey how are") still asks
    // the user to repeat the whole thing. A tail that is not a
    // question at all ("hello, thank you") is a pleasantry, so the
    // greeting stands and the session stays open.
    // What follows the greeting, with the greeting itself
    // stripped: "good morning. tell me about X" leaves "tell me
    // about X", not "morning. tell me about X", which is what the
    // old first-space split left behind. Multi-word greetings are
    // tried longest first, and the match must end on a word
    // boundary, so "oil price" never strips "oi". "Hi there" is
    // stripped whole, so it still greets instead of asking again
    // about the leftover word "there".
    val afterHello = run {
        val phrases = (vocab.helloPhrases + HELLO_WORDS_ANY_LANGUAGE +
            setOf("hi there", "hello there", "hey there"))
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }
        for (phrase in phrases) {
            if (trimmed.startsWith(phrase)) {
                val after = trimmed.substring(phrase.length)
                if (after.isEmpty() || after.first() in " .?!,;:") {
                    return@run after.trimStart(' ', '.', '?', '!', ',', ';', ':')
                }
            }
        }
        trimmed.substringAfter(" ", "").trimStart()
    }
    if (hello) {
        val rest = afterHello.trim()
        if (rest.isNotEmpty()) {
            val reparsed = parseVoiceUtterance(rest, markets, currentMarketId, language)
            when (reparsed) {
                is VoiceParseResult.Question, is VoiceParseResult.Order,
                is VoiceParseResult.Navigate -> return reparsed
                is VoiceParseResult.AskAgain -> {
                    // Only when the tail really looks like a question
                    // cut off halfway ("hey how are"). A pleasantry
                    // ("hello, thank you") greets instead of asking
                    // the user to repeat a thank-you.
                    if (vocab.questionStarters.any { rest.startsWith(it) }) return reparsed
                }
                else -> {}
            }
        }
        return VoiceParseResult.Question(VoiceQuestion.GreetingHello, text)
    }

    // v1.1.15: "Can you hear me?" / "Are you listening?" is the
    // user checking the mic is live. It is not an off-topic
    // question: refusing it is what the video showed, and it reads
    // as the voice not working at all.
    if (vocab.checkInPhrases.any { lower.contains(it) }) {
        return VoiceParseResult.Question(VoiceQuestion.CheckIn, text)
    }

    // The most liquid market on Prognos Labs.
    if (containsAnyWord(lower, vocab.liquidWords)) return VoiceParseResult.Question(VoiceQuestion.MostLiquid, text)

    // The latest news about a coin.
    if (containsAnyWord(lower, vocab.newsWords)) {
        val asset = mention?.first ?: currentMarket?.asset
        if (asset != null) return VoiceParseResult.Question(VoiceQuestion.News(asset), text)
        return VoiceParseResult.AskAgain(vocab.askNews)
    }

    // Navigation: the voice does things in the app, it does not only
    // answer. Checked before the question branches, so "show my
    // balance" opens the dashboard instead of reading the balance
    // out loud. A plain question ("what is my balance") has no
    // open/show verb, so it still gets a spoken answer.
    val nav = parseNavigation(lower, markets, language, currentMarketId)
    if (nav != null) return nav

    if (isPortfolioQuestion(lower, language)) {
        return VoiceParseResult.Navigate("portfolio", "your portfolio")
    }

    // Voice intent fix: the user's own points total, answered
    // from the points state. "What are points" still gets the
    // explainer from the platform knowledge below.
    if (isPointsTotalQuestion(lower, language)) {
        return VoiceParseResult.Question(VoiceQuestion.Points, text)
    }

    // Voice intent fix: the Daily PnL board. "Who is winning"
    // answers from the board state; a bare board word opens
    // the home tab where the board sits. "Show the
    // leaderboard" already navigated above.
    if (containsAnyWord(lower, leaderboardWords(language)) ||
        containsAnyWord(lower, leaderboardWinningWords(language))
    ) {
        return if (containsAnyWord(lower, leaderboardWinningWords(language))) {
            VoiceParseResult.Question(VoiceQuestion.Leaderboard, text)
        } else {
            VoiceParseResult.Navigate(
                "leaderboard",
                if (language == VoiceLanguage.ENGLISH) "the leaderboard" else text.trim()
            )
        }
    }

    // Voice intent fix: withdraw. A withdraw command opens
    // the withdraw flow; a how question falls through to the
    // withdraw guidance in the platform knowledge. Voice
    // never moves money itself.
    if (containsAnyWord(lower, withdrawWords(language)) &&
        !lower.contains(howWord(language))
    ) {
        return VoiceParseResult.Navigate(
            "wallet/withdraw",
            if (language == VoiceLanguage.ENGLISH) "withdraw" else text.trim()
        )
    }

    when {
        // v1.1.48: the wallet named wins the balance answer. A
        // price word, or a bare "how much" cue with a coin named
        // ("Elo lo nibe Bitcoin"), asks the price before the
        // balance branch can claim it.
        hasWalletCue(lower, vocab) -> return VoiceParseResult.Question(VoiceQuestion.Balance, text)
        // Voice intent fix: "How much money do I have" asked
        // "Which price?" because the price word "how much"
        // fired with no coin named. "How much" with have,
        // money, funds or account and no coin named is the
        // balance. A price answer needs a coin or an explicit
        // price, cost or worth word.
        mention == null && lower.contains("how much") &&
            containsAnyWord(lower, setOf("have", "money", "funds", "account")) ->
            return VoiceParseResult.Question(VoiceQuestion.Balance, text)
        containsAnyWord(lower, vocab.priceWords) ||
            (mention != null && containsAnyWord(lower, priceCueWords(language))) -> {
            val asset = mention?.first ?: currentMarket?.asset
            if (asset != null) return VoiceParseResult.Question(VoiceQuestion.Price(asset), text)
            return VoiceParseResult.AskAgain(vocab.askPrice)
        }
        hasBalanceWord(lower, vocab) -> return VoiceParseResult.Question(VoiceQuestion.Balance, text)
        isAssetAvailabilityQuestion(lower, mention, language) -> {
            // v1.1.26: an asset-availability question is a trading
            // question, not a refusal. A matching loaded market
            // answers with its market info; with no market loaded
            // the answer is a plain yes naming the asset.
            val m = mentionedMarket
            if (m != null) return VoiceParseResult.Question(VoiceQuestion.MarketInfo(m.id), text)
            return VoiceParseResult.Question(
                VoiceQuestion.Knowledge(assetAvailableAnswer(mention!!.first, language)),
                text
            )
        }
        (lower.contains(howWord(language)) || containsAnyWord(lower, canTradePhrases(language))) &&
            (containsAnyWord(lower, vocab.buyVerbs) || containsAnyWord(lower, vocab.sellVerbs) ||
                containsAnyWord(lower, tradeWords(language))) ->
            return VoiceParseResult.Question(VoiceQuestion.HowToTrade, text)
        containsAnyWord(lower, vocab.tradingOpenWords) ->
            return VoiceParseResult.Question(VoiceQuestion.TradingOpens, text)
        containsAnyWord(lower, vocab.marketWords) -> {
            val m = mentionedMarket ?: currentMarket
            if (m != null) return VoiceParseResult.Question(VoiceQuestion.MarketInfo(m.id), text)
            return VoiceParseResult.AskAgain(vocab.askMarket)
        }
    }
    // Voice intent fix: a help word gets the how-to-trade
    // answer instead of "say it again".
    if (containsAnyWord(lower, helpWords(language))) {
        return VoiceParseResult.Question(VoiceQuestion.HowToTrade, text)
    }
    // Voice intent fix: an asset plus a direction word is a
    // market question or statement, never an order. "What is
    // Bitcoin up to" answers the price (the idiom names no
    // side), "Is Bitcoin going up" answers the market info,
    // and the statement "Bitcoin is down today" answers the
    // price. This runs before the truncated check, which read
    // the final "to" as a cut sentence.
    if (mention != null) {
        val sideWord = spokenSide(lower, vocab, language)
        val goingPhrase = containsAnyWord(lower, goingWords(language))
        if (sideWord != null || goingPhrase) {
            val asset = mention.first
            val questionForm = goingPhrase ||
                vocab.questionStarters.any { lower.trim().startsWith(it) }
            return when {
                lower.contains("up to") ->
                    VoiceParseResult.Question(VoiceQuestion.Price(asset), text)
                questionForm -> {
                    val m = mentionedMarket
                    if (m != null) VoiceParseResult.Question(VoiceQuestion.MarketInfo(m.id), text)
                    else VoiceParseResult.Question(VoiceQuestion.Price(asset), text)
                }
                else -> VoiceParseResult.Question(VoiceQuestion.Price(asset), text)
            }
        }
    }
    // v1.1.28: "Tell me about Ethereum" is an asset question, not
    // a refusal. It has no price word and no trading word, so it
    // fell past every branch above and was refused as out of scope,
    // and the misheard "Ecterium" never even named the asset. With
    // a market loaded the answer is the market; without one it is
    // the price, which the ticker carries either way.
    if (mention != null && containsAnyWord(lower, tellAboutPhrases(language))) {
        val m = mentionedMarket
        if (m != null) return VoiceParseResult.Question(VoiceQuestion.MarketInfo(m.id), text)
        return VoiceParseResult.Question(VoiceQuestion.Price(mention.first), text)
    }
    // Platform knowledge: what Prognos Labs is, how the markets and
    // the forecasting work, wallets, deposits, launch, fees, points.
    // Anything else is out of scope; the voice never invents an answer.
    // Launch words are deliberately not trading-open words, so "when
    // is the launch" reaches this branch and is answered with the
    // dates instead of a bare trading-open line.
    val known = platformAnswer(lower, language)
    if (known != null) return VoiceParseResult.Question(VoiceQuestion.Knowledge(known), text)
    // v1.1.33: a verbless order ("XRP of November 30, yes") names a
    // market and a side but no verb and no amount. Ask for the amount
    // instead of refusing it. A number must be present, so a plain
    // question ("Is XRP up?") still falls through to out of scope.
    if (mention != null && spokenNumbers(text, language).isNotEmpty()) {
        val sideWord = spokenSide(lower, vocab, language)
        if (sideWord != null) {
            val ids = markets.filter { it.asset == mention.first }.map { it.id }
            return VoiceParseResult.AskAgain(
                vocab.askAmount,
                PendingDisambiguation(
                    asset = mention.first,
                    side = sideWord,
                    amountUsd = null,
                    candidateIds = ids,
                    suggestedAmountUsd = 50.0,
                    marketId = ids.firstOrNull(),
                    verb = actionVerb(lower, language)
                )
            )
        }
    }
    // The recognizer finalized mid-sentence: a fragment like "how
    // are" is not a question to refuse, it is half a sentence. Ask
    // the user to repeat instead of answering out of scope. A
    // complete question ("what is the weather") is not truncated,
    // so it still gets its out-of-scope answer.
    if (looksTruncated(lower, language)) {
        return VoiceParseResult.AskAgain(vocab.askAgain)
    }
    return VoiceParseResult.OutOfScope(vocab.outOfScopeAnswer)
}


/** True when the final transcript looks cut off mid-sentence:
 * fewer than three words, or ending on a word a sentence never
 * ends on. */
internal fun looksTruncated(lower: String, language: VoiceLanguage = VoiceLanguage.ENGLISH): Boolean {
    // v1.1.40: Chinese has no spaces between words, so splitting on
    // whitespace leaves one "word" and every Chinese sentence looked
    // truncated. Judge Chinese by character count instead, and by
    // whether it ends on a trailing word.
    val trimmed = lower.trim()
    if (language == VoiceLanguage.CHINESE) {
        if (trimmed.length < 3) return true
        return vocabFor(language).truncatedTailWords.any { trimmed.endsWith(it) }
    }
    val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.size < 3) return true
    val last = words.last().trimEnd('?', '.', ',', '!')
    return last in vocabFor(language).truncatedTailWords
}

/** True when the user is asking to see the portfolio, in any
 * supported language. "Can I see my portfolio" never reached
 * navigation, because "see" is not a navigation verb, so it was
 * refused as out of scope. */
private fun isPortfolioQuestion(lower: String, language: VoiceLanguage): Boolean {
    val phrases = when (language) {
        VoiceLanguage.ENGLISH -> setOf(
            "can i see my portfolio",
            "show my portfolio",
            "what is my portfolio",
            "what's my portfolio",
            "whats my portfolio",
            "what is in my portfolio",
            "what's in my portfolio",
            "my portfolio",
            // Voice intent fix: "What positions do I have"
            // opened the explainer instead of the portfolio.
            "positions do i have",
            "my positions",
            "what positions",
            "positions i have",
            "open positions",
            "show my positions",
            "see my positions"
        )
        VoiceLanguage.SPANISH -> setOf(
            "puedo ver mi cartera",
            "ver mi cartera",
            "mi cartera",
            "mis posiciones",
            "ver mis posiciones"
        )
        VoiceLanguage.FRENCH -> setOf(
            "voir mon portefeuille",
            "mon portefeuille",
            "mes positions",
            "voir mes positions"
        )
        VoiceLanguage.PORTUGUESE -> setOf(
            "ver minha carteira",
            "minha carteira",
            "minhas posições",
            "minhas posicoes"
        )
        VoiceLanguage.GERMAN -> setOf(
            "mein portfolio",
            "meine positionen",
            "portfolio zeigen"
        )
        VoiceLanguage.TURKISH -> setOf(
            "portföyüm",
            "portfoyum",
            "pozisyonlarım",
            "pozisyonlarim"
        )
        VoiceLanguage.ARABIC -> setOf(
            "محفظتي",
            "مراكزي"
        )
        VoiceLanguage.IGBO -> setOf(
            "portfolio m",
            "akpa ego m"
        )
        VoiceLanguage.YORUBA -> setOf(
            "portfolio mi",
            "apamọwọ mi",
            "apamowo mi"
        )
        VoiceLanguage.HAUSA -> setOf(
            "portfolio dina",
            "walat dina"
        )
        VoiceLanguage.FILIPINO -> setOf(
            "puwede ko bang makita ang portfolio ko",
            "pwede ko bang makita ang portfolio ko",
            "portfolio ko",
            "ang portfolio ko",
            "mga posisyon ko",
            "wallet ko",
            "posisyon ko"
        )
        VoiceLanguage.CHINESE -> setOf(
            "我的投资组合",
            "我的持仓",
            "投资组合",
            "我有哪些持仓",
            "有哪些持仓"
        )
    }
    return phrases.any { lower.contains(it) }
}

/**
 * Voice navigation: "open Bitcoin" opens the highest-volume
 * Bitcoin market; "show my balance" opens the dashboard; "go to
 * markets" opens the markets tab; "go to wallet" opens the wallet.
 * Returns null when the sentence is not a navigation command.
 */
internal fun parseNavigation(
    lower: String,
    markets: List<Market>,
    language: VoiceLanguage = VoiceLanguage.ENGLISH,
    currentMarketId: String? = null
): VoiceParseResult? {
    val vocab = vocabFor(language)
    // Voice token v5: token terminal words in all 12 languages open
    // Tokens. Buy or sell a token never trades by voice; it opens
    // the terminal for tap confirm. Trading there is not open yet.
    val tokenWords = setOf("token","tokens","meme","rwa","terminal","holders","gm szn","gmszn","jeton","jetons","détenteurs","detentores","inhaber","sahipler","رمز","الحاملون","ndị nwe ya","awọn oniwun","masu rike","mga holder","代币","持有人","交易终端")
    val tokenQuestion = containsAnyWord(lower, setOf("what","how","why","when","price","cost")) && !containsAnyWord(lower, vocab.navVerbs)
    val tokenNegated = containsAnyWord(lower, vocab.cancelWords) || lower.contains("do not") || lower.contains("don't")
    val tokenCommand = containsAnyWord(lower, vocab.navVerbs) || containsAnyWord(lower, vocab.buyVerbs) || containsAnyWord(lower, vocab.sellVerbs) || lower.trim().split(Regex("\\s+")).size <= 3
    if (!tokenQuestion && !tokenNegated && tokenCommand && (containsAnyWord(lower, tokenWords) || containsAnyWord(lower, setOf("gm","gm szn","new coin")))) {
        return VoiceParseResult.Navigate("tokens", "Tokens")
    }
    // v1.1.48: a chart word is navigation on its own ("Bitcoin
    // chart", "Ba mi wo chart lori Bitcoin", "Olha o chart do
    // Bitcoin"). It opens the market, never asks up or down.
    val chartHit = containsAnyWord(lower, chartWords(language))
    // Voice intent fix: a navigation verb counts as a whole
    // token anywhere in the sentence, including at the end.
    // Turkish "Piyasaları aç" puts the verb last, and the old
    // start-or-spaces test missed it.
    val wantsOpen = chartHit || containsAnyWord(lower, vocab.navVerbs)
    if (!wantsOpen) return null
    // A named coin wins over a bare screen word: "show me the
    // ethereum market" opens the ETH market, not the markets list.
    // A plain "open markets" has no coin in it, so it still falls
    // through to the screen targets below.
    val code = assetMention(lower)?.first
    if (code != null) {
        val candidates = markets.filter { it.asset == code }
        val best = candidates.maxByOrNull { parseNum(it.vol24) ?: parseNum(it.volume) ?: 0.0 }
        if (best == null) {
            return VoiceParseResult.AskAgain(fill(vocab.answerNoMarketOpen, "asset" to code))
        }
        return VoiceParseResult.Navigate("market/${best.id}", marketShortLabel(best))
    }
    if (chartHit) {
        val current = currentMarketId?.let { id -> markets.firstOrNull { it.id == id } }
        if (current != null) {
            return VoiceParseResult.Navigate("market/${current.id}", marketShortLabel(current))
        }
        return VoiceParseResult.AskAgain(vocab.askMarket)
    }
    for ((target, route) in vocab.navTargets) {
        val hit = if (target.contains(' ')) lower.contains(target) else containsWord(lower, target)
        if (!hit) continue
        // The label is what the voice says it opened. In English it
        // keeps the old plain labels; in other languages it is the
        // word the user said.
        val label = if (language == VoiceLanguage.ENGLISH) when (route) {
            // v1.1.52: the tab reads Home; "dashboard" stays an
            // accepted phrase and answers with the Home label.
            "dashboard" -> if (target == "balance") "your balance" else "Home"
            "markets" -> "the markets"
            "wallet" -> "your wallet"
            "portfolio" -> "your portfolio"
            "leaderboard" -> "the leaderboard"
            "wallet/withdraw" -> "withdraw"
            "wallet/deposit" -> "deposit"
            "tokens" -> "Tokens"
            else -> target
        } else target
        return VoiceParseResult.Navigate(route, label)
    }
    return null
}

/**
 * The read-back confirmation, pure: yes, no, or unclear. Used by
 * the Confirm sheet when the user answers out loud instead of
 * tapping. "Correct", "go ahead", "not that one" and "cancel" all
 * count, in every supported language. A cancel always wins over a
 * yes, and an unclear answer never confirms an order.
 */
enum class VoiceConfirmation { YES, NO, UNCLEAR }

fun parseConfirmation(text: String, language: VoiceLanguage = VoiceLanguage.ENGLISH): VoiceConfirmation {
    val vocab = vocabFor(language)
    val lower = normalizeHeard(text, language).lowercase()
    if (containsAnyWord(lower, vocab.cancelWords)) return VoiceConfirmation.NO
    if (containsAnyWord(lower, vocab.noWords)) return VoiceConfirmation.NO
    if (containsAnyWord(lower, vocab.yesWords)) return VoiceConfirmation.YES
    return VoiceConfirmation.UNCLEAR
}

/**
 * v1.1.48: the spoken yes or no for one read-back, parsed in the
 * language the order was spoken in first, then the detected
 * language of the answer, then the Settings language, then
 * English. A Yoruba order confirmed with "beeni" now confirms
 * even when Settings is English. A no in any of those languages
 * wins over a yes, and an unclear answer never confirms.
 */
fun parseConfirmationForOrder(
    candidates: List<String>,
    orderLanguage: VoiceLanguage,
    settingsLanguage: VoiceLanguage,
    detectedLanguage: VoiceLanguage? = null
): VoiceConfirmation {
    val languages = listOfNotNull(
        orderLanguage, detectedLanguage, settingsLanguage, VoiceLanguage.ENGLISH
    ).distinct()
    val results = candidates.flatMap { candidate ->
        languages.map { parseConfirmation(candidate, it) }
    }
    return when {
        results.any { it == VoiceConfirmation.NO } -> VoiceConfirmation.NO
        results.any { it == VoiceConfirmation.YES } -> VoiceConfirmation.YES
        else -> VoiceConfirmation.UNCLEAR
    }
}
