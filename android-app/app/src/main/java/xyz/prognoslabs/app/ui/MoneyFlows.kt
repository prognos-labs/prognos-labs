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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.data.AppConfig
import xyz.prognoslabs.app.data.TransferDirection
import xyz.prognoslabs.app.model.WithdrawGuard
import xyz.prognoslabs.app.model.moveDirectionLabel
import xyz.prognoslabs.app.model.moveReviewRows
import xyz.prognoslabs.app.model.withdrawBalanceLine
import xyz.prognoslabs.app.model.withdrawGuard
import xyz.prognoslabs.app.model.withdrawMoveButtonText
import xyz.prognoslabs.app.model.withdrawOverTotalText
import xyz.prognoslabs.app.model.serverMoveAmount
import java.math.BigDecimal

/** Chains the withdraw screen offers, with their chain ids. */
val WITHDRAW_CHAINS: List<Pair<String, Int>> = listOf("BSC" to 56, "Ethereum" to 1, "Arbitrum" to 42161)

@Composable
private fun MoneyHeader(title: String, onBack: () -> Unit) {
    val c = appColors()
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Back", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Text(title, color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun MoneyPrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = appColors()
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.primary, contentColor = c.onPrimary,
            disabledContainerColor = c.surface2, disabledContentColor = c.grey
        )
    ) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Withdraw screen. Withdrawals come from the Vault. A short Vault
 * offers the exact move first; over the total says the most that
 * can go out now. Unknown balances continue to the server guard.
 */
