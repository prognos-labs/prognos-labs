package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Design v2, approved by Daniel 2026-12-23: premium dark lime. */
class V1163Test {
    private fun source(path: String): String {
        val roots = listOf(
            File("src/main/java/xyz/prognoslabs/app"),
            File("app/src/main/java/xyz/prognoslabs/app"),
            File("android-app/app/src/main/java/xyz/prognoslabs/app")
        )
        val f = roots.map { File(it, path) }.firstOrNull { it.exists() }
        assertTrue("source $path", f != null)
        return f!!.readText()
    }

    @Test fun versionIs1163() {
        assertEquals("1.1.70", BuildConfig.VERSION_NAME)
        assertEquals(80, BuildConfig.VERSION_CODE)
    }

    @Test fun darkThemeIsPremiumLime() {
        val theme = source("ui/Theme.kt")
        assertTrue(theme.contains("background = Color(0xFF070A06)"))
        assertTrue(theme.contains("surface = Color(0xFF12160F)"))
        assertTrue(theme.contains("primary = Lime"))
        assertTrue(theme.contains("val accentText"))
    }

    @Test fun softCardsAndAir() {
        val design = source("ui/Design.kt")
        assertTrue(design.contains("val ScreenPad = 18.dp"))
        assertTrue(design.contains("val CardRadius = 20.dp"))
        // Market rows are soft cards, selected pills are lime.
        assertTrue(design.contains("background(c.surface, RoundedCornerShape(20.dp))"))
        assertTrue(design.contains("if (sel) c.accent else c.surface2"))
    }

    @Test fun homeHasSpeakCardAndHonestBalance() {
        val screens = source("ui/Screens.kt")
        val home = screens.substringAfter("fun DashboardScreen")
            .substringBefore("/** The gain colour")
        assertFalse(home.contains("\"Speak to trade\""))
        assertFalse(home.contains("Say a team or coin"))
        assertTrue(home.contains("\"Link wallet to start\""))
        assertFalse(home.contains("PointsRow"))
    }

    @Test fun sportsSearchLiveFilterStackedTeams() {
        val screens = source("ui/Screens.kt")
        assertTrue(screens.contains("\"Search team or league\""))
        assertTrue(screens.contains("listOf(true to \"Live\", false to \"All\")"))
        assertTrue(screens.contains("\"No matches found.\""))
        val card = screens.substringAfter("fun SportsEventCard")
            .substringBefore("fun MarketDetailScreen")
        assertTrue(card.contains("event.teamNames.take(2)"))
        assertFalse(card.contains("in_progress"))
    }

    @Test fun tokensTerminalDesignV2() {
        val tokens = source("ui/TokensScreen.kt")
        assertTrue(tokens.contains("fontSize = 20.sp"))
        assertTrue(tokens.contains("\"Search token\""))
        assertTrue(tokens.contains("if (picked) c.accent else c.surface2"))
        assertTrue(tokens.contains("\"No trades yet\""))
        assertFalse(tokens.contains("Earn"))
    }

    @Test fun micLowCentreActiveLime() {
        val main = source("MainActivity.kt")
        assertFalse(main.contains(".offset(y = (-6).dp)"))
        assertTrue(main.contains(".size(54.dp)"));assertTrue(main.contains(".offset(y = (-16).dp)"))
        assertTrue(main.contains("c.accentText"))
        val tabs = main.substringAfter("val tabs = listOf(").substringBefore(")")
        assertFalse(tabs.contains("Portfolio"))
    }

    @Test fun connectChipIsLime() {
        val header = source("ui/WalletHeader.kt")
        assertTrue(header.contains("HeaderWalletState.Disconnected) Lime else Panel"))
        assertTrue(header.contains("\"Connect\""))
    }
}
