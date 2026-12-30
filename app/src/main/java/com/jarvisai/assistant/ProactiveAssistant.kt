package com.jarvisai.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

object ProactiveAssistantScheduler {
    private const val UNIQUE = "jarvis-proactive-daily-briefing"
    private const val CHANNEL = "jarvis_proactive_briefing"

    fun enable(context: Context, store: SecureStore) {
        store.put("proactive_assistant_enabled", "true")
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        val delay = (next.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
        val request = PeriodicWorkRequestBuilder<ProactiveBriefingWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun disable(context: Context, store: SecureStore) {
        store.put("proactive_assistant_enabled", "false")
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE)
    }

    internal fun showDailyPrompt(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "JARVIS Daily Briefing", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(context, 8210, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("JARVIS daily briefing is ready")
            .setContentText("Open JARVIS to review your day, calendar and reminders.")
            .setContentIntent(pending).setAutoCancel(true).build()
        manager.notify(8210, notification)
    }
}

class ProactiveBriefingWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val enabled = runCatching { SecureStore(applicationContext).get("proactive_assistant_enabled", "false") == "true" }.getOrDefault(false)
        if (!enabled) return Result.success()
        if (Build.VERSION.SDK_INT < 33 || applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { ProactiveAssistantScheduler.showDailyPrompt(applicationContext) }
        }
        return Result.success()
    }
}

object ProactiveAssistantEngine {
    fun localBriefing(context: Context, store: SecureStore): String {
        val lines = mutableListOf<String>()
        val batteryIntent = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level >= 0 && scale > 0) {
            val percent = (level * 100 / scale)
            lines += "Battery: $percent%" + if (percent < 20) " — consider charging before a long trip." else ""
        }
        val reminders = ReminderManager.load(store)
        if (reminders.isNotEmpty()) {
            lines += "Upcoming reminders:"
            reminders.take(5).forEach { reminder ->
                val mins = ((reminder.dueAtMillis - System.currentTimeMillis()) / 60000L).coerceAtLeast(0)
                lines += "• ${reminder.title} (in ${mins} min)"
            }
        } else lines += "No upcoming JARVIS reminders."
        val calendarPermission = context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (calendarPermission) {
            lines += CalendarAgendaReader.read(context, CalendarAgendaReader.Range.TODAY)
        } else {
            lines += "Calendar: allow Calendar permission to include today's events."
        }
        lines += "Privacy: this briefing was assembled on-device; nothing was sent to an AI provider."
        return lines.joinToString("\n")
    }
}
