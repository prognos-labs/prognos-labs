package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.41: the voiceprint check is dropped (Flint, 1 Dec). The
 * numbers were decisive: on 1 to 2 second clips in a noisy room,
 * Flint's own two "warm summer" takes varied more from each other
 * (mean z 2.62 to 2.95) than from a different speaker (1.40 to
 * 2.85). The fingerprint, face or passcode before any trade
 * executes is the single identity gate.
 *
 * An order now goes straight from the read-back yes to the confirm
 * sheet, with no challenge phrase and no voice match. The mic no
 * longer demands voice enrollment, and the voice setup button is
 * gone from Settings (the voice language picker stays). The old
 * check machinery (startVoiceCheck and friends) stays in the code
 * but is no longer called from the order flow; the biometric gate
 * in confirmVoiceOrder is untouched.
 */
class V1141Test {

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
    fun versionIs1141() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    @Test
    fun ordersGoStraightToConfirm() {
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        // v1.1.48: the check machinery is removed, not just
        // uncalled. Its name must not appear at all.
        val checkCalls = vm.split("startVoiceCheck(").size - 1
        assertEquals(0, checkCalls)
        // showConfirmForOrder is the definition plus the four order
        // paths: profit-sell yes, yes to the suggested amount,
        // quick sell with one position, and a normal order.
        val confirmCalls = vm.split("showConfirmForOrder(").size - 1
        assertEquals(5, confirmCalls)
        val start = vm.indexOf("private fun showConfirmForOrder")
        assertTrue(start > 0)
        val body = vm.substring(start, (start + 1200).coerceAtMost(vm.length))
        assertTrue(body.contains("VoiceSheet.Confirm(order, ready"))
    }

    @Test
    fun micNeedsNoEnrollment() {
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        val start = vm.indexOf("fun onMicTapped()")
        assertTrue(start > 0)
        val body = vm.substring(start, (start + 1200).coerceAtMost(vm.length))
        assertFalse(body.contains("EnrollRequired"))
        assertFalse(body.contains("_voiceEnrolled"))
        assertTrue(body.contains("startVoiceListening()"))
    }

    @Test
    fun biometricStillGatesEveryTrade() {
        val vm = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/AppViewModel.kt"
        )
        val start = vm.indexOf("fun confirmVoiceOrder()")
        assertTrue(start > 0)
        val body = vm.substring(start, (start + 4000).coerceAtMost(vm.length))
        assertTrue(body.contains("setPendingBiometricTrade("))
        assertTrue(body.contains("_biometricTradeRequest.tryEmit"))
    }

    @Test
    fun settingsHasNoVoiceSetup() {
        val screens = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/Screens.kt"
        )
        assertFalse(screens.contains("Set up your voice"))
        assertFalse(screens.contains("Re-do voice setup"))
        assertFalse(screens.contains("Remove voice setup"))
        // The voice language picker stays: the language still
        // decides what the app hears and answers in.
        assertTrue(screens.contains("Voice language"))
    }
}
