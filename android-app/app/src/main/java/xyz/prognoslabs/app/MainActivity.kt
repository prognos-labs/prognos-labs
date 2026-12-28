@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package xyz.prognoslabs.app

import android.Manifest
import androidx.compose.foundation.interaction.MutableInteractionSource
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CurrencyBitcoin
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.MicPosition
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import xyz.prognoslabs.app.data.Analytics
import xyz.prognoslabs.app.ui.AppViewModel
import xyz.prognoslabs.app.ui.BiometricGate
import xyz.prognoslabs.app.ui.CrashReporter
import xyz.prognoslabs.app.ui.AuthScreen
import xyz.prognoslabs.app.ui.ChangePasswordScreen
import xyz.prognoslabs.app.ui.DashboardScreen
import xyz.prognoslabs.app.ui.WithdrawScreen
import xyz.prognoslabs.app.ui.TransferScreen
import xyz.prognoslabs.app.ui.Lime
import xyz.prognoslabs.app.ui.MarketDetailScreen
import xyz.prognoslabs.app.ui.MarketsScreen
import xyz.prognoslabs.app.ui.NotificationsScreen
import xyz.prognoslabs.app.ui.PrognosTheme
import xyz.prognoslabs.app.ui.SettingsScreen
import xyz.prognoslabs.app.ui.TokensScreen
import xyz.prognoslabs.app.ui.SplashScreen
import xyz.prognoslabs.app.ui.VoiceSheetHost
import xyz.prognoslabs.app.ui.WalletScreen
import xyz.prognoslabs.app.ui.appColors
import xyz.prognoslabs.app.data.isLinkedReturnUrl

