package com.jarvisai.assistant

import android.content.Context
import java.util.UUID

/** Keeps the existing per-install social capability stable while migrating it into encrypted preferences. */
internal fun getOrCreateSocialDeviceId(context: Context): String {
    val secure = runCatching { SecureStore(context) }.getOrNull()
    if (secure != null) {
        val saved = secure.get("social_device_id", "")
        if (saved.matches(Regex("^[a-f0-9-]{16,64}$", RegexOption.IGNORE_CASE))) return saved
        val legacyPrefs = context.getSharedPreferences("jarvis_social", Context.MODE_PRIVATE)
        val migrated = legacyPrefs.getString("device_id", null)
            ?.takeIf { it.matches(Regex("^[a-f0-9-]{16,64}$", RegexOption.IGNORE_CASE)) }
            ?: UUID.randomUUID().toString()
        secure.put("social_device_id", migrated)
        legacyPrefs.edit().remove("device_id").apply()
        return migrated
    }
    val prefs = context.getSharedPreferences("jarvis_social", Context.MODE_PRIVATE)
    return prefs.getString("device_id", null)?.takeIf { it.matches(Regex("^[a-f0-9-]{16,64}$", RegexOption.IGNORE_CASE)) }
        ?: UUID.randomUUID().toString().also { prefs.edit().putString("device_id", it).apply() }
}
