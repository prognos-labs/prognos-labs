package xyz.prognoslabs.app

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.buildCancelOrderBody
import xyz.prognoslabs.app.data.buildFeeQuoteBody
import xyz.prognoslabs.app.data.cancelResultFromJson
import xyz.prognoslabs.app.data.claimResultFromJson
import xyz.prognoslabs.app.data.claimsDataFromJson
import xyz.prognoslabs.app.data.feeQuoteFromJson
import xyz.prognoslabs.app.data.buildClaimBody
import xyz.prognoslabs.app.data.buildPlaceOrderBody
import xyz.prognoslabs.app.data.buildReferralClickBody
import xyz.prognoslabs.app.data.claimsFromJson
import xyz.prognoslabs.app.data.cleanReferralCode
import xyz.prognoslabs.app.data.isOpenOrderStatus
import xyz.prognoslabs.app.data.linkPageUrl
import xyz.prognoslabs.app.data.moneyActionFromJson
import xyz.prognoslabs.app.data.ordersFromJson
import xyz.prognoslabs.app.data.pointsFromJson
import xyz.prognoslabs.app.data.referralCodeFromUrl
import xyz.prognoslabs.app.data.referralFromJson
import xyz.prognoslabs.app.data.referralShareLink
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.SportsMarketDto
import xyz.prognoslabs.app.model.toSportsMarket
import xyz.prognoslabs.app.model.sportsBestAsk
import xyz.prognoslabs.app.model.sportsBookFresh
import xyz.prognoslabs.app.model.sportsDerivedPrices
import xyz.prognoslabs.app.model.sportsPayout
import xyz.prognoslabs.app.model.sportsValidPrice
import com.google.gson.Gson
import xyz.prognoslabs.app.model.sportsTradeable

class V1156ReferralSportsMoneyTest {
    private fun json(s: String) = JsonParser.parseString(s).asJsonObject

    @Test fun referralCodeParsing() {
        assertEquals("abc123", referralCodeFromUrl("https://prognoslabs.xyz/?ref=abc123"))
        assertEquals("abc123", referralCodeFromUrl("https://prognoslabs.xyz/?x=1&ref=abc123#top"))
        assertNull(referralCodeFromUrl("https://prognoslabs.xyz/?ref=a!"))
        assertNull(referralCodeFromUrl("https://prognoslabs.xyz/"))
        assertNull(cleanReferralCode("ab"))
        assertEquals("good-code_1", cleanReferralCode(" good-code_1 "))
    }

    @Test fun referralLinkFallback() {
        assertEquals("https://prognoslabs.xyz/?ref=abc123", referralShareLink("abc123", null))
        assertEquals("https://x.example/r", referralShareLink("abc123", "https://x.example/r"))
    }

    @Test fun referralStatsAndMaskedRecent() {
        val data = referralFromJson(json("""{"ok":true,"code":"abc123","link":"https://prognoslabs.xyz/?ref=abc123","clicks":9,"registered":4,"joined":3,"traded":2,"referred_volume":250.5,"referral_points":7,"recent":["0x12...ab","0x34...cd"]}"""))!!
        assertEquals("abc123", data.code)
        assertEquals(9, data.clicks)
        assertEquals(4, data.registered)
        assertEquals(3, data.joined)
        assertEquals(2, data.traded)
        assertTrue(data.referredVolume.contains("250"))
        assertEquals(7, data.referralPoints)
        assertEquals(listOf("0x12...ab", "0x34...cd"), data.recent)
        val walletRecent = referralFromJson(json("""{"code":"abc123","recent":[{"wallet":"0x99...zz","traded":false,"volume":"250"},{"wallet":"0x88...yy","traded":true,"volume":"100"}]}"""))!!
        assertTrue(walletRecent.recent[0].contains("0x99...zz"))
        assertTrue(walletRecent.recent[0].contains("volume"))
        assertFalse(walletRecent.recent[0].contains("traded"))
        assertTrue(walletRecent.recent[1].contains("traded"))
        assertNull(referralFromJson(json("""{"code":"a!"}""")))
        assertNull(referralFromJson(null))
    }

    @Test fun pointsOwnPlusReferral() {
        val p = pointsFromJson(json("""{"ok":true,"own_points":10,"referral_points":5}"""))!!
        assertEquals(10, p.ownPoints)
        assertEquals(5, p.referralPoints)
        assertEquals(15, p.pointsTotal)
    }

