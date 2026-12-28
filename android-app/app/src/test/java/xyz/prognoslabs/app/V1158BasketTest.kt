package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.minimumTradeAmount
import xyz.prognoslabs.app.data.FeeQuote
import xyz.prognoslabs.app.data.buildFeeQuoteBody
import xyz.prognoslabs.app.data.feeQuoteFromJson
import com.google.gson.JsonParser
import xyz.prognoslabs.app.model.BASKET_MAX_PICKS
import xyz.prognoslabs.app.model.BASKET_MIN_AMOUNT_USDT
import xyz.prognoslabs.app.model.BasketAddOutcome
import xyz.prognoslabs.app.model.BasketPick
import xyz.prognoslabs.app.model.BasketQuoteBlock
import xyz.prognoslabs.app.model.basketAdd
import xyz.prognoslabs.app.model.basketAmountError
import xyz.prognoslabs.app.model.basketFirstQuoteBlockIndex
import xyz.prognoslabs.app.model.basketPickForEvent
import xyz.prognoslabs.app.model.basketPickTradeable
import xyz.prognoslabs.app.model.basketPlacedBeforeStop
import xyz.prognoslabs.app.model.basketRemainingAfterStop
import xyz.prognoslabs.app.model.basketRemove
import xyz.prognoslabs.app.model.basketSlipAmountError
import xyz.prognoslabs.app.model.basketSlipQuoteFresh
import xyz.prognoslabs.app.model.basketEffectiveMultiplier
import xyz.prognoslabs.app.model.basketSlipAnyUnavailable
import xyz.prognoslabs.app.model.basketSlipNeedsDeposit
import xyz.prognoslabs.app.model.basketSlipQuoteFillable
import xyz.prognoslabs.app.model.basketSlipTitle
import xyz.prognoslabs.app.model.basketSlipTotalCost
import xyz.prognoslabs.app.model.basketSlipMinimumUsdt
import xyz.prognoslabs.app.model.basketSlipWinUsdt
import xyz.prognoslabs.app.model.basketToggle
import xyz.prognoslabs.app.model.basketTotal
import xyz.prognoslabs.app.model.basketTotalWinningUsdt

/** v1.1.62 gate: sports v2 list rows and the sports basket. */
class V1158BasketTest {
    private fun pick(event: String, outcome: String = "Team " + event) = BasketPick(
        eventId = event,
        eventLabel = "A vs B " + event,
        marketId = "m-" + event,
        marketHeading = "Winner",
        outcomeLabel = outcome,
        tokenId = "t-" + event,
        price = 0.5
    )

    @Test fun versionIs1159() {
        assertEquals(90, BuildConfig.VERSION_CODE)
        assertEquals("1.1.80", BuildConfig.VERSION_NAME)
    }

    @Test fun basketHoldsManyPicks() {
        var picks = emptyList<BasketPick>()
        for (i in 1..3) {
            val result = basketAdd(picks, pick("e" + i))
            assertEquals(BasketAddOutcome.ADDED, result.outcome)
            picks = result.picks
        }
        assertEquals(3, picks.size)
    }

    @Test fun basketHoldsOnePickPerEvent() {
        val first = basketAdd(emptyList(), pick("e1", "Alpha"))
        val replaced = basketAdd(first.picks, pick("e1", "Beta"))
        assertEquals(BasketAddOutcome.REPLACED, replaced.outcome)
        assertEquals(1, replaced.picks.size)
        assertEquals("Beta", replaced.picks[0].outcomeLabel)
        assertEquals("Beta", basketPickForEvent(replaced.picks, "e1")?.outcomeLabel)
    }

    @Test fun basketStopsAtTenPicks() {
        var picks = emptyList<BasketPick>()
        for (i in 1..BASKET_MAX_PICKS) {
            picks = basketAdd(picks, pick("e" + i)).picks
        }
        assertEquals(10, picks.size)
        val full = basketAdd(picks, pick("e11"))
        assertEquals(BasketAddOutcome.FULL, full.outcome)
        assertEquals(10, full.picks.size)
        // Replacing a pick in a full basket still works.
        val replaced = basketAdd(full.picks, pick("e1", "New"))
        assertEquals(BasketAddOutcome.REPLACED, replaced.outcome)
        assertEquals(10, replaced.picks.size)
    }

