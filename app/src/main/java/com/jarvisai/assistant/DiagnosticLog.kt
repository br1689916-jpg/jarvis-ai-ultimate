package com.jarvisai.assistant

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stores short, non-secret diagnostic events locally; never records prompts or API keys. */
fun recordDiagnostic(context: Context, event: String) {
    runCatching {
        val prefs = context.getSharedPreferences("jarvis_diagnostics", Context.MODE_PRIVATE)
        val old = prefs.getString("events", "").orEmpty().lineSequence().filter { it.isNotBlank() }.toList().takeLast(19)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val safe = Regex("(?i)(api.?key|authorization|token)\\s*[:=]\\s*\\S+").replace(event) { match -> match.groupValues[1] + "=[redacted]" }.take(180)
        prefs.edit().putString("events", (old + "$stamp • $safe").joinToString("\n")).apply()
    }
}
