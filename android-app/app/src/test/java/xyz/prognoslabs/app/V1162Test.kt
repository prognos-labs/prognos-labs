package xyz.prognoslabs.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.isCryptoMarket
import xyz.prognoslabs.app.model.HeaderWalletState
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.SportsEvent
import xyz.prognoslabs.app.model.SportsMarket
import xyz.prognoslabs.app.model.SportsPriceRow
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.model.headerChipLabel
import xyz.prognoslabs.app.model.sportsEventIsLive
import xyz.prognoslabs.app.model.sportsEventVisible
import xyz.prognoslabs.app.model.sportsOpenMarkets
import xyz.prognoslabs.app.model.sportsStatusLabel
import xyz.prognoslabs.app.model.sportsTradeable

class V1162Test {
    private fun event(status: String, live: Boolean = true, ended: Boolean = false) = SportsEvent(
        id = "e1", title = "M15 Monastir: A vs B", teamNames = listOf("A", "B"),
        startSec = 1000, live = live, ended = ended, matchStatus = status
    )

    @Test fun versionIs1162() {
        assertEquals("1.1.62", BuildConfig.VERSION_NAME)
        assertEquals(72, BuildConfig.VERSION_CODE)
    }

    @Test fun rawStatusNeverShows() {
        assertEquals("Live", sportsStatusLabel(event("in_progress"), 2000))
        assertEquals("Starts soon", sportsStatusLabel(event("not_started", live = false), 2000))
        assertEquals("Closed", sportsStatusLabel(event("finished", ended = true), 2000))
        assertEquals(null, sportsStatusLabel(event("weird_status"), 2000))
    }

    @Test fun liveOnlyOpenStarted() {
        assertTrue(sportsEventIsLive(event("in_progress"), 2000))
        assertFalse(sportsEventIsLive(event("not_started"), 2000))
        assertFalse(sportsEventIsLive(event("in_progress", ended = true), 2000))
        assertFalse(sportsEventVisible(event("finished", ended = true)))
    }

    @Test fun closedSportsMarketsHiddenAndNotTradeable() {
        val row = SportsPriceRow("A", 0.5, "tok")
        val open = SportsMarket("m1", "e1", "Winner", "moneyline", false, listOf(row), true, 5000, true)
        val closed = open.copy(id = "m2", closed = true)
        val noOrders = open.copy(id = "m3", acceptingOrders = false)
        assertEquals(listOf(open, noOrders), sportsOpenMarkets(listOf(open, closed, noOrders), 2000))
        assertTrue(sportsTradeable(open, row, 2000))
        assertFalse(sportsTradeable(closed, row, 2000))
        assertFalse(sportsTradeable(noOrders, row, 2000))
    }

    @Test fun cryptoListHasNoFootball() {
        fun market(q: String, tags: List<TagDto>) = Market(
            id = q, question = q, status = "open", closed = false, start = 0, end = 5000,
            volume = null, vol24 = null, last = null, bid = 0.4, ask = 0.6,
            p0 = 0.5, p1 = 0.5, outcomes = listOf(Outcome("Up", "a"), Outcome("Down", "b")),
            tags = tags, desc = "", winOutcome = null
        )
        assertTrue(isCryptoMarket(market("Bitcoin Up or Down?", listOf(TagDto("bitcoin")))))
        assertFalse(isCryptoMarket(market("Will Sukhothai FC win on 2026-12-23?", emptyList())))
        assertFalse(isCryptoMarket(market("Team A vs Team B", listOf(TagDto("football")))))
    }

    @Test fun headerChipShort() {
        assertEquals("Connect", headerChipLabel(HeaderWalletState.Disconnected, null, null))
    }
}
