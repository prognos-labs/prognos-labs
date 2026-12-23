package xyz.prognoslabs.app

import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.BoardMe
import xyz.prognoslabs.app.data.assetCodeForMarketTitle
import xyz.prognoslabs.app.data.avatarInitialForName
import xyz.prognoslabs.app.data.avatarPastelIndex
import xyz.prognoslabs.app.data.boardUpdatedText
import xyz.prognoslabs.app.data.fmtUsdWhole
import xyz.prognoslabs.app.data.formatPnl
import xyz.prognoslabs.app.data.formatPnlPct
import xyz.prognoslabs.app.data.boardDisplayName
import xyz.prognoslabs.app.data.handleForName
import xyz.prognoslabs.app.data.leaderboardFromJson
import xyz.prognoslabs.app.data.ownStandingText
import xyz.prognoslabs.app.data.parseCreatedAt
import xyz.prognoslabs.app.data.pointsDeltaText
import xyz.prognoslabs.app.data.pointsFromJson
import xyz.prognoslabs.app.data.pointsProgressFraction
import xyz.prognoslabs.app.data.pointsTotalText
import xyz.prognoslabs.app.data.profileLinkFromJson
import xyz.prognoslabs.app.data.recentPointDateText
import xyz.prognoslabs.app.data.tradingSinceText

/**
 * v1.1.51: Prognos Points and the Daily PnL board (variant A).
 * The server contract is fixed: leaderboard, points and
 * profile_link on api.php. These tests pin the parsers and the
 * display rules the board depends on: tied ranks keep their
 * pill, the reader row keeps its mark, a missing percentage
 * shows nothing instead of a guess, and the own-standing line
 * only speaks when the reader is outside the top rows.
 */
class V1151PointsTest {

    private fun json(raw: String) = JsonParser.parseString(raw).asJsonObject

