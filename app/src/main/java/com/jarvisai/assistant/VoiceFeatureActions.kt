package com.jarvisai.assistant

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.widget.Toast
import java.net.URLEncoder
import java.util.Locale
import java.util.regex.Pattern

/**
 * Routes only recognizable user-entered intents. AI-generated text is never passed here.
 * Phone actions use Android intents and the user's installed apps/permissions.
 */
object VoiceFeatureActions {
    fun handle(context: Context, raw: String): String? {
        val q = raw.trim()
        val lower = q.lowercase(Locale.ROOT)

        val cameraPhrases = listOf("open camera", "take a photo", "read text with camera",
            "scan text", "कैमरा खोलो", "फोटो खींचो", "कैमरा से टेक्स्ट पढ़ो", "लिखा हुआ पढ़ो")
        if (cameraPhrases.any { lower == it }) {
            context.startActivity(Intent(context, CameraOcrActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Camera text reader opened. Take a picture to read its text."
        }

        val youtubePrefix = listOf("play song ", "play ", "search youtube for ", "youtube par ",
            "यूट्यूब पर ", "गाना चलाओ ", "गाना बजाओ ")
        val prefix = youtubePrefix.firstOrNull { lower.startsWith(it) }
        if (prefix != null) {
            val query = q.substring(prefix.length).trim()
            if (query.isNotBlank()) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return "YouTube search opened for: $query. Choose a result to play."
            }
        }

        val reminder = parseReminder(q)
        if (reminder != null) {
            val (minutes, task) = reminder
            if (minutes !in 1..10080 || task.isBlank()) return "Reminder time must be between 1 minute and 7 days."
            val intent = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_REMIND)
                .putExtra(ReminderReceiver.EXTRA_TEXT, task)
            val pi = PendingIntent.getBroadcast(context, (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
                intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val at = System.currentTimeMillis() + minutes * 60_000L
            if (Build.VERSION.SDK_INT >= 23) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else alarm.set(AlarmManager.RTC_WAKEUP, at, pi)
            return "Reminder set for $task in $minutes minutes."
        }
        return null
    }

    private fun parseReminder(raw: String): Pair<Int, String>? {
        val patterns = listOf(
            Regex("(?i)^remind me to (.+) in (\\d+) minutes?$"),
            Regex("(?i)^remind me to (.+) in (\\d+) hours?$"),
            Regex("(?i)^(.+?) yaad dilana (\\d+) minute baad$"),
            Regex("^(.+?) याद दिलाना (\\d+) मिनट बाद$")
        )
        patterns.forEachIndexed { index, regex ->
            val m = regex.matchEntire(raw.trim()) ?: return@forEachIndexed
            val task = m.groupValues[1].trim()
            val amount = m.groupValues[2].toIntOrNull() ?: return@forEachIndexed
            return (if (index == 1) amount * 60 else amount) to task
        }
        return null
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty().take(240)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "JARVIS Reminders",
                android.app.NotificationManager.IMPORTANCE_HIGH))
        }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("JARVIS Reminder")
            .setContentText(text.ifBlank { "Your reminder is due." }).setAutoCancel(true)
            .setContentIntent(open).build()
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
    }
    companion object {
        const val ACTION_REMIND = "com.jarvisai.assistant.REMIND"
        const val EXTRA_TEXT = "reminder_text"
        private const val CHANNEL = "jarvis_reminders"
    }
}
