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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// v1.1.61: compact Tokens screen. One status line, no empty
// chart, no dash rows, grey Buy and Sell pinned above the nav.
@Composable
fun TokensScreen() {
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
            Text("Tokens", color = c.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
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
                Text("Not open yet", color = c.grey, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(28.dp))
            Text("Earn", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            listOf("Trade", "Invite", "Post").forEach { task ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(task, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Soon", color = c.grey, fontSize = 14.sp)
                }
                HorizontalDivider(color = c.border)
            }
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
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = c.surface2,
                    disabledContentColor = c.grey
                )
            ) { Text("Buy", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.weight(1f).height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = c.surface2,
                    disabledContentColor = c.grey
                )
            ) { Text("Sell", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