    private fun mainRoot(): File {
        val cwd = System.getProperty("user.dir") ?: "."
        return listOf(
            File("src/main"),
            File("app/src/main"),
            File("$cwd/src/main"),
            File("$cwd/app/src/main")
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cannot find src/main from $cwd")
    }

    private fun readSource(relative: String): String {
        val f = File(mainRoot(), relative)
        assertTrue("Missing source file $relative", f.isFile)
        return f.readText()
    }

    @Test
    fun versionIs1151() {
        assertEquals(73, BuildConfig.VERSION_CODE)
        assertEquals("1.1.63", BuildConfig.VERSION_NAME)
    }

    @Test
    fun leaderboardParsesTiedYouAndNullPct() {
        val data = leaderboardFromJson(
            json(
                """
                {"ok":true,"day":"2026-12-08","updated_at":1796730060,"empty":false,
                 "winners":[
                   {"rank":1,"name":"Northline","pnl":84.20,"pnl_pct":18.4,"tied":false,"you":false},
                   {"rank":3,"name":"Quiet Bid","pnl":42.10,"pnl_pct":9.6,"tied":true,"you":false},
                   {"rank":3,"name":"Samuel O","pnl":42.10,"pnl_pct":null,"tied":true,"you":false},
                   {"rank":5,"name":"Daniel O","pnl":28.40,"pnl_pct":6.2,"tied":false,"you":true}],
                 "losers":[
                   {"rank":1,"name":"David K","pnl":-52.30,"pnl_pct":-14.2,"tied":false,"you":false}],
                 "me":{"pnl":28.40,"pnl_pct":6.2,"rank":5,"side":"winners","in_top":true}}
                """.trimIndent()
            )
        )
        assertNotNull(data)
        data!!
        assertEquals("2026-12-08", data.day)
        assertEquals(1796730060L, data.updatedAtEpochSec)
        assertFalse(data.empty)
        assertEquals(4, data.winners.size)
        assertEquals(1, data.losers.size)
        // Tied traders share the rank and both carry the mark.
        assertEquals(3, data.winners[1].rank)
        assertEquals(3, data.winners[2].rank)
        assertTrue(data.winners[1].tied)
        assertTrue(data.winners[2].tied)
        assertFalse(data.winners[0].tied)
        // A null percentage stays null: no guessed percent.
        assertNull(data.winners[2].pnlPct)
        assertEquals(9.6, data.winners[1].pnlPct!!, 0.001)
        // The reader row is marked, and only that row.
        assertTrue(data.winners[3].you)
        assertEquals(1, (data.winners + data.losers).count { it.you })
        assertEquals(-52.30, data.losers[0].pnl, 0.001)
        assertNotNull(data.me)
        assertTrue(data.me!!.inTop)
        assertEquals(5, data.me.rank)
        assertEquals("winners", data.me.side)
    }

    @Test
    fun leaderboardEmptyAndBadReplies() {
        val empty = leaderboardFromJson(
            json("""{"ok":true,"day":"2026-12-08","updated_at":1796730060,"empty":true,"winners":[],"losers":[],"me":null}""")
        )
        assertNotNull(empty)
        assertTrue(empty!!.empty)
        assertNull(empty.me)
        // No rows at all reads as empty even without the flag.
        val noRows = leaderboardFromJson(json("""{"ok":true,"winners":[],"losers":[]}"""))
        assertTrue(noRows!!.empty)
        // A not-ok reply and a missing reply are failures, never a board.
        assertNull(leaderboardFromJson(json("""{"ok":false,"error":"no"}""")))
        assertNull(leaderboardFromJson(null))
        // A row with no money figure is dropped, not guessed.
        val dropped = leaderboardFromJson(
            json("""{"ok":true,"winners":[{"rank":1,"name":"No Figure"}],"losers":[]}""")
        )
        assertEquals(0, dropped!!.winners.size)
        assertTrue(dropped.empty)
    }

    @Test
    fun pointsParseTheContract() {
        val data = pointsFromJson(
            json(
                """
                {"ok":true,"points_total":128,"carry_usdt":"4.00","to_go_usdt":"6.00",
                 "traded_total":"1284.00","filled_trades":47,"points_this_week":14,
                 "recent":[
                   {"market_title":"Bitcoin up in 5 min","side":"UP","amount":"25.00","points_delta":2,"at":1796729880},
                   {"market_title":"Solana up in 5 min","side":"DOWN","amount":"15.00","points_delta":1,"at":1796641080}]}
                """.trimIndent()
            )
        )
        assertNotNull(data)
        data!!
        assertEquals(128, data.pointsTotal)
        assertEquals("4.00", data.carryUsdt)
        assertEquals("6.00", data.toGoUsdt)
        assertEquals("1284.00", data.tradedTotal)
        assertEquals(47, data.filledTrades)
        assertEquals(14, data.pointsThisWeek)
        assertEquals(2, data.recent.size)
        assertEquals("Bitcoin up in 5 min", data.recent[0].marketTitle)
        assertEquals("25.00", data.recent[0].amount)
        assertEquals(2, data.recent[0].pointsDelta)
        assertEquals(1796729880L, data.recent[0].atEpochSec)
        assertNull(pointsFromJson(json("""{"ok":false}""")))
        assertNull(pointsFromJson(null))
    }

    @Test
    fun profileLinkParsesNameAndCreated() {
        val linked = profileLinkFromJson(json("""{"ok":true,"name":"Daniel O"}"""))
        assertEquals("Daniel O", linked!!.name)
        assertNull(linked.createdAtEpochSec)
        val withCreated = profileLinkFromJson(
            json("""{"ok":true,"name":"Daniel O","created_at":1796083200}""")
        )
        assertEquals(1796083200L, withCreated!!.createdAtEpochSec)
        assertNull(profileLinkFromJson(json("""{"ok":false}""")))
    }

    @Test
    fun handlesFollowTheSlugRule() {
        assertEquals("@danielo", handleForName("Daniel O"))
        assertEquals("@northline", handleForName("Northline"))
        assertEquals("@kemi123", handleForName("Kemi 123"))
        assertEquals("@trader", handleForName(""))
        assertEquals("@trader", handleForName(null))
        assertEquals("@trader", handleForName("!!!"))
        // At most 15 slug characters.
        assertEquals("@abcdefghijklmno", handleForName("Abcdefghijklmnopqrstuvwxyz"))
        assertEquals("D", avatarInitialForName("Daniel O"))
        assertEquals("T", avatarInitialForName(""))
    }

    @Test
    fun boardNamesMatchTheWebsiteRule() {
        // Spaced account names show as entered, single tokens gain @.
        assertEquals("Daniel O", boardDisplayName("Daniel O"))
        assertEquals("Trader AB12", boardDisplayName("Trader AB12"))
        assertEquals("@northline", boardDisplayName("northline"))
        // Case is kept as entered, exactly as the website renders it.
        assertEquals("@Northline", boardDisplayName("Northline"))
        assertEquals("@samuel_o", boardDisplayName("@samuel_o"))
        assertEquals("@trader", boardDisplayName(""))
        assertEquals("@trader", boardDisplayName(null))
        assertEquals("Kemi Trades", boardDisplayName("  Kemi   Trades "))
    }

    @Test
    fun avatarPastelIsDeterministic() {
        val first = avatarPastelIndex("Northline", 8)
        assertEquals(first, avatarPastelIndex("Northline", 8))
        assertTrue(first in 0..7)
        assertEquals(0, avatarPastelIndex("Northline", 0))
    }

    @Test
    fun pnlFiguresCarryTheirSign() {
        assertEquals("+$84.20", formatPnl(84.2))
        assertEquals("-$52.30", formatPnl(-52.3))
        assertEquals("$0.00", formatPnl(0.0))
        assertEquals("+$1,284.50", formatPnl(1284.5))
        assertEquals("+18.4%", formatPnlPct(18.4))
        assertEquals("-14.2%", formatPnlPct(-14.2))
        // No percentage from the server means no percentage on screen.
        assertEquals("", formatPnlPct(null))
    }

    @Test
    fun ownStandingSpeaksOnlyOutsideTheTopRows() {
        val outside = BoardMe(pnl = 12.5, pnlPct = 3.1, rank = 9, side = "winners", inTop = false)
        assertEquals("Your day: +$12.50 (+3.1%) · Rank 9", ownStandingText(outside))
        val outsideNoPct = BoardMe(pnl = -8.0, pnlPct = null, rank = 7, side = "losers", inTop = false)
        assertEquals("Your day: -$8.00 · Rank 7", ownStandingText(outsideNoPct))
        // In the top rows the highlighted row already says it.
        assertNull(ownStandingText(outside.copy(inTop = true)))
        // No rank means nothing true to say.
        assertNull(ownStandingText(outside.copy(rank = null)))
        assertNull(ownStandingText(null))
    }

    @Test
    fun pointsWordsAndFigures() {
        assertEquals("+1 pt", pointsDeltaText(1))
        assertEquals("+2 pts", pointsDeltaText(2))
        assertEquals("+0 pts", pointsDeltaText(0))
        assertEquals("1 point", pointsTotalText(1))
        assertEquals("128 points", pointsTotalText(128))
        assertEquals("$4", fmtUsdWhole("4.00"))
        assertEquals("$6", fmtUsdWhole("6.00"))
        assertEquals("$1,284", fmtUsdWhole("1284.00"))
        assertEquals("$4.50", fmtUsdWhole("4.50"))
        assertEquals("$25", fmtUsdWhole("25.00"))
        assertEquals("$0", fmtUsdWhole("not a figure"))
    }

    @Test
    fun carryProgressFillsTowardsTheNextPoint() {
        assertEquals(0.4f, pointsProgressFraction("4.00", "6.00"), 0.001f)
        assertEquals(0f, pointsProgressFraction("0.00", "10.00"), 0.001f)
        assertEquals(1f, pointsProgressFraction("10.00", "0.00"), 0.001f)
        assertEquals(0f, pointsProgressFraction("bad", "bad"), 0.001f)
    }

    @Test
    fun boardTimesReadInLagosTime() {
        // 1796730060 is 2026-12-08 11:41 UTC, 12:41 in Lagos.
        assertEquals("Updated 12:41", boardUpdatedText(1796730060L))
        assertNull(boardUpdatedText(null))
        // 1796729880 is 2026-12-08 11:38 UTC, 12:38 in Lagos.
        assertEquals("8 Dec, 12:38", recentPointDateText(1796729880L))
        assertEquals("", recentPointDateText(null))
        assertEquals("Trading since December 2026", tradingSinceText(1796083200L))
        assertNull(tradingSinceText(null))
        assertNull(tradingSinceText(0L))
    }

    @Test
    fun createdAtReadsEveryServerShape() {
        assertEquals(1796083200L, parseCreatedAt("1796083200"))
        assertEquals(1796083200L, parseCreatedAt("1796083200000"))
        assertEquals(1796083200L, parseCreatedAt("2026-12-01T00:00:00Z"))
        assertNotNull(parseCreatedAt("2026-12-01"))
        assertNull(parseCreatedAt(""))
        assertNull(parseCreatedAt(null))
        assertNull(parseCreatedAt("not a date"))
    }

    @Test
    fun marketTitlesNameTheirAsset() {
        assertEquals("BTC", assetCodeForMarketTitle("Bitcoin up in 5 min"))
        assertEquals("ETH", assetCodeForMarketTitle("Ethereum up in 5 min"))
        assertEquals("SOL", assetCodeForMarketTitle("Solana up in 5 min"))
        assertNull(assetCodeForMarketTitle("Will it rain tomorrow?"))
    }

    @Test
    fun screensCarryTheVariantACopy() {
        val screens = readSource("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("\"Prognos Points\""))
        assertTrue(screens.contains("\"Daily PnL\""))
        // v1.1.52: the Auto-refresh narration is removed; the
        // board header carries the quiet freshness line instead.
        assertFalse(screens.contains("\"Auto-refresh\""))
        assertTrue(screens.contains("\"Board may be out of date\""))
        assertTrue(screens.contains("\"WINNERS\""))
        assertTrue(screens.contains("\"LOSERS\""))
        assertTrue(screens.contains("Top 5 today"))
        assertTrue(screens.contains("Largest loss first"))
        assertTrue(screens.contains("No trades yet today. The board opens with the first settled trade."))
        // v1.1.52: shortened explainer, same line count.
        assertTrue(screens.contains("Daily PnL, Lagos day. Refreshes as trades settle."))
        assertTrue(screens.contains("Tied traders share a rank. First to the figure is listed first."))
        assertTrue(screens.contains("\"PROGNOS POINTS\""))
        assertTrue(screens.contains("Your trades: 1 point for every $10 filled."))
        assertTrue(screens.contains("Your trades: 1 point for every $10 filled."))
        assertTrue(screens.contains("traded towards your next point"))
        assertTrue(screens.contains("Part amounts carry over."))
        assertTrue(screens.contains("\"TRADED IN TOTAL\""))
        assertTrue(screens.contains("\"FILLED TRADES\""))
        assertTrue(screens.contains("\"POINTS THIS WEEK\""))
        assertTrue(screens.contains("\"RECENT POINTS\""))
        assertTrue(screens.contains("Filled trades only"))
        assertTrue(screens.contains("Points are earned on filled trades only. An order that does not fill earns nothing."))
    }

