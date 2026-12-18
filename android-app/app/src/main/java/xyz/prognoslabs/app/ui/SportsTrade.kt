package xyz.prognoslabs.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import xyz.prognoslabs.app.data.TradingLock
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.fmtMultiplier
import xyz.prognoslabs.app.data.sanitizeAmountInput
import xyz.prognoslabs.app.model.BASKET_MAX_PICKS
import xyz.prognoslabs.app.model.BASKET_MIN_AMOUNT_USDT
import xyz.prognoslabs.app.model.BasketAddOutcome
import xyz.prognoslabs.app.model.BasketPick
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.basketAmountError
import xyz.prognoslabs.app.model.basketPickForEvent
import xyz.prognoslabs.app.model.basketTotal
import xyz.prognoslabs.app.model.sportsTradeable

/**
 * Sports event detail (v1.1.58). The list rows are the sports
 * v2 rows: the team on the left and one multiplier button on
 * the right. Tapping a multiplier adds that outcome to the
 * basket (one pick per event). The basket panel places every
 * pick as its own trade after the biometric gate. Voice never
 * trades sports.
 */
@Composable
fun SportsDetail(
    vm: AppViewModel,
    event: SportsEvent,
    markets: List<SportsMarket>,
    loading: Boolean,
    onBack: () -> Unit
) {
    val c = appColors()
    val basket by vm.sportsBasket.collectAsState()
    var basketNotice by remember(event.id) { mutableStateOf<String?>(null) }
    val nowSec = System.currentTimeMillis() / 1000
    val eventPick = basketPickForEvent(basket, event.id)
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = ScreenPad).padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Back", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = c.ink,
                modifier = Modifier.heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Back to sports") { onBack() }
                    .padding(vertical = 12.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .padding(horizontal = ScreenPad),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    event.teamsLine, fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold, color = c.ink
                )
                if (event.title.isNotBlank() && event.title != event.teamsLine) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(event.title, fontSize = 14.sp, color = c.grey)
                }
            }
            when {
                loading -> item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) { CircularProgressIndicator(color = c.ink) }
                }
                markets.isEmpty() -> item {
                    Text("No markets yet.", fontSize = 15.sp, color = c.grey)
                }
                else -> items(markets, key = { it.id + it.heading }) { market ->
                    SportsMarketCard(
                        market = market,
                        selected = eventPick?.marketId == market.id,
                        selectedLabel = eventPick?.outcomeLabel,
                        nowSec = nowSec,
                        onPick = { row ->
                            val outcome = vm.addBasketPick(
                                BasketPick(
                                    eventId = event.id,
                                    eventLabel = event.teamsLine,
                                    marketId = market.id,
                                    marketHeading = market.heading,
                                    outcomeLabel = row.label,
                                    tokenId = row.tokenId.orEmpty(),
                                    price = row.price,
                                    marketClosed = market.closed,
                                    marketEndSec = market.endSec
                                )
                            )
                            basketNotice = if (outcome == BasketAddOutcome.FULL) {
                                "Your basket is full. Remove a pick to add another."
                            } else {
                                null
                            }
                        }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
        SportsBasketPanel(vm = vm, notice = basketNotice)
    }
}

/**
 * The basket panel: the picks, one amount for each pick, and
 * the stake total. Every pick is placed as a separate trade,
 * so there are no combined odds and no combined payout here.
 */