private data class Tab(val route: String, val label: String, val icon: ImageVector)

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()

    // v1.1.21: the mic permission launcher lives on the activity,
    // registered once here. It used to live in the Compose scaffold,
    // and on a fresh install the first tap on the mic closed the
    // app before the permission box ever appeared. Launching from
    // the activity is the safe pattern.
    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            vm.onVoicePermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // v1.1.21: save the stack trace when the app dies, so the
        // next launch can show it in Settings.
        CrashReporter.install(this)
        // v1.1.9: edge-to-edge on every device. The app draws behind
        // the status bar and every camera cutout, with transparent
        // system bars; each screen lays its content out with window
        // insets (Scaffold padding, navigationBarsPadding on the
        // bottom bar and the voice sheet, statusBarsPadding on the
        // sign-in screen), so nothing hides behind a cutout.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // v1.1.10: Firebase Analytics. init only swaps in the
        // Firebase tracker; automatic events (installs, screen
        // views) start with the app. It never throws.
        Analytics.init(this)
        // v1.1.54: BTC and ETH price alerts, user set and automatic.
        xyz.prognoslabs.app.data.PriceAlertScheduler.schedule(this)
        // Wallet link page sends the user back here with the trading
        // session in the URL (see WalletLink.kt). Catch it on launch.
        handleLinkedReturn(intent)
        // The ViewModel asks for a browser tab (wallet link page) by
        // emitting its URL; the activity opens it with a plain view
        // intent, so the user signs in their own browser and wallet.
        lifecycleScope.launch {
            vm.openBrowser.collect { url ->
                // v1.1.74: the link page is prognoslabs.xyz/ and this
                // app claims that path as a verified App Link, so a
                // plain ACTION_VIEW opened the app itself and Link
                // wallet did nothing. Name a real browser handler
                // that is not this app; fall back to a chooser with
                // this app excluded; say so on screen if neither
                // works. Never fail silently.
                val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                val handlers = try {
                    packageManager.queryIntentActivities(view, 0)
                        .map { it.activityInfo.packageName }
                } catch (e: Exception) {
                    emptyList()
                }
                val browsers = try {
                    packageManager.queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER), 0
                    ).map { it.activityInfo.packageName }
                } catch (e: Exception) {
                    emptyList()
                }
                val browser = xyz.prognoslabs.app.data.chooseBrowserPackage(handlers, packageName, browsers)
                try {
                    if (browser != null) {
                        startActivity(Intent(view).setPackage(browser))
                    } else {
                        val chooser = Intent.createChooser(view, "Open link in")
                        chooser.putExtra(
                            Intent.EXTRA_EXCLUDE_COMPONENTS,
                            arrayOf(android.content.ComponentName(this@MainActivity, MainActivity::class.java))
                        )
                        startActivity(chooser)
                    }
                } catch (e: Exception) {
                    vm.onBrowserOpenFailed()
                }
            }
        }
        // Launches the system biometric prompt only when the ViewModel
        // requests confirmation for a trade (after voice "yes" or tap Confirm).
        lifecycleScope.launch {
            vm.biometricTradeRequest.collect { request ->
                BiometricGate.authenticate(this@MainActivity) { result ->
                    vm.onBiometricTradeResult(request.requestId, result)
                }
            }
        }
        // Mic permission: the ViewModel asks, the activity launches
        // the system box, the answer goes back to the ViewModel. A
        // launch that fails shows a plain message instead of
        // closing the app (v1.1.21).
        lifecycleScope.launch {
            vm.voicePermissionNeeded.collect {
                try {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } catch (e: Exception) {
                    vm.onVoicePermissionResult(false)
                }
            }
        }
        setContent {
            val dark by vm.darkMode.collectAsState()
            PrognosTheme(darkTheme = dark) {
                App(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLinkedReturn(intent)
    }

    private fun handleLinkedReturn(intent: Intent?) {
        val url = intent?.dataString ?: return
        // A referral link carries ref. Keep the code and count
        // the open, whatever screen the link was aimed at.
        vm.captureReferralRef(url)
        if (isLinkedReturnUrl(url)) vm.handleLinkedReturn(url)
    }
}

/**
 * Bottom bar, exactly as the preview draws it: icons + labels, NO
 * Material3 selected-indicator pill behind the active item. The active
 * tab has a bold label and a short lime LINE under its label; the rest
 * are grey. v8 used a 5dp lime dot under the active tab; a line was chosen instead (17 Nov, v9). v7 used Material3 NavigationBar,
 * whose pill indicator is not in the preview. Icons are home, bar
 * chart, pie, wallet, as the preview.
 *
 * v1.1.50: the voice mic also sits in the centre of the bar as a
 * raised lime circle between Markets and Tokens, the same lime
 * circle and dark mic icon as the voice call view. The four tabs
 * keep equal slots and unchanged labels; the centre slot is fixed
 * width so no tab shifts.
 *
 * v1.1.52: exactly one mic shows at a time (Daniel, 2026-12-08).
 * With Header placement the centre slot is gone and the four tabs
 * take the full width at normal spacing; the header mic shows
 * instead. Both open the same voice sheet through onMicTapped.
 */
@Composable
private fun PrognosBottomBar(
    tabs: List<Tab>,
    selected: String,
    onSelect: (String) -> Unit,
    onMic: () -> Unit,
    showMic: Boolean = true
) {
    val c = appColors()
    // v1.1.70 B3 Editorial Pro: white nav pill, tighter radius.
    // Fit all devices: nav caps at 560dp centred on tablet,
    // full width on phones (320 to 412dp unchanged).
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Column(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .navigationBarsPadding()
            .background(c.surface)
    ) {
    // v1.1.72: top line stops either side of the mic. The mic
    // floats above the line, no line passes through it.
    Row(modifier = Modifier.fillMaxWidth().height(1.dp)) {
        Box(modifier = Modifier.weight(1f).height(1.dp).background(c.border))
        Spacer(modifier = Modifier.width(76.dp))
        Box(modifier = Modifier.weight(1f).height(1.dp).background(c.border))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 8.dp)
    ) {
        for ((index, t) in tabs.withIndex()) {
            if (index == 2 && showMic) {
                // v1.1.68: mic centred and raised a little above the
                // bar line (Daniel: why is mic below the line).
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(52.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .offset(y = (-26).dp)
                            .size(60.dp)
                            .background(c.surface, CircleShape)
                            .padding(4.dp)
                            .shadow(10.dp, CircleShape)
                            .background(Color(0xFF111111), CircleShape)
                            .border(3.dp, Lime, CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Voice trading",
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onMic() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = "Voice trading",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        "Speak",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = c.ink,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
            val sel = selected == t.route
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics { this.selected = sel }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = t.label,
                        interactionSource = remember(t.route) { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(t.route) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        t.icon,
                        contentDescription = t.label,
                        tint = if (sel) c.ink else c.grey2,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    t.label,
                    fontSize = 11.sp,
                    fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (sel) c.ink else c.grey2,
                    maxLines = 1,
                    softWrap = false
                )
                if (sel) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(modifier = Modifier.size(5.dp).background(Lime, CircleShape))
                }
            }
        }
    }
    }
    }
}

