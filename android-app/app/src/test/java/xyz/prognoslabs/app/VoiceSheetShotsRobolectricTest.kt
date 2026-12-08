package xyz.prognoslabs.app

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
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
import xyz.prognoslabs.app.data.VoiceOrder
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.ui.AnswerCard
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.HomeState
import xyz.prognoslabs.app.ui.VoiceSheet

/**
 * v1.1.52 gate review: the three voice-flow states as shots.
 * The Processing sheet while a transcript is fetched, a balance
 * answer with its big-number card, and the trade read-back with
 * its say-yes prompt. Each state is driven through the view
 * model's sheet state exactly as the recognizer path sets it in
 * production, and the read-back order is a real parse of a real
 * spoken sentence with its context lines computed by the
 * production helper. Screenshots land in the voice-speed shots
 * dir through the same decor draw the mic build used.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h1600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceSheetShotsRobolectricTest {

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

    private fun btcMarket(): Market = Market(
        id = "btc-5m", question = "Bitcoin up in 5 min", status = "open",
        closed = false, start = 0, end = 0, volume = null, vol24 = null,
        last = null, bid = null, ask = null, p0 = 0.54, p1 = 0.46,
        outcomes = listOf(Outcome("Yes", "tok-up"), Outcome("No", "tok-down")),
        tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null
    )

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
                markets = listOf(btcMarket())
            )
        )
        setPrivateFlow<Double?>(vm(), "_balance", 42.50)
        composeRule.waitForIdle()
    }

    /** Drives the sheet host to a state, as the recognizer path does. */
    private fun setSheet(sheet: VoiceSheet?) {
        setPrivateFlow<VoiceSheet?>(vm(), "_voiceSheet", sheet)
        composeRule.waitForIdle()
    }

    private fun setListeningText(text: String) {
        setPrivateFlow(vm(), "_voiceListeningText", text)
    }

    /** The production context lines under a read-back: price,
     * estimated shares and trading balance. */
    private fun confirmContextLines(order: VoiceOrder): List<String> {
        val method = AppViewModel::class.java.getDeclaredMethod(
            "confirmContextLines", VoiceOrder::class.java
        )
        method.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return method.invoke(vm(), order) as List<String>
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
        // The unit-test working dir is the app module dir, so
        // three levels up is the voice-speed root and its shots
        // dir, where the mic shots already live.
        val dir = File("../../../shots").canonicalFile
        dir.mkdirs()
        val out = File(dir, name)
        FileOutputStream(out).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        assertTrue("Screenshot $name was not written", out.isFile && out.length() > 0)
        println("VOICE_SHOT ${out.absolutePath} ${out.length()}")
    }

    @Test
    fun voiceFlowShots() {
        signIn()

        // Processing: capture ended, transcription running. The
        // working line shows and the heard words stay on screen.
        setListeningText("how much is in my wallet")
        setSheet(VoiceSheet.Processing())
        composeRule.onNodeWithText("Working on it.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("how much is in my wallet").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
        capture("voice-processing.png")

        // Balance answer: the amount large in its card above
        // the answer sentence, the session still listening.
        setListeningText("")
        setSheet(
            VoiceSheet.Conversation(
                "Your balance is $42.50.",
                AnswerCard.Balance("$42.50")
            )
        )
        // The home balance card behind the sheet can show the
        // same figure once live data lands, so match the first.
        composeRule.onAllNodesWithText("$42.50").onFirst()
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Your balance is $42.50.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
        capture("voice-balance-card.png")

        // Read-back: a real parse of "Buy 25 dollars Bitcoin
        // up", the production context lines under it, and the
        // say-yes prompt. The confirm listen is live, as
        // showConfirmForOrder leaves it.
        val parsed = parseVoiceUtterance("buy 25 dollars bitcoin up", listOf(btcMarket()))
        assertTrue("The spoken buy must parse to an order", parsed is VoiceParseResult.Order)
        val order = (parsed as VoiceParseResult.Order).order
        setPrivateFlow(
            vm(), "_home",
            HomeState(
                loading = false,
                lastUpdatedMs = System.currentTimeMillis(),
                markets = listOf(btcMarket())
            )
        )
        setPrivateFlow<Double?>(vm(), "_balance", 42.50)
        setPrivateFlow(vm(), "_confirmListening", true)
        setListeningText("")
        setSheet(
            VoiceSheet.Confirm(
                order, tradingReady = true,
                contextLines = confirmContextLines(order)
            )
        )
        composeRule.onNodeWithText("Buy 25 Yes on Bitcoin up in 5 min", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("About 46 shares", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Trading balance $42.50.", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Say yes or no").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
        capture("voice-readback.png")

        setPrivateFlow(vm(), "_confirmListening", false)
        setSheet(null)
    }
}
