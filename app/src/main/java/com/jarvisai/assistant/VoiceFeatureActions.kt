package com.jarvisai.assistant

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import java.net.URLEncoder
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Only exact, user-spoken commands are routed to device actions; AI output is never executed. */
object VoiceFeatureActions {
    fun handle(context: Context, raw: String): String? {
        val q = raw.trim()
        val lower = q.lowercase(Locale.ROOT)
        val affection = lower.replace(Regex("[.!?,।❤️💕]+"), "").trim()
        if (affection in setOf(
                "i love you", "love you", "i love u", "luv u",
                "आई लव यू", "मैं तुमसे प्यार करता हूं", "मैं तुमसे प्यार करती हूं",
                "मुझे तुमसे प्यार है", "तुमसे प्यार है"
            )) {
            return "I love you too! ❤️ Main hamesha tumhara supportive JARVIS dost hoon."
        }

        val cameraPhrases = listOf(
            "open camera", "take a photo", "read text with camera", "scan text", "open lens", "lens kholo", "लेंस खोलो", "लेंस", "स्कैनर खोलो",
            "कैमरा खोलो", "फोटो खींचो", "कैमरा से टेक्स्ट पढ़ो", "लिखा हुआ पढ़ो"
        )
        if (cameraPhrases.any { lower == it }) {
            context.startActivity(Intent(context, CameraOcrActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "JARVIS Hindi and English text scanner opened."
        }

        val youtubePrefix = listOf(
            "play song ", "play ", "search youtube for ", "youtube par ",
            "यूट्यूब पर ", "गाना चलाओ ", "गाना बजाओ "
        )
        val prefix = youtubePrefix.firstOrNull { lower.startsWith(it) }
        if (prefix != null) {
            val query = q.substring(prefix.length).trim()
            if (query.isNotBlank()) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return "YouTube search opened for: $query. Select a result to play."
            }
        }

        // Open common Google services by voice; direct URLs below handle any other Google link.
        val googleServices = listOf(
            listOf("google maps", "maps kholo", "गूगल मैप", "गूगल मैप्स") to "https://maps.google.com/",
            listOf("google drive", "drive kholo", "गूगल ड्राइव") to "https://drive.google.com/",
            listOf("gmail", "जीमेल", "gmail kholo") to "https://mail.google.com/",
            listOf("google photos", "photos kholo", "गूगल फोटो") to "https://photos.google.com/",
            listOf("google docs", "docs kholo", "गूगल डॉक्स") to "https://docs.google.com/",
            listOf("google sheets", "sheets kholo", "गूगल शीट्स") to "https://sheets.google.com/",
            listOf("google translate", "translate kholo", "गूगल ट्रांसलेट") to "https://translate.google.com/",
            listOf("google calendar", "calendar kholo", "गूगल कैलेंडर") to "https://calendar.google.com/",
            listOf("google meet", "meet kholo", "गूगल मीट") to "https://meet.google.com/",
            listOf("google play store", "play store kholo", "प्ले स्टोर खोलो") to "https://play.google.com/store"
        )
        val googleService = googleServices.firstOrNull { (phrases, _) ->
            phrases.any { phrase -> lower == phrase || lower == "open $phrase" || lower == "खोलो $phrase" }
        }
        if (googleService != null) {
            val uri = Uri.parse(googleService.second)
            return try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Google service opened: ${uri.host}"
            } catch (_: Exception) {
                "यह Google service खोलने के लिए browser या संबंधित app उपलब्ध नहीं है।"
            }
        }

        // Open a user-provided web URL safely in the installed browser/app.
        val explicitLink = Regex(
            "(?i)^(?:open|visit|go to|open link|open url|link kholo|website kholo|लिंक खोलो|वेबसाइट खोलो)\\s*:?\\s*(https?://\\S+|www\\.\\S+|[a-z0-9.-]+\\.[a-z]{2,}(?:/\\S*)?)$"
        ).find(q)?.groupValues?.getOrNull(1)
        val directLink = explicitLink ?: q.takeIf {
            Regex("(?i)^(https?://|www\\.)\\S+$").matches(it) ||
                Regex("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(?:/\\S*)?$").matches(it)
        }
        if (directLink != null) {
            val normalized = when {
                directLink.startsWith("https://", true) || directLink.startsWith("http://", true) -> directLink
                else -> "https://$directLink"
            }
            val uri = runCatching { Uri.parse(normalized) }.getOrNull()
            if (uri == null || uri.host.isNullOrBlank() ||
                (uri.scheme != "https" && uri.scheme != "http")) {
                return "यह लिंक सही नहीं है। कृपया पूरा URL दोबारा भेजें।"
            }
            return try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "लिंक खोल दिया: ${uri.host}"
            } catch (_: Exception) {
                "इस लिंक को खोलने के लिए फोन में browser उपलब्ध नहीं है।"
            }
        }

