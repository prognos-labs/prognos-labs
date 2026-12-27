package xyz.prognoslabs.app.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// v1.1.63 design v2. Tokens is a trading terminal for meme and RWA coins,
// terminal style: search, Meme / RWA tabs, token list, tap a row for
// the terminal. Only real row is NEW / USDC, not open yet. No fake
// coins, no fake prices.
@Composable
fun TokensScreen() {
    var detail by remember { mutableStateOf(false) } // D3: token list first
    if (detail) {
        TokenTerminal(onBack = { detail = false })
    } else {
        TokenList(onOpen = { detail = true })
    }
}

@Composable
private fun TokenList(onOpen: () -> Unit) {
    val c = appColors()
    var tab by remember { mutableStateOf("Meme") }
    var query by remember { mutableStateOf("") }
    val normalizedQuery = query.lowercase().replace(" ", "").replace("/", "")
    val showNew = tab == "Meme" &&
        (normalizedQuery.isBlank() || "newusdc".contains(normalizedQuery) || normalizedQuery == "new/usdc".replace("/", ""))
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoImage(38)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Tokens", color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text("NEW / USDC", color = c.grey, fontSize = 11.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search token", color = c.placeholder) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = c.grey) },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = c.surface2,
                focusedContainerColor = c.surface2,
                unfocusedBorderColor = c.border,
                focusedBorderColor = c.ink,
                focusedTextColor = c.ink,
                unfocusedTextColor = c.ink
            )
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Meme", "RWA").forEach { name ->
                val picked = tab == name
                Box(
                    modifier = Modifier
                        .background(
                            if (picked) c.accent else c.surface2,
                            RoundedCornerShape(20.dp)
                        )
                        .clickable(role = Role.Tab, onClickLabel = name) { tab = name }
                        .padding(horizontal = 20.dp, vertical = 11.dp)
                ) {
                    Text(
                        name,
                        color = if (picked) c.onAccent else c.grey,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Token", color = c.grey, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("Price", color = c.grey, fontSize = 13.sp)
            Spacer(Modifier.width(56.dp))
            Text("24h", color = c.grey, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = c.border)
        if (showNew) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, c.border, RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "NEW / USDC") { onOpen() }
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(c.surface2, CircleShape)
                        .border(1.dp, c.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("?", color = c.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("NEW", color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("NEW / USDC", color = c.grey, fontSize = 13.sp)
                }
                Text("Not open yet", color = c.grey, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider(color = c.border)
        } else {
            Spacer(Modifier.height(28.dp))
            Text(
                if (tab == "RWA") "No RWA tokens yet" else "No token found",
                color = c.grey,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun TokenTerminal(onBack: () -> Unit) {
    val c = appColors()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = c.ink,
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(role = Role.Button, onClickLabel = "Back") { onBack() }
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(c.surface2, CircleShape)
                        .border(1.dp, c.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("?", color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("NEW / USDC", color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("No trades yet", color = c.grey, fontSize = 13.sp)
                }
                Text("No trades yet", color = c.grey, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Price" to "—", "24h" to "—", "Holders" to "—").forEach { (k, v) -> Column(modifier = Modifier.weight(1f).background(c.surface, RoundedCornerShape(12.dp)).border(1.dp, c.border, RoundedCornerShape(12.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(k.uppercase(), color = c.grey, fontSize = 11.sp, fontWeight = FontWeight.Bold); Text(v, color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold) } } }
            Spacer(Modifier.height(18.dp))
            // Chart area: clean, one line, no fake candles.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(c.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, c.border, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Chart", color = c.grey, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)); Spacer(Modifier.height(60.dp)); Text("No chart yet", color = c.grey, fontSize = 15.sp) }
            }
            Spacer(Modifier.height(6.dp))
            Text("Chart by TradingView", color = c.grey, fontSize = 11.sp)
            Spacer(Modifier.height(12.dp))
            var tab by remember { mutableStateOf("Trades") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Trades", "Chat", "Holders").forEach { name ->
                    val picked = tab == name
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                if (picked) Color(0xFF111111) else c.surface,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable(role = Role.Tab, onClickLabel = name) { tab = name }
                            .padding(horizontal = 8.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            name,
                            color = if (picked) Color.White else c.grey,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            when (tab) {
                "Trades" -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("Time", color = c.grey, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("Type", color = c.grey, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("Amount", color = c.grey, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("Price", color = c.grey, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = c.border)
                    Spacer(Modifier.height(28.dp))
                    Text("No trades yet.", color = c.grey, fontSize = 15.sp)
                }
                "Chat" -> Text("No messages yet", color = c.grey, fontSize = 15.sp)
                else -> Text("No holders yet", color = c.grey, fontSize = 15.sp)
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .border(1.dp, c.border)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = c.surface2,
                    disabledContentColor = c.grey
                )
            ) { Text("Buy", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = c.surface2,
                    disabledContentColor = c.grey
                )
            ) { Text("Sell", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
