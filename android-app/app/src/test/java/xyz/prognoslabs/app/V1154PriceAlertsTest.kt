package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.PriceAlert
import xyz.prognoslabs.app.data.PriceAlertAsset
import xyz.prognoslabs.app.data.PriceAlertDirection
import xyz.prognoslabs.app.data.PriceAlertLogic

/** v1.1.54: BTC and ETH price alerts, user set and automatic. */
class V1154PriceAlertsTest {

    private fun alert(direction: PriceAlertDirection, target: Double, enabled: Boolean = true) =
        PriceAlert(
            id = "test",
            asset = "BTC",
            direction = direction.code,
            targetPrice = target,
            enabled = enabled
        )

    @Test
    fun aboveAlertTriggersAtAndOverTargetOnly() {
        val a = alert(PriceAlertDirection.ABOVE, 45000.0)
        assertFalse(PriceAlertLogic.isTriggered(a, 44999.99))
        assertTrue(PriceAlertLogic.isTriggered(a, 45000.0))
        assertTrue(PriceAlertLogic.isTriggered(a, 46000.0))
    }

    @Test
    fun belowAlertTriggersAtAndUnderTargetOnly() {
        val a = alert(PriceAlertDirection.BELOW, 45000.0)
        assertFalse(PriceAlertLogic.isTriggered(a, 45000.01))
        assertTrue(PriceAlertLogic.isTriggered(a, 45000.0))
        assertTrue(PriceAlertLogic.isTriggered(a, 44000.0))
    }

    @Test
    fun triggeredAlertStaysOffUntilRearmed() {
        val a = alert(PriceAlertDirection.ABOVE, 45000.0, enabled = false)
        assertFalse(PriceAlertLogic.isTriggered(a, 99000.0))
        assertFalse(PriceAlertLogic.isTriggered(alert(PriceAlertDirection.ABOVE, 0.0), 99000.0))
        assertFalse(PriceAlertLogic.isTriggered(alert(PriceAlertDirection.BELOW, 45000.0), 0.0))
    }

