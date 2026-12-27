package xyz.prognoslabs.app

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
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
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.VoiceOrder
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.HomeState
import xyz.prognoslabs.app.ui.VoiceEngine
import xyz.prognoslabs.app.ui.VoiceSheet

/**
 * v1.1.6: the voice screens render and behave, on the JVM under
 * Robolectric, through the real MainActivity. The box has no KVM and
 * no emulator can boot on it (x86_64 needs KVM, which the box CPU
 * does not have; this emulator build refuses ARM64 guests), so this
 * is the end-to-end rendering check: the single mic button in the
 * scaffold, the call-style overlay, the listening sheet, the confirm
 * card and the change-password flow, in light and dark.
 *
 * There is no speech recognizer under Robolectric, so tapping the mic
 * shows the unavailable sheet, which is the real fallback path. The
 * listening and confirm sheets are driven to their states through the
 * view model's sheet state, which is exactly what the recognizer
 * path sets in production; the parsed order in the confirm test is a
 * real parse of a real spoken sentence.
 *
 * The rule is createAndroidComposeRule<MainActivity>, not
 * createComposeRule: the latter launches ComponentActivity, which
 * Robolectric cannot resolve because the ui-test-manifest declares
 * it without a MAIN/LAUNCHER filter, and adding that filter would
 * put a second launcher icon in the debug APK. MainActivity is the
 * real launcher activity, so it resolves. Sign-in is driven through
 * the auth store (the test never touches the live server), and the
 * market list is driven through the view model's home state, because
 * there is no live feed under Robolectric. Everything else is real
 * taps through the real screens: the bottom bar, the dashboard
 * avatar into Settings, the dark-mode toggle, the voice buttons.
 *
 * Two test-only gotchas, both found the hard way: the Voice section
 * sits below the fold on the long Settings page, so its buttons need
 * performScrollTo before the tap or the tap silently lands nowhere;
 * and the dark-mode toggle writes to DataStore on an IO thread, so
 * the test waits for the darkMode flow to flip instead of trusting
 * waitForIdle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceUiRobolectricTest {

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

    /** Signs in without the server. The restore in init has already
     * run by the time the test starts (waitForIdle), so this sticks. */
    private fun signIn() {
        composeRule.waitForIdle()
        val vm = vm()
        val authStoreField = AppViewModel::class.java.getDeclaredField("authStore")
        authStoreField.isAccessible = true
        val authStore = authStoreField.get(vm)
        setPrivateFlow<AuthState>(
            authStore, "_state",
            AuthState(loading = false, loggedIn = true, name = "Test", email = "test@example.com")
        )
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

    private fun setHomeMarkets(markets: List<Market>) {
        setPrivateFlow(vm(), "_home", HomeState(loading = false, markets = markets))
        composeRule.waitForIdle()
    }

    private fun goToMarkets() {
        signIn()
        // Category persists in DataStore: the B3 screenshot test
        // leaves it on Sports, so set Crypto here or the BTC
        // rows these tests drive never show.
        vm().setMarketCategory(MarketCategory.CRYPTO)
        composeRule.waitUntil(timeoutMillis = 5000) {
            vm().marketCategory.value == MarketCategory.CRYPTO
        }
        composeRule.onNodeWithContentDescription("Crypto").performClick()
        composeRule.waitForIdle()
    }

    /** The dashboard avatar (first letter of the name) opens Settings. */
    private fun goToSettings() {
        signIn()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    /** Dark mode lives in Settings now (the dashboard header toggle
     * was removed in v1.1.49). The flip lands through DataStore on
     * an IO thread, so wait for the flow. Dark mode persists in
     * DataStore, so a previous test in this class may already have
     * left it on; then there is nothing to tap. Ends back on the
     * dashboard. */
    private fun switchToDark() {
        composeRule.waitForIdle()
        if (vm().darkMode.value) return
        goToSettings()
        val darkSwitch =
            composeRule.onNodeWithContentDescription("Dark mode switch")
        darkSwitch.performScrollTo()
        composeRule.waitForIdle()
        // A persisted dark setting can arrive while navigating:
        // recheck at the switch itself and never tap a switch
        // that is already on. The switch sets an explicit value,
        // so a tap here can only turn dark on.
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

    /** Opens the change-password request step from Settings.
     * Shared by the light and dark flow tests so both wait the
     * same way: row present, row expanded with its button,
     * request step shown. Every wait is generous because the
     * row expansion animates and the points card pushes the
     * button below the fold. */
    private fun openChangePasswordFlow() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Change password")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Change password")[0]
            .performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("A code goes to", substring = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("Change password")
                    .fetchSemanticsNodes().size >= 2
        }
        composeRule.onNodeWithText("A code goes to", substring = true)
            .performScrollTo().assertIsDisplayed()
        // The expanded row holds a second "Change password" node,
        // the button: it opens the flow.
        val changeNodes = composeRule.onAllNodesWithText("Change password")
        changeNodes[changeNodes.fetchSemanticsNodes().lastIndex]
            .performScrollTo().performClick()
        // Settings and the request screen can both be composed
        // during the transition, so wait for the request step and
        // take the first title node, never a single-node lookup.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Send code")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Change password")[0]
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("We will send a 6-digit code", substring = true)
            .assertExists()
        composeRule.onNodeWithText("Send code")
            .performScrollTo().assertIsDisplayed()
    }

    private fun testMarket(): Market = Market(
        id = "btc-90k", question = "Will BTC close above \$90k?", status = "open",
        closed = false, start = 0, end = 0, volume = null, vol24 = null,
        last = null, bid = null, ask = null, p0 = 0.5, p1 = 0.5,
        outcomes = listOf(Outcome("Yes", "tok-up"), Outcome("No", "tok-down")),
        tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null
    )

    private fun parsedOrder(): VoiceOrder {
        val r = parseVoiceUtterance("buy 50 Yes on BTC above 90k", listOf(testMarket()))
        return (r as VoiceParseResult.Order).order
    }

    @Test
    fun micButtonShowsOnMarkets() {
        goToMarkets()
        // v1.1.52: exactly one mic at a time; the default Tab
        // bar placement shows the raised centre mic here.
        composeRule.onAllNodesWithContentDescription("Voice trading").onFirst().assertIsDisplayed()
    }

    @Test
    fun micButtonShowsOnMarketsDark() {
        signIn()
        switchToDark()
        composeRule.onNodeWithContentDescription("Crypto").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription("Voice trading").onFirst().assertIsDisplayed()
    }

    @Test
    fun micButtonShowsOnHome() {
        // v1.1.12: the mic is the single entry point in the scaffold,
        // so it shows on every screen. The dashboard is the default
        // tab after sign-in, so no navigation is needed.
        signIn()
        composeRule.onAllNodesWithContentDescription("Voice trading").onFirst().assertIsDisplayed()
    }

    @Test
    fun centreMicShowsOnTabScreens() {
        // v1.1.50: the tab bar carries the mic as a raised centre
        // button between Sports and Crypto.
        // v1.1.52: exactly one mic shows at a time (Daniel,
        // 2026-12-08). The default placement is Tab bar, so a tab
        // screen shows the centre mic only, no header mic, and
        // the first tab reads Home (was Dashboard).
        signIn()
        val mics = composeRule.onAllNodesWithContentDescription("Voice trading")
            .fetchSemanticsNodes()
        assertEquals("Tab screens show exactly one mic", 1, mics.size)
        for (tab in listOf("Home", "Sports", "Crypto", "Wallet")) {
            composeRule.onNodeWithContentDescription(tab).assertIsDisplayed()
        }
    }

    @Test
    fun tappingCentreMicStartsListening() {
        // v1.1.50: the centre mic opens the same voice sheet as
        // the header mic.
        // v1.1.52: with the default Tab bar placement it is the
        // only "Voice trading" node on a tab screen.
        signIn()
        val mics = composeRule.onAllNodesWithContentDescription("Voice trading")
        val nodes = mics.fetchSemanticsNodes()
        assertEquals("Tab screens show exactly one mic", 1, nodes.size)
        mics[0].performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Set up your voice first").fetchSemanticsNodes().let { found ->
            assertEquals("No enroll gate may show when the centre mic is tapped", 0, found.size)
        }
    }

    @Test
    fun micButtonHiddenOnMarketDetail() {
        goToMarkets()
        // Re-set until the sample row sticks past any live
        // refresh, then open it.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            setHomeMarkets(listOf(testMarket()))
            composeRule.onAllNodesWithText("Will BTC close above \$90k?")
                .fetchSemanticsNodes().isNotEmpty()
        }
        // v1.1.70: the floating nav pill can cover the row centre
        // in the small test viewport, so scroll the row clear of
        // it before tapping, or the tap lands on the nav and the
        // detail never opens.
        // CI345: a live refresh can replace the row between scroll
        // and tap, so the tap misses and the list (with mic) stays.
        // Reseed and tap until the detail marker shows; the mic
        // assert below stays exact.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            if (composeRule.onAllNodesWithText("MARKET")
                    .fetchSemanticsNodes().isNotEmpty()) {
                true
            } else {
                setHomeMarkets(listOf(testMarket()))
                runCatching {
                    composeRule.onNodeWithText("Will BTC close above \$90k?")
                        .performScrollTo().performClick()
                }
                composeRule.waitForIdle()
                composeRule.onAllNodesWithText("MARKET")
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }
        // Market detail hides the bottom bar, so no mic shows.
        // Wait for the NavHost transition to drop the Markets
        // screen, which still carries the mic while it animates out.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription("Voice trading")
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onAllNodesWithContentDescription("Voice trading").assertCountEquals(0)
    }

    @Test
    fun tappingMicWithNoEnrollmentStartsListening() {
        // v1.1.41: enrollment is retired with the voiceprint check.
        // The mic no longer asks to set up a voice first; it goes
        // on to listen (or to the permission step), never to an
        // enroll gate.
        goToMarkets()
        composeRule.onAllNodesWithContentDescription("Voice trading").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Set up your voice first").fetchSemanticsNodes().let { nodes ->
            assertEquals("No enroll gate may show when the mic is tapped", 0, nodes.size)
        }
    }

    @Test
    fun conversationSheetShowsAnswerAndKeepsListening() {
        // v1.1.9: a conversational answer shows with the recognizer
        // still listening for the follow-up, so the user speaks again
        // without tapping the mic. The partial words show as they
        // come in, same as the listening sheet.
        goToMarkets()
        setListeningText("buy fifty yes")
        setSheet(VoiceSheet.Conversation("I'm fine, thank you. What would you like me to do?"))
        // The call view is scrollable: the bubbles sit below the
        // mic, so scroll them into view before asserting.
        composeRule.onNodeWithText("I'm fine, thank you. What would you like me to do?").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("buy fifty yes").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
    }

    /** Drives the recognizer path the way a Final event does, so the
     * answer is the real one the app would give on the phone. */
    private fun processVoiceFinal(text: String) {
        val method = AppViewModel::class.java.getDeclaredMethod(
            "processVoiceFinal", VoiceEngine.Event.Final::class.java
        )
        method.isAccessible = true
        method.invoke(vm(), VoiceEngine.Event.Final(text, listOf(text)))
        composeRule.waitForIdle()
    }

    @Test
    fun mostLiquidAnswerUsesLiveVolume() {
        // v1.1.9: "what was the most liquid market on Prognos Labs?"
        // answers from the live list, naming the highest-volume
        // market and spelling the platform name right.
        signIn()
        val high = testMarket().copy(vol24 = "1500000")
        val low = testMarket().copy(
            id = "btc-80k", question = "Will BTC close above \$80k?", vol24 = "800000"
        )
        // A live refresh can replace the sample markets before
        // the parse reads them; re-set and re-ask until the
        // answer names the sample market.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            setHomeMarkets(listOf(high, low))
            processVoiceFinal("what was the most liquid market on prognos labs")
            composeRule.onAllNodesWithText("BTC close above $90k", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        // The call view is scrollable: the answer bubble sits
        // below the mic, so scroll it into view before asserting.
        composeRule.onNodeWithText("most liquid market on Prognos Labs", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("BTC close above \$90k", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun listeningSheetShowsLiveWords() {
        goToMarkets()
        setListeningText("buy 50 yes on bitcoin")
        setSheet(VoiceSheet.Listening)
        composeRule.onNodeWithText("buy 50 yes on bitcoin").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertExists()
    }

    @Test
    fun processingSheetShowsWorkingLineAndHeardWords() {
        // v1.1.52: the moment speech ends the sheet switches to
        // Processing: the working line shows, the heard words
        // stay, and the hang-up is still there. Past five
        // seconds the line becomes the still-working note.
        goToMarkets()
        setListeningText("how much is in my wallet")
        setSheet(VoiceSheet.Processing())
        composeRule.onNodeWithText("Working on it.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("how much is in my wallet").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
        setSheet(VoiceSheet.Processing(stillWorking = true))
        composeRule.onNodeWithText("Still working. One moment.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun processingSheetKeepsHeldAnswer() {
        // v1.1.52: while a follow-up transcribes, the previous
        // answer stays on screen under the Processing state.
        goToMarkets()
        setSheet(VoiceSheet.Processing(previousText = "Bitcoin is $97,000.00."))
        composeRule.onNodeWithText("Bitcoin is $97,000.00.").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Working on it.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun balanceAnswerShowsBigNumberCard() {
        // v1.1.52: a balance answer renders the amount large
        // above the answer sentence.
        goToMarkets()
        setSheet(
            VoiceSheet.Conversation(
                "Your trading balance is $1,234.56.",
                xyz.prognoslabs.app.ui.AnswerCard.Balance("$1,234.56")
            )
        )
        composeRule.onNodeWithText("$1,234.56").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Your trading balance is $1,234.56.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun confirmCardReadsBackTheOrder() {
        // v1.1.16: the read-back is a call-screen exchange, not a
        // card with buttons. The order shows in the app bubble with
        // "Say yes to trade.", and "Say yes or no" underneath.
        // There is no Confirm or Cancel button: you answer out
        // loud, and hanging up cancels.
        goToMarkets()
        setSheet(VoiceSheet.Confirm(parsedOrder(), tradingReady = true))
        composeRule.onNodeWithText("Buy 50 Yes on BTC close above \$90k", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Say yes or no").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
    }

    @Test
    fun confirmCardShowsLinkWalletWhenNotReady() {
        // v1.1.20: with trading open but the wallet not linked, the
        // read-back still shows and says so plainly. v1.1.49: the
        // say-yes line hides in this state, so the screen never
        // says "say yes to trade" and "link your wallet first" at
        // once. There is no Confirm button: the call screen has no
        // buttons but the hang-up.
        goToMarkets()
        setSheet(VoiceSheet.Confirm(parsedOrder(), tradingReady = false))
        composeRule.onNodeWithText("Please link your wallet to Prognos Labs first.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Say yes or no").fetchSemanticsNodes().let { nodes ->
            assertEquals("Say yes or no must hide when trading is not ready", 0, nodes.size)
        }
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()
    }

    @Test
    fun settingsHasNoVoiceSetupButton() {
        // v1.1.41: voice setup is retired with the voiceprint check.
        // Settings keeps the voice language picker; the setup
        // button is gone.
        goToSettings()
        composeRule.onAllNodesWithText("Set up your voice").fetchSemanticsNodes().let { nodes ->
            assertEquals("No voice setup button may remain in settings", 0, nodes.size)
        }
        composeRule.onNodeWithText("Voice language").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsHasNoVoiceHistoryAndHasChangePassword() {
        // v1.1.12: the voice history page is gone, and change
        // password is an action that opens its own flow.
        goToSettings()
        composeRule.onAllNodesWithText("Voice history").fetchSemanticsNodes().let { nodes ->
            assertEquals("No voice history text may remain anywhere in settings", 0, nodes.size)
        }
        // v1.1.51: the points card sits above the account rows,
        // so the change password row starts below the fold.
        composeRule.onNodeWithText("Change password").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Help improve voice").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun changePasswordFlowShowsRequestStep() {
        // v1.1.14: change password is a drop-down row in Settings:
        // the first tap expands the row in place, the button inside
        // it opens the request flow.
        goToSettings()
        openChangePasswordFlow()
    }

    @Test
    fun voiceSetupButtonIsGoneInDark() {
        // v1.1.41: voice setup is retired with the voiceprint check.
        // The setup button is gone in dark mode too; the language
        // picker stays.
        goToSettings()
        // Back to the dashboard for the dark toggle, then in again.
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        switchToDark()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Set up your voice").fetchSemanticsNodes().let { nodes ->
            assertEquals("No voice setup button may remain in dark mode", 0, nodes.size)
        }
        composeRule.onNodeWithText("Voice language").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun changePasswordFlowRendersDark() {
        goToSettings()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        switchToDark()
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        openChangePasswordFlow()
    }

    // ---- v1.1.14: video-review fixes ----

    @Test
    fun settingsShowsFourDropDownRows() {
        goToSettings()
        // The Account section sits below the fold on the long
        // settings page: each row is scrolled into view first.
        // The referral card above also shows "Link wallet" when not
        // linked, so the Account row is the last matching node.
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Link wallet").fetchSemanticsNodes().isNotEmpty()
        }
        val linkWalletNodes = composeRule.onAllNodesWithText("Link wallet")
        linkWalletNodes[linkWalletNodes.fetchSemanticsNodes().size - 1]
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Change password").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Currency").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Default trade size").performScrollTo().assertIsDisplayed()
        // The old large blocks are gone: no wallet address field and
        // no save button until a row is opened.
        composeRule.onAllNodesWithText("Wallet address").fetchSemanticsNodes().let { nodes ->
            assertEquals("Wallet address must stay hidden until its row opens", 0, nodes.size)
        }
    }

    @Test
    fun walletRowExpandsInPlace() {
        goToSettings()
        // Last "Link wallet" node is the Account row; the referral
        // card above can show the same words when not linked.
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Link wallet").fetchSemanticsNodes().isNotEmpty()
        }
        val linkWalletNodes = composeRule.onAllNodesWithText("Link wallet")
        linkWalletNodes[linkWalletNodes.fetchSemanticsNodes().size - 1]
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // The expanded field opens below the row header, which may
        // sit at the bottom edge after the scroll: bring it up.
        composeRule.onNodeWithText("Wallet address").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Check link").performScrollTo().assertIsDisplayed()
        // The row stays a row: the other settings are still there.
        composeRule.onNodeWithText("Currency").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun executingSheetShowsOrderPlacing() {
        goToMarkets()
        setSheet(VoiceSheet.Executing(parsedOrder()))
        composeRule.onNodeWithText("Placing your order").assertIsDisplayed()
        composeRule.onNodeWithText("Buy 50 Yes on BTC close above \$90k").assertIsDisplayed()
    }

    @Test
    fun executedSheetShowsFilledState() {
        goToMarkets()
        setSheet(VoiceSheet.Executed(parsedOrder(), true, "Order placed.", fillConfirmed = true))
        composeRule.onNodeWithText("Order filled").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Buy 50 Yes on BTC close above \$90k").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Order placed.").assertExists()
        // v1.1.16: the call screen has no Done button. Hanging up
        // is how the call ends.
        composeRule.onNodeWithContentDescription("End call").assertExists()
    }

    // ---- v1.1.15: video-review fixes ----

    @Test
    fun micButtonHiddenInSettingsHeader() {
        // Settings hides the bottom bar, so no mic shows and
        // nothing covers the "Help improve voice" toggle.
        goToSettings()
        composeRule.onAllNodesWithContentDescription("Voice trading").assertCountEquals(0)
        composeRule.onNodeWithText("Help improve voice").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun marketRowShowsNoPriceYetForPricelessMarket() {
        // v1.1.15: a market with no bid, ask or last trade has no
        // price yet. The row says so instead of a bare dash.
        goToMarkets()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            setHomeMarkets(listOf(testMarket().copy(p0 = null, p1 = null)))
            composeRule.onAllNodesWithText("No price yet")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("No price yet").assertExists()
    }
}
