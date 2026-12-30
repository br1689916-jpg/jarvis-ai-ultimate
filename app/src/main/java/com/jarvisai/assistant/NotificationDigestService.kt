package com.jarvisai.assistant

import android.app.Notification
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.text.DateFormat
import java.util.Date
import java.util.ArrayDeque

/** Explicitly opt-in, in-memory notification digest. No notification text is persisted. */
class NotificationDigestService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val cleanTitle = redact(title).take(100)
        val cleanBody = redact(body).take(240)
        synchronized(lock) {
            items.addFirst(Item(sbn.packageName, cleanTitle, cleanBody, sbn.postTime))
            while (items.size > 20) items.removeLast()
        }
    }

    data class Item(val packageName: String, val title: String, val body: String, val time: Long)

    companion object {
        private val lock = Any()
        private val items = ArrayDeque<Item>()
        private val sensitive = Regex("(?i)\\b(otp|one[- ]time password|verification code|passcode|cvv|upi pin|bank pin)\\b|\\b\\d{4,8}\\b")

        fun isEnabled(context: android.content.Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            return enabled.split(':').any { it.equals(context.packageName + "/" + NotificationDigestService::class.java.name, true) }
        }

        fun openSettings(context: android.content.Context): String = try {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Notification access settings opened. Enable JARVIS only if you want it to read recent notifications."
        } catch (_: Exception) {
            "Open Android Settings → Notifications → Device & app notifications, then enable JARVIS if you want notification summaries."
        }

        fun digest(context: android.content.Context): String {
            val snapshot = synchronized(lock) { items.toList() }
            if (snapshot.isEmpty()) return "No recent notifications are available in JARVIS memory."
            val lines = snapshot.take(8).map { item ->
                val app = runCatching {
                    val info = context.packageManager.getApplicationInfo(item.packageName, 0)
                    context.packageManager.getApplicationLabel(info).toString()
                }.getOrDefault(item.packageName.substringAfterLast('.'))
                val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.time))
                val text = listOf(item.title, item.body).filter { it.isNotBlank() }.joinToString(": ")
                "$time — $app: $text"
            }
            return "Recent notifications (kept only in temporary app memory):\\n" + lines.joinToString("\\n")
        }

        private fun redact(value: String): String =
            if (sensitive.containsMatchIn(value)) "[Sensitive code or credential notification hidden]" else value
    }
}
