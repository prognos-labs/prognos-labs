package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.model.BookEntry
import xyz.prognoslabs.app.model.BookResponse
import xyz.prognoslabs.app.model.OrderBookSide
import xyz.prognoslabs.app.model.OrderBookState
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.orderBookDepthFraction
import xyz.prognoslabs.app.model.orderBookLevels
import xyz.prognoslabs.app.model.orderBookSpread
import xyz.prognoslabs.app.model.orderBookState
import xyz.prognoslabs.app.model.sportsDerivedPrices
import xyz.prognoslabs.app.model.sportsEventsFromJson
import xyz.prognoslabs.app.model.sportsEventsToJson
import xyz.prognoslabs.app.model.sportsLiveBookUsable
import xyz.prognoslabs.app.model.sportsPairSane
import xyz.prognoslabs.app.model.sportsPlaceholderBook
import xyz.prognoslabs.app.data.MIN_BUY_USDT
import xyz.prognoslabs.app.data.MIN_DEPOSIT_USDT
import xyz.prognoslabs.app.data.depositAmountError
import xyz.prognoslabs.app.data.estimatedShares
import xyz.prognoslabs.app.data.orderAmountError
import xyz.prognoslabs.app.data.orderAmountErrorForBalance
import xyz.prognoslabs.app.data.minimumTradeAmount
import xyz.prognoslabs.app.data.tradeAmountMeetsMinimum
import xyz.prognoslabs.app.model.sportsTradeable

/** v1.1.57 parity gate: placeholder guard, pair sanity, book, cache, copy. */
class V1157ParityTest {
    @Test fun placeholderBookIsDetected() {
        assertTrue(sportsPlaceholderBook(0.03, 0.97))
        assertTrue(sportsPlaceholderBook(0.01, 0.99))
        assertFalse(sportsPlaceholderBook(0.40, 0.97))
        assertFalse(sportsPlaceholderBook(0.03, 0.60))
        assertFalse(sportsPlaceholderBook(null, 0.97))
    }

    @Test fun placeholderPairShowsNoPrice() {
        val (first, second) = sportsDerivedPrices(0.03, 0.97)
        assertNull(first); assertNull(second)
    }

    @Test fun pairSanityBlocksWidePlaceholder() {
        // Gate example: 5c bid / 95c ask derives 95c / 95c, sum 190c.
        val (first, second) = sportsDerivedPrices(0.05, 0.95)
        assertNull(first); assertNull(second)
        assertFalse(sportsPairSane(0.95, 0.95))
        assertFalse(sportsPairSane(0.001, 0.99))
        assertFalse(sportsPairSane(0.30, 0.30))
        assertTrue(sportsPairSane(0.57, 0.45))
        assertTrue(sportsPairSane(0.01, 0.99))
    }

    @Test fun realPairIsUnchanged() {
        val (first, second) = sportsDerivedPrices(0.55, 0.57)
        assertEquals(0.57, first!!, 0.0001)
        assertEquals(0.45, second!!, 0.0001)
    }

    @Test fun liveBookPlaceholderConfirmBlocked() {
        assertFalse(sportsLiveBookUsable(0.03, 0.97))
        assertFalse(sportsLiveBookUsable(0.05, 0.95))
        assertFalse(sportsLiveBookUsable(0.50, 1.0))
        assertFalse(sportsLiveBookUsable(0.50, 0.001))
        assertTrue(sportsLiveBookUsable(0.55, 0.57))
        assertTrue(sportsLiveBookUsable(0.95, 0.97))
    }

    @Test fun noPriceRowCannotBePicked() {
        val market = SportsMarket(
            id = "m1", eventId = "e1", heading = "A vs B", type = "moneyline",
            closed = false, rows = listOf(SportsPriceRow("A", null, "tok-a")),
            acceptingOrders = true, endSec = 9_999_999_999L, enableOrderBook = true
        )
        assertFalse(sportsTradeable(market, market.rows[0], nowSec = 1000L))
        val priced = market.copy(rows = listOf(SportsPriceRow("A", 0.57, "tok-a")))
        assertTrue(sportsTradeable(priced, priced.rows[0], nowSec = 1000L))
    }

    @Test fun orderBookDepthToggleAndStates() {
        val asks = (1..15).map { BookEntry(price = (0.50 + it * 0.01).toString(), size = "10") }.reversed()
        val bids = (1..15).map { BookEntry(price = (0.50 - it * 0.01).toString(), size = "5") }
        val book = BookResponse(bids = bids, asks = asks)
        val askLevels = orderBookLevels(book, OrderBookSide.Asks)
        assertEquals(10, askLevels.size)
        assertEquals("0.60", askLevels.first().price)
        val bidLevels = orderBookLevels(book, OrderBookSide.Bids)
        assertEquals(10, bidLevels.size)
        assertEquals("0.49", bidLevels.first().price)
        assertTrue(orderBookLevels(book, OrderBookSide.Spread).isEmpty())
        assertEquals(0.02, orderBookSpread(book)!!, 0.0001)
        assertEquals(OrderBookState.Loading, orderBookState(null, loading = true))
        assertEquals(OrderBookState.Empty, orderBookState(BookResponse(), loading = false))
        assertEquals(OrderBookState.Error, orderBookState(null, loading = false, error = true))
        assertTrue(orderBookState(book, loading = false) is OrderBookState.Ready)
    }

