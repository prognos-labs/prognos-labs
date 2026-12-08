package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.prognoslabs.app.ui.freshnessStatusText

/**
 * v1.1.52: the quiet freshness wording that replaces the
 * auto-refresh clock-stamp narration (Daniel, 2026-12-08).
 * Fresh under 60 seconds, ageing to 5 minutes, stale or failed
 * after that.
 */
class FreshnessStatusTest {

    private val now = 1_796_730_000_000L
    private val warning = "Prices may be out of date"

    private fun at(ageMs: Long, failed: Boolean = false): String? =
        freshnessStatusText(now - ageMs, now, failed, warning)

    @Test
    fun freshDataReadsUpdatedJustNow() {
        assertEquals("Updated just now", at(0L))
        assertEquals("Updated just now", at(30_000L))
        assertEquals("Updated just now", at(59_999L))
        // A server timestamp ahead of the phone clock is fresh,
        // never a negative age.
        assertEquals("Updated just now", at(-45_000L))
    }

    @Test
    fun ageingDataReadsMinutesAgo() {
        assertEquals("Updated 1 min ago", at(60_000L))
        assertEquals("Updated 1 min ago", at(119_999L))
        assertEquals("Updated 2 min ago", at(120_000L))
        assertEquals("Updated 5 min ago", at(300_000L))
    }

    @Test
    fun staleDataReadsTheWarning() {
        assertEquals(warning, at(300_001L))
        assertEquals(warning, at(3_600_000L))
    }

    @Test
    fun failedRefreshReadsTheWarningAtAnyAge() {
        assertEquals(warning, at(0L, failed = true))
        assertEquals(warning, at(30_000L, failed = true))
        assertEquals(
            warning,
            freshnessStatusText(null, now, refreshFailed = true, staleWarning = warning)
        )
    }

    @Test
    fun nothingLoadedYetReadsNothing() {
        assertNull(
            freshnessStatusText(null, now, refreshFailed = false, staleWarning = warning)
        )
    }
}
