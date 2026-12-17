package xyz.prognoslabs.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.data.fmtPct
import xyz.prognoslabs.app.model.BookResponse
import xyz.prognoslabs.app.model.OrderBookSide
import xyz.prognoslabs.app.model.OrderBookState
import xyz.prognoslabs.app.model.orderBookBestAsk
import xyz.prognoslabs.app.model.orderBookBestBid
import xyz.prognoslabs.app.model.orderBookLevels
import xyz.prognoslabs.app.model.orderBookSpread
import xyz.prognoslabs.app.model.orderBookState

/**
 * v1.1.57: order book for ONE selected outcome (crypto and sports share it).
 * Toggle Asks / Spread / Bids, depth 10, explicit loading/empty/error states.
 */
@Composable
fun OrderBookTable(
    book: BookResponse?,
    outcomeLabel: String,
    loading: Boolean = false,
    error: Boolean = false
) {
    val c = appColors()
    var side by remember(outcomeLabel) { mutableStateOf(OrderBookSide.Asks) }
    val state = orderBookState(book, loading, error)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, c.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(outcomeLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Text("Price / Size", fontSize = 11.sp, fontFamily = PrognosMonoFamily, color = c.grey)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in OrderBookSide.entries) {
                    val selected = side == option
                    Box(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (selected) c.ink else c.border)
                            .clickable { side = option }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) c.surface else c.grey
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            when (state) {
                OrderBookState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = c.ink, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Loading order book", fontSize = 13.sp, color = c.grey)
                }
                OrderBookState.Error -> Text("Order book unavailable.", fontSize = 13.sp, color = c.grey)
                OrderBookState.Empty -> Text("No orders yet.", fontSize = 13.sp, color = c.grey)
                is OrderBookState.Ready -> {
                    if (side == OrderBookSide.Spread) {
                        val ask = orderBookBestAsk(state.book)
                        val bid = orderBookBestBid(state.book)
                        val spread = orderBookSpread(state.book)
                        if (ask == null || bid == null || spread == null) {
                            Text("No spread yet.", fontSize = 13.sp, color = c.grey)
                        } else {
                            BookRow("Best ask", fmtPct(ask), c.ask)
                            BookRow("Best bid", fmtPct(bid), c.bid)
                            BookRow("Spread", fmtPct(spread), c.grey)
                        }
                    } else {
                        val levels = orderBookLevels(state.book, side, depth = 10)
                        if (levels.isEmpty()) {
                            Text(if (side == OrderBookSide.Asks) "No asks yet." else "No bids yet.", fontSize = 13.sp, color = c.grey)
                        } else {
                            for (level in levels) {
                                BookRow(
                                    level.price?.toDoubleOrNull()?.let { fmtPct(it) } ?: "-",
                                    level.size ?: "-",
                                    if (side == OrderBookSide.Asks) c.ask else c.bid
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookRow(left: String, right: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(left, fontSize = 13.sp, fontFamily = PrognosMonoFamily, color = color)
        Text(right, fontSize = 13.sp, fontFamily = PrognosMonoFamily, color = color)
    }
}
