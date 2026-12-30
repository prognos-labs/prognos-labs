@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package xyz.prognoslabs.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.BuildConfig
import xyz.prognoslabs.app.data.AppConfig
import xyz.prognoslabs.app.data.BoardRow
import xyz.prognoslabs.app.data.DisplayCurrency
import xyz.prognoslabs.app.data.isOpenOrderStatus
import xyz.prognoslabs.app.data.assetCodeForMarketTitle
import xyz.prognoslabs.app.data.formatPnl
import xyz.prognoslabs.app.data.formatPnlPct
import xyz.prognoslabs.app.data.boardDisplayName
import xyz.prognoslabs.app.data.handleForName
import xyz.prognoslabs.app.data.ownStandingText
import xyz.prognoslabs.app.data.tradingSinceText
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.MarketFilter
import xyz.prognoslabs.app.data.fmtCents
import xyz.prognoslabs.app.data.fmtMultiplier
import xyz.prognoslabs.app.model.OrderBookOutcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.sportsLogoAllowed
import xyz.prognoslabs.app.model.sportsEventMatchesQuery
import xyz.prognoslabs.app.model.sportsEventMatchesChip
import xyz.prognoslabs.app.data.MicPosition
import xyz.prognoslabs.app.data.PAGE_SIZE
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.TradingLock
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.orderAmountErrorForBalance
import xyz.prognoslabs.app.data.btcEquivalentText
import xyz.prognoslabs.app.data.buildForecastContext
import xyz.prognoslabs.app.data.convertUsd
import xyz.prognoslabs.app.data.dashboardShowsSpinner
import xyz.prognoslabs.app.data.estimatedShares
import xyz.prognoslabs.app.data.filterMarkets
import xyz.prognoslabs.app.data.firstLiveMarketForAsset
import xyz.prognoslabs.app.data.fmtMoney
import xyz.prognoslabs.app.data.fmtOutcomePrice
import xyz.prognoslabs.app.data.fmtShares
import xyz.prognoslabs.app.data.fmtTickerPrice
import xyz.prognoslabs.app.data.formatResendCountdown
import xyz.prognoslabs.app.data.greetingForHour
import xyz.prognoslabs.app.data.marketCountText
import xyz.prognoslabs.app.data.notificationKindTitle
import xyz.prognoslabs.app.data.otpScreenMessage
import xyz.prognoslabs.app.data.pageMarkets
import xyz.prognoslabs.app.data.remainingCount
import xyz.prognoslabs.app.data.sanitizeAmountInput
import xyz.prognoslabs.app.data.sharesWord
import xyz.prognoslabs.app.data.topMovers
import xyz.prognoslabs.app.model.ASSET_LABELS
import java.time.LocalTime
import java.util.Locale
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import xyz.prognoslabs.app.model.sportsStatusLabel
import xyz.prognoslabs.app.model.sportsEventVisible
import xyz.prognoslabs.app.model.sportsEventIsLive
import xyz.prognoslabs.app.data.cryptoMarkets
import xyz.prognoslabs.app.data.WalletSurface
import xyz.prognoslabs.app.data.balanceAsOfText
import xyz.prognoslabs.app.data.knownWalletAddress
import xyz.prognoslabs.app.data.marketInWatchlist
import xyz.prognoslabs.app.data.walletSurfaceDecision
import xyz.prognoslabs.app.data.watchlistTickerAssets
import xyz.prognoslabs.app.model.TickerAsset
import xyz.prognoslabs.app.model.sportsNoPricesLabel

@Composable
fun SplashScreen() {
    val c = appColors()
    Box(modifier = Modifier.fillMaxSize()) {
        AuthBackground()
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LogoImage(96)
            Spacer(modifier = Modifier.height(16.dp))
            Text("Prognos Labs", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(modifier = Modifier.height(24.dp))
            CircularProgressIndicator(color = c.ink)
        }
    }
}

@Composable
fun AuthScreen(vm: AppViewModel) {
    val c = appColors()
    val error by vm.authError.collectAsState()
    val notice by vm.authNotice.collectAsState()
    val busy by vm.authBusy.collectAsState()
    val pending by vm.otpPending.collectAsState()
    val resetEmail by vm.resetStep.collectAsState()
    val showForgot by vm.showForgotPassword.collectAsState()
    val resendLeft by vm.resendSecondsLeft.collectAsState()
    val dark by vm.darkMode.collectAsState()
    // v1.1.62: new users land on Sign up first.
    var isSignup by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var resetEmailInput by remember { mutableStateOf("") }
    // A fresh code field whenever the OTP step changes (after signup is
    // verified the app moves straight to the login code).
    LaunchedEffect(pending) { otp = "" }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AuthBackground()
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp)
                .statusBarsPadding()
        ) {
            // Preview: brand row at y62 (status bar ends ~48), logo 36dp,
            // wordmark 18sp/800. No subtitle: the preview has none, and
            // v7's "PREDICTION MARKET" line pushed everything down.
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoImage(56)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    "Prognos Labs",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.ink,
                    letterSpacing = (-0.4).sp
                )
            }
            // Preview: headline y128 (30px below the brand row), 31sp/800.
            Spacer(modifier = Modifier.height(30.dp))
            Text(
                "Trade by voice",
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 35.sp,
                color = c.ink,
                letterSpacing = (-0.8).sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Sports","Crypto").forEach { chip -> Box(modifier = Modifier.background(Color(0xFF111318), RoundedCornerShape(999.dp)).padding(horizontal = 16.dp, vertical = 9.dp)) { Text(chip, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1) } } }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Sports and crypto markets. Speak, check the slip, tap Place.",
                fontSize = 15.sp,
                color = c.grey
            )
            Spacer(modifier = Modifier.height(24.dp))

            if (resetEmail != null) {
                // Step 3 of a password reset: the code was verified, now
                // set the new password.
                Text(
                    "Set a new password.",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "For $resetEmail.",
                    fontSize = 14.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(16.dp))
                AuthField(
                    label = "New password",
                    value = newPassword,
                    onValueChange = { newPassword = it; vm.clearAuthError() },
                    placeholder = "At least 8 characters",
                    isPassword = true,
                    keyboardType = KeyboardType.Password
                )
                Spacer(modifier = Modifier.height(14.dp))
                AuthField(
                    label = "Confirm new password",
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; vm.clearAuthError() },
                    placeholder = "Repeat the new password",
                    isPassword = true,
                    keyboardType = KeyboardType.Password
                )
                if (error != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AuthMessageBox(error!!, isError = true)
                }
                Spacer(modifier = Modifier.height(20.dp))
                val (pressScale, pressSource) = rememberPressScale()
                Button(
                    onClick = { vm.confirmPasswordReset(newPassword, confirmPassword) },
                    enabled = !busy,
                    interactionSource = pressSource,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).graphicsLayer(scaleX = pressScale, scaleY = pressScale),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    BusyButtonContent(busy, "Save new password", "Saving...", c.onPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextAction("Back to log in", onClick = {
                    vm.cancelOtp()
                    vm.clearAuthError()
                    vm.clearAuthNotice()
                }, fillWidth = true)
            } else if (pending != null) {
                // OTP step: signup verify, login, or password reset.
                val purpose = pending!!.purpose
                Text(
                    "Enter the code.",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    otpScreenMessage(pending!!.email, purpose),
                    fontSize = 14.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(16.dp))
                AuthField(
                    label = "Code",
                    value = otp,
                    onValueChange = {
                        val digits = it.filter { ch -> ch.isDigit() }.take(6)
                        otp = digits
                        vm.clearAuthError()
                        if (digits.length == 6 && !busy) vm.verifyOtp(digits)
                    },
                    placeholder = "6-digit code",
                    keyboardType = KeyboardType.Number,
                    monoCentered = true
                )
                if (notice != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AuthMessageBox(notice!!, isError = false)
                }
                if (error != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AuthMessageBox(error!!, isError = true)
                }
                Spacer(modifier = Modifier.height(20.dp))
                val (pressScale, pressSource) = rememberPressScale()
                Button(
                    onClick = { vm.verifyOtp(otp) },
                    enabled = !busy && otp.length == 6,
                    interactionSource = pressSource,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).graphicsLayer(scaleX = pressScale, scaleY = pressScale),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    BusyButtonContent(busy, "Verify", "Verifying...", c.onPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                // Resend stays disabled for 60 seconds after a code was
                // sent, and shows the wait. The server caps sends at 5
                // per email per hour and stays silent past that, so the
                // screen must not invite rapid taps.
                if (resendLeft > 0) {
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            formatResendCountdown(resendLeft),
                            fontSize = 14.sp,
                            color = c.grey,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    TextAction("Send a new code", onClick = { otp = ""; vm.resendOtp() }, fillWidth = true)
                }
                TextAction("Back", onClick = {
                    otp = ""
                    vm.cancelOtp()
                    vm.clearAuthError()
                }, color = c.grey, bold = false, fillWidth = true)
            } else if (showForgot) {
                // Forgot password: enter the account email, get a code,
                // then the OTP step (purpose "reset") and a new password.
                Text(
                    "Reset your password.",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "If an account exists, we will send a code.",
                    fontSize = 14.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(16.dp))
                AuthField(
                    label = "Email",
                    value = resetEmailInput,
                    onValueChange = { resetEmailInput = it; vm.clearAuthError() },
                    placeholder = "you@example.com",
                    keyboardType = KeyboardType.Email
                )
                if (error != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AuthMessageBox(error!!, isError = true)
                }
                Spacer(modifier = Modifier.height(20.dp))
                val (pressScale, pressSource) = rememberPressScale()
                Button(
                    onClick = { vm.requestPasswordReset(resetEmailInput) },
                    enabled = !busy,
                    interactionSource = pressSource,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).graphicsLayer(scaleX = pressScale, scaleY = pressScale),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    BusyButtonContent(busy, "Send reset code", "Sending...", c.onPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextAction("Back to log in", onClick = {
                    resetEmailInput = ""
                    vm.hideForgotPassword()
                    vm.clearAuthError()
                    vm.clearAuthNotice()
                }, underline = true, fillWidth = true)
            } else {
                // Preview: tabs container at y318.5 (24px below the card).
                AuthTabs(
                    options = listOf("Sign up", "Log in"),
                    selected = if (isSignup) 0 else 1,
                    onSelect = { i -> isSignup = i == 0; vm.clearAuthError(); vm.clearAuthNotice() }
                )
                // Preview: fields at y384.5 and y458.5, 60dp, 14px apart.
                Spacer(modifier = Modifier.height(14.dp))
                if (isSignup) {
                    AuthField(
                        label = "Name",
                        value = name,
                        onValueChange = { name = it; vm.clearAuthError() },
                        placeholder = "Your name"
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }
                AuthField(
                    label = "Email",
                    value = email,
                    onValueChange = { email = it; vm.clearAuthError() },
                    placeholder = "you@example.com",
                    keyboardType = KeyboardType.Email
                )
                Spacer(modifier = Modifier.height(14.dp))
                AuthField(
                    label = "Password",
                    value = password,
                    onValueChange = { password = it; vm.clearAuthError() },
                    placeholder = "At least 8 characters",
                    isPassword = true,
                    keyboardType = KeyboardType.Password
                )
                if (notice != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AuthMessageBox(notice!!, isError = false)
                }
                if (error != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AuthMessageBox(error!!, isError = true)
                }
                // Preview: primary button at y538.5 (20px below the last field),
                // 326x56, radius 16.
                Spacer(modifier = Modifier.height(20.dp))
                val (pressScale, pressSource) = rememberPressScale()
                Button(
                    onClick = {
                        if (isSignup) vm.signUp(name, email, password) else vm.logIn(email, password)
                    },
                    enabled = !busy,
                    interactionSource = pressSource,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).graphicsLayer(scaleX = pressScale, scaleY = pressScale),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    BusyButtonContent(
                        busy,
                        if (isSignup) "Create account" else "Log in",
                        if (isSignup) "Creating account..." else "Signing in...",
                        c.onPrimary
                    )
                }
                if (!isSignup) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextAction("Forgot your password?", onClick = { vm.showForgotPassword() }, underline = true, fillWidth = true)
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("contact@prognoslabs.xyz", fontSize = 12.sp, color = c.grey)
                Text("GitHub", fontSize = 12.sp, color = c.grey)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** Short "X left" countdown for the detail meta row, as the preview
 *  writes it ("3:24 left"): hours and minutes when long, minutes and
 *  seconds when short. */
fun shortTimeLeft(diffSec: Long): String {
    if (diffSec <= 0) return "Closed"
    val h = diffSec / 3600
    val m = (diffSec % 3600) / 60
    val s = diffSec % 60
    return if (h > 0) "${h}h ${m}m left" else "$m:${String.format("%02d", s)} left"
}

/**
 * v1.1.8: the market countdown ("3:24 left"), the one text on the
 * detail screen that ticks every second. It collects the per-second
 * clock itself, so only this one line recomposes each second; the
 * rest of the screen reads the per-minute clock and stays still.
 */
@Composable
fun TimeLeftText(vm: AppViewModel, endSec: Long) {
    val nowSec by vm.nowSec.collectAsState()
    val c = appColors()
    Text(
        shortTimeLeft(if (endSec > 0) endSec - nowSec else 0),
        fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey
    )
}

/**
 * Quick action, exactly as the preview draws it: a 50dp circle with a
 * 12.5sp/600 label below it. Deposit / Withdraw are pale-lime circles
 * with a lock in light mode; in dark mode Deposit is dark olive with a
 * lime lock and Withdraw is near-black with a white lock. Trade is a
 * black circle with lime swap arrows in light mode, lime with black
 * arrows in dark mode. v7 used 56dp grey circles and a chart icon.
 */
@Composable
fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, bg: Color? = null, tint: Color? = null, enabled: Boolean = true) {
    val c = appColors()
    val click = if (enabled) Modifier.clickable(role = Role.Button, onClickLabel = label) { onClick() } else Modifier
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = click) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .background(if (enabled) (bg ?: c.surface2) else c.surface2, RoundedCornerShape(25.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (enabled) (tint ?: c.ink) else c.grey, modifier = Modifier.size(24.dp))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) c.ink else c.grey)
    }
}

