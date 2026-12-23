package xyz.prognoslabs.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.prognoslabs.app.data.VoiceLanguage
import xyz.prognoslabs.app.data.VoiceParseResult
import xyz.prognoslabs.app.data.parseVoiceUtterance
class V1164VoiceTokenTest {
    @Test fun tokenWordsOpenTokensAllLanguages() {
        val cases = listOf(
            "open token terminal" to VoiceLanguage.ENGLISH,
            "mostrar token meme" to VoiceLanguage.SPANISH,
            "afficher jeton meme" to VoiceLanguage.FRENCH,
            "mostrar token RWA" to VoiceLanguage.PORTUGUESE,
            "zeige Meme Token" to VoiceLanguage.GERMAN,
            "meme token göster" to VoiceLanguage.TURKISH,
            "اعرض رمز ميم" to VoiceLanguage.ARABIC,
            "gosipụta token meme" to VoiceLanguage.IGBO,
            "fi han token meme" to VoiceLanguage.YORUBA,
            "nuna token meme" to VoiceLanguage.HAUSA,
            "ipakita meme token" to VoiceLanguage.FILIPINO,
            "显示迷因代币" to VoiceLanguage.CHINESE
        )
        for ((text, lang) in cases) {
            val r = parseVoiceUtterance(text, emptyList(), null, lang)
            assertTrue("$text -> $r", r is VoiceParseResult.Navigate)
            assertEquals("tokens", (r as VoiceParseResult.Navigate).route)
        }
    }
    @Test fun buyTokenNeverTradesByVoice() {
        val r = parseVoiceUtterance("buy GM token for 10 USDT", emptyList(), null, VoiceLanguage.ENGLISH)
        assertTrue(r is VoiceParseResult.Navigate)
    }
}
