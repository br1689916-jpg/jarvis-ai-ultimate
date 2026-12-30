package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Opt-in Home Assistant REST bridge. Commands require a separate voice confirmation. */
object HomeAssistantClient {
    private const val URL_KEY = "home_assistant_url"
    private const val TOKEN_KEY = "home_assistant_token"
    private const val PENDING_KEY = "home_assistant_pending"
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS).build()
    private val allowed = mapOf(
        "light" to setOf("turn_on", "turn_off"),
        "switch" to setOf("turn_on", "turn_off"),
        "fan" to setOf("turn_on", "turn_off"),
        "cover" to setOf("open_cover", "close_cover"),
        "scene" to setOf("turn_on"),
        "script" to setOf("turn_on")
    )
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    data class Action(val domain: String, val service: String, val entityId: String) {
        fun display(): String = service + " " + entityId
    }

    fun parseCommand(raw: String): Action? {
        val match = Regex("(?i)^smart home (turn on|turn off|open|close) ([a-z_]+\\.[a-z0-9_]+)$")
            .matchEntire(raw.trim()) ?: return null
        val entity = match.groupValues[2].lowercase()
        val domain = entity.substringBefore('.')
        val service = when (match.groupValues[1].lowercase()) {
            "turn on" -> "turn_on"
            "turn off" -> "turn_off"
            "open" -> "open_cover"
            "close" -> "close_cover"
            else -> return null
        }
        if (service !in (allowed[domain] ?: return null)) return null
        return Action(domain, service, entity)
    }

    fun saveSettings(store: SecureStore, url: String, token: String): String? {
        val cleanUrl = url.trim().trimEnd('/')
        val parsed = cleanUrl.toHttpUrlOrNull() ?: return "Enter a valid HTTPS Home Assistant URL."
        if (parsed.scheme != "https" || parsed.username.isNotEmpty() || parsed.password.isNotEmpty() ||
            parsed.query != null || parsed.fragment != null || parsed.encodedPath != "/") {
            return "For security, use an HTTPS server root URL only (no path, query or embedded credentials)."
        }
        if (token.trim().length < 20) return "Home Assistant long-lived access token looks too short."
        store.put(URL_KEY, cleanUrl)
        store.put(TOKEN_KEY, token.trim())
        store.remove(PENDING_KEY)
        return null
    }

    fun clearSettings(store: SecureStore) {
        store.remove(URL_KEY)
        store.remove(TOKEN_KEY)
        store.remove(PENDING_KEY)
    }

    fun settingsReady(store: SecureStore): Boolean =
        store.get(URL_KEY, "").isNotBlank() && store.get(TOKEN_KEY, "").isNotBlank()

    fun handle(context: android.content.Context, store: SecureStore, raw: String): String? {
        val input = raw.trim()
        if (input.equals("cancel smart home", true)) {
            store.remove(PENDING_KEY)
            return "Smart Home action cancelled."
        }
        if (input.equals("confirm smart home", true)) {
            val pending = store.get(PENDING_KEY, "")
            store.remove(PENDING_KEY)
            if (pending.isBlank()) return "No Smart Home action is waiting for confirmation."
            val action = runCatching {
                val j = JSONObject(pending)
                Action(j.getString("domain"), j.getString("service"), j.getString("entity_id"))
            }.getOrNull() ?: return "Pending Smart Home action was invalid."
            return execute(store, action)
        }
        if (input.equals("smart home status", true) || input.equals("home assistant status", true)) {
            if (!settingsReady(store)) return "Home Assistant is not configured. Open Settings → Smart Home and add your HTTPS server URL and access token."
            return "Home Assistant connection is configured. Say 'smart home turn on light.kitchen' to preview an action."
        }
        val action = parseCommand(input) ?: return null
        if (!settingsReady(store)) return "Home Assistant is not configured. Open Settings → Smart Home and add your HTTPS server URL and access token."
        store.put(PENDING_KEY, JSONObject().put("domain", action.domain)
            .put("service", action.service).put("entity_id", action.entityId).toString())
        return "Smart Home action ready: " + action.display() + ". Say 'confirm smart home' to execute, or 'cancel smart home' to cancel."
    }

    private fun execute(store: SecureStore, action: Action): String {
        val base = store.get(URL_KEY, "").toHttpUrlOrNull()
            ?: return "Home Assistant URL is invalid. Recheck Smart Home settings."
        val token = store.get(TOKEN_KEY, "")
        if (token.isBlank() || action.service !in (allowed[action.domain] ?: return "This Home Assistant action is not allowed.")) {
            return "Smart Home credentials or action policy is invalid."
        }
        val endpoint = base.newBuilder()
            .addPathSegments("api/services/" + action.domain + "/" + action.service).build()
        val body = JSONObject().put("entity_id", action.entityId).toString().toRequestBody(jsonType)
        val request = Request.Builder().url(endpoint).header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json").post(body).build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) "Home Assistant accepted the action: " + action.display() + "."
                else "Home Assistant returned HTTP " + response.code + ". Check server access and entity ID."
            }
        } catch (_: Exception) {
            "Could not reach Home Assistant. Check the HTTPS URL and network connection."
        }
    }
}