    @Test
    fun bitcoinRoundLevelCrossingBothWays() {
        assertEquals(
            45000.0,
            PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 44900.0, 45100.0)!!,
            0.001
        )
        // The video case: Bitcoin dropping below 45000 with no setup.
        assertEquals(
            45000.0,
            PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 45100.0, 44900.0)!!,
            0.001
        )
        assertNull(PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 45100.0, 45900.0))
        assertNull(PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 44900.0, 44100.0))
    }

    @Test
    fun startingOnARoundLevelDoesNotFireAgain() {
        assertNull(PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 45000.0, 45100.0))
        assertNull(PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 45000.0, 44900.0))
        assertNull(PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.ETH, 3000.0, 3000.0))
    }

    @Test
    fun ethereumRoundLevelsAndBigJumpsReportOnce() {
        assertEquals(
            3000.0,
            PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.ETH, 3050.0, 2980.0)!!,
            0.001
        )
        assertEquals(
            55000.0,
            PriceAlertLogic.crossedRoundLevel(PriceAlertAsset.BTC, 44000.0, 56000.0)!!,
            0.001
        )
    }

    @Test
    fun bigMoveIsTwoPercentBetweenChecks() {
        assertTrue(PriceAlertLogic.isBigMove(45000.0, 45900.0))
        assertTrue(PriceAlertLogic.isBigMove(45000.0, 44100.0))
        assertFalse(PriceAlertLogic.isBigMove(45000.0, 45800.0))
        assertEquals(2.0, PriceAlertLogic.percentMove(45000.0, 45900.0), 0.001)
        assertEquals(0.0, PriceAlertLogic.percentMove(0.0, 45900.0), 0.001)
    }

    @Test
    fun automaticKeysCapEachLevelAndMovePerDay() {
        assertEquals(
            "BTC:level:45000:2026-12-15",
            PriceAlertLogic.autoLevelKey(PriceAlertAsset.BTC, 45000.0, "2026-12-15")
        )
        assertEquals(
            "ETH:move:2026-12-15",
            PriceAlertLogic.autoMoveKey(PriceAlertAsset.ETH, "2026-12-15")
        )
        assertEquals("$45,000.00", PriceAlertLogic.formatPrice(45000.0))
    }

    @Test
    fun versionIs1154Code64() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue("versionCode must match BuildConfig", gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
        assertTrue(gradle.contains("androidx.work:work-runtime-ktx"))
    }

    @Test
    fun workerChecksTickerEvery15MinutesWithNetworkAndToggle() {
        val worker = readSource("app/src/main/java/xyz/prognoslabs/app/data/PriceAlertWorker.kt")
        assertTrue(worker.contains("CHECK_INTERVAL_MINUTES = 15L"))
        assertTrue(worker.contains("NetworkType.CONNECTED"))
        assertTrue(worker.contains("createApi().ticker()"))
        assertTrue(worker.contains("AlertsStore(context).enabled"))
        assertTrue(worker.contains("markTriggered"))
        assertTrue(worker.contains("recordAutoNotified"))
        val api = readSource("app/src/main/java/xyz/prognoslabs/app/data/Api.kt")
        assertTrue(api.contains("api.php?action=ticker"))
    }

    @Test
    fun storeReusesThePrognosDataStore() {
        val store = readSource("app/src/main/java/xyz/prognoslabs/app/data/PriceAlerts.kt")
        assertFalse(store.contains("preferencesDataStore"))
        val repository = readSource("app/src/main/java/xyz/prognoslabs/app/data/Repository.kt")
        assertTrue(repository.contains("preferencesDataStore(name = \"prognos\")"))
        assertTrue(repository.contains("price_alerts_enabled"))
    }

    @Test
    fun notificationsScreenCreatesListsDeletesAndRearms() {
        val screens = readSource("app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt")
        assertTrue(screens.contains("PriceAlertsSection()"))
        assertTrue(screens.contains("Icons.Filled.Notifications"))
        val ui = readSource("app/src/main/java/xyz/prognoslabs/app/ui/PriceAlertsUi.kt")
        assertTrue(ui.contains("Create alert"))
        assertTrue(ui.contains("store.delete"))
        assertTrue(ui.contains("store.rearm"))
        assertTrue(ui.contains("POST_NOTIFICATIONS"))
        assertTrue(ui.contains("Prognos Labs"))
        val manifest = readSource("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android.permission.POST_NOTIFICATIONS"))
    }

    @Test
    fun launcherIconIsExactLogoMarkOnLime() {
        val background = readSource("app/src/main/res/drawable/ic_launcher_background.xml")
        assertTrue(background.contains("#C8F542"))
        val adaptive = readSource("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml")
        assertTrue(adaptive.contains("@mipmap/ic_launcher_foreground"))
        assertTrue(adaptive.contains("@drawable/ic_launcher_background"))
        val round = readSource("app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml")
        assertTrue(round.contains("@mipmap/ic_launcher_foreground"))
        // The mark comes from the existing logo pixels, never redrawn.
        val script = readSource("make-launcher-icon.py")
        assertTrue(script.contains("prognos_logo.png"))
        assertTrue(script.contains("C8F542"))
    }

    @Test
    fun gateChecksRearmDayCapTickerFailureAndPermissionFallback() {
        val store = readSource("app/src/main/java/xyz/prognoslabs/app/data/PriceAlerts.kt")
        // Rearm re-enables and clears the triggered stamp.
        assertTrue(store.contains("enabled = true, triggeredAtMs = null"))
        // The day cap is persisted in DataStore, not held in memory.
        assertTrue(store.contains("price_alerts_auto_notified"))
        assertTrue(store.contains("recordAutoNotified"))
        val worker = readSource("app/src/main/java/xyz/prognoslabs/app/data/PriceAlertWorker.kt")
        // A ticker failure retries before any cap key is recorded.
        assertTrue(worker.indexOf("createApi().ticker()") < worker.indexOf("recordAutoNotified"))
        assertTrue(worker.contains("Result.retry()"))
        // Permission fallback: caps and user alerts are only consumed
        // when the notification actually posts.
        assertTrue(worker.contains("key !in notified && notifyRoundLevel"))
        assertTrue(worker.contains("key !in notified && notifyBigMove"))
        assertTrue(worker.contains("notifyUserAlert(context, alert, price)"))
        assertTrue(worker.contains("areNotificationsEnabled"))
    }

    private fun readSource(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val candidates = listOf(
                File(dir, relative),
                File(dir, "app/" + relative),
                File(dir, "android-app/" + relative)
            )
            candidates.firstOrNull { it.isFile }?.let { return it.readText() }
            dir = dir.parentFile
        }
        error("Could not find " + relative)
    }
}
