package com.jarvisai.assistant

import org.json.JSONArray
import org.json.JSONObject

object ChatHistory {
    private const val KEY = "chat_history_v1"
    private const val MAX_MESSAGES = 60
    private const val MAX_TEXT_CHARS = 12000

    fun load(store: SecureStore): List<ChatLine> {
        return try {
            val array = JSONArray(store.get(KEY, "[]"))
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val who = item.optString("who")
                val text = item.optString("text")
                if ((who == "YOU" || who == "JARVIS") && text.isNotBlank()) ChatLine(who, text) else null
            }.takeLast(MAX_MESSAGES)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(store: SecureStore, messages: List<ChatLine>) {
        val array = JSONArray()
        messages.takeLast(MAX_MESSAGES).forEach { line ->
            val safeWho = if (line.who == "YOU" || line.who == "JARVIS") line.who else return@forEach
            val safeText = line.text.takeLast(MAX_TEXT_CHARS)
            if (safeText.isNotBlank()) array.put(JSONObject().put("who", safeWho).put("text", safeText))
        }
        store.put(KEY, array.toString())
    }

    fun clear(store: SecureStore) {
        store.remove(KEY)
    }
}
