package xyz.prognoslabs.app

import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.MarketFilter
import xyz.prognoslabs.app.data.estimatedShares
import xyz.prognoslabs.app.data.filterMarkets
import xyz.prognoslabs.app.data.firstLiveMarketForAsset
import xyz.prognoslabs.app.data.fmtOutcomePrice
import xyz.prognoslabs.app.data.fmtPct
import xyz.prognoslabs.app.data.fmtTickerPrice
import xyz.prognoslabs.app.data.fmtUsd
import xyz.prognoslabs.app.data.marketCountText
import xyz.prognoslabs.app.data.notificationKindTitle
import xyz.prognoslabs.app.data.sanitizeAmountInput
import xyz.prognoslabs.app.data.sharesWord
import xyz.prognoslabs.app.data.shortOrderRef
import xyz.prognoslabs.app.data.walletAddressProblem
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto

/**
 * v1.1.49: the UI audit fix build. Money truth (no fake figures,
 * real loading states, one share estimator, percent prices,
 * locale-pinned money), the 48dp and contrast system, and the
 * state fixes. These tests pin the pure parts: the amount
 * sanitiser, the floored share estimator, locale-pinned
 * formatting, plurals, short order references, address checks,
 * notification titles and the ending-soon filter.
 */
class V1149Test {

    private fun testMarket(id: String, end: Long, slug: String = "btc"): Market =
        Market(
            id = id, question = "Bitcoin Up or Down?", status = "open", closed = false,
            start = 0, end = end, volume = null, vol24 = null, last = null,
            bid = null, ask = null, p0 = 0.51, p1 = 0.49,
            outcomes = listOf(Outcome("Yes", "tok-up-$id"), Outcome("No", "tok-down-$id")),
            tags = listOf(TagDto(slug = slug)), desc = "", winOutcome = null
        )

