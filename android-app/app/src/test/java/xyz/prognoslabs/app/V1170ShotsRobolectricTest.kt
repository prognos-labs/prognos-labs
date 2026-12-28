package xyz.prognoslabs.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.prognoslabs.app.data.AuthState
import xyz.prognoslabs.app.data.DisplayCurrency
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.MicPosition
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.TransferBalances
import xyz.prognoslabs.app.model.BasketPick
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.model.TickerAsset
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.DetailState
import xyz.prognoslabs.app.ui.HomeState
import xyz.prognoslabs.app.ui.MoneyFlowState
import xyz.prognoslabs.app.ui.SportsState

/**
 * Light D3 screenshots, all screens, real MainActivity at 390dp.
 * Dark is forced off first: a dark setting left by another test
 * made the first v1.1.70 renders dark, not D3 light sheet.
 * Files land in build/v1159-shots so the existing CI screenshot
 * artefact uploads them with no workflow change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1170ShotsRobolectricTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val address = "0x1234567890abcdef1234567890abcdef12345678"
    private val nowSec = System.currentTimeMillis() / 1000

    private fun vm(): AppViewModel =
        ViewModelProvider(composeRule.activity)[AppViewModel::class.java]

    @Suppress("UNCHECKED_CAST")
    private fun <T> setFlow(owner: Any, fieldName: String, value: T) {
        val field = owner.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        (field.get(owner) as MutableStateFlow<T>).value = value
        composeRule.waitForIdle()
    }

    /**
     * Deterministic fixture (CI335 to CI337 timeouts): the
     * ViewModel init starts auth restore, a cached-data load,
     * refreshAll, a 30s refresh loop, a 10s ticker loop and a
     * 1s clock. Any of them can overwrite seeded state mid
     * test; auth flipping to logged out disposes the whole
     * nav host, so header nodes vanish and taps time out.
     * Cancel the ViewModel scope job itself, not just its
     * children: every later viewModelScope.launch (dashboard
     * entry, detail polling, sports refresh, money refresh)
     * is then cancelled before its body runs, so no
     * background writer can touch seeded state again.
     * Composition effects and navigation stay alive.
     * Derived stateIn flows freeze with the scope, so the
     * test seeds them directly below.
     */
    private fun freezeBackground() {
        vm().viewModelScope.coroutineContext[Job]?.cancel()
        composeRule.waitForIdle()
        // Pin derived flows to known values: a saved setting
        // from another test must not change these shots.
        setDerived("darkMode", false)
        setDerived("displayCurrency", DisplayCurrency.USD)
        setDerived("micPosition", MicPosition.TAB_BAR)
        setDerived("alertsEnabled", true)
        setDerived("defaultTradeAmount", "10.00")
        setDerived("marketCategory", MarketCategory.SPORTS)
    }

    /**
     * Seed a stateIn-derived flow on the ViewModel directly.
     * stateIn returns a read-only wrapper around the mutable
     * flow, so reflect to the inner MutableStateFlow. The
     * upstream collector is frozen, so the seeded value
     * cannot be overwritten. Fails loudly if the wrapper
     * shape ever changes, never silently.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> setDerived(fieldName: String, value: T) {
        val field = AppViewModel::class.java.getDeclaredField(fieldName)
        field.isAccessible = true
        val raw = field.get(vm())
        val target = if (raw is MutableStateFlow<*>) {
            raw
        } else {
            raw.javaClass.declaredFields.firstNotNullOfOrNull { inner ->
                inner.isAccessible = true
                inner.get(raw) as? MutableStateFlow<*>
            } ?: error("No inner MutableStateFlow in $fieldName: " + raw.javaClass.name)
        }
        (target as MutableStateFlow<T>).value = value
        composeRule.waitForIdle()
    }

    private fun forceLight() {
        // Scope is frozen: set the derived flow, not the store.
        setDerived("darkMode", false)
        assertFalse("D3 screenshots must be light", vm().darkMode.value)
    }

    private fun setAuth(loggedIn: Boolean) {
        val state = AuthState(
            loading = false, loggedIn = loggedIn, name = "Daniel O",
            email = "daniel@example.com", createdAtEpochSec = 1796083200L
        )
        val field = AppViewModel::class.java.getDeclaredField("authStore")
        field.isAccessible = true
        setFlow(field.get(vm()), "_state", state)
        // vm.auth is stateIn on the frozen scope: seed it too,
        // or App() never leaves the splash or auth screen.
        setDerived("auth", state)
    }

    private fun market(): Market {
        // Live shape, read at seed time: a 5 minute window that
        // started 60s ago and ends in 240s. The old fixture ended
        // in 3600s, so v1.1.78 correctly derived a future window
        // start, read it as upcoming, and hid it from live Crypto
        // (CI350 timeout waiting for the row). Server state,
        // window_start and accepting_orders pin the open window.
        val now = System.currentTimeMillis() / 1000
        return Market(
            id = "btc-5m", question = "Bitcoin up in 5 min", status = "open",
            closed = false, start = now - 60, end = now + 240,
            volume = null, vol24 = null, last = null, bid = null, ask = null,
            p0 = 0.62, p1 = 0.38,
            outcomes = listOf(Outcome("Up", "tok-up"), Outcome("Down", "tok-down")),
            tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null,
            state = "open", windowStart = now - 60, acceptingOrders = true
        )
    }

    private fun event() = SportsEvent(
        id = "evt-1", title = "Premier League",
        teamNames = listOf("Arsenal", "Chelsea"),
        startSec = nowSec - 600, live = true, ended = false,
        matchStatus = "in_progress"
    )

    private fun seed() {
        setFlow(
            vm(), "_home",
            HomeState(
                loading = false, lastUpdatedMs = System.currentTimeMillis(),
                markets = listOf(market()),
                ticker = listOf(
                    TickerAsset("BTC", "Bitcoin", 97500.0, 2.4),
                    TickerAsset("ETH", "Ethereum", 3400.0, 1.2),
                    TickerAsset("SOL", "Solana", 210.0, -0.8)
                )
            )
        )
        setFlow(
            vm(), "_sports",
            SportsState(loading = false, events = listOf(event()), lastUpdatedMs = System.currentTimeMillis())
        )
        setFlow(vm(), "_tradingState", TradingState.Ready(address))
        setFlow(vm(), "_balance", 1240.50)
        setFlow(vm(), "_vaultBalance", 300.0)
        setFlow(vm(), "_tradingDataLoaded", true)
    }

    private fun scrollIntoView(node: SemanticsNodeInteraction) {
        // performScrollTo scrolls the closest ancestor carrying
        // SemanticsActions.ScrollBy and throws when none exists.
        // Scroll only when such an ancestor exists. A below-fold
        // label with no scroll parent still fails assertIsDisplayed
        // in the caller, so nothing is hidden.
        var target: SemanticsNode? = node.fetchSemanticsNode()
        while (target != null &&
            !target.config.contains(SemanticsActions.ScrollBy)
        ) {
            target = target.parent
        }
        if (target != null) {
            node.performScrollTo()
        }
    }

    private fun assertText(text: String, exact: Boolean = false) {
        // Wait for the label, scroll it into view, then prove it
        // is displayed. A label below the fold is not a timeout.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText(text, substring = !exact)
                .fetchSemanticsNodes().isNotEmpty()
        }
        scrollIntoView(
            composeRule.onAllNodesWithText(text, substring = !exact)[0]
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(text, substring = !exact)[0]
            .assertIsDisplayed()
    }

    private fun clickDesc(description: String) {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithContentDescription(description)
                .fetchSemanticsNodes().isNotEmpty()
        }
        scrollIntoView(
            composeRule.onAllNodesWithContentDescription(description)[0]
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription(description)[0]
            .performClick()
        composeRule.waitForIdle()
    }

    private fun clickText(text: String) {
        assertText(text)
        composeRule.onAllNodesWithText(text, substring = true)[0]
            .performClick()
        composeRule.waitForIdle()
    }

    private fun capture(name: String) {
        assertFalse("D3 screenshots must stay light", vm().darkMode.value)
        composeRule.waitForIdle()
        val decor = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(
            decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        composeRule.runOnIdle { decor.draw(android.graphics.Canvas(bitmap)) }
        val dir = File("build/v1159-shots")
        dir.mkdirs()
        val out = File(dir, name)
        FileOutputStream(out).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue("Screenshot $name was not written", out.isFile && out.length() > 0)
    }

    /** Full title inside the root, not clipped to Prog. */
    private fun assertTitleFits() {
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("Prognos Labs")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("title left inside root", title.left >= root.left - 1f)
        assertTrue("title right inside root", title.right <= root.right + 1f)
        assertTrue(
            "title not clipped: width " + title.width + " of root " + root.width,
            title.width > root.width * 0.28f
        )
    }

    private fun startLoggedIn() {
        freezeBackground()
        forceLight()
        setAuth(loggedIn = true)
        seed()
        assertText("Prognos Labs")
    }

    // CI338: one long flow timed out after Wallet (line 209
    // assertText wait). Split into independent tests: each gets
    // a fresh activity and ViewModel, seeds its own screens
    // directly, and keeps every capture and assert. No screen
    // depends on navigation state left by an earlier screen.
    @Test fun lightD3LoginHomeSportsCryptoDetail() {
        freezeBackground()
        forceLight()
        setAuth(loggedIn = false)
        assertText("Prognos Labs")
        capture("d3-light-login.png")

        setAuth(loggedIn = true)
        seed()
        assertText("Prognos Labs")
        assertTitleFits()
        capture("d3-light-home.png")

        // D3 tabs: Sports, then Crypto.
        clickDesc("Sports")
        seed()
        assertText("Arsenal")
        capture("d3-light-sports.png")

        clickDesc("Crypto")
        seed()
        assertText("Bitcoin up in 5 min")
        capture("d3-light-crypto.png")

        // Market detail. loadDetail runs on the frozen scope,
        // so seed the detail state directly after the tap.
        seed()
        clickText("Bitcoin up in 5 min")
        seed()
        setFlow(vm(), "_detail", DetailState(loading = false, market = market()))
        assertText("Bitcoin up in 5 min")
        capture("d3-light-detail.png")
        clickDesc("Back")
    }

    @Test fun lightD3SlipTokensWallet() {
        startLoggedIn()
        // Slip: sports detail with one pick in the basket.
        val sportsMarket = SportsMarket(
            id = "mkt-1", eventId = "evt-1", heading = "Match winner",
            type = "moneyline", closed = false,
            rows = listOf(
                SportsPriceRow("Arsenal", 0.62, "tok-ars"),
                SportsPriceRow("Chelsea", 0.38, "tok-che")
            ),
            acceptingOrders = true, endSec = nowSec + 7200,
            enableOrderBook = true
        )
        setFlow(
            vm(), "_sportsBasket",
            listOf(
                BasketPick(
                    eventId = "evt-1", eventLabel = "Arsenal vs Chelsea",
                    marketId = "mkt-1", marketHeading = "Match winner",
                    outcomeLabel = "Arsenal", tokenId = "tok-ars",
                    price = 0.62, marketEndSec = nowSec + 7200
                )
            )
        )
        setFlow(
            vm(), "_sports",
            SportsState(
                loading = false, events = listOf(event()),
                selected = event(), markets = listOf(sportsMarket),
                lastUpdatedMs = System.currentTimeMillis()
            )
        )
        // D3: Crypto tab forces crypto. Sports detail only
        // shows on the Sports tab, so tap it like a user.
        clickDesc("Sports")
        // setMarketCategory launches on the frozen scope and
        // would never land: seed the derived flow directly.
        setDerived("marketCategory", MarketCategory.SPORTS)
        composeRule.waitUntil(timeoutMillis = 15_000) { vm().marketCategory.value == MarketCategory.SPORTS }
        composeRule.waitForIdle()
        // Reseed after navigation so the slip under test is the
        // seeded one. seed() is not used here: it clears selected.
        setFlow(vm(), "_tradingState", TradingState.Ready(address))
        setFlow(vm(), "_balance", 1240.50)
        setFlow(
            vm(), "_sportsBasket",
            listOf(
                BasketPick(
                    eventId = "evt-1", eventLabel = "Arsenal vs Chelsea",
                    marketId = "mkt-1", marketHeading = "Match winner",
                    outcomeLabel = "Arsenal", tokenId = "tok-ars",
                    price = 0.62, marketEndSec = nowSec + 7200
                )
            )
        )
        setFlow(
            vm(), "_sports",
            SportsState(
                loading = false, events = listOf(event()),
                selected = event(), markets = listOf(sportsMarket),
                lastUpdatedMs = System.currentTimeMillis()
            )
        )
        assertText("Arsenal vs Chelsea")
        // No fresh full quote in the fixture, so Win is a dash.
        assertText("Total winning -", exact = true)
        // The slip Place button carries count and total stake:
        // basketPlaceLabel(1, 10.0). Exact Place only exists on
        // the slip bar, which hides while an event is selected.
        assertText("Place 1 trade 10 USDT", exact = true)
        capture("d3-light-slip.png")
        setFlow(vm(), "_sportsBasket", emptyList<BasketPick>())
        vm().closeSportsEvent()
        composeRule.waitForIdle()

        // Tokens terminal, from the Home entry (D3: no Tokens tab).
        clickDesc("Home")
        seed()
        clickDesc("Tokens")
        assertText("NEW / USDC")
        capture("d3-light-tokens.png")

        // Wallet.
        clickDesc("Wallet")
        seed()
        assertText("Wallet")
        capture("d3-light-wallet.png")
    }

    @Test fun lightD3NotificationsSettings() {
        // Fresh activity on Home: header taps cannot inherit
        // selected-event, basket or money state from Wallet.
        startLoggedIn()
        clickDesc("Notifications")
        assertText("Notifications")
        capture("d3-light-notifications.png")
        clickDesc("Back")

        clickDesc("Settings")
        assertText("Settings")
        capture("d3-light-settings.png")
        clickDesc("Back")
    }

    @Test fun lightD3WithdrawTransfer() {
        startLoggedIn()
        setFlow(vm(), "_money", MoneyFlowState(transferBalances = TransferBalances(1240.50, 300.0, 1540.50)))
        setFlow(vm(), "_moneyScreen", "withdraw")
        composeRule.waitForIdle()
        assertText("Withdraw")
        // Reseed: the screen entry effect can set a loading
        // flag synchronously; the frozen scope never clears it.
        setFlow(vm(), "_money", MoneyFlowState(transferBalances = TransferBalances(1240.50, 300.0, 1540.50)))
        capture("d3-light-withdraw.png")

        setFlow(vm(), "_moneyScreen", "transfer")
        composeRule.waitForIdle()
        assertText("Move USDT")
        setFlow(vm(), "_money", MoneyFlowState(transferBalances = TransferBalances(1240.50, 300.0, 1540.50)))
        capture("d3-light-transfer.png")
        setFlow<String?>(vm(), "_moneyScreen", null)
    }
}

