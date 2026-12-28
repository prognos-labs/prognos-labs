package xyz.prognoslabs.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.data.ReferralData
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.model.HeaderSizes
import xyz.prognoslabs.app.model.HeaderWalletState
import xyz.prognoslabs.app.model.headerChipLabel
import xyz.prognoslabs.app.model.shortWalletAddress

/** The header wallet state for a trading state. */
fun headerWalletState(state: TradingState): HeaderWalletState = when (state) {
    is TradingState.Ready -> HeaderWalletState.Linked
    is TradingState.Linked -> HeaderWalletState.ConnectedUnlinked
    // v1.1.76: a linked wallet stays linked on screen when one
    // check fails. Connect here read as never linked.
    is TradingState.Unreachable ->
        if (state.knownAddress.isNullOrBlank()) HeaderWalletState.Disconnected
        else HeaderWalletState.ConnectedUnlinked
    else -> HeaderWalletState.Disconnected
}

/**
 * The wallet chip in the header row. It is a real button at least
 * 44dp tall. No wallet shows Connect. A connected but
 * unlinked wallet shows its short address and Link wallet. A linked
 * wallet shows its short address and trading balance, and tapping
 * opens the wallet menu.
 */
@Composable
fun WalletHeaderChip(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onDark: Boolean = false
) {
    val tradingStateState by vm.tradingState.collectAsState()
    val tradingState = tradingStateState
    val balance by vm.balance.collectAsState()
    val vault by vm.vaultBalance.collectAsState()
    val referralState by vm.referral.collectAsState()
    val tradingBalance = balance?.let { String.format(java.util.Locale.US, "%.2f", it) }
    val vaultBalance = vault?.let { String.format(java.util.Locale.US, "%.2f", it) }
    val referral = (referralState as? ReferralUiState.Content)?.data
    val onDeposit: () -> Unit = { vm.requestWalletConnect("deposit") }
    val onWithdraw: () -> Unit = { vm.openMoneyScreen("withdraw") }
    val onMoveUsdt: () -> Unit = { vm.openMoneyScreen("transfer") }
    val onReferral: () -> Unit = { vm.requestWalletConnect("referral") }
    val walletState = headerWalletState(tradingState)
    val address = when (tradingState) {
        is TradingState.Ready -> tradingState.address
        is TradingState.Linked -> tradingState.address
        is TradingState.Unreachable -> tradingState.knownAddress
        else -> null
    }
    val offlineLinked = tradingState is TradingState.Unreachable && !address.isNullOrBlank()
    var menuOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = menuOpen) { menuOpen = false }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = HeaderSizes.CHIP_HEIGHT.dp)
                .background(Color(0xFF222222), RoundedCornerShape(999.dp))
                .border(1.dp, Color(0xFF444444), RoundedCornerShape(999.dp))
                .clickable {
                    when {
                        walletState == HeaderWalletState.Linked -> menuOpen = !menuOpen
                        offlineLinked -> vm.retryTrading()
                        else -> vm.requestWalletConnect()
                    }
                }
                .semantics {
                    role = Role.Button
                    contentDescription = headerChipLabel(walletState, address, tradingBalance)
                }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (walletState) {
                HeaderWalletState.Disconnected -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.height(7.dp).widthIn(min = 7.dp).background(Lime, RoundedCornerShape(999.dp)))
                    Spacer(modifier = Modifier.widthIn(min = 6.dp))
                    Text("Connect", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                }
                HeaderWalletState.ConnectedUnlinked -> Column {
                    Text(shortWalletAddress(address ?: ""), color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (offlineLinked) "Try again" else "Link wallet", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                HeaderWalletState.Linked -> Column {
                    Text(shortWalletAddress(address ?: ""), color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tradingBalance?.let { "$" + it } ?: "—", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        WalletMenu(
            expanded = menuOpen,
            address = address,
            tradingBalance = tradingBalance,
            vaultBalance = vaultBalance,
            referral = referral,
            onDismiss = { menuOpen = false },
            onDeposit = { menuOpen = false; onDeposit() },
            onWithdraw = { menuOpen = false; onWithdraw() },
            onMoveUsdt = { menuOpen = false; onMoveUsdt() },
            onReferral = { menuOpen = false; onReferral() },
            onDisconnect = { menuOpen = false; vm.disconnectWallet() }
        )
    }
}

/**
 * D3 wallet menu: a bottom sheet, so it never covers the balance
 * or money actions at the top. Order: address, trading balance,
 * Vault balance, referral link with Copy and Share, Deposit,
 * Withdraw, Move USDT, Disconnect. Every control at least 48dp.
 */
@Composable
fun WalletMenu(
    expanded: Boolean,
    address: String?,
    tradingBalance: String?,
    vaultBalance: String?,
    referral: ReferralData?,
    onDismiss: () -> Unit,
    onDeposit: () -> Unit,
    onWithdraw: () -> Unit,
    onMoveUsdt: () -> Unit,
    onReferral: () -> Unit,
    onDisconnect: () -> Unit
) {
    if (!expanded) return
    val c = appColors()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp)
                    .background(c.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, c.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(shortWalletAddress(address ?: ""), color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.height(8.dp))
                MenuBalanceRow("Trading balance", tradingBalance)
                MenuBalanceRow("Vault balance", vaultBalance)
                Spacer(Modifier.height(10.dp))
                Text("Referral", color = c.grey, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (referral != null) {
                    Text(referral.link, color = c.ink, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MenuTextButton("Copy") { clipboard.setText(AnnotatedString(referral.link)); copied = true }
                        MenuTextButton("Share") { shareReferralLink(context, referral.link) }
                    }
                    if (copied) Text("Referral link copied", color = c.ink, fontSize = 12.sp)
                } else {
                    MenuTextButton("Referral", onReferral)
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = c.border)
                MenuActionRow("Deposit", onDeposit)
                MenuActionRow("Withdraw", onWithdraw)
                MenuActionRow("Move USDT", onMoveUsdt)
                MenuActionRow("Disconnect", onDisconnect)
            }
        }
    }
}

@Composable
private fun MenuBalanceRow(label: String, value: String?) {
    val c = appColors()
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = c.grey, fontSize = 13.sp, maxLines = 1)
        Text(value?.let { "$" + it } ?: "—", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun MenuTextButton(label: String, onClick: () -> Unit) {
    val c = appColors()
    Box(
        modifier = Modifier.heightIn(min = 48.dp).background(c.surface2, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun MenuActionRow(label: String, onClick: () -> Unit) {
    val c = appColors()
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = c.ink, fontSize = 15.sp, maxLines = 1)
    }
}