    @Test fun sportsTradeableRules() {
        val now = 1_000_000L
        val row = SportsPriceRow("Home", 0.5, tokenId = "tok1", outcome = "Home")
        fun market(
            type: String = "moneyline", closed: Boolean = false,
            accepting: Boolean = true, end: Long = now + 3600, id: String = "m1",
            enable: Boolean? = true
        ) = SportsMarket(id, "e1", "Match", type, closed, listOf(row), accepting, end, enable)
        assertTrue(sportsTradeable(market(), row, now))
        assertTrue(sportsTradeable(market("child_moneyline"), row, now))
        assertTrue(sportsTradeable(market("totals"), row, now))
        assertFalse(sportsTradeable(market("spreads"), row, now))
        assertFalse(sportsTradeable(market(closed = true), row, now))
        assertFalse(sportsTradeable(market(accepting = false), row, now))
        assertFalse(sportsTradeable(market(enable = false), row, now))
        assertFalse(sportsTradeable(market(enable = null), row, now))
        assertFalse(sportsTradeable(market(), row.copy(price = 0.0), now))
        assertFalse(sportsTradeable(market(), row.copy(price = 1.0), now))
        assertFalse(sportsTradeable(market(), row.copy(price = 1.2), now))
        assertFalse(sportsTradeable(market(), row.copy(price = null), now))
        assertFalse(sportsTradeable(market(end = now + 179), row, now))
        assertFalse(sportsTradeable(market(end = 0), row, now))
        assertFalse(sportsTradeable(market(id = ""), row, now))
        assertFalse(sportsTradeable(market(), row.copy(tokenId = null), now))
    }

    @Test fun sportsPayoutQuote() {
        assertEquals(20.0, sportsPayout(10.0, 0.5)!!, 0.001)
        assertNull(sportsPayout(10.0, 0.0))
        assertNull(sportsPayout(null, 0.5))
        assertNull(sportsPayout(10.0, 1.5))
        assertNull(sportsPayout(10.0, 1.0))
    }

    @Test fun placeOrderBodyMarketIdOnlyWhenSent() {
        val plain = buildPlaceOrderBody("0xabc", "sess", "tok1", TradeSide.UP, "10", "cid1")
        assertFalse(plain.containsKey("market_id"))
        val sports = buildPlaceOrderBody("0xabc", "sess", "tok1", TradeSide.UP, "10", "cid2", "m1")
        assertEquals("m1", sports["market_id"])
        assertEquals("BUY", sports["side"])
    }

    @Test fun moneyBodies() {
        assertEquals("o1", buildCancelOrderBody("0xabc", "sess", "o1")["order_id"])
        assertEquals("e1", buildClaimBody("0xabc", "sess", "e1")["event_id"])
        val quoteBody = buildFeeQuoteBody("0xabc", "sess", "tok1", "10", "m1")
        assertEquals("tok1", quoteBody["token_id"])
        assertEquals("m1", quoteBody["market_id"])
        assertEquals("abc123", buildReferralClickBody("abc123")["code"])
    }

    @Test fun openOrderStatusesAndParsing() {
        assertTrue(isOpenOrderStatus("open"))
        assertTrue(isOpenOrderStatus("partially_filled"))
        assertFalse(isOpenOrderStatus("filled"))
        assertFalse(isOpenOrderStatus(null))
        val orders = ordersFromJson(json("""{"orders":[{"order_id":"o1","market_title":"Home win","status":"open","side":"BUY","token_id":"tok1"}]}"""))
        assertEquals(1, orders.size)
        assertEquals("o1", orders[0].orderId)
        assertEquals("Home win", orders[0].title)
    }

    @Test fun claimsParsing() {
        val data = claimsDataFromJson(json("""{"ok":true,"total_claimable_amount":"15.50","events":[{"event_id":"e1","event_title":"Home win","claimable_amount":"12.50"},{"event_id":"e2","claimable_amount":"3.00","status":"processing"}]}"""))
        assertEquals(2, data.claims.size)
        assertEquals("e1", data.claims[0].id)
        assertTrue(data.claims[0].claimable)
        assertTrue(data.claims[0].amount.contains("12"))
        assertFalse(data.claims[1].claimable)
        assertEquals("15.50", data.totalClaimableAmount)
        assertFalse(data.settled)
        val settled = claimsDataFromJson(json("""{"ok":true,"total_claimable_amount":"0","events":[]}"""))
        assertTrue(settled.settled)
    }

    @Test fun cancelAndClaimResults() {
        assertTrue(cancelResultFromJson(json("""{"ok":true,"status":"canceled"}""")).ok)
        val filled = cancelResultFromJson(json("""{"ok":true,"status":"matched"}"""))
        val filledError = cancelResultFromJson(json("""{"ok":false,"error":"already_filled"}"""))
        assertFalse(filledError.ok)
        assertTrue(filledError.message.contains("already filled"))
        assertFalse(filled.ok)
        assertTrue(filled.message.contains("already filled"))
        val failedNoError = cancelResultFromJson(json("""{"ok":true,"status":"failed"}"""))
        assertFalse(failedNoError.ok)
        assertTrue(failedNoError.message.contains("could not be cancelled"))
        val failedWithError = cancelResultFromJson(json("""{"ok":true,"status":"failed","error":"venue timeout"}"""))
        assertFalse(failedWithError.ok)
        assertTrue(failedWithError.message.contains("could not be cancelled"))
        val processing = cancelResultFromJson(json("""{"ok":true,"status":"processing"}"""))
        assertTrue(processing.ok)
        assertEquals("processing", processing.status)
        assertEquals("processing", claimResultFromJson(json("""{"ok":true,"status":"processing"}""")).status)
        assertTrue(claimResultFromJson(json("""{"ok":true,"status":"claimed"}""")).ok)
    }

