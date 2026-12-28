package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V1161Test {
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

    private fun mainSource(): String {
        val roots = listOf(
            File("src/main/java/xyz/prognoslabs/app/MainActivity.kt"),
            File("app/src/main/java/xyz/prognoslabs/app/MainActivity.kt"),
            File("android-app/app/src/main/java/xyz/prognoslabs/app/MainActivity.kt")
        )
        return roots.first { it.exists() }.readText()
    }

    @Test fun versionIs1161() {
        assertEquals("1.1.79", BuildConfig.VERSION_NAME)
        assertEquals(89, BuildConfig.VERSION_CODE)
    }

    @Test fun authIsSimpleSignupFirst() {
        val screens = source("ui/Screens.kt")
        val auth = screens.substringAfter("fun AuthScreen").substringBefore("fun shortTimeLeft")
        assertTrue(auth.contains("var isSignup by remember { mutableStateOf(true) }"))
        assertTrue(auth.contains("options = listOf(\"Sign up\", \"Log in\")"))
        assertFalse(auth.contains("PricesCard"))
        assertFalse(auth.contains("No account yet?"))
        assertFalse(auth.contains("Already have an account?"))
    }

    @Test fun homeIsSimple() {
        val screens = source("ui/Screens.kt")
        val home = screens.substringAfter("fun DashboardScreen").substringBefore("/** The gain colour")
        assertTrue(home.contains("LogoImage(38, onDark = c.isDark)"))
        assertTrue(home.contains(".background(c.background)"))
        assertFalse(home.contains("Trade by voice"))
        assertTrue(home.contains("WalletHeaderChip(vm, onDark = true)"))
        assertTrue(home.contains("\"TOTAL BALANCE\""))
        // One Deposit and one Withdraw action card. The label also
        // appears in the tap handler, so count the cards, not words.
        assertEquals(1, home.split("Triple(Icons.Filled.ArrowDownward, \"Deposit\"").size - 1)
        assertEquals(1, home.split("Triple(Icons.Filled.ArrowUpward, \"Withdraw\"").size - 1)
        assertFalse(home.contains("QuickAction"))
        assertFalse(home.contains("PointsRow"))
        assertFalse(home.contains("DailyPnlSection"))
        assertFalse(home.contains("Top movers"))
        assertTrue(home.contains("MarketCategory.SPORTS"))
        assertTrue(home.contains("SportsSection(vm)"))
        assertTrue(home.contains("MarketRow("))
    }

    @Test fun navMicCenterNoPortfolioTab() {
        val main = mainSource()
        assertTrue(main.contains("Tab(\"dashboard\", \"Home\""))
        assertTrue(main.contains("Tab(\"sports\", \"Sports\""))
        assertTrue(main.contains("Tab(\"crypto\", \"Crypto\""))
        assertFalse(main.contains("Tab(\"markets\", \"Markets\""))
        assertFalse(main.contains("Tab(\"tokens\", \"Tokens\""))
        assertTrue(main.contains("Tab(\"wallet\", \"Wallet\""))
        val tabs = main.substringAfter("val tabs = listOf(").substringBefore("\n    )")
        assertFalse(tabs.contains("portfolio"))
        assertTrue(main.contains("if (index == 2 && showMic)"))
        assertFalse(main.contains(".offset(y = (-6).dp)"))
        assertTrue(main.contains(".size(60.dp)"));assertTrue(main.contains(".offset(y = (-26).dp)"))
        assertTrue(main.contains("Spacer(modifier = Modifier.width(76.dp))"))
        assertTrue(main.contains("WalletScreen(vm"))
        assertFalse(main.contains("Portfolio"))
        assertTrue(main.contains("onOpenWallet"))
    }

    @Test fun tokensTerminalGreySticky() {
        val tokens = source("ui/TokensScreen.kt")
        assertTrue(tokens.contains("Search token"))
        assertTrue(tokens.contains("listOf(\"Meme\", \"RWA\")"))
        assertTrue(tokens.contains("NEW / USDC"))
        assertTrue(tokens.contains("No chart yet"))
        assertTrue(tokens.contains("No RWA tokens yet"))
        assertTrue(tokens.contains("Not open yet"))
        assertTrue(tokens.contains("disabledContainerColor = c.surface2"))
        assertFalse(tokens.contains("0xFF0E7A5F"))
        assertFalse(tokens.contains("0xFFE5485A"))
        assertFalse(tokens.contains("MARKET CAP"))
        assertFalse(tokens.contains("Text(\"-\")"))
        assertTrue(tokens.contains("listOf(\"Trades\", \"Chat\", \"Holders\")"))
        assertTrue(tokens.contains("mutableStateOf(\"Trades\")"))
        assertTrue(tokens.contains("\"Time\""))
        assertTrue(tokens.contains("\"Type\""))
        assertTrue(tokens.contains("\"Amount\""))
        assertTrue(tokens.contains("\"Price\""))
        assertTrue(tokens.contains("No trades yet"))
        assertTrue(tokens.contains("No messages yet"))
        assertTrue(tokens.contains("No holders yet"))
        assertFalse(tokens.contains("\"Earn\""))
        assertFalse(tokens.contains("\"Invite\""))
        assertFalse(tokens.contains("\"Post\""))
    }
}