/**
 * v1.1.52: the header mic on a tab screen. It shows only with
 * Header placement; with Tab bar placement the centred tab bar
 * mic is the one mic (Daniel, 2026-12-08: the mic cannot appear
 * both up and down at once). Screens with no tab bar (market
 * detail, settings, notifications) keep their header mic in both
 * placements, so exactly one mic shows on every screen.
 */
@Composable
private fun TabScreenHeaderMic(vm: AppViewModel, leadingGap: Boolean = false) {
    // v1.1.65: one mic only, bottom centre. No header mic.
}

/**
 * v1.1.77: Edit watchlist. Every coin the ticker offers can
 * be picked or removed. Picks save on this phone at once and
 * the Home strip follows them. Plain rows, 48dp taps.
 */
@Composable
fun WatchlistEditDialog(
    ticker: List<TickerAsset>,
    selected: List<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = appColors()
    // The dialog shows the saved picks as they are. The strip
    // falls back to default coins if every pick was dropped.
    val picked = selected.map { it.trim().uppercase() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = {
            Text(
                "Edit watchlist",
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = c.ink
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Pick the coins on your Home screen.",
                    fontSize = 13.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(8.dp))
                ticker.forEach { a ->
                    val isPicked = a.asset.trim().uppercase() in picked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics { this.selected = isPicked }
                            .clickable(
                                role = Role.Button,
                                onClickLabel = a.asset
                            ) { onToggle(a.asset) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                ASSET_LABELS[a.asset] ?: a.asset,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.ink,
                                maxLines = 1
                            )
                            Text(a.asset, fontSize = 12.sp, color = c.grey, maxLines = 1)
                        }
                        Text(
                            if (isPicked) "Picked" else "Add",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPicked) c.ink else c.grey,
                            maxLines = 1
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) { Text("Done", fontWeight = FontWeight.Bold) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onOpenMarket: (String) -> Unit,
    onBrowseMarkets: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWallet: () -> Unit = {},
    onOpenTokens: () -> Unit = {},
    onOpenCryptoAsset: (String) -> Unit = {}
) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val auth by vm.auth.collectAsState()
    val dark by vm.darkMode.collectAsState()
    val alertsOn by vm.alertsEnabled.collectAsState()
    val watchAssets by vm.watchlistAssets.collectAsState()
    var showWatchlistEdit by remember { mutableStateOf(false) }
    val balance by vm.balance.collectAsState()
    val balanceUpdatedAtMs by vm.balanceUpdatedAtMs.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val pointsState by vm.points.collectAsState()
    val basket by vm.sportsBasket.collectAsState()
    val positions by vm.positions.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val link by vm.link.collectAsState()
    // v1.1.74: per-minute tick so expired 5 minute windows leave
    // the home list on time, not at the next refresh.
    val nowMinute by vm.nowMinute.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val rates by vm.rates.collectAsState()
    var category by remember { mutableStateOf(MarketCategory.SPORTS) }
    val firstName = auth.name.trim().split(" ").firstOrNull().orEmpty()
    val hasAlerts = alertsOn && home.flags.isNotEmpty()
    val tickerChg = remember(home.ticker) { home.ticker.mapNotNull { a -> a.chg24?.let { a.asset to it } }.toMap() }
    val balanceText = balance?.let { fmtMoney(it, currency, rates) }
    // v1.1.77: one state table. Unreachable with a known
    // wallet reads wallet linked, balance unavailable, with a
    // retry. Never Connect, Link wallet or Finish linking.
    val balanceFallback = walletSurfaceDecision(
        WalletSurface.HOME_BALANCE, tradingState, link.linkedAddress
    ).label
    LaunchedEffect(Unit) { vm.onDashboardEntered() }
    val sportsState by vm.sports.collectAsState()
    // v1.1.67: sports detail is its own full screen. It used to render
    // inside the Home scroll under the balance card, so its header
    // stayed stuck mid-page and Back was hard to reach.
    if (sportsState.selected != null) {
        Column(modifier = Modifier.fillMaxSize().background(c.background).verticalScroll(rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) })) {
            SportsSection(vm)
        }
        return
    }

    // v1.1.65: whole Home scrolls, header to last market.
    // v1.1.67: saveable scroll state, so refreshes and tab returns
    // do not jump the list back to the top.
    Column(modifier = Modifier.fillMaxSize().background(c.background).verticalScroll(rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) })) {
        // v1.1.70 B3: dark header band over the white sheet.
        Row(
            modifier = Modifier.fillMaxWidth().background(c.background).padding(horizontal = ScreenPad, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LogoImage(38, onDark = c.isDark)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Prognos Labs", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            // Search only where the full Prognos Labs title still
            // fits beside logo, bell and avatar. Below 390dp the
            // title clipped to Prog in code renders.
            if (LocalConfiguration.current.screenWidthDp >= 390) {
                HeaderIconButton(
                    icon = Icons.Filled.Search,
                    description = "Search markets",
                    onClick = onBrowseMarkets,
                    onDark = c.isDark
                )
            }
            HeaderIconButton(
                icon = Icons.Filled.Notifications,
                description = "Notifications",
                onClick = onOpenNotifications,
                showBadge = hasAlerts,
                onDark = c.isDark
            )
            TabScreenHeaderMic(vm, leadingGap = true)
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Settings" }
                    .clickable(role = Role.Button, onClickLabel = "Settings") { onOpenSettings() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(c.ink, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        firstName.take(1).ifBlank { "P" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = c.background
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = ScreenPad)) {
            Spacer(modifier = Modifier.height(14.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = c.headerBg),
                shape = RoundedCornerShape(12.dp),
                border = null
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("TOTAL BALANCE", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = c.headerGrey, modifier = Modifier.weight(1f))
                        // Wallet chip lives in the lime strip, not the
                        // header row: header space goes to the full
                        // title at every width, chip keeps Connect,
                        // Link wallet, address, balance and menu.
                        WalletHeaderChip(vm, onDark = true)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        if (!tradingDataLoaded) "— USDT" else balanceText ?: if (tradingState is TradingState.NotLinked) "— USDT" else balanceFallback,
                        // Fit 320dp: long balances step down, never ellipsis money.
                        fontSize = when {
                            balanceText == null && balanceFallback.length > 22 -> 20.sp
                            balanceText == null -> 30.sp
                            balanceText.length <= 11 -> 40.sp
                            balanceText.length <= 14 -> 30.sp
                            else -> 25.sp
                        },
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (balanceText == null && tradingDataLoaded && tradingState is TradingState.NotLinked) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Link wallet to start", fontSize = 14.sp, color = c.headerGrey)
                    }
                    val pointsTotal = (pointsState as? PointsUiState.Content)?.data?.pointsTotal
                    if (vaultBalance != null || pointsTotal != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(vaultBalance?.let { "Vault " + fmtMoney(it, currency, rates) } ?: "", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (pointsTotal != null) Text("Points $pointsTotal", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                        }
                    }
                    if (
                        (tradingState is TradingState.Unreachable ||
                            tradingState is TradingState.Linked) &&
                        tradingDataLoaded
                    ) {
                        // v1.1.77: kept balance is labelled with
                        // when it loaded. Try again retries in
                        // the app, past the throttle.
                        val asOf = if (balanceText != null) {
                            balanceAsOfText(balanceUpdatedAtMs)
                        } else {
                            null
                        }
                        if (asOf != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(asOf, fontSize = 13.sp, color = c.headerGrey)
                        }
                        if (tradingState is TradingState.Unreachable) {
                            TextAction(
                                "Try again",
                                onClick = { vm.retryTrading() },
                                color = Color.White,
                                center = false
                            )
                        }
                    }
                }
            }
            // v1.1.74: a link tap that could not open the browser
            // says so here, where the tap happened.
            if (link.isError && link.message != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(link.message!!, fontSize = 13.sp, color = c.ask)
            }
            Spacer(modifier = Modifier.height(12.dp))
            // B3 exact: three white icon cards under lime strip.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(Triple(Icons.Filled.ArrowDownward, "Deposit", TradingLock.depositsOpen), Triple(Icons.Filled.ArrowUpward, "Withdraw", TradingLock.withdrawalsOpen), Triple(Icons.Filled.SwapHoriz, "Move", true), Triple(Icons.Filled.ChevronRight, "Referral", true)).forEach { (icon, label, open) ->
                    Card(modifier = Modifier.weight(1f).heightIn(min = 78.dp).clickable(role = Role.Button, onClickLabel = label, enabled = open) { when (label) { "Deposit" -> vm.requestWalletConnect("deposit"); "Withdraw" -> vm.openMoneyScreen("withdraw"); "Referral" -> vm.requestWalletConnect("referral"); else -> onOpenWallet() } }, shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = c.surface), border = androidx.compose.foundation.BorderStroke(1.dp, c.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(modifier = Modifier.size(40.dp).background(Color(0xFF111111), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp)) }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            // D3 nav: Tokens is findable from Home, not a tab.
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .semantics { contentDescription = "Tokens" }
                    .clickable(role = Role.Button, onClickLabel = "Tokens") { onOpenTokens() },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = c.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tokens", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, maxLines = 1)
                        Text("NEW / USDC · Not open yet", fontSize = 12.sp, color = c.grey, maxLines = 1)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = c.grey, modifier = Modifier.size(20.dp))
                }
            }
            // v1.1.77: watchlist strip is the coins the person
            // picked, priced from the ticker. Edit opens the
            // coin picker. A card tap opens Crypto filtered to
            // that coin. It never opens one guessed market.
            if (home.ticker.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Watchlist", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, modifier = Modifier.weight(1f))
                    Text("Edit", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.grey,
                        modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Edit watchlist") { showWatchlistEdit = true }.padding(top = 14.dp))
                }
                val stripCoins = watchlistTickerAssets(watchAssets, home.ticker)
                if (stripCoins.isEmpty()) {
                    Text(
                        "No coins picked. Tap Edit to add coins.",
                        fontSize = 14.sp, color = c.grey
                    )
                } else {
                    stripCoins.chunked(3).forEach { rowCoins ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowCoins.forEach { a ->
                                Card(
                                    modifier = Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = a.asset) { onOpenCryptoAsset(a.asset) },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = c.surface),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(a.asset, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, maxLines = 1, textAlign = TextAlign.Center)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(fmtTickerPrice(a.price), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        ChangePill(a.chg24)
                                    }
                                }
                            }
                            repeat(3 - rowCoins.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
                if (showWatchlistEdit) {
                    WatchlistEditDialog(
                        ticker = home.ticker,
                        selected = watchAssets,
                        onToggle = { vm.toggleWatchAsset(it) },
                        onDismiss = { showWatchlistEdit = false }
                    )
                }
            }
            if (positions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = "Wallet") { onOpenWallet() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Your positions", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink, modifier = Modifier.weight(1f))
                    Text("See all", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.grey)
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = c.grey, modifier = Modifier.size(18.dp))
                }
            }
        }
        MarketCategoryToggle(selected = category, onSelect = { category = it })
        Spacer(modifier = Modifier.height(12.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            if (category == MarketCategory.SPORTS) {
                SportsSection(vm)
            } else if (home.loading && home.markets.isEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad)) { SkeletonRows(4) }
            } else if (home.error && home.markets.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().height(240.dp).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Markets could not be loaded.", textAlign = TextAlign.Center, color = c.ink)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { vm.refreshAll() },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary)
                    ) { Text("Try again") }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cryptoMarkets(home.markets, nowMinute * 60).forEach { m -> key(m.id) {
                        MarketRow(
                            market = m,
                            starred = marketInWatchlist(m, watchAssets),
                            onStar = { vm.toggleWatch(m) },
                            onClick = { onOpenMarket(m.id) },
                            chg24 = tickerChg[m.asset]
                        )
                    } }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

/** The gain colour on this theme: lime on dark, the readable
 * green on light. Losses keep the theme ask colour. */
private fun pnlPositiveColor(c: AppColors): Color = c.ink

/** The points accent on this theme: lime on dark, green on light. */
private fun pointsAccent(c: AppColors): Color = c.ink

/** The home Points row (v1.1.51, variant A): the label left,
 * the lime total right, a chevron into the profile. */
