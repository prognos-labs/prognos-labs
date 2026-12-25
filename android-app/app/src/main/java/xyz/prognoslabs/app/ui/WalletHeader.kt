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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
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
    onLime: Boolean = false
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
        else -> null
    }
    var menuOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = menuOpen) { menuOpen = false }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = HeaderSizes.CHIP_HEIGHT.dp)
                .background(
                    if (walletState == HeaderWalletState.Disconnected) {
                        if (onLime) Color(0xFF111111) else Lime
                    } else Panel,
                    RoundedCornerShape(999.dp)
                )
                .border(1.dp, PanelBorder, RoundedCornerShape(999.dp))
                .clickable {
                    when (walletState) {
                        HeaderWalletState.Linked -> menuOpen = !menuOpen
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
                HeaderWalletState.Disconnected -> Text(
                    "Connect", color = if (onLime) Lime else Color(0xFF111111), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                HeaderWalletState.ConnectedUnlinked -> Column {
                    Text(shortWalletAddress(address ?: ""), color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Link wallet", color = Lime, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                HeaderWalletState.Linked -> Column {
                    Text(shortWalletAddress(address ?: ""), color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tradingBalance?.let { "$" + it } ?: "-", color = Lime, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 * The wallet menu, in order: short address, trading balance, Vault
 * balance, referral link with Copy and Share, Deposit, Withdraw,
 * Move USDT, Disconnect. Every control is at least 44dp tall.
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
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 240.dp, max = 300.dp).background(Panel)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(shortWalletAddress(address ?: ""), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            MenuBalanceRow("Trading balance", tradingBalance)
            MenuBalanceRow("Vault balance", vaultBalance)
            Spacer(Modifier.height(6.dp))
            Text("Referral", color = Muted, fontSize = 12.sp)
            if (referral != null) {
                Text(referral.link, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuTextButton("Copy") {
                        clipboard.setText(AnnotatedString(referral.link))
                        copied = true
                    }
                    MenuTextButton("Share") { shareReferralLink(context, referral.link) }
                }
                if (copied) Text("Referral link copied", color = Lime, fontSize = 12.sp)
            } else {
                MenuTextButton("Referral", onReferral)
            }
        }
        HorizontalDivider(color = PanelBorder)
        MenuActionRow("Deposit", onDeposit)
        MenuActionRow("Withdraw", onWithdraw)
        MenuActionRow("Move USDT", onMoveUsdt)
        MenuActionRow("Disconnect", onDisconnect)
    }
}

@Composable
private fun MenuBalanceRow(label: String, value: String?) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 12.sp, maxLines = 1)
        Text(value?.let { "$" + it } ?: "-", color = Color.White, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun MenuTextButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.heightIn(min = HeaderSizes.MENU_ITEM_HEIGHT.dp).clickable(onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Lime, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun MenuActionRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = HeaderSizes.MENU_ITEM_HEIGHT.dp).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
