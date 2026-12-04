package com.jarvisai.assistant

import org.json.JSONArray
import org.json.JSONObject

object ChatHistory {
    private const val KEY = "chat_history_v1"

    fun load(store: SecureStore): List<ChatLine> {
        return try {
            val array = JSONArray(store.get(KEY, "[]"))
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val who = item.optString("who")
                val text = item.optString("text")
                if ((who == "YOU" || who == "JARVIS") && text.isNotBlank()) ChatLine(who, text) else null
            }.takeLast(100)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(store: SecureStore, messages: List<ChatLine>) {
        val array = JSONArray()
        messages.takeLast(100).forEach { line ->
            array.put(JSONObject().put("who", line.who).put("text", line.text))
        }
        store.put(KEY, array.toString())
    }

    fun clear(store: SecureStore) {
        store.remove(KEY)
    }
}
