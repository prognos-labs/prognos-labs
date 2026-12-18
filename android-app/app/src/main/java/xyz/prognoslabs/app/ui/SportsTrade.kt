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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.TradingLock
import xyz.prognoslabs.app.data.TradingState
import kotlinx.coroutines.delay
import xyz.prognoslabs.app.data.fmtCents
import xyz.prognoslabs.app.data.fmtUsdWhole
import xyz.prognoslabs.app.data.fmtMultiplier
import xyz.prognoslabs.app.data.orderAmountErrorForBalance
import xyz.prognoslabs.app.data.sanitizeAmountInput
import xyz.prognoslabs.app.model.OrderBookOutcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.sportsBookFresh
import xyz.prognoslabs.app.model.sportsPayout
import xyz.prognoslabs.app.model.sportsLiveBookUsable
import xyz.prognoslabs.app.model.sportsTradeable

private data class SportsPick(val market: SportsMarket, val row: SportsPriceRow)

/**
 * Sports event detail with live trading (v1.1.56). Picking an
 * outcome only fills the panel. The order is placed when the
 * user taps the confirm button and passes the biometric gate.
 * Voice never trades sports.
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
    val balance by vm.balance.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val tradeBusy by vm.tradeBusy.collectAsState()
    val tradeMessage by vm.tradeMessage.collectAsState()
    val tradeIsError by vm.tradeMessageIsError.collectAsState()
    val defaultAmount by vm.defaultTradeAmount.collectAsState()
    val sportsBook by vm.sportsBook.collectAsState()
    val sportsBooks by vm.sportsBooks.collectAsState()
    val feeQuote by vm.feeQuote.collectAsState()
    var pick by remember(event.id) { mutableStateOf<SportsPick?>(null) }
    var amount by remember(defaultAmount) { mutableStateOf(defaultAmount) }
    val nowSec = System.currentTimeMillis() / 1000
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
                        selected = pick?.market?.id == market.id,
                        selectedLabel = pick?.row?.label,
                        nowSec = nowSec,
                        onPick = { row ->
                            pick = SportsPick(market, row)
                            row.tokenId?.let { vm.loadSportsBook(it) }
                        }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = ScreenPad).padding(vertical = 12.dp)
        ) {
            val chosen = pick
            if (chosen == null) {
                Text(
                    "Pick an outcome to trade.",
                    fontSize = 15.sp, color = c.grey
                )
            } else {
                val amountError = orderAmountErrorForBalance(amount, balance, price = chosen.row.price)
                val tokenId = chosen.row.tokenId.orEmpty()
            LaunchedEffect(chosen.market.id) { vm.loadSportsBooks(chosen.market.rows.mapNotNull { it.tokenId }) }
                LaunchedEffect(tokenId, amount) {
                    if (amountError == null && tokenId.isNotBlank()) {
                        delay(400)
                        vm.loadFeeQuote(chosen.market.id, tokenId, amount)
                    }
                }
                val bookReady = (sportsBook as? SportsBookState.Ready)
                    ?.takeIf { it.tokenId == tokenId }
                val bookFresh = bookReady != null &&
                    sportsBookFresh(bookReady.fetchedAtMs, System.currentTimeMillis())
                val livePrice = bookReady?.bestAsk ?: chosen.row.price
                val payout = sportsPayout(amount.toDoubleOrNull(), livePrice)
                val quoteReady = (feeQuote as? FeeQuoteState.Ready)
                    ?.takeIf { it.tokenId == tokenId && it.amount == amount }
                Text(
                    "Buy " + chosen.row.label,
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.ink
                )
                Spacer(modifier = Modifier.height(4.dp))
                val priceText = listOfNotNull(
                    fmtMultiplier(livePrice), fmtCents(livePrice)
                ).joinToString(" \u00b7 ")
                if (priceText.isNotEmpty()) {
                    Text(priceText, fontSize = 14.sp, color = c.grey)
                }
                if (payout != null) {
                    Text(
                        "Pays about " + String.format(Locale.US, "%.2f", payout) +
                            " USDT if it wins.",
                        fontSize = 14.sp, color = c.grey
                    )
                }
                when {
                    quoteReady != null -> {
                        val quote = quoteReady.quote
                        Text(
                            "Fee " + fmtUsdWhole(quote.fee) + " USDT",
                            fontSize = 14.sp, color = c.grey
                        )
                        Text(
                            "You get " + quote.shares + " shares",
                            fontSize = 14.sp, color = c.grey
                        )
                        Text(
                            "Pays " + fmtUsdWhole(quote.shares) + " USDT if it wins.",
                            fontSize = 14.sp, color = c.grey
                        )
                        if (!quote.fillable) {
                            Text(
                                "Only " + quote.fillableShares +
                                    " shares can fill now. Tap refresh price.",
                                fontSize = 13.sp, color = c.ask
                            )
                        }
                    }
                    feeQuote is FeeQuoteState.Error -> Text(
                        "Fee quote unavailable. Tap refresh price.",
                        fontSize = 13.sp, color = c.ask
                    )
                    else -> Text(
                        "Getting your fee quote.",
                        fontSize = 13.sp, color = c.grey
                    )
                }
                if (!bookFresh) {
                    Text(
                        "Live price needs a refresh before you can trade.",
                        fontSize = 13.sp, color = c.grey
                    )
                }
                TextAction(text = "Refresh price", onClick = {
                    vm.loadSportsBook(tokenId)
                    if (amountError == null) {
                        vm.loadFeeQuote(chosen.market.id, tokenId, amount)
                    }
                })
                Spacer(modifier = Modifier.height(10.dp))
                val liveBookUsable = bookReady?.let { sportsLiveBookUsable(it.bestBid, it.bestAsk) } == true
            OrderBookTable(
                outcomes = chosen.market.rows.map { row ->
                    val state = row.tokenId?.let { sportsBooks[it] }
                    OrderBookOutcome(
                        label = row.label,
                        book = (state as? SportsBookState.Ready)?.book,
                        loading = state == null || state is SportsBookState.Loading,
                        error = state is SportsBookState.Unavailable
                    )
                },
                initialOutcomeIndex = chosen.market.rows.indexOf(chosen.row).coerceAtLeast(0)
            )
                if (bookReady != null && liveBookUsable == false) { Text("No price yet.", fontSize = 13.sp, color = c.grey) }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = sanitizeAmountInput(it) },
                    label = { Text("Amount (USDT)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                if (amount.isNotBlank() && amountError != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(amountError, fontSize = 13.sp, color = c.ask)
                }
                Spacer(modifier = Modifier.height(10.dp))
                val ready = tradingState is TradingState.Ready
                val quoteUsable = quoteReady != null && quoteReady.quote.fillable &&
                    ((quoteReady.quote.maxPrice.toDoubleOrNull() ?: 0.0) <= 0.0 ||
                        (bookReady?.bestAsk ?: Double.MAX_VALUE) <=
                        (quoteReady.quote.maxPrice.toDoubleOrNull() ?: 0.0))

                val tradeable = TradingLock.sportsTradingOpen && liveBookUsable &&
                    sportsTradeable(chosen.market, chosen.row, nowSec) &&
                    bookFresh && quoteUsable
                Button(
                    onClick = {
                        vm.requestTappedOrder(
                            marketId = chosen.market.id,
                            tokenId = chosen.row.tokenId.orEmpty(),
                            side = TradeSide.UP,
                            amount = amount,
                            sendMarketId = true
                        )
                    },
                    enabled = ready && tradeable && !tradeBusy && amountError == null,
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
                            tradeBusy -> "Placing order."
                            !tradeable -> if (quoteReady != null && !quoteReady.quote.fillable) {
                                "Not enough shares to fill"
                            } else if (!bookFresh || quoteReady == null) {
                                "Refresh price to trade"
                            } else {
                                "Trading is closed for this outcome."
                            }
                            !ready -> "Link wallet to trade"
                            else -> "Buy " + chosen.row.label + " for " + amount + " USDT"
                        },
                        fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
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
}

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
                OutlinedButton(
                    onClick = { onPick(row) },
                    enabled = tradeable,
                    modifier = Modifier.fillMaxWidth()
                        .padding(vertical = 4.dp).heightIn(min = 56.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        if (isPicked) 2.dp else 1.dp,
                        if (isPicked) c.primary else c.border
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = c.ink,
                        disabledContentColor = c.grey
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            row.label, fontSize = 15.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            val multiplier = fmtMultiplier(row.price)
                            if (multiplier != null) {
                                Text(
                                    multiplier, fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                fmtCents(row.price)?.let { cents ->
                                    Text(cents, fontSize = 12.sp, color = c.grey)
                                }
                            } else {
                                Text("No price yet", fontSize = 14.sp, color = c.grey)
                            }
                        }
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