    @Test fun feeQuoteParsing() {
        val quote = feeQuoteFromJson(json("""{"ok":true,"fee":"0.20","price":"0.45","shares":"21.78","max_price":"0.47","fillable_shares":"500","fully_fillable":true,"cost":"10"}"""))!!
        assertTrue(quote.fee.contains("0.2"))
        assertEquals("0.45", quote.price)
        assertTrue(quote.shares.contains("21.78"))
        assertEquals("0.47", quote.maxPrice)
        assertTrue(quote.fillable)
        val thin = feeQuoteFromJson(json("""{"ok":true,"fee":"0.20","price":"0.45","shares":"21.78","max_price":"0.47","fillable_shares":"5"}"""))!!
        assertFalse(thin.fillable)
        assertNull(feeQuoteFromJson(json("""{"ok":false}""")))
        assertNull(feeQuoteFromJson(json("""{"ok":true,"fee":"0.20"}""")))
    }

    @Test fun sportsBookAndDerivation() {
        val derived = sportsDerivedPrices(0.40, 0.45)
        assertEquals(0.45, derived.first!!, 0.001)
        assertEquals(0.60, derived.second!!, 0.001)
        assertNull(sportsDerivedPrices(1.2, 0.45).second)
        assertNull(sportsDerivedPrices(0.40, 1.0).first)
        assertEquals(0.45, sportsBestAsk(listOf(0.60, 0.45, 1.5, null))!!, 0.001)
        assertNull(sportsBestAsk(listOf(0.0, 1.0)))
        assertTrue(sportsBookFresh(1_000_000L, 1_100_000L))
        assertFalse(sportsBookFresh(1_000_000L, 1_200_001L))
        assertTrue(sportsValidPrice(0.5))
        assertFalse(sportsValidPrice(1.0))
    }

    @Test fun sportsDtoEnableOrderBook() {
        val dto = Gson().fromJson(
            """{"market_id":"m1","sports_market_type":"moneyline","enable_order_book":true,"accepting_orders":false,"best_bid":0.40,"best_ask":0.45,"end_date":4102444800,"outcomes":[{"outcome":"Home","token_id":"tok1"},{"outcome":"Draw","token_id":"tok2"},{"outcome":"Away","token_id":"tok3"}]}""",
            SportsMarketDto::class.java
        )
        assertEquals("m1", dto.marketId)
        assertEquals(true, dto.enableOrderBook)
        val market = dto.toSportsMarket()!!
        assertEquals("m1", market.id)
        assertEquals(true, market.enableOrderBook)
        assertEquals(3, market.rows.size)
        assertEquals(0.45, market.rows[0].price!!, 0.001)
        assertEquals("Draw", market.rows[1].label)
        assertNull(market.rows[1].price)
        assertEquals("tok3", market.rows[2].tokenId)
        assertNull(market.rows[2].price)
        assertFalse(sportsTradeable(market, market.rows[2], 1_000_000L))
        val two = Gson().fromJson(
            """{"market_id":"m2","sports_market_type":"totals","enable_order_book":true,"best_bid":0.40,"best_ask":0.45,"outcomes":[{"outcome":"Over","token_id":"tok1"},{"outcome":"Under","token_id":"tok2"}]}""",
            SportsMarketDto::class.java
        ).toSportsMarket()!!
        assertEquals(0.60, two.rows[1].price!!, 0.001)
    }

    @Test fun moneyActionResults() {
        assertTrue(moneyActionFromJson(json("""{"ok":true}"""), "Done.").ok)
        val processing = moneyActionFromJson(json("""{"ok":true,"status":"processing"}"""), "Done.")
        assertTrue(processing.ok)
        assertEquals("processing", processing.status)
        assertFalse(moneyActionFromJson(json("""{"ok":false,"error":"No."}"""), "Done.").ok)
        assertFalse(moneyActionFromJson(null, "Done.").ok)
    }

    @Test fun linkPageUrlCarriesRef() {
        assertTrue(linkPageUrl("nonce1", "abc123").contains("ref=abc123"))
        assertFalse(linkPageUrl("nonce1", "a!").contains("ref="))
        assertFalse(linkPageUrl("nonce1").contains("ref="))
    }
}
