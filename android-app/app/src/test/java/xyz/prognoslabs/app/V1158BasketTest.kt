package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.model.BASKET_MAX_PICKS
import xyz.prognoslabs.app.model.BASKET_MIN_AMOUNT_USDT
import xyz.prognoslabs.app.model.BasketAddOutcome
import xyz.prognoslabs.app.model.BasketPick
import xyz.prognoslabs.app.model.basketAdd
import xyz.prognoslabs.app.model.basketAmountError
import xyz.prognoslabs.app.model.basketPickForEvent
import xyz.prognoslabs.app.model.basketPickTradeable
import xyz.prognoslabs.app.model.basketRemove
import xyz.prognoslabs.app.model.basketTotal

/** v1.1.58 gate: sports v2 list rows and the sports basket. */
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

    @Test fun versionIs1158() {
        assertEquals(68, BuildConfig.VERSION_CODE)
        assertEquals("1.1.58", BuildConfig.VERSION_NAME)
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
        assertEquals(15.0, basketTotal(5.0, 3)!!, 0.0001)
        assertEquals(3.0, basketTotal(3.0, 1)!!, 0.0001)
        assertNull(basketTotal(null, 3))
        assertNull(basketTotal(5.0, 0))
        assertNull(basketTotal(0.0, 3))
    }

    @Test fun basketAmountRules() {
        assertEquals(3.0, BASKET_MIN_AMOUNT_USDT, 0.0001)
        assertEquals("Add a pick to your basket first.", basketAmountError("5", 0, 100.0))
        assertEquals("Enter an amount for each pick.", basketAmountError("", 2, 100.0))
        assertEquals("Enter an amount for each pick.", basketAmountError("abc", 2, 100.0))
        assertEquals("Each pick needs at least 3 USDT.", basketAmountError("2.99", 2, 100.0))
        assertEquals(
            "Your basket total is more than your balance.",
            basketAmountError("10", 3, 29.99)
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

    private fun source(path: String): String {
        val candidates = listOf(File(path), File("../" + path), File("../../" + path))
        val file = candidates.firstOrNull { it.exists() }
        assertTrue("missing source " + path, file != null)
        return file!!.readText()
    }

    @Test fun sportsV2ListCopyScan() {
        val sports = source("android-app/app/src/main/java/xyz/prognoslabs/app/ui/SportsTrade.kt")
        // v2 rows: one multiplier button, no cents, no payout line,
        // no tap helper text, and the basket panel is present.
        assertTrue(sports.contains("SportsBasketPanel"))
        assertTrue(sports.contains("fmtMultiplier(row.price)"))
        assertTrue(sports.contains("No price yet."))
        assertFalse(sports.contains("fmtCents"))
        assertFalse(sports.contains("Pays about"))
        assertFalse(sports.contains("Pays "))
        assertFalse(sports.contains("Pick an outcome to trade."))
        assertFalse(sports.contains("combinedOdds"))
    }

    @Test fun basketPlacementCopyScan() {
        val vm = source("android-app/app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        val basket = source("android-app/app/src/main/java/xyz/prognoslabs/app/model/SportsBasket.kt")
        assertTrue(vm.contains("fun requestBasketOrders"))
        assertTrue(vm.contains("PendingBiometricTrade.Basket"))
        assertTrue(vm.contains("placeBasketPick"))
        assertTrue(basket.contains("BASKET_MAX_PICKS = 10"))
        assertTrue(basket.contains("BASKET_MIN_AMOUNT_USDT = 3.0"))
        assertFalse(basket.contains("combinedOdds"))
        assertFalse(basket.contains("combined odds are"))
    }
}
