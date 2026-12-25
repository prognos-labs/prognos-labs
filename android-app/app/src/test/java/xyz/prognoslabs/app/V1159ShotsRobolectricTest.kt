package xyz.prognoslabs.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText; import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.graphics.asAndroidBitmap; import androidx.compose.ui.test.captureToImage; import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
import xyz.prognoslabs.app.data.ReferralData
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.TransferBalances
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.MoneyFlowState
import xyz.prognoslabs.app.ui.ReferralUiState

/** Phone screenshots for v1.1.62 through the real MainActivity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V1159ShotsRobolectricTest {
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

    private fun forceLight() { repeat(20) { composeRule.waitForIdle(); if (vm().darkMode.value) { vm().setDarkMode(false); composeRule.waitUntil(timeoutMillis = 15_000) { !vm().darkMode.value }; return }; Thread.sleep(100) } }

    private fun seedSignedIn() {
        forceLight()
        val f = AppViewModel::class.java.getDeclaredField("authStore"); f.isAccessible = true; val store = f.get(vm()); val sf = store.javaClass.getDeclaredField("_state"); sf.isAccessible = true; (sf.get(store) as MutableStateFlow<AuthState>).value = AuthState(loading = false, loggedIn = true, name = "Daniel O", email = "daniel@example.com", createdAtEpochSec = 1796083200L); composeRule.waitForIdle()
    }

    private fun seedTrading(state: TradingState, text: String) { repeat(40) { setFlow("_tradingState", state); if (composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return; Thread.sleep(150) } }; private fun captureMenu(name: String) { composeRule.waitForIdle(); val decor = composeRule.activity.window.decorView; val bitmap = Bitmap.createBitmap(decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888); composeRule.runOnIdle { val canvas = android.graphics.Canvas(bitmap); decor.draw(canvas); try { val wmgClass = Class.forName("android.view.WindowManagerGlobal"); val instance = wmgClass.getMethod("getInstance").invoke(null); val viewsField = wmgClass.getDeclaredField("mViews"); viewsField.isAccessible = true; val views = viewsField.get(instance) as List<*>; for (v in views) { val view = v as android.view.View; if (view !== decor) { val loc = IntArray(2); view.getLocationOnScreen(loc); canvas.save(); canvas.translate(loc[0].toFloat(), loc[1].toFloat()); view.draw(canvas); canvas.restore() } } } catch (e: Exception) { } }; val dir = File("build/v1159-shots"); dir.mkdirs(); val out = File(dir, name); FileOutputStream(out).use { stream -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream) }; assertTrue(out.isFile && out.length() > 0) }; private fun capture(name: String) {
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
        assertTrue("Screenshot " + name + " was not written", out.isFile && out.length() > 0)
    }

    @Test fun disconnectedHeader() {
        seedSignedIn()
        seedTrading(TradingState.NotLinked, "Connect")
        composeRule.onNodeWithText("Connect").assertIsDisplayed()
        capture("header-disconnected.png")
    }

    @Test fun connectedUnlinkedHeader() {
        seedSignedIn()
        seedTrading(TradingState.Linked(address), "Link wallet")
        composeRule.onNodeWithText("Link wallet").assertIsDisplayed()
        capture("header-connected-unlinked.png")
    }

    @Test fun linkedWalletMenu() {
        seedSignedIn()
        setFlow("_tradingState", TradingState.Ready(address))
        setFlow("_balance", 4.0)
        setFlow("_vaultBalance", 0.0)
        setFlow(
            "_referral",
            ReferralUiState.Content(
                ReferralData("TEST123", "https://prognoslabs.xyz/?ref=TEST123", 3, 2, 1, 1, "100", 1, listOf("0x12...5678"))
            )
        )
        var opened = false; repeat(10) { if (!opened) { seedTrading(TradingState.Ready(address), "0x1234"); composeRule.onNodeWithText("0x1234", substring = true).performClick(); composeRule.waitForIdle(); opened = composeRule.onAllNodesWithText("prognoslabs.xyz", substring = true).fetchSemanticsNodes().isNotEmpty() } }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("prognoslabs.xyz", substring = true).assertIsDisplayed(); composeRule.onNodeWithText("Move USDT").assertIsDisplayed()
        captureMenu("wallet-menu-linked.png")
    }

    @Test fun withdrawMoveToVault() {
        seedSignedIn()
        setFlow("_tradingState", TradingState.Ready(address))
        setFlow("_money", MoneyFlowState(transferBalances = TransferBalances(4.0, 0.0, 4.0)))
        setFlow("_moneyScreen", "withdraw")
        composeRule.onNodeWithText("Amount (USDT)").performTextInput("4")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Move 4 USDT to Vault").assertIsDisplayed()
        capture("withdraw-move-to-vault.png")
    }

    @Test fun transferToVaultReview() {
        seedSignedIn()
        setFlow("_tradingState", TradingState.Ready(address))
        setFlow("_money", MoneyFlowState(transferBalances = TransferBalances(4.0, 0.0, 4.0)))
        setFlow("_moneyScreen", "transfer")
        composeRule.onNodeWithText("Amount (USDT)").performTextInput("4")
        composeRule.onNodeWithText("To Vault").performClick()
        composeRule.onNodeWithText("Review move").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("From").assertIsDisplayed()
        capture("transfer-to-vault-review.png")
    }

    @Test fun withdrawAfterMove() {
        seedSignedIn()
        setFlow("_tradingState", TradingState.Ready(address))
        setFlow("_money", MoneyFlowState(transferBalances = TransferBalances(0.0, 4.0, 0.0)))
        setFlow("_moneyScreen", "withdraw")
        composeRule.onNodeWithText("Amount (USDT)").performTextInput("4")
        composeRule.waitForIdle()
        capture("withdraw-after-move.png")
    }
}
