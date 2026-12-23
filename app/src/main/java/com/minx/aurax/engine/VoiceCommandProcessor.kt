package com.minx.aurax.engine

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import com.minx.aurax.data.AuraPreferences
import com.minx.aurax.receiver.AuraDeviceAdminReceiver
import java.util.Locale

sealed class CommandActionResult {
    data class SpokenResponse(val text: String, val shouldSpeak: Boolean = true) : CommandActionResult()
    data class CallTriggered(val contactName: String, val phoneNumber: String, val messageToSpeak: String) : CommandActionResult()
    data class NeedsPermission(val text: String) : CommandActionResult()
}

class VoiceCommandProcessor(
    private val context: Context,
    private val prefs: AuraPreferences
) {

    private val wakeWords = listOf(
        "hey madam", "hello madam", "hey siri", "hello siri",
        "हे मैडम", "हेलो मैडम", "हे सिरी", "हेलो सिरी",
        "he madam", "he siri"
    )

    fun containsWakeWord(rawInput: String): Boolean {
        val lower = rawInput.lowercase(Locale.getDefault()).trim()
        return wakeWords.any { lower.contains(it) }
    }

    fun stripWakeWord(rawInput: String): String {
        var cleaned = rawInput.trim()
        for (word in wakeWords) {
            cleaned = cleaned.replace(Regex(Regex.escape(word), RegexOption.IGNORE_CASE), "")
        }
        return cleaned.trim(' ', ',', '.', '?', '!')
    }

    fun processCommand(rawText: String): CommandActionResult {
        val text = stripWakeWord(rawText)
        val lower = text.lowercase(Locale.getDefault())

        if (lower.isEmpty()) {
            return CommandActionResult.SpokenResponse("Ji ${prefs.ownerName}, boliye main kya karun?")
        }

        // 1. Screen Lock Command
        if (lower.contains("screen lock") || lower.contains("phone lock") || lower.contains("स्क्रीन लॉक") || lower.contains("फोन लॉक")) {
            return lockDeviceScreen()
        }

        // 2. SIM Call with Assistant Message (e.g. "Papa ko phone laga ke bolo dukan aane ke liye")
        if (lower.contains("phone laga") || lower.contains("call kar") || lower.contains("फ़ोन लगा") || lower.contains("कॉल कर") || lower.startsWith("call ")) {
            return handleSmartCallCommand(text, lower)
        }

        // 3. Instagram Profile Search
        if (lower.contains("instagram") && (lower.contains("profile") || lower.contains("id") || lower.contains("प्रोफाइल"))) {
            val username = extractInstagramUsername(lower)
            return openInstagramProfile(username)
        }

        // 4. Connectivity Controls
        if (lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("वाईफाई")) {
            openIntentSafely(Intent(Settings.ACTION_WIFI_SETTINGS))
            return CommandActionResult.SpokenResponse("Wi-Fi settings khol raha hoon.")
        }
        if (lower.contains("bluetooth") || lower.contains("ब्लूटूथ")) {
            openIntentSafely(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return CommandActionResult.SpokenResponse("Bluetooth settings khol raha hoon.")
        }
        if (lower.contains("hotspot") || lower.contains("हॉटस्पॉट")) {
            val intent = Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            return try {
                context.startActivity(intent)
                CommandActionResult.SpokenResponse("Hotspot settings khol raha hoon.")
            } catch (e: Exception) {
                openIntentSafely(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                CommandActionResult.SpokenResponse("Network settings khol diya hai.")
            }
        }

        // 5. Common Apps Launcher
        if (lower.contains("youtube") || lower.contains("यूट्यूब")) {
            return launchAppByPackage("com.google.android.youtube", "YouTube")
        }
        if (lower.contains("instagram") || lower.contains("इंस्टाग्राम")) {
            return launchAppByPackage("com.instagram.android", "Instagram")
        }
        if (lower.contains("whatsapp") || lower.contains("व्हाट्सएप")) {
            return launchAppByPackage("com.whatsapp", "WhatsApp")
        }
        if (lower.contains("free fire") || lower.contains("फ्री फायर")) {
            val launched = launchAppByPackage("com.dts.freefiremax", "Free Fire MAX")
            return if (launched is CommandActionResult.SpokenResponse && launched.text.contains("nahi mila")) {
                launchAppByPackage("com.dts.freefireth", "Free Fire")
            } else launched
        }
        if (lower.contains("spotify") || lower.contains("स्पॉटिफाई")) {
            return launchAppByPackage("com.spotify.music", "Spotify")
        }
        if (lower.contains("camera") || lower.contains("कैमरा")) {
            openIntentSafely(Intent("android.media.action.STILL_IMAGE_CAMERA"))
            return CommandActionResult.SpokenResponse("Camera khol raha hoon.")
        }
        if (lower.contains("settings") || lower.contains("सेटिंग्स")) {
            openIntentSafely(Intent(Settings.ACTION_SETTINGS))
            return CommandActionResult.SpokenResponse("Settings khol raha hoon.")
        }

        // 6. Default Smart Reply
        return CommandActionResult.SpokenResponse(
            "Maine suna: \"$text\". Abhi aap mujhe YouTube, Instagram, Call, Screen Lock, ya Translation ke liye bol sakte hain."
        )
    }

    private fun lockDeviceScreen(): CommandActionResult {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context, AuraDeviceAdminReceiver::class.java)
        return if (dpm.isAdminActive(adminComponent)) {
            dpm.lockNow()
            CommandActionResult.SpokenResponse("Screen lock kar diya hai.", shouldSpeak = false)
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "AuraX ko voice se screen lock karne ki permission dein.")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            openIntentSafely(intent)
            CommandActionResult.NeedsPermission("Screen lock ke liye pehle AuraX Device Admin activate karein.")
        }
    }

    private fun handleSmartCallCommand(originalText: String, lower: String): CommandActionResult {
        val contactQuery = when {
            lower.contains("papa") || lower.contains("पापा") -> "Papa"
            lower.contains("mummy") || lower.contains("मम्मी") -> "Mummy"
            else -> {
                lower.substringBefore("ko").substringAfter("call").trim()
                    .ifEmpty { "Papa" }
            }
        }

        val customPart = when {
            lower.contains("bolo") -> originalText.substringAfter("bolo", "").trim()
            lower.contains("बोलो") -> originalText.substringAfter("बोलो", "").trim()
            lower.contains("kehna") -> originalText.substringAfter("kehna", "").trim()
            else -> ""
        }

        val assistantScript = if (customPart.isNotEmpty()) {
            "Namaste, main ${prefs.ownerName} ka assistant bol raha hoon. Unhone kaha hai ki $customPart"
        } else {
            "Namaste, main ${prefs.ownerName} ka assistant bol raha hoon. Woh aapko yaad kar rahe hain."
        }

        val number = findContactNumber(contactQuery)
        if (number.isNullOrEmpty()) {
            return CommandActionResult.SpokenResponse("$contactQuery ka number contacts mein nahi mila.")
        }

        return try {
            val callIntent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:$number")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(callIntent)
            CommandActionResult.CallTriggered(contactQuery, number, assistantScript)
        } catch (e: SecurityException) {
            CommandActionResult.NeedsPermission("Calling permission allow karein taaki AuraX call laga sake.")
        } catch (e: Exception) {
            CommandActionResult.SpokenResponse("Call lagane mein error aaya.")
        }
    }

    private fun findContactNumber(nameQuery: String): String? {
        return try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            val selectionArgs = arrayOf("%$nameQuery%")
            context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(1)?.replace(" ", "")
                } else null
            }
        } catch (e: SecurityException) {
            null
        }
    }

    private fun extractInstagramUsername(lower: String): String {
        return lower
            .replace("instagram", "")
            .replace("इंस्टाग्राम", "")
            .replace("profile", "")
            .replace("प्रोफाइल", "")
            .replace("open", "")
            .replace("kholo", "")
            .replace("nikalo", "")
            .replace("chalu kar do", "")
            .replace("ki", "")
            .replace("ka", "")
            .trim()
            .replace(" ", "")
    }

    private fun openInstagramProfile(username: String): CommandActionResult {
        if (username.isEmpty()) {
            return launchAppByPackage("com.instagram.android", "Instagram")
        }
        val uri = Uri.parse("https://instagram.com/_u/$username")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.instagram.android")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return try {
            context.startActivity(intent)
            CommandActionResult.SpokenResponse("$username ka Instagram profile khol raha hoon.")
        } catch (e: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/$username")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            openIntentSafely(webIntent)
            CommandActionResult.SpokenResponse("$username ka Instagram profile browser mein khol raha hoon.")
        }
    }

    private fun launchAppByPackage(packageName: String, displayName: String): CommandActionResult {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            CommandActionResult.SpokenResponse("$displayName khol raha hoon.")
        } else {
            CommandActionResult.SpokenResponse("$displayName is phone mein nahi mila.")
        }
    }

    private fun openIntentSafely(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
