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
import java.io.File
import java.io.FileOutputStream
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
import xyz.prognoslabs.app.data.MarketCategory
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

    private fun forceLight() {
        // Let a saved dark setting arrive, then turn it off.
        repeat(20) {
            composeRule.waitForIdle()
            if (vm().darkMode.value) {
                vm().setDarkMode(false)
                composeRule.waitUntil(timeoutMillis = 15_000) { !vm().darkMode.value }
                return
            }
            Thread.sleep(100)
        }
        assertFalse("D3 screenshots must be light", vm().darkMode.value)
    }

    private fun setAuth(loggedIn: Boolean) {
        val field = AppViewModel::class.java.getDeclaredField("authStore")
        field.isAccessible = true
        setFlow(
            field.get(vm()), "_state",
            AuthState(
                loading = false, loggedIn = loggedIn, name = "Daniel O",
                email = "daniel@example.com", createdAtEpochSec = 1796083200L
            )
        )
    }

    private fun market() = Market(
        id = "btc-5m", question = "Bitcoin up in 5 min", status = "open",
        closed = false, start = nowSec - 60, end = nowSec + 3600,
        volume = null, vol24 = null, last = null, bid = null, ask = null,
        p0 = 0.62, p1 = 0.38,
        outcomes = listOf(Outcome("Up", "tok-up"), Outcome("Down", "tok-down")),
        tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null
    )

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

    /**
     * Click a header or tab node after reseeding the fixture.
     * Background auth and trading refresh can overwrite the
     * seeded logged-in state after the wallet shot, which
     * removes the Home header icons before the tap. Reseed
     * auth and data until the node exists, then click it.
     * A node that never appears still fails in clickDesc.
     */
    private fun clickDescReseeded(description: String) {
        repeat(40) {
            setAuth(loggedIn = true)
            seed()
            composeRule.waitForIdle()
            if (composeRule.onAllNodesWithContentDescription(description)
                    .fetchSemanticsNodes().isNotEmpty()
            ) {
                clickDesc(description)
                return
            }
            Thread.sleep(150)
        }
        clickDesc(description)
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

    @Test fun lightD3AllScreens() {
        forceLight()
        setAuth(loggedIn = false)
        assertText("Trade by voice")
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

        // Market detail.
        seed()
        clickText("Bitcoin up in 5 min")
        seed()
        assertText("Bitcoin up in 5 min")
        capture("d3-light-detail.png")
        clickDesc("Back")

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
        vm().setMarketCategory(MarketCategory.SPORTS)
        composeRule.waitUntil(timeoutMillis = 15_000) { vm().marketCategory.value == MarketCategory.SPORTS }
        composeRule.waitForIdle()
        // Reseed after navigation: the background trading refresh
        // can overwrite the fixture state, which would turn the
        // Place button into Connect wallet. Selected event and
        // basket are reseeded too, so the slip under test is the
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
        assertText("Your money")
        capture("d3-light-wallet.png")

        // Notifications and Settings from Home header. Reseed
        // before each tap: background refresh can overwrite
        // the fixture after the wallet shot (CI336 timeout
        // in clickDesc, no notifications shot written).
        clickDescReseeded("Home")
        assertText("Prognos Labs")
        clickDescReseeded("Notifications")
        assertText("Notifications")
        capture("d3-light-notifications.png")
        clickDesc("Back")

        clickDescReseeded("Settings")
        assertText("Settings")
        capture("d3-light-settings.png")
        clickDesc("Back")

        // Withdraw and Move USDT.
        setAuth(loggedIn = true)
        seed()
        setFlow(vm(), "_money", MoneyFlowState(transferBalances = TransferBalances(1240.50, 300.0, 1540.50)))
        setFlow(vm(), "_moneyScreen", "withdraw")
        composeRule.waitForIdle()
        assertText("Withdraw")
        capture("d3-light-withdraw.png")

        setFlow(vm(), "_moneyScreen", "transfer")
        composeRule.waitForIdle()
        assertText("Move USDT")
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
