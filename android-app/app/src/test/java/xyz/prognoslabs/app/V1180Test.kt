package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.model.sportsLogoAllowed
import xyz.prognoslabs.app.model.sportsLogoProxy

/** v1.1.80 logo proxy and centred VS layout. */
class V1180Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    @Test fun versionIs1181Code91() {
        assertEquals("1.1.81", BuildConfig.VERSION_NAME)
        assertEquals(91, BuildConfig.VERSION_CODE)
    }

    @Test fun logoProxyWrapsFeedCrestOnly() {
        val feed = "https://gimg2.staticimgs.com/prediction/event/poly-image/prod/abc123.png"
        val proxy = sportsLogoProxy(feed)
        assertTrue(proxy.startsWith("https://prognoslabs.xyz/api.php?action=team_logo&url="))
        assertTrue(sportsLogoAllowed(proxy))
        assertEquals("", sportsLogoProxy("https://example.com/x.png"))
        assertEquals("", sportsLogoProxy(null))
        assertFalse(sportsLogoAllowed(feed))
    }

    @Test fun vsDividerCentredCardAndDetail() {
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        val trade = mainFile("java/xyz/prognoslabs/app/ui/SportsTrade.kt")
        assertTrue(screens.contains("Text(\"VS\""))
        assertTrue(trade.contains("Text(\"VS\""))
        assertFalse(trade.contains("Text(\"vs\""))
        assertFalse(trade.contains("padding(start = 50.dp"))
    }
}