@Composable
fun PointsRow(points: PointsUiState, onClick: () -> Unit) {
    val c = appColors()
    val description = when (points) {
        is PointsUiState.Content -> "Prognos Points, " + points.data.pointsTotal + " points. Open profile."
        is PointsUiState.NotLinked -> "Prognos Points. Link a wallet to earn points. Open profile."
        is PointsUiState.Error -> "Prognos Points unavailable. Open profile."
        is PointsUiState.Loading -> "Prognos Points loading. Open profile."
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = c.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics { contentDescription = description }
                .clickable(role = Role.Button, onClickLabel = "Open profile") { onClick() }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Prognos Points",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                modifier = Modifier.weight(1f)
            )
            when (points) {
                is PointsUiState.Content -> {
                    Text(
                        points.data.pointsTotal.toString(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = PrognosMonoFamily,
                        color = pointsAccent(c)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("pts", fontSize = 13.sp, color = c.grey)
                }
                is PointsUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(14.dp)
                            .background(c.surface2, RoundedCornerShape(4.dp))
                    )
                }
                is PointsUiState.NotLinked -> {
                    Text("Link wallet", fontSize = 13.sp, color = c.grey)
                }
                is PointsUiState.Error -> {
                    Text("Unavailable", fontSize = 13.sp, color = c.grey)
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = c.grey,
                modifier = Modifier.size(20.dp)
            )
        }
        HorizontalDivider(color = c.border)
    }
}

/**
 * v1.1.52: the quiet freshness line that replaces the old
 * auto-refresh clock-stamp status narration
 * (Daniel, 2026-12-08). Fresh under 60 seconds reads "Updated
 * just now"; 60 seconds to 5 minutes reads "Updated X min ago";
 * older than 5 minutes, or a failed refresh, reads the plain
 * warning. Nothing loaded yet reads nothing. A timestamp ahead
 * of the clock (server clock skew) counts as fresh.
 */
fun freshnessStatusText(
    updatedAtMs: Long?,
    nowMs: Long,
    refreshFailed: Boolean,
    staleWarning: String
): String? {
    if (refreshFailed) return staleWarning
    if (updatedAtMs == null) return null
    val ageMs = nowMs - updatedAtMs
    return when {
        ageMs < 60_000L -> "Updated just now"
        ageMs <= 300_000L -> "Updated " + (ageMs / 60_000L) + " min ago"
        else -> staleWarning
    }
}

/** The Daily PnL board (v1.1.51, variant A): the TODAY header
 * with the quiet freshness line, the winners and losers tables and
 * the own-standing line. */
