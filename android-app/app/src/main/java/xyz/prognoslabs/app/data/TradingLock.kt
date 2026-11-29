package xyz.prognoslabs.app.data

/**
 * Single source of truth for what is open. Trading, deposits and
 * withdrawals open with trading on 2 December, so until then every
 * money button in the app is locked, matching the Wallet screen.
 * The UI reads these flags, never a hardcoded true.
 */
object TradingLock {
    val tradingOpen: Boolean = true
    val depositsOpen: Boolean = false
    val withdrawalsOpen: Boolean = false
}
