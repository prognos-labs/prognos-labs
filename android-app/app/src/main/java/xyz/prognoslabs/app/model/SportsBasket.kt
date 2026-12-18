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

/**
 * Tapping the picked outcome again takes it off the slip.
 * Tapping another outcome of the same event replaces the
 * pick; a new event adds one, up to the slip limit.
 */
fun basketToggle(current: List<BasketPick>, pick: BasketPick): BasketAddResult {
    val existing = basketPickForEvent(current, pick.eventId)
    return if (existing != null && existing.tokenId == pick.tokenId) {
        BasketAddResult(basketRemove(current, pick.eventId), BasketAddOutcome.REMOVED)
    } else {
        basketAdd(current, pick)
    }
}

/** Why one pick cannot be quoted for placement. */
enum class BasketQuoteBlock { QUOTE_FAILED, BELOW_MINIMUM }

/**
 * Index of the first pick whose quote blocks placement, or -1
 * when every quote is clear. Any block aborts the whole slip:
 * no pick is placed.
 */
fun basketFirstQuoteBlockIndex(blocks: List<BasketQuoteBlock?>): Int =
    blocks.indexOfFirst { it != null }

/**
 * How many picks place before the sequence stops. Placement
 * stops at the first failure; later picks are not attempted.
 */
fun basketPlacedBeforeStop(outcomes: List<Boolean>): Int {
    val firstFailure = outcomes.indexOfFirst { !it }
    return if (firstFailure < 0) outcomes.size else firstFailure
}

/** Picks still on the slip after a stopped sequence. */
fun basketRemainingAfterStop(
    picks: List<BasketPick>,
    outcomes: List<Boolean>
): List<BasketPick> = picks.drop(basketPlacedBeforeStop(outcomes))

/**
 * The amount each pick must reach: the highest exact quote
 * minimum across the picks, and never under the 3 USDT floor.
 */
fun basketSlipMinimumUsdt(pickMinimumsUsdt: List<Double>): Double =
    maxOf(BASKET_MIN_AMOUNT_USDT, pickMinimumsUsdt.maxOrNull() ?: BASKET_MIN_AMOUNT_USDT)

private fun basketFormatUsdt(amount: Double): String =
    String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')

/**
 * Slip amount check against the exact per-pick quote
 * minimums: the one amount for each pick must clear the
 * highest minimum on the slip, and the slip total must fit
 * the balance when it is known.
 */
fun basketSlipAmountError(
    amountText: String,
    pickMinimumsUsdt: List<Double>,
    balanceUsdt: Double?
): String? {
    if (pickMinimumsUsdt.isEmpty()) return "Add a pick to your slip first."
    val amount = amountText.trim().toDoubleOrNull()
    if (amount == null || !amount.isFinite() || amount <= 0.0) {
        return "Enter an amount for each pick."
    }
    val required = basketSlipMinimumUsdt(pickMinimumsUsdt)
    if (amount < required - 1e-9) {
        return "Each pick needs at least " + basketFormatUsdt(required) + " USDT."
    }
    val total = amount * pickMinimumsUsdt.size
    if (balanceUsdt != null && balanceUsdt.isFinite() && total > balanceUsdt) {
        return "Your slip total is more than your balance."
    }
    return null
}

/**
 * What one pick wins if it wins: the shares the stake buys
 * at the pick price, paid out at 1 USDT a share. Null while
 * the amount or the price is missing.
 */
fun basketPickWinUsdt(amountEach: Double?, price: Double?): Double? {
    val stake = amountEach ?: return null
    val p = price ?: return null
    if (stake <= 0.0 || !stake.isFinite() || !sportsValidPrice(p)) return null
    return stake / p
}

/**
 * What the slip wins if every pick wins: the sum of the
 * separate wins. Null while any pick has no price, so the
 * slip never shows a part total as the whole.
 */
fun basketTotalWinningUsdt(amountEach: Double?, picks: List<BasketPick>): Double? {
    if (picks.isEmpty()) return null
    var total = 0.0
    for (pick in picks) {
        total += basketPickWinUsdt(amountEach, pick.price) ?: return null
    }
    return total
}