@Composable
fun DailyPnlSection(state: LeaderboardUiState, nowMs: Long, onRetry: () -> Unit) {
    val c = appColors()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "TODAY",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "Daily PnL",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.ink
                )
            }
            // v1.1.52: one quiet freshness line. The loading and
            // error bodies below carry their own words, so the
            // header line speaks only for loaded data.
            val status = (state as? LeaderboardUiState.Content)?.let {
                freshnessStatusText(
                    updatedAtMs = it.data.updatedAtEpochSec?.times(1000L),
                    nowMs = nowMs,
                    refreshFailed = false,
                    staleWarning = "Board may be out of date"
                )
            }
            if (status != null) {
                Text(status, fontSize = 12.sp, color = c.grey)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        when (state) {
            is LeaderboardUiState.Loading -> BoardSkeletonRows(count = 4)
            is LeaderboardUiState.Error -> {
                Text(
                    "The board could not be loaded. Check your connection and try again.",
                    fontSize = 14.sp,
                    color = c.grey
                )
                TextAction("Try again", onClick = onRetry, center = false)
            }
            is LeaderboardUiState.Content -> {
                val data = state.data
                if (data.empty) {
                    Text(
                        "No trades yet today. The board opens with the first settled trade.",
                        fontSize = 14.sp,
                        color = c.grey
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    BoardSkeletonRows(count = 3, placeholder = true)
                } else {
                    if (data.winners.isNotEmpty()) {
                        BoardTable(
                            title = "WINNERS",
                            sideNote = "Top 5 today",
                            rows = data.winners,
                            winners = true
                        )
                    }
                    if (data.losers.isNotEmpty()) {
                        if (data.winners.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(20.dp))
                        }
                        BoardTable(
                            title = "LOSERS",
                            sideNote = "Largest loss first",
                            rows = data.losers,
                            winners = false
                        )
                    }
                    ownStandingText(data.me)?.let { standing ->
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = c.border)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(standing, fontSize = 13.sp, color = c.grey)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            "Daily PnL, Lagos day. Refreshes as trades settle. " +
                "Tied traders share a rank. First to the figure is listed first.",
            fontSize = 13.sp,
            color = c.grey
        )
    }
}

/** One board table: the section head, the column head, the rows. */
@Composable
private fun BoardTable(title: String, sideNote: String, rows: List<BoardRow>, winners: Boolean) {
    val c = appColors()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                color = c.ink
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(c.border)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(sideNote, fontSize = 12.sp, color = c.grey)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("#", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.grey, modifier = Modifier.width(28.dp))
            Spacer(modifier = Modifier.width(46.dp))
            Text(
                "TRADER",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = c.grey,
                modifier = Modifier.weight(1f)
            )
            Text(
                "PNL",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = c.grey,
                textAlign = TextAlign.End,
                modifier = Modifier.width(92.dp)
            )
            Text(
                "%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = c.grey,
                textAlign = TextAlign.End,
                modifier = Modifier.width(62.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        for ((index, row) in rows.withIndex()) {
            if (index > 0) HorizontalDivider(color = c.border)
            BoardRowView(row = row, winners = winners)
        }
    }
}

/** One board row. The reader's row sits on a lime tint with a
 * lime edge and the YOU pill; a shared rank carries TIED. */
@Composable
private fun BoardRowView(row: BoardRow, winners: Boolean) {
    val c = appColors()
    val figureColor = if (winners) pnlPositiveColor(c) else c.ask
    val pct = formatPnlPct(row.pnlPct)
    val handle = boardDisplayName(row.name)
    val rowDescription = buildString {
        append("Rank ")
        append(row.rank)
        append(", ")
        append(handle)
        if (row.tied) append(", tied")
        if (row.you) append(", you")
        append(", ")
        append(formatPnl(row.pnl))
        if (pct.isNotEmpty()) {
            append(", ")
            append(pct)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                if (row.you) {
                    Modifier.background(
                        c.surface2,
                        RoundedCornerShape(10.dp)
                    )
                } else Modifier
            )
            .semantics { contentDescription = rowDescription }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (row.you) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(36.dp)
                    .background(Lime, RoundedCornerShape(2.dp))
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            row.rank.toString(),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PrognosMonoFamily,
            color = c.ink,
            modifier = Modifier.width(if (row.you) 20.dp else 28.dp)
        )
        TraderAvatar(name = row.name, isYou = row.you)
        Spacer(modifier = Modifier.width(10.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                handle,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (row.tied) {
                Spacer(modifier = Modifier.width(8.dp))
                BoardPill("TIED", filled = false)
            }
            if (row.you) {
                Spacer(modifier = Modifier.width(8.dp))
                BoardPill("YOU", filled = true)
            }
        }
        Text(
            formatPnl(row.pnl),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = PrognosMonoFamily,
            color = figureColor,
            textAlign = TextAlign.End,
            modifier = Modifier.width(92.dp)
        )
        Text(
            pct,
            fontSize = 13.sp,
            fontFamily = PrognosMonoFamily,
            color = figureColor,
            textAlign = TextAlign.End,
            modifier = Modifier.width(62.dp)
        )
    }
}

/** Quiet placeholder rows for the loading and empty board. */
@Composable
private fun BoardSkeletonRows(count: Int, placeholder: Boolean = false) {
    val c = appColors()
    Column(modifier = Modifier.fillMaxWidth()) {
        for (i in 1..count) {
            if (i > 1) HorizontalDivider(color = c.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (placeholder) i.toString() else "",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = PrognosMonoFamily,
                    color = c.grey2,
                    modifier = Modifier.width(28.dp)
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(c.surface2, CircleShape)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .width(90.dp)
                        .height(12.dp)
                        .background(c.surface2, RoundedCornerShape(6.dp))
                )
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(12.dp)
                        .background(c.surface2, RoundedCornerShape(6.dp))
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketsScreen(
    vm: AppViewModel,
    onOpenMarket: (String) -> Unit,
    initialTab: Int? = null,
    onInitialTabConsumed: () -> Unit = {},
    forcedCategory: MarketCategory? = null,
    onCategoryTab: (MarketCategory) -> Unit = {}
) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val storedCategory by vm.marketCategory.collectAsState()
    // D3 tabs force the category: Sports tab is sports, Crypto
    // tab is crypto, with no flash of the stored category.
    val category = forcedCategory ?: storedCategory
    LaunchedEffect(forcedCategory) {
        if (forcedCategory != null) vm.setMarketCategory(forcedCategory)
    }
    // v1.1.8: the per-second clock was collected here and passed to
    // every market row, which never used it, so the whole list
    // recomposed every second for nothing. Rows now read the
    // per-minute clock only where a time is shown.
    val watchAssets by vm.watchlistAssets.collectAsState()
    val cryptoAssetFilter by vm.cryptoAssetFilter.collectAsState()
    var showWatchlistEdit by remember { mutableStateOf(false) }
    // v1.1.52: the per-minute clock drives the freshness line.
    val nowMinute by vm.nowMinute.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(MarketFilter.ALL) }
    var sector by remember { mutableStateOf("all") }
    var sectorMenu by remember { mutableStateOf(false) }
    var tabIdx by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf(PAGE_SIZE) }
    LaunchedEffect(query, filter, sector) { shown = PAGE_SIZE }
    // v1.1.77: a Home watchlist card tap lands here filtered
    // to that coin. Open markets only, soonest ending first,
    // from the crypto list order. No guessed single market.
    LaunchedEffect(cryptoAssetFilter) {
        val asset = cryptoAssetFilter
        if (asset != null) {
            sector = asset
            filter = MarketFilter.ALL
            tabIdx = 0
            query = ""
        }
    }
    // "See all" on the dashboard watchlist lands here with the
    // Watchlist tab picked.
    LaunchedEffect(initialTab) {
        if (initialTab != null) {
            tabIdx = initialTab
            filter = when (initialTab) {
                1 -> MarketFilter.GAINERS
                2 -> MarketFilter.LOSERS
                3 -> MarketFilter.WATCHLIST
                4 -> MarketFilter.ENDING_SOON
                else -> MarketFilter.ALL
            }
            onInitialTabConsumed()
        }
    }

    val cryptoHome = remember(home.markets, nowMinute) { cryptoMarkets(home.markets, nowMinute * 60) }
    val sectors = remember(cryptoHome) {
        val counts = linkedMapOf<String, Pair<String, Int>>()
        for (m in cryptoHome) {
            val key = m.sectorKey
            val cur = counts[key]
            counts[key] = Pair(m.sectorLabel, (cur?.second ?: 0) + 1)
        }
        counts.entries.sortedByDescending { it.value.second }
            .map { Triple(it.key, it.value.first, it.value.second) }
    }
    val tickerChg = remember(home.ticker) { home.ticker.mapNotNull { a -> a.chg24?.let { a.asset to it } }.toMap() }
    // The preview's "Ending soon" is a TAB, not a sort dropdown: the list
    // is always ordered by what ends soonest. v7 added a sort dropdown
    // the preview does not have, and a "Markets" title row, a refresh icon
    // and a scrolling ticker strip it does not have either. All gone.
    val visible = remember(cryptoHome, query, filter, sector, watchAssets, tickerChg) {
        xyz.prognoslabs.app.data.sortMarkets(
            filterMarkets(cryptoHome, query, filter, sector, watchAssets.toSet(), tickerChg),
            if (filter == MarketFilter.ENDING_SOON) {
                xyz.prognoslabs.app.data.MarketSort.ENDING_SOON
            } else {
                xyz.prognoslabs.app.data.MarketSort.DEFAULT
            }
        )
    }
    val displayed = remember(visible, shown) { pageMarkets(visible, shown) }
    val sectorLabel = if (sector == "all") {
        "All assets"
    } else {
        sectors.find { it.first == sector }?.second
            ?: ASSET_LABELS[sector]
            ?: sector
    }

    val sportsState by vm.sports.collectAsState()
    if (category == MarketCategory.SPORTS && sportsState.selected != null) {
        Column(modifier = Modifier.fillMaxSize().background(c.background).verticalScroll(rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) })) {
            SportsSection(vm)
        }
        return
    }
    Box(modifier = Modifier.fillMaxSize().background(c.background)) {
    // v1.1.65: whole Markets page scrolls.
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) })) {
        // v1.1.15: the mic is a header button in the layout, never
        // a floating button over the rows. The header sits above
        // the loading and error gates, like the dashboard header,
        // so the mic is there even while the list loads.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LogoImage(38)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(if (category == MarketCategory.SPORTS) "Sports" else "Crypto", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, maxLines = 1)
                Text(if (category == MarketCategory.SPORTS) "Live matches" else "5 minute markets", fontSize = 11.sp, color = c.grey, maxLines = 1)
            }
            // v1.1.52: shown only with Header placement.
            TabScreenHeaderMic(vm); WalletHeaderChip(vm)
        }
        MarketCategoryToggle(
            selected = category,
            onSelect = { if (forcedCategory != null) onCategoryTab(it) else vm.setMarketCategory(it) }
        )
        if (category == MarketCategory.SPORTS) {
            SportsSection(vm)
            return@Column
        }
        if (home.loading && home.markets.isEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad, vertical = 12.dp)) { SkeletonRows(4) }
            return@Column
        }
        if (home.error && home.markets.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().height(240.dp).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Markets could not be loaded. Check your connection and try again.", textAlign = TextAlign.Center, color = c.ink)
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { vm.refreshAll() },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary)
                ) {
                    Text("Try again", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            return@Column
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                // Preview: search field, bg #F4F4F0, radius 14, min-height 44.
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search coin", color = c.grey) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = c.grey) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = c.grey, modifier = Modifier.size(20.dp))
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = c.surface2,
                        focusedContainerColor = c.surface2,
                        unfocusedBorderColor = c.border,
                        focusedBorderColor = c.border
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .semantics { contentDescription = "Search markets" }
                )
                Spacer(modifier = Modifier.height(12.dp))
                // Preview: wrapped rows of outlined pills. "Ending soon" is
                // the last pill, not a dropdown.
                FilterPills(
                    options = listOf("All", "Gainers", "Losers", "Watchlist", "Ending soon"),
                    selected = tabIdx,
                    onSelect = { i ->
                        tabIdx = i
                        when (i) {
                            0 -> filter = MarketFilter.ALL
                            1 -> filter = MarketFilter.GAINERS
                            2 -> filter = MarketFilter.LOSERS
                            3 -> filter = MarketFilter.WATCHLIST
                            4 -> filter = MarketFilter.ENDING_SOON
                        }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                // Preview: "All assets" dropdown pill + "N markets" text.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        OutlinedButton(
                            onClick = { sectorMenu = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 0.dp)
                        ) {
                            Text(
                                sectorLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = c.ink)
                        }
                        DropdownMenu(expanded = sectorMenu, onDismissRequest = { sectorMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("All assets (${marketCountText(cryptoHome.size)})") },
                                onClick = {
                                    sector = "all"
                                    vm.clearCryptoAssetFilter()
                                    sectorMenu = false
                                }
                            )
                            for ((key, label, n) in sectors) {
                                DropdownMenuItem(
                                    text = { Text("$label (${marketCountText(n)})") },
                                    onClick = {
                                        sector = key
                                        if (key != cryptoAssetFilter) {
                                            vm.clearCryptoAssetFilter()
                                        }
                                        sectorMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        if (filter == MarketFilter.ENDING_SOON) {
                            "${marketCountText(visible.size)} ending in the next 24 hours"
                        } else {
                            marketCountText(visible.size)
                        },
                        fontSize = 13.sp,
                        color = c.grey,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f).padding(start = 8.dp)
                    )
                }
                // v1.1.52: quiet freshness wording instead of the
                // clock stamp. A failed refresh warns plainly.
                val freshness = freshnessStatusText(
                    updatedAtMs = home.lastUpdatedMs,
                    nowMs = nowMinute * 60_000L,
                    refreshFailed = home.error,
                    staleWarning = "Prices may be out of date"
                )
                if (freshness != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        freshness,
                        fontSize = 12.sp,
                        color = c.grey
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            if (displayed.isEmpty()) {
                Column {
                    Spacer(modifier = Modifier.height(24.dp))
                    when {
                        // v1.1.77: the Watchlist tab follows the
                        // picked coins. Empty means no live
                        // market for them right now, with Edit
                        // to change the coins. Never a bare
                        // No markets match beside a full strip.
                        filter == MarketFilter.WATCHLIST -> DesignedEmptyState(
                            Icons.Outlined.StarOutline,
                            "No markets yet",
                            "No live markets for your coins right now.",
                            actionLabel = "Edit",
                            onAction = { showWatchlistEdit = true }
                        )
                        sector != "all" && query.isBlank() -> DesignedEmptyState(
                            Icons.Filled.Search,
                            "No markets yet",
                            "No live $sectorLabel markets right now.",
                            actionLabel = "All assets",
                            onAction = {
                                sector = "all"
                                vm.clearCryptoAssetFilter()
                            }
                        )
                        else -> DesignedEmptyState(
                            Icons.Filled.Search,
                            "No markets match",
                            "Try a different search or filter."
                        )
                    }
                }
            } else {
                displayed.forEachIndexed { index, m -> key(m.id) {
                    // CI354/355: expand only when the last row is
                    // near the viewport. A composition trigger in
                    // this scrolling Column expanded at once to
                    // the whole list, composing every row and
                    // starting every load before any scroll.
                    val lastRow = index == displayed.size - 1 && shown < visible.size
                    Box(
                        modifier = if (lastRow) Modifier.fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                if (xyz.prognoslabs.app.model.endlessShouldExpand(
                                        coords.positionInRoot().y,
                                        runCatching { coords.findRootCoordinates().size.height }.getOrDefault(0)
                                    )
                                ) {
                                    val next = xyz.prognoslabs.app.model.endlessShown(
                                        shown, visible.size, PAGE_SIZE
                                    )
                                    if (next > shown) shown = next
                                }
                            } else Modifier.fillMaxWidth()
                    ) {
                        MarketRow(
                            market = m,
                            starred = marketInWatchlist(m, watchAssets),
                            onStar = { vm.toggleWatch(m) },
                            onClick = { onOpenMarket(m.id) },
                            chg24 = tickerChg[m.asset]
                        )
                    }
                } }
                Column {
                    Spacer(modifier = Modifier.height(16.dp))
                    if (visible.size > PAGE_SIZE && shown >= visible.size) {
                        Text(
                            "Showing all ${marketCountText(visible.size)}.",
                            fontSize = 13.sp,
                            color = c.grey,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (showWatchlistEdit) {
        WatchlistEditDialog(
            ticker = home.ticker,
            selected = watchAssets,
            onToggle = { vm.toggleWatchAsset(it) },
            onDismiss = { showWatchlistEdit = false }
        )
    }
    }
}

@Composable
private fun WalletPositionsSection(vm: AppViewModel, onBrowseMarkets: () -> Unit) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val balance by vm.balance.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val positions by vm.positions.collectAsState()
    val orders by vm.orders.collectAsState()
    val tradingDataError by vm.tradingDataError.collectAsState()
    val claims by vm.claims.collectAsState()
    val claimsTotal by vm.claimsTotal.collectAsState()
    val moneyMessage by vm.moneyMessage.collectAsState()
    val moneyIsError by vm.moneyMessageIsError.collectAsState()
    val moneyBusy by vm.moneyBusy.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val rates by vm.rates.collectAsState()
    var showVaultInfo by remember { mutableStateOf(false) }
    val vaultNow = vaultBalance
    val balanceNow = balance
    val positionsValue: Double? = if (positions.isEmpty()) {
        null
    } else {
        var total = 0.0
        var complete = true
        for (pos in positions) {
            val market = home.markets.find { m -> m.outcomes.any { it.tokenId == pos.tokenId } }
            val qty = pos.quantity?.toDoubleOrNull()
            val price = positionCurrentPrice(pos, market)
            if (qty == null || price == null) {
                complete = false
                break
            }
            total += qty * price
        }
        if (complete) total else null
    }
    val hasHoldings = (balanceNow ?: 0.0) > 0.0 || (vaultNow ?: 0.0) > 0.0 || (positionsValue ?: 0.0) > 0.0
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader("Holdings")
        Spacer(modifier = Modifier.height(8.dp))
        if (!tradingDataLoaded) {
            LoadingRow("Loading holdings")
        } else if (hasHoldings) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = c.surface),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if ((balanceNow ?: 0.0) > 0.0) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Trading balance", fontSize = 14.sp, color = c.grey, modifier = Modifier.weight(1f))
                            Text(
                                fmtMoney(balanceNow, currency, rates),
                                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1
                            )
                        }
                    }
                    if ((vaultNow ?: 0.0) > 0.0) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .clickable(role = Role.Button, onClickLabel = "How Vault works") { showVaultInfo = true },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Vault", fontSize = 14.sp, color = c.grey, modifier = Modifier.weight(1f))
                            Text(
                                fmtMoney(vaultNow, currency, rates),
                                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = c.grey,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (positionsValue != null && positionsValue > 0.0) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Positions", fontSize = 14.sp, color = c.grey, modifier = Modifier.weight(1f))
                            Text(
                                fmtMoney(positionsValue, currency, rates),
                                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
            HorizontalEmptyState(
                Icons.Filled.AccountBalanceWallet,
                "No holdings yet",
                "Your assets will show here once you deposit.",
                "Deposit",
                { vm.requestWalletConnect("deposit") },
                actionEnabled = TradingLock.depositsOpen,
                actionPrimary = false
            )
        }
        Spacer(modifier = Modifier.height(SectionGap))
        SectionHeader("Positions")
        Spacer(modifier = Modifier.height(8.dp))
        if (!tradingDataLoaded) {
            LoadingRow("Loading positions")
        } else if (tradingDataError != null) {
            Text(tradingDataError!!, fontSize = 13.sp, color = c.ask)
            TextAction("Try again", onClick = { vm.refreshTrading(force = true) }, center = false)
        } else if (positions.isNotEmpty()) {
            for (pos in positions) {
                PositionRow(pos, home.markets.find { m -> m.outcomes.any { it.tokenId == pos.tokenId } })
                HorizontalDivider(color = c.border)
            }
        } else {
            HorizontalEmptyState(
                Icons.Filled.ShowChart,
                "No open positions yet",
                "Your positions will show here.",
                "Browse markets",
                onBrowseMarkets
            )
        }
        Spacer(modifier = Modifier.height(SectionGap))
        if (moneyMessage != null) {
            Text(moneyMessage!!, fontSize = 14.sp, color = if (moneyIsError) c.ask else c.bid)
            Spacer(modifier = Modifier.height(SectionGap))
        }
        ClaimsSection(claims, moneyBusy, claimsTotal) { vm.claimWinnings(it) }
        Spacer(modifier = Modifier.height(SectionGap))
        OpenOrdersSection(orders, moneyBusy) { vm.cancelOrder(it) }
        Spacer(modifier = Modifier.height(SectionGap))
        SectionHeader("History")
        Spacer(modifier = Modifier.height(8.dp))
        if (!tradingDataLoaded) {
            LoadingRow("Loading history")
        } else if (orders.any { !isOpenOrderStatus(it.status) }) {
            for (order in orders.filter { !isOpenOrderStatus(it.status) }) {
                OrderRow(order, home.markets.find { m -> m.outcomes.any { it.tokenId == order.tokenId } })
                HorizontalDivider(color = c.border)
            }
        } else {
            HorizontalEmptyState(
                Icons.Filled.History,
                "No history yet",
                "Settled markets will show here."
            )
        }
    }
    if (showVaultInfo) {
        VaultInfoDialog(onDismiss = { showVaultInfo = false })
    }
}

@Composable
fun NotificationsScreen(vm: AppViewModel, onBack: () -> Unit, onOpenMarket: (String) -> Unit = {}) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val alertsOn by vm.alertsEnabled.collectAsState()
    val flags = home.flags

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(c.background).padding(horizontal = ScreenPad)) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClick = onBack)
            Text("Notifications", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.ink, modifier = Modifier.weight(1f))
            // No tab bar on this screen: this header mic is the
            // one mic in both placements (v1.1.52).
            // v1.1.65: no header mic; bottom centre mic only.
        }
        Spacer(modifier = Modifier.height(16.dp))
        // v1.1.54: user set BTC and ETH alerts plus automatic round
        // level and big move alerts, inside this existing screen.
        if (alertsOn) {
            PriceAlertsSection()
            Spacer(modifier = Modifier.height(24.dp))
        }
        // The price-alerts toggle in Settings is real. When alerts
        // are off, this screen says so instead of showing old alerts.
        if (!alertsOn) {
            DesignedEmptyState(
                Icons.Filled.Notifications,
                "Price alerts are off",
                "Turn price alerts back on in Settings."
            )
        } else if (home.loading && home.markets.isEmpty() && flags.isEmpty()) {
            LoadingRow("Loading alerts")
        } else if (flags.isEmpty()) {
            DesignedEmptyState(
                Icons.Filled.Notifications,
                "No alerts yet",
                "Price alerts will appear here."
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                flags.forEach { f ->
                    val market = home.markets.find { it.id == f.marketId }
                    Card(
                        onClick = { if (market != null) onOpenMarket(market.id) },
                        enabled = market != null,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        colors = CardDefaults.cardColors(containerColor = c.surface),
                        shape = RoundedCornerShape(CardRadius),
                        border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    notificationKindTitle(f.kind),
                                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink
                                )
                                if (market != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(market.question, fontSize = 14.sp, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                if (!f.reason.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(f.reason, fontSize = 13.sp, color = c.grey)
                                }
                            }
                            if (market != null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = "Open market",
                                    tint = c.grey,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Settings, opened from the profile avatar on the Dashboard (v9).
 *  Profile, Authentication (change password + sign out), Appearance
 *  (dark mode), Notifications (price-alerts toggle), About. Same card
 *  style, spacing and fonts as the rest of the app. */
/**
 * v1.1.14: the four account settings that live as compact drop-down
 * rows in Settings, in order. Each row is one small header that
 * expands in place; the content behind it is unchanged.
 */
enum class SettingsRowId(val title: String) {
    WALLET("Link wallet"),
    CHANGE_PASSWORD("Change password"),
    CURRENCY("Currency"),
    TRADE_SIZE("Default trade size")
}

/** The four drop-down rows, in the order Settings shows them. */
fun settingsDropDownRows(): List<SettingsRowId> = SettingsRowId.entries.toList()

/**
 * One compact settings row: a single header line with the setting
 * name, its current value and a chevron, expanding in place to the
 * setting itself. Closed it is one short row; open it shows only
 * that setting, never a large menu block.
 */
@Composable
fun SettingsDropDownRow(
    row: SettingsRowId,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val c = appColors()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        shape = RoundedCornerShape(CardRadius),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (expanded) "Collapse ${row.title}" else "Expand ${row.title}"
                    ) { onToggle() }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    row.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(summary, fontSize = 14.sp, lineHeight = 18.sp, color = c.grey, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    Icons.Filled.ArrowDropDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = c.grey,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = if (expanded) 180f else 0f }
                )
            }
            if (expanded) {
                HorizontalDivider(color = c.border)
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    content()
                }
            }
        }
    }
}

