package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.MarketCategory
import xyz.prognoslabs.app.data.TradingLock
import xyz.prognoslabs.app.data.fmtCents
import xyz.prognoslabs.app.data.fmtMultiplier
import xyz.prognoslabs.app.data.nonEmptyOrCached
import xyz.prognoslabs.app.model.SportsEventDto
import xyz.prognoslabs.app.model.SportsMarketDto
import xyz.prognoslabs.app.model.SportsOutcomeDto
import xyz.prognoslabs.app.model.sportsAllowedType
import xyz.prognoslabs.app.model.toSportsEvent
import xyz.prognoslabs.app.model.toSportsMarket

class V1153SportsTest {

    @Test
    fun multiplierIsOneOverPrice() {
        assertEquals("1.85x", fmtMultiplier(0.54))
        assertEquals("1.04x", fmtMultiplier(0.96))
        assertEquals("25.00x", fmtMultiplier(0.04))
        assertEquals("1.00x", fmtMultiplier(1.0))
    }

    @Test
    fun multiplierIsNullWithoutUsablePrice() {
        assertNull(fmtMultiplier(null))
        assertNull(fmtMultiplier(0.0))
        assertNull(fmtMultiplier(-0.5))
        assertNull(fmtMultiplier(1.5))
        assertNull(fmtMultiplier(Double.NaN))
    }

    @Test
    fun centsShowChance() {
        assertEquals("54c", fmtCents(0.54))
        assertEquals("96c", fmtCents(0.96))
        assertEquals("4c", fmtCents(0.04))
        assertNull(fmtCents(null))
        assertNull(fmtCents(1.5))
    }

    @Test
    fun categoryDefaultsToCrypto() {
        assertEquals(MarketCategory.CRYPTO, MarketCategory.fromCode(null))
        assertEquals(MarketCategory.CRYPTO, MarketCategory.fromCode(""))
        assertEquals(MarketCategory.CRYPTO, MarketCategory.fromCode("unknown"))
        assertEquals(MarketCategory.CRYPTO, MarketCategory.fromCode("crypto"))
        assertEquals(MarketCategory.SPORTS, MarketCategory.fromCode("sports"))
    }

    @Test
    fun emptyReplyNeverReplacesCache() {
        val cached = listOf("a", "b")
        assertEquals(cached, nonEmptyOrCached(emptyList(), cached))
        assertEquals(listOf("c"), nonEmptyOrCached(listOf("c"), cached))
        assertTrue(nonEmptyOrCached(emptyList<String>(), null).isEmpty())
    }

    @Test
    fun sportsTradingIsOff() {
        assertEquals(false, TradingLock.sportsTradingOpen)
    }

    @Test
    fun onlyMoneylineAndTotalsAreAllowed() {
        assertTrue(sportsAllowedType("moneyline"))
        assertTrue(sportsAllowedType("child_moneyline"))
        assertTrue(sportsAllowedType("totals"))
        assertEquals(false, sportsAllowedType("map_handicap"))
        assertEquals(false, sportsAllowedType("corners"))
        assertEquals(false, sportsAllowedType(null))
    }

    @Test
    fun yesMarketShowsOneRowAtAsk() {
        val dto = SportsMarketDto(
            marketId = "m1",
            eventId = "ge_1",
            groupItemTitle = "Bayern",
            sportsMarketType = "moneyline",
            bestBid = 0.76,
            bestAsk = 0.79,
            outcomes = listOf(
                SportsOutcomeDto(outcome = "Yes"),
                SportsOutcomeDto(outcome = "No")
            )
        )
        val market = dto.toSportsMarket()
        assertEquals(1, market?.rows?.size)
        assertEquals("Bayern", market?.rows?.first()?.label)
        assertEquals(0.79, market?.rows?.first()?.price ?: 0.0, 0.0001)
    }

    @Test
    fun twoOutcomeMarketShowsBidThenAsk() {
        val dto = SportsMarketDto(
            marketId = "m2",
            eventId = "ge_2",
            groupItemTitle = "Game 1 Winner",
            sportsMarketType = "child_moneyline",
            bestBid = 0.04,
            bestAsk = 0.96,
            outcomes = listOf(
                SportsOutcomeDto(outcome = "Team Falcons"),
                SportsOutcomeDto(outcome = "Gen.G")
            )
        )
        val market = dto.toSportsMarket()
        assertEquals(2, market?.rows?.size)
        assertEquals(0.04, market?.rows?.get(0)?.price ?: 0.0, 0.0001)
        assertEquals(0.96, market?.rows?.get(1)?.price ?: 0.0, 0.0001)
    }

    @Test
    fun droppedTypeAndMissingFieldsDoNotCrash() {
        val dropped = SportsMarketDto(sportsMarketType = "corners")
        assertNull(dropped.toSportsMarket())
        val empty = SportsMarketDto()
        assertNull(empty.toSportsMarket())
        assertNull(SportsEventDto().toSportsEvent())
        val event = SportsEventDto(
            eventId = "ge_3",
            title = mapOf("en" to "Rocket League"),
            live = true
        ).toSportsEvent()
        assertEquals("ge_3", event?.id)
        assertEquals("Rocket League", event?.title)
        assertEquals(true, event?.live)
    }
}
