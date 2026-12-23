package com.minx.aurax.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.minx.aurax.data.AuraPreferences
import java.util.concurrent.ConcurrentHashMap

class AuraNotificationListener : NotificationListenerService() {

    private lateinit var prefs: AuraPreferences

    private val supportedPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.instagram.android",
        "com.discord"
    )

    // Ek hi chat par baar-baar auto-reply bhejne se rokne ke liye 30 sec cooldown
    private val lastReplyTimestamps = ConcurrentHashMap<String, Long>()
    private val cooldownMs = 30_000L

    override fun onCreate() {
        super.onCreate()
        prefs = AuraPreferences(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!::prefs.isInitialized) {
            prefs = AuraPreferences(this)
        }

        val packageName = sbn.packageName ?: return
        if (packageName !in supportedPackages) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val sender = extras.getString(Notification.EXTRA_TITLE)?.trim().orEmpty()
        val messageText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (sender.isEmpty() || messageText.isEmpty()) return

        val replyAction = findReplyAction(notification) ?: return

        // Voice command ("Isko reply kar do") ke liye last replyable message hamesha save rakhein
        lastSenderName = sender
        lastMessageText = messageText
        lastPackageName = packageName
        lastReplyAction = replyAction

        // Automatic reply sirf tab bhejein jab Auto-Reply toggle ON ho
        if (!prefs.autoReplyEnabled) return

        val replyKey = "$packageName|$sender"
        val now = System.currentTimeMillis()
        val lastSent = lastReplyTimestamps[replyKey] ?: 0L
        if (now - lastSent < cooldownMs) return

        val replyText = prefs.autoReplyMessage.ifBlank {
            "Namaste, main ${prefs.ownerName} ka AuraX assistant hoon. Abhi woh busy hain, jaldi reply karenge."
        }

        if (sendReplyAction(this, replyAction, replyText)) {
            lastReplyTimestamps[replyKey] = now
            cleanupOldEntries(now)
        }
    }

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        return actions.firstOrNull { action ->
            val inputs = action.remoteInputs
            inputs != null && inputs.isNotEmpty()
        }
    }

    private fun cleanupOldEntries(now: Long) {
        if (lastReplyTimestamps.size > 100) {
            lastReplyTimestamps.entries.removeIf { now - it.value > cooldownMs * 4 }
        }
    }

    companion object {
        @Volatile
        private var lastReplyAction: Notification.Action? = null

        @Volatile
        var lastSenderName: String = ""
            private set

        @Volatile
        var lastMessageText: String = ""
            private set

        @Volatile
        var lastPackageName: String = ""
            private set

        fun replyToLastMessage(context: Context, customMessage: String?): Pair<Boolean, String> {
            val action = lastReplyAction
                ?: return false to "Abhi koi naya message reply ke liye available nahi hai."

            val prefs = AuraPreferences(context)
            val replyText = customMessage?.trim().takeIf { !it.isNullOrEmpty() }
                ?: prefs.autoReplyMessage.ifBlank {
                    "Namaste, main ${prefs.ownerName} ka AuraX assistant hoon. Abhi woh busy hain, jaldi reply karenge."
                }

            val sent = sendReplyAction(context, action, replyText)
            return if (sent) {
                true to "Reply sent to $lastSenderName"
            } else {
                false to "Reply bhejne mein error aaya."
            }
        }

        private fun sendReplyAction(
            context: Context,
            action: Notification.Action,
            replyMessage: String
        ): Boolean {
            val remoteInputs = action.remoteInputs ?: return false
            val pendingIntent = action.actionIntent ?: return false

            val intent = Intent()
            val bundle = Bundle()
            for (input in remoteInputs) {
                bundle.putCharSequence(input.resultKey, replyMessage)
            }
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)

            return try {
                pendingIntent.send(context, 0, intent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
