package xyz.prognoslabs.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.UUID
import kotlinx.coroutines.launch
import xyz.prognoslabs.app.data.PriceAlert
import xyz.prognoslabs.app.data.PriceAlertAsset
import xyz.prognoslabs.app.data.PriceAlertDirection
import xyz.prognoslabs.app.data.PriceAlertLogic
import xyz.prognoslabs.app.data.PriceAlertScheduler
import xyz.prognoslabs.app.data.PriceAlertStore

/** v1.1.54: the price alerts section inside the existing Notifications
 * screen, reached from the Dashboard bell. Creating an alert asks for
 * the Android 13 notification permission. */
@Composable
fun PriceAlertsSection() {
    val c = appColors()
    val context = LocalContext.current
    val store = remember(context) { PriceAlertStore(context.applicationContext) }
    val alerts by store.alerts.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var asset by remember { mutableStateOf(PriceAlertAsset.BTC) }
    var direction by remember { mutableStateOf(PriceAlertDirection.ABOVE) }
    var target by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            message = "Notifications are off for Prognos Labs. " +
                "You can turn them on in your phone settings."
        }
    }

    LaunchedEffect(context) {
        PriceAlertScheduler.schedule(context.applicationContext)
    }

    fun createAlert() {
        val price = target.replace(",", "").replace("$", "").trim().toDoubleOrNull()
        if (price == null || price <= 0.0) {
            message = "Enter a price above zero."
            return
        }
        scope.launch {
            store.add(
                PriceAlert(
                    id = UUID.randomUUID().toString(),
                    asset = asset.symbol,
                    direction = direction.code,
                    targetPrice = price,
                    enabled = true,
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
        PriceAlertScheduler.schedule(context.applicationContext)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        target = ""
        message = "Alert created. Prognos Labs checks prices every 15 minutes."
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Price alerts", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Set your own Bitcoin and Ethereum alerts. Prognos Labs also " +
                "sends automatic alerts when Bitcoin or Ethereum crosses a " +
                "round level or moves 2 percent between checks.",
            fontSize = 13.sp,
            color = c.grey
        )
        Spacer(modifier = Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = c.surface),
            shape = RoundedCornerShape(CardRadius),
            border = BorderStroke(1.dp, c.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    PriceAlertAsset.entries.forEachIndexed { index, option ->
                        if (index > 0) Spacer(modifier = Modifier.width(8.dp))
                        ChoiceButton(
                            label = option.displayName + " " + option.symbol,
                            selected = asset == option,
                            modifier = Modifier.weight(1f)
                        ) { asset = option }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    PriceAlertDirection.entries.forEachIndexed { index, option ->
                        if (index > 0) Spacer(modifier = Modifier.width(8.dp))
                        ChoiceButton(
                            label = option.label,
                            selected = direction == option,
                            modifier = Modifier.weight(1f)
                        ) { direction = option }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("Target price in dollars") },
                    placeholder = { Text("45000") },
                    prefix = { Text("$") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                        .semantics { contentDescription = "Target price" }
                )
                if (!message.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(message.orEmpty(), fontSize = 13.sp, color = c.grey)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { createAlert() },
                    modifier = Modifier.fillMaxWidth()
                        .semantics { contentDescription = "Create price alert" },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.primary,
                        contentColor = c.onPrimary
                    )
                ) {
                    Text("Create alert", fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text("Your alerts", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Spacer(modifier = Modifier.height(8.dp))
        if (alerts.isEmpty()) {
            Text(
                "No price alerts yet. Create one above and Prognos Labs " +
                    "will watch the price for you.",
                fontSize = 13.sp,
                color = c.grey
            )
        } else {
            alerts.sortedWith(
                compareByDescending<PriceAlert> { it.enabled }
                    .thenByDescending { it.createdAtMs }
            ).forEach { alert ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    colors = CardDefaults.cardColors(containerColor = c.surface),
                    shape = RoundedCornerShape(CardRadius),
                    border = BorderStroke(1.dp, c.border),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                alert.assetEnum.displayName + " " +
                                    alert.directionEnum.label.lowercase() + " " +
                                    PriceAlertLogic.formatPrice(alert.targetPrice),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.ink
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                if (alert.enabled) {
                                    "Watching. Checks run every 15 minutes."
                                } else if (alert.lastPrice != null) {
                                    "Triggered at " +
                                        PriceAlertLogic.formatPrice(alert.lastPrice) +
                                        ". Rearm it to watch again."
                                } else {
                                    "Triggered. Rearm it to watch again."
                                },
                                fontSize = 13.sp,
                                color = c.grey
                            )
                        }
                        if (!alert.enabled) {
                            TextButton(onClick = { scope.launch { store.rearm(alert.id) } }) {
                                Text("Rearm")
                            }
                        }
                        TextButton(onClick = { scope.launch { store.delete(alert.id) } }) {
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = appColors()
    Button(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = label },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Lime else c.surface,
            contentColor = if (selected) Color(0xFF111111) else c.ink
        ),
        border = BorderStroke(1.dp, c.border),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
