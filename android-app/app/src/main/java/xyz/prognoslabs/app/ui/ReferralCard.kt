package xyz.prognoslabs.app.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.data.fmtUsdWhole

/**
 * The referral card (v1.1.56), under the points card. Copy and
 * share use the link the server sent. Stats are the server
 * figures, and recent rows stay masked as sent.
 */
@Composable
fun ReferralCard(state: ReferralUiState, onRetry: () -> Unit, onConnect: () -> Unit = {}) {
    val c = appColors()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, c.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                "Your referral link",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = c.ink
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Share your link. You earn 1 referral point for every \$100 your referrals trade, on filled trades only. Points carry no cash value.",
                fontSize = 14.sp,
                color = c.grey
            )
            Spacer(modifier = Modifier.height(14.dp))
            when (state) {
                is ReferralUiState.Loading -> Text(
                    "Loading your link.", fontSize = 14.sp, color = c.grey
                )
                is ReferralUiState.NotLinked -> Text(
                    "Link a wallet to get your referral link.",
                    fontSize = 14.sp, color = c.grey
                )
                is ReferralUiState.Error -> {
                    Text(
                        "Your referral link could not be loaded. Check your connection and try again.",
                        fontSize = 14.sp, color = c.grey
                    )
                    TextAction("Try again", onClick = onRetry, center = false)
                }
                is ReferralUiState.Content -> {
                    val data = state.data
                    Text(
                        data.link,
                        fontSize = 13.sp,
                        fontFamily = PrognosMonoFamily,
                        color = c.ink
                    )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("Connect wallet", fontWeight = FontWeight.Bold)
                }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(data.link))
                                copied = true
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                        ) {
                            Text(
                                if (copied) "Referral link copied" else "Copy",
                                fontWeight = FontWeight.Bold, fontSize = 14.sp
                            )
                        }
                        Button(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        data.link
                                    )
                                }
                                context.startActivity(
                                    Intent.createChooser(send, "Share your Prognos Labs link")
                                )
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.primary,
                                contentColor = c.onPrimary
                            )
                        ) {
                            Text("Share", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    ReferralStatRow(
                        "Link opens", data.clicks.toString(),
                        "Registered", data.registered.toString()
                    )
                    ReferralStatRow(
                        "Linked wallets", data.joined.toString(),
                        "Traded", data.traded.toString()
                    )
                    ReferralStatRow(
                        "Referral volume", fmtUsdWhole(data.referredVolume),
                        "Referral points", data.referralPoints.toString()
                    )
                    if (data.recent.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            "RECENT REFERRALS",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                            color = c.ink
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        for (row in data.recent) {
                            Text(
                                row, fontSize = 14.sp, color = c.grey,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReferralStatRow(
    leftLabel: String, leftValue: String,
    rightLabel: String, rightValue: String
) {
    val c = appColors()
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(leftValue, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Text(leftLabel, fontSize = 12.sp, color = c.grey)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(rightValue, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Text(rightLabel, fontSize = 12.sp, color = c.grey)
        }
    }
}


/** Opens the system share sheet with the exact referral link. */
fun shareReferralLink(context: android.content.Context, link: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, link)
    }
    context.startActivity(android.content.Intent.createChooser(intent, "Share"))
}
