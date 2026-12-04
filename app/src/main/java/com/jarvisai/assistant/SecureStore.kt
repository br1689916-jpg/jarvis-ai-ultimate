package com.jarvisai.assistant

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Secrets are stored only in AndroidX EncryptedSharedPreferences. Fails closed. */
class SecureStore(context: Context) {
    private val app = context.applicationContext

    init {
        // Remove any API keys saved by the old plaintext fallback, even when encryption now works.
        runCatching {
            app.getSharedPreferences("jarvis_fallback", Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
    }

    private val prefs: SharedPreferences? = try {
        val master = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            app, "jarvis_secure", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) { null }

    val isAvailable: Boolean get() = prefs != null
    fun get(key: String, default: String): String = prefs?.getString(key, default) ?: default

    /** False means encryption is unavailable; no plaintext fallback is attempted. */
    fun put(key: String, value: String): Boolean {
        val secure = prefs ?: return false
        return runCatching { secure.edit().putString(key, value).commit() }.getOrDefault(false)
    }

    fun remove(key: String): Boolean {
        val secure = prefs ?: return false
        return runCatching { secure.edit().remove(key).commit() }.getOrDefault(false)
    }
}
