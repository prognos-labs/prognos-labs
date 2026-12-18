package xyz.prognoslabs.app.model

import java.util.Locale

/**
 * v1.1.58 sports basket: the user collects picks from several
 * events and places them as separate trades. There are no
 * combined odds and no combined payout: every pick is its own
 * order at its own price, and the basket total is only the sum
 * of the stakes.
 */
const val BASKET_MAX_PICKS = 10
const val BASKET_MIN_AMOUNT_USDT = 3.0

data class BasketPick(
    val eventId: String,
    val eventLabel: String,
    val marketId: String,
    val marketHeading: String,
    val outcomeLabel: String,
    val tokenId: String,
    val price: Double?,
    val marketClosed: Boolean = false,
    val marketEndSec: Long = 0
)

enum class BasketAddOutcome { ADDED, REPLACED, REMOVED, FULL }

data class BasketAddResult(
    val picks: List<BasketPick>,
    val outcome: BasketAddOutcome
)

/**
 * Adds one pick. The basket holds at most one pick per event:
 * picking another outcome in the same event replaces that
 * event's pick in place. A full basket is returned unchanged.
 */
fun basketAdd(current: List<BasketPick>, pick: BasketPick): BasketAddResult {
    val existing = current.indexOfFirst { it.eventId == pick.eventId }
    if (existing >= 0) {
        return BasketAddResult(
            current.toMutableList().also { it[existing] = pick },
            BasketAddOutcome.REPLACED
        )
    }
    if (current.size >= BASKET_MAX_PICKS) {
        return BasketAddResult(current, BasketAddOutcome.FULL)
    }
    return BasketAddResult(current + pick, BasketAddOutcome.ADDED)
}

fun basketRemove(current: List<BasketPick>, eventId: String): List<BasketPick> =
    current.filterNot { it.eventId == eventId }

fun basketPickForEvent(current: List<BasketPick>, eventId: String): BasketPick? =
    current.firstOrNull { it.eventId == eventId }

/** The basket total is the sum of the separate stakes only. */
fun basketTotal(amountEach: Double?, pickCount: Int): Double? {
    if (amountEach == null || amountEach <= 0.0 || pickCount <= 0) return null
    return amountEach * pickCount
}

/**
 * One amount applies to each pick, and every pick trades at
 * 3 USDT or more. The balance check uses the basket total,
 * because each separate trade draws on the same balance.
 */
fun basketAmountError(amountText: String, pickCount: Int, balance: Double?): String? {
    if (pickCount <= 0) return "Add a pick to your basket first."
    val amount = amountText.trim().toDoubleOrNull()
    if (amount == null || amount <= 0.0) return "Enter an amount for each pick."
    if (amount < BASKET_MIN_AMOUNT_USDT) return "Each pick needs at least 3 USDT."
    val total = basketTotal(amount, pickCount)
    if (balance != null && total != null && total > balance + 1e-9) {
        return "Your basket total is more than your balance."
    }
    return null
}

/** A basket pick can trade only with a real, usable price. */
fun basketPickTradeable(pick: BasketPick, nowSec: Long): Boolean =
    pick.tokenId.isNotBlank() &&
        sportsValidPrice(pick.price) &&
        !pick.marketClosed &&
        (pick.marketEndSec <= 0 || nowSec < pick.marketEndSec)
