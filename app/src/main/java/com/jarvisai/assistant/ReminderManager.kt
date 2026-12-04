package com.jarvisai.assistant

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class JarvisReminder(val id: String, val title: String, val dueAtMillis: Long)

object ReminderManager {
    private const val STORAGE_KEY = "jarvis_reminders_v1"

    fun load(store: SecureStore): List<JarvisReminder> = try {
        val array = JSONArray(store.get(STORAGE_KEY, "[]"))
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            val title = item.optString("title")
            val due = item.optLong("dueAtMillis")
            if (id.isNotBlank() && title.isNotBlank() && due > System.currentTimeMillis()) JarvisReminder(id, title, due) else null
        }.sortedBy { it.dueAtMillis }
    } catch (_: Exception) { emptyList() }

    fun schedule(context: Context, store: SecureStore, title: String, delayMinutes: Long): JarvisReminder? {
        val cleanTitle = title.trim().take(160)
        require(cleanTitle.isNotBlank()) { "Reminder title is required" }
        require(delayMinutes in 1..525600) { "Choose a delay from 1 minute to 365 days" }
        val reminder = JarvisReminder(UUID.randomUUID().toString(), cleanTitle,
            System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(delayMinutes))
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setInputData(Data.Builder().putString(ReminderWorker.KEY_ID, reminder.id).putString(ReminderWorker.KEY_TITLE, reminder.title).build())
            .addTag("jarvis-reminder").build()
        WorkManager.getInstance(context).enqueueUniqueWork("jarvis-reminder-" + reminder.id, ExistingWorkPolicy.REPLACE, request)
        save(store, load(store) + reminder)
        return reminder
    }

    fun cancel(context: Context, store: SecureStore, id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("jarvis-reminder-" + id)
        save(store, load(store).filterNot { it.id == id })
    }

    fun remove(store: SecureStore, id: String) {
        save(store, load(store).filterNot { it.id == id })
    }

    private fun save(store: SecureStore, reminders: List<JarvisReminder>) {
        val array = JSONArray()
        reminders.takeLast(100).forEach {
            array.put(JSONObject().put("id", it.id).put("title", it.title).put("dueAtMillis", it.dueAtMillis))
        }
        store.put(STORAGE_KEY, array.toString())
    }
}
