package com.minx.aurax.data

import android.content.Context
import android.content.SharedPreferences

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
    val languageTag: String
) {
    SWEET_FEMALE_HI("sweet_female_hi", "Aria (Sweet Female Hindi)", 1.18f, 0.96f, "hi-IN"),
    CALM_FEMALE_EN("calm_female_en", "Nova (Calm Female English)", 1.08f, 0.98f, "en-IN"),
    NATURAL_MALE_HI("natural_male_hi", "Arjun (Natural Male Hindi)", 0.88f, 0.97f, "hi-IN"),
    DEEP_MALE_EN("deep_male_en", "Orion (Deep Male English)", 0.78f, 0.94f, "en-IN"),
    KID_VOICE("kid_voice", "Chintu (Playful Kid Voice)", 1.48f, 1.08f, "hi-IN"),
    ROBOT_AI("robot_ai", "AuraX Core (Futuristic AI)", 0.95f, 1.02f, "en-IN"),
    BENGALI_FEMALE("bengali_female", "Riya (Bengali Female)", 1.12f, 0.96f, "bn-IN"),
    STUDIO_MALE("studio_male", "Kabir (Studio Narrator)", 0.82f, 0.92f, "hi-IN");

    companion object {
        fun fromId(id: String?): VoicePreset {
            return entries.firstOrNull { it.id == id } ?: SWEET_FEMALE_HI
        }
    }
}

class AuraPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aurax_prefs", Context.MODE_PRIVATE)

    var ownerName: String
        get() = prefs.getString(KEY_OWNER_NAME, "Musarof Hussain") ?: "Musarof Hussain"
        set(value) = prefs.edit().putString(KEY_OWNER_NAME, value).apply()

    var backgroundTheme: BackgroundTheme
        get() = BackgroundTheme.fromId(prefs.getString(KEY_BG_THEME, BackgroundTheme.STARFIELD.id))
        set(value) = prefs.edit().putString(KEY_BG_THEME, value.id).apply()

    var voicePreset: VoicePreset
        get() = VoicePreset.fromId(prefs.getString(KEY_VOICE_PRESET, VoicePreset.SWEET_FEMALE_HI.id))
        set(value) = prefs.edit().putString(KEY_VOICE_PRESET, value.id).apply()

    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, value).apply()

    var floatingMicEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLOATING_MIC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_FLOATING_MIC_ENABLED, value).apply()

    var autoReplyEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REPLY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_REPLY_ENABLED, value).apply()

    var autoReplyMessage: String
        get() = prefs.getString(
            KEY_AUTO_REPLY_MSG,
            "Namaste, main $ownerName ka AuraX assistant hoon. Abhi woh busy hain, jaldi reply karenge."
        ) ?: "Abhi busy hoon, jaldi reply karunga."
        set(value) = prefs.edit().putString(KEY_AUTO_REPLY_MSG, value).apply()

    var silenceBeepSounds: Boolean
        get() = prefs.getBoolean(KEY_SILENCE_BEEPS, true)
        set(value) = prefs.edit().putBoolean(KEY_SILENCE_BEEPS, value).apply()

    // Translation Languages
    var sourceLanguage: String
        get() = prefs.getString(KEY_SRC_LANG, "hi") ?: "hi"
        set(value) = prefs.edit().putString(KEY_SRC_LANG, value).apply()

    var targetLanguage: String
        get() = prefs.getString(KEY_TGT_LANG, "en") ?: "en"
        set(value) = prefs.edit().putString(KEY_TGT_LANG, value).apply()

    // Security: PIN Lock
    var appPin: String
        get() = prefs.getString(KEY_APP_PIN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_APP_PIN, value).apply()

    var isPinLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_PIN_ENABLED, false) && appPin.length == 6
        set(value) = prefs.edit().putBoolean(KEY_PIN_ENABLED, value).apply()

    // Security: 5-Second Voice Lock Profile
    var voiceLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE_LOCK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_LOCK_ENABLED, value).apply()

    var enrolledVoiceFingerprint: String
        get() = prefs.getString(KEY_VOICE_FINGERPRINT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_VOICE_FINGERPRINT, value).apply()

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

    // Optional Cloud Calling API (empty by default - free SIM call mode active)
    var cloudCallApiKey: String
        get() = prefs.getString(KEY_CLOUD_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CLOUD_API_KEY, value).apply()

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
        private const val KEY_AUTO_REPLY_MSG = "auto_reply_msg"
        private const val KEY_SILENCE_BEEPS = "silence_beeps"
        private const val KEY_SRC_LANG = "src_lang"
        private const val KEY_TGT_LANG = "tgt_lang"
        private const val KEY_APP_PIN = "app_pin"
        private const val KEY_PIN_ENABLED = "pin_enabled"
        private const val KEY_VOICE_LOCK_ENABLED = "voice_lock_enabled"
        private const val KEY_VOICE_FINGERPRINT = "voice_fingerprint"
        private const val KEY_RECOVERY_GMAIL = "recovery_gmail"
        private const val KEY_SENDER_GMAIL = "sender_gmail"
        private const val KEY_SENDER_APP_PASS = "sender_app_pass"
        private const val KEY_PENDING_OTP = "pending_otp"
        private const val KEY_PENDING_OTP_EXPIRY = "pending_otp_expiry"
        private const val KEY_CLOUD_API_KEY = "cloud_api_key"
    }
}
