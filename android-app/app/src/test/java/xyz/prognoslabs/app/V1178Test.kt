package xyz.prognoslabs.app

import com.google.gson.Gson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.cryptoMarkets
import xyz.prognoslabs.app.data.isLiveMarket
import xyz.prognoslabs.app.data.isUpcomingMarket
import xyz.prognoslabs.app.model.ChartResponse
import xyz.prognoslabs.app.model.Market
import xyz.prognoslabs.app.model.MarketsResponse
import xyz.prognoslabs.app.model.Outcome
import xyz.prognoslabs.app.model.TagDto
import xyz.prognoslabs.app.model.toMarket
import xyz.prognoslabs.app.ui.chartXFraction
import xyz.prognoslabs.app.ui.priceAboveWinLine

/**
 * v1.1.79, real time chart audit 2026-12-28. Live shapes:
 * the server list carried ended windows still marked active
 * and the next windows mixed in with the open one, so the
 * app showed closed and not yet open markets as live. The
 * chart drew nothing for one point, spaced points by order
 * not time, and read Average as if it were the win basis.
 */
class V1178Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    // 2026-12-28 07:02 UTC, the audit check time.
    private val now = 1798441320L

    private fun market(
        id: String,
        end: Long,
        state: String? = null,
        windowStart: Long = 0L,
        acceptingOrders: Boolean? = null,
        tags: List<TagDto> = listOf(TagDto(slug = "bitcoin"))
    ) = Market(
        id = id, question = "Bitcoin Up or Down - 5 min",
        status = "active", closed = false,
        start = 0L, end = end, volume = null, vol24 = null,
        last = null, bid = 0.999, ask = 1.0, p0 = 0.9995, p1 = 0.0005,
        outcomes = listOf(Outcome("Up", "t1"), Outcome("Down", "t2")),
        tags = tags, desc = "", winOutcome = null,
        state = state, windowStart = windowStart,
        acceptingOrders = acceptingOrders
    )

    @Test
    fun endedActiveMarketIsNotLive() {
        // Live shape: ended 108 seconds ago, still active,
        // closed false, bid 0.999 ask 1.
        val ended = market("ended", end = now - 108)
        assertFalse(isLiveMarket(ended, now))
        assertTrue(cryptoMarkets(listOf(ended), now).isEmpty())
    }

    @Test
    fun upcomingWindowIsNotLiveAndReadsOpensSoon() {
        // Next 5 minute window: starts in 180 seconds.
        val next = market("next", end = now + 480)
        assertFalse(isLiveMarket(next, now))
        assertTrue(isUpcomingMarket(next, now))
        assertEquals("OPENS SOON", next.statusLabel(now))
        assertTrue(cryptoMarkets(listOf(next), now).isEmpty())
    }

    @Test
    fun openWindowStaysLive() {
        val open = market("open", end = now + 180)
        assertTrue(isLiveMarket(open, now))
        assertEquals("OPEN", open.statusLabel(now))
        assertEquals(listOf("open"), cryptoMarkets(listOf(open), now).map { it.id })
    }

    @Test
    fun serverStateAndWindowStartWinOverTagGuess() {
        val upcoming = market(
            "srv", end = now + 900, state = "upcoming",
            windowStart = now + 600, acceptingOrders = false
        )
        assertFalse(isLiveMarket(upcoming, now))
        assertEquals("OPENS SOON", upcoming.statusLabel(now))
        assertEquals(false, upcoming.acceptingOrders)
        val open = market(
            "srv2", end = now + 900, state = "open",
            windowStart = now - 600, acceptingOrders = true
        )
        assertTrue(isLiveMarket(open, now))
        assertEquals(true, open.acceptingOrders)
    }

    @Test
    fun isUpcomingEdgeCases() {
        // Server state alone, no window start sent.
        assertTrue(market("a", end = now + 900, state = "upcoming").isUpcoming(now))
        // Window start alone, no state sent.
        assertTrue(market("b", end = now + 900, windowStart = now + 1).isUpcoming(now))
        // Start exactly now: the window is open.
        assertFalse(market("c", end = now + 300, windowStart = now).isUpcoming(now))
        assertTrue(isLiveMarket(market("c", end = now + 300, windowStart = now), now))
        // State open with a future start still reads upcoming:
        // the known start wins over a stale state word.
        assertTrue(
            market("d", end = now + 900, state = "open", windowStart = now + 600)
                .isUpcoming(now)
        )
    }

    @Test
    fun unknownWindowNeverHidesAMarket() {
        val unknown = Market(
            id = "u", question = "Will it rain tomorrow?",
            status = "active", closed = false,
            start = 0L, end = now + 86400, volume = null, vol24 = null,
            last = null, bid = 0.4, ask = 0.42, p0 = 0.41, p1 = 0.59,
            outcomes = listOf(Outcome("Yes", "t1"), Outcome("No", "t2")),
            tags = emptyList(), desc = "", winOutcome = null
        )
        assertTrue(isLiveMarket(unknown, now))
        assertNull(unknown.acceptingOrders)
    }

    @Test
    fun marketsReplyParsesStateWindowStartAcceptingOrders() {
        val json = """
            {"server_time":1798441320,"last_updated":1798441300,"items":[
              {"market_id":"ge_1","question":{"en":"Bitcoin Up or Down - 5 min"},
               "status":"active","closed":false,"end_date":1798441800,
               "state":"upcoming","window_start":1798441500,
               "accepting_orders":false,
               "tags":[{"slug":"bitcoin"}],
               "outcomes":[{"outcome":{"en":"Up"},"token_id":"t1"},
                           {"outcome":{"en":"Down"},"token_id":"t2"}]},
              {"market_id":"ge_2","question":{"en":"Bitcoin Up or Down - 5 min"},
               "status":"active","closed":false,"end_date":1798441500,
               "tags":[{"slug":"bitcoin"}],
               "outcomes":[{"outcome":{"en":"Up"},"token_id":"t1"},
                           {"outcome":{"en":"Down"},"token_id":"t2"}]}
            ]}
        """.trimIndent()
        val reply = Gson().fromJson(json, MarketsResponse::class.java)
        assertEquals(1798441320L, reply.serverTime)
        val first = reply.items!![0].toMarket()!!
        assertEquals("upcoming", first.state)
        assertEquals(1798441500L, first.windowStart)
        assertEquals(false, first.acceptingOrders)
        assertFalse(isLiveMarket(first, now))
        // No accepting_orders in the reply: unknown, not true.
        val second = reply.items!![1].toMarket()!!
        assertNull(second.acceptingOrders)
        assertTrue(isLiveMarket(second, now))
    }

    @Test
    fun chartReplyParsesLiveTickFields() {
        val json = """
            {"available":true,"market_id":"ge_1624499_8068394",
             "win_start":1798441200,"win_end":1798441500,
             "started":true,"ended":false,"line":48409.17,
             "current":48434.94,"average":48422.055,
             "live_at":1798441333,"live_price":48440.5,
             "source":"coinbase_spot",
             "resolution_source":"chainlink_twap_60s",
             "server_time":1798441333,"line_label":"start_reference",
             "points":[[1798441200,48409.17],[1798441260,48434.94],
                       [1798441333,48440.5]]}
        """.trimIndent()
        val chart = Gson().fromJson(json, ChartResponse::class.java)
        assertEquals(1798441333L, chart.liveAt)
        assertEquals(48440.5, chart.livePrice!!, 0.001)
        assertEquals("coinbase_spot", chart.source)
        assertEquals("chainlink_twap_60s", chart.resolutionSource)
        // The live tick is the last point and moves the price.
        assertEquals(48440.5, chart.points!!.last()[1], 0.001)
    }

    @Test
    fun chartXFollowsTimeNotOrder() {
        // Minute points plus a tick 73 seconds after the last
        // minute point: x follows the clock.
        val first = 1798441200.0
        val last = 1798441333.0
        assertEquals(0f, chartXFraction(first, first, last), 0.001f)
        assertEquals(1f, chartXFraction(last, first, last), 0.001f)
        val mid = chartXFraction(1798441260.0, first, last)
        assertTrue(mid > 0.44f && mid < 0.46f)
        // One point sits in the middle and draws its dot.
        assertEquals(0.5f, chartXFraction(first, first, first), 0.001f)
    }

    @Test
    fun priceColourFollowsWinLine() {
        assertEquals(true, priceAboveWinLine(48434.94, 48409.17))
        assertEquals(false, priceAboveWinLine(48376.0, 48409.17))
        assertNull(priceAboveWinLine(48434.94, null))
        assertNull(priceAboveWinLine(null, 48409.17))
    }

    @Test
    fun chartDrawsOnePointDotAndDashedGreyWinLine() {
        val chart = mainFile("java/xyz/prognoslabs/app/ui/Chart.kt")
        assertFalse(chart.contains("if (valid.size < 2) return@Canvas"))
        assertTrue(chart.contains("drawCircle(priceColor"))
        assertTrue(chart.contains("color = grey"))
        assertTrue(chart.contains("chartXFraction(valid[i][0]"))
    }

    @Test
    fun chartLabelsPlainAndNoAverageWording() {
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertFalse(screens.contains("\"Average "))
        assertTrue(screens.contains("\"Win line "))
        assertTrue(screens.contains("\"Now "))
        assertTrue(screens.contains("\"Above the win line\""))
        assertTrue(screens.contains("\"Below the win line\""))
        assertTrue(screens.contains("\"Updated "))
        assertTrue(screens.contains("60 second average price at the start and the end"))
    }

    @Test
    fun versionPins() {
        assertEquals("1.1.79", BuildConfig.VERSION_NAME)
        assertEquals(89, BuildConfig.VERSION_CODE)
    }
}
