@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package xyz.prognoslabs.app.ui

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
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
import xyz.prognoslabs.app.data.PointsData
import xyz.prognoslabs.app.data.RecentPoint
import xyz.prognoslabs.app.data.assetCodeForMarketTitle
import xyz.prognoslabs.app.data.fmtUsdWhole
import xyz.prognoslabs.app.data.formatPnl
import xyz.prognoslabs.app.data.formatPnlPct
import xyz.prognoslabs.app.data.boardDisplayName
import xyz.prognoslabs.app.data.handleForName
import xyz.prognoslabs.app.data.ownStandingText
import xyz.prognoslabs.app.data.pointsDeltaText
import xyz.prognoslabs.app.data.pointsProgressFraction
import xyz.prognoslabs.app.data.recentPointDateText
import xyz.prognoslabs.app.data.tradingSinceText
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.MarketFilter
import xyz.prognoslabs.app.data.fmtCents
import xyz.prognoslabs.app.data.fmtMultiplier
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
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
    val home by vm.home.collectAsState()
    val dark by vm.darkMode.collectAsState()
    var isSignup by remember { mutableStateOf(false) }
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

    Box(modifier = Modifier.fillMaxSize()) {
        AuthBackground()
        Column(
            modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp)
                .statusBarsPadding()
        ) {
            // Preview: brand row at y62 (status bar ends ~48), logo 36dp,
            // wordmark 18sp/800. No subtitle: the preview has none, and
            // v7's "PREDICTION MARKET" line pushed everything down.
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoImage(36)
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
                "Trade the question.",
                fontSize = 31.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 35.sp,
                color = c.ink,
                letterSpacing = (-0.8).sp
            )
            // v9: the supporting line is gone (awful keyword).
            // 22dp below the headline, straight to the prices card.
            Spacer(modifier = Modifier.height(22.dp))
            PricesCard(home.ticker)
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
                        containerColor = if (dark) Lime else c.primary,
                        contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                    )
                ) {
                    BusyButtonContent(busy, "Save new password", "Saving...", if (dark) Color(0xFF111111) else c.onPrimary)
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
                        containerColor = if (dark) Lime else c.primary,
                        contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                    )
                ) {
                    BusyButtonContent(busy, "Verify", "Verifying...", if (dark) Color(0xFF111111) else c.onPrimary)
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
                // Verify and reset answers are generic: the server
                // replies the same way whether or not the email has
                // an account. Give the way out on the code screen
                // itself, so nobody waits for a code that was never
                // going to arrive.
                if (purpose == "reset") {
                    TextAction("No account yet? Create one", onClick = {
                        otp = ""
                        vm.cancelOtp()
                        vm.hideForgotPassword()
                        vm.clearAuthError()
                        vm.clearAuthNotice()
                        isSignup = true
                    }, fillWidth = true)
                } else if (purpose == "verify") {
                    TextAction("Already have an account? Log in", onClick = {
                        otp = ""
                        vm.cancelOtp()
                        vm.clearAuthError()
                        vm.clearAuthNotice()
                        isSignup = false
                    }, fillWidth = true)
                }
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
                    "Enter the email for your account. If an account exists, we will send a 6-digit code.",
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
                        containerColor = if (dark) Lime else c.primary,
                        contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                    )
                ) {
                    BusyButtonContent(busy, "Send reset code", "Sending...", if (dark) Color(0xFF111111) else c.onPrimary)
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
                    options = listOf("Log in", "Sign up"),
                    selected = if (isSignup) 1 else 0,
                    onSelect = { i -> isSignup = i == 1; vm.clearAuthError(); vm.clearAuthNotice() }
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
                        containerColor = if (dark) Lime else c.primary,
                        contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                    )
                ) {
                    BusyButtonContent(
                        busy,
                        if (isSignup) "Create account" else "Log in",
                        if (isSignup) "Creating account..." else "Signing in...",
                        if (dark) Color(0xFF111111) else c.onPrimary
                    )
                }
                if (!isSignup) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextAction("Forgot your password?", onClick = { vm.showForgotPassword() }, underline = true, fillWidth = true)
                }
                // v9: the "Accounts on this device" note is gone.
                // Preview: "No account yet? Create one" at y658, 14sp, centred,
                // "Create one" bold with a lime underline. v7 was missing this
                // line entirely, which left a void at the bottom of the screen.
                Spacer(modifier = Modifier.height(8.dp))
                val switchText = if (isSignup) {
                    androidx.compose.ui.text.AnnotatedString.Builder().apply {
                        append("Already have an account? ")
                        pushStyle(
                            androidx.compose.ui.text.SpanStyle(
                                fontWeight = FontWeight.Bold,
                                color = c.ink,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                            )
                        )
                        append("Log in")
                        pop()
                    }.toAnnotatedString()
                } else {
                    androidx.compose.ui.text.AnnotatedString.Builder().apply {
                        append("No account yet? ")
                        pushStyle(
                            androidx.compose.ui.text.SpanStyle(
                                fontWeight = FontWeight.Bold,
                                color = c.ink,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                            )
                        )
                        append("Create one")
                        pop()
                    }.toAnnotatedString()
                }
                TextAction(switchText, onClick = {
                    isSignup = !isSignup
                    vm.clearAuthError()
                    vm.clearAuthNotice()
                }, fillWidth = true, onClickLabel = if (isSignup) "Log in" else "Create one")
            }
            Spacer(modifier = Modifier.height(32.dp))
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
    val micPosition by vm.micPosition.collectAsState()
    if (micPosition == MicPosition.HEADER) {
        if (leadingGap) Spacer(modifier = Modifier.width(8.dp))
        VoiceMicHeaderButton(onClick = { vm.onMicTapped() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onOpenMarket: (String) -> Unit,
    onBrowseMarkets: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPortfolio: () -> Unit = {},
    onOpenWatchlist: () -> Unit = {}
) {
    val c = appColors()
    val home by vm.home.collectAsState()
    // v1.1.8: the per-second clock was collected here and never used,
    // so the whole dashboard recomposed every second for nothing.
    val auth by vm.auth.collectAsState()
    val dark by vm.darkMode.collectAsState()
    val alertsOn by vm.alertsEnabled.collectAsState()
    val watchIds by vm.watchlist.ids.collectAsState(initial = emptySet())

    val saved = home.markets.filter { watchIds.contains(it.id) }
    // Preview: exactly 3 mover cards, BTC / ETH / SOL when the ticker has
    // them, otherwise the three biggest movers. v7 scrolled a row of
    // 160dp cards, so only some were ever visible.
    val movers = remember(home.ticker) {
        val preferred = listOf("BTC", "ETH", "SOL").mapNotNull { code ->
            home.ticker.find { it.asset == code }
        }
        if (preferred.size == 3) preferred else topMovers(home.ticker, 3)
    }
    val firstName = auth.name.trim().split(" ").firstOrNull().orEmpty()
    val greeting = greetingForHour(LocalTime.now().hour)
    // The bell dot only shows when price alerts are on and there is
    // actually an alert. Turning alerts off in Settings silences it.
    val hasAlerts = alertsOn && home.flags.isNotEmpty()
    val tickerChg = remember(home.ticker) { home.ticker.mapNotNull { a -> a.chg24?.let { a.asset to it } }.toMap() }
    val balance by vm.balance.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val leaderboard by vm.leaderboard.collectAsState()
    val points by vm.points.collectAsState()
    // v1.1.52: the per-minute clock drives the board freshness
    // line, so it can turn stale even when refreshes stop.
    val nowMinute by vm.nowMinute.collectAsState()
    // v1.1.51: the board and points refresh on entry, then ride
    // the 30s home cadence.
    LaunchedEffect(Unit) { vm.onDashboardEntered() }
    val positions by vm.positions.collectAsState()
    val tradingDataError by vm.tradingDataError.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val rates by vm.rates.collectAsState()
    var showVaultInfo by remember { mutableStateOf(false) }
    val balanceText = balance?.let { fmtMoney(it, currency, rates) }
    val balanceFallback = when (tradingState) {
        is TradingState.NotLinked -> "Link a wallet to see your balance"
        is TradingState.Linked -> "Finish linking to see your balance"
        is TradingState.Unreachable -> "Balance unavailable. Check your connection."
        is TradingState.Ready -> "Balance could not be loaded."
    }
    // BTC equivalent at the LIVE price from the market ticker, so it
    // moves when the ticker refreshes. Never a hardcoded price.
    val btcPrice = home.ticker.find { it.asset == "BTC" }?.price
    val btcText = btcEquivalentText(balance, btcPrice)
    val vaultNow = vaultBalance
    val balanceNow = balance
    val vaultText = if (vaultNow != null && (balanceNow == null || kotlin.math.abs(vaultNow - balanceNow) > 0.005)) "Vault " + fmtMoney(vaultNow, currency, rates) else null

    // v1.1.15: the voice mic lives in the header row of every
    // screen, one small button like the others, never floating
    // over content. The scaffold carries no mic button any more.
    Box(modifier = Modifier.fillMaxSize().background(c.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Preview header: NO dark band. Plain background, greeting 13sp
        // grey + name 19sp/800 on the left; bell (40dp bordered circle with
        // an 8dp lime dot), theme toggle (40dp bordered circle) and an
        // avatar circle (40dp, first letter, black bg + lime text light,
        // lime bg + black text dark) on the right. v7's dark band, white
        // text and logout icon do not exist in the preview; log out moved
        // to the bottom of the Wallet screen.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(greeting, fontSize = 13.sp, color = c.grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (firstName.isNotBlank()) firstName else "Prognos Labs",
                    fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = c.ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            HeaderIconButton(
                icon = Icons.Filled.Notifications,
                description = "Notifications",
                onClick = onOpenNotifications,
                showBadge = hasAlerts
            )
            // v1.1.15: the mic is a header button like the bell,
            // never a floating button over content. The theme
            // toggle lives in Settings only (v1.1.49).
            // v1.1.52: shown only with Header placement.
            TabScreenHeaderMic(vm, leadingGap = true)
            Spacer(modifier = Modifier.width(8.dp))
            val (avatarScale, avatarSource) = rememberPressScale()
            // The avatar opens Settings. 48dp touch target, 40dp
            // filled circle centred inside it.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Settings",
                        interactionSource = avatarSource,
                        indication = null
                    ) { onOpenSettings() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            if (dark) Lime else Color(0xFF111111),
                            RoundedCornerShape(20.dp)
                        )
                        .graphicsLayer(scaleX = avatarScale, scaleY = avatarScale),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        (firstName.take(1).ifBlank { "P" }),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (dark) Color(0xFF111111) else Lime
                    )
                }
            }
        }
        // v1.1.14: the spinner shows only when there is no data at
        // all. The ticker lands first and carries the top movers,
        // so a dashboard with the ticker in shows the movers at
        // once while the markets list still loads.
        if (dashboardShowsSpinner(home.loading, home.markets.isEmpty(), home.ticker.isEmpty())) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.ink)
            }
            return@Column
        }
        if (home.error && home.markets.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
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
        PullToRefreshBox(
            isRefreshing = home.loading,
            onRefresh = { vm.refreshAll() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = ScreenPad)) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                BalanceCard(
                    title = "Trading balance",
                    note = if (TradingLock.depositsOpen) null else "Deposits open with trading.",
                    balanceText = balanceText,
                    balanceLoading = !tradingDataLoaded,
                    balanceFallback = balanceFallback,
                    btcText = btcText,
                    vaultText = vaultText,
                    onVaultClick = { showVaultInfo = true },
                    showButtons = TradingLock.depositsOpen || TradingLock.withdrawalsOpen,
                    onDeposit = { if (TradingLock.depositsOpen) vm.openTradingSite() },
                    onWithdraw = { if (TradingLock.withdrawalsOpen) vm.openWithdrawSite() }
                )
                Spacer(modifier = Modifier.height(20.dp))
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QuickAction(
                        if (TradingLock.depositsOpen) Icons.Filled.ArrowDownward else Icons.Filled.Lock, "Deposit",
                        { if (TradingLock.depositsOpen) vm.openTradingSite() }, enabled = TradingLock.depositsOpen,
                        bg = if (dark) Color(0xFF232B12) else Color(0xFFF1F6DE),
                        tint = if (dark) Lime else c.grey
                    )
                    QuickAction(
                        if (TradingLock.withdrawalsOpen) Icons.Filled.ArrowUpward else Icons.Filled.Lock, "Withdraw",
                        { if (TradingLock.withdrawalsOpen) vm.openWithdrawSite() }, enabled = TradingLock.withdrawalsOpen,
                        bg = if (dark) Color(0xFF1C1C1C) else Color(0xFFF1F6DE),
                        tint = if (dark) Color.White else c.grey
                    )
                    QuickAction(
                        Icons.Filled.SwapHoriz, "Trade", onBrowseMarkets,
                        bg = if (dark) Lime else Color(0xFF111111),
                        tint = if (dark) Color(0xFF111111) else Lime
                    )
                }
                Spacer(modifier = Modifier.height(SectionGap))
            }
            // v1.1.51 (variant A): the Points row and the Daily
            // PnL board sit under the balance area, before the
            // lower sections.
            item {
                PointsRow(points = points, onClick = onOpenSettings)
                Spacer(modifier = Modifier.height(20.dp))
            }
            item {
                DailyPnlSection(
                    state = leaderboard,
                    nowMs = nowMinute * 60_000L,
                    onRetry = { vm.retryLeaderboardAndPoints() }
                )
                Spacer(modifier = Modifier.height(SectionGap))
            }
            item {
                if (positions.size > 3) {
                    SectionHeader("Your positions", "See all", onOpenPortfolio)
                } else {
                    SectionHeader("Your positions")
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (!tradingDataLoaded) {
                    LoadingRow("Loading positions")
                } else if (tradingDataError != null) {
                    Text(tradingDataError!!, fontSize = 13.sp, color = c.ask)
                    TextAction("Try again", onClick = { vm.refreshTrading(force = true) }, center = false)
                } else if (positions.isNotEmpty()) {
                    for (pos in positions.take(3)) {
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
            }
            if (movers.isNotEmpty()) {
                item {
                    SectionHeader("Top movers", "See all", onBrowseMarkets)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (a in movers) {
                            Box(modifier = Modifier.weight(1f)) {
                                MoverCard(a) {
                                    val market = firstLiveMarketForAsset(
                                        home.markets, a.asset, System.currentTimeMillis() / 1000
                                    )
                                    if (market != null) onOpenMarket(market.id) else onBrowseMarkets()
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(SectionGap))
                }
            }
            item {
                SectionHeader("Watchlist", "See all", onOpenWatchlist)
                Spacer(modifier = Modifier.height(4.dp))
                if (home.loading && home.markets.isEmpty()) {
                    LoadingRow("Loading watchlist")
                } else if (saved.isEmpty()) {
                    DesignedEmptyState(
                        Icons.Outlined.StarOutline,
                        "No markets saved yet",
                        "Tap the star on a market to keep it here.",
                        "Browse markets",
                        onBrowseMarkets
                    )
                } else {
                    for (m in saved.take(3)) {
                        WatchlistRow(
                            market = m,
                            starred = true,
                            onStar = { vm.toggleWatch(m.id) },
                            onClick = { onOpenMarket(m.id) },
                            chg24 = tickerChg[m.asset]
                        )
                        HorizontalDivider(color = c.border)
                    }
                }
                Spacer(modifier = Modifier.height(SectionGap))
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
        }
        if (showVaultInfo) {
            VaultInfoDialog(onDismiss = { showVaultInfo = false })
        }
    }
    }
}

/** The gain colour on this theme: lime on dark, the readable
 * green on light. Losses keep the theme ask colour. */
private fun pnlPositiveColor(c: AppColors): Color = if (c.isDark) Lime else c.bid

/** The points accent on this theme: lime on dark, green on light. */
private fun pointsAccent(c: AppColors): Color = if (c.isDark) Lime else c.bid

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
                        if (c.isDark) Color(0xFF232B12) else Color(0xFFF1F6DE),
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
                    .background(if (c.isDark) Lime else Color(0xFF7CB518), RoundedCornerShape(2.dp))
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
    onInitialTabConsumed: () -> Unit = {}
) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val category by vm.marketCategory.collectAsState()
    // v1.1.8: the per-second clock was collected here and passed to
    // every market row, which never used it, so the whole list
    // recomposed every second for nothing. Rows now read the
    // per-minute clock only where a time is shown.
    val watchIds by vm.watchlist.ids.collectAsState(initial = emptySet())
    // v1.1.52: the per-minute clock drives the freshness line.
    val nowMinute by vm.nowMinute.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(MarketFilter.ALL) }
    var sector by remember { mutableStateOf("all") }
    var sectorMenu by remember { mutableStateOf(false) }
    var tabIdx by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf(PAGE_SIZE) }
    LaunchedEffect(query, filter, sector) { shown = PAGE_SIZE }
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

    val sectors = remember(home.markets) {
        val counts = linkedMapOf<String, Pair<String, Int>>()
        for (m in home.markets) {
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
    val visible = remember(home.markets, query, filter, sector, watchIds, tickerChg) {
        xyz.prognoslabs.app.data.sortMarkets(
            filterMarkets(home.markets, query, filter, sector, watchIds, tickerChg),
            if (filter == MarketFilter.ENDING_SOON) {
                xyz.prognoslabs.app.data.MarketSort.ENDING_SOON
            } else {
                xyz.prognoslabs.app.data.MarketSort.DEFAULT
            }
        )
    }
    val displayed = remember(visible, shown) { pageMarkets(visible, shown) }
    val sectorLabel = if (sector == "all") "All assets" else sectors.find { it.first == sector }?.second ?: "All assets"

    Box(modifier = Modifier.fillMaxSize().background(c.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
        // v1.1.15: the mic is a header button in the layout, never
        // a floating button over the rows. The header sits above
        // the loading and error gates, like the dashboard header,
        // so the mic is there even while the list loads.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad).padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Markets", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = c.ink, modifier = Modifier.weight(1f))
            // v1.1.52: shown only with Header placement.
            TabScreenHeaderMic(vm)
        }
        MarketCategoryToggle(
            selected = category,
            onSelect = { vm.setMarketCategory(it) }
        )
        if (category == MarketCategory.SPORTS) {
            SportsSection(vm)
            return@Column
        }
        if (home.loading && home.markets.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.ink)
            }
            return@Column
        }
        if (home.error && home.markets.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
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
        PullToRefreshBox(
            isRefreshing = home.loading,
            onRefresh = { vm.refreshAll() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = ScreenPad)) {
            item {
                Spacer(modifier = Modifier.height(12.dp))
                // Preview: search field, bg #F4F4F0, radius 14, min-height 44.
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search markets", color = c.grey) },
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
                                text = { Text("All assets (${marketCountText(home.markets.size)})") },
                                onClick = { sector = "all"; sectorMenu = false }
                            )
                            for ((key, label, n) in sectors) {
                                DropdownMenuItem(
                                    text = { Text("$label (${marketCountText(n)})") },
                                    onClick = { sector = key; sectorMenu = false }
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
                        overflow = TextOverflow.Ellipsis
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
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    DesignedEmptyState(
                        Icons.Filled.Search,
                        "No markets match",
                        "Try a different search or filter."
                    )
                }
            } else {
                items(displayed, key = { it.id }) { m ->
                    MarketRow(
                        market = m,
                        starred = watchIds.contains(m.id),
                        onStar = { vm.toggleWatch(m.id) },
                        onClick = { onOpenMarket(m.id) },
                        chg24 = tickerChg[m.asset]
                    )
                    HorizontalDivider(color = c.border)
                }
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    if (remainingCount(visible.size, shown) > 0) {
                        OutlinedButton(
                            onClick = { shown += PAGE_SIZE },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                "Show more (${remainingCount(visible.size, shown)} more)",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (visible.size > PAGE_SIZE) {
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
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
        }
    }
    }
}

@Composable
fun PortfolioScreen(vm: AppViewModel, onBrowseMarkets: () -> Unit) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val balance by vm.balance.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val positions by vm.positions.collectAsState()
    val orders by vm.orders.collectAsState()
    val tradingDataError by vm.tradingDataError.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val currency by vm.displayCurrency.collectAsState()
    val rates by vm.rates.collectAsState()
    var showVaultInfo by remember { mutableStateOf(false) }
    val balanceText = balance?.let { fmtMoney(it, currency, rates) }
    val balanceFallback = when (tradingState) {
        is TradingState.NotLinked -> "Link a wallet to see your balance"
        is TradingState.Linked -> "Finish linking to see your balance"
        is TradingState.Unreachable -> "Balance unavailable. Check your connection."
        is TradingState.Ready -> "Balance could not be loaded."
    }
    val btcPrice = home.ticker.find { it.asset == "BTC" }?.price
    val btcText = btcEquivalentText(balance, btcPrice)
    val vaultNow = vaultBalance
    val balanceNow = balance
    val vaultText = if (vaultNow != null && (balanceNow == null || kotlin.math.abs(vaultNow - balanceNow) > 0.005)) "Vault " + fmtMoney(vaultNow, currency, rates) else null
    // Current value of the open positions, only when every position
    // can be priced from a loaded market. Otherwise the row hides
    // rather than showing a partial total as fact.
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

    Column(
        modifier = Modifier.fillMaxSize().background(c.background).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPad)
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Portfolio", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.ink, modifier = Modifier.weight(1f))
            // v1.1.52: shown only with Header placement.
            TabScreenHeaderMic(vm)
        }
        Spacer(modifier = Modifier.height(16.dp))
        BalanceCard(
            title = "Trading balance",
            note = if (TradingLock.depositsOpen) null else "Deposits open with trading.",
            balanceText = balanceText,
            balanceLoading = !tradingDataLoaded,
            balanceFallback = balanceFallback,
            btcText = btcText,
            vaultText = vaultText,
            onVaultClick = { showVaultInfo = true },
            showButtons = TradingLock.depositsOpen || TradingLock.withdrawalsOpen,
            onDeposit = { if (TradingLock.depositsOpen) vm.openTradingSite() },
            onWithdraw = { if (TradingLock.withdrawalsOpen) vm.openWithdrawSite() }
        )
        Spacer(modifier = Modifier.height(SectionGap))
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
                { vm.openTradingSite() },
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
        SectionHeader("History")
        Spacer(modifier = Modifier.height(8.dp))
        if (!tradingDataLoaded) {
            LoadingRow("Loading history")
        } else if (orders.isNotEmpty()) {
            for (order in orders) {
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
        Spacer(modifier = Modifier.height(32.dp))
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
            VoiceMicHeaderButton(onClick = { vm.onMicTapped() })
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
                Text(summary, fontSize = 14.sp, color = c.grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/**
 * The profile points area (v1.1.51, variant A): the Prognos
 * Points card with the carry progress, the traded stats row,
 * recent points from filled trades, and the filled-only note.
 */
@Composable
fun ProfilePointsSection(state: PointsUiState, onRetry: () -> Unit) {
    val c = appColors()
    Column(modifier = Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(Lime, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "PROGNOS POINTS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = c.grey
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                when (state) {
                    is PointsUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .width(120.dp)
                                .height(44.dp)
                                .background(c.surface2, RoundedCornerShape(8.dp))
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(c.surface2, RoundedCornerShape(6.dp))
                        )
                    }
                    is PointsUiState.NotLinked -> {
                        Text(
                            "Link a wallet to start earning points.",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.ink
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "1 point for every $10 traded. Points land when a trade fills.",
                            fontSize = 14.sp,
                            color = c.grey
                        )
                    }
                    is PointsUiState.Error -> {
                        Text(
                            "Your points could not be loaded. Check your connection and try again.",
                            fontSize = 14.sp,
                            color = c.grey
                        )
                        TextAction("Try again", onClick = onRetry, center = false)
                    }
                    is PointsUiState.Content -> PointsCardBody(data = state.data)
                }
            }
        }
        if (state is PointsUiState.Content) {
            val data = state.data
            Spacer(modifier = Modifier.height(20.dp))
            PointsStatsRow(data = data)
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "RECENT POINTS",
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
                Text("Filled trades only", fontSize = 12.sp, color = c.grey)
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (data.recent.isEmpty()) {
                Text(
                    "No points yet. Your first filled trade earns points here.",
                    fontSize = 14.sp,
                    color = c.grey,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            } else {
                for ((index, recent) in data.recent.withIndex()) {
                    if (index > 0) HorizontalDivider(color = c.border)
                    RecentPointRow(recent = recent)
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            "Points are earned on filled trades only. An order that does not fill earns nothing.",
            fontSize = 13.sp,
            color = c.grey
        )
    }
}

/** The points card body: the big total, the earn line, the
 * carry progress and the carry-over note. */
@Composable
private fun PointsCardBody(data: PointsData) {
    val c = appColors()
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            data.pointsTotal.toString(),
            fontSize = 56.sp,
            fontWeight = FontWeight.ExtraBold,
            color = c.ink
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            if (data.pointsTotal == 1) "point" else "points",
            fontSize = 16.sp,
            color = c.grey,
            modifier = Modifier.padding(bottom = 10.dp)
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.ink)) {
                append("1 point for every $10 traded.")
            }
            append(" Points land when a trade fills.")
        },
        fontSize = 15.sp,
        color = c.grey
    )
    Spacer(modifier = Modifier.height(18.dp))
    val fraction = pointsProgressFraction(data.carryUsdt, data.toGoUsdt)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(if (c.isDark) c.surface2 else c.border, RoundedCornerShape(3.dp))
            .semantics {
                contentDescription = fmtUsdWhole(data.carryUsdt) +
                    " traded towards your next point, " + fmtUsdWhole(data.toGoUsdt) + " to go"
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .background(pointsAccent(c), RoundedCornerShape(3.dp))
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.ink)) {
                    append(fmtUsdWhole(data.carryUsdt))
                }
                append(" traded towards your next point")
            },
            fontSize = 13.sp,
            color = c.grey,
            modifier = Modifier.weight(1f)
        )
        Text(
            fmtUsdWhole(data.toGoUsdt) + " to go",
            fontSize = 13.sp,
            color = c.grey
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    val carryValue = data.carryUsdt.trim().toDoubleOrNull() ?: 0.0
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (c.isDark) Color(0xFF232B12) else Color(0xFFF1F6DE),
                RoundedCornerShape(12.dp)
            )
            .border(
                1.dp,
                if (c.isDark) Color(0xFF3A4A1C) else Color(0xFFD9E8B4),
                RoundedCornerShape(12.dp)
            )
            .padding(14.dp)
    ) {
        Row {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(8.dp)
                    .background(Lime, CircleShape)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = c.ink)) {
                        append("Part amounts carry over.")
                    }
                    if (carryValue > 0) {
                        append(" " + fmtUsdWhole(data.carryUsdt) + " of your next $10 is already traded.")
                    } else {
                        append(" Every part amount counts towards your next point.")
                    }
                },
                fontSize = 14.sp,
                color = c.grey
            )
        }
    }
}