/** Settings points: few clear words only. */
@Composable
fun ProfilePointsSection(state: PointsUiState, onRetry: () -> Unit) {
    val c = appColors()
    val total = when (state) {
        is PointsUiState.Content -> state.data.pointsTotal.toString()
        else -> "-"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        shape = RoundedCornerShape(CardRadius),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Points", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink, modifier = Modifier.weight(1f))
                Text(total, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Trades", fontSize = 15.sp, color = c.grey, modifier = Modifier.weight(1f))
                Text("$10 = 1 point", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Referrals", fontSize = 15.sp, color = c.grey, modifier = Modifier.weight(1f))
                Text("$100 = 1 point", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink)
            }
            if (state is PointsUiState.Error) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    "Points unavailable. Check your connection.",
                    fontSize = 14.sp, color = c.grey
                )
                TextAction("Try again", onClick = onRetry, center = false)
            }
            if (state is PointsUiState.NotLinked) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    "Link a wallet to earn points.",
                    fontSize = 14.sp, color = c.grey
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenChangePassword: () -> Unit = {}
) {
    val c = appColors()
    val auth by vm.auth.collectAsState()
    val dark by vm.darkMode.collectAsState()
    val alertsOn by vm.alertsEnabled.collectAsState()
    val link by vm.link.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val defaultAmount by vm.defaultTradeAmount.collectAsState()
    val feedbackOptIn by vm.voiceFeedbackOptIn.collectAsState()
    val voiceLanguage by vm.voiceLanguage.collectAsState()
    val micPosition by vm.micPosition.collectAsState()
    val crashReport by vm.lastCrashReport.collectAsState()
    val points by vm.points.collectAsState()
    val referral by vm.referral.collectAsState()
    val tradingSince by vm.tradingSinceEpochSec.collectAsState()
    // v1.1.51: points refresh on entry, then ride the home cadence.
    LaunchedEffect(Unit) { vm.onProfileEntered() }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    val tradeSizeBringIntoView = remember { BringIntoViewRequester() }
    var crashCopied by remember { mutableStateOf(false) }
    var tradeSizeInput by remember(defaultAmount) { mutableStateOf(defaultAmount) }
    var expandedRow by remember { mutableStateOf<SettingsRowId?>(null) }

    val initial = (auth.name.trim().take(1).ifBlank { auth.email.trim().take(1) }.ifBlank { "P" }).uppercase()
    val displayName = auth.name.trim().ifBlank { "Prognos Labs" }

    Column(modifier = Modifier.fillMaxSize().background(c.background).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPad)) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClick = onBack)
            Spacer(modifier = Modifier.width(12.dp))
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
            // v1.1.15: the mic is a header button in the layout,
            // never a floating button over the voice toggle.
            // No tab bar on this screen: this header mic is the
            // one mic in both placements (v1.1.52).
            Spacer(modifier = Modifier.weight(1f))
            // v1.1.65: no header mic; bottom centre mic only.
        }
        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(
                            Color(0xFF111111),
                            RoundedCornerShape(28.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        initial,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(displayName, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = c.ink)
                    tradingSinceText(tradingSince)?.let { since ->
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(since, fontSize = 13.sp, lineHeight = 17.sp, color = c.grey)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        // v1.1.51 (variant A): the points card, the traded stats
        // and recent points sit at the top, under the profile
        // header. Every existing settings row below stays as it was.
        ProfilePointsSection(
            state = points,
            onRetry = { vm.retryLeaderboardAndPoints() }
        )
        Spacer(modifier = Modifier.height(12.dp))
ReferralCard(state = referral, onRetry = { vm.retryLeaderboardAndPoints() }, onConnect = { vm.requestWalletConnect("referral") })
        Spacer(modifier = Modifier.height(12.dp))
        Spacer(modifier = Modifier.height(SectionGap))

        // v1.1.14: wallet, change password, currency and default trade
        // size are small compact drop-down rows that expand in place,
        // not large menu blocks. One row open at a time.
        SectionHeader("Account")
        Spacer(modifier = Modifier.height(8.dp))
        // v1.1.77: known address first, saved link address
        // only as fallback. Unreachable with a known wallet
        // shows the address, never Not linked.
        val knownAddress = knownWalletAddress(tradingState, link.linkedAddress)
        val linkedShort = knownAddress?.let {
            if (it.length > 12) it.take(6) + "..." + it.takeLast(4) else it
        }
        val settingsDecision = walletSurfaceDecision(
            WalletSurface.SETTINGS, tradingState, link.linkedAddress
        )
        SettingsDropDownRow(
            row = SettingsRowId.WALLET,
            summary = linkedShort ?: settingsDecision.label,
            expanded = expandedRow == SettingsRowId.WALLET,
            onToggle = { expandedRow = if (expandedRow == SettingsRowId.WALLET) null else SettingsRowId.WALLET }
        ) {
            if (knownAddress != null) {
                Text("Linked wallet", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                LinkedWalletRow(knownAddress)
                if (tradingState is TradingState.Unreachable) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Wallet linked. Trading unavailable. Check your connection and try again.",
                        fontSize = 13.sp, color = c.grey
                    )
                    TextAction(
                        "Try again",
                        onClick = { vm.retryTrading() },
                        center = false
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (link.setupNeeded) {
                Text(
                    link.message ?: "Sign the setup message to finish. No transaction. No gas.",
                    fontSize = 13.sp, color = c.grey
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { vm.runWalletSetup() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    Text("Finish wallet setup", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            AuthField(
                label = "Wallet address",
                value = link.address,
                onValueChange = { vm.setLinkAddress(it) },
                placeholder = "0x..."
            )
            WalletAddressCheck(link.address)
            if (link.message != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    link.message!!,
                    color = if (link.isError) c.ask else c.ink,
                    fontSize = 13.sp
                )
            }
            // v1.1.32: the wallet the app is waiting to verify, and the
            // link itself. The user opens it or copies it into their
            // own wallet browser; the app never opens a wallet.
            if (link.pendingAddress != null && knownAddress == null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Waiting to verify: " + link.pendingAddress!!.let {
                        if (it.length > 12) it.take(6) + "..." + it.takeLast(4) else it
                    },
                    fontSize = 13.sp,
                    fontFamily = PrognosMonoFamily,
                    color = c.grey
                )
            }
            if (link.linkUrl != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    link.linkUrl!!,
                    fontSize = 12.sp,
                    fontFamily = PrognosMonoFamily,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val clipboard = LocalClipboardManager.current
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(link.linkUrl!!))
                            vm.onLinkCopied()
                        },
                        enabled = !link.checking,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                    ) { Text("Copy link", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    OutlinedButton(
                        onClick = { vm.openLinkPage() },
                        enabled = !link.checking,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                    ) { Text("Open link", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { vm.startWalletLink() },
                enabled = !link.checking,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) {
                BusyButtonContent(
                    link.checking,
                    if (knownAddress != null) "Change wallet" else "Link wallet",
                    "Linking...",
                    c.onPrimary
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { vm.checkWalletLink() },
                enabled = !link.checking,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
            ) {
                BusyButtonContent(link.checking, "Check link", "Checking...", c.ink)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        SettingsDropDownRow(
            row = SettingsRowId.CHANGE_PASSWORD,
            summary = "Code by email",
            expanded = expandedRow == SettingsRowId.CHANGE_PASSWORD,
            onToggle = { expandedRow = if (expandedRow == SettingsRowId.CHANGE_PASSWORD) null else SettingsRowId.CHANGE_PASSWORD }
        ) {
            // The request flow itself lives on its own screen: a code
            // goes to the signed-in email, then the code step, then
            // the new password. It is never a tab on this page.
            Text(
                "A code goes to ${auth.email}. Enter it, then set your new password.",
                fontSize = 14.sp,
                color = c.grey
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { onOpenChangePassword() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) { Text("Change password", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        SettingsDropDownRow(
            row = SettingsRowId.CURRENCY,
            summary = currency.label,
            expanded = expandedRow == SettingsRowId.CURRENCY,
            onToggle = { expandedRow = if (expandedRow == SettingsRowId.CURRENCY) null else SettingsRowId.CURRENCY }
        ) {
            for (opt in DisplayCurrency.entries) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .semantics { this.selected = opt == currency }
                        .clickable(role = Role.Button, onClickLabel = opt.label) {
                            expandedRow = null
                            vm.setDisplayCurrency(opt.code)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(opt.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.weight(1f))
                    if (opt == currency) {
                        Text("Selected", fontSize = 13.sp, color = c.bid)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        SettingsDropDownRow(
            row = SettingsRowId.TRADE_SIZE,
            summary = "$" + defaultAmount,
            expanded = expandedRow == SettingsRowId.TRADE_SIZE,
            onToggle = { expandedRow = if (expandedRow == SettingsRowId.TRADE_SIZE) null else SettingsRowId.TRADE_SIZE }
        ) {
            AuthField(
                label = "Amount (USD)",
                value = tradeSizeInput,
                onValueChange = { tradeSizeInput = sanitizeAmountInput(it); vm.clearSettingsMessage() },
                placeholder = "10.00",
                keyboardType = KeyboardType.Decimal,
                bringIntoViewRequester = tradeSizeBringIntoView
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { vm.setDefaultTradeAmount(tradeSizeInput) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) { Text("Save default size", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(modifier = Modifier.height(SectionGap))

        // Voice trading (v1.1.7): language and feedback.
        SectionHeader("Voice")
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                // The mic works with no voice setup; the
                // fingerprint, face or passcode is the gate before
                // any trade. v1.1.48 removed the enrollment and
                // voiceprint machinery. The language picker stays.
                Row(
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clickable(role = Role.Button, onClickLabel = "Voice language") { showLanguagePicker = true }
        .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Column(modifier = Modifier.weight(1f)) {
        Text("Voice language", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            voiceLanguage.displayName,
            fontSize = 13.sp,
            color = c.grey
        )
    }
    Text("Change", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.ink)
}

if (showLanguagePicker) {
    // v1.1.30: the language list is a designed sheet, not a plain
    // list. Cream in light mode, one thin black line under the
    // title, each language with its own name underneath, and the
    // picked one marked with a lime check, not a word.
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { showLanguagePicker = false },
        containerColor = if (dark) c.surface else Color(0xFFF5F2EB),
        title = {
            Column {
                Text("Voice language", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = c.ink)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Voice listens and answers in this language.",
                    fontSize = 13.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = c.ink, thickness = 1.dp)
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                xyz.prognoslabs.app.data.SUPPORTED_VOICE_LANGUAGES.forEach { lang ->
                    val picked = lang == voiceLanguage
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (picked) c.surface2 else Color.Transparent)
                            .semantics { this.selected = picked }
                            .clickable(role = Role.Button, onClickLabel = lang.displayName) {
                                vm.setVoiceLanguage(lang)
                                showLanguagePicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = lang.displayName,
                                fontSize = 15.sp,
                                fontWeight = if (picked) FontWeight.Bold else FontWeight.SemiBold,
                                color = c.ink
                            )
                            Text(
                                text = lang.nativeName,
                                fontSize = 13.sp,
                                fontFamily = PrognosMonoFamily,
                                color = c.grey
                            )
                        }
                        if (picked) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF111111)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF111111),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.Button(
                onClick = { showLanguagePicker = false },
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF111111),
                    contentColor = Color.White
                )
            ) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = c.border)
                Spacer(modifier = Modifier.height(12.dp))
                // v1.1.52: one mic at a time (Daniel, 2026-12-08).
                // Tab bar is the centred raised button; Header is
                // the button at the top of each tab screen. Both
                // open the same voice flow.
                Text("Voice", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "Tap the mic at the bottom centre to speak.",
                    fontSize = 13.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = c.border)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Help improve voice", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "When on, the app sends back only the text of phrases the voice did not understand, so the voice can be improved. No audio, no name, nothing that identifies you.",
                            fontSize = 13.sp,
                            color = c.grey
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = feedbackOptIn,
                        onCheckedChange = { vm.setVoiceFeedbackOptIn(it) },
                        modifier = Modifier.semantics { contentDescription = "Help improve voice switch" },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF111111),
                            checkedTrackColor = Color(0xFF111111),
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = if (c.isDark) Color(0xFF3A3A3A) else Color(0xFFD1D5DB),
                            uncheckedBorderColor = c.grey2
                        )
                    )
                }
                // v1.1.21: when the app died on an earlier launch,
                // the saved crash report shows here so it can be
                // copied out and sent to us. Nothing is sent on its own.
                val report = crashReport
                if (report != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = c.border)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Last crash report", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        "The app closed unexpectedly once. Copy this report and send it to us so the crash can be fixed.",
                        fontSize = 13.sp,
                        color = c.grey
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val clipboard = LocalClipboardManager.current
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(report))
                                crashCopied = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.primary,
                                contentColor = c.onPrimary
                            )
                        ) { Text(if (crashCopied) "Copied" else "Copy report", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                        Spacer(modifier = Modifier.width(12.dp))
                        TextAction("Clear", onClick = {
                            vm.clearCrashReport()
                            crashCopied = false
                        }, color = c.ask)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(SectionGap))

        SectionHeader("Appearance")
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Dark mode", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(modifier = Modifier.weight(1f))
                Switch(
                    checked = dark,
                    onCheckedChange = { vm.setDarkMode(it) },
                    modifier = Modifier.semantics { contentDescription = "Dark mode switch" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF111111),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = if (c.isDark) Color(0xFF3A3A3A) else Color(0xFFD1D5DB),
                        uncheckedBorderColor = c.grey2
                    )
                )
            }
        }
        Spacer(modifier = Modifier.height(SectionGap))

        SectionHeader("Notifications")
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Price alerts", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Bitcoin and Ethereum alerts, including automatic round level alerts.", fontSize = 13.sp, color = c.grey)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = alertsOn,
                    onCheckedChange = { vm.setAlertsEnabled(it) },
                    modifier = Modifier.semantics { contentDescription = "Price alerts switch" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF111111),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = if (c.isDark) Color(0xFF3A3A3A) else Color(0xFFD1D5DB),
                        uncheckedBorderColor = c.grey2
                    )
                )
            }
        }
        Spacer(modifier = Modifier.height(SectionGap))

        SectionHeader("About")
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Prognos Labs", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Version " + BuildConfig.VERSION_NAME, fontSize = 13.sp, color = c.grey)
            }
        }
        Spacer(modifier = Modifier.height(SectionGap))
        // D3: Sign out last, after every account and preference row.
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                TextAction("Sign out", onClick = { showSignOutConfirm = true }, color = c.ask, center = false)
            }
        }
        if (showSignOutConfirm) {
            SignOutConfirmDialog(
                onDismiss = { showSignOutConfirm = false },
                onConfirm = {
                    showSignOutConfirm = false
                    vm.logOut()
                }
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

/**
 * Change password, as its own request flow (v1.1.12: no longer a
 * section on the profile page). Step 1: a code goes to the
 * signed-in email. Step 2: the code. Step 3: the new password.
 * Leaving the flow clears the code state.
 */
@Composable
fun ChangePasswordScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = appColors()
    val dark by vm.darkMode.collectAsState()
    val auth by vm.auth.collectAsState()
    val pending by vm.otpPending.collectAsState()
    val resetEmail by vm.resetStep.collectAsState()
    val message by vm.settingsMessage.collectAsState()
    val isError by vm.settingsMessageIsError.collectAsState()
    val busy by vm.authBusy.collectAsState()
    val done by vm.changePasswordDone.collectAsState()
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { vm.clearChangePasswordFlow() } }

    Column(modifier = Modifier.fillMaxSize().background(c.background).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPad)) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClick = onBack)
            Spacer(modifier = Modifier.width(12.dp))
            Text("Change password", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.ink)
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (done) {
            Text("Password changed.", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Use your new password next time you sign in.",
                fontSize = 14.sp,
                color = c.grey
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = { onBack() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) { Text("Done", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else if (resetEmail != null) {
            // Step 3: the code was verified, now set the new password.
            Text("Set a new password.", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(modifier = Modifier.height(6.dp))
            Text("For $resetEmail.", fontSize = 14.sp, color = c.grey)
            Spacer(modifier = Modifier.height(16.dp))
            AuthField(
                label = "New password",
                value = newPassword,
                onValueChange = { newPassword = it; vm.clearSettingsMessage() },
                placeholder = "At least 8 characters",
                isPassword = true,
                keyboardType = KeyboardType.Password
            )
            Spacer(modifier = Modifier.height(14.dp))
            AuthField(
                label = "Confirm new password",
                value = confirmPassword,
                onValueChange = { confirmPassword = it; vm.clearSettingsMessage() },
                placeholder = "Repeat the new password",
                isPassword = true,
                keyboardType = KeyboardType.Password
            )
            if (message != null) {
                Spacer(modifier = Modifier.height(12.dp))
                AuthMessageBox(message!!, isError = isError)
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = { vm.saveNewPasswordAfterChange(newPassword, confirmPassword) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) {
                BusyButtonContent(busy, "Save new password", "Saving...", c.onPrimary)
            }
        } else if (pending?.purpose == "reset") {
            // Step 2: the code from the email.
            Text("Enter the code.", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "A 6-digit code was sent to ${pending!!.email}. Enter it to change your password.",
                fontSize = 14.sp,
                color = c.grey
            )
            Spacer(modifier = Modifier.height(16.dp))
            AuthField(
                label = "Code",
                value = code,
                onValueChange = {
                    val digits = it.filter { ch -> ch.isDigit() }.take(6)
                    code = digits
                    vm.clearSettingsMessage()
                    if (digits.length == 6 && !busy) vm.verifyChangePasswordCode(digits)
                },
                placeholder = "6-digit code",
                keyboardType = KeyboardType.Number,
                monoCentered = true
            )
            if (message != null) {
                Spacer(modifier = Modifier.height(12.dp))
                AuthMessageBox(message!!, isError = isError)
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = { vm.verifyChangePasswordCode(code) },
                enabled = !busy && code.length == 6,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) {
                BusyButtonContent(busy, "Verify code", "Verifying...", c.onPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextAction("Send a new code", onClick = { code = ""; vm.requestChangePasswordCode() }, fillWidth = true)
        } else {
            // Step 1: request the code.
            Text("Change your password.", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "We will send a 6-digit code to ${auth.email}. Enter it, then set your new password.",
                fontSize = 14.sp,
                color = c.grey
            )
            if (message != null) {
                Spacer(modifier = Modifier.height(12.dp))
                AuthMessageBox(message!!, isError = isError)
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = { vm.requestChangePasswordCode() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary
                )
            ) {
                BusyButtonContent(busy, "Send code", "Sending...", c.onPrimary)
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

/**
 * Crypto and Sports toggle on the Markets tab. Mirrors the
 * microphone position picker in Settings: two options, picked one
 * filled, 48dp minimum, selected semantics.
 */
@Composable
fun MarketCategoryToggle(
    selected: MarketCategory,
    onSelect: (MarketCategory) -> Unit
) {
    val c = appColors()
    // v1.1.68: full width segmented control. The left aligned pills
    // looked lost (Daniel: why are they left).
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPad)
            .padding(top = 14.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(c.surface2)
            .border(1.dp, c.border, RoundedCornerShape(24.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(MarketCategory.SPORTS, MarketCategory.CRYPTO).forEach { option ->
            val picked = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (picked) Color(0xFF111318) else Color.Transparent)
                    .semantics { this.selected = picked }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Markets: " + option.label
                    ) { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    option.label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (picked) Color.White else c.grey,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SportsSection(vm: AppViewModel) {
    val c = appColors()
    val sports by vm.sports.collectAsState()
    // v1.1.67: list controls live above every branch. They used to be
    // remembered inside the loaded branch only, so a refresh reset
    // search, filter and page size and the list jumped and flickered.
    var query by rememberSaveable { mutableStateOf("") }
    var liveOnly by rememberSaveable { mutableStateOf(false) }
    var sportChip by rememberSaveable { mutableStateOf("Live") }
    var shownCount by rememberSaveable { mutableStateOf(12) }
    // v1.1.74: minute tick drops stale live events on time.
    val nowMinute by vm.nowMinute.collectAsState()
    LaunchedEffect(Unit) { vm.refreshSports() }
    val selected = sports.selected
    if (selected != null) {
        SportsDetail(
            vm = vm,
            event = selected,
            markets = sports.markets,
            loading = sports.marketsLoading,
            marketsError = sports.marketsError,
            onBack = { vm.closeSportsEvent() }
        )
        return
    }
    when {
        sports.loading && sports.events.isEmpty() -> {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad, vertical = 12.dp)) { SkeletonRows(4) }
        }
        sports.error && sports.events.isEmpty() -> {
            Column(
                modifier = Modifier.fillMaxWidth().height(240.dp).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Sports could not be loaded.",
                    textAlign = TextAlign.Center,
                    color = c.ink
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { vm.refreshSports() },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    Text("Try again", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        sports.events.none { sportsEventVisible(it) } -> {
            Box(modifier = Modifier.fillMaxWidth().height(240.dp).padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No sports events right now.", textAlign = TextAlign.Center, color = c.grey)
            }
        }
        else -> {
            val nowSec = maxOf(System.currentTimeMillis() / 1000, nowMinute * 60)
            val shown = sports.events.filter { sportsEventVisible(it, nowSec) }
                .filter { !liveOnly || sportsEventIsLive(it, nowSec) }
                .filter { sportsEventMatchesChip(it, sportChip) }
                .filter { sportsEventMatchesQuery(it, query) }
                // v1.1.68: live first, then soonest. No endless plain line.
                .sortedWith(compareByDescending<SportsEvent> { sportsEventIsLive(it, nowSec) }
                    .thenBy { if (it.startSec > 0) it.startSec else Long.MAX_VALUE })
            Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = ScreenPad)) {
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; shownCount = 12 },
                    placeholder = { Text("Search team or league", color = c.grey) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = c.grey) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = c.surface2,
                        focusedContainerColor = c.surface2,
                        unfocusedBorderColor = c.border,
                        focusedBorderColor = c.border,
                        focusedTextColor = c.ink,
                        unfocusedTextColor = c.ink
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Live", "Football", "Tennis", "Esports").forEach { label ->
                        val value = false // Live chip shows Live now + Coming up, as design
                        val picked = sportChip == label
                        Box(
                            modifier = Modifier.heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (picked) c.accent else c.surface2)
                                .border(1.dp, if (picked) Color.Transparent else c.border, RoundedCornerShape(999.dp))
                                .semantics { this.selected = picked }
                                .clickable(role = Role.Button, onClickLabel = label) { sportChip = label; liveOnly = value; shownCount = 12 }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (picked) c.onAccent else c.ink)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (shown.isEmpty()) {
                    Text("No matches found.", color = c.grey, fontSize = 15.sp)
                }
                var lastHeading = ""
                shown.take(shownCount).forEachIndexed { index, event -> key(event.id) {
                    // v1.1.81: endless scroll. No Show more button.
                    // CI354/355: expand only when the last card is
                    // near the viewport. A composition trigger in
                    // this scrolling Column expanded at once to
                    // every event, composing hundreds of cards and
                    // starting hundreds of logo loads pre-scroll.
                    val heading = if (sportsEventIsLive(event, nowSec)) "Live now" else "Coming up"
                    if (heading != lastHeading) {
                        lastHeading = heading
                        Text(heading, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = c.ink,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                    val lastCard = index == minOf(shownCount, shown.size) - 1 &&
                        shownCount < shown.size
                    Box(
                        modifier = if (lastCard) Modifier.fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                if (xyz.prognoslabs.app.model.endlessShouldExpand(
                                        coords.positionInRoot().y,
                                        runCatching { coords.findRootCoordinates().size.height }.getOrDefault(0)
                                    )
                                ) {
                                    val next = xyz.prognoslabs.app.model.endlessShown(
                                        shownCount, shown.size, 12
                                    )
                                    if (next > shownCount) shownCount = next
                                }
                            } else Modifier.fillMaxWidth()
                    ) {
                        SportsEventCard(
                            event,
                            noPricesLabel = sportsNoPricesLabel(
                                event, sports.pricedByEventId, nowSec
                            )
                        ) { vm.openSportsEvent(event) }
                    }
                } }
                // Endless: more rows load as the list scrolls.
                Spacer(modifier = Modifier.height(16.dp))
            }
            SportsBasketPanel(vm = vm)
            }
        }
    }
}

@Composable
fun SportsEventCard(
    event: SportsEvent,
    noPricesLabel: String? = null,
    onClick: () -> Unit
) {
    val c = appColors()
    val nowSec = System.currentTimeMillis() / 1000
    val live = sportsEventIsLive(event, nowSec)
    val status = sportsStatusLabel(event, nowSec)
    val league = event.title.substringBefore(":").trim()
        .takeIf { it.isNotBlank() && !event.teamsLine.contains(it) }
    val startText = if (!live && event.startSec > nowSec) {
        val fmt = java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.getDefault())
        fmt.format(java.util.Date(event.startSec * 1000))
    } else null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = event.teamsLine) { onClick() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    league ?: "Sports",
                    fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp, color = c.grey,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (live) {
                    // v1.1.77: checked live event with no priced
                    // market says so on the card.
                    Text(
                        noPricesLabel ?: "Live",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (noPricesLabel != null) c.grey else c.live,
                        maxLines = 1, softWrap = false
                    )
                } else {
                    Text(startText ?: status ?: "", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.grey, maxLines = 1)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            val teams = if (event.teamNames.size >= 2) event.teamNames.take(2) else listOf(event.teamsLine)
            val teamLogos = (event.teamsUi ?: emptyList()).map { it.logo }
            teams.forEachIndexed { index, team ->
                if (index > 0) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(c.border))
                        Text("VS", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.grey2, maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp))
                        Box(modifier = Modifier.weight(1f).height(1.dp).background(c.border))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val initials = team.split(" ").filter { it.isNotBlank() }
                        .take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "?" }
                    TeamLogo(
                        url = teamLogos.getOrNull(index).orEmpty(),
                        initials = initials,
                        first = index == 0
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        team, fontSize = 15.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold, color = c.ink,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = c.grey2, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}


private val teamLogoCache = android.util.LruCache<String, android.graphics.Bitmap>(128)

/** Club logo from feed, initials fallback. Decode off main. */
@Composable
fun TeamLogo(url: String, initials: String, first: Boolean, sizeDp: Int = 34) {
    val c = appColors()
    val bitmap by produceState<android.graphics.Bitmap?>(null, url) {
        // v1.1.81: one retry with a longer wait. A single 3s
        // miss left initials on part of the sports list.
        value = if (!sportsLogoAllowed(url)) null else
            synchronized(teamLogoCache) { teamLogoCache.get(url) } ?: run {
                var loaded: android.graphics.Bitmap? = null
                for (attempt in 0..1) {
                    loaded = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 8000; readTimeout = 8000
                        instanceFollowRedirects = false
                    }
                    try {
                        if (conn.responseCode != 200) null else conn.inputStream.use { input ->
                            val bytes = input.readBytes()
                            if (bytes.size > 2_000_000) null else {
                                val bounds = android.graphics.BitmapFactory.Options().apply {
                                    inJustDecodeBounds = true
                                }
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
                                    var sample = 1
                                    while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
                                    val opts = android.graphics.BitmapFactory.Options().apply {
                                        inSampleSize = sample
                                    }
                                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                                }
                            }
                        }
                    } finally { conn.disconnect() }
                }?.also { synchronized(teamLogoCache) { teamLogoCache.put(url, it) } }
                    } catch (e: Exception) { null }
                    if (loaded != null) break
                    kotlinx.coroutines.delay(600)
                }
                loaded
            }
    }
    Box(
        modifier = Modifier.size(sizeDp.dp)
            .background(if (first) c.primary else c.surface2, CircleShape)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(sizeDp.dp)
            )
        } else {
            Text(initials, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                color = if (first) c.onPrimary else c.ink, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MarketDetailScreen(vm: AppViewModel, marketId: String, onBack: () -> Unit, onOpenWallet: () -> Unit = {}) {
    val c = appColors()
    val detail by vm.detail.collectAsState()
    val home by vm.home.collectAsState()
    // v1.1.8: the detail screen reads the per-minute clock. The
    // forecast text only changes once a minute, so the forecast card
    // recomputes at most once a minute instead of every second. The
    // countdown text below reads the per-second clock through its own
    // small composable, so only that one line ticks each second.
    val nowMinute by vm.nowMinute.collectAsState()
    val tradeSides by vm.tradeSides.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val tradeMessage by vm.tradeMessage.collectAsState()
    val tradeIsError by vm.tradeMessageIsError.collectAsState()
    val tradeBusy by vm.tradeBusy.collectAsState()
    val balance by vm.balance.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val rates by vm.rates.collectAsState()
    var showVaultInfo by remember { mutableStateOf(false) }
    val amountBringIntoView = remember { BringIntoViewRequester() }
    val amountScope = androidx.compose.runtime.rememberCoroutineScope()
    val market = detail.market
    val defaultAmount by vm.defaultTradeAmount.collectAsState()
    // The amount starts at the default trade size from Settings, not a
    // hardcoded number. It is local state after that, so typing in it
    // does not rewrite the preference.
    var amount by remember(defaultAmount) { mutableStateOf(defaultAmount) }

    Box(modifier = Modifier.fillMaxSize().background(c.background)) {
    Column(modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPad)) {
        Spacer(modifier = Modifier.height(12.dp))
        // Back circle plus "Markets": the whole row is the back
        // target, at a full 48dp.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Back to markets") { onBack() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(44.dp)
                        .border(1.dp, c.border, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = c.ink, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text("Markets", fontSize = 15.sp, color = c.grey)
            }
            // v1.1.15: the mic is a header button in the layout,
            // never a floating button over content.
            // No tab bar on this screen: this header mic is the
            // one mic in both placements (v1.1.52).
            Spacer(modifier = Modifier.weight(1f))
            // v1.1.65: no header mic; bottom centre mic only.
        }
        if (detail.loading && market == null) {
            Box(modifier = Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.ink)
            }
            return@Column
        }
        if (market == null) {
            Spacer(modifier = Modifier.height(24.dp))
            Text("This market could not be loaded.", color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Check your connection and try again.", color = c.grey, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { vm.loadDetail(marketId) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary)
            ) { Text("Try again", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Back to markets", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            return@Column
        }
        // The picked side stays picked until the other side is tapped;
        // the pick lives in the ViewModel, not in this screen, so it
        // survives leaving the screen and coming back.
        val selectedSide = tradeSides[market.id] ?: TradeSide.UP
        val price = if (selectedSide == TradeSide.UP) market.p0 else market.p1
        val tokenId = if (selectedSide == TradeSide.UP) market.outcomes[0].tokenId else market.outcomes[1].tokenId
        val asset = home.ticker.find { it.asset == market.asset }
        // v1.1.74: one closed read for the whole detail screen.
        val marketClosed = market.closed || market.isResolved ||
            (market.end > 0 && nowMinute * 60 >= market.end)

        Spacer(modifier = Modifier.height(16.dp))
        // D3 black title band, then paired prices that sum to 100c.
        Column(modifier = Modifier.fillMaxWidth().background(c.headerBg, RoundedCornerShape(12.dp)).padding(16.dp)) {
            Text("MARKET", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = c.headerGrey)
            Spacer(modifier = Modifier.height(6.dp))
            Text(market.question, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 27.sp, color = c.onHeader)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val upC = market.p0?.let { kotlin.math.round(it * 100).toInt() }
            val downC = upC?.let { 100 - it }
            listOf(
                Triple(market.outcomes.getOrNull(0)?.label ?: "Up", upC, false),
                Triple(market.outcomes.getOrNull(1)?.label ?: "Down", downC, true)
            ).forEach { (label, cents, isDown) ->
                Column(
                    modifier = Modifier.weight(1f).background(c.surface, RoundedCornerShape(12.dp)).border(1.dp, c.border, RoundedCornerShape(12.dp)).padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, color = c.grey, maxLines = 1)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        cents?.let { it.toString() + "\u00a2" } ?: "—",
                        fontSize = 34.sp, fontWeight = FontWeight.ExtraBold,
                        color = if (isDown) c.ask else c.ink, maxLines = 1, softWrap = false
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        // v1.1.4: real asset logo + "Bitcoin · BTC" + green dot + "3:24 left".
        Row(verticalAlignment = Alignment.CenterVertically) {
            AssetLogo(market.asset, sizeDp = 24)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                "${market.asset?.let { ASSET_LABELS[it] ?: it } ?: "Market"} · ${market.asset ?: ""}",
                fontSize = 13.sp, color = c.grey,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(8.dp)
                    .background(if (marketClosed) c.grey2 else Lime, RoundedCornerShape(4.dp))
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimeLeftText(vm, market.end)
        }
        Spacer(modifier = Modifier.height(16.dp))
        // Preview: big asset price + change pill. v7 showed the two outcome
        // prices as huge numbers instead.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fmtTickerPrice(asset?.price), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
            Spacer(modifier = Modifier.width(10.dp))
            ChangePill(asset?.chg24)
        }
        Spacer(modifier = Modifier.height(16.dp))
        ForecastCard(
            market, nowMinute * 60,
            buildForecastContext(market, home.ticker, home.news, detail.bookUp, detail.bookDown, detail.chart)
        )
        if (marketClosed) {
            // v1.1.74: closed detail is plain. No chart skeleton, no
            // order book, no buy controls on a finished market.
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(c.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, c.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Closed", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "This market has closed. Live markets are in the list.",
                    fontSize = 13.sp, color = c.grey, textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary)
                ) { Text("Back to markets", fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        } else {
        Spacer(modifier = Modifier.height(16.dp))
        // Chart, no card border: "Win line" label, dashed win line, lime
        // fill, green end dot.
        val chart = detail.chart
        if (chart != null && chart.available == true && !chart.points.isNullOrEmpty()) {
            // v1.1.78: plain labels. Win line with its value,
            // Now with the live price, Above or Below the win
            // line, and the Updated time so stale is visible.
            // No Average wording: the average is not the win
            // basis. The result uses the 60 second average at
            // the start and the end, and the chart price is
            // spot, so the two can differ. Say so plainly.
            val nowPrice = (chart.livePrice ?: chart.current)?.takeIf { it.isFinite() }
            if (chart.line != null && chart.line.isFinite()) {
                Text(
                    "Win line ${fmtTickerPrice(chart.line)}",
                    fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
            PriceChart(points = chart.points, line = chart.line)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Now ${fmtTickerPrice(nowPrice)}",
                        fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey,
                        maxLines = 1
                    )
                    val updatedAt = chart.liveAt ?: chart.serverTime
                    if (updatedAt != null && updatedAt > 0L) {
                        val stamp = java.text.SimpleDateFormat(
                            "HH:mm:ss", java.util.Locale.getDefault()
                        ).format(java.util.Date(updatedAt * 1000L))
                        Text(
                            "Updated $stamp",
                            fontSize = 12.sp, fontFamily = PrognosMonoFamily,
                            color = c.grey, maxLines = 1
                        )
                    }
                }
                val above = priceAboveWinLine(nowPrice, chart.line)
                if (above != null) {
                    Text(
                        if (above) "Above the win line" else "Below the win line",
                        fontSize = 12.sp,
                        fontFamily = PrognosMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = if (above) c.live else c.ask,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "The result uses the 60 second average price at the start and the end. This chart shows the spot price now, so it can differ.",
                fontSize = 11.sp, color = c.grey
            )
        } else if (detail.loading && chart == null && !detail.chartFailed) {
            Text("Loading chart...", fontSize = 13.sp, color = c.grey)
            Spacer(modifier = Modifier.height(8.dp))
            SkeletonRows(2)
        } else {
            // v1.1.74: unavailable only after a real load finished
            // with no chart, with a retry. No skeleton loop.
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(c.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, c.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Chart not available yet", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "The chart shows the price once the market has quotes.",
                    fontSize = 13.sp, color = c.grey, textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { vm.loadDetail(marketId) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Try again", fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1) }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        SectionHeader("Order book")
        Spacer(modifier = Modifier.height(12.dp))
        OrderBookTable(outcomes = listOf(OrderBookOutcome("Up", detail.bookUp, detail.loading), OrderBookOutcome("Down", detail.bookDown, detail.loading)), initialOutcomeIndex = if (selectedSide == TradeSide.UP) 0 else 1)
        Spacer(modifier = Modifier.height(24.dp))
        // Buy Up GREEN / Buy Down RED segmented control, inline.
        // Both sides buy the chosen outcome token for the amount;
        // the picked side keeps its colour until the other side is
        // tapped.
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(c.surface2, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (side in TradeSide.values()) {
                val selected = side == selectedSide
                val sideCents = market.p0?.let { val u = kotlin.math.round(it * 100).toInt(); if (side == TradeSide.UP) u else 100 - u }
                val label = (if (side == TradeSide.UP) "Buy Up" else "Buy Down") + (sideCents?.let { " " + it + "\u00a2" } ?: "")
                Box(
                    modifier = Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) {
                                if (side == TradeSide.UP) Color(0xFF111111) else c.askTint
                            } else Color.Transparent,
                            RoundedCornerShape(8.dp)
                        )
                        .semantics { this.selected = selected }
                        .clickable(role = Role.Button, onClickLabel = label) { vm.selectTradeSide(market.id, side) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (selected && side == TradeSide.UP) Color.White else if (side == TradeSide.DOWN) c.ask else c.ink,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        // The balance the amount is checked against, with a Max
        // action that fills it.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (!tradingDataLoaded) {
                    "Trading balance —"
                } else if (balance != null) {
                    "Trading balance " + fmtMoney(balance, currency, rates)
                } else {
                    "Trading balance unavailable"
                },
                fontSize = 13.sp,
                color = c.grey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val bal = balance
            if (bal != null && bal > 0) {
                TextAction("Max", onClick = {
                    amount = String.format(Locale.US, "%.2f", bal)
                }, onClickLabel = "Use full trading balance")
            }
        }
        // Money in Vault with an empty trading balance: explain the
        // seam here, where the buy would fail, not only in an error.
        val vaultNow = vaultBalance
        if ((balance ?: 0.0) == 0.0 && (vaultNow ?: 0.0) > 0.0) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier.fillMaxWidth()
                    .background(c.surface, RoundedCornerShape(12.dp)).border(1.dp, c.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column {
                    Text(
                        "Your money is in Vault (${fmtMoney(vaultNow, currency, rates)}). Trading spends your trading balance. " +
                            "Moving money from Vault to trading balance is being restored and is not available yet.",
                        fontSize = 13.sp,
                        color = c.ink
                    )
                    TextAction("How Vault works", onClick = { showVaultInfo = true }, center = false)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Amount row, label left, value right. The amount is USDT;
        // the display-currency equivalent shows under it.
        Box(
            modifier = Modifier.fillMaxWidth()
                .border(1.dp, c.border, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Amount (USDT)", fontSize = 14.sp, color = c.grey, maxLines = 1)
                Spacer(modifier = Modifier.weight(1f))
                BasicTextField(
                    value = amount,
                    onValueChange = { amount = sanitizeAmountInput(it) },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = PrognosFontFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink, textAlign = TextAlign.End),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(c.ink),
                    modifier = Modifier
                        .width(IntrinsicSize.Min)
                        .widthIn(min = 48.dp, max = 160.dp)
                        .semantics { contentDescription = "Amount in USDT" }
                        .bringIntoViewRequester(amountBringIntoView)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                amountScope.launch { amountBringIntoView.bringIntoView() }
                            }
                        }
                )
            }
        }
        val amt = amount.toDoubleOrNull()?.takeIf { it.isFinite() }
        if (amt != null && currency != DisplayCurrency.USD && convertUsd(amt, currency, rates) != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "About " + fmtMoney(amt, currency, rates),
                fontSize = 12.sp, color = c.grey, textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
        val shares = amt?.let { estimatedShares(it, price) }
        if (shares != null && price != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "About ${fmtShares(shares)} ${sharesWord(shares)} at ${fmtOutcomePrice(price)}.",
                fontSize = 13.sp, color = c.grey, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }
        // The amount is validated here, before the button can fire:
        // shape, the 3 USDT minimum, and the trading balance. An
        // amount that cannot trade shows why and the button stays
        // off, so it never costs a fingerprint.
        val amountError = orderAmountErrorForBalance(amount, balance, price = price)
        if (tradingState is TradingState.Ready && amount.isNotBlank() && amountError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                amountError,
                fontSize = 13.sp, color = c.ask, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        // The trade button names the real state and the next step:
        // trade when ready, link when not linked, finish linking
        // when linked without a session, retry when unreachable.
        // Only a global trading lock says trading opens soon.
        val tradingReady = tradingState is TradingState.Ready
        val tradingOpen = TradingLock.tradingOpen
        Button(
            onClick = {
                when {
                    !tradingOpen -> Unit
                    tradingReady -> vm.requestTappedOrder(market.id, tokenId, selectedSide, amount)
                    tradingState is TradingState.NotLinked -> vm.requestWalletConnect("trade")
                    tradingState is TradingState.Linked -> vm.requestWalletConnect("trade")
                    // v1.1.77: unreachable retries in the app,
                    // past the throttle. Never the website.
                    else -> vm.retryTrading()
                }
            },
            enabled = tradingOpen && !tradeBusy && (!tradingReady || amountError == null),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (tradingReady) {
                    if (selectedSide == TradeSide.UP) Lime else c.surface
                } else {
                    c.primary
                },
                contentColor = if (tradingReady && selectedSide == TradeSide.DOWN) c.ask else if (tradingReady) Color(0xFF141605) else c.onPrimary,
                disabledContainerColor = if (c.isDark) Color(0xFF2A2A2A) else Color(0xFFE5E7EB),
                disabledContentColor = if (c.isDark) Color(0xFFA8B0BC) else Color(0xFF5B6472)
            )
        ) {
            if (tradeBusy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Placing order...", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text(
                    when {
                        !tradingOpen -> AppConfig.TRADING_OPENS_SOON
                        tradingReady -> (if (selectedSide == TradeSide.UP) "Buy Up" else "Buy Down") + (price?.let { " " + kotlin.math.round(it * 100).toInt() + "\u00a2" } ?: "")
                        tradingState is TradingState.NotLinked -> "Connect wallet"
                        tradingState is TradingState.Linked -> "Link wallet"
                        else -> "Trading unavailable. Try again"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (tradeMessage != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                tradeMessage!!,
                color = if (tradeIsError) c.ask else c.ink,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
    if (showVaultInfo) {
        VaultInfoDialog(onDismiss = { showVaultInfo = false })
    }
    }
}

@Composable
fun WalletScreen(vm: AppViewModel, onBrowseMarkets: () -> Unit = {}) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val balance by vm.balance.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
    val balanceUpdatedAtMs by vm.balanceUpdatedAtMs.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val rates by vm.rates.collectAsState()
    var showVaultInfo by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    val balanceText = balance?.let { fmtMoney(it, currency, rates) }
    val btcPrice = home.ticker.find { it.asset == "BTC" }?.price
    val btcText = btcEquivalentText(balance, btcPrice)
    val vaultNow = vaultBalance
    val balanceNow = balance
    val vaultText = if (vaultNow != null && (balanceNow == null || kotlin.math.abs(vaultNow - balanceNow) > 0.005)) "Vault " + fmtMoney(vaultNow, currency, rates) else null
    val link by vm.link.collectAsState()
    val tradingStateState by vm.tradingState.collectAsState()
    // Local val capture: delegated state cannot smart cast.
    val tradingState = tradingStateState
    val balanceFallback = when (tradingState) {
        is TradingState.NotLinked -> "Link a wallet to see your balance"
        is TradingState.Linked -> "Finish linking to see your balance"
        is TradingState.Unreachable -> if (tradingState.knownAddress.isNullOrBlank()) "Balance unavailable. Check your connection." else "Wallet linked. Balance unavailable. Tap Try again below."
        is TradingState.Ready -> "Balance could not be loaded."
    }
    WalletBackground {
        Column(
            modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPad)
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().background(c.background).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LogoImage(38, onDark = c.isDark)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wallet", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, maxLines = 1)
                }
                TabScreenHeaderMic(vm); WalletHeaderChip(vm, onDark = c.isDark)
            }
            Spacer(modifier = Modifier.height(16.dp))
            BalanceCard(
                title = "TOTAL BALANCE",
                note = if (
                    (tradingState is TradingState.Unreachable ||
                        tradingState is TradingState.Linked) &&
                    balanceText != null
                ) {
                    balanceAsOfText(balanceUpdatedAtMs)
                } else {
                    null
                },
                showButtons = false,
                balanceText = balanceText,
                balanceLoading = !tradingDataLoaded,
                balanceFallback = balanceFallback,
                btcText = btcText,
                vaultText = vaultText,
                onVaultClick = { showVaultInfo = true }
            )
            Spacer(modifier = Modifier.height(16.dp))
            // Deposit and Withdraw follow the same lock as the
            // dashboard card: live buttons while open, locked only
            // while the lock says so.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(Triple(Icons.Filled.ArrowDownward, "Deposit", TradingLock.depositsOpen), Triple(Icons.Filled.ArrowUpward, "Withdraw", TradingLock.withdrawalsOpen), Triple(Icons.Filled.SwapHoriz, "Move", true)).forEach { (icon, label, open) ->
                    Card(modifier = Modifier.weight(1f).heightIn(min = 78.dp).clickable(role = Role.Button, onClickLabel = label, enabled = open) { when (label) { "Deposit" -> vm.requestWalletConnect("deposit"); "Withdraw" -> vm.openMoneyScreen("withdraw"); else -> vm.openMoneyScreen("transfer") } }, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = c.surface), border = androidx.compose.foundation.BorderStroke(1.dp, c.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(modifier = Modifier.size(40.dp).background(Color(0xFF111111), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp)) }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            if (!TradingLock.depositsOpen || !TradingLock.withdrawalsOpen) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Deposits and withdrawals open with trading.",
                    fontSize = 13.sp, color = c.grey, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(SectionGap))
            WalletPositionsSection(vm, onBrowseMarkets)
            Spacer(modifier = Modifier.height(SectionGap))
            val referralState by vm.referral.collectAsState()
            ReferralCard(state = referralState, onRetry = { vm.retryTrading() }, onConnect = { vm.requestWalletConnect("referral") })
            Spacer(modifier = Modifier.height(SectionGap))
            SectionHeader("Wallet link")
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = c.surface),
                shape = RoundedCornerShape(CardRadius),
                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    val knownAddress = knownWalletAddress(
                        tradingState, link.linkedAddress
                    )
                    if (knownAddress != null) {
                        Text("Wallet linked", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        LinkedWalletRow(knownAddress)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            when (tradingState) {
                                is TradingState.Ready -> "Trading is open."
                                is TradingState.Linked -> "Wallet linked. Tap Link again and sign once more to finish."
                                is TradingState.Unreachable -> "Trading unavailable. Check your connection and try again."
                                is TradingState.NotLinked -> "Link your wallet to trade."
                            },
                            fontSize = 13.sp, color = c.grey
                        )
                        if (link.setupNeeded) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                link.message ?: "Sign the setup message to finish. No transaction. No gas.",
                                fontSize = 13.sp, color = c.grey
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { vm.runWalletSetup() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.primary,
                                    contentColor = c.onPrimary
                                )
                            ) {
                                Text("Finish wallet setup", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (tradingState is TradingState.Linked) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { vm.relinkWallet() },
                                enabled = !link.checking,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                            ) {
                                BusyButtonContent(link.checking, "Link again", "Checking...", c.ink)
                            }
                        }
                        if (link.message != null && !link.setupNeeded) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                link.message!!,
                                color = if (link.isError) c.ask else c.ink,
                                fontSize = 14.sp
                            )
                        }
                        if (tradingState is TradingState.Linked && link.linkUrl != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val clipboard = LocalClipboardManager.current
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(link.linkUrl!!))
                                        vm.onLinkCopied()
                                    },
                                    enabled = !link.checking,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                                ) { Text("Copy link", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                OutlinedButton(
                                    onClick = { vm.openLinkPage() },
                                    enabled = !link.checking,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                                ) { Text("Open link", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                        if (tradingState is TradingState.Unreachable) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { vm.retryTrading() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                            ) { Text("Try again", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    } else {
                        Text("Link your wallet to start trading.", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Linking is a free signature in your own wallet app. Nothing is deposited yet. We never open your wallet for you: copy the link and open it in any wallet browser you like.",
                            fontSize = 13.sp, color = c.grey
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        AuthField(
                            label = "Wallet address",
                            value = link.address,
                            onValueChange = { vm.setLinkAddress(it) },
                            placeholder = "0x..."
                        )
                        WalletAddressCheck(link.address)
                        if (link.message != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                link.message!!,
                                color = if (link.isError) c.ask else c.ink,
                                fontSize = 14.sp
                            )
                        }
                        if (link.pendingAddress != null && knownAddress == null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                "Waiting to verify: " + link.pendingAddress!!.let {
                                    if (it.length > 12) it.take(6) + "..." + it.takeLast(4) else it
                                },
                                fontSize = 13.sp,
                                fontFamily = PrognosMonoFamily,
                                color = c.grey
                            )
                        }
                        if (link.linkUrl != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                link.linkUrl!!,
                                fontSize = 12.sp,
                                fontFamily = PrognosMonoFamily,
                                color = c.grey
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val clipboard = LocalClipboardManager.current
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(link.linkUrl!!))
                                        vm.onLinkCopied()
                                    },
                                    enabled = !link.checking,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                                ) { Text("Copy link", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                OutlinedButton(
                                    onClick = { vm.openLinkPage() },
                                    enabled = !link.checking,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                                ) { Text("Open link", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { vm.startWalletLink() },
                            enabled = !link.checking,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.primary,
                                contentColor = c.onPrimary
                            )
                        ) {
                            BusyButtonContent(
                                link.checking,
                                "Link wallet",
                                "Linking...",
                                c.onPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { vm.checkWalletLink() },
                            enabled = !link.checking,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                        ) {
                            BusyButtonContent(link.checking, "Check link", "Checking...", c.ink)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
            TextAction("Log out", onClick = { showSignOutConfirm = true }, color = c.ask, fillWidth = true)
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
    if (showVaultInfo) {
        VaultInfoDialog(onDismiss = { showVaultInfo = false })
    }
    if (showSignOutConfirm) {
        SignOutConfirmDialog(
            onDismiss = { showSignOutConfirm = false },
            onConfirm = {
                showSignOutConfirm = false
                vm.logOut()
            }
        )
    }
}
