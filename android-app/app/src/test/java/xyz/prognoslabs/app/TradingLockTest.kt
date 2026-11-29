package xyz.prognoslabs.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TradingLock

/**
 * The gate is the rule the whole app follows: trading is open, but
 * deposits and withdrawals stay locked until trading opens on
 * 2 December, matching the Wallet screen. Every money button in
 * the app reads these flags, so if one of them ever flips back by
 * mistake, this test fails and the build cannot ship it.
 */
class TradingLockTest {

    @Test
    fun tradingIsOpen() {
        assertTrue(TradingLock.tradingOpen)
    }

    @Test
    fun depositsAreClosedUntilTrading() {
        assertFalse(TradingLock.depositsOpen)
    }

    @Test
    fun withdrawalsAreClosedUntilTrading() {
        assertFalse(TradingLock.withdrawalsOpen)
    }
}
