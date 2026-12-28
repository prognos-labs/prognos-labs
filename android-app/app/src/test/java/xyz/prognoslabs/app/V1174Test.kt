package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.BROWSER_OPEN_FAILED_MESSAGE
import xyz.prognoslabs.app.data.chooseBrowserPackage
import xyz.prognoslabs.app.data.cryptoMarkets
import xyz.prognoslabs.app.data.isLiveMarket
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsEventDto
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.sportsEventVisible
import xyz.prognoslabs.app.model.sportsOpenMarkets
import xyz.prognoslabs.app.model.toSportsEvent
import xyz.prognoslabs.app.ui.LiveGreen

/**
 * v1.1.74, Daniel videos 2026-12-27 19:24: Link wallet and Link
 * again did nothing, closed 100c/0c markets filled the lists,
 * duplicate BNB rows, No price yet sports rows, order book and
 * chart skeleton on a closed market, watchlist text left, Live red.
 */
class V1174Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    private fun market(
        id: String,
        question: String,
        start: Long,
        end: Long,
        p0: Double?,
        closed: Boolean = false,
        status: String = "active",
        win: String? = null
    ) = Market(
        id = id, question = question, status = status, closed = closed,
        start = start, end = end, volume = null, vol24 = null, last = null,
        bid = null, ask = null, p0 = p0, p1 = p0?.let { 1.0 - it },
        outcomes = listOf(Outcome("Up", "t1"), Outcome("Down", "t2")),
        tags = emptyList(), desc = "", winOutcome = win
    )

    @Test fun version() {
        assertEquals("1.1.78", BuildConfig.VERSION_NAME)
        assertEquals(88, BuildConfig.VERSION_CODE)
    }

    // ---- Link intent: never resolve back to this app ----

    @Test fun browserChoiceExcludesOwnPackage() {
        // The link page is prognoslabs.xyz/ and this app claims it
        // as an App Link, so own package is a handler candidate.
        assertEquals(
            "com.android.chrome",
            chooseBrowserPackage(listOf("xyz.prognoslabs.app", "com.android.chrome"), "xyz.prognoslabs.app")
        )
        assertEquals(
            "org.mozilla.firefox",
            chooseBrowserPackage(listOf("org.mozilla.firefox", "xyz.prognoslabs.app"), "xyz.prognoslabs.app")
        )
        assertNull(chooseBrowserPackage(listOf("xyz.prognoslabs.app"), "xyz.prognoslabs.app"))
        assertNull(chooseBrowserPackage(emptyList(), "xyz.prognoslabs.app"))
        assertTrue(BROWSER_OPEN_FAILED_MESSAGE.contains("Copy the link"))
    }

    @Test fun linkIntentWiringIsVisibleOnFailure() {
        val main = mainFile("java/xyz/prognoslabs/app/MainActivity.kt")
        assertTrue(main.contains("chooseBrowserPackage(handlers, packageName, browsers)"))
        assertTrue(main.contains("setPackage(browser)"))
        assertTrue(main.contains("EXTRA_EXCLUDE_COMPONENTS"))
        assertTrue(main.contains("vm.onBrowserOpenFailed()"))
        // The silent catch is gone.
        assertFalse(main.contains("No browser on the device: the link screen"))
        val manifest = mainFile("AndroidManifest.xml")
        assertTrue(manifest.contains("<queries>"))
        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("fun onBrowserOpenFailed()"))
        assertTrue(vm.contains("BROWSER_OPEN_FAILED_MESSAGE"))
        // Linked wallet skips the Choose wallet dialog, straight
        // to the link page, from home chip and wallet alike.
        val connect = vm.substringAfter("fun requestWalletConnect")
            .substringBefore("private fun startWalletConnect")
        // v1.1.77: the state table decides. Linked and
        // unreachable-known relink at once; only no known
        // wallet shows the choice.
        assertTrue(connect.contains("WalletSurface.WALLET_CONNECT"))
        assertTrue(connect.contains("WalletAction.CHOOSE_WALLET"))
        assertTrue(connect.indexOf("WalletAction.CHOOSE_WALLET") < connect.indexOf("_walletChoice.value = true"))
        // Home and wallet both show the failure where tapped.
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("link.isError && link.message != null"))
        assertTrue(screens.contains("link.message != null && !link.setupNeeded"))
    }

    // ---- Crypto list: live only, deduped, ending soon first ----

    @Test fun closedExpiredResolvedAndClosedHundredZeroLeaveList() {
        val now = 1_000_000L
        val live = market("live", "BNB Up or Down - 1:20PM-1:25PM ET", now - 60, now + 240, 0.67)
        val expired = market("expired", "XRP Up or Down - 1:15PM-1:20PM ET", now - 600, now - 60, 1.0)
        // Closed 100c and closed 0c leave by the closed check,
        // not by price.
        val closed = market("closed", "Bitcoin Up or Down - x", now - 60, now + 240, 1.0, closed = true)
        val closedZero = market("closedzero", "Solana Up or Down - x", now - 60, now + 240, 0.0, closed = true)
        val resolved = market("resolved", "Ethereum Up or Down - x", now - 60, now + 240, 0.5, win = "Up")
        val statusClosed = market("st", "Hyperliquid Up or Down - x", now - 60, now + 240, 1.0, status = "closed")
        val out = cryptoMarkets(
            listOf(expired, closed, closedZero, resolved, statusClosed, live), now
        )
        assertEquals(listOf("live"), out.map { it.id })
        assertFalse(isLiveMarket(expired, now))
        assertFalse(isLiveMarket(closed, now))
        assertFalse(isLiveMarket(statusClosed, now))
        assertTrue(isLiveMarket(live, now))
    }

    @Test fun activeExtremePriceStaysVisible() {
        val now = 1_000_000L
        // Price alone never hides an active market.
        val low = market("low", "Bitcoin Up or Down - x", now - 60, now + 240, 0.004)
        val high = market("high", "Ethereum Up or Down - x", now - 60, now + 240, 0.996)
        assertTrue(isLiveMarket(low, now))
        assertTrue(isLiveMarket(high, now))
        val out = cryptoMarkets(listOf(high, low), now)
        assertEquals(listOf("low", "high"), out.map { it.id })
    }

    @Test fun exactDuplicatesCollapseDistinctWindowsStrikesAndEndsStay() {
        val now = 1_000_000L
        // The duplicate BNB rows in the video were a closed
        // 100c/0c window beside the live 67c/33c window. The
        // closed filter removes the closed row; live windows
        // that merely share an asset or an end both stay.
        val closedBnb = market(
            "bnbclosed", "BNB Up or Down - 1:20PM-1:25PM ET",
            now - 360, now + 300, 1.0, closed = true
        )
        val bnb15 = market("bnb15", "BNB Up or Down - 1:15PM-1:30PM ET", now - 600, now + 300, 0.40)
        val bnb5 = market("bnb5", "BNB Up or Down - 1:25PM-1:30PM ET", now - 60, now + 300, 0.67)
        val bnb5Dup = market("bnb5", "BNB Up or Down - 1:25PM-1:30PM ET", now - 60, now + 300, 0.67)
        val bnbNext = market("bnbnext", "BNB Up or Down - 1:30PM-1:35PM ET", now + 300, now + 600, 0.52)
        val strike900 = market("bnb900", "BNB above 900 on December 27", now - 3600, now + 300, 0.61)
        val strike950 = market("bnb950", "BNB above 950 on December 27", now - 3600, now + 300, 0.22)
        val out = cryptoMarkets(
            listOf(bnb15, bnb5Dup, bnbNext, closedBnb, strike950, bnb5, strike900), now
        )
        // One bnb5 row. The 15 minute window and both strikes
        // are distinct markets and stay. v1.1.78: the next
        // window has not started, so it leaves the live list
        // and reads Opens soon instead of live.
        assertEquals(
            listOf("bnb15", "bnb5", "bnb900", "bnb950"),
            out.map { it.id }
        )

        // No id: exact normalized title plus end collapses, a
        // different end stays.
        val blank = market("", "XRP Up or Down - 1:25PM-1:30PM ET", now - 60, now + 120, 0.55)
        val blankDup = market("", "  xrp   up or down - 1:25pm-1:30pm et ", now - 60, now + 120, 0.55)
        val blankLater = market("", "XRP Up or Down - 1:25PM-1:30PM ET", now - 60, now + 420, 0.55)
        val blankOut = cryptoMarkets(listOf(blank, blankDup, blankLater), now)
        // v1.1.78: the later end is the next window, not yet
        // open, so only the open window stays in the live list.
        assertEquals(listOf(now + 120), blankOut.map { it.end })

        // Distinct ids are distinct markets, even at one title
        // and end.
        val sameTitleA = market("a", "XRP Up or Down - 1:25PM-1:30PM ET", now - 60, now + 120, 0.55)
        val sameTitleB = market("b", "XRP Up or Down - 1:25PM-1:30PM ET", now - 60, now + 120, 0.55)
        assertEquals(
            listOf("a", "b"),
            cryptoMarkets(listOf(sameTitleA, sameTitleB), now).map { it.id }
        )
    }

    // ---- Sports: closed events and unpriced groups leave ----

    @Test fun closedNotStartedEventLeavesList() {
        val now = 1_000_000L
        // Live feed shape 2026-12-27: not_started with closed=true.
        val dto = SportsEventDto(
            eventId = "e1", title = "Dota 2: A vs B", live = false,
            ended = false, closed = true, active = true,
            matchStatus = "not_started"
        )
        val event = dto.toSportsEvent()!!
        assertTrue(event.closed)
        assertFalse(sportsEventVisible(event, now))
        val open = SportsEvent(
            id = "e2", title = "Dota 2: A vs B", teamNames = listOf("A", "B"),
            startSec = now - 600, live = true, ended = false, matchStatus = "in_progress"
        )
        assertTrue(sportsEventVisible(open, now))
        // Stale live: started over 6 hours ago.
        assertFalse(sportsEventVisible(open.copy(startSec = now - 7 * 3600), now))
    }

    @Test fun scheduledSportsStayVisibleStaleOnlyHidesInProgress() {
        val now = 1_000_000L
        fun event(status: String, startSec: Long, live: Boolean = false) = SportsEvent(
            id = "e-$status-$startSec", title = "A vs B",
            teamNames = listOf("A", "B"), startSec = startSec,
            live = live, ended = false, matchStatus = status
        )
        // Scheduled and not started events stay in the list.
        assertTrue(sportsEventVisible(event("scheduled", now + 3600), now))
        assertTrue(sportsEventVisible(event("not_started", now + 3600), now))
        // The stale rule hides only in-progress or live events
        // started over 6 hours ago. A scheduled or not started
        // event with an old start time is not hidden by it.
        assertTrue(sportsEventVisible(event("scheduled", now - 7 * 3600), now))
        assertTrue(sportsEventVisible(event("not_started", now - 7 * 3600), now))
        assertFalse(sportsEventVisible(event("in_progress", now - 7 * 3600, live = true), now))
        assertFalse(sportsEventVisible(event("live", now - 7 * 3600, live = true), now))
        // In progress inside 6 hours stays.
        assertTrue(sportsEventVisible(event("in_progress", now - 3600, live = true), now))
    }

    @Test fun noPriceYetSportsGroupsLeaveDetail() {
        val now = 1_000_000L
        fun sm(id: String, heading: String, prices: List<Double?>) = SportsMarket(
            id = id, eventId = "e1", heading = heading, type = "totals",
            closed = false,
            rows = prices.mapIndexed { i, p -> SportsPriceRow("row$i", p, "tok$i") },
            acceptingOrders = true, endSec = now + 3600, enableOrderBook = true
        )
        val totals = sm("t1", "O/U 3.5 Games", listOf(null, null))
        val finishedMap = sm("t2", "Map 1 Winner", listOf(0.999, 0.001))
        val winner = sm("t3", "Match Winner", listOf(0.55, 0.49))
        val onePriced = sm("t4", "O/U 4.5 Games", listOf(0.60, null))
        val out = sportsOpenMarkets(listOf(totals, finishedMap, winner, onePriced), now)
        assertEquals(listOf("t3", "t4"), out.map { it.id })
    }

    // ---- Detail, watchlist, Live colour ----

    @Test fun closedDetailHidesBookChartAndTrade() {
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        val detail = screens.substringAfter("fun MarketDetailScreen")
            .substringBefore("fun WalletScreen")
        assertTrue(detail.contains("if (marketClosed) {"))
        assertTrue(detail.contains("Text(\"Closed\""))
        assertTrue(detail.contains("\"This market has closed. Live markets are in the list.\""))
        // Order book and chart sit in the open branch only.
        assertTrue(detail.indexOf("if (marketClosed)") < detail.indexOf("OrderBookTable("))
        assertTrue(detail.indexOf("} else {") < detail.indexOf("OrderBookTable("))
        // Chart unavailable carries a retry and needs a real fail.
        assertTrue(detail.contains("detail.chartFailed"))
        assertTrue(detail.contains("vm.loadDetail(marketId)"))
        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("val chartFailed: Boolean = false"))
        assertTrue(vm.contains("chartFailed = loadedChart == null"))
    }

    @Test fun watchlistCenteredAndLiveGreen() {
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("horizontalAlignment = Alignment.CenterHorizontally"))
        assertTrue(screens.contains("Text(a.asset"))
        assertTrue(screens.contains("textAlign = TextAlign.Center"))
        // Live label is the green live colour, never red ask.
        // v1.1.77: a checked unpriced live event reads
        // "No prices yet" in grey instead of Live.
        assertTrue(screens.contains("noPricesLabel ?: \"Live\""))
        assertTrue(screens.contains("color = if (noPricesLabel != null) c.grey else c.live"))
        assertFalse(screens.contains("color = if (noPricesLabel != null) c.grey else c.ask"))
        assertFalse(screens.contains("Text(\"Live\", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = c.ask"))
        // Green channel dominates: it is green, not red.
        assertTrue(LiveGreen.green > LiveGreen.red)
        assertTrue(LiveGreen.green > LiveGreen.blue)
        val theme = mainFile("java/xyz/prognoslabs/app/ui/Theme.kt")
        assertTrue(theme.contains("val live: Color = LiveGreen"))
        assertTrue(theme.contains("live = Lime"))
    }
}
