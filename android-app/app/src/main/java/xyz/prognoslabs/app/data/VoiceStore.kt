package xyz.prognoslabs.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * The voice store: the voice history and the voice language choice,
 * kept on the phone in the same encrypted store as the login token.
 * Nothing about the voice ever leaves the device. If encryption is
 * unavailable the values are kept in memory only and never written
 * to disk in plain text; [encrypted] reports which one is in use,
 * exactly like TokenStore.
 *
 * v1.1.48: voice enrollment is removed. No voice profile is
 * collected or stored any more; a profile saved by an earlier
 * version is deleted on first use of this store.
 *
 * `encryptedFactory` is injectable so tests can simulate a broken
 * Keystore without one.
 */
class VoiceStore(
    context: Context,
    encryptedFactory: (Context, String) -> SharedPreferences? = ::createEncryptedPrefs
) {
    private val prefs: SharedPreferences
    val encrypted: Boolean

    init {
        val enc = encryptedFactory(context, "prognos_voice")
        encrypted = enc != null
        prefs = enc ?: MemorySharedPreferences()
        // One-time cleanup: drop any voice profile an earlier
        // version stored. The fingerprint, face or passcode before
        // a trade is the identity gate; voice features have no use.
        prefs.edit()
            .remove("voice_profile")
            .remove("voice_profile_version")
            .remove("voice_enroll_phrases")
            .apply()
    }

    fun loadHistory(): List<VoiceHistoryEntry> =
        voiceHistoryFromJson(prefs.getString("voice_history", null))

    fun saveHistory(entries: List<VoiceHistoryEntry>) {
        prefs.edit().putString("voice_history", voiceHistoryToJson(entries)).apply()
    }

    fun clearHistory() {
        prefs.edit().remove("voice_history").apply()
    }

    fun saveVoiceLanguage(code: String) {
        prefs.edit().putString("voice_language", code).apply()
    }

    fun loadVoiceLanguage(): VoiceLanguage? {
        val code = prefs.getString("voice_language", null) ?: return null
        return VoiceLanguage.entries.firstOrNull { it.code == code }
    }
}
