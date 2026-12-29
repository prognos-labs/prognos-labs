package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import xyz.prognoslabs.app.data.isLinkedReturnUrl
import xyz.prognoslabs.app.data.parseLinkedReturn
/** v1.1.74 wallet link session handoff: custom scheme return. */
class V1173Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }
    @Test fun version() {
        assertEquals("1.1.81", BuildConfig.VERSION_NAME)
        assertEquals(91, BuildConfig.VERSION_CODE)
    }
    @Test fun customSchemeReturnAccepted() {
        // The linked page inside a wallet browser opens this URL.
        assertTrue(isLinkedReturnUrl("prognoslabs://linked?session=abc&address=0x216e"))
        assertTrue(isLinkedReturnUrl("prognoslabs://linked/?session=abc"))
        assertTrue(isLinkedReturnUrl("https://prognoslabs.xyz/linked#session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linkedXYZ?session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs://other?session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked.evil.com?session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked@evil.com?session=abc"))
        assertFalse(isLinkedReturnUrl("https://prognoslabs.xyz/linkedXYZ#session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs:linked?session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs://linked:8443?session=abc"))
        assertFalse(isLinkedReturnUrl("prognoslabs://user@linked?session=abc"))
    }
    @Test fun customSchemeReturnParses() {
        val session = "a".repeat(64)
        val address = "0x216e95babd339a07ab020f448aea3911151677d9"
        val parsed = parseLinkedReturn("prognoslabs://linked?session=$session&address=$address")
        assertEquals(session, parsed.session)
        assertEquals(address, parsed.address)
    }
    @Test fun manifestHandlesCustomScheme() {
        val m = mainFile("AndroidManifest.xml")
        assertTrue(m.contains("android:scheme=\"prognoslabs\" android:host=\"linked\""))
    }
    @Test fun linkedWithoutSessionOffersLinkAgain() {
        val s = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(s.contains("vm.relinkWallet()"))
        assertTrue(s.contains("\"Link again\""))
        assertFalse(s.contains("Finish linking to trade. Tap Check link."))
        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("fun relinkWallet()"))
    }
}
