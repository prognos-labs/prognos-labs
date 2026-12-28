package xyz.prognoslabs.app

import com.google.gson.Gson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.model.SportsEventsResponse
import xyz.prognoslabs.app.model.sportsEventMatchesChip
import xyz.prognoslabs.app.model.sportsEventMatchesQuery
import xyz.prognoslabs.app.model.sportsEventsFromJson
import xyz.prognoslabs.app.model.sportsLogoAllowed
import xyz.prognoslabs.app.model.toSportsEvent

/** v1.1.80 sports logos and findability, live Dec 29 shape. */
class V1179Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    private val liveJson = """
    {"items":[{"event_id":"ge_1598293","slug":"ge_epl-tot-bri-2026-12-29",
    "title":{"en":"Tottenham Hotspur FC vs. Brighton & Hove Albion FC"},
    "active":true,"closed":false,"game_start_time":1798572600,
    "live":false,"ended":false,"match_status":"not_started",
    "tags":[{"slug":"sports"},{"slug":"soccer"},{"slug":"EPL"},{"slug":"premier-league"}],
    "teams":[
      {"name":{"en":"Tottenham Hotspur FC"},"alias":{"en":"Spurs"},"abbreviation":{"en":"TOT"},
       "logo":"https://gimg2.staticimgs.com/prediction/event/poly-image/prod/5a4f306bbfc31a02.png"},
      {"name":{"en":"Brighton & Hove Albion FC"},"alias":{"en":"Brighton"},"abbreviation":{"en":"BRI"},
       "logo":"https://gimg2.staticimgs.com/prediction/event/poly-image/prod/b790a7efc8ec9f76.png"}]}]}
    """.trimIndent()

    private fun event() = Gson().fromJson(liveJson, SportsEventsResponse::class.java)
        .items!!.first().toSportsEvent()!!

    @Test fun logoAndTagsParseFromLiveShape() {
        val e = event()
        assertEquals(2, e.teamsUi.size)
        assertEquals("Spurs", e.teamsUi[0].alias)
        assertTrue(e.teamLogos.all { sportsLogoAllowed(it) })
        assertTrue("soccer" in e.tags)
        assertTrue("premier-league" in e.tags)
    }

    @Test fun footballChipAndSearchHit() {
        val e = event()
        assertTrue(sportsEventMatchesChip(e, "Football"))
        assertFalse(sportsEventMatchesChip(e, "Tennis"))
        assertTrue(sportsEventMatchesQuery(e, "Spurs"))
        assertTrue(sportsEventMatchesQuery(e, "Premier League"))
        assertTrue(sportsEventMatchesQuery(e, "TOT"))
        assertFalse(sportsEventMatchesQuery(e, "Man City"))
    }

    @Test fun logoHostAllowlistAndBlankFallback() {
        assertTrue(sportsLogoAllowed("https://prognoslabs.xyz/api.php?action=team_logo&url=x"))
        assertFalse(sportsLogoAllowed("https://gimg2.staticimgs.com/x.png"))
        assertFalse(sportsLogoAllowed("http://gimg2.staticimgs.com/x.png"))
        assertFalse(sportsLogoAllowed("https://example.com/x.png"))
        assertFalse(sportsLogoAllowed(""))
        assertFalse(sportsLogoAllowed(null))
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("fun TeamLogo("))
        assertTrue(screens.contains("Text(initials"))
    }

    @Test fun oldCacheJsonStillLoads() {
        val old = """[{"id":"e1","title":"A vs B","teamNames":["A","B"],"startSec":1,
            "live":false,"ended":false,"matchStatus":"","closed":false,"active":true}]"""
        val loaded = sportsEventsFromJson(old)
        assertEquals(1, loaded.size)
        assertTrue(loaded[0].teamsUi.isEmpty())
        assertTrue(loaded[0].tags.isEmpty())
    }

    @Test fun explicitNullCacheListsLoad() {
        val old = """[{"id":"e1","title":"A vs B","teamNames":["A","B"],"startSec":1,
            "live":false,"ended":false,"matchStatus":"","closed":false,"active":true,
            "teamsUi":null,"tags":null}]"""
        val loaded = sportsEventsFromJson(old)
        assertEquals(1, loaded.size)
        assertTrue(loaded[0].teamsUi.isEmpty())
        assertTrue(loaded[0].tags.isEmpty())
    }

    @Test fun versionPins() {
        assertEquals("1.1.80", BuildConfig.VERSION_NAME)
        assertEquals(90, BuildConfig.VERSION_CODE)
    }
}
