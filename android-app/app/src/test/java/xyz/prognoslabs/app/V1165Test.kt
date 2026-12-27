package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/** v1.1.65: full scroll, one mic, Bitcoin voice, wallet choice. */
class V1165Test {
    private fun source(path: String): String {
        val roots = listOf(
            File("src/main/java/xyz/prognoslabs/app"),
            File("app/src/main/java/xyz/prognoslabs/app"),
            File("android-app/app/src/main/java/xyz/prognoslabs/app")
        )
        return roots.map { File(it, path) }.first { it.exists() }.readText()
    }
    private val btc = Market(
        id = "btc-90k", question = "Will BTC close above \$90k?", status = "open",
        closed = false, start = 0, end = 0, volume = null, vol24 = null,
        last = null, bid = null, ask = null, p0 = 0.5, p1 = 0.5,
        outcomes = listOf(Outcome("Yes", "tok-up"), Outcome("No", "tok-down")),
        tags = listOf(TagDto(slug = "btc")), desc = "", winOutcome = null
    )

    @Test fun versionIs1165() {
        assertEquals("1.1.71", BuildConfig.VERSION_NAME)
        assertEquals(81, BuildConfig.VERSION_CODE)
    }

    @Test fun whatIsBitcoinOpensMarket() {
        val r = parseVoiceUtterance("what is Bitcoin", listOf(btc))
        assertTrue("Expected Navigate, got $r", r is VoiceParseResult.Navigate)
        assertEquals("market/btc-90k", (r as VoiceParseResult.Navigate).route)
    }

    @Test fun buyBitcoinOpensMarketNeverTrades() {
        val r = parseVoiceUtterance("buy Bitcoin", listOf(btc))
        assertTrue("Expected Navigate, got $r", r is VoiceParseResult.Navigate)
        assertEquals("market/btc-90k", (r as VoiceParseResult.Navigate).route)
    }

    @Test fun homeMarketsScrollOneMicWalletChoice() {
        val screens = source("ui/Screens.kt")
        assertTrue(screens.contains("whole Home scrolls"))
        assertTrue(screens.contains("whole Markets page scrolls"))
        assertFalse(screens.contains("VoiceMicHeaderButton(onClick"))
        val main = source("MainActivity.kt")
        assertTrue(main.contains("showMic = true"))
        assertTrue(main.contains("Choose wallet"))
        assertTrue(main.contains("Use your own wallet to deposit, trade and withdraw."))
        assertTrue(main.contains("A built in wallet is coming soon. For now, link your own wallet."))
    }

    @Test fun settingsWordsFewClear() {
        val screens = source("ui/Screens.kt")
        assertTrue(screens.contains("\"Points\""))
        assertTrue(screens.contains("$10 = 1 point"))
        assertTrue(screens.contains("$100 = 1 point"))
        assertFalse(screens.contains("PROGNOS POINTS"))
        assertFalse(screens.contains("Points are earned on filled trades only"))
        val card = source("ui/ReferralCard.kt")
        assertTrue(card.contains("\"Referral\""))
        assertTrue(card.contains("\"Link wallet\""))
        assertTrue(card.contains("\"Copy\""))
        assertTrue(card.contains("\"Share\""))
        assertFalse(card.contains("Share your link. You earn"))
        assertFalse(card.contains("Points carry no cash value"))
        assertFalse(card.contains("Connect wallet"))
    }

    @Test fun noPortfolioWalletOnlyPositionsInside() {
        val main = source("MainActivity.kt")
        val screens = source("ui/Screens.kt")
        assertFalse(main.contains("Portfolio"))
        assertFalse(screens.contains("\"Portfolio\""))
        assertFalse(screens.contains("PortfolioScreen"))
        assertFalse(main.contains("composable(\"portfolio\")"))
        assertTrue(main.contains("Tab(\"dashboard\", \"Home\""))
        assertTrue(main.contains("Tab(\"sports\", \"Sports\""))
        assertTrue(main.contains("Tab(\"crypto\", \"Crypto\""))
        assertFalse(main.contains("Tab(\"markets\", \"Markets\""))
        assertFalse(main.contains("Tab(\"tokens\", \"Tokens\""))
        assertTrue(main.contains("Tab(\"wallet\", \"Wallet\""))
        assertTrue(main.contains("if (index == 2 && showMic)"))
        assertTrue(screens.contains("WalletPositionsSection(vm, onBrowseMarkets)"))
        assertTrue(screens.contains("SectionHeader(\"Positions\")"))
        assertFalse(screens.contains("SectionHeader(\"Transactions\")"))
        val r = parseVoiceUtterance("show my positions", listOf(btc))
        assertTrue(r is VoiceParseResult.Navigate)
        assertEquals("wallet", (r as VoiceParseResult.Navigate).route)
    }
}