/** The three traded stats under the points card. */
@Composable
private fun PointsStatsRow(data: PointsData) {
    val c = appColors()
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = c.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PointsStat(
                value = fmtUsdWhole(data.tradedTotal),
                label = "TRADED IN TOTAL",
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(36.dp)
                    .background(c.border)
            )
            PointsStat(
                value = data.filledTrades.toString(),
                label = "FILLED TRADES",
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(36.dp)
                    .background(c.border)
            )
            PointsStat(
                value = data.pointsThisWeek.toString(),
                label = "POINTS THIS WEEK",
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(color = c.border)
    }
}

@Composable
private fun PointsStat(value: String, label: String, modifier: Modifier = Modifier) {
    val c = appColors()
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink)
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = c.grey,
            textAlign = TextAlign.Center
        )
    }
}

/** One recent points row: the market, the date, the traded
 * amount and the points it earned. */
@Composable
private fun RecentPointRow(recent: RecentPoint) {
    val c = appColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val code = assetCodeForMarketTitle(recent.marketTitle)
        if (code != null) {
            AssetLogo(code, 36)
        } else {
            TraderAvatar(name = recent.marketTitle)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                recent.marketTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val date = recentPointDateText(recent.atEpochSec)
            if (date.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(date, fontSize = 13.sp, color = c.grey)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                fmtUsdWhole(recent.amount) + " traded",
                fontSize = 13.sp,
                color = c.grey
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                pointsDeltaText(recent.pointsDelta),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = PrognosMonoFamily,
                color = pointsAccent(c)
            )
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
    val currency by vm.displayCurrency.collectAsState()
    val defaultAmount by vm.defaultTradeAmount.collectAsState()
    val feedbackOptIn by vm.voiceFeedbackOptIn.collectAsState()
    val voiceLanguage by vm.voiceLanguage.collectAsState()
    val micPosition by vm.micPosition.collectAsState()
    val crashReport by vm.lastCrashReport.collectAsState()
    val points by vm.points.collectAsState()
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
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.ink)
            // v1.1.15: the mic is a header button in the layout,
            // never a floating button over the voice toggle.
            // No tab bar on this screen: this header mic is the
            // one mic in both placements (v1.1.52).
            Spacer(modifier = Modifier.weight(1f))
            VoiceMicHeaderButton(onClick = { vm.onMicTapped() })
        }
        Spacer(modifier = Modifier.height(16.dp))

        SectionHeader("Profile")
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
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(
                            if (dark) Lime else Color(0xFF111111),
                            RoundedCornerShape(28.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        initial,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (dark) Color(0xFF111111) else Lime
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(displayName, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (auth.name.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(handleForName(auth.name), fontSize = 14.sp, color = c.grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    tradingSinceText(tradingSince)?.let { since ->
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(since, fontSize = 13.sp, color = c.grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(auth.email, fontSize = 14.sp, color = c.grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Spacer(modifier = Modifier.height(SectionGap))

        // v1.1.14: wallet, change password, currency and default trade
        // size are small compact drop-down rows that expand in place,
        // not large menu blocks. One row open at a time.
        SectionHeader("Account")
        Spacer(modifier = Modifier.height(8.dp))
        val linkedShort = link.linkedAddress?.let {
            if (it.length > 12) it.take(6) + "..." + it.takeLast(4) else it
        }
        SettingsDropDownRow(
            row = SettingsRowId.WALLET,
            summary = linkedShort ?: "Not linked",
            expanded = expandedRow == SettingsRowId.WALLET,
            onToggle = { expandedRow = if (expandedRow == SettingsRowId.WALLET) null else SettingsRowId.WALLET }
        ) {
            if (link.linkedAddress != null) {
                Text("Linked wallet", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                LinkedWalletRow(link.linkedAddress!!)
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
                    color = if (link.isError) c.ask else c.bid,
                    fontSize = 13.sp
                )
            }
            // v1.1.32: the wallet the app is waiting to verify, and the
            // link itself. The user opens it or copies it into their
            // own wallet browser; the app never opens a wallet.
            if (link.pendingAddress != null && link.linkedAddress == null) {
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                )
            ) {
                BusyButtonContent(
                    link.checking,
                    if (link.linkedAddress != null) "Change wallet" else "Link wallet",
                    "Linking...",
                    if (dark) Color(0xFF111111) else c.onPrimary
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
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
    Text("Change", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (dark) Lime else c.ink)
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
                            .background(if (picked) Lime.copy(alpha = 0.30f) else Color.Transparent)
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
                                    .background(Lime),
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
                Text("Microphone position", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "One mic at a time: the centred button in the tab bar, or the button in the header. Screens without a tab bar show the mic in the header.",
                    fontSize = 13.sp,
                    color = c.grey
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MicPosition.entries.forEach { option ->
                        val picked = option == micPosition
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (picked) Lime.copy(alpha = 0.30f) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (picked) Color.Transparent else c.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .semantics { this.selected = picked }
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Microphone position: " + option.label
                                ) { vm.setMicPosition(option) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = option.label,
                                fontSize = 15.sp,
                                fontWeight = if (picked) FontWeight.Bold else FontWeight.SemiBold,
                                color = c.ink,
                                modifier = Modifier.weight(1f)
                            )
                            if (picked) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Lime),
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
                            checkedTrackColor = Lime,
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
                                containerColor = if (dark) Lime else c.primary,
                                contentColor = if (dark) Color(0xFF111111) else c.onPrimary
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
                    onCheckedChange = { vm.toggleDarkMode() },
                    modifier = Modifier.semantics { contentDescription = "Dark mode switch" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF111111),
                        checkedTrackColor = Lime,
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
                        checkedThumbColor = Color(0xFF111111),
                        checkedTrackColor = Lime,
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                )
            ) {
                BusyButtonContent(busy, "Save new password", "Saving...", if (dark) Color(0xFF111111) else c.onPrimary)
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                )
            ) {
                BusyButtonContent(busy, "Verify code", "Verifying...", if (dark) Color(0xFF111111) else c.onPrimary)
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
                    containerColor = if (dark) Lime else c.primary,
                    contentColor = if (dark) Color(0xFF111111) else c.onPrimary
                )
            ) {
                BusyButtonContent(busy, "Send code", "Sending...", if (dark) Color(0xFF111111) else c.onPrimary)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPad)
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MarketCategory.entries.forEach { option ->
            val picked = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (picked) c.ink else c.surface)
                    .border(
                        width = 1.dp,
                        color = if (picked) c.ink else c.border,
                        shape = RoundedCornerShape(12.dp)
                    )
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
                    color = if (picked) c.background else c.ink,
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
    LaunchedEffect(Unit) { vm.refreshSports() }
    val selected = sports.selected
    if (selected != null) {
        SportsDetail(
            event = selected,
            markets = sports.markets,
            loading = sports.marketsLoading,
            onBack = { vm.closeSportsEvent() }
        )
        return
    }
    when {
        sports.loading && sports.events.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.ink)
            }
        }
        sports.error && sports.events.isEmpty() -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Sports could not be loaded. Check your connection and try again.",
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
        sports.events.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No sports events right now.", textAlign = TextAlign.Center, color = c.grey)
            }
        }
        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = ScreenPad),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { Spacer(modifier = Modifier.height(4.dp)) }
                items(sports.events, key = { it.id }) { event ->
                    SportsEventCard(event) { vm.openSportsEvent(event) }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
fun SportsEventCard(event: SportsEvent, onClick: () -> Unit) {
    val c = appColors()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = event.teamsLine) { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    event.teamsLine,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (event.live) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(c.primary)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "LIVE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = c.onPrimary
                        )
                    }
                }
            }
            val sub = listOf(event.title, event.matchStatus)
                .filter { it.isNotBlank() }
                .joinToString("  ")
            if (sub.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(sub, fontSize = 13.sp, color = c.grey, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun SportsDetail(
    event: SportsEvent,
    markets: List<SportsMarket>,
    loading: Boolean,
    onBack: () -> Unit
) {
    val c = appColors()
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenPad)
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Back",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = c.ink,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Back to sports") { onBack() }
                    .padding(vertical = 12.dp)
            )
        }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = ScreenPad),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    event.teamsLine,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.ink
                )
                if (event.title.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(event.title, fontSize = 14.sp, color = c.grey)
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
            when {
                loading -> item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = c.ink)
                    }
                }
                markets.isEmpty() -> item {
                    Text("No markets for this match yet.", fontSize = 15.sp, color = c.grey)
                }
                else -> items(markets, key = { it.id + it.heading }) { market ->
                    SportsMarketCard(market)
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
        Button(
            onClick = {},
            enabled = TradingLock.sportsTradingOpen,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenPad)
                .padding(vertical = 12.dp)
                .heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = c.primary,
                contentColor = c.onPrimary,
                disabledContainerColor = c.surface2,
                disabledContentColor = c.grey
            )
        ) {
            Text(
                "Sports trading opens soon.",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SportsMarketCard(market: SportsMarket) {
    val c = appColors()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (market.heading.isNotBlank()) {
                Text(
                    market.heading,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
            market.rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        row.label,
                        fontSize = 15.sp,
                        color = c.ink,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        val multiplier = fmtMultiplier(row.price)
                        if (multiplier != null) {
                            Text(
                                multiplier,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = c.ink
                            )
                            val cents = fmtCents(row.price)
                            if (cents != null) {
                                Text(cents, fontSize = 12.sp, color = c.grey)
                            }
                        } else {
                            Text("No price yet", fontSize = 14.sp, color = c.grey)
                        }
                    }
                }
            }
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
                    modifier = Modifier.size(40.dp)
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
            VoiceMicHeaderButton(onClick = { vm.onMicTapped() })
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

        Spacer(modifier = Modifier.height(16.dp))
        Text(market.question, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 27.sp, color = c.ink)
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
            val marketClosed = market.closed || (market.end > 0 && nowMinute * 60 >= market.end)
            Box(
                modifier = Modifier.size(8.dp)
                    .background(if (marketClosed) c.grey2 else c.bid, RoundedCornerShape(4.dp))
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
        Spacer(modifier = Modifier.height(16.dp))
        // Chart, no card border: "Win line" label, dashed win line, lime
        // fill, green end dot.
        val chart = detail.chart
        if (chart != null && chart.available == true && !chart.points.isNullOrEmpty()) {
            if (chart.line != null) {
                Text("Win line", fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey)
                Spacer(modifier = Modifier.height(6.dp))
            }
            PriceChart(points = chart.points, line = chart.line)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Average ${fmtTickerPrice(chart.average)}",
                    fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey,
                    maxLines = 1, modifier = Modifier.weight(1f)
                )
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Now ${fmtTickerPrice(chart.current)}",
                        fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey,
                        maxLines = 1
                    )
                    if (chart.line != null && chart.current != null) {
                        val above = chart.current >= chart.line
                        Text(
                            if (above) "Above the win line" else "Below the win line",
                            fontSize = 12.sp,
                            fontFamily = PrognosMonoFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (above) c.bid else c.ask,
                            maxLines = 1
                        )
                    }
                }
            }
        } else if (detail.loading && chart == null) {
            LoadingRow("Loading chart")
        } else {
            DesignedEmptyState(
                Icons.Filled.ShowChart,
                "Chart not available yet",
                "The chart shows the last hour of price once the market has quotes."
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        SectionHeader("Order book")
        Spacer(modifier = Modifier.height(12.dp))
        OrderBookTable(
            detail.bookUp,
            detail.bookDown,
            loading = detail.loading && detail.bookUp == null && detail.bookDown == null
        )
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
                val label = if (side == TradeSide.UP) "Buy Up" else "Buy Down"
                Box(
                    modifier = Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) {
                                if (side == TradeSide.UP) BidGreen else AskRed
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
                        color = if (selected) Color.White else c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                    "Trading balance loading"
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
                    .background(if (c.isDark) Color(0xFF232B12) else Color(0xFFEFF5D8), RoundedCornerShape(12.dp))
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
        // shape, the 5 USDT minimum, and the trading balance. An
        // amount that cannot trade shows why and the button stays
        // off, so it never costs a fingerprint.
        val amountError = orderAmountErrorForBalance(amount, balance)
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
                    tradingState is TradingState.NotLinked -> onOpenWallet()
                    tradingState is TradingState.Linked -> onOpenWallet()
                    else -> vm.refreshAll()
                }
            },
            enabled = tradingOpen && !tradeBusy && (!tradingReady || amountError == null),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (tradingReady) {
                    if (selectedSide == TradeSide.UP) BidGreen else AskRed
                } else {
                    c.primary
                },
                contentColor = if (tradingReady) Color.White else c.onPrimary,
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
                        tradingReady -> if (selectedSide == TradeSide.UP) "Buy Up" else "Buy Down"
                        tradingState is TradingState.NotLinked -> "Link wallet to trade"
                        tradingState is TradingState.Linked -> "Finish linking to trade"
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
                color = if (tradeIsError) c.ask else c.bid,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
    if (showVaultInfo) {
        VaultInfoDialog(onDismiss = { showVaultInfo = false })
    }
    }
}

