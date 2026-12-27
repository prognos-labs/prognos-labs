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

    @Test fun customSchemeAcceptedForWalletBrowserReturn() {
        // v1.1.74: wallet browsers do not honour https App Links, so the
        // linked page returns through the custom scheme. Exact host only.
        assertTrue(isLinkedReturnUrl("prognoslabs://linked#session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linkedXYZ#session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked.evil.com#session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked@evil.com#session=$session"))
        assertTrue(isLinkedReturnUrl("prognoslabs://LINKED#session=$session"))
        assertTrue(isLinkedReturnUrl("prognoslabs://linked/?session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked:8443#session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked.#session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked%2eevil.com#session=$session"))
        assertFalse(isLinkedReturnUrl("prognoslabs://other#session=$session"))
        assertTrue(isLinkedReturnUrl("https://prognoslabs.xyz/linked#session=$session"))
    }
}