    @Test fun basketRemoveByEvent() {
        val picks = listOf(pick("e1"), pick("e2"))
        assertEquals(listOf("e2"), basketRemove(picks, "e1").map { it.eventId })
        assertEquals(picks, basketRemove(picks, "missing"))
    }

    @Test fun basketTotalIsStakesOnly() {
        assertEquals(5.0, basketTotal(5.0, 3)!!, 0.0001)
        assertEquals(3.0, basketTotal(3.0, 1)!!, 0.0001)
        assertEquals(10.0, basketTotal(10.0, 3)!!, 0.0001)
        assertNull(basketTotal(5.0, 0))
        assertNull(basketTotal(0.0, 3))
    }

    @Test fun basketAmountRules() {
        assertEquals(3.0, BASKET_MIN_AMOUNT_USDT, 0.0001)
        assertEquals("Add a pick to your basket first.", basketAmountError("5", 0, 100.0))
        assertEquals("Enter an amount.", basketAmountError("", 2, 100.0))
        assertEquals("Enter an amount.", basketAmountError("abc", 2, 100.0))
        assertEquals("Min total 6 USDT", basketAmountError("2.99", 2, 100.0))
        assertEquals(
            "Your basket total is more than your balance.",
            basketAmountError("10", 3, 9.99)
        )
        assertNull(basketAmountError("3", 1, 100.0))
        assertNull(basketAmountError("10", 3, 30.0))
        assertNull(basketAmountError("10", 3, null))
    }

    @Test fun basketPickTradeableNeedsRealPrice() {
        val now = 1_700_000_000L
        assertTrue(basketPickTradeable(pick("e1"), now))
        assertFalse(basketPickTradeable(pick("e1").copy(price = null), now))
        assertFalse(basketPickTradeable(pick("e1").copy(price = 0.0), now))
        assertFalse(basketPickTradeable(pick("e1").copy(price = 1.0), now))
        assertFalse(basketPickTradeable(pick("e1").copy(tokenId = ""), now))
        assertFalse(basketPickTradeable(pick("e1").copy(marketClosed = true), now))
        assertFalse(basketPickTradeable(pick("e1").copy(marketEndSec = now - 1), now))
        assertTrue(basketPickTradeable(pick("e1").copy(marketEndSec = now + 60), now))
    }

    @Test fun basketToggleAddsThenRemoves() {
        val added = basketToggle(emptyList(), pick("e1"))
        assertEquals(BasketAddOutcome.ADDED, added.outcome)
        assertEquals(1, added.picks.size)
        // Tapping the picked outcome again takes it off the slip.
        val removed = basketToggle(added.picks, pick("e1"))
        assertEquals(BasketAddOutcome.REMOVED, removed.outcome)
        assertTrue(removed.picks.isEmpty())
        // A different outcome on the same event replaces the pick.
        val replaced = basketToggle(
            added.picks,
            pick("e1", "Beta").copy(tokenId = "t-beta")
        )
        assertEquals(BasketAddOutcome.REPLACED, replaced.outcome)
        assertEquals("Beta", replaced.picks[0].outcomeLabel)
    }

    @Test fun slipMinimumFollowsTheHighestPick() {
        assertEquals(3.0, basketSlipMinimumUsdt(emptyList()), 0.0001)
        assertEquals(5.94, basketSlipMinimumUsdt(listOf(3.0, 5.94)), 0.0001)
        // The exact minimum comes from the quote price: a pick at
        // 0.99 needs 5.94 USDT even though the floor is 3 USDT.
        assertEquals(
            5.94,
            basketSlipMinimumUsdt(
                listOf(minimumTradeAmount(0.5), minimumTradeAmount(0.99))
            ),
            0.0001
        )
    }

