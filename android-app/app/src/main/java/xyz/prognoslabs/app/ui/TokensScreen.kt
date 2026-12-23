package xyz.prognoslabs.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// v1.1.60: Tokens tab matching the live web page. Hidden name,
// no price, no trades, one disabled Buy and Sell bar.
@Composable
fun TokensScreen() {
    val c = appColors()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Tokens", color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(Color(0xFF1E3A00), CircleShape)
                    .border(1.dp, c.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("?", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("NEW", color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("NEW / USDC", color = c.grey, fontSize = 14.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("-", color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("No trades yet", color = c.grey, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, c.border, RoundedCornerShape(12.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TokenStat("PRICE")
            TokenStat("MARKET CAP")
            TokenStat("VOLUME 24H")
        }
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .border(1.dp, c.border, RoundedCornerShape(12.dp))
                .background(c.surface, RoundedCornerShape(12.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NEW / USDC", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(24.dp))
                Text("No trades yet.", color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Price and chart appear here once trading starts.",
                    color = c.grey,
                    fontSize = 14.sp
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Trade", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Trading is not open yet.", color = c.grey, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))
        Text("Earn", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        listOf("Trade", "Invite", "Post").forEach { task ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(task, color = c.ink, fontSize = 16.sp)
                Text("-", color = c.grey, fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = Color(0xFF0E7A5F),
                    disabledContentColor = Color.White
                )
            ) { Text("Buy", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = Color(0xFFE5485A),
                    disabledContentColor = Color.White
                )
            ) { Text("Sell", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TokenStat(label: String) {
    val c = appColors()
    Column {
        Text(label, color = c.grey, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("-", color = c.ink, fontSize = 16.sp)
    }
}
