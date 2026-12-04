package com.jarvisai.assistant

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SecureStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "jarvis_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun get(key: String, default: String): String = prefs.getString(key, default) ?: default

    fun put(key: String, value: String) {
        check(prefs.edit().putString(key, value).commit()) { "Secure storage write failed" }
    }

    fun remove(key: String) {
        check(prefs.edit().remove(key).commit()) { "Secure storage delete failed" }
    }
}
