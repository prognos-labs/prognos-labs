package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.model.SportsEventDto
import xyz.prognoslabs.app.model.SportsTeamDto
import xyz.prognoslabs.app.model.endlessShouldExpand
import xyz.prognoslabs.app.model.endlessShown
import xyz.prognoslabs.app.model.sportsLogoProxy
import xyz.prognoslabs.app.model.toSportsEvent

/** v1.1.81 link claim, endless lists, logo coverage. */
class V1181Test {
    private fun mainFile(p: String): String {
        val r = listOf(File("src/main"), File("app/src/main"), File("android-app/app/src/main"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }

    @Test fun versionIs1181Code91() {
        assertEquals("1.1.81", BuildConfig.VERSION_NAME)
        assertEquals(91, BuildConfig.VERSION_CODE)
    }

    @Test fun gradleVersionMatchesBuildConfig() {
        // CI358: 34 historical version tests pinned the old
        // versionName literal in build.gradle.kts and failed
        // together on the v1.1.81 bump. They now derive the
        // expected gradle lines from BuildConfig, the single
        // source. This test pins that consistency directly.
        // Literal 1.1.81 pins elsewhere are named release
        // pins, intentional, out of scope for CI358.
        val r = listOf(
            File("build.gradle.kts"),
            File("app/build.gradle.kts"),
            File("android-app/app/build.gradle.kts")
        )
        val gradle = r.first {
            it.exists() && it.readText().contains("versionName = \"")
        }.readText()
        assertTrue(gradle.contains(
            "versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains(
            "versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    @Test fun linkClaimPollWired() {
        val api = mainFile("java/xyz/prognoslabs/app/data/TradingApi.kt")
        val vm = mainFile("java/xyz/prognoslabs/app/ui/AppViewModel.kt")
        assertTrue(api.contains("\"link_claim\""))
        assertTrue(api.contains("claimLinkSession"))
        assertTrue(vm.contains("fun pollLinkClaim()"))
        assertTrue(vm.contains("finishWalletLink(address, session)"))
    }

    @Test fun noShowMoreButton() {
        val screens = mainFile("java/xyz/prognoslabs/app/ui/Screens.kt")
        assertFalse(screens.contains("Text(\"Show more\""))
        assertFalse(screens.contains("\"Show more ("))
        assertTrue(screens.contains("endlessShown"))
        // CI354/355: expansion is visibility driven, never a
        // composition effect on the last row.
        assertTrue(screens.contains("onGloballyPositioned"))
        assertTrue(screens.contains("endlessShouldExpand"))
        // CI356: findRootCoordinates is a public extension in
        // androidx.compose.ui.layout, Compose BOM 2024.09.00,
        // non-null return, runCatching guards both call sites.
        // Without its import main compile fails and test
        // compile cascades into unresolved references.
        assertTrue(Regex(
            "^import androidx\\.compose\\.ui\\.layout\\.findRootCoordinates$",
            RegexOption.MULTILINE).containsMatchIn(screens))
        assertEquals(2, Regex("findRootCoordinates\\(")
            .findAll(screens).count())
        assertFalse(screens.contains("LaunchedEffect(shown, visible.size)"))
        assertFalse(screens.contains("LaunchedEffect(shownCount, shown.size)"))
    }

    @Test fun endlessShownCapsAtTotal() {
        assertEquals(24, endlessShown(12, 100, 12))
        assertEquals(100, endlessShown(96, 100, 12))
    }

    @Test fun endlessExpandsOnlyNearViewport() {
        // Last row far below the fold: no expansion, however
        // many rows remain. This is the CI354/355 hang class.
        assertFalse(endlessShouldExpand(5000f, 844))
        assertFalse(endlessShouldExpand(1244f, 844))
        // Near or inside the viewport: expand one page.
        assertTrue(endlessShouldExpand(1243f, 844))
        assertTrue(endlessShouldExpand(800f, 844))
        assertTrue(endlessShouldExpand(-200f, 844))
        // No viewport measured yet: never expand.
        assertFalse(endlessShouldExpand(0f, 0))
    }

    @Test fun gradleTestTimeoutUsesImportedDuration() {
        // CI357: java.time.Duration fully qualified does not
        // resolve in app/build.gradle.kts, because the java
        // extension accessor shadows the java package there.
        // Duration must stay imported and unqualified.
        val r = listOf(
            File("build.gradle.kts"),
            File("app/build.gradle.kts"),
            File("android-app/app/build.gradle.kts")
        )
        // Bare build.gradle.kts is the app script from the
        // module dir, but the root script from android-app/.
        // Pick the candidate that carries the timeout block.
        val gradle = r.first {
            it.exists() && it.readText().contains("timeout.set(")
        }.readText()
        assertTrue(Regex(
            "^import java\\.time\\.Duration$",
            RegexOption.MULTILINE).containsMatchIn(gradle))
        assertTrue(gradle.contains(
            "timeout.set(Duration.ofMinutes(12))"))
        assertFalse(gradle.contains("java.time.Duration.ofMinutes"))
    }

    @Test fun uploadHostLogoAndEventFallback() {
        val upload = "https://polymarket-upload.s3.us-east-2.amazonaws.com/team_logos/soccer/elc/a.png"
        assertTrue(sportsLogoProxy(upload).contains("team_logo"))
        assertEquals("", sportsLogoProxy(upload.replace("/team_logos/", "/other/")))
        val event = SportsEventDto(
            eventId = "e1", title = "A vs B",
            teams = listOf(
                SportsTeamDto(name = "A", logo = null),
                SportsTeamDto(name = "B", logo = upload)
            ),
            image = "https://gimg2.staticimgs.com/prediction/event/poly-image/prod/ev.png"
        ).toSportsEvent()
        assertTrue(event!!.teamsUi[0].logo.contains("team_logo"))
        assertTrue(event.teamsUi[1].logo.contains("team_logo"))
    }
}
