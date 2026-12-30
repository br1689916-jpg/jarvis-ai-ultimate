package com.jarvisai.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.net.Uri
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Read-only calendar agenda. It never edits or deletes calendar events. */
object CalendarAgendaReader {
    enum class Range { TODAY, TOMORROW, WEEK }

    fun parseRange(raw: String): Range? {
        val q = raw.trim().lowercase()
        return when {
            listOf("calendar today", "today's calendar", "today calendar", "what's on my calendar today",
                "what is on my calendar today", "aaj ka calendar", "aaj ke events", "आज का कैलेंडर",
                "आज के इवेंट", "आज की मीटिंग").any { q == it } -> Range.TODAY
            listOf("calendar tomorrow", "tomorrow's calendar", "what's on my calendar tomorrow",
                "kal ka calendar", "kal ke events", "कल का कैलेंडर", "कल की मीटिंग").any { q == it } -> Range.TOMORROW
            listOf("calendar this week", "this week's calendar", "events this week",
                "is hafte ka calendar", "इस हफ्ते का कैलेंडर").any { q == it } -> Range.WEEK
            else -> null
        }
    }

    fun read(context: Context, range: Range): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            val settings = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(settings)
                "Calendar read permission is off. Android App Settings opened; allow Calendar, then ask me again."
            } catch (_: Exception) {
                "Please allow Calendar permission for JARVIS in Android App Settings."
            }
        }

        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            when (range) {
                Range.TODAY -> Unit
                Range.TOMORROW -> add(Calendar.DAY_OF_YEAR, 1)
                Range.WEEK -> set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            }
        }
        val end = (start.clone() as Calendar).apply {
            when (range) {
                Range.TODAY, Range.TOMORROW -> add(Calendar.DAY_OF_YEAR, 1)
                Range.WEEK -> add(Calendar.DAY_OF_YEAR, 7)
            }
        }
        val beginMs = start.timeInMillis
        val endMs = end.timeInMillis
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(beginMs.toString()).appendPath(endMs.toString())
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION
        )
        return try {
            val rows = mutableListOf<String>()
            context.contentResolver.query(builder.build(), projection, null, null,
                CalendarContract.Instances.BEGIN + " ASC")?.use { cursor ->
                val titleCol = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginCol = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val allDayCol = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val locationCol = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                while (cursor.moveToNext() && rows.size < 30) {
                    val title = cursor.getString(titleCol).orEmpty().take(100).ifBlank { "Untitled event" }
                    val time = if (cursor.getInt(allDayCol) == 1) "All day" else
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(cursor.getLong(beginCol)))
                    val place = if (locationCol >= 0) cursor.getString(locationCol)?.take(80).orEmpty() else ""
                    rows += if (place.isBlank()) "$time — $title" else "$time — $title ($place)"
                }
            }
            if (rows.isEmpty()) "No calendar events found for this period."
            else "Your calendar agenda:\n" + rows.joinToString("\n")
        } catch (_: SecurityException) {
            "Calendar permission was denied. Allow Calendar access in Android App Settings and try again."
        } catch (_: Exception) {
            "I couldn't read the calendar right now. Please try again."
        }
    }
}
