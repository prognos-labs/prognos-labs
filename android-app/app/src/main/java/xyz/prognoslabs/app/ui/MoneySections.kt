package xyz.prognoslabs.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.data.ClaimItem
import xyz.prognoslabs.app.data.OrderItem
import xyz.prognoslabs.app.data.fmtUsdWhole
import xyz.prognoslabs.app.data.isOpenOrderStatus

/**
 * Open orders with cancel buttons (v1.1.56). Cancelling asks
 * first. The tap on the confirm button is the instruction.
 */
@Composable
fun OpenOrdersSection(
    orders: List<OrderItem>,
    busy: Boolean,
    onCancel: (OrderItem) -> Unit
) {
    val c = appColors()
    val open = orders.filter { isOpenOrderStatus(it.status) && !it.orderId.isNullOrBlank() }
    var pending by remember { mutableStateOf<OrderItem?>(null) }
    SectionHeader("Open orders")
    Spacer(modifier = Modifier.height(8.dp))
    if (open.isEmpty()) {
        Text("No open orders.", fontSize = 14.sp, color = c.grey)
    } else {
        for (order in open) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        order.label, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = c.ink,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    if (order.detail.isNotBlank()) {
                        Text(order.detail, fontSize = 13.sp, color = c.grey)
                    }
                }
                OutlinedButton(
                    onClick = { pending = order },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ask)
                ) { Text("Cancel", fontWeight = FontWeight.Bold) }
            }
            HorizontalDivider(color = c.border)
        }
    }
    pending?.let { order ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Cancel this order?") },
            text = {
                Text(
                    order.label + "\nThe order will be cancelled. Any part that already filled stays filled."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pending = null
                        onCancel(order)
                    },
                    enabled = !busy
                ) { Text("Cancel order") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Keep order") }
            }
        )
    }
}

/**
 * Claimable winnings with claim buttons (v1.1.56). Claiming
 * asks first. Processing claims say so in plain words.
 */
@Composable
fun ClaimsSection(
    claims: List<ClaimItem>,
    busy: Boolean,
    totalClaimable: String = "0",
    onClaim: (ClaimItem) -> Unit
) {
    val c = appColors()
    var pending by remember { mutableStateOf<ClaimItem?>(null) }
    SectionHeader("Claimable winnings")
    Spacer(modifier = Modifier.height(8.dp))
    if ((totalClaimable.toDoubleOrNull() ?: 0.0) > 0.0) {
        Text(
            "Total to claim " + fmtUsdWhole(totalClaimable) + " USDT",
            fontSize = 14.sp, color = c.grey
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
    if (claims.isEmpty()) {
        Text("No winnings to claim.", fontSize = 14.sp, color = c.grey)
    } else {
        for (claim in claims) {
            val processing = claim.status?.trim()?.lowercase() == "processing"
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        claim.title, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = c.ink,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when {
                            processing -> "Processing"
                            claim.claimable -> fmtUsdWhole(claim.amount)
                            else -> claim.status.orEmpty()
                        },
                        fontSize = 13.sp, color = c.grey
                    )
                }
                Button(
                    onClick = { pending = claim },
                    enabled = !busy && claim.claimable,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary,
                        disabledContainerColor = c.surface2,
                        disabledContentColor = c.grey
                    )
                ) {
                    Text(
                        if (processing) "Processing" else "Claim",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            HorizontalDivider(color = c.border)
        }
    }
    pending?.let { claim ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Claim your winnings?") },
            text = {
                Text(claim.title + "\n" + fmtUsdWhole(claim.amount))
            },
            confirmButton = {
                Button(
                    onClick = {
                        pending = null
                        onClaim(claim)
                    },
                    enabled = !busy
                ) { Text("Claim") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Not yet") }
            }
        )
    }
}