    @Test fun slipAmountRules() {
        assertEquals(
            "Add a pick to your slip first.",
            basketSlipAmountError("5", emptyList(), 100.0)
        )
        assertEquals(
            "Enter an amount.",
            basketSlipAmountError("", listOf(3.0), 100.0)
        )
        assertEquals(
            "Min total 11.88 USDT",
            basketSlipAmountError("3", listOf(3.0, 5.94), 100.0)
        )
        assertNull(basketSlipAmountError("11.88", listOf(3.0, 5.94), 100.0))
        assertEquals(
            "Your slip total is more than your balance.",
            basketSlipAmountError("10", listOf(3.0, 3.0, 3.0), 9.99)
        )
        assertNull(basketSlipAmountError("10", listOf(3.0, 3.0, 3.0), null))
    }

    @Test fun basketWinFigures() {
        // A win is the shares from a fresh fee quote that fills
        // in full, paid out at 1 USDT a share.
        assertEquals(
            10.0,
            basketSlipWinUsdt(10.0, fillable = true, fresh = true)!!,
            0.0001
        )
        // A thin book wins nothing on the slip: Unavailable.
        assertNull(basketSlipWinUsdt(10.0, fillable = false, fresh = true))
        // A stale quote wins nothing either.
        assertNull(basketSlipWinUsdt(10.0, fillable = true, fresh = false))
        assertNull(basketSlipWinUsdt(null, fillable = true, fresh = true))
        assertNull(basketSlipWinUsdt(0.0, fillable = true, fresh = true))
        assertEquals(24.0, basketTotalWinningUsdt(listOf(8.0, 16.0))!!, 0.0001)
        assertNull(basketTotalWinningUsdt(emptyList()))
        // One unavailable pick turns the total into a dash.
        assertNull(basketTotalWinningUsdt(listOf(8.0, null)))
        // Wins round to whole cents so the total matches the rows.
        assertEquals(10.01, basketSlipWinUsdt(shares = 10.005, fillable = true, fresh = true)!!, 0.0001)
        assertEquals(11.0, basketSlipWinUsdt(shares = 10.999, fillable = true, fresh = true)!!, 0.0001)
        assertEquals(10.99, basketSlipWinUsdt(shares = 10.994, fillable = true, fresh = true)!!, 0.0001)
        assertEquals(10.29, basketSlipWinUsdt(shares = 10.29, fillable = true, fresh = true)!!, 0.0001)
        // A quote is fresh only under 15 seconds old.
        val now = 1_000_000L
        assertTrue(basketSlipQuoteFresh(now - 14_999, now))
        assertFalse(basketSlipQuoteFresh(now - 15_000, now))
        assertFalse(basketSlipQuoteFresh(now - 20_000, now))
        assertFalse(basketSlipQuoteFresh(0, now))
    }

    @Test fun quoteBlockAbortsEveryPick() {
        assertEquals(-1, basketFirstQuoteBlockIndex(emptyList()))
        assertEquals(-1, basketFirstQuoteBlockIndex(listOf(null, null)))
        assertEquals(
            1,
            basketFirstQuoteBlockIndex(
                listOf(null, BasketQuoteBlock.BELOW_MINIMUM, BasketQuoteBlock.QUOTE_FAILED)
            )
        )
        assertEquals(
            0,
            basketFirstQuoteBlockIndex(listOf(BasketQuoteBlock.QUOTE_FAILED, null))
        )
    }

    @Test fun placementStopsAtFirstFailure() {
        assertEquals(0, basketPlacedBeforeStop(emptyList()))
        assertEquals(2, basketPlacedBeforeStop(listOf(true, true)))
        assertEquals(2, basketPlacedBeforeStop(listOf(true, true, false, true)))
        assertEquals(0, basketPlacedBeforeStop(listOf(false, true)))
        val picks = listOf(pick("e1"), pick("e2"), pick("e3"))
        assertEquals(
            listOf("e2", "e3"),
            basketRemainingAfterStop(picks, listOf(true, false, true))
                .map { it.eventId }
        )
        assertTrue(
            basketRemainingAfterStop(picks, listOf(true, true, true)).isEmpty()
        )
        assertEquals(
            picks,
            basketRemainingAfterStop(picks, listOf(false, true, true))
        )
    }

