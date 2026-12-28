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

/** Settings referral: link, Copy, Share. Few clear words only. */
@Composable
fun ReferralCard(state: ReferralUiState, onRetry: () -> Unit, onConnect: () -> Unit = {}) {
    val c = appColors()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        shape = RoundedCornerShape(CardRadius),
        border = BorderStroke(1.dp, c.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            Text("Referral", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(modifier = Modifier.height(14.dp))
            when (state) {
                is ReferralUiState.Loading -> LoadingRow("Loading referral")
                is ReferralUiState.NotLinked -> Button(
                    onClick = onConnect,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary)
                ) { Text("Link wallet", fontWeight = FontWeight.Bold) }
                is ReferralUiState.Error -> Column {
                    Text("Referral unavailable. Check your connection.", fontSize = 14.sp, color = c.grey)
                    Spacer(modifier = Modifier.height(8.dp))
                    TextAction("Try again", onClick = onRetry, center = false)
                }
                is ReferralUiState.Content -> {
                    Text(state.data.link, fontSize = 13.sp, fontFamily = PrognosMonoFamily, color = c.ink)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(state.data.link)); copied = true },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)
                        ) { Text(if (copied) "Copied" else "Copy", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                        Button(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, state.data.link)
                                }
                                context.startActivity(Intent.createChooser(send, "Share"))
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary)
                        ) { Text("Share", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                    }
                }
            }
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