@Composable
fun WithdrawScreen(vm: AppViewModel, onBack: () -> Unit, onMoveUsdt: (String) -> Unit) {
    val c = appColors()
    val money by vm.money.collectAsState()
    var amount by remember { mutableStateOf("") }
    var chainId by remember { mutableStateOf(WITHDRAW_CHAINS.first().second) }
    var reviewed by remember { mutableStateOf(false) }
    BackHandler { onBack() }
    LaunchedEffect(Unit) { vm.refreshTransferBalances() }
    val balances = money.transferBalances
    val guard = withdrawGuard(amount, balances?.vault, balances?.trading)
    val serverMove = money.serverMoveAmount
    Column(
        modifier = Modifier.fillMaxSize().background(c.background).padding(horizontal = ScreenPad, vertical = 12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MoneyHeader("Withdraw", onBack)
        Text(withdrawBalanceLine(balances?.vault, balances?.trading), color = c.ink, fontSize = 14.sp)
        Text("Withdrawals come from your Vault.", color = c.grey, fontSize = 13.sp)
        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it; reviewed = false; vm.clearWithdrawReview() },
            label = { Text("Amount (USDT)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = c.surface, focusedContainerColor = c.surface, unfocusedBorderColor = c.border, focusedBorderColor = c.ink, focusedTextColor = c.ink, unfocusedTextColor = c.ink),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WITHDRAW_CHAINS.forEach { (label, id) ->
                Box(
                    modifier = Modifier.heightIn(min = 44.dp)
                        .background(if (chainId == id) Color(0xFF111111) else c.surface, RoundedCornerShape(999.dp))
                        .border(1.dp, c.border, RoundedCornerShape(999.dp))
                        .clickable { chainId = id; reviewed = false; vm.clearWithdrawReview() }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(label, color = if (chainId == id) Color.White else c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        when {
            serverMove != null -> {
                money.withdrawMessage?.let { Text(it, color = c.ink, fontSize = 13.sp) }
                MoneyPrimaryButton(withdrawMoveButtonText(serverMove), enabled = !money.moveBusy) {
                    vm.startMove(TransferDirection.ToVault, serverMove, fromWithdraw = true)
                }
            }
            guard is WithdrawGuard.MoveToVault -> {
                MoneyPrimaryButton(withdrawMoveButtonText(guard.moveAmount), enabled = !money.moveBusy) {
                    vm.startMove(TransferDirection.ToVault, guard.moveAmount, fromWithdraw = true)
                }
            }
            guard is WithdrawGuard.OverTotal -> Text(withdrawOverTotalText(guard.maxWithdraw), color = c.ink, fontSize = 13.sp)
            else -> Unit
        }
        if (money.moveProcessing) {
            MoneyPrimaryButton("Check move", enabled = !money.moveBusy) { vm.checkMove() }
        }
        money.moveMessage?.let { Text(it, color = c.grey, fontSize = 13.sp) }
        if (!reviewed) {
            MoneyPrimaryButton(
                "Review withdrawal",
                enabled = amount.isNotBlank() && guard !is WithdrawGuard.OverTotal && !money.withdrawBusy
            ) {
                reviewed = true
                vm.requestWithdrawReview(amount, chainId)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(12.dp)).border(1.dp, c.border, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReviewRow("Amount", amount + " USDT")
                ReviewRow("Chain", WITHDRAW_CHAINS.firstOrNull { it.second == chainId }?.first ?: "")
                ReviewRow("From", "Vault")
                ReviewRow("To", "Your wallet")
            }
            money.signError?.let { Text(it, color = c.ink, fontSize = 13.sp) }
            money.withdrawMessage?.let { Text(it, color = c.grey, fontSize = 13.sp) }
            MoneyPrimaryButton("Sign withdrawal", enabled = money.signReply != null && !money.withdrawBusy) {
                vm.openBrowser(AppConfig.WITHDRAW_PAGE_URL)
            }
        }
        OutlinedButton(onClick = { onMoveUsdt(amount) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Move USDT", color = c.ink, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ReviewRow(label: String, value: String) {
    val c = appColors()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = c.grey, fontSize = 13.sp, maxLines = 1)
        Text(value, color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Move USDT screen. The direction switch reads To trading and To
 * Vault. Review shows From and To rows. Changing direction or
 * amount after review resets the review.
 */
@Composable
fun TransferScreen(vm: AppViewModel, initialDirection: TransferDirection, initialAmount: String, onBack: () -> Unit) {
    val c = appColors()
    val money by vm.money.collectAsState()
    var direction by remember { mutableStateOf(initialDirection) }
    var amount by remember { mutableStateOf(initialAmount) }
    var reviewed by remember { mutableStateOf(false) }
    BackHandler { onBack() }
    LaunchedEffect(Unit) { vm.refreshTransferBalances() }
    val balances = money.transferBalances
    Column(
        modifier = Modifier.fillMaxSize().background(c.background).padding(horizontal = ScreenPad, vertical = 12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MoneyHeader("Move USDT", onBack)
        Text(withdrawBalanceLine(balances?.vault, balances?.trading), color = c.ink, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(TransferDirection.ToTrading, TransferDirection.ToVault).forEach { option ->
                Box(
                    modifier = Modifier.heightIn(min = 44.dp)
                        .background(if (direction == option) Color(0xFF111111) else c.surface, RoundedCornerShape(999.dp))
                        .border(1.dp, c.border, RoundedCornerShape(999.dp))
                        .clickable { direction = option; reviewed = false }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(moveDirectionLabel(option), color = if (direction == option) Color.White else c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it; reviewed = false },
            label = { Text("Amount (USDT)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = c.surface, focusedContainerColor = c.surface, unfocusedBorderColor = c.border, focusedBorderColor = c.ink, focusedTextColor = c.ink, unfocusedTextColor = c.ink),
            modifier = Modifier.fillMaxWidth()
        )
        if (direction == TransferDirection.ToVault && balances?.transferableToVault != null) {
            Text("You can move up to $" + balances.transferableToVault + " to your Vault.", color = c.grey, fontSize = 13.sp)
        }
        if (!reviewed) {
            MoneyPrimaryButton("Review move", enabled = amount.isNotBlank()) { reviewed = true }
        } else {
            val (from, to) = moveReviewRows(direction)
            Column(
                modifier = Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(12.dp)).border(1.dp, c.border, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReviewRow("From", from)
                ReviewRow("To", to)
                ReviewRow("Amount", amount + " USDT")
            }
            if (money.moveProcessing) {
                MoneyPrimaryButton("Check move", enabled = !money.moveBusy) { vm.checkMove() }
            } else {
                MoneyPrimaryButton("Move " + amount + " USDT", enabled = !money.moveBusy) {
                    vm.startMove(direction, amount)
                }
            }
        }
        money.moveMessage?.let { Text(it, color = c.grey, fontSize = 13.sp) }
    }
}
