package xyz.prognoslabs.app.data

/**
 * Single source of truth for what is open. Trading opened on
 * 2 December 2026 (Flint, 1 Dec), so trading, deposits and
 * withdrawals are all open now. The UI reads these flags, never
 * a hardcoded true.
 */
object TradingLock {
    val tradingOpen: Boolean = true
    val depositsOpen: Boolean = true
    val withdrawalsOpen: Boolean = true
}
