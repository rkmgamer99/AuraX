package com.minx.aurax.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class BackgroundTheme(val id: String, val displayName: String) {
    SNOWFALL("snowfall", "3D Snowfall"),
    STARFIELD("starfield", "Galaxy Stars"),
    MATRIX("matrix", "Cyber Matrix"),
    RAIN_RIPPLE("rain_ripple", "Neon Rain"),
    AURORA("aurora", "Aurora Waves"),
    CYBER_GRID("cyber_grid", "3D Cyber Grid"),
    PURE_DARK("pure_dark", "Battery Saver Dark");

    companion object {
        fun fromId(id: String?): BackgroundTheme {
            return entries.firstOrNull { it.id == id } ?: STARFIELD
        }
    }
}

enum class VoicePreset(
    val id: String,
    val displayName: String,
    val pitch: Float,
    val speechRate: Float,
    val languageTag: String,
    val isFemale: Boolean
) {
    SWEET_ARIA_HI("sweet_aria_hi", "Aria (Sweet Girl Hindi)", 1.15f, 0.96f, "hi-IN", true),
    NATURAL_PRIYA_HI("natural_priya_hi", "Priya (Soft Natural Hindi)", 1.08f, 0.94f, "hi-IN", true),
    CUTE_ANANYA_HI("cute_ananya_hi", "Ananya (Cute Bright Hindi)", 1.22f, 0.98f, "hi-IN", true),
    CALM_KAVYA_HI("calm_kavya_hi", "Kavya (Warm Calm Hindi)", 1.02f, 0.93f, "hi-IN", true),
    NATURAL_RIYA_BN("natural_riya_bn", "Riya (Sweet Bengali Girl)", 1.12f, 0.95f, "bn-IN", true),
    SOFT_MISHTI_BN("soft_mishti_bn", "Mishti (Natural Bengali Girl)", 1.18f, 0.94f, "bn-IN", true),
    CALM_NOVA_EN("calm_nova_en", "Nova (Natural English Girl)", 1.08f, 0.97f, "en-IN", true),
    SWEET_ZARA_EN("sweet_zara_en", "Zara (Sweet English Girl)", 1.16f, 0.96f, "en-IN", true),
    NATURAL_ARJUN_HI("natural_arjun_hi", "Arjun (Natural Male Hindi)", 0.90f, 0.96f, "hi-IN", false),
    DEEP_KABIR_HI("deep_kabir_hi", "Kabir (Studio Male Hindi)", 0.82f, 0.93f, "hi-IN", false),
    ORION_EN("orion_en", "Orion (Calm Male English)", 0.84f, 0.95f, "en-IN", false),
    KID_CHINTU("kid_chintu", "Chintu (Playful Cute Voice)", 1.30f, 1.04f, "hi-IN", true);

    companion object {
        fun fromId(id: String?): VoicePreset {
            return entries.firstOrNull { it.id == id } ?: SWEET_ARIA_HI
        }
    }
}

data class SavedVoiceProfile(
    val id: String,
    val name: String,
    val fingerprint: String,
    val isOwner: Boolean,
    val createdAt: Long
)

class AuraPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aurax_prefs", Context.MODE_PRIVATE)

    var ownerName: String
        get() = prefs.getString(KEY_OWNER_NAME, "Owner") ?: "Owner"
        set(value) = prefs.edit().putString(KEY_OWNER_NAME, value).apply()

    var backgroundTheme: BackgroundTheme
        get() = BackgroundTheme.fromId(prefs.getString(KEY_BG_THEME, BackgroundTheme.STARFIELD.id))
        set(value) = prefs.edit().putString(KEY_BG_THEME, value.id).apply()

    var voicePreset: VoicePreset
        get() = VoicePreset.fromId(prefs.getString(KEY_VOICE_PRESET, VoicePreset.SWEET_ARIA_HI.id))
        set(value) = prefs.edit().putString(KEY_VOICE_PRESET, value.id).apply()

    // Core Switches (ON/OFF)
    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    var floatingMicEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLOATING_MIC_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_FLOATING_MIC_ENABLED, value).apply()

    var autoReplyEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REPLY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_REPLY_ENABLED, value).apply()

    // Default FALSE: app kholne par "YouTube khol raha hoon" na bole
    var speakActionConfirmations: Boolean
        get() = prefs.getBoolean(KEY_SPEAK_CONFIRMATIONS, false)
        set(value) = prefs.edit().putBoolean(KEY_SPEAK_CONFIRMATIONS, value).apply()

    // Default TRUE: "tang-tatang" beep sound poori tarah band rakhe
    var silenceBeepSounds: Boolean
        get() = prefs.getBoolean(KEY_SILENCE_BEEPS, true)
        set(value) = prefs.edit().putBoolean(KEY_SILENCE_BEEPS, value).apply()

    var autoReplyMessage: String
        get() = prefs.getString(
            KEY_AUTO_REPLY_MSG,
            "Namaste, main $ownerName ka AuraX assistant hoon. Abhi woh busy hain, jaldi reply karenge."
        ) ?: "Abhi busy hoon, jaldi reply karunga."
        set(value) = prefs.edit().putString(KEY_AUTO_REPLY_MSG, value).apply()

    // Translation Languages
    var sourceLanguage: String
        get() = prefs.getString(KEY_SRC_LANG, "hi") ?: "hi"
        set(value) = prefs.edit().putString(KEY_SRC_LANG, value).apply()

    var targetLanguage: String
        get() = prefs.getString(KEY_TGT_LANG, "en") ?: "en"
        set(value) = prefs.edit().putString(KEY_TGT_LANG, value).apply()

    // Security: 6-Digit Screen Lock style PIN
    var appPin: String
        get() = prefs.getString(KEY_APP_PIN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_APP_PIN, value).apply()

    var isPinLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_PIN_ENABLED, false) && appPin.length == 6
        set(value) = prefs.edit().putBoolean(KEY_PIN_ENABLED, value).apply()

    // Security: Multi-User 5-Second Voice Profiles (Owner + Friends)
    var voiceLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_LOCK_ENABLED, false) && getVoiceProfiles().isNotEmpty()
        set(value) = prefs.edit().putBoolean(KEY_VOICE_LOCK_ENABLED, value).apply()

    var enrolledVoiceFingerprint: String
        get() = prefs.getString(KEY_VOICE_FINGERPRINT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_VOICE_FINGERPRINT, value).apply()

    fun getVoiceProfiles(): List<SavedVoiceProfile> {
        val raw = prefs.getString(KEY_VOICE_PROFILES_JSON, "[]") ?: "[]"
        val list = mutableListOf<SavedVoiceProfile>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    SavedVoiceProfile(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "User"),
                        fingerprint = obj.optString("fingerprint", ""),
                        isOwner = obj.optBoolean("isOwner", false),
                        createdAt = obj.optLong("createdAt", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun addVoiceProfile(name: String, fingerprint: String, isOwner: Boolean): SavedVoiceProfile {
        val existing = getVoiceProfiles().toMutableList()
        val profile = SavedVoiceProfile(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { if (isOwner) ownerName else "Friend" },
            fingerprint = fingerprint,
            isOwner = isOwner,
            createdAt = System.currentTimeMillis()
        )
        existing.add(profile)
        saveVoiceProfiles(existing)
        if (isOwner) {
            ownerName = profile.name
            enrolledVoiceFingerprint = fingerprint
        }
        voiceLockEnabled = true
        return profile
    }

    fun removeVoiceProfile(profileId: String) {
        val updated = getVoiceProfiles().filterNot { it.id == profileId }
        saveVoiceProfiles(updated)
        if (updated.isEmpty()) {
            enrolledVoiceFingerprint = ""
            voiceLockEnabled = false
        }
    }

    private fun saveVoiceProfiles(list: List<SavedVoiceProfile>) {
        val arr = JSONArray()
        for (p in list) {
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("fingerprint", p.fingerprint)
                put("isOwner", p.isOwner)
                put("createdAt", p.createdAt)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_VOICE_PROFILES_JSON, arr.toString()).apply()
    }

    // Gmail SMTP OTP Recovery
    var recoveryGmail: String
        get() = prefs.getString(KEY_RECOVERY_GMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_RECOVERY_GMAIL, value).apply()

    var senderGmail: String
        get() = prefs.getString(KEY_SENDER_GMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SENDER_GMAIL, value).apply()

    var senderAppPassword: String
        get() = prefs.getString(KEY_SENDER_APP_PASS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SENDER_APP_PASS, value).apply()

    var pendingOtp: String
        get() = prefs.getString(KEY_PENDING_OTP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PENDING_OTP, value).apply()

    var pendingOtpExpiry: Long
        get() = prefs.getLong(KEY_PENDING_OTP_EXPIRY, 0L)
        set(value) = prefs.edit().putLong(KEY_PENDING_OTP_EXPIRY, value).apply()

    fun saveOtp(otp: String, validMinutes: Long = 10) {
        pendingOtp = otp
        pendingOtpExpiry = System.currentTimeMillis() + (validMinutes * 60_000L)
    }

    fun verifyOtp(inputOtp: String): Boolean {
        val cleanInput = inputOtp.trim()
        if (cleanInput.isEmpty() || pendingOtp.isEmpty()) return false
        if (System.currentTimeMillis() > pendingOtpExpiry) return false
        val matched = cleanInput == pendingOtp
        if (matched) {
            pendingOtp = ""
            pendingOtpExpiry = 0L
        }
        return matched
    }

    companion object {
        private const val KEY_OWNER_NAME = "owner_name"
        private const val KEY_BG_THEME = "bg_theme"
        private const val KEY_VOICE_PRESET = "voice_preset"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_FLOATING_MIC_ENABLED = "floating_mic_enabled"
        private const val KEY_AUTO_REPLY_ENABLED = "auto_reply_enabled"
        private const val KEY_SPEAK_CONFIRMATIONS = "speak_action_confirmations"
        private const val KEY_SILENCE_BEEPS = "silence_beeps"
        private const val KEY_AUTO_REPLY_MSG = "auto_reply_msg"
        private const val KEY_SRC_LANG = "src_lang"
        private const val KEY_TGT_LANG = "tgt_lang"
        private const val KEY_APP_PIN = "app_pin"
        private const val KEY_PIN_ENABLED = "pin_enabled"
        private const val KEY_VOICE_LOCK_ENABLED = "voice_lock_enabled"
        private const val KEY_VOICE_FINGERPRINT = "voice_fingerprint"
        private const val KEY_VOICE_PROFILES_JSON = "voice_profiles_json"
        private const val KEY_RECOVERY_GMAIL = "recovery_gmail"
        private const val KEY_SENDER_GMAIL = "sender_gmail"
        private const val KEY_SENDER_APP_PASS = "sender_app_pass"
        private const val KEY_PENDING_OTP = "pending_otp"
        private const val KEY_PENDING_OTP_EXPIRY = "pending_otp_expiry"
    }
}
