package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.TradeVerb
import xyz.prognoslabs.app.data.VoiceConfirmation
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.VoiceQuestion
import xyz.prognoslabs.app.data.parseConfirmation
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.data.spokenNumbers
import xyz.prognoslabs.app.data.vocabFor
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * Voice intent fix (2026-12-08): intents do exactly what was
 * said. The side is never guessed from the verb, a negated
 * trade verb starts no order, "take me to the market"
 * navigates, Chinese amounts parse, and a Turkish "İptal et"
 * cancels. Mirrors the 204-case intent harness in
 * voice-speed-20261208/intent, which passes 204 of 204.
 */
class VoiceIntentFixTest {

    private fun testMarket(id: String, question: String, slug: String): Market =
        Market(
            id = id, question = question, status = "open", closed = false,
            start = 0, end = 1893456000, volume = 100000.0, vol24 = 100000.0,
            last = null, bid = null, ask = null, p0 = 0.54, p1 = 0.46,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private val markets = listOf(
        testMarket("btc-window", "Bitcoin Up or Down - December 1, 6:30PM-6:35PM ET", "btc"),
        testMarket("eth-window", "Ethereum Up or Down - December 1, 6:30PM-6:35PM ET", "eth")
    )

    private fun parse(text: String, language: VoiceLanguage = VoiceLanguage.ENGLISH): VoiceParseResult =
        parseVoiceUtterance(text, markets, null, language)

    // Daniel's rule: never guess a trade. A buy verb with no
    // direction word asks up or down instead of guessing Up.
    @Test
    fun buyWithNoSideAsksUpOrDown() {
        val parsed = parse("Buy 50 Bitcoin")
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        val ask = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askSide, ask.message)
        assertEquals("BTC", ask.pending?.asset)
        assertEquals(50.0, ask.pending?.amountUsd ?: 0.0, 0.0)
        assertEquals(TradeVerb.BUY, ask.pending?.verb)
    }