        val googlePrefixes = listOf(
            "google par ", "google pe ", "search google for ", "search on google ",
            "गूगल पर ", "गूगल में ", "google me "
        )
        val googlePrefix = googlePrefixes.firstOrNull { lower.startsWith(it) }
        if (googlePrefix != null) {
            val query = q.substring(googlePrefix.length).trim()
            if (query.isNotBlank()) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val searchUri = Uri.parse("https://www.google.com/search?q=$encoded")
                return try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, searchUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Google पर खोज खोली: $query"
                } catch (_: Exception) {
                    "Google search खोलने के लिए browser उपलब्ध नहीं है।"
                }
            }
        }

        val reminder = parseReminder(q) ?: return null
        val (minutes, task) = reminder
        if (minutes !in 1L..10080L || task.isBlank()) {
            return "Reminder time must be between 1 minute and 7 days."
        }
        val id = ReminderScheduler.schedule(context, task, minutes)
        return if (id != null) "Reminder set for $task in $minutes minutes."
        else "Could not save the reminder. Please try again."
    }

    private fun parseReminder(raw: String): Pair<Long, String>? {
        val patterns = listOf(
            Regex("(?i)^remind me to (.+) in (\\d+) minutes?$"),
            Regex("(?i)^remind me to (.+) in (\\d+) hours?$"),
            Regex("(?i)^(.+?) yaad dilana (\\d+) minute baad$"),
            Regex("^(.+?) याद दिलाना (\\d+) मिनट बाद$")
        )
        patterns.forEachIndexed { index, regex ->
            val match = regex.matchEntire(raw.trim()) ?: return@forEachIndexed
            val task = match.groupValues[1].trim()
            val amount = match.groupValues[2].toLongOrNull() ?: return@forEachIndexed
            if (amount <= 0L || (index == 1 && amount > 168L)) return@forEachIndexed
            val minutes = if (index == 1) amount * 60L else amount
            return minutes to task
        }
        return null
    }
}

/** Persists reminder metadata and restores alarms after device reboot. */
private object ReminderScheduler {
    private const val PREFS = "jarvis_reminders"
    private const val ITEMS = "items"

    fun schedule(context: Context, text: String, minutes: Long): Int? {
        val id = (System.currentTimeMillis() and 0x7fffffffL).toInt()
        val at = System.currentTimeMillis() + minutes * 60_000L
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = readItems(prefs)
        items.put(JSONObject().put("id", id).put("text", text.take(240)).put("at", at))
        if (!prefs.edit().putString(ITEMS, items.toString()).commit()) return null
        setAlarm(context, id, text.take(240), at)
        return id
    }

    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = readItems(prefs)
        val keep = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            val id = item.optInt("id", -1)
            val text = item.optString("text", "")
            val at = item.optLong("at", 0L)
            if (id >= 0 && at > System.currentTimeMillis() && text.isNotBlank()) {
                keep.put(item)
                setAlarm(context, id, text, at)
            }
        }
        prefs.edit().putString(ITEMS, keep.toString()).apply()
    }

    fun remove(context: Context, id: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = readItems(prefs)
        val keep = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optInt("id", -1) != id) keep.put(item)
        }
        prefs.edit().putString(ITEMS, keep.toString()).apply()
    }

    private fun readItems(prefs: android.content.SharedPreferences): JSONArray =
        runCatching { JSONArray(prefs.getString(ITEMS, "[]")) }.getOrDefault(JSONArray())

    private fun setAlarm(context: Context, id: Int, text: String, at: Long) {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_REMIND)
            .putExtra(ReminderReceiver.EXTRA_TEXT, text)
            .putExtra(ReminderReceiver.EXTRA_ID, id)
        val pending = PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= 23) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        else alarm.set(AlarmManager.RTC_WAKEUP, at, pending)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.remove(context, intent.getIntExtra(EXTRA_ID, -1))
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty().take(240)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(android.app.NotificationChannel(
                CHANNEL, "JARVIS Reminders", android.app.NotificationManager.IMPORTANCE_HIGH
            ))
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("JARVIS Reminder")
            .setContentText(text.ifBlank { "Your reminder is due." })
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        manager.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), notification)
    }

    companion object {
        const val ACTION_REMIND = "com.jarvisai.assistant.REMIND"
        const val EXTRA_TEXT = "reminder_text"
        const val EXTRA_ID = "reminder_id"
        private const val CHANNEL = "jarvis_reminders"
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReminderScheduler.restore(context)
        }
    }
}
