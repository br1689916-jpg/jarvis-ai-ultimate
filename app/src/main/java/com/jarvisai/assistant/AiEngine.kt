package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AiEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun test(provider: String, key: String, model: String, endpoint: String): String {
        return try {
            request(provider, key, model, endpoint, emptyList(), "Reply with exactly: CONNECTION_OK")
            "CONNECTION SUCCESS • $provider"
        } catch (e: Exception) { "CONNECTION FAILED: ${e.message ?: "Unknown error"}" }
    }

    fun chat(provider: String, key: String, model: String, endpoint: String, history: List<ChatLine>, prompt: String): String {
        return try { request(provider, key, model, endpoint, history, prompt) }
        catch (e: Exception) { "ERROR: ${e.message ?: "Request failed"}" }
    }

    private fun request(provider: String, key: String, model: String, endpoint: String,
                        history: List<ChatLine>, prompt: String): String {
        require(key.isNotBlank()) { "API key is empty" }
        val url: String
        val body: JSONObject
        val builder = Request.Builder()
        when (provider) {
            "Gemini" -> {
                url = (if (endpoint.isNotBlank()) endpoint.trimEnd('/') else "https://generativelanguage.googleapis.com") +
                    "/v1beta/models/$model:generateContent?key=$key"
                val parts = JSONArray().put(JSONObject().put("text", prompt))
                body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                builder.header("Content-Type", "application/json")
            }
            "Claude" -> {
                url = if (endpoint.isNotBlank()) endpoint else "https://api.anthropic.com/v1/messages"
                val msgs = JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
                body = JSONObject().put("model", model).put("max_tokens", 1024).put("messages", msgs)
                builder.header("x-api-key", key).header("anthropic-version", "2023-06-01")
                    .header("anthropic-dangerous-direct-browser-access", "true")
            }
            else -> {
                val base = when (provider) {
                    "OpenAI" -> "https://api.openai.com/v1"
                    "Groq" -> "https://api.groq.com/openai/v1"
                    "OpenRouter" -> "https://openrouter.ai/api/v1"
                    "DeepSeek" -> "https://api.deepseek.com/v1"
                    else -> endpoint
                }
                require(base.isNotBlank()) { "Custom API URL required" }
                url = if (base.endsWith("/chat/completions")) base else base.trimEnd('/') + "/chat/completions"
                val msgs = JSONArray()
                history.forEach { msgs.put(JSONObject().put("role", if (it.who == "YOU") "user" else "assistant").put("content", it.text)) }
                msgs.put(JSONObject().put("role", "user").put("content", prompt))
                body = JSONObject().put("model", model).put("messages", msgs).put("temperature", 0.7)
                builder.header("Authorization", "Bearer $key")
            }
        }
        val req = builder.url(url).post(body.toString().toRequestBody(jsonType)).build()
        client.newCall(req).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}: ${raw.take(350)}")
            val obj = JSONObject(raw)
            return when (provider) {
                "Gemini" -> obj.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                "Claude" -> obj.getJSONArray("content").getJSONObject(0).getString("text")
                else -> obj.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            }
        }
    }
}