    @Test fun sportsCacheJsonRoundTrip() {
        val events = listOf(SportsEvent("e1", "A vs B", listOf("A", "B"), 123L, true, false, "live"))
        val restored = sportsEventsFromJson(sportsEventsToJson(events))
        assertEquals(events, restored)
        assertTrue(sportsEventsFromJson(null).isEmpty())
        assertTrue(sportsEventsFromJson("not json").isEmpty())
    }

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("../" + path), File("../../" + path))
        val file = candidates.firstOrNull { it.exists() }
        assertTrue("missing source " + path, file != null)
        return file!!.readText()
    }

    @Test fun copyScanScreensAndFooter() {
        val sports = source("android-app/app/src/main/java/xyz/prognoslabs/app/ui/SportsTrade.kt")
        val screens = source("android-app/app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt")
        assertFalse(sports.contains("Sports trading is live"))
        assertFalse(screens.contains("Sports trading is live"))
        assertFalse(sports.contains("No markets for this match yet"))
        assertFalse(sports.contains("This market is closed"))
        assertTrue(sports.contains("No price yet."))
        val site = source("website/index.html")
        val footer = site.substringAfter("class=\"foot-links\"").substringBefore("</nav>")
        assertTrue(footer.contains("contact@prognoslabs.xyz"))
        assertTrue(footer.contains("github.com/prognos-labs/prognos-labs\"" + ">GitHub</a>"))
        assertFalse(footer.contains("Documentation"))
        assertFalse(footer.contains("@prognos_labs"))
        assertFalse(footer.contains(">Markets</button>"))
        assertFalse(footer.contains(">News</button>"))
    }

    @Test fun minimumDepositAndTradeAre3Usdt() {
        assertEquals(3.0, MIN_BUY_USDT, 0.0001)
        assertEquals(3.0, MIN_DEPOSIT_USDT, 0.0001)
        assertEquals("Minimum deposit is 3 USDT.", depositAmountError(2.99))
        assertNull(depositAmountError(3.0))
        assertEquals("Minimum trade is 3 USDT.", orderAmountErrorForBalance("2.99", 100.0))
        assertNull(orderAmountError("3"))
        assertNull(orderAmountError("3.00"))
    }

    @Test fun exactMinimumAtHighPriceFromQuote() {
        assertEquals(3L, estimatedShares(3.0, 0.99))
        assertEquals(5.94, minimumTradeAmount(0.99), 0.0001)
        assertFalse(tradeAmountMeetsMinimum(3.0, price = 0.99))
        assertFalse(tradeAmountMeetsMinimum(5.93, price = 0.99))
        assertTrue(tradeAmountMeetsMinimum(5.94, price = 0.99))
        assertEquals("Minimum trade is 5.94 USDT.", orderAmountErrorForBalance("3", 100.0, price = 0.99))
        assertTrue(tradeAmountMeetsMinimum(3.0, price = 0.50))
        assertFalse(tradeAmountMeetsMinimum(2.99, price = 0.50))
    }

    @Test fun orderBookAsksHighestFirstBestAboveSpread() {
        val book = BookResponse(
            asks = listOf(BookEntry("0.62", "10"), BookEntry("0.60", "5"), BookEntry("0.65", "20")),
            bids = listOf(BookEntry("0.55", "8"), BookEntry("0.58", "4"))
        )
        val asks = orderBookLevels(book, OrderBookSide.Asks)
        assertEquals(listOf("0.65", "0.62", "0.60"), asks.map { it.price })
        assertEquals("0.60", asks.last().price)
        val bids = orderBookLevels(book, OrderBookSide.Bids)
        assertEquals(listOf("0.58", "0.55"), bids.map { it.price })
        assertEquals(1.0f, orderBookDepthFraction(asks[0], asks), 0.001f)
        assertEquals(0.25f, orderBookDepthFraction(asks[2], asks), 0.001f)
    }

    @Test fun fullCopyScanAndDepositUiCall() {
        val banned = listOf("trading is live", "please note", "in order to", "seamless", "cutting-edge", "world-class")
        val roots = listOf("src/main/java", "../../website")
        val offenders = mutableListOf<String>()
        roots.forEach { root ->
            java.io.File(root).walkTopDown()
                .filter { it.isFile && it.extension in setOf("kt", "html", "js") }
                .forEach { file ->
                    val text = file.readText().lowercase()
                    banned.forEach { phrase -> if (phrase in text) offenders += "${file.name}: $phrase" }
                }
        }
        assertTrue("copy scan offenders: $offenders", offenders.isEmpty())
        val design = java.io.File("src/main/java/xyz/prognoslabs/app/ui/Design.kt").readText()
        assertTrue(design.contains("depositAmountError(depositAmount.toDoubleOrNull())"))
        val bookUi = java.io.File("src/main/java/xyz/prognoslabs/app/ui/OrderBookTable.kt").readText()
        assertTrue(bookUi.contains("heightIn(min = 44.dp)"))
        assertTrue(bookUi.contains("contentDescription"))
        assertTrue(bookUi.contains("orderBookDepthFraction"))
    }
}