/** Full Prognos Labs title fits the header at every phone width. */
abstract class V1170HeaderWidthTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test fun titleFits() {
        val vm = ViewModelProvider(composeRule.activity)[AppViewModel::class.java]
        val field = AppViewModel::class.java.getDeclaredField("authStore")
        field.isAccessible = true
        val store = field.get(vm)
        val stateField = store.javaClass.getDeclaredField("_state")
        stateField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (stateField.get(store) as MutableStateFlow<AuthState>).value = AuthState(
            loading = false, loggedIn = true, name = "Daniel O",
            email = "daniel@example.com", createdAtEpochSec = 1796083200L
        )
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Prognos Labs").fetchSemanticsNodes().isNotEmpty()
        }
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNodeWithText("Prognos Labs")
            .fetchSemanticsNode().boundsInRoot
        assertTrue("title left inside root", title.left >= root.left - 1f)
        assertTrue("title right inside root", title.right <= root.right + 1f)
        assertTrue(
            "title not clipped: width " + title.width + " of root " + root.width,
            title.width > root.width * 0.28f
        )
        // Wallet chip still present, in the lime strip.
        assertTrue(
            composeRule.onAllNodesWithText("Connect").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Link wallet").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("0x", substring = true).fetchSemanticsNodes().isNotEmpty()
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1170Header320Test : V1170HeaderWidthTest()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1170Header360Test : V1170HeaderWidthTest()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1170Header412Test : V1170HeaderWidthTest()
