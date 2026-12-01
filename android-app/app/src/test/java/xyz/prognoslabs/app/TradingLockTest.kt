package xyz.prognoslabs.app

import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TradingLock

/**
 * The gate is the rule the whole app follows: trading opened on
 * 2 December 2026 (Flint, 1 Dec), so trading, deposits and
 * withdrawals are all open now. Every money button in the app
 * reads these flags, so if one of them ever flips back by
 * mistake, this test fails and the build cannot ship it.
 */
class TradingLockTest {

    @Test
    fun tradingIsOpen() {
        assertTrue(TradingLock.tradingOpen)
    }

    @Test
    fun depositsAreOpenWithTrading() {
        assertTrue(TradingLock.depositsOpen)
    }

    @Test
    fun withdrawalsAreOpenWithTrading() {
        assertTrue(TradingLock.withdrawalsOpen)
    }
}