    @Test
    fun getMeWithNoSideAsksUpOrDown() {
        val parsed = parse("Get me 50 Bitcoin")
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askSide, (parsed as VoiceParseResult.AskAgain).message)
    }

    @Test
    fun sideAnswerCompletesThePendingOrder() {
        val first = parse("Buy 50 Bitcoin") as VoiceParseResult.AskAgain
        val answered = parseVoiceUtterance("up", markets, null, VoiceLanguage.ENGLISH, first.pending)
        assertTrue("Expected an Order, got $answered", answered is VoiceParseResult.Order)
        val order = (answered as VoiceParseResult.Order).order
        assertEquals(TradeSide.UP, order.side)
        assertEquals(50.0, order.amountUsd, 0.0)
    }

    @Test
    fun sellWithNoSideAsksAndKeepsTheSellVerb() {
        val parsed = parse("Sell 50 Bitcoin")
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        val ask = parsed as VoiceParseResult.AskAgain
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askSide, ask.message)
        assertEquals(TradeVerb.SELL, ask.pending?.verb)
        val answered = parseVoiceUtterance("down", markets, null, VoiceLanguage.ENGLISH, ask.pending)
        assertTrue("Expected an Order, got $answered", answered is VoiceParseResult.Order)
        val order = (answered as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(TradeVerb.SELL, order.verb)
    }

    @Test
    fun buySellSloganStartsNoOrder() {
        val parsed = parse("Buy low sell high")
        assertTrue("Expected AskAgain, got $parsed", parsed is VoiceParseResult.AskAgain)
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askAgain, (parsed as VoiceParseResult.AskAgain).message)
        val withAsset = parse("Sell high buy low on Bitcoin")
        assertTrue("Expected AskAgain, got $withAsset", withAsset is VoiceParseResult.AskAgain)
    }

    // A negated trade verb starts no order. The side-flip
    // correction ("up not down") still trades the settled side.
    @Test
    fun negatedTradeVerbStartsNoOrder() {
        for (phrase in listOf(
            "Don't buy 50 Bitcoin up",
            "Do not buy Bitcoin",
            "Never buy Ethereum",
            "I do not want to buy Bitcoin",
            "No, do not trade Bitcoin"
        )) {
            val parsed = parse(phrase)
            assertTrue("'$phrase' must stop, got $parsed", parsed is VoiceParseResult.Cancelled)
            assertEquals(
                vocabFor(VoiceLanguage.ENGLISH).tradeNegatedAnswer,
                (parsed as VoiceParseResult.Cancelled).message
            )
        }
    }

    @Test
    fun sideCorrectionStillTrades() {
        val up = parse("Buy 50 Bitcoin up not down")
        assertTrue("Expected an Order, got $up", up is VoiceParseResult.Order)
        assertEquals(TradeSide.UP, (up as VoiceParseResult.Order).order.side)
        val down = parse("Buy 50 Bitcoin down not up")
        assertTrue("Expected an Order, got $down", down is VoiceParseResult.Order)
        assertEquals(TradeSide.DOWN, (down as VoiceParseResult.Order).order.side)
    }

    // "Take me to the market" navigates. "Take 50 Bitcoin
    // down" still trades: take is a buy verb there.
    @Test
    fun takeMeNavigatesAndTakeAmountTrades() {
        val nav = parse("Take me to the markets")
        assertTrue("Expected Navigate, got $nav", nav is VoiceParseResult.Navigate)
        assertEquals("markets", (nav as VoiceParseResult.Navigate).route)
        val singular = parse("Take me to the market")
        assertTrue("Expected Navigate, got $singular", singular is VoiceParseResult.Navigate)
        assertEquals("markets", (singular as VoiceParseResult.Navigate).route)
        val trade = parse("Take 50 Bitcoin down")
        assertTrue("Expected an Order, got $trade", trade is VoiceParseResult.Order)
        assertEquals(TradeSide.DOWN, (trade as VoiceParseResult.Order).order.side)
    }

    // Chinese amounts: number words and digits inside a
    // sentence with no spaces.
    @Test
    fun chineseAmountsParse() {
        assertEquals(50.0, spokenNumbers("买入五十美元比特币看涨", VoiceLanguage.CHINESE).first().value, 0.0)
        assertEquals(25.0, spokenNumbers("买入二十五美元比特币看跌", VoiceLanguage.CHINESE).first().value, 0.0)
        assertEquals(50.0, spokenNumbers("买入50美元比特币看涨", VoiceLanguage.CHINESE).first().value, 0.0)
        val buy = parse("买入五十美元比特币看涨", VoiceLanguage.CHINESE)
        assertTrue("Expected an Order, got $buy", buy is VoiceParseResult.Order)
        val buyOrder = (buy as VoiceParseResult.Order).order
        assertEquals(TradeSide.UP, buyOrder.side)
        assertEquals(50.0, buyOrder.amountUsd, 0.0)
        val sell = parse("卖出二十美元以太坊看跌", VoiceLanguage.CHINESE)
        assertTrue("Expected an Order, got $sell", sell is VoiceParseResult.Order)
        val sellOrder = (sell as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, sellOrder.side)
        assertEquals(20.0, sellOrder.amountUsd, 0.0)
        assertEquals(TradeVerb.SELL, sellOrder.verb)
    }

    // Turkish dotted capital I: "İptal et" cancels.
    @Test
    fun turkishDottedICancelWorks() {
        assertEquals(VoiceConfirmation.NO, parseConfirmation("İptal et", VoiceLanguage.TURKISH))
        assertEquals(VoiceConfirmation.NO, parseConfirmation("iptal", VoiceLanguage.TURKISH))
    }

    @Test
    fun turkishVerbLastNavigationWorks() {
        val nav = parse("Piyasaları aç", VoiceLanguage.TURKISH)
        assertTrue("Expected Navigate, got $nav", nav is VoiceParseResult.Navigate)
        assertEquals("markets", (nav as VoiceParseResult.Navigate).route)
    }

    @Test
    fun arabicDefiniteMarketsNavigationWorks() {
        val nav = parse("افتح الأسواق", VoiceLanguage.ARABIC)
        assertTrue("Expected Navigate, got $nav", nav is VoiceParseResult.Navigate)
        assertEquals("markets", (nav as VoiceParseResult.Navigate).route)
    }

    @Test
    fun balanceBeatsPriceForHowMuchMoney() {
        val parsed = parse("How much money do I have")
        assertTrue("Expected a Question, got $parsed", parsed is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Balance, (parsed as VoiceParseResult.Question).question)
        val igboBalance = parse("Ego ole ka m nwere", VoiceLanguage.IGBO)
        assertTrue("Expected a Question, got $igboBalance", igboBalance is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Balance, (igboBalance as VoiceParseResult.Question).question)
        val igboPrice = parse("Ego ole Bitcoin", VoiceLanguage.IGBO)
        assertTrue("Expected a Question, got $igboPrice", igboPrice is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Price("BTC"), (igboPrice as VoiceParseResult.Question).question)
    }

    @Test
    fun statementsAndDirectionQuestionsAnswerMarketInfo() {
        val idiom = parse("What is Bitcoin up to")
        assertTrue("Expected a Question, got $idiom", idiom is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Price("BTC"), (idiom as VoiceParseResult.Question).question)
        val going = parse("Is Bitcoin going up")
        assertTrue("Expected a Question, got $going", going is VoiceParseResult.Question)
        assertTrue((going as VoiceParseResult.Question).question is VoiceQuestion.MarketInfo)
        val statement = parse("Bitcoin is down today")
        assertTrue("Expected a Question, got $statement", statement is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Price("BTC"), (statement as VoiceParseResult.Question).question)
        val bare = parse("Bitcoin up")
        assertTrue("Expected AskAgain, got $bare", bare is VoiceParseResult.AskAgain)
        assertEquals(vocabFor(VoiceLanguage.ENGLISH).askAmount, (bare as VoiceParseResult.AskAgain).message)
    }

    @Test
    fun missingIntentsAnswer() {
        val withdrawHow = parse("How do I withdraw")
        assertTrue("Expected a Question, got $withdrawHow", withdrawHow is VoiceParseResult.Question)
        assertTrue((withdrawHow as VoiceParseResult.Question).question is VoiceQuestion.Knowledge)
        val withdrawCmd = parse("Withdraw 50 dollars")
        assertTrue("Expected Navigate, got $withdrawCmd", withdrawCmd is VoiceParseResult.Navigate)
        assertEquals("wallet/withdraw", (withdrawCmd as VoiceParseResult.Navigate).route)
        val points = parse("How many points do I have")
        assertTrue("Expected a Question, got $points", points is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Points, (points as VoiceParseResult.Question).question)
        val pointsWhat = parse("What are points")
        assertTrue("Expected a Question, got $pointsWhat", pointsWhat is VoiceParseResult.Question)
        assertTrue((pointsWhat as VoiceParseResult.Question).question is VoiceQuestion.Knowledge)
        val board = parse("Show the leaderboard")
        assertTrue("Expected Navigate, got $board", board is VoiceParseResult.Navigate)
        assertEquals("leaderboard", (board as VoiceParseResult.Navigate).route)
        val winning = parse("Who is winning today")
        assertTrue("Expected a Question, got $winning", winning is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Leaderboard, (winning as VoiceParseResult.Question).question)
        val help = parse("Help")
        assertTrue("Expected a Question, got $help", help is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.HowToTrade, (help as VoiceParseResult.Question).question)
        val positions = parse("What positions do I have")
        assertTrue("Expected Navigate, got $positions", positions is VoiceParseResult.Navigate)
        assertEquals("portfolio", (positions as VoiceParseResult.Navigate).route)
        val advice = parse("Should I buy Bitcoin")
        assertTrue("Expected a Question, got $advice", advice is VoiceParseResult.Question)
        assertTrue((advice as VoiceParseResult.Question).question is VoiceQuestion.Knowledge)
    }

    @Test
    fun freshCancelAnswersPlainly() {
        for (phrase in listOf("Cancel", "Stop")) {
            val parsed = parse(phrase)
            assertTrue("'$phrase' must stop plainly, got $parsed", parsed is VoiceParseResult.Cancelled)
            assertEquals(
                vocabFor(VoiceLanguage.ENGLISH).cancelledAnswer,
                (parsed as VoiceParseResult.Cancelled).message
            )
        }
    }

    @Test
    fun germanPriceQuestionParsedAsEnglishStillAnswers() {
        val parsed = parse("Wie viel kostet Bitcoin", VoiceLanguage.ENGLISH)
        assertTrue("Expected a Question, got $parsed", parsed is VoiceParseResult.Question)
        assertEquals(VoiceQuestion.Price("BTC"), (parsed as VoiceParseResult.Question).question)
    }

    @Test
    fun turkishDownWordIsNotVerbNegation() {
        val parsed = parse("Bitcoin için 25 Hayır al", VoiceLanguage.TURKISH)
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        assertEquals(TradeSide.DOWN, order.side)
        assertEquals(25.0, order.amountUsd, 0.0)
    }

    // v1.1.52 rehearsal fix: recognizer transcripts end with a
    // full stop. The stop must not hide the last word from the
    // matchers: "markets." navigates, "up." carries the side.
    @Test
    fun trailingFullStopDoesNotHideLastWord() {
        val nav = parse("Take me to the markets.")
        assertTrue("Expected Navigate, got $nav", nav is VoiceParseResult.Navigate)
        assertEquals("markets", (nav as VoiceParseResult.Navigate).route)

        val buy = parse("Buy twenty five dollars Bitcoin up.")
        assertTrue("Expected an Order, got $buy", buy is VoiceParseResult.Order)
        val order = (buy as VoiceParseResult.Order).order
        assertEquals(TradeSide.UP, order.side)
        assertEquals(25.0, order.amountUsd, 0.0)

        val balance = parse("How much is in my wallet?")
        assertTrue("Expected a Question, got $balance", balance is VoiceParseResult.Question)
        assertEquals(
            VoiceQuestion.Balance,
            (balance as VoiceParseResult.Question).question
        )
    }

    // A decimal amount keeps its dot: only word-ending
    // punctuation is stripped, never digit punctuation.
    @Test
    fun decimalAmountKeepsItsDot() {
        val parsed = parse("Buy 25.5 dollars Bitcoin up.")
        assertTrue("Expected an Order, got $parsed", parsed is VoiceParseResult.Order)
        assertEquals(25.5, (parsed as VoiceParseResult.Order).order.amountUsd, 0.0)
    }
}
