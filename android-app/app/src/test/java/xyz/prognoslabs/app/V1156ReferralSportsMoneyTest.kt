package xyz.prognoslabs.app

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.TradeSide
import xyz.prognoslabs.app.data.buildCancelOrderBody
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
import xyz.prognoslabs.app.model.sportsPayout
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
        assertTrue(data.traded.contains("2"))
        assertTrue(data.referredVolume.contains("250"))
        assertEquals(7, data.referralPoints)
        assertEquals(listOf("0x12...ab", "0x34...cd"), data.recent)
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
            accepting: Boolean = true, end: Long = now + 3600, id: String = "m1"
        ) = SportsMarket(id, "e1", "Match", type, closed, listOf(row), accepting, end)
        assertTrue(sportsTradeable(market(), row, now))
        assertTrue(sportsTradeable(market("child_moneyline"), row, now))
        assertTrue(sportsTradeable(market("totals"), row, now))
        assertFalse(sportsTradeable(market("spreads"), row, now))
        assertFalse(sportsTradeable(market(closed = true), row, now))
        assertFalse(sportsTradeable(market(accepting = false), row, now))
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
        assertEquals("c1", buildClaimBody("0xabc", "sess", "c1")["claim_id"])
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
        val claims = claimsFromJson(json("""{"claims":[{"claim_id":"c1","title":"Home win","amount":12.5,"status":"available"},{"id":"c2","amount":3,"status":"processing"}]}"""))
        assertEquals(2, claims.size)
        assertTrue(claims[0].claimable)
        assertTrue(claims[0].amount.contains("12"))
        assertFalse(claims[1].claimable)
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
