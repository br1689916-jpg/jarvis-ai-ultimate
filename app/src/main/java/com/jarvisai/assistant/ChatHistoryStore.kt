package com.jarvisai.assistant

import android.content.Context

/**
 * Adapter over the encrypted ChatHistory store used by the Lens/core branch.
 * Keeps dashboard history actions on the same encrypted conversation data.
 */
class ChatHistoryStore(context: Context) {
    private val secureStore = SecureStore(context.applicationContext)
    fun loadLast(limit: Int = 100): List<ChatLine> = ChatHistory.load(secureStore).takeLast(limit.coerceIn(1, 500))
    fun clearHistory() = ChatHistory.clear(secureStore)
}
