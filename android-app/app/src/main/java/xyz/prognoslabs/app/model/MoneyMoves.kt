package xyz.prognoslabs.app.model

import java.math.BigDecimal
import java.math.RoundingMode
import xyz.prognoslabs.app.data.TransferDirection

/** What a withdrawal may do next, from the two balances. */
sealed interface WithdrawGuard {
    /** The Vault covers the amount: the withdrawal may continue. */
    object Covered : WithdrawGuard

    /** The Vault is short but the total covers it: move this much first. */
    data class MoveToVault(val moveAmount: String) : WithdrawGuard

    /** Even the total is short: the most that can go out now. */
    data class OverTotal(val maxWithdraw: String) : WithdrawGuard

    /** Balances are not known: continue and let the server guard decide. */
    object Unknown : WithdrawGuard
}

private fun money(value: Double?): BigDecimal? =
    value?.let { try { BigDecimal.valueOf(it) } catch (e: NumberFormatException) { null } }

private fun parseMoney(text: String): BigDecimal? =
    try { BigDecimal(text.trim()) } catch (e: NumberFormatException) { null }

/** Formats a money value with up to 6 decimals, no trailing zeros. */
fun formatMoney6(value: BigDecimal): String =
    value.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/**
 * The move a short Vault needs: amount minus Vault, rounded up to 6
 * decimals so the move never falls a hair short.
 */
fun withdrawMoveAmount(amount: String, vault: Double?): String? {
    val want = parseMoney(amount) ?: return null
    val have = money(vault) ?: return null
    val short = want.subtract(have)
    if (short.signum() <= 0) return null
    return formatMoney6(short.setScale(6, RoundingMode.CEILING))
}

/**
 * Decides the withdraw step from the Vault and trading balances.
 * Withdrawals come from the Vault. One micro over the total counts
 * as short. Unknown balances continue to the server guard.
 */
fun withdrawGuard(amount: String, vault: Double?, trading: Double?): WithdrawGuard {
    val want = parseMoney(amount) ?: return WithdrawGuard.Unknown
    if (want.signum() <= 0) return WithdrawGuard.Unknown
    val vaultMoney = money(vault) ?: return WithdrawGuard.Unknown
    if (want.compareTo(vaultMoney) <= 0) return WithdrawGuard.Covered
    val tradingMoney = money(trading) ?: return WithdrawGuard.Unknown
    val total = vaultMoney.add(tradingMoney)
    if (want.compareTo(total) > 0) return WithdrawGuard.OverTotal(formatMoney6(total))
    val move = withdrawMoveAmount(amount, vault) ?: return WithdrawGuard.Unknown
    return WithdrawGuard.MoveToVault(move)
}

/** The plain balance line on the withdraw screen. */
fun withdrawBalanceLine(vault: Double?, trading: Double?): String {
    fun part(value: Double?): String =
        value?.let { "$" + String.format(java.util.Locale.US, "%.2f", it) } ?: "-"
    return "Vault " + part(vault) + " \u00b7 Trading " + part(trading)
}

/** The over-total words, with the most that can go out now. */
fun withdrawOverTotalText(maxWithdraw: String): String =
    "You can withdraw up to $" + maxWithdraw + " right now."

/** The move button words for a short Vault. */
fun withdrawMoveButtonText(moveAmount: String): String = "Move " + moveAmount + " USDT to Vault"

/**
 * A server refusal with action transfer_to_vault wins over the local
 * maths: its move_amount is the move to offer.
 */
fun serverMoveAmount(action: String, moveAmount: String): String? =
    if (action == "transfer_to_vault" && moveAmount.isNotBlank()) moveAmount else null

/** One move the user asked for, held under one idempotency key. */
data class MoveIntent(
    val direction: TransferDirection,
    val amount: String,
    val idempotencyKey: String,
    val walletAddress: String
)

/** What a move reply means for the held key. */
enum class MoveKeyOutcome { KeepKey, ClearKey, Done }

/**
 * A processing or unknown outcome keeps the same key, so a check or
 * retry cannot move the money twice. A settled refusal (400 or 409)
 * clears it. Success is done.
 */
fun moveKeyOutcome(httpStatus: Int?, processing: Boolean, ok: Boolean): MoveKeyOutcome = when {
    ok && !processing -> MoveKeyOutcome.Done
    processing -> MoveKeyOutcome.KeepKey
    httpStatus == 400 || httpStatus == 409 -> MoveKeyOutcome.ClearKey
    httpStatus == null -> MoveKeyOutcome.KeepKey
    httpStatus >= 500 -> MoveKeyOutcome.KeepKey
    else -> MoveKeyOutcome.ClearKey
}

/** The review rows for a move, from and to. */
fun moveReviewRows(direction: TransferDirection): Pair<String, String> = when (direction) {
    TransferDirection.ToVault -> "Trading" to "Vault"
    TransferDirection.ToTrading -> "Vault" to "Trading"
}

/** The direction switch words on the transfer screen. */
fun moveDirectionLabel(direction: TransferDirection): String = when (direction) {
    TransferDirection.ToVault -> "To Vault"
    TransferDirection.ToTrading -> "To trading"
}