    @Test fun slipQuoteFillableGates() {
        // The server's full-fill word wins over the share counts.
        assertTrue(basketSlipQuoteFillable(true, 24.0, 24.0, 10.0, 10.0))
        assertFalse(basketSlipQuoteFillable(false, 24.0, 24.0, 10.0, 10.0))
        // Older replies without the word fall back to the shares.
        assertFalse(basketSlipQuoteFillable(null, 24.0, 24.0, 10.0, 10.0))
        assertFalse(basketSlipQuoteFillable(null, 24.0, 20.0, 10.0, 10.0))
        // Cost gates: no more than the stake, and never zero.
        assertFalse(basketSlipQuoteFillable(true, 24.0, null, 10.5, 10.0))
        assertFalse(basketSlipQuoteFillable(true, 24.0, null, 0.0, 10.0))
        assertFalse(basketSlipQuoteFillable(true, 24.0, 24.0, 10.0, 0.0))
        assertFalse(basketSlipQuoteFillable(true, 24.0, 24.0, null, 10.0))
        // No shares, no fill.
        assertFalse(basketSlipQuoteFillable(true, 0.0, 10.0, 10.0, 10.0))
        assertFalse(basketSlipQuoteFillable(true, null, 10.0, 10.0, 10.0))
    }

    @Test fun effectiveMultiplierFromQuote() {
        assertEquals(2.4, basketEffectiveMultiplier(24.0, 10.0)!!, 0.0001)
        assertNull(basketEffectiveMultiplier(null, 10.0))
        assertNull(basketEffectiveMultiplier(24.0, null))
        assertNull(basketEffectiveMultiplier(24.0, 0.0))
        assertNull(basketEffectiveMultiplier(0.0, 10.0))
    }

    @Test fun slipTitleCostAndDeposit() {
        assertEquals("Slip", basketSlipTitle(0))
        assertEquals("Slip · 1 pick", basketSlipTitle(1))
        assertEquals("Slip · 3 picks", basketSlipTitle(3))
        assertEquals(15.0, basketSlipTotalCost(listOf(10.0, 5.0))!!, 0.0001)
        assertNull(basketSlipTotalCost(listOf(10.0, null)))
        assertNull(basketSlipTotalCost(emptyList()))
        assertNull(basketSlipTotalCost(listOf(0.0)))
        assertTrue(basketSlipNeedsDeposit(14.0, 15.0))
        assertFalse(basketSlipNeedsDeposit(15.0, 15.0))
        assertFalse(basketSlipNeedsDeposit(null, 15.0))
        assertFalse(basketSlipNeedsDeposit(14.0, null))
    }

    @Test fun closedPickIsNotTradeable() {
        val open = pick("e1")
        assertTrue(basketPickTradeable(open, 1_000))
        assertFalse(basketPickTradeable(open.copy(marketClosed = true), 1_000))
        assertFalse(basketPickTradeable(open.copy(marketEndSec = 900), 1_000))
    }

    @Test fun unavailablePickHoldsThePlaceButton() {
        assertFalse(basketSlipAnyUnavailable(listOf(true, true), listOf(false, false)))
        assertTrue(basketSlipAnyUnavailable(listOf(true, false), listOf(false, false)))
        assertTrue(basketSlipAnyUnavailable(listOf(true, true), listOf(false, true)))
        assertTrue(basketSlipAnyUnavailable(listOf(true), listOf(false, false)))
        assertFalse(basketSlipAnyUnavailable(emptyList(), emptyList()))
    }

