package xyz.prognoslabs.app.model

import java.util.Locale
import kotlin.math.round
import java.math.BigDecimal
val BASKET_MIN_USDT: BigDecimal = BigDecimal("3")
const val BASKET_SLIP_QUOTE_MAX_AGE_MS: Long = 15000L
fun formatUsdtAmount(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()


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
fun basketTotal(amount: Double, count: Int): Double? =
    if (amount > 0.0 && count > 0) amount else null

/**
 * One amount applies to each pick, and every pick trades at
 * 3 USDT or more. The balance check uses the basket total,
 * because each separate trade draws on the same balance.
 */
fun basketAmountError(amountText: String, count: Int, balance: Double?): String? {
    if (count <= 0) return "Add a pick to your basket first."
    val cents = stakeTotalCents(amountText) ?: return "Enter an amount."
    val floorCents = (BASKET_MIN_USDT.toDouble() * 100.0).toLong() * count
    if (cents < floorCents) return "Min total " + formatUsdtAmount(floorCents / 100.0) + " USDT"
    val amount = cents / 100.0
    if (balance != null && amount > balance + 0.0000001) {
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
fun basketSlipAmountError(amountText: String, minimums: List<Double>, balance: Double?): String? {
    if (minimums.isEmpty()) return "Add a pick to your slip first."
    val cents = stakeTotalCents(amountText) ?: return "Enter an amount."
    val minTotalCents = basketMinimumTotalCents(minimums)
    if (cents < minTotalCents) return "Min total " + formatUsdtAmount(minTotalCents / 100.0) + " USDT"
    val amount = cents / 100.0
    if (balance != null && amount > balance + 0.0000001) return "Your slip total is more than your balance."
    return null
}

/** How long a slip fee quote stays fresh for the win figures. */
const val SLIP_QUOTE_FRESH_MS = 15_000L

/** True while a slip fee quote is younger than 15 seconds. */
fun basketSlipQuoteFresh(fetchedAtMs: Long, nowMs: Long): Boolean =
    fetchedAtMs > 0L && nowMs - fetchedAtMs < BASKET_SLIP_QUOTE_MAX_AGE_MS

/**
 * What the slip wins if every pick wins: the sum of the
 * separate wins. Null while any pick has no fresh, fully
 * fillable quote, so the slip shows a dash, not a part
 * total.
 */
fun basketTotalWinningUsdt(wins: List<Double?>): Double? {
    if (wins.isEmpty() || wins.any { it == null }) return null
    return wins.sumOf { it ?: 0.0 }
}
/**
 * True when a fee quote fills the whole stake: the server
 * says the fill is full (or, on older replies, the fillable
 * shares cover the quoted shares), the shares are real, and
 * the cost is a real charge no higher than the stake.
 */
fun basketSlipQuoteFillable(
    fullyFillable: Boolean?,
    fillableShares: Double?,
    shares: Double?,
    cost: Double?,
    amount: Double
): Boolean {
    if (fullyFillable != true) return false
    val got = shares ?: return false
    if (got <= amount) return false
    val paid = cost ?: return false
    return kotlin.math.abs(paid - amount) <= 0.01 + 0.0000001
}

/**
 * The multiplier a quote really pays: shares per USDT of
 * cost, after the fee. Null without a real quote.
 */
fun basketEffectiveMultiplier(shares: Double?, cost: Double?): Double? {
    val filled = shares ?: return null
    val paid = cost ?: return null
    if (!filled.isFinite() || !paid.isFinite() || filled <= 0.0 || paid <= 0.0) return null
    return filled / paid
}

/** The slip heading: the pick count in plain words. */
fun basketSlipTitle(count: Int): String = when {
    count <= 0 -> "Slip"
    count == 1 -> "Slip · 1 pick"
    else -> "Slip · " + count + " picks"
}

/** The entered stake as whole cents, or null when it is not a plain amount to cents. */
fun stakeTotalCents(amountText: String): Long? {
    val text = amountText.trim()
    if (text.isEmpty()) return null
    val value = try { java.math.BigDecimal(text) } catch (e: NumberFormatException) { return null }
    if (value.signum() <= 0) return null
    return try {
        value.setScale(2, java.math.RoundingMode.UNNECESSARY).movePointRight(2).longValueExact()
    } catch (e: ArithmeticException) { null }
}

/** Splits a total in cents equally; remainder cents go to the first picks. */
fun splitStakeCents(totalCents: Long, count: Int): List<Long> {
    if (count <= 0 || totalCents <= 0L) return emptyList()
    val base = totalCents / count
    val remainder = (totalCents % count).toInt()
    return List(count) { index -> base + if (index < remainder) 1L else 0L }
}

/** The per-pick splits of an entered total, summing exactly to the total. */
fun basketSplitAmounts(amountText: String, count: Int): List<Double> {
    val cents = stakeTotalCents(amountText) ?: return emptyList()
    return splitStakeCents(cents, count).map { it / 100.0 }
}

/** The split for one pick index, or null when the total or index is unusable. */
fun basketSplitAmount(amountText: String, count: Int, index: Int): Double? =
    basketSplitAmounts(amountText, count).getOrNull(index)

/**
 * The smallest total, in cents, whose equal split gives every pick at
 * least its exact minimum: the largest minimum, to cents, times the
 * pick count.
 */
fun basketMinimumTotalCents(minimums: List<Double>): Long {
    if (minimums.isEmpty()) return 0L
    val requiredCents = minimums.maxOf { minimum ->
        kotlin.math.ceil(minimum * 100.0 - 0.0000001).toLong()
    }
    return requiredCents * minimums.size
}

/** The smallest total stake that covers every pick minimum. */
fun basketMinimumTotalUsdt(minimums: List<Double>): Double = basketMinimumTotalCents(minimums) / 100.0

/** The place button words: the trade count and the entered total. */
fun basketPlaceLabel(count: Int, total: Double?): String {
    val amount = total?.let { formatUsdtAmount(it) } ?: "0"
    return if (count == 1) "Place 1 trade " + amount + " USDT" else "Place " + count + " trades " + amount + " USDT"
}

/**
 * True only when every pick holds a fresh full-fill Win and the stake
 * passes, so the place button can be used.
 */
fun basketSlipPlaceReady(wins: List<Double?>, amountError: String?): Boolean =
    amountError == null && wins.isNotEmpty() && wins.all { it != null }

/**
 * What the slip costs in total from fresh quotes: the sum
 * of the separate costs. Null while any pick has no fresh,
 * fully fillable quote.
 */
fun basketSlipTotalCost(costs: List<Double?>): Double? {
    if (costs.isEmpty()) return null
    var total = 0.0
    for (cost in costs) {
        val value = cost ?: return null
        if (!value.isFinite() || value <= 0.0) return null
        total += value
    }
    return total
}

/** True when the balance cannot cover what the slip needs. */
fun basketSlipNeedsDeposit(balance: Double?, needed: Double?): Boolean {
    if (balance == null || needed == null) return false
    if (!balance.isFinite() || !needed.isFinite() || needed <= 0.0) return false
    return balance + 1e-9 < needed
}

/**
 * True while any pick reads Unavailable: its market cannot
 * trade, or its fresh quote cannot fill in full. The Place
 * button stays off while this holds.
 */
fun basketSlipAnyUnavailable(
    tradeable: List<Boolean>,
    freshUnfillable: List<Boolean>
): Boolean {
    if (tradeable.size != freshUnfillable.size) return true
    return tradeable.indices.any { !tradeable[it] || freshUnfillable[it] }
}

fun formatUsdtAmount(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
fun basketSlipWinUsdt(shares: Double?, fillable: Boolean, fresh: Boolean): Double? = if (fillable && fresh && shares != null && shares > 0.0) round(shares * 100.0) / 100.0 else null
