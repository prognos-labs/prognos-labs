package xyz.prognoslabs.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.prognoslabs.app.data.AuthState
import xyz.prognoslabs.app.data.BoardMe
import xyz.prognoslabs.app.data.BoardRow
import xyz.prognoslabs.app.data.LeaderboardData
import xyz.prognoslabs.app.data.MicPosition
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.HomeState
import xyz.prognoslabs.app.ui.LeaderboardUiState

/**
 * v1.1.52 visual proof: exactly one mic at a time (Daniel,
 * 2026-12-08), the tab bar reading Home, Markets, Voice,
 * Portfolio, Wallet, and the quiet board freshness wording.
 * Screenshots land in build/mic-shots through the same decor
 * draw the points build used.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MicPlacementUiRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun vm(): AppViewModel =
        ViewModelProvider(composeRule.activity)[AppViewModel::class.java]

    @Suppress("UNCHECKED_CAST")
    private fun <T> setPrivateFlow(owner: Any, fieldName: String, value: T) {
        val field = owner.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        val flow = field.get(owner) as MutableStateFlow<T>
        flow.value = value
    }

    private fun signIn() {
        composeRule.waitForIdle()
        val authStoreField = AppViewModel::class.java.getDeclaredField("authStore")
        authStoreField.isAccessible = true
        val authStore = authStoreField.get(vm())
        setPrivateFlow<AuthState>(
            authStore, "_state",
            AuthState(
                loading = false, loggedIn = true, name = "Daniel O",
                email = "daniel@example.com", createdAtEpochSec = 1796083200L
            )
        )
        setPrivateFlow(
            vm(), "_home",
            HomeState(
                loading = false,
                lastUpdatedMs = System.currentTimeMillis(),
                markets = listOf(
                    Market(
                        id = "btc-5m", question = "Bitcoin up in 5 min", status = "open",
                        closed = false, start = 0, end = 0, volume = null, vol24 = null,
                        last = null, bid = null, ask = null, p0 = 0.54, p1 = 0.46,
                        outcomes = listOf(Outcome("Yes", "tok-up"), Outcome("No", "tok-down")),
                        tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null
                    )
                )
            )
        )
        composeRule.waitForIdle()
    }

    private fun board(updatedAtEpochSec: Long): LeaderboardData = LeaderboardData(
        day = "2026-12-08",
        updatedAtEpochSec = updatedAtEpochSec,
        empty = false,
        winners = listOf(
            BoardRow(1, "Northline", 84.20, 18.4, tied = false, you = false),
            BoardRow(2, "Kemi Trades", 61.75, 12.1, tied = false, you = false),
            BoardRow(3, "Quiet Bid", 42.10, 9.6, tied = true, you = false),
            BoardRow(3, "Samuel O", 42.10, 9.6, tied = true, you = false),
            BoardRow(5, "Daniel O", 28.40, 6.2, tied = false, you = true)
        ),
        losers = listOf(
            BoardRow(1, "David K", -52.30, -14.2, tied = false, you = false),
            BoardRow(2, "Mariam", -38.90, -10.5, tied = false, you = false),
            BoardRow(3, "Tobi Fx", -27.15, -8.1, tied = false, you = false),
            BoardRow(4, "Lena M", -19.60, -5.4, tied = false, you = false),
            BoardRow(5, "Chidi E", -12.45, -3.9, tied = false, you = false)
        ),
        me = BoardMe(pnl = 28.40, pnlPct = 6.2, rank = 5, side = "winners", inTop = true)
    )

    private fun setBoard(state: LeaderboardUiState) {
        setPrivateFlow(vm(), "_leaderboard", state)
        composeRule.waitForIdle()
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        val decor = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(
            decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        composeRule.runOnIdle {
            decor.draw(android.graphics.Canvas(bitmap))
        }
        val dir = File("build/mic-shots")
        dir.mkdirs()
        val out = File(dir, name)
        FileOutputStream(out).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue("Screenshot $name was not written", out.isFile && out.length() > 0)
    }

    /** The one visible mic and where it sits: top half or bottom. */
    private fun onlyMicIsInHeader(): Boolean {
        val nodes = composeRule.onAllNodesWithContentDescription("Voice trading")
            .fetchSemanticsNodes()
        assertEquals("Exactly one mic shows", 1, nodes.size)
        val decorHeight = composeRule.activity.window.decorView.height
        return nodes[0].boundsInRoot.top < decorHeight / 2f
    }

    @Test
    fun oneMicAtATimeWithShots() {
        signIn()
        // Default placement: Tab bar.
        composeRule.waitUntil(timeoutMillis = 5000) {
            vm().micPosition.value == MicPosition.TAB_BAR
        }

        // Home, Tab bar placement: the centred mic is the one
        // mic, and the tabs read Home, Markets, Portfolio,
        // Wallet around the Voice slot.
        assertTrue("Tab bar placement puts the mic in the bar", !onlyMicIsInHeader())
        for (tab in listOf("Home", "Markets", "Portfolio", "Wallet")) {
            composeRule.onNodeWithContentDescription(tab).assertIsDisplayed()
        }
        assertTrue(
            "No Dashboard label remains",
            composeRule.onAllNodesWithText("Dashboard").fetchSemanticsNodes().isEmpty()
        )
        capture("mic-tabbar-home.png")
        capture("tabbar-home-label.png")

        // Markets, Tab bar placement: one mic, in the bar; the
        // markets freshness line is fresh too.
        composeRule.onNodeWithContentDescription("Markets").performClick()
        composeRule.waitForIdle()
        assertTrue("Tab bar placement puts the mic in the bar", !onlyMicIsInHeader())
        composeRule.onNodeWithText("Updated just now").assertIsDisplayed()
        capture("mic-tabbar-market.png")

        // Market detail has no tab bar: its header mic is the
        // one mic in both placements. The live refresh may have
        // replaced the sample markets by now, so set them again
        // right before opening the row.
        setPrivateFlow(
            vm(), "_home",
            HomeState(
                loading = false,
                lastUpdatedMs = System.currentTimeMillis(),
                markets = listOf(
                    Market(
                        id = "btc-5m", question = "Bitcoin up in 5 min", status = "open",
                        closed = false, start = 0, end = 0, volume = null, vol24 = null,
                        last = null, bid = null, ask = null, p0 = 0.54, p1 = 0.46,
                        outcomes = listOf(Outcome("Yes", "tok-up"), Outcome("No", "tok-down")),
                        tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null
                    )
                )
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bitcoin up in 5 min").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue("Market detail keeps its header mic", onlyMicIsInHeader())
        capture("mic-tabbar-market-detail.png")
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        // Settings: the toggle shows both choices and switching
        // works from the row itself. Home is still at the top,
        // so the avatar is on screen.
        composeRule.onNodeWithContentDescription("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("D").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Microphone position").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tab bar").assertIsDisplayed()
        composeRule.onNodeWithText("Header").assertIsDisplayed()
        composeRule.onNodeWithText("Header").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            vm().micPosition.value == MicPosition.HEADER
        }
        composeRule.onNodeWithText("Tab bar").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            vm().micPosition.value == MicPosition.TAB_BAR
        }
        composeRule.onNodeWithText("Header").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            vm().micPosition.value == MicPosition.HEADER
        }
        capture("mic-settings.png")
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        // Header placement: the header mic is the one mic and
        // the tab bar carries no mic.
        assertTrue("Header placement puts the mic in the header", onlyMicIsInHeader())
        capture("mic-header-home.png")

        composeRule.onNodeWithContentDescription("Markets").performClick()
        composeRule.waitForIdle()
        assertTrue("Header placement puts the mic in the header", onlyMicIsInHeader())
        capture("mic-header-market.png")

        // Board freshness: fresh reads "Updated just now"; an
        // hour old reads the plain warning.
        composeRule.onNodeWithContentDescription("Home").performClick()
        composeRule.waitForIdle()
        val nowSec = System.currentTimeMillis() / 1000
        // A live refresh can replace the sample board; re-set
        // until the sample sticks.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            setBoard(LeaderboardUiState.Content(board(nowSec)))
            composeRule.onAllNodesWithText("WINNERS").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Daily PnL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Updated just now").assertIsDisplayed()
        capture("board-status-fresh.png")

        composeRule.waitUntil(timeoutMillis = 15_000) {
            setBoard(LeaderboardUiState.Content(board(nowSec - 3600)))
            composeRule.onAllNodesWithText("Board may be out of date")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Board may be out of date").assertIsDisplayed()
        capture("board-status-stale.png")

        // Leave the default behind for any later test.
        vm().setMicPosition(MicPosition.TAB_BAR)
        composeRule.waitUntil(timeoutMillis = 5000) {
            vm().micPosition.value == MicPosition.TAB_BAR
        }
    }
}
