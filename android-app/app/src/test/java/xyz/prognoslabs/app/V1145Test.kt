package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.isLinkedReturnUrl
import xyz.prognoslabs.app.data.parseLinkedReturn

class V1145Test {
    private val session = "a".repeat(64)
    private val address = "0x" + "1".repeat(40)

    @Test fun fragmentReturnParses() {
        val r = parseLinkedReturn("https://prognoslabs.xyz/linked#session=$session&address=$address")
        assertEquals(session, r.session)
        assertEquals(address, r.address)
    }

    @Test fun queryReturnStillParses() {
        val r = parseLinkedReturn("https://prognoslabs.xyz/linked?session=$session&address=$address")
        assertEquals(session, r.session)
    }

    @Test fun customSchemeNoLongerAccepted() {
        assertFalse(isLinkedReturnUrl("prognoslabs://linked#session=$session"))
        assertTrue(isLinkedReturnUrl("https://prognoslabs.xyz/linked#session=$session"))
    }
}
