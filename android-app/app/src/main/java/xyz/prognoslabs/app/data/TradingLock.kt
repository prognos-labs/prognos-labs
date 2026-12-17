package xyz.prognoslabs.app.data

/**
 * Single source of truth for what is open. Trading opened on
 * 2 December 2026, so trading, deposits and
 * withdrawals are all open now. The UI reads these flags, never
 * a hardcoded true.
 */
object TradingLock {
    /**
     * Sports trading is live in v1.1.56. Outcome buttons place
     * orders through place_order with market_id added. The server
     * rechecks the token, market type, closed state, book and end
     * time before any order is accepted.
     */
    val sportsTradingOpen: Boolean = true
    val tradingOpen: Boolean = true
    val depositsOpen: Boolean = true
    val withdrawalsOpen: Boolean = true
}
