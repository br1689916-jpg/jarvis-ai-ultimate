package com.jarvisai.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local conversation history. Stores chat text on-device; callers should not store API keys here. */
class ChatHistoryStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "jarvis_chat_history.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "speaker TEXT NOT NULL, body TEXT NOT NULL, created_at INTEGER NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun save(line: ChatLine) {
        val values = ContentValues().apply {
            put("speaker", line.who)
            put("body", line.text)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("messages", null, values)
        writableDatabase.execSQL(
            "DELETE FROM messages WHERE id NOT IN " +
                "(SELECT id FROM messages ORDER BY id DESC LIMIT 500)"
        )
    }

    @Synchronized
    fun loadLast(limit: Int = 100): List<ChatLine> {
        val safeLimit = limit.coerceIn(1, 500)
        val result = mutableListOf<ChatLine>()
        readableDatabase.rawQuery(
            "SELECT speaker, body FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(safeLimit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(ChatLine(cursor.getString(0), cursor.getString(1)))
            }
        }
        return result.asReversed()
    }

    @Synchronized
    fun clearHistory() {
        writableDatabase.delete("messages", null, null)
    }
}
