package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.DEFAULT_WATCHLIST_ASSETS
import xyz.prognoslabs.app.data.MarketFilter
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.WalletAction
import xyz.prognoslabs.app.data.WalletSurface
import xyz.prognoslabs.app.data.balanceAsOfText
import xyz.prognoslabs.app.data.cryptoMarketsForAsset
import xyz.prognoslabs.app.data.filterMarkets
import xyz.prognoslabs.app.data.knownWalletAddress
import xyz.prognoslabs.app.data.marketInWatchlist
import xyz.prognoslabs.app.data.normalizeWatchlistAssets
import xyz.prognoslabs.app.data.pruneWatchlistIds
import xyz.prognoslabs.app.data.toggleWatchlistAsset
import xyz.prognoslabs.app.data.validatedWatchlistAssets
import xyz.prognoslabs.app.data.walletSurfaceDecision
import xyz.prognoslabs.app.data.watchlistTickerAssets
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.TickerAsset
import xyz.prognoslabs.app.model.sportsDetailEmptyText
import xyz.prognoslabs.app.model.sportsEventHasPricedMarket
import xyz.prognoslabs.app.model.sportsNoPricesLabel

/**
 * v1.1.77, Daniel video 2026-12-28: XRP and Ethereum cards
 * opened the same generic list, Edit did nothing, the
 * Watchlist tab was empty beside a full strip, Live now
 * matches opened on No live prices, and a linked wallet kept
 * reading Connect, Link wallet and Finish linking when one
 * check failed.
 */
