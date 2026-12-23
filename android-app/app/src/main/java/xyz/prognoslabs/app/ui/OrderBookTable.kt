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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import xyz.prognoslabs.app.data.fmtPct
import xyz.prognoslabs.app.model.BookEntry
import xyz.prognoslabs.app.model.BookResponse
import xyz.prognoslabs.app.model.OrderBookOutcome
import xyz.prognoslabs.app.model.OrderBookSide
import xyz.prognoslabs.app.model.OrderBookState
import xyz.prognoslabs.app.model.orderBookBestAsk
import xyz.prognoslabs.app.model.orderBookBestBid
import xyz.prognoslabs.app.model.orderBookDepthFraction
import xyz.prognoslabs.app.model.orderBookLevels
import xyz.prognoslabs.app.model.orderBookSpread
import xyz.prognoslabs.app.model.orderBookState


private val CardBg = Color(0xFF111827)
private val Line = Color(0xFF263244)
private val Ink = Color(0xFFF4F7FA)
val Muted = Color(0xFF9AA7B4)
private val Accent = Color(0xFFB7F04A)
val Bg = Color(0xFF0B1018)
private val Up = Color(0xFF3DDC84)
private val Down = Color(0xFFFF6B6B)

@Composable
fun OrderBookTable(
    outcomeLabel: String,
    book: BookResponse?,
    loading: Boolean = false,
    error: Boolean = false
) {
    OrderBookTable(listOf(OrderBookOutcome(outcomeLabel, book, loading, error)))
}

@Composable
fun OrderBookTable(outcomes: List<OrderBookOutcome>, initialOutcomeIndex: Int = 0) {
    if (outcomes.isEmpty()) return
    var outcomeIndex by remember(outcomes.map { it.label }) {
        mutableStateOf(initialOutcomeIndex.coerceIn(0, outcomes.lastIndex))
    }
    var side by remember { mutableStateOf(OrderBookSide.Spread) }
    val outcome = outcomes[outcomeIndex.coerceIn(0, outcomes.lastIndex)]
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        border = BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Order book", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                outcomes.forEachIndexed { index, item ->
                    BookToggleChip(
                        label = item.label,
                        selected = index == outcomeIndex,
                        description = "Show ${item.label} order book",
                        modifier = Modifier.weight(1f)
                    ) { outcomeIndex = index }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(OrderBookSide.Asks, OrderBookSide.Spread, OrderBookSide.Bids).forEach { item ->
                    BookToggleChip(
                        label = item.name,
                        selected = side == item,
                        description = "Show ${outcome.label} ${item.name.lowercase()}",
                        modifier = Modifier.weight(1f)
                    ) { side = item }
                }
            }
            Spacer(Modifier.height(12.dp))
            OrderBookBody(outcome, side)
        }
    }
}

@Composable
private fun BookToggleChip(
    label: String,
    selected: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Accent else Line)
            .clickable { onClick() }
            .semantics {
                contentDescription = description
                this.selected = selected
            }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Bg else Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun OrderBookBody(outcome: OrderBookOutcome, side: OrderBookSide) {
    when (orderBookState(outcome.book, outcome.loading, outcome.error)) {
        is OrderBookState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), color = Accent, strokeWidth = 2.dp)
            Text("  Loading order book", color = Muted, fontSize = 13.sp)
        }
        is OrderBookState.Error -> Text("Order book unavailable.", color = Muted, fontSize = 13.sp)
        is OrderBookState.Empty -> Text("No orders yet.", color = Muted, fontSize = 13.sp)
        is OrderBookState.Ready -> {
            val asks = orderBookLevels(outcome.book, OrderBookSide.Asks)
            val bids = orderBookLevels(outcome.book, OrderBookSide.Bids)
            when (side) {
                OrderBookSide.Asks -> LevelRows("Ask", asks)
                OrderBookSide.Bids -> LevelRows("Bid", bids)
                OrderBookSide.Spread -> {
                    LevelRows("Ask", asks)
                    SpreadRow(outcome)
                    LevelRows("Bid", bids)
                }
            }
        }
    }
}

@Composable
private fun LevelRows(kind: String, levels: List<BookEntry>) {
    if (levels.isEmpty()) {
        Text("No ${kind.lowercase()}s yet.", color = Muted, fontSize = 13.sp)
        return
    }
    levels.forEach { level ->
        val fraction = orderBookDepthFraction(level, levels)
        Box(
            Modifier.fillMaxWidth()
                .heightIn(min = 36.dp)
                .semantics {
                    contentDescription = "$kind ${fmtPct(level.price?.toDoubleOrNull() ?: 0.0)}, size ${(level.size?.toDoubleOrNull() ?: 0.0).toLong()}"
                }
        ) {
            Box(
                Modifier.fillMaxWidth(fraction)
                    .height(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (kind == "Ask") Down.copy(alpha = 0.16f) else Up.copy(alpha = 0.16f))
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(fmtPct(level.price?.toDoubleOrNull() ?: 0.0), color = if (kind == "Ask") Down else Up, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text((level.size?.toDoubleOrNull() ?: 0.0).toLong().toString(), color = Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SpreadRow(outcome: OrderBookOutcome) {
    val spread = orderBookSpread(outcome.book)
    val ask = orderBookBestAsk(outcome.book)
    val bid = orderBookBestBid(outcome.book)
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 44.dp)
            .semantics {
                contentDescription = if (spread != null && ask != null && bid != null)
                    "Spread ${fmtPct(spread)}, best ask ${fmtPct(ask)}, best bid ${fmtPct(bid)}"
                else "No spread yet"
            }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Spread", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            if (spread != null) fmtPct(spread) else "No spread yet.",
            color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold
        )
    }
}

val Panel = Color(0xFF161910)
val PanelBorder = Color(0xFF2C3122)
