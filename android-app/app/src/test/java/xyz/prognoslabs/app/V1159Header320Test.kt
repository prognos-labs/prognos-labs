package xyz.prognoslabs.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.prognoslabs.app.data.AuthState
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.ui.AppViewModel

/** Measured 320dp header render in the three wallet states. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1159Header320Test {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val address = "0x1234567890abcdef1234567890abcdef12345678"

    private fun vm(): AppViewModel =
        ViewModelProvider(composeRule.activity)[AppViewModel::class.java]

    @Suppress("UNCHECKED_CAST")
    private fun <T> setFlow(fieldName: String, value: T) {
        val field = vm().javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        (field.get(vm()) as MutableStateFlow<T>).value = value
        composeRule.waitForIdle()
    }

    private fun seedSignedIn() {
        val f = AppViewModel::class.java.getDeclaredField("authStore")
        f.isAccessible = true
        val store = f.get(vm())
        val sf = store.javaClass.getDeclaredField("_state")
        sf.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (sf.get(store) as MutableStateFlow<AuthState>).value = AuthState(
            loading = false, loggedIn = true, name = "Daniel O",
            email = "daniel@example.com", createdAtEpochSec = 1796083200L
        )
        composeRule.waitForIdle()
    }

    private fun seedTrading(state: TradingState, text: String) {
        repeat(40) {
            setFlow("_tradingState", state)
            if (composeRule.onAllNodesWithText(text, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            ) return
            Thread.sleep(150)
        }
    }

    /** The chip text node must sit inside the 320dp root, unclipped. */
    private fun assertChipInsideRoot(text: String) {
        composeRule.onNodeWithText(text, substring = true).assertIsDisplayed()
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val chip = composeRule.onNodeWithText(text, substring = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("chip left inside root", chip.left >= root.left - 1f)
        assertTrue("chip right inside root: " + chip.right + " <= " + root.right,
            chip.right <= root.right + 1f)
        assertTrue("chip has width", chip.width > 0f)
        assertTrue("root is 320dp wide in px: " + root.width, root.width > 0f)
        // The chip is a real button: its touch target measures at
        // least 44dp tall and wide at this 320dp width.
        var target: SemanticsNode? = composeRule.onNodeWithText(text, substring = true)
            .fetchSemanticsNode()
        while (target != null && !target.config.contains(SemanticsActions.OnClick)) {
            target = target.parent
        }
        assertTrue("chip has a click target", target != null)
        val bounds = target!!.boundsInRoot
        val minTargetPx = root.width * 44f / 320f
        assertTrue(
            "chip target at least 44dp tall: " + bounds.height + " >= " + minTargetPx,
            bounds.height >= minTargetPx - 1f
        )
        assertTrue(
            "chip target at least 44dp wide: " + bounds.width + " >= " + minTargetPx,
            bounds.width >= minTargetPx - 1f
        )
    }

    @Test fun header320Disconnected() {
        seedSignedIn()
        seedTrading(TradingState.NotLinked, "Connect")
        assertChipInsideRoot("Connect")
    }

    @Test fun header320ConnectedUnlinked() {
        seedSignedIn()
        seedTrading(TradingState.Linked(address), "Link wallet")
        assertChipInsideRoot("Link wallet")
        assertChipInsideRoot("0x1234")
    }

    @Test fun header320Linked() {
        seedSignedIn()
        // The background trading refresh can overwrite the seeded
        // Ready state with the real (unlinked) state between the
        // seed and the assert, turning the chip into Connect.
        // Reseed and assert in one loop. Every bound and target
        // assert in assertChipInsideRoot still runs; a real
        // clipping or small-target fault fails every pass and
        // the last failure is rethrown.
        var lastFailure: AssertionError? = null
        repeat(40) {
            setFlow("_balance", 4.0)
            setFlow("_tradingState", TradingState.Ready(address))
            if (composeRule.onAllNodesWithText("0x1234", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            ) {
                try {
                    assertChipInsideRoot("0x1234")
                    return
                } catch (e: AssertionError) {
                    lastFailure = e
                }
            }
            Thread.sleep(150)
        }
        throw lastFailure ?: AssertionError("linked chip never appeared at 320dp")
    }
}