@Composable
fun WalletScreen(vm: AppViewModel) {
    val c = appColors()
    val home by vm.home.collectAsState()
    val balance by vm.balance.collectAsState()
    val vaultBalance by vm.vaultBalance.collectAsState()
    val orders by vm.orders.collectAsState()
    val tradingDataLoaded by vm.tradingDataLoaded.collectAsState()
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
    val tradingState by vm.tradingState.collectAsState()
    val balanceFallback = when (tradingState) {
        is TradingState.NotLinked -> "Link a wallet to see your balance"
        is TradingState.Linked -> "Finish linking to see your balance"
        is TradingState.Unreachable -> "Balance unavailable. Check your connection."
        is TradingState.Ready -> "Balance could not be loaded."
    }
    WalletBackground {
        Column(
            modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPad)
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Wallet", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = c.ink, modifier = Modifier.weight(1f))
                // v1.1.52: shown only with Header placement.
                TabScreenHeaderMic(vm)
            }
            Spacer(modifier = Modifier.height(16.dp))
            BalanceCard(
                title = "Trading balance",
                note = null,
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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { vm.openTradingSite() },
                    enabled = TradingLock.depositsOpen,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Lime,
                        contentColor = Color(0xFF111111),
                        disabledContainerColor = if (c.isDark) Color(0xFF1C1C1C) else Color(0xFFEFEFEC),
                        disabledContentColor = c.grey
                    )
                ) {
                    Icon(
                        if (TradingLock.depositsOpen) Icons.Filled.ArrowDownward else Icons.Filled.Lock,
                        contentDescription = null, modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Deposit", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { vm.openWithdrawSite() },
                    enabled = TradingLock.withdrawalsOpen,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = c.ink,
                        disabledContentColor = c.grey
                    )
                ) {
                    Icon(
                        if (TradingLock.withdrawalsOpen) Icons.Filled.ArrowUpward else Icons.Filled.Lock,
                        contentDescription = null, modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Withdraw", fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!TradingLock.depositsOpen || !TradingLock.withdrawalsOpen) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Deposits and withdrawals open with trading.",
                    fontSize = 13.sp, color = c.grey, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
            }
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
                    if (link.linkedAddress != null && tradingState !is TradingState.NotLinked) {
                        Text("Wallet linked", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        LinkedWalletRow(link.linkedAddress!!)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            when (tradingState) {
                                is TradingState.Ready -> "Trading is open."
                                is TradingState.Linked -> "Finish linking to trade. Tap Check link."
                                is TradingState.Unreachable -> "Trading unavailable. Check your connection and try again."
                                is TradingState.NotLinked -> "Link your wallet to trade."
                            },
                            fontSize = 13.sp, color = c.grey
                        )
                        if (tradingState is TradingState.Linked) {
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
                        if (tradingState is TradingState.Unreachable) {
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { vm.refreshAll() },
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
                                color = if (link.isError) c.ask else c.bid,
                                fontSize = 14.sp
                            )
                        }
                        if (link.pendingAddress != null && link.linkedAddress == null) {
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
                                containerColor = if (c.isDark) Lime else c.primary,
                                contentColor = if (c.isDark) Color(0xFF111111) else c.onPrimary
                            )
                        ) {
                            BusyButtonContent(
                                link.checking,
                                "Link wallet",
                                "Linking...",
                                if (c.isDark) Color(0xFF111111) else c.onPrimary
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
            Spacer(modifier = Modifier.height(SectionGap))
            SectionHeader("Transactions")
            Spacer(modifier = Modifier.height(8.dp))
            if (!tradingDataLoaded) {
                LoadingRow("Loading transactions")
            } else if (orders.isNotEmpty()) {
                for (order in orders.take(5)) {
                    OrderRow(order, home.markets.find { m -> m.outcomes.any { it.tokenId == order.tokenId } })
                    HorizontalDivider(color = c.border)
                }
            } else {
                DesignedEmptyState(
                    Icons.Filled.History,
                    "No transactions yet",
                    "Deposits, withdrawals and settled trades will show here."
                )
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
