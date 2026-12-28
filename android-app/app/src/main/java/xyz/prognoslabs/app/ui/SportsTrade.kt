package xyz.prognoslabs.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay
import xyz.prognoslabs.app.data.TradingLock
import xyz.prognoslabs.app.data.TradingState
import xyz.prognoslabs.app.data.fmtMultiplier
import xyz.prognoslabs.app.data.fmtUsdWhole
import xyz.prognoslabs.app.data.formatUsdtAmount
import xyz.prognoslabs.app.data.minimumTradeAmount
import xyz.prognoslabs.app.data.sanitizeAmountInput
import xyz.prognoslabs.app.data.tradeAmountMeetsMinimum
import xyz.prognoslabs.app.model.BASKET_MAX_PICKS
import xyz.prognoslabs.app.model.BASKET_MIN_AMOUNT_USDT
import xyz.prognoslabs.app.model.BasketAddOutcome
import xyz.prognoslabs.app.model.BasketPick
import xyz.prognoslabs.app.model.OrderBookOutcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.basketPickForEvent
import xyz.prognoslabs.app.model.basketSlipAmountError
import xyz.prognoslabs.app.model.basketSlipQuoteFresh
import xyz.prognoslabs.app.model.basketEffectiveMultiplier
import xyz.prognoslabs.app.model.basketPickTradeable
import xyz.prognoslabs.app.model.basketSlipAnyUnavailable
import xyz.prognoslabs.app.model.basketSlipNeedsDeposit
import xyz.prognoslabs.app.model.basketSlipTitle
import xyz.prognoslabs.app.model.basketSlipTotalCost
import xyz.prognoslabs.app.model.basketSlipWinUsdt
import xyz.prognoslabs.app.model.basketTotal
import xyz.prognoslabs.app.model.basketTotalWinningUsdt
import xyz.prognoslabs.app.model.sportsLiveBookUsable
import xyz.prognoslabs.app.model.sportsDetailEmptyText
import xyz.prognoslabs.app.model.sportsOpenMarkets
import xyz.prognoslabs.app.model.sportsTradeable
import xyz.prognoslabs.app.model.basketMinimumTotalUsdt
import xyz.prognoslabs.app.model.basketPlaceLabel
import xyz.prognoslabs.app.model.basketSlipPlaceReady
import xyz.prognoslabs.app.model.basketSplitAmounts

/**
 * Sports event detail (v1.1.58). The list rows are the sports
 * v2 rows: the team on the left and one multiplier button on
 * the right. Tapping a row or its multiplier adds that
 * outcome to the slip (one pick per event) and opens the
 * market in the slip sheet; tapping the picked row again
 * takes it off. The slip sheet places every pick as its own
 * trade after the biometric gate. Voice never trades sports.
 */
