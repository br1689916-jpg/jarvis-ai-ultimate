package com.jarvisai.assistant

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * Encrypted local conversation history. If Android Keystore encryption is unavailable,
 * history is not persisted rather than silently falling back to plaintext.
 */
class ChatHistoryStore(context: Context) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences? = try {
        val master = MasterKey.Builder(app)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            app,
            "jarvis_chat_history_secure",
            master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        null
    }

    init {
        // Remove the old plaintext SQLite history once when upgrading from the earlier build.
        val migration = app.getSharedPreferences("jarvis_history_migration", Context.MODE_PRIVATE)
        if (!migration.getBoolean("legacy_db_removed", false)) {
            runCatching { app.deleteDatabase("jarvis_chat_history.db") }
            migration.edit().putBoolean("legacy_db_removed", true).commit()
        }
    }

    @Synchronized
    fun save(line: ChatLine) {
        val secure = prefs ?: return
        runCatching {
            val items = JSONArray(secure.getString("messages", "[]"))
            items.put(JSONObject()
                .put("speaker", line.who.take(20))
                .put("body", line.text.take(12000))
                .put("created_at", System.currentTimeMillis()))
            while (items.length() > 500) items.remove(0)
            secure.edit().putString("messages", items.toString()).commit()
        }
    }

    @Synchronized
    fun loadLast(limit: Int = 100): List<ChatLine> {
        val secure = prefs ?: return emptyList()
        return runCatching {
            val items = JSONArray(secure.getString("messages", "[]"))
            val start = (items.length() - limit.coerceIn(1, 500)).coerceAtLeast(0)
            buildList {
                for (i in start until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val speaker = item.optString("speaker", "")
                    val body = item.optString("body", "")
                    if (speaker.isNotBlank() && body.isNotBlank()) add(ChatLine(speaker, body))
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun clearHistory() {
        prefs?.edit()?.remove("messages")?.commit()
    }
}
