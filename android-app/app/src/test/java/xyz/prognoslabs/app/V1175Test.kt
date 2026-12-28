package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import xyz.prognoslabs.app.data.chooseBrowserPackage
class V1175Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }
    @Test fun version() {
        assertEquals("1.1.80", BuildConfig.VERSION_NAME)
        assertEquals(90, BuildConfig.VERSION_CODE)
    }
    @Test fun walletAppNeverChosenOverBrowser() {
        // Daniel 23:16: MetaMask claimed the link, opened wallet
        // home, URL dropped, nonce lost in copy-paste search.
        assertEquals("com.brave.browser", chooseBrowserPackage(
            listOf("io.metamask", "xyz.prognoslabs.app", "com.brave.browser"),
            "xyz.prognoslabs.app", listOf("com.brave.browser")))
        assertEquals("com.android.chrome", chooseBrowserPackage(
            listOf("io.metamask", "com.android.chrome"), "xyz.prognoslabs.app"))
        assertNull(chooseBrowserPackage(listOf("io.metamask"), "xyz.prognoslabs.app"))
        assertNull(chooseBrowserPackage(listOf("xyz.prognoslabs.app"), "xyz.prognoslabs.app"))
    }
    @Test fun wiring() {
        val main = mainFile("java/xyz/prognoslabs/app/MainActivity.kt")
        assertTrue(main.contains("CATEGORY_APP_BROWSER"))
        assertTrue(main.contains("chooseBrowserPackage(handlers, packageName, browsers)"))
        val manifest = mainFile("AndroidManifest.xml")
        assertTrue(manifest.contains("android.intent.category.APP_BROWSER"))
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("tradingState is TradingState.Linked && link.linkUrl != null"))
        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(vm.contains("Link ready. Sign in your wallet, then come back here."))
    }
}