@Composable
fun SportsDetail(
    vm: AppViewModel,
    event: SportsEvent,
    markets: List<SportsMarket>,
    loading: Boolean,
    marketsError: Boolean = false,
    onBack: () -> Unit
) {
    val c = appColors()
    val basket by vm.sportsBasket.collectAsState()
    var basketNotice by remember(event.id) { mutableStateOf<String?>(null) }
    val nowSec = System.currentTimeMillis() / 1000
    val eventPick = basketPickForEvent(basket, event.id)
    Column(modifier = Modifier.fillMaxWidth()) {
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
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPad),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                val detailTeams = (event.teamsUi ?: emptyList()).take(2)
                if (detailTeams.size >= 2) {
                    detailTeams.forEachIndexed { index, team ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TeamLogo(
                                url = team.logo,
                                initials = team.name.split(" ").filter { it.isNotBlank() }
                                    .take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "?" },
                                first = index == 0, sizeDp = 40
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                team.name, fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold, color = c.ink,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (index == 0) {
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.weight(1f).height(1.dp).background(c.border))
                                Text("VS", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.grey2, maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp))
                                Box(modifier = Modifier.weight(1f).height(1.dp).background(c.border))
                            }
                        }
                    }
                } else {
                    Text(
                        event.teamsLine, fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold, color = c.ink
                    )
                }
                if (event.title.isNotBlank() && event.title != event.teamsLine) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(event.title, fontSize = 14.sp, color = c.grey)
                }
            }
            when {
                loading && markets.isEmpty() -> Column {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) { CircularProgressIndicator(color = c.ink) }
                }
                sportsOpenMarkets(markets, nowSec).isEmpty() -> Column {
                    // v1.1.77: never a near blank page. Plain
                    // words, the match name above, and Try
                    // again reads the markets again in the app.
                    Text(
                        if (marketsError) {
                            "Markets could not be loaded. Check your connection and try again."
                        } else {
                            sportsDetailEmptyText(markets)
                        },
                        fontSize = 15.sp, color = c.grey
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Prices can appear as the match goes on.",
                        fontSize = 13.sp, color = c.grey
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { vm.retrySportsEvent() },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.primary,
                            contentColor = c.onPrimary
                        )
                    ) {
                        Text(
                            if (loading) "Loading..." else "Try again",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            "Back to sports",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                else -> sportsOpenMarkets(markets, nowSec).forEach { market ->
                    SportsMarketCard(
                        market = market,
                        selected = eventPick?.marketId == market.id,
                        selectedLabel = eventPick?.outcomeLabel,
                        nowSec = nowSec,
                        onPick = { row ->
                            val outcome = vm.toggleBasketPick(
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
                                "Your slip is full. Remove a pick to add another."
                            } else {
                                null
                            }
                            row.tokenId?.let { vm.loadSportsBook(it) }
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        SportsBasketPanel(
            vm = vm,
            notice = basketNotice,
            activeMarket = markets.firstOrNull { it.id == basket.lastOrNull()?.marketId }
        )
    }
}

/**
 * The slip sheet: a black panel with the picks, what each
 * pick wins, the total winning, and the order book and fee
 * for the latest pick. A win only counts from a fee quote
 * under 15 seconds old that fills in full; a thin pick
 * reads Unavailable, and a loading, stale or wallet-less
 * pick reads a dash. Quotes read themselves again when they age out. The
 * button is Deposit while the balance is short, and the
 * wallet setup while no wallet is linked.
 * Every pick is placed as a separate trade, so there are
 * no combined odds here.
 */
@Composable
fun SportsBasketPanel(
    vm: AppViewModel,
    notice: String? = null,
    activeMarket: SportsMarket? = null
) {
    val c = appColors()
    val basket by vm.sportsBasket.collectAsState()
    val balance by vm.balance.collectAsState()
    val tradingState by vm.tradingState.collectAsState()
    val tradeBusy by vm.tradeBusy.collectAsState()
    val tradeMessage by vm.tradeMessage.collectAsState()
    val tradeIsError by vm.tradeMessageIsError.collectAsState()
    val defaultAmount by vm.defaultTradeAmount.collectAsState()
    val sportsBook by vm.sportsBook.collectAsState()
    val sportsBooks by vm.sportsBooks.collectAsState()
    val feeQuote by vm.feeQuote.collectAsState()
    val slipQuotes by vm.sportsSlipQuotes.collectAsState()
    var amount by remember(defaultAmount) {
        mutableStateOf(
            if ((defaultAmount.toDoubleOrNull() ?: 0.0) < BASKET_MIN_AMOUNT_USDT) {
                "3"
            } else {
                defaultAmount
            }
        )
    }
    var expanded by remember { mutableStateOf(true) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (basket.isEmpty() && tradeMessage == null && notice == null) return

    val slipInk = c.ink // B3 exact white sheet
    val slipGrey = c.grey
    val slipError = c.ask
    val slipOk = c.bid
    val activePick = basket.lastOrNull()
    val pickMinimums = basket.map { minimumTradeAmount(it.price) }
    val amountError = basketSlipAmountError(amount, pickMinimums, balance)
    val amountValue = amount.toDoubleOrNull()
    val splits = basketSplitAmounts(amount, basket.size)
    val splitTexts = splits.map { String.format(java.util.Locale.US, "%.2f", it) }
    val activeSplitText = splitTexts.lastOrNull() ?: amount
    val activeSplitValue = splits.lastOrNull()
    val quotes = basket.mapIndexed { index, pick ->
        slipQuotes[pick.tokenId]?.takeIf { it.amount == splitTexts.getOrNull(index) }
    }
    val tradeable = basket.map { basketPickTradeable(it, nowMs / 1000) }
    val wins = quotes.mapIndexed { index, quote ->
        if (!tradeable[index]) {
            null
        } else {
            basketSlipWinUsdt(
                quote?.shares,
                quote?.fillable == true,
                quote != null && basketSlipQuoteFresh(quote.fetchedAtMs, nowMs)
            )
        }
    }
    val staleQuoteAt = quotes.filterNotNull()
        .filter { !basketSlipQuoteFresh(it.fetchedAtMs, nowMs) }
        .minOfOrNull { it.fetchedAtMs }

    LaunchedEffect(expanded, basket.isNotEmpty()) {
        if (!expanded || basket.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(activeMarket?.id) {
        activeMarket?.let { market ->
            vm.loadSportsBooks(market.rows.mapNotNull { it.tokenId })
        }
    }
    LaunchedEffect(activePick?.tokenId) {
        activePick?.tokenId?.takeIf { it.isNotBlank() }?.let { vm.loadSportsBook(it) }
    }
    LaunchedEffect(activePick?.tokenId, amount, amountError) {
        val pick = activePick
        if (pick != null && pick.tokenId.isNotBlank() && amountError == null) {
            delay(400)
            vm.loadFeeQuote(pick.marketId, pick.tokenId, activeSplitText)
        }
    }
    LaunchedEffect(basket.map { it.tokenId }, amount, amountError) {
        if (basket.isNotEmpty() && amountError == null) {
            delay(400)
            vm.loadSlipQuotes(amount)
        }
    }
    LaunchedEffect(staleQuoteAt, amount, amountError) {
        if (staleQuoteAt != null && amountError == null && basket.isNotEmpty()) {
            vm.loadSlipQuotes(amount)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(12.dp))
            .border(1.dp, c.border, RoundedCornerShape(12.dp))
            .padding(bottom = 12.dp)
    ) {
        // D3 black title band on slip.
        Row(
            modifier = Modifier.fillMaxWidth().background(c.headerBg, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .padding(horizontal = ScreenPad, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("CHECK, THEN TAP PLACE", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, color = c.headerGrey)
                Text(basketSlipTitle(basket.size), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            }
            if (basket.isNotEmpty()) {
                TextAction(text = "Clear", color = Color.White, onClick = { vm.clearBasket() })
            }
            TextAction(text = if (expanded) "Hide" else "Show", color = Color.White, onClick = { expanded = !expanded })
        }
        Column(modifier = Modifier.padding(horizontal = ScreenPad)) {
        if (expanded && basket.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            basket.forEachIndexed { index, pick ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            pick.outcomeLabel, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = slipInk,
                            maxLines = 2
                        )
                        val pickMinimum = minimumTradeAmount(pick.price)
                        if (splits.getOrNull(index)?.let { it < pickMinimum } == true) {
                            Text(
                                "Min total " + formatUsdtAmount(basketMinimumTotalUsdt(pickMinimums)) + " USDT",
                                fontSize = 12.sp, color = slipGrey
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val quote = quotes[index]
                        val win = wins[index]
                        val multiplier = if (win != null) {
                            basketEffectiveMultiplier(quote?.shares, quote?.cost ?: splits.getOrNull(index))
                        } else {
                            null
                        }
                        Text(
                            multiplier?.let {
                                "×" + String.format(Locale.US, "%.2f", it)
                            } ?: "-",
                            fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                            color = slipInk
                        )
                        Text(
                            when {
                                !tradeable[index] -> "Unavailable"
                                win != null -> "Win per pick " +
                                    String.format(Locale.US, "%.2f", win) + " USDT"
                                quote != null && !quote.fillable &&
                                    basketSlipQuoteFresh(quote.fetchedAtMs, nowMs) ->
                                    "Unavailable"
                                else -> "Win per pick -"
                            },
                            fontSize = 12.sp, color = slipGrey
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Remove", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = slipError,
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
                Text("Slip full (10 picks).", fontSize = 13.sp, color = slipGrey)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = sanitizeAmountInput(it) },
                label = { Text("Stake") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = slipInk,
                    unfocusedTextColor = slipInk,
                    focusedLabelColor = slipGrey,
                    unfocusedLabelColor = slipGrey,
                    focusedBorderColor = slipInk,
                    unfocusedBorderColor = slipGrey,
                    cursorColor = slipInk
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (amount.isNotBlank() && amountError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(amountError, fontSize = 13.sp, color = slipError)
            }
            val total = basketTotal(amountValue ?: 0.0, basket.size)
            val totalWinning = basketTotalWinningUsdt(wins)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (totalWinning != null) {
                        "Total winning " +
                            String.format(Locale.US, "%.2f", totalWinning) + " USDT"
                    } else {
                        "Total winning -"
                    },
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = slipInk,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            val ready = tradingState is TradingState.Ready
            val freshCosts = quotes.map { quote ->
                quote?.takeIf {
                    it.fillable && basketSlipQuoteFresh(it.fetchedAtMs, nowMs)
                }?.cost
            }
            val needed = basketSlipTotalCost(freshCosts) ?: total
            val needsDeposit = ready && basketSlipNeedsDeposit(balance, needed)
            val anyUnavailable = basketSlipAnyUnavailable(
                tradeable,
                quotes.map { quote ->
                    quote != null && !quote.fillable &&
                        basketSlipQuoteFresh(quote.fetchedAtMs, nowMs)
                }
            )
            Button(
                onClick = {
                    when {
                        ready && !needsDeposit -> vm.requestBasketOrders(amount)
                        ready && needsDeposit -> vm.requestWalletConnect("deposit")
                        tradingState is TradingState.NotLinked || tradingState is TradingState.Linked ->
                            vm.requestWalletConnect("basket", amount)
                        // v1.1.77: unreachable retries in the
                        // app, past the throttle. Never the
                        // website home.
                        else -> vm.retryTrading()
                    }
                },
                enabled = !tradeBusy && when {
                    // Unreachable stays enabled so Try again
                    // can be tapped.
                    tradingState is TradingState.Unreachable -> true
                    !ready -> true
                    needsDeposit -> TradingLock.depositsOpen
                    else -> basketSlipPlaceReady(wins, amountError)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Lime,
                    contentColor = Color(0xFF141605),
                    disabledContainerColor = c.surface2,
                    disabledContentColor = slipGrey
                )
            ) {
                Text(
                    when {
                        tradeBusy -> "Placing trades."
                        tradingState is TradingState.NotLinked -> "Connect wallet"
                        tradingState is TradingState.Linked -> "Link wallet"
                        tradingState is TradingState.Unreachable ->
                            "Trading unavailable. Try again"
                        needsDeposit -> "Deposit"
                        else -> basketPlaceLabel(basket.size, total)
                    },
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text("Each pick is its own trade. Minimum 3 USDT per pick. Win shows when every pick can be placed. If one pick is unavailable, nothing is placed.", fontSize = 12.sp, color = slipGrey)
            if (activePick != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val bookReady = (sportsBook as? SportsBookState.Ready)
                    ?.takeIf { it.tokenId == activePick.tokenId }
                val quoteReady = (feeQuote as? FeeQuoteState.Ready)
                    ?.takeIf { it.tokenId == activePick.tokenId && it.amount == activeSplitText }
                val quoteError = (feeQuote as? FeeQuoteState.Error)
                    ?.takeIf { it.tokenId == activePick.tokenId && it.amount == activeSplitText }
                if (quoteReady != null) {
                    val quote = quoteReady.quote
                    Text(
                        "Fee " + fmtUsdWhole(quote.fee) + " USDT",
                        fontSize = 14.sp, color = slipGrey
                    )
                    val quotePrice = quote.price.toDoubleOrNull()
                    if (amountValue != null &&
                        !tradeAmountMeetsMinimum(activeSplitValue ?: 0.0, quotePrice)
                    ) {
                        Text(
                            "Min total " + formatUsdtAmount(basketMinimumTotalUsdt(pickMinimums)) + " USDT",
                            fontSize = 13.sp, color = slipError
                        )
                    }
                    if (!quote.fillable) {
                        Text(
                            "Only " + quote.fillableShares +
                                " shares can fill now. Tap refresh price.",
                            fontSize = 13.sp, color = slipError
                        )
                    }
                } else if (quoteError != null) {
                    Text(
                        "Price unavailable. Tap refresh price.",
                        fontSize = 13.sp, color = slipError
                    )
                }
                TextAction(text = "Refresh price", color = slipGrey, center = false, onClick = {
                    vm.loadSportsBook(activePick.tokenId)
                    if (amountError == null) {
                        vm.loadFeeQuote(activePick.marketId, activePick.tokenId, activeSplitText)
                        vm.loadSlipQuotes(amount)
                    }
                })
                Spacer(modifier = Modifier.height(8.dp))
                if (activeMarket != null) {
                    OrderBookTable(
                        outcomes = activeMarket.rows.map { row ->
                            val state = row.tokenId?.let { sportsBooks[it] }
                            OrderBookOutcome(
                                label = row.label,
                                book = (state as? SportsBookState.Ready)?.book,
                                loading = state == null || state is SportsBookState.Loading,
                                error = state is SportsBookState.Unavailable
                            )
                        },
                        initialOutcomeIndex = activeMarket.rows
                            .indexOfFirst { it.tokenId == activePick.tokenId }
                            .coerceAtLeast(0)
                    )
                } else {
                    OrderBookTable(
                        outcomeLabel = activePick.outcomeLabel,
                        book = bookReady?.book,
                        loading = bookReady == null &&
                            sportsBook !is SportsBookState.Unavailable,
                        error = (sportsBook as? SportsBookState.Unavailable)
                            ?.tokenId == activePick.tokenId
                    )
                }
                val liveBookUsable = bookReady?.let {
                    sportsLiveBookUsable(it.bestBid, it.bestAsk)
                } == true
                if (bookReady != null && !liveBookUsable) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("No price yet.", fontSize = 13.sp, color = slipGrey)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
        if (notice != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(notice, fontSize = 14.sp, color = slipError)
        }
        if (tradeMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                tradeMessage!!, fontSize = 14.sp,
                color = if (tradeIsError) slipError else slipOk
            )
        }
        }
    }
}

/**
 * One sports market as v2 list rows on a white card: the team
 * on the left, one multiplier button on the right. No cents,
 * no outcome numbers, no payout line. The whole row is the
 * tap target: tapping it picks the outcome and opens the
 * market in the slip sheet. The picked row carries a black
 * outline and bold team text, and tapping it again takes
 * the pick off the slip.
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
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        border = BorderStroke(1.dp, c.border)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (market.heading.isNotBlank()) {
                Text(
                    market.heading, fontSize = 15.sp, lineHeight = 19.sp,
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
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .then(
                            if (isPicked) {
                                Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1A1A1A), RoundedCornerShape(12.dp))
                                    .border(1.dp, Color(0xFF1A1A1A), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            enabled = tradeable,
                            role = Role.Button,
                            onClickLabel = if (isPicked) {
                                "Remove " + row.label
                            } else {
                                "Pick " + row.label
                            }
                        ) { onPick(row) }
                        .semantics {
                            contentDescription = if (isPicked) {
                                "Remove " + row.label
                            } else {
                                "Pick " + row.label
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        row.label, fontSize = 15.sp, lineHeight = 19.sp,
                        fontWeight = if (isPicked) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (isPicked) Color.White else c.ink,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier.width(92.dp).heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isPicked) Color(0xFF2A2A2A) else c.surface2),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            multiplier ?: "No price yet",
                            fontSize = if (multiplier != null) 16.sp else 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = when {
                                isPicked -> Color.White
                                tradeable -> c.ink
                                else -> c.grey
                            },
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (market.closed) {
                Spacer(modifier = Modifier.height(6.dp))
                Text("Closed", fontSize = 13.sp, color = c.grey)
            }
        }
    }
}