    private fun mainRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle.kts").exists()) return dir
            dir = dir.parentFile
        }
        return dir
    }

    private fun readSource(relative: String): String =
        File(mainRoot(), relative).readText()

    @Test
    fun versionIs1149() {
        assertEquals(91, BuildConfig.VERSION_CODE)
        assertEquals("1.1.81", BuildConfig.VERSION_NAME)
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    // ---- Amount input: one dot, capped decimals and length ----

    @Test
    fun amountKeepsOneDot() {
        assertEquals("1.23", sanitizeAmountInput("1.2.3"))
        assertEquals("10.00", sanitizeAmountInput("10.00"))
        assertEquals(".5", sanitizeAmountInput("..5"))
        assertEquals("1000", sanitizeAmountInput("1,000"))
    }

    @Test
    fun amountCapsDecimalsAndLength() {
        assertEquals("1.123456", sanitizeAmountInput("1.123456789"))
        assertEquals(14, sanitizeAmountInput("12345678901234567890").length)
        assertEquals("12345678.12345", sanitizeAmountInput("12345678.123456"))
    }

    // ---- Share estimator: floored, shared by tap and voice ----

    @Test
    fun sharesAreFlooredNeverRoundedUp() {
        assertEquals(19L, estimatedShares(10.0, 0.52))
        // 5 / 0.52 = 9.61: rounding would claim 10 shares.
        assertEquals(9L, estimatedShares(5.0, 0.52))
        assertEquals(100L, estimatedShares(50.0, 0.5))
        assertNull(estimatedShares(10.0, null))
        assertNull(estimatedShares(10.0, 0.0))
        assertNull(estimatedShares(0.0, 0.5))
    }

    @Test
    fun sharePluralsAreRight() {
        assertEquals("share", sharesWord(1L))
        assertEquals("shares", sharesWord(19L))
        assertEquals("1 market", marketCountText(1))
        assertEquals("12 markets", marketCountText(12))
    }

    // ---- Formatting: locale pinned, clamped, honest zero ----

    @Test
    fun moneyFormattingIgnoresDeviceLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("$1,234.50", fmtUsd(1234.5))
            assertEquals("52%", fmtPct(0.52))
            assertEquals("52%", fmtOutcomePrice(0.52))
            assertEquals("$97,432", fmtTickerPrice(97432.0))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun percentClampsAndTickerZeroIsHonest() {
        assertEquals("100%", fmtPct(1.2))
        assertEquals("0%", fmtPct(-0.1))
        assertEquals("-", fmtTickerPrice(0.0))
        assertEquals("-", fmtTickerPrice(-5.0))
        assertEquals("-", fmtPct(null))
    }

    // ---- Short references and plain titles ----

    @Test
    fun orderReferenceIsShort() {
        assertEquals("Ref ...a91f", shortOrderRef("prognos-9f2c-a91f"))
        assertNull(shortOrderRef(null))
        assertNull(shortOrderRef(""))
    }

    @Test
    fun notificationKindsReadPlainly() {
        assertEquals("Price move", notificationKindTitle("price_move"))
        assertEquals("Market closing", notificationKindTitle("closing_soon"))
        assertEquals("Alert", notificationKindTitle("something_else"))
        assertEquals("Alert", notificationKindTitle(null))
    }

    // ---- Wallet address checks ----

    @Test
    fun walletAddressProblemsAreSpecific() {
        assertNull(walletAddressProblem("0x1234567890abcdef1234567890abcdef12345678"))
        assertNull(walletAddressProblem(""))
        assertTrue(walletAddressProblem("0x123")!!.contains("42 characters"))
        assertTrue(walletAddressProblem("0x123")!!.contains("has 5"))
        assertTrue(
            walletAddressProblem("0xZZ34567890abcdef1234567890abcdef12345678")!!
                .contains("0 to 9 and a to f")
        )
    }

    // ---- Ending soon is a real filter; movers open their market ----

    @Test
    fun endingSoonFiltersToTheNextDay() {
        val now = 1_000_000L
        val soon = testMarket("soon", now + 3600)
        val later = testMarket("later", now + 3 * 24 * 3600)
        val past = testMarket("past", now - 60)
        val out = filterMarkets(
            listOf(soon, later, past), "", MarketFilter.ENDING_SOON, "all",
            emptySet(), emptyMap(), nowSec = now
        )
        assertEquals(listOf("soon"), out.map { it.id })
    }

    @Test
    fun moverOpensTheFirstLiveMarketForTheAsset() {
        val now = 1_000_000L
        val eth = testMarket("eth-1", now + 300, slug = "eth")
        val btcLater = testMarket("btc-later", now + 900)
        val btcSoon = testMarket("btc-soon", now + 300)
        val btcPast = testMarket("btc-past", now - 60)
        val found = firstLiveMarketForAsset(listOf(eth, btcLater, btcSoon, btcPast), "BTC", now)
        assertEquals("btc-soon", found?.id)
        assertNull(firstLiveMarketForAsset(listOf(eth), "BTC", now))
    }

    // ---- Source guards for the money-truth fixes ----

    @Test
    fun buyDownNamingAndNoFakeFigures() {
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("\"Buy Down\""))
        assertFalse(screens.contains("Sell Down"))
        val design = readSource("app/src/main/java/xyz/prognoslabs/app/ui/Design.kt")
        assertFalse(design.contains("\"Total value\" to \"$0.00\""))
        assertFalse(design.contains("fun PnlCard"))
        val voice = readSource("app/src/main/java/xyz/prognoslabs/app/data/VoiceLanguage.kt")
        assertTrue(voice.contains("choose Buy Up or Buy Down"))
        assertFalse(voice.contains("Sell Down"))
    }

    @Test
    fun tradeButtonNamesTheState() {
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("\"Connect wallet\""))
        assertTrue(screens.contains("\"Link wallet\""))
        assertTrue(screens.contains("\"Trading unavailable. Try again\""))
        // The closed notice stays the one global-lock label.
        assertEquals(
            1,
            screens.split("AppConfig.TRADING_OPENS_SOON").size - 1
        )
    }
}
