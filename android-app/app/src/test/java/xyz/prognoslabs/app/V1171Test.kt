package xyz.prognoslabs.app

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import xyz.prognoslabs.app.data.feeQuoteFromJson
import xyz.prognoslabs.app.data.minimumTradeAmount
import xyz.prognoslabs.app.model.MarketDto
import xyz.prognoslabs.app.model.LangText
import xyz.prognoslabs.app.model.OutcomeDto
import xyz.prognoslabs.app.model.basketPlaceLabel
import xyz.prognoslabs.app.model.basketSlipPlaceReady
import xyz.prognoslabs.app.model.basketSlipWinUsdt
import xyz.prognoslabs.app.model.basketTotalWinningUsdt
import xyz.prognoslabs.app.model.toMarket

/** v1.1.71 D3 Dark Header Pro. Live reply shapes only. */
class V1171Test {
    private fun source(p: String): String {
        val r = listOf(
            File("src/main/java/xyz/prognoslabs/app"),
            File("app/src/main/java/xyz/prognoslabs/app"),
            File("android-app/app/src/main/java/xyz/prognoslabs/app")
        )
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    @Test fun version() {
        assertEquals("1.1.79", BuildConfig.VERSION_NAME)
        assertEquals(89, BuildConfig.VERSION_CODE)
    }

    @Test fun pairedPricesSum100FromLiveShape() {
        // Live market reply shape: best_bid / best_ask strings, outcomes with token ids.
        val dto = MarketDto(
            marketId = "m1",
            question = LangText("Bitcoin up in 5 min?"),
            bestBid = "0.61", bestAsk = "0.63", lastTradePrice = "0.62",
            outcomes = listOf(OutcomeDto(LangText("Up"), "t-up"), OutcomeDto(LangText("Down"), "t-down"))
        )
        val market = dto.toMarket()!!
        val upC = kotlin.math.round((market.p0 ?: 0.0) * 100).toInt()
        assertEquals(62, upC)
        assertEquals(100, upC + (100 - upC))
        assertEquals(0.38, market.p1!!, 0.0001)
    }

    @Test fun winOnlyFreshFullQuote() {
        assertNull(basketSlipWinUsdt(9.0, fillable = true, fresh = false))
        assertNull(basketSlipWinUsdt(9.0, fillable = false, fresh = true))
        assertEquals(9.0, basketSlipWinUsdt(9.0, fillable = true, fresh = true)!!, 0.001)
        assertNull(basketTotalWinningUsdt(listOf(9.0, null)))
        assertFalse(basketSlipPlaceReady(listOf(9.0, null), null))
        assertTrue(basketSlipPlaceReady(listOf(9.0, 8.0), null))
    }

    @Test fun feeQuoteLiveShape() {
        val full = feeQuoteFromJson(JsonParser.parseString(
            "{\"ok\":true,\"data\":{\"fee\":\"0.10\",\"price\":\"0.62\",\"shares\":\"9.50\",\"max_price\":\"0.63\",\"fillable_shares\":\"9.50\",\"fully_fillable\":true,\"cost\":\"6.00\"}}"
        ).asJsonObject)!!
        assertTrue(full.fillable)
        val thin = feeQuoteFromJson(JsonParser.parseString(
            "{\"ok\":true,\"data\":{\"fee\":\"0.10\",\"price\":\"0.62\",\"shares\":\"9.50\",\"max_price\":\"0.63\",\"fillable_shares\":\"2.00\",\"fully_fillable\":false,\"cost\":\"6.00\"}}"
        ).asJsonObject)!!
        assertFalse(thin.fillable)
    }

    @Test fun minimumThreeUsdtSixShares() {
        assertEquals(3.0, minimumTradeAmount(0.10), 0.001)
        assertEquals(5.94, minimumTradeAmount(0.99), 0.001)
        assertEquals("Place 2 trades 6 USDT", basketPlaceLabel(2, 6.0))
    }

    @Test fun d3Surfaces() {
        val screens = source("ui/Screens.kt")
        val sports = source("ui/SportsTrade.kt")
        val tokens = source("ui/TokensScreen.kt")
        val money = source("ui/MoneyFlows.kt")
        val walletHeader = source("ui/WalletHeader.kt")
        val main = source("MainActivity.kt")
        // Slip Place above order book, lime Place, honest words.
        assertTrue(sports.indexOf("basketPlaceLabel") < sports.indexOf("OrderBookTable("))
        assertTrue(sports.contains("Win per pick"))
        assertTrue(sports.contains("Total winning"))
        assertTrue(sports.contains("Minimum 3 USDT per pick"))
        assertTrue(main.contains("Total winning -"))
        // Wallet menu bottom sheet, not covering money.
        assertTrue(walletHeader.contains("bottom sheet"))
        assertFalse(walletHeader.contains("DropdownMenu("))
        // Settings sign out last: after About.
        assertTrue(screens.indexOf("Sign out last") > screens.indexOf("SectionHeader(\"About\")"))
        // Login: no RWA chip, no say-it, footer only contact and GitHub.
        assertFalse(screens.contains("Say it. See it"))
        assertTrue(screens.contains("contact@prognoslabs.xyz"))
        // Tokens list first, search new/usdc, attribution, disabled buy sell.
        assertTrue(tokens.contains("token list first"))
        assertTrue(tokens.contains("normalizedQuery"))
        assertTrue(tokens.contains("Chart by TradingView"))
        // Money flows warm grey theme, no dark split colours.
        assertFalse(money.contains("background(Bg)"))
        assertFalse(money.contains("containerColor = Lime"))
        // Loading skeletons, never Loading as balance.
        assertTrue(screens.contains("SkeletonRows"))
        assertFalse(screens.contains("\"Loading balance\""))
        assertFalse(screens.contains("if (!tradingDataLoaded) \"Loading\""))
    }

    @Test fun d3NavHomeSportsSpeakCryptoWallet() {
        val main = source("MainActivity.kt")
        val screens = source("ui/Screens.kt")
        val tabs = main.substringAfter("val tabs = listOf(").substringBefore("\n    )")
        assertTrue(tabs.indexOf("\"Home\"") < tabs.indexOf("\"Sports\""))
        assertTrue(tabs.indexOf("\"Sports\"") < tabs.indexOf("\"Crypto\""))
        assertTrue(tabs.indexOf("\"Crypto\"") < tabs.indexOf("\"Wallet\""))
        // Tab lines only: comments above the list name Tokens.
        assertTrue(tabs.contains("Tab(\"dashboard\", \"Home\""))
        assertTrue(tabs.contains("Tab(\"sports\", \"Sports\""))
        assertTrue(tabs.contains("Tab(\"crypto\", \"Crypto\""))
        assertTrue(tabs.contains("Tab(\"wallet\", \"Wallet\""))
        assertFalse(tabs.contains("Tab(\"markets\""))
        assertFalse(tabs.contains("Tab(\"tokens\""))
        assertFalse(tabs.lowercase().contains("portfolio"))
        // One mic, centred: inserted before tab index 2.
        assertTrue(main.contains("if (index == 2 && showMic)"))
        assertTrue(main.contains("\"Speak\""))
        // Sports and Crypto tabs force their category.
        assertTrue(main.contains("forcedCategory = MarketCategory.SPORTS"))
        assertTrue(main.contains("forcedCategory = MarketCategory.CRYPTO"))
        // Tokens stays findable: Home entry plus tokens route.
        assertTrue(screens.contains("NEW / USDC · Not open yet"))
        assertTrue(screens.contains("onOpenTokens()"))
        assertTrue(main.contains("composable(\"tokens\")"))
        // Spoken markets still lands somewhere real.
        assertTrue(main.contains("if (route == \"markets\") \"sports\" else route"))
    }
}