class V1177Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    private val wallet = "0x216e95babd339a07ab020f448aea3911151677d9"
    private val otherWallet = "0x1111111111111111111111111111111111111111"
    private val now = 1_000_000L

    private fun market(
        id: String,
        question: String,
        end: Long,
        closed: Boolean = false
    ) = Market(
        id = id, question = question, status = "active", closed = closed,
        start = now - 60, end = end, volume = null, vol24 = null,
        last = null, bid = null, ask = null, p0 = 0.5, p1 = 0.5,
        outcomes = listOf(Outcome("Up", "t1"), Outcome("Down", "t2")),
        tags = emptyList(), desc = "", winOutcome = null
    )

    @Test fun version() {
        assertEquals("1.1.79", BuildConfig.VERSION_NAME)
        assertEquals(89, BuildConfig.VERSION_CODE)
    }

    // ---- One identity source ----

    @Test fun knownAddressIsPrimaryAndNotLinkedIgnoresStale() {
        assertEquals(wallet, knownWalletAddress(TradingState.Ready(wallet), otherWallet))
        assertEquals(wallet, knownWalletAddress(TradingState.Linked(wallet), otherWallet))
        assertEquals(
            wallet,
            knownWalletAddress(TradingState.Unreachable(wallet), otherWallet)
        )
        // Fallback only when the unreachable check has no address.
        assertEquals(
            otherWallet,
            knownWalletAddress(TradingState.Unreachable(null), otherWallet)
        )
        assertNull(knownWalletAddress(TradingState.Unreachable(null), null))
        assertNull(knownWalletAddress(TradingState.Unreachable("  "), ""))
        // Server says not linked: a stale saved address stays dead.
        assertNull(knownWalletAddress(TradingState.NotLinked, wallet))
    }

    // ---- State matrix: 5 states x 8 surfaces ----

    @Test fun stateMatrixEverySurface() {
        val states = listOf(
            TradingState.NotLinked,
            TradingState.Linked(wallet),
            TradingState.Unreachable(wallet),
            TradingState.Unreachable(null),
            TradingState.Ready(wallet)
        )
        // Every cell decides, with a label or a content action.
        for (state in states) {
            for (surface in WalletSurface.entries) {
                val d = walletSurfaceDecision(surface, state, wallet)
                assertTrue(
                    "$surface $state",
                    d.label.isNotBlank() || d.action == WalletAction.CONTENT
                )
            }
        }

        fun cell(surface: WalletSurface, state: TradingState) =
            walletSurfaceDecision(surface, state, wallet)

        // NotLinked, even with a stale saved address: link path.
        assertEquals("Connect", cell(WalletSurface.HOME_HEADER, TradingState.NotLinked).label)
        assertEquals("Link wallet", cell(WalletSurface.HOME_BALANCE, TradingState.NotLinked).label)
        assertEquals("Link wallet", cell(WalletSurface.REFERRAL, TradingState.NotLinked).label)
        assertEquals("Link wallet", cell(WalletSurface.POINTS, TradingState.NotLinked).label)
        assertEquals("Connect wallet", cell(WalletSurface.TRADE, TradingState.NotLinked).label)
        assertEquals("Connect wallet", cell(WalletSurface.BASKET, TradingState.NotLinked).label)
        assertEquals("Not linked", cell(WalletSurface.SETTINGS, TradingState.NotLinked).label)
        assertEquals(
            WalletAction.CHOOSE_WALLET,
            cell(WalletSurface.WALLET_CONNECT, TradingState.NotLinked).action
        )

        // Linked, no session yet: finish path, points unavailable.
        assertEquals("Link wallet", cell(WalletSurface.HOME_HEADER, TradingState.Linked(wallet)).label)
        assertEquals("Finish linking", cell(WalletSurface.HOME_BALANCE, TradingState.Linked(wallet)).label)
        assertEquals(WalletAction.RETRY, cell(WalletSurface.REFERRAL, TradingState.Linked(wallet)).action)
        assertEquals("Unavailable", cell(WalletSurface.POINTS, TradingState.Linked(wallet)).label)
        assertEquals("Link wallet", cell(WalletSurface.TRADE, TradingState.Linked(wallet)).label)
        assertEquals("Link wallet", cell(WalletSurface.BASKET, TradingState.Linked(wallet)).label)
        assertEquals(wallet, cell(WalletSurface.SETTINGS, TradingState.Linked(wallet)).label)
        assertEquals(
            WalletAction.RELINK,
            cell(WalletSurface.WALLET_CONNECT, TradingState.Linked(wallet)).action
        )

        // Unreachable with a known wallet: unavailable and retry
        // on Home, Points, Settings, Trade and Basket. Never
        // Link wallet, Finish linking or Connect there.
        val down = TradingState.Unreachable(wallet)
        assertEquals("Try again", cell(WalletSurface.HOME_HEADER, down).label)
        assertEquals(
            "Wallet linked, balance unavailable",
            cell(WalletSurface.HOME_BALANCE, down).label
        )
        assertEquals(
            "Referral unavailable. Check your connection.",
            cell(WalletSurface.REFERRAL, down).label
        )
        assertEquals("Unavailable", cell(WalletSurface.POINTS, down).label)
        assertEquals(
            "Wallet linked. Trading unavailable.",
            cell(WalletSurface.SETTINGS, down).label
        )
        for (surface in listOf(
            WalletSurface.HOME_HEADER, WalletSurface.HOME_BALANCE,
            WalletSurface.REFERRAL, WalletSurface.POINTS,
            WalletSurface.TRADE, WalletSurface.BASKET,
            WalletSurface.SETTINGS
        )) {
            val label = cell(surface, down).label
            assertFalse("$surface $label", label.contains("Link wallet"))
            assertFalse("$surface $label", label.contains("Finish linking"))
            assertFalse("$surface $label", label == "Connect")
            assertEquals("$surface", WalletAction.RETRY, cell(surface, down).action)
        }
        // Trade and Basket retry in the app, button enabled.
        for (surface in listOf(WalletSurface.TRADE, WalletSurface.BASKET)) {
            val d = cell(surface, down)
            assertEquals("Trading unavailable. Try again", d.label)
            assertTrue(d.enabled)
        }
        assertEquals(
            WalletAction.RELINK,
            cell(WalletSurface.WALLET_CONNECT, down).action
        )

        // Unreachable with no known wallet: no linked claim.
        val downUnknown = TradingState.Unreachable(null)
        assertEquals(
            "Connect",
            walletSurfaceDecision(WalletSurface.HOME_HEADER, downUnknown, null).label
        )
        assertEquals(
            "Balance unavailable",
            walletSurfaceDecision(WalletSurface.HOME_BALANCE, downUnknown, null).label
        )
        assertEquals(
            "Unavailable",
            walletSurfaceDecision(WalletSurface.SETTINGS, downUnknown, null).label
        )
        assertEquals(
            WalletAction.RETRY,
            walletSurfaceDecision(WalletSurface.TRADE, downUnknown, null).action
        )
        assertEquals(
            WalletAction.CHOOSE_WALLET,
            walletSurfaceDecision(WalletSurface.WALLET_CONNECT, downUnknown, null).action
        )

        // Ready: content, menu, trade and place.
        val ready = TradingState.Ready(wallet)
        assertEquals(WalletAction.OPEN_MENU, cell(WalletSurface.HOME_HEADER, ready).action)
        assertEquals(WalletAction.CONTENT, cell(WalletSurface.REFERRAL, ready).action)
        assertEquals(WalletAction.CONTENT, cell(WalletSurface.POINTS, ready).action)
        assertEquals(WalletAction.TRADE, cell(WalletSurface.TRADE, ready).action)
        assertEquals(WalletAction.PLACE, cell(WalletSurface.BASKET, ready).action)
        assertEquals(wallet, cell(WalletSurface.SETTINGS, ready).label)
        assertEquals(WalletAction.CONTENT, cell(WalletSurface.WALLET_CONNECT, ready).action)
    }

    @Test fun keptBalanceCarriesAsOfLabel() {
        assertNull(balanceAsOfText(null))
        assertNull(balanceAsOfText(0L))
        // Epoch start is 01:00 in Lagos.
        assertEquals("As of 01:00. May be out of date.", balanceAsOfText(1L))
    }

    // ---- Watchlist coins: default, edit, validation ----

    @Test fun watchlistDefaultsAndEditToggle() {
        assertEquals(listOf("BTC", "ETH", "XRP"), DEFAULT_WATCHLIST_ASSETS)
        assertEquals(DEFAULT_WATCHLIST_ASSETS, normalizeWatchlistAssets(null))
        // Removed every coin stays removed.
        assertEquals(emptyList<String>(), normalizeWatchlistAssets(emptyList()))
        assertEquals(
            listOf("ETH", "BTC"),
            normalizeWatchlistAssets(listOf(" eth ", "BTC", "ETH", ""))
        )
        val offered = listOf("BTC", "ETH", "XRP", "SOL", "DOGE")
        // Edit adds Solana at the end, removes Ethereum.
        assertEquals(
            listOf("BTC", "ETH", "XRP", "SOL"),
            toggleWatchlistAsset(DEFAULT_WATCHLIST_ASSETS, "SOL", offered)
        )
        assertEquals(
            listOf("BTC", "XRP"),
            toggleWatchlistAsset(DEFAULT_WATCHLIST_ASSETS, "ETH", offered)
        )
        // A coin the ticker does not offer cannot be added.
        assertEquals(
            DEFAULT_WATCHLIST_ASSETS,
            toggleWatchlistAsset(DEFAULT_WATCHLIST_ASSETS, "PEPE", offered)
        )
    }

    @Test fun persistedSymbolsValidateAgainstTicker() {
        val offered = listOf("BTC", "ETH", "SOL")
        // XRP dropped by the server: strip keeps the rest.
        assertEquals(
            listOf("BTC", "ETH"),
            validatedWatchlistAssets(listOf("BTC", "ETH", "XRP"), offered)
        )
        // Every pick dropped: default coins that still exist.
        assertEquals(
            listOf("BTC", "ETH"),
            validatedWatchlistAssets(listOf("XRP", "DOGE"), offered)
        )
        // Ticker not loaded yet: picks stay as saved.
        assertEquals(
            listOf("BTC", "XRP"),
            validatedWatchlistAssets(listOf("BTC", "XRP"), emptyList())
        )
        // Removed every coin stays removed, no default revival.
        assertEquals(
            emptyList<String>(),
            validatedWatchlistAssets(emptyList(), offered)
        )
    }

    @Test fun stripFollowsPickedOrderNotTickerOrder() {
        val ticker = listOf(
            TickerAsset("SOL", null, 100.0, 0.01),
            TickerAsset("XRP", null, 2.0, 0.02),
            TickerAsset("BTC", null, 65000.0, 0.03),
            TickerAsset("ETH", null, 2000.0, -0.01)
        )
        assertEquals(
            listOf("BTC", "ETH", "XRP"),
            watchlistTickerAssets(DEFAULT_WATCHLIST_ASSETS, ticker).map { it.asset }
        )
        assertEquals(
            listOf("SOL", "BTC"),
            watchlistTickerAssets(listOf("SOL", "BTC"), ticker).map { it.asset }
        )
        assertEquals(
            emptyList<String>(),
            watchlistTickerAssets(emptyList(), ticker).map { it.asset }
        )
    }

    // ---- Card tap: filtered list, open first, no deep link ----

    @Test fun cardTapFiltersToThatCoinOpenFirst() {
        val markets = listOf(
            market("xrp-late", "XRP Up or Down - 15 min", now + 900),
            market("eth-soon", "Ethereum Up or Down - 5 min", now + 300),
            market("xrp-soon", "XRP Up or Down - 5 min", now + 300),
            market("xrp-closed", "XRP Up or Down - old", now + 300, closed = true),
            market("xrp-ended", "XRP Up or Down - ended", now - 60),
            market("btc-soon", "Bitcoin Up or Down - 5 min", now + 300)
        )
        // XRP tap shows XRP only, soonest open window first.
        assertEquals(
            listOf("xrp-soon", "xrp-late"),
            cryptoMarketsForAsset(markets, "XRP", now).map { it.id }
        )
        // Ethereum tap shows Ethereum, not the same place.
        assertEquals(
            listOf("eth-soon"),
            cryptoMarketsForAsset(markets, "ETH", now).map { it.id }
        )
        assertEquals(
            emptyList<String>(),
            cryptoMarketsForAsset(markets, "SOL", now).map { it.id }
        )
    }

    // ---- Watchlist expiry: coin key survives the window ----

    @Test fun watchlistSurvivesWindowExpiryAndPrunesOldIds() {
        val thisWindow = market("xrp-1", "XRP Up or Down - 5 min", now + 300)
        val nextWindow = market("xrp-2", "XRP Up or Down - 5 min", now + 600)
        val picked = listOf("BTC", "ETH", "XRP")
        assertTrue(marketInWatchlist(thisWindow, picked))
        // New market id, same coin: still watched. The tab
        // cannot empty when the 5 minute window rolls.
        assertTrue(marketInWatchlist(nextWindow, picked))
        assertFalse(
            marketInWatchlist(
                market("sol-1", "Solana Up or Down - 5 min", now + 300),
                picked
            )
        )
        val tab = filterMarkets(
            listOf(nextWindow), "", MarketFilter.WATCHLIST, "all",
            picked.toSet(), emptyMap(), nowSec = now
        )
        assertEquals(listOf("xrp-2"), tab.map { it.id })
        // Old saved ids prune to live ones only.
        assertEquals(
            setOf("xrp-2"),
            pruneWatchlistIds(setOf("xrp-1", "xrp-2", "dead"), setOf("xrp-2"))
        )
        assertEquals(
            emptySet<String>(),
            pruneWatchlistIds(setOf("dead"), emptySet())
        )
    }

    // ---- Sports live with no prices ----

    private fun liveEvent(id: String) = SportsEvent(
        id = id, title = "Table Tennis: A vs B",
        teamNames = listOf("A", "B"), startSec = now - 600,
        live = true, ended = false, matchStatus = "in_progress"
    )

    private fun sportsMarket(
        id: String,
        price: Double?,
        closed: Boolean = false
    ) = SportsMarket(
        id = id, eventId = "e1", heading = "Winner", type = "moneyline",
        closed = closed,
        rows = listOf(SportsPriceRow("A", price, "tok-$id"))
    )

    @Test fun sportsUnpricedLiveIsLabelledNotNormal() {
        val event = liveEvent("e1")
        val unpriced = listOf(
            sportsMarket("m1", null),
            sportsMarket("m2", 0.999),
            sportsMarket("m3", 0.5, closed = true)
        )
        assertFalse(sportsEventHasPricedMarket(unpriced, now))
        assertFalse(sportsEventHasPricedMarket(emptyList(), now))
        assertEquals(
            "No prices yet",
            sportsNoPricesLabel(event, mapOf("e1" to false), now)
        )
        val priced = listOf(sportsMarket("m4", 0.55))
        assertTrue(sportsEventHasPricedMarket(priced, now))
        assertNull(sportsNoPricesLabel(event, mapOf("e1" to true), now))
        // Not checked yet: no label, no guess.
        assertNull(sportsNoPricesLabel(event, emptyMap(), now))
        // Not live: no label.
        val soon = event.copy(
            live = false, matchStatus = "not_started", startSec = now + 3600
        )
        assertNull(sportsNoPricesLabel(soon, mapOf("e1" to false), now))
        // Detail words are plain and specific.
        assertEquals(
            "No open markets for this match.",
            sportsDetailEmptyText(emptyList())
        )
        assertEquals(
            "This match has closed.",
            sportsDetailEmptyText(listOf(sportsMarket("m5", 0.5, closed = true)))
        )
        assertEquals(
            "No live prices for this match right now.",
            sportsDetailEmptyText(unpriced)
        )
    }

    // ---- Wiring guards ----

    @Test fun wiringWatchlistSportsAndRetry() {
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertFalse(screens.contains("home.ticker.take(3)"))
        assertTrue(screens.contains("watchlistTickerAssets(watchAssets, home.ticker)"))
        assertTrue(screens.contains("fun WatchlistEditDialog("))
        assertTrue(screens.contains("onOpenCryptoAsset(a.asset)"))
        assertTrue(screens.contains("\"No markets yet\""))
        assertTrue(screens.contains("actionLabel = \"Edit\""))
        assertTrue(screens.contains("sportsNoPricesLabel("))
        // Trade unreachable retries in the app.
        assertTrue(screens.contains("else -> vm.retryTrading()"))

        val sports = mainFile("java/xyz/prognoslabs/app/ui/SportsTrade.kt")
        assertFalse(sports.contains("openTradingSite"))
        assertTrue(sports.contains("vm.retryTrading()"))
        assertTrue(sports.contains("vm.retrySportsEvent()"))
        assertTrue(sports.contains("\"Trading unavailable. Try again\""))
        assertTrue(sports.contains("sportsDetailEmptyText(markets)"))

        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("fun probeLiveSportsPrices("))
        assertTrue(vm.contains("fun retrySportsEvent()"))
        assertTrue(vm.contains("watchlist.pruneLegacyIds(liveIds)"))
        assertTrue(vm.contains("fun toggleWatchAsset(asset: String)"))
        assertTrue(vm.contains("fun openCryptoAsset(asset: String)"))
        assertTrue(vm.contains("knownWalletAddress("))
        assertTrue(vm.contains("WalletSurface.POINTS"))
        assertTrue(vm.contains("keeps the last balance"))
        // Stored token no longer overrides the state table.
        val connect = vm.substringAfter("fun requestWalletConnect")
            .substringBefore("private fun startWalletConnect")
        assertFalse(connect.contains("tokens.linkedWallet"))

        val repo = mainFile("java/xyz/prognoslabs/app/data/Repository.kt")
        assertTrue(repo.contains("watchlist_assets"))
        assertTrue(repo.contains("pruneLegacyIds"))

        val main = mainFile("java/xyz/prognoslabs/app/MainActivity.kt")
        assertTrue(main.contains("onOpenCryptoAsset = { asset ->"))
        assertTrue(main.contains("vm.openCryptoAsset(asset)"))
    }
}