@Composable
fun App(vm: AppViewModel) {
    val auth by vm.auth.collectAsState()
    if (auth.loading) {
        SplashScreen()
        return
    }
    if (!auth.loggedIn) {
        AuthScreen(vm)
        return
    }
    MainScaffold(vm)
}

@Composable
fun MainScaffold(vm: AppViewModel) {
    val nav = rememberNavController()
    var tab by remember { mutableStateOf("dashboard") }
    val tabs = listOf(
        // v1.1.52: the first tab reads Home (Daniel, 2026-12-08).
        // The route id stays "dashboard" internally.
        // D3 pick (Daniel, 2026-12-27): Home, Sports, Speak,
        // Crypto, Wallet. Tokens is a Home entry, not a tab.
        Tab("dashboard", "Home", Icons.Filled.Home),
        Tab("sports", "Sports", Icons.Filled.SportsSoccer),
        Tab("crypto", "Crypto", Icons.Filled.CurrencyBitcoin),
        Tab("wallet", "Wallet", Icons.Filled.AccountBalanceWallet)
    )
    var marketsInitialTab by remember { mutableStateOf<Int?>(null) }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = route == "dashboard" || route == "sports" || route == "crypto" || route == "tokens" || route == "wallet"

    fun goTab(route: String) {
        // v1.1.68: tapping a tab always returns to that tab root.
        // Sports detail lived in the ViewModel, so tapping Home
        // while a match was open left the match on screen.
        vm.closeSportsEvent()
        tab = route
        nav.navigate(route) {
            popUpTo(nav.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Voice navigation: a spoken "open Bitcoin" or "go to markets"
    // opens the market or the tab. Tab routes go through goTab so
    // the bottom bar follows; a market route navigates straight to
    // the market detail.
    LaunchedEffect(Unit) {
        vm.voiceNavRequest.collect { route ->
            if (route == null) return@collect
            if (route.startsWith("market/")) {
                nav.navigate(route)
            } else {
                // D3 nav has no Markets tab: spoken markets
                // opens Sports, spoken tokens opens Tokens.
                goTab(if (route == "markets") "sports" else route)
            }
            vm.clearVoiceNavRequest()
        }
    }

    // The voice sheet floats above everything, including
    // the bottom bar, so the mic works the same from every screen.
    // v1.1.15: the mic entry point is a small button in the header
    // of every screen, never a floating button over content.
    // v1.1.50: the bottom bar also carries the mic as a raised
    // centre button on the four tab screens. Both entry points
    // open the same voice sheet through onMicTapped.
    // v1.1.52: Settings picks one placement. Exactly one mic
    // shows at a time; both placements call onMicTapped, so the
    // flow, tap-to-send and prefetch are identical.
    val micPosition by vm.micPosition.collectAsState()
    Box(modifier = Modifier.fillMaxSize()) {
    val walletChoice by vm.walletChoice.collectAsState()
    if (walletChoice) {
        AlertDialog(
            onDismissRequest = { vm.dismissWalletChoice() },
            title = { Text("Choose wallet") },
            text = {
                Column {
                    Text("Use your own wallet to deposit, trade and withdraw.")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("A built in wallet is coming soon. For now, link your own wallet.")
                }
            },
            confirmButton = {
                Button(onClick = { vm.chooseLinkWallet() }) { Text("Link wallet") }
            },
            dismissButton = {
                Row {
                    OutlinedButton(onClick = {}, enabled = false) { Text("Create wallet soon") }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = { vm.dismissWalletChoice() }) { Text("Cancel") }
                }
            }
        )
    }
    val basket by vm.sportsBasket.collectAsState()
    val sportsState by vm.sports.collectAsState()
    Scaffold(
        bottomBar = {
            if (showBar) {
                Column {
                    // D3 slip bar above nav. Win is dash here: only a
                    // fresh full quote in the slip can show Win.
                    if (basket.isNotEmpty() && sportsState.selected == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                                .background(Color(0xFF111111), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(basket.size.toString() + if (basket.size == 1) " pick · Stake - USDT" else " picks · Stake - USDT", fontSize = 12.sp, color = Color(0xFFBBBBBB), maxLines = 1, softWrap = false)
                                Text("Win per pick -", fontSize = 12.sp, color = Color(0xFFBBBBBB), maxLines = 1)
                                Text("Total winning -", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                            }
                            Box(
                                modifier = Modifier.background(Lime, RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button, onClickLabel = "Open slip to place") { goTab("sports") }
                                    .padding(horizontal = 18.dp, vertical = 13.dp)
                            ) {
                                Text("Place", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF141605), maxLines = 1)
                            }
                        }
                    }
                PrognosBottomBar(
                    tabs = tabs,
                    selected = tab,
                    onSelect = { goTab(it) },
                    onMic = { vm.onMicTapped() },
                    showMic = true // D3: one mic only, centred raised
                )
                }
            }
        }
    ) { padding ->
        val moneyScreen by vm.moneyScreen.collectAsState()
        LaunchedEffect(moneyScreen) {
            val screen = moneyScreen ?: return@LaunchedEffect
            if (nav.currentDestination?.route != screen) nav.navigate(screen)
        }
        // Fit all devices: content caps at 560dp centred on
        // tablet so B3 rows keep phone proportions; phones
        // 320 to 412dp are below the cap and unchanged.
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        NavHost(
            navController = nav,
            startDestination = "dashboard",
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize()
        ) {
            composable("dashboard") {
                tab = "dashboard"
                DashboardScreen(
                    vm,
                    onOpenMarket = { id -> nav.navigate("market/$id") },
                    onBrowseMarkets = { goTab("crypto") },
                    onOpenTokens = { nav.navigate("tokens") },
                    onOpenNotifications = { nav.navigate("notifications") },
                    onOpenSettings = { nav.navigate("settings") },
                    onOpenWallet = { goTab("wallet") },
                    // v1.1.77: a watchlist card tap opens Crypto
                    // filtered to that coin, open markets first.
                    onOpenCryptoAsset = { asset ->
                        vm.openCryptoAsset(asset)
                        goTab("crypto")
                    }
                )
            }
            composable("sports") {
                tab = "sports"
                MarketsScreen(
                    vm,
                    onOpenMarket = { id -> nav.navigate("market/$id") },
                    forcedCategory = MarketCategory.SPORTS,
                    onCategoryTab = { goTab(it.code) }
                )
            }
            composable("crypto") {
                tab = "crypto"
                MarketsScreen(
                    vm,
                    onOpenMarket = { id -> nav.navigate("market/$id") },
                    initialTab = marketsInitialTab,
                    onInitialTabConsumed = { marketsInitialTab = null },
                    forcedCategory = MarketCategory.CRYPTO,
                    onCategoryTab = { goTab(it.code) }
                )
            }
            composable("tokens") {
                // Tokens opens from the Home entry. Home stays
                // the selected tab, as on the D3 sheet.
                tab = "dashboard"
                TokensScreen()
            }
            composable("wallet") {
                tab = "wallet"
                WalletScreen(vm, onBrowseMarkets = { goTab("sports") })
            }
            composable("notifications") {
                NotificationsScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onOpenMarket = { id -> nav.navigate("market/$id") }
                )
            }
            composable("withdraw") {
                WithdrawScreen(
                    vm = vm,
                    onBack = { vm.closeMoneyScreen(); nav.popBackStack() },
                    onMoveUsdt = { nav.navigate("transfer") }
                )
            }
            composable("transfer") {
                TransferScreen(
                    vm = vm,
                    initialDirection = xyz.prognoslabs.app.data.TransferDirection.ToVault,
                    initialAmount = "",
                    onBack = { vm.closeMoneyScreen(); nav.popBackStack() }
                )
            }
            composable("settings") {
                SettingsScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onOpenChangePassword = { nav.navigate("changePassword") }
                )
            }
            composable("changePassword") {
                ChangePasswordScreen(vm, onBack = { nav.popBackStack() })
            }
            composable(
                "market/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType })
            ) { backStackEntry ->
                val id = backStackEntry.arguments?.getString("id") ?: return@composable
                LaunchedEffect(id) { vm.loadDetail(id) }
                // v1.1.2: the chart and panels tick live while this
                // screen is open (5s polls) and stop when it closes.
                DisposableEffect(id) {
                    vm.startDetailPolling(id)
                    onDispose { vm.stopDetailPolling() }
                }
                MarketDetailScreen(
                    vm,
                    marketId = id,
                    onBack = { nav.popBackStack() },
                    onOpenWallet = { goTab("wallet") }
                )
            }
        }
        }
    }
        VoiceSheetHost(vm)
    }
}
