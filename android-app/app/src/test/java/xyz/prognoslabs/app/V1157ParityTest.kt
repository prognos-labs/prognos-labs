package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.model.sportsDerivedPrices
import xyz.prognoslabs.app.model.sportsPlaceholderBook

/** v1.1.57 parity: placeholder 97c pair guard. */
class V1157ParityTest {
    @Test fun placeholderBookIsDetected() {
        assertTrue(sportsPlaceholderBook(0.03, 0.97))
        assertTrue(sportsPlaceholderBook(0.01, 0.99))
        assertFalse(sportsPlaceholderBook(0.40, 0.97))
        assertFalse(sportsPlaceholderBook(0.03, 0.60))
        assertFalse(sportsPlaceholderBook(null, 0.97))
        assertFalse(sportsPlaceholderBook(0.03, null))
    }

    @Test fun placeholderPairShowsNoPrice() {
        val (first, second) = sportsDerivedPrices(0.03, 0.97)
        assertNull(first)
        assertNull(second)
    }

    @Test fun realPairIsUnchanged() {
        val (first, second) = sportsDerivedPrices(0.55, 0.57)
        assertEquals(0.57, first!!, 0.0001)
        assertEquals(0.45, second!!, 0.0001)
    }

    @Test fun genuineLongShotStillPrices() {
        // A real 97c ask with a 95c bid is a traded price, not the placeholder.
        val (first, second) = sportsDerivedPrices(0.95, 0.97)
        assertEquals(0.97, first!!, 0.0001)
        assertEquals(0.05, second!!, 0.0001)
    }
}
