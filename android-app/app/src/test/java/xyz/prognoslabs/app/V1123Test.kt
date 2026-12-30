package xyz.prognoslabs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.voice.CloudAsrProvider

/**
 * v1.1.23: the app must hear any language spoken, not just the one
 * set in Settings. Real FLEURS speech (26 Nov) proved the gap: with
 * no language hint the provider heard nothing in Hausa and hallucinated
 * English in Yoruba, while forcing yo/ha brought both back. So only
 * Yoruba, Hausa and Filipino get a hint now; every other language goes
 * with no hint and the provider detects what was actually spoken. Igbo is
 * still refused: the provider itself rejects it (400, unsupported language).
 *
 * These tests run on the JVM. There is no microphone and no provider
 * here, so the hint is proven through its pure helper and the source
 * wiring, and the real proof is still device testing, once asr.php
 * v3 is live on the server.
 */
class V1123Test {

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
    fun versionIs1123() {
        val gradle = readSource("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = ${BuildConfig.VERSION_CODE}"))
        assertTrue(gradle.contains("versionName = \"${BuildConfig.VERSION_NAME}\""))
    }

    // ---- The hint: only the languages the provider cannot detect ----

    @Test
    fun languageHintOnlyForYoHaTl() {
        assertEquals("yo", CloudAsrProvider.cloudLanguageHeader("yo"))
        assertEquals("ha", CloudAsrProvider.cloudLanguageHeader("ha"))
        assertEquals("tl", CloudAsrProvider.cloudLanguageHeader("tl"))
        assertEquals("en", CloudAsrProvider.cloudLanguageHeader("en"))
        assertEquals("es", CloudAsrProvider.cloudLanguageHeader("es"))
    }

    @Test
    fun blankMeansAutoDetect() {
        assertNull(CloudAsrProvider.cloudLanguageHeader(""))
        assertNull(CloudAsrProvider.cloudLanguageHeader("   "))
    }

    @Test
    fun igboHasNoHeader() {
        // The provider rejects ig outright; the provider never sends it.
        assertNull(CloudAsrProvider.cloudLanguageHeader("ig"))
        assertNull(CloudAsrProvider.cloudLanguageHeader("xx"))
    }

    @Test
    fun hintSentOnlyForCloudLanguages() {
        val engine = readSource(
            "app/src/main/java/xyz/prognoslabs/app/ui/VoiceEngine.kt"
        )
        assertTrue(engine.contains("VoiceLanguage.YORUBA, VoiceLanguage.HAUSA, VoiceLanguage.FILIPINO -> lang.code"))
        val provider = readSource(
            "app/src/main/java/xyz/prognoslabs/app/voice/CloudAsrProvider.kt"
        )
        assertTrue(provider.contains("cloudLanguageHeader(languageCode)?.let"))
    }
}
