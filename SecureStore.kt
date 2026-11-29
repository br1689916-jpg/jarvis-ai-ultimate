package com.jarvisai.assistant

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SecureStore(context: Context) {
    private val prefs = try {
        val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(context, "jarvis_secure", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    } catch (_: Exception) {
        context.getSharedPreferences("jarvis_fallback", Context.MODE_PRIVATE)
    }
    fun get(key: String, default: String) = prefs.getString(key, default) ?: default
    fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
}
