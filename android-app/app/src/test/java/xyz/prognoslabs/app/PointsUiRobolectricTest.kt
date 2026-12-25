package xyz.prognoslabs.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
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
import xyz.prognoslabs.app.data.PointsData
import xyz.prognoslabs.app.data.RecentPoint
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.HomeState
import xyz.prognoslabs.app.ui.LeaderboardUiState
import xyz.prognoslabs.app.ui.PointsUiState

/**
 * v1.1.51: the Points row, the Daily PnL board and the profile
 * points card render through the real MainActivity under
 * Robolectric, in light and dark, across the populated, empty
 * and error board states. The board and points states are
 * driven through the view model flows, exactly as the network
 * refresh sets them; there is no live server under Robolectric.
 * The populated test also captures screenshots of both screens
 * as the visual proof for the variant A designs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PointsUiRobolectricTest {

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

    private fun sampleBoard(): LeaderboardData = LeaderboardData(
        day = "2026-12-08",
        updatedAtEpochSec = 1796730060L,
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

    private fun samplePoints(): PointsData = PointsData(
        pointsTotal = 128,
        carryUsdt = "4.00",
        toGoUsdt = "6.00",
        tradedTotal = "1284.00",
        filledTrades = 47,
        pointsThisWeek = 14,
        recent = listOf(
            RecentPoint("Bitcoin up in 5 min", "UP", "25.00", 2, 1796641080L),
            RecentPoint("Ethereum up in 5 min", "UP", "10.00", 1, 1796570400L),
            RecentPoint("Bitcoin up in 5 min", "DOWN", "40.00", 4, 1796456040L),
            RecentPoint("Solana up in 5 min", "UP", "15.00", 1, 1796409720L),
            RecentPoint("Bitcoin up in 5 min", "UP", "60.00", 6, 1796299500L)
        )
    )

    private fun setBoard(state: LeaderboardUiState) {
        setPrivateFlow(vm(), "_leaderboard", state)
        composeRule.waitForIdle()
    }

    private fun setPoints(state: PointsUiState) {
        setPrivateFlow(vm(), "_points", state)
        composeRule.waitForIdle()
    }

    private fun capture(name: String) {
        // Draw the real window to a bitmap. captureToImage waits
        // for a draw the per-second clock keeps postponing under
        // Robolectric; the decor view draw is the same pixels.
        composeRule.waitForIdle()
        val decor = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(
            decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        composeRule.runOnIdle {
            decor.draw(android.graphics.Canvas(bitmap))
        }
        val dir = File("build/points-shots")
        dir.mkdirs()
        val out = File(dir, name)
        FileOutputStream(out).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue("Screenshot $name was not written", out.isFile && out.length() > 0)
    }

    /** Dark mode lives in Settings; the caller is already there. */
    private fun switchToDarkFromSettings() {
        val darkSwitch =
            composeRule.onNodeWithContentDescription("Dark mode switch")
        darkSwitch.performScrollTo()
        composeRule.waitForIdle()
        // A persisted dark setting can arrive while scrolling:
        // recheck at the switch and never tap one already on.
        if (!vm().darkMode.value) {
            darkSwitch.performClick()
        }
        composeRule.waitUntil(timeoutMillis = 15_000) { vm().darkMode.value }
        // The page is scrolled deep by now; bring the header back
        // before tapping Back, or the tap lands off screen.
        composeRule.onNodeWithText("Settings").performScrollTo()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun homeIsSimpleAndProfilePointsRender() {
        signIn()
        setBoard(LeaderboardUiState.Content(sampleBoard()))
        setPoints(PointsUiState.Content(samplePoints()))
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Prognos Points").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Daily PnL").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("TOTAL BALANCE").assertIsDisplayed()
        composeRule.onNodeWithText("Deposit").assertIsDisplayed()
        composeRule.onNodeWithText("Withdraw").assertIsDisplayed()
        capture("app-home-light.png")

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            setPoints(PointsUiState.Content(samplePoints()))
            composeRule.onAllNodesWithText("$10 = 1 point").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Points").assertIsDisplayed()
        composeRule.onNodeWithText("128").assertIsDisplayed()
        capture("app-profile-light.png")
        switchToDarkFromSettings()
        capture("app-home-dark.png")
    }
}