@Composable
fun SportsBasketPanel(vm: AppViewModel, notice: String? = null) {
    val c = appColors()
    val basket by vm.sportsBasket.collectAsState()
    val balance by vm.balance.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val tradeBusy by vm.tradeBusy.collectAsState()
    val tradeMessage by vm.tradeMessage.collectAsState()
    val tradeIsError by vm.tradeMessageIsError.collectAsState()
    val defaultAmount by vm.defaultTradeAmount.collectAsState()
    var amount by remember(defaultAmount) {
        mutableStateOf(
            if ((defaultAmount.toDoubleOrNull() ?: 0.0) < BASKET_MIN_AMOUNT_USDT) {
                "3"
            } else {
                defaultAmount
            }
        )
    }
    if (basket.isEmpty() && tradeMessage == null && notice == null) return
    Column(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = ScreenPad).padding(vertical = 12.dp)
    ) {
        if (basket.isNotEmpty()) {
            Text(
                "Basket", fontSize = 16.sp,
                fontWeight = FontWeight.Bold, color = c.ink
            )
            Spacer(modifier = Modifier.height(4.dp))
            basket.forEach { pick ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            pick.outcomeLabel, fontSize = 15.sp, color = c.ink,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            pick.eventLabel, fontSize = 12.sp, color = c.grey,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        fmtMultiplier(pick.price) ?: "No price yet.",
                        fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                        color = c.ink
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Remove", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = c.ask,
                        modifier = Modifier.heightIn(min = 48.dp)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Remove " + pick.outcomeLabel
                            ) { vm.removeBasketPick(pick.eventId) }
                            .padding(vertical = 12.dp, horizontal = 4.dp)
                    )
                }
            }
            if (basket.size >= BASKET_MAX_PICKS) {
                Text("Basket full (10 picks).", fontSize = 13.sp, color = c.grey)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = sanitizeAmountInput(it) },
                label = { Text("Amount each (USDT)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            val amountError = basketAmountError(amount, basket.size, balance)
            if (amount.isNotBlank() && amountError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(amountError, fontSize = 13.sp, color = c.ask)
            }
            val total = basketTotal(amount.toDoubleOrNull(), basket.size)
            if (total != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Total " + String.format(Locale.US, "%.2f", total) +
                        " USDT for " + basket.size +
                        if (basket.size == 1) " trade." else " trades.",
                    fontSize = 14.sp, color = c.grey
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val ready = tradingState is TradingState.Ready
            Button(
                onClick = { vm.requestBasketOrders(amount) },
                enabled = ready && !tradeBusy && amountError == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.primary,
                    contentColor = c.onPrimary,
                    disabledContainerColor = c.surface2,
                    disabledContentColor = c.grey
                )
            ) {
                Text(
                    when {
                        tradeBusy -> "Placing trades."
                        !ready -> "Link wallet to trade"
                        basket.size == 1 -> "Place 1 trade"
                        else -> "Place " + basket.size + " trades"
                    },
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (notice != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(notice, fontSize = 14.sp, color = c.ask)
        }
        if (tradeMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                tradeMessage!!, fontSize = 14.sp,
                color = if (tradeIsError) c.ask else c.bid
            )
        }
    }
}

/**
 * One sports market as v2 list rows on a white card: the team
 * on the left, one multiplier button on the right. No cents,
 * no outcome numbers, no payout line.
 */
@Composable
fun SportsMarketCard(
    market: SportsMarket,
    selected: Boolean = false,
    selectedLabel: String? = null,
    nowSec: Long = System.currentTimeMillis() / 1000,
    onPick: (SportsPriceRow) -> Unit = {}
) {
    val c = appColors()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (market.heading.isNotBlank()) {
                Text(
                    market.heading, fontSize = 15.sp,
                    fontWeight = FontWeight.Bold, color = c.ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
            }
            market.rows.forEach { row ->
                val tradeable = TradingLock.sportsTradingOpen &&
                    sportsTradeable(market, row, nowSec)
                val isPicked = selected && selectedLabel == row.label
                val multiplier = fmtMultiplier(row.price)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        row.label, fontSize = 15.sp, color = c.ink,
                        modifier = Modifier.weight(1f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = { onPick(row) },
                        enabled = tradeable,
                        modifier = Modifier.width(112.dp).heightIn(min = 48.dp)
                            .semantics { contentDescription = "Pick " + row.label },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPicked) c.primary else c.surface2,
                            contentColor = if (isPicked) c.onPrimary else c.ink,
                            disabledContainerColor = c.surface2,
                            disabledContentColor = c.grey
                        )
                    ) {
                        Text(
                            multiplier ?: "No price yet",
                            fontSize = if (multiplier != null) 17.sp else 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (market.closed) {
                Spacer(modifier = Modifier.height(6.dp))
                Text("Market closed.", fontSize = 13.sp, color = c.grey)
            }
        }
    }
}
