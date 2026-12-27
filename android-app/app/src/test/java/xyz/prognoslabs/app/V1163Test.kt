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
        assertEquals("1.1.74", BuildConfig.VERSION_NAME)
        assertEquals(84, BuildConfig.VERSION_CODE)
    }

    @Test fun darkThemeIsPremiumLime() {
        // D3 Dark Header Pro (Daniel pick 2026-12-27) replaced the
        // green interior, then v1.1.72 ash: white light, black dark.
        val theme = source("ui/Theme.kt")
        assertTrue(theme.contains("background = Color(0xFFFFFFFF)"))
        assertTrue(theme.contains("surface = Color(0xFFFFFFFF)"))
        assertTrue(theme.contains("background = Color(0xFF000000)"))
        assertTrue(theme.contains("surface = Color(0xFF111111)"))
        assertFalse(theme.contains("0xFF1E1D19"))
        assertFalse(theme.contains("0xFFEAE6DB"))
        assertFalse(theme.contains("0xFF070A06"))
        assertFalse(theme.contains("0xFF12160F"))
        assertTrue(theme.contains("D3 Dark Header Pro"))
        assertTrue(theme.contains("val accentText"))
    }

    @Test fun softCardsAndAir() {
        val design = source("ui/Design.kt")
        // D3: 16dp screen pad, 12dp card radius.
        assertTrue(design.contains("val ScreenPad = 16.dp"))
        assertTrue(design.contains("val CardRadius = 12.dp"))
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
        assertTrue(screens.contains("\"Football\", \"Tennis\", \"Esports\""))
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
        // v1.1.72: 60dp mic floats above nav line, lime ring only.
        assertTrue(main.contains(".size(60.dp)"));assertTrue(main.contains(".offset(y = (-26).dp)"))
        assertTrue(main.contains("Spacer(modifier = Modifier.width(76.dp))"))
        assertTrue(main.contains(".border(3.dp, Lime, CircleShape)"))
        assertTrue(main.contains(".background(Color(0xFF111111), CircleShape)"))
        val tabs = main.substringAfter("val tabs = listOf(").substringBefore(")")
        assertFalse(tabs.contains("Portfolio"))
    }

    @Test fun connectChipIsLime() {
        val header = source("ui/WalletHeader.kt")
        assertTrue(header.contains("Color(0xFF222222)"))
        assertFalse(header.contains("0xFF2B2B26"))
        assertFalse(header.contains("0xFF45453D"))
        assertTrue(header.contains("\"Connect\""))
    }
}
