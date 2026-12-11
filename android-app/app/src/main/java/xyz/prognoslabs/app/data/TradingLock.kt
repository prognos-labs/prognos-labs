package xyz.prognoslabs.app.data

/**
 * Single source of truth for what is open. Trading opened on
 * 2 December 2026, so trading, deposits and
 * withdrawals are all open now. The UI reads these flags, never
 * a hardcoded true.
 */
object TradingLock {
    /**
     * Sports trading is off in this build. The sports screens are
     * read only and the trade button stays disabled with the text
     * Sports trading opens soon. Flip this only when sports orders
     * are wired and approved.
     */
    val sportsTradingOpen: Boolean = false
    val tradingOpen: Boolean = true
    val depositsOpen: Boolean = true
    val withdrawalsOpen: Boolean = true
}