    @Test
    fun newCopyHasNoDashesOrBrokerWording() {
        val screens = readSource("java/xyz/prognoslabs/app/ui/Screens.kt")
        val boardStart = screens.indexOf("fun PointsRow(")
        val boardEnd = screens.indexOf("fun MarketsScreen(")
        assertTrue(boardStart >= 0 && boardEnd > boardStart)
        val board = screens.substring(boardStart, boardEnd)
        assertFalse("Board copy must not use an em dash", board.contains("—"))
        assertFalse("Board copy must not use an en dash", board.contains("–"))
        assertFalse("Board copy must not name the broker", board.contains("Gate"))
        val profileStart = screens.indexOf("fun ProfilePointsSection(")
        val profileEnd = screens.indexOf("fun SettingsScreen(")
        assertTrue(profileStart >= 0 && profileEnd > profileStart)
        val profile = screens.substring(profileStart, profileEnd)
        assertFalse("Profile copy must not use an em dash", profile.contains("—"))
        assertFalse("Profile copy must not use an en dash", profile.contains("–"))
        assertFalse("Profile copy must not name the broker", profile.contains("Gate"))
    }

    @Test
    fun viewModelWiresTheBoardCadenceAndProfileLink() {
        val vm = readSource("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        // The board rides the 30s home refresh.
        assertTrue(vm.contains("refreshLeaderboardAndPoints()"))
        // Screen entry refreshes too.
        assertTrue(vm.contains("fun onDashboardEntered()"))
        assertTrue(vm.contains("fun onProfileEntered()"))
        // The profile link is throttled to once per pair.
        assertTrue(vm.contains("profileLinkKey"))
        assertTrue(vm.contains("fun maybeProfileLink()"))
    }

    @Test
    fun tradingApiDeclaresTheThreeEndpoints() {
        val api = readSource("java/xyz/prognoslabs/app/data/TradingApi.kt")
        assertTrue(api.contains("\"leaderboard\""))
        assertTrue(api.contains("\"points\""))
        assertTrue(api.contains("\"profile_link\""))
        assertTrue(api.contains("fun leaderboardFromJson"))
        assertTrue(api.contains("fun pointsFromJson"))
        assertTrue(api.contains("fun profileLinkFromJson"))
    }
}
