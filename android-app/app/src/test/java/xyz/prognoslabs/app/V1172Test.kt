package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
/** v1.1.72 video fixes: white/black, no ash, mic floats, instant greeting. */
class V1172Test {
    private fun source(p: String): String {
        val r = listOf(File("src/main/java/xyz/prognoslabs/app"), File("app/src/main/java/xyz/prognoslabs/app"), File("android-app/app/src/main/java/xyz/prognoslabs/app"))
        return r.map { File(it, p) }.first { it.exists() }.readText()
    }
    @Test fun version() {
        assertEquals("1.1.78", BuildConfig.VERSION_NAME)
        assertEquals(88, BuildConfig.VERSION_CODE)
    }
    @Test fun whiteBlackNoAsh() {
        val th = source("ui/Theme.kt")
        assertTrue(th.contains("background = Color(0xFFFFFFFF)"))
        assertTrue(th.contains("background = Color(0xFF000000)"))
        assertFalse(th.contains("0xFFEAE6DB"))
        assertFalse(th.contains("0xFFE0DACB"))
    }
    @Test fun headerNoSubtitle() {
        val s = source("ui/Screens.kt")
        assertFalse(s.contains("Text(\"Trade by voice\", fontSize = 11.sp"))
        assertFalse(s.contains("Text(\"Your money\""))
    }
    @Test fun micFloatsAboveLine() {
        val m = source("MainActivity.kt")
        assertTrue(m.contains("Spacer(modifier = Modifier.width(76.dp))"))
        assertTrue(m.contains("offset(y = (-26).dp)"))
    }
    @Test fun greetingInstantOnOpen() {
        val vm = source("ui/AppViewModel.kt")
        assertTrue(vm.contains("VoiceSheet.Conversation(vocabFor(_voiceLanguage.value).greetingAnswer)"))
        // Greeting turn exits to Processing carrying the greeting
        // as previousText, no restart, no stuck Conversation.
        assertTrue(vm.contains("is VoiceSheet.Conversation ->"))
        assertTrue(vm.contains("VoiceSheet.Processing(previousText = sheet.text)"))
    }
    @Test fun moveNeedsLinkFirst() {
        val m = source("MainActivity.kt")
        assertTrue(m.contains("Choose wallet"))
        assertTrue(m.contains("Create wallet soon"))
    }
}