    @Test fun feeQuoteAsksForFullBuy() {
        val body = buildFeeQuoteBody("0xabc", "sess", "tok", "10", "m1")
        assertEquals("BUY", body["side"])
        assertEquals("1", body["require_full"])
        assertEquals("m1", body["market_id"])
        assertFalse(buildFeeQuoteBody("0xabc", "sess", "tok", "10").containsKey("market_id"))
        // fully_fillable and cost gate the quote.
        val full = FeeQuote("0.10", "0.50", "20", "0.55", "5", cost = "10.00", fullyFillable = true)
        assertTrue(full.fillable)
        assertFalse(full.copy(fullyFillable = false).fillable)
        assertFalse(full.copy(cost = "0.00").fillable)
        assertFalse(full.copy(fullyFillable = null, fillableShares = "20").fillable)
        val parsed = feeQuoteFromJson(
            JsonParser.parseString(
                """{"ok":true,"fee":"0.10","price":"0.50","shares":"20","max_price":"0.55","fillable_shares":"5","fully_fillable":true,"cost":"10.00"}"""
            ).asJsonObject
        )!!
        assertEquals("10.00", parsed.cost)
        assertEquals(true, parsed.fullyFillable)
        assertTrue(parsed.fillable)
        val bare = feeQuoteFromJson(
            JsonParser.parseString(
                """{"ok":true,"fee":"0.10","price":"0.50","shares":"20","max_price":"0.55","fillable_shares":"20"}"""
            ).asJsonObject
        )!!
        assertEquals("", bare.cost)
        assertNull(bare.fullyFillable)
        assertFalse(bare.fillable)
    }

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("../" + path), File("../../" + path))
        val file = candidates.firstOrNull { it.exists() }
        assertTrue("missing source " + path, file != null)
        return file!!.readText()
    }

    @Test fun sportsV2ListCopyScan() {
        val sports = source("android-app/app/src/main/java/xyz/prognoslabs/app/ui/SportsTrade.kt")
        // v2 rows: one multiplier button, no cents, no payout
        // estimate line, no tap helper text. The slip sheet is
        // black with its order book and fee, and tapping a
        // picked multiplier toggles it off.
        assertTrue(sports.contains("SportsBasketPanel"))
        assertTrue(sports.contains("fmtMultiplier(row.price)"))
        assertTrue(sports.contains("No price yet."))
        assertTrue(sports.contains("toggleBasketPick"))
        assertTrue(sports.contains("D3 black title band"))
        assertTrue(sports.contains("Slip"))
        assertTrue(sports.contains("Clear"))
        assertTrue(sports.contains("Hide"))
        assertTrue(sports.contains("Show"))
        assertTrue(sports.contains("OrderBookTable("))
        assertTrue(sports.contains("Fee "))
        assertTrue(sports.contains("Refresh price"))
        assertTrue(sports.contains("basketSlipAmountError"))
        // Wins come from fresh fee quotes that fill in full;
        // a thin pick reads Unavailable and the total a dash.
        assertTrue(sports.contains("Win "))
        assertTrue(sports.contains("Unavailable"))
        assertTrue(sports.contains("Total winning"))
        assertTrue(sports.contains("Total winning -"))
        assertTrue(sports.contains("basketSlipWinUsdt"))
        assertTrue(sports.contains("basketTotalWinningUsdt"))
        assertTrue(sports.contains("loadSlipQuotes"))
        assertTrue(sports.contains("basketSlipTitle"))
        assertTrue(sports.contains("Min "))
        assertTrue(sports.contains("Min total"))
        assertTrue(sports.contains("Win per pick -"))
        assertTrue(sports.contains("basketSlipQuoteFresh"))
        assertTrue(sports.contains("basketEffectiveMultiplier"))
        assertTrue(sports.contains("basketPickTradeable"))
        assertTrue(sports.contains("basketSlipTotalCost"))
        assertTrue(sports.contains("basketSlipNeedsDeposit"))
        assertTrue(sports.contains("Deposit"))
        assertTrue(sports.contains("Link wallet"))
        // v1.1.77: basket unreachable retries in the app.
        // It never opens the website home.
        assertFalse(sports.contains("openTradingSite"))
        assertTrue(sports.contains("vm.retryTrading()"))
        assertTrue(sports.contains("staleQuoteAt"))
        assertTrue(sports.contains("basketSlipAnyUnavailable"))
        assertTrue(sports.contains("basketSlipPlaceReady"))
        assertTrue(sports.contains("Stake"))
        assertTrue(sports.contains("92.dp"))
        assertFalse(sports.contains("112.dp"))
        assertFalse(sports.contains("Slip ("))
        assertFalse(sports.contains("secondsLeft"))
        assertFalse(sports.contains("basketSlipQuoteSecondsLeft"))
        // Plain words only: no extra slip lines.
        assertFalse(sports.contains("Amount each"))
        assertFalse(sports.contains("Stake "))
        assertFalse(sports.contains("Buy "))
        assertFalse(sports.contains("You get"))
        assertFalse(sports.contains("Pays "))
        assertFalse(sports.contains("Getting your fee quote"))
        assertFalse(sports.contains("Live price"))
        assertFalse(sports.contains("pick.eventLabel"))
        assertFalse(sports.contains("~"))
        assertFalse(sports.contains("Gross"))
        assertFalse(sports.contains("fmtCents"))
        assertFalse(sports.contains("Pays about"))
        assertFalse(sports.contains("Pick an outcome to trade."))
        assertFalse(sports.contains("combinedOdds"))
    }

    @Test fun basketPlacementCopyScan() {
        val vm = source("android-app/app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        val basket = source("android-app/app/src/main/java/xyz/prognoslabs/app/model/SportsBasket.kt")
        assertTrue(vm.contains("fun requestBasketOrders"))
        assertTrue(vm.contains("PendingBiometricTrade.Basket"))
        assertTrue(vm.contains("placeBasketPick"))
        // Quote every pick first, abort all on a blocked quote,
        // stop at the first failure, exact minimum per pick.
        assertTrue(vm.contains("quoteBasketPick"))
        assertTrue(vm.contains("basketFirstQuoteBlockIndex"))
        assertTrue(vm.contains("basketPlacedBeforeStop"))
        assertTrue(vm.contains("tradeAmountMeetsMinimum"))
        assertTrue(vm.contains("fun toggleBasketPick"))
        assertTrue(vm.contains("basketSlipAmountError"))
        // Fresh fee quotes for every slip pick.
        assertTrue(vm.contains("fun loadSlipQuotes"))
        assertTrue(vm.contains("SlipQuote"))
        assertTrue(basket.contains("BASKET_MAX_PICKS = 10"))
        assertTrue(basket.contains("BASKET_MIN_AMOUNT_USDT = 3.0"))
        assertTrue(basket.contains("basketToggle"))
        assertTrue(basket.contains("BasketQuoteBlock"))
        assertTrue(basket.contains("basketSlipWinUsdt"))
        assertTrue(basket.contains("basketTotalWinningUsdt"))
        assertTrue(basket.contains("SLIP_QUOTE_FRESH_MS"))
        assertTrue(basket.contains("basketSlipQuoteFresh"))
        assertTrue(basket.contains("basketSlipQuoteFillable"))
        assertTrue(basket.contains("basketEffectiveMultiplier"))
        assertTrue(basket.contains("basketSlipTitle"))
        assertTrue(basket.contains("basketSlipTotalCost"))
        assertTrue(basket.contains("basketSlipNeedsDeposit"))
        assertTrue(basket.contains("basketSlipAnyUnavailable"))
        assertTrue(basket.contains("1 pick"))
        assertTrue(basket.contains("round(shares * 100.0)"))
        assertFalse(basket.contains("basketSlipQuoteSecondsLeft"))
        assertFalse(basket.contains("floor("))
        assertFalse(basket.contains("combinedOdds"))
        assertTrue(vm.contains("basketSlipQuoteFillable"))
        val tradingApi = source("android-app/app/src/main/java/xyz/prognoslabs/app/data/TradingApi.kt")
        assertTrue(tradingApi.contains("require_full"))
        assertTrue(tradingApi.contains("fully_fillable"))
        assertTrue(tradingApi.contains("fullyFillable"))
        assertFalse(basket.contains("combined odds are"))
    }
}
