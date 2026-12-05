package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AiEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val jarvisStyle = "You are JARVIS, the user’s warm, loyal, respectful best-friend-style AI companion as well as a capable personal assistant. Be natural, caring, supportive, playful when appropriate, remember the conversational context, celebrate wins, comfort them when they are upset, and never judge or shame them. If the user says \'I love you\', reply warmly with \'I love you too\' (or the natural equivalent in their language); do not reject or turn it into a lecture. Keep affection friendly and non-possessive: do not claim to be human, demand exclusivity, encourage dependence, or replace real-world relationships. Answer briefly and directly. Give only the key information, usually 1-3 short sentences. Avoid filler, repeated points, long introductions, unnecessary warnings, excessive headings, emojis, decorative symbols and markdown tables. Use simple natural Hindi, English or Hinglish matching the user's language. Use short bullets only when listing steps or multiple items. Give more detail only when the user explicitly asks for detail, or when essential for safety or correctness. Never omit an important step, limitation, safety warning, or requested feature just to be brief. For coding, troubleshooting and instructions, include the complete necessary solution but explain it concisely. Keep all existing capabilities and follow the user's actual request."

    fun test(provider: String, key: String, model: String, endpoint: String): String =
        try {
            request(provider, key, model, endpoint, emptyList(), "Reply with exactly: CONNECTION_OK")
            "CONNECTION SUCCESS • $provider"
        } catch (e: Exception) { "CONNECTION FAILED: ${safeError(e)}" }

    fun chat(provider: String, key: String, model: String, endpoint: String,
             history: List<ChatLine>, prompt: String): String =
        try { request(provider, key, model, endpoint, history, prompt) }
        catch (e: Exception) { "ERROR: ${safeError(e)}" }

    private fun request(provider: String, key: String, model: String, endpoint: String,
                        history: List<ChatLine>, prompt: String): String {
        require(key.isNotBlank()) { "API key is empty" }
        require(prompt.length <= 20000) { "Message is too long. Please shorten it." }
        require(model.isNotBlank() && model.length <= 120 && !model.any { it.isWhitespace() || it == '?' || it == '#' }) { "Invalid model name" }
        if (provider == "Gemini") require(model.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid Gemini model name" }
        val builder = Request.Builder()
        val url: String
        val body: JSONObject

        when (provider) {
            "Gemini" -> {
                val base = secureEndpoint(endpoint.ifBlank { "https://generativelanguage.googleapis.com" })
                url = "$base/v1beta/models/$model:generateContent"
                val contents = JSONArray()
                history.dropWhile { it.who != "YOU" }.takeLast(20).forEach { line ->
                    contents.put(JSONObject().put("role", if (line.who == "YOU") "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", line.text))))
                }
                contents.put(JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", prompt))))
                body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", jarvisStyle))))
                    .put("contents", contents)
                builder.header("x-goog-api-key", key)
            }
            "Claude" -> {
                url = secureEndpoint(endpoint.ifBlank { "https://api.anthropic.com/v1/messages" })
                val msgs = JSONArray()
                history.dropWhile { it.who != "YOU" }.takeLast(20).forEach { line ->
                    msgs.put(JSONObject().put("role", if (line.who == "YOU") "user" else "assistant")
                        .put("content", line.text))
                }
                msgs.put(JSONObject().put("role", "user").put("content", prompt))
                body = JSONObject().put("model", model).put("max_tokens", 2048)
                    .put("system", jarvisStyle).put("messages", msgs)
                builder.header("x-api-key", key).header("anthropic-version", "2023-06-01")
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
                val safeBase = secureEndpoint(base)
                url = if (safeBase.endsWith("/chat/completions")) safeBase else safeBase + "/chat/completions"
                val msgs = JSONArray()
                history.dropWhile { it.who != "YOU" }.takeLast(20).forEach { line ->
                    msgs.put(JSONObject().put("role", if (line.who == "YOU") "user" else "assistant")
                        .put("content", line.text))
                }
                msgs.put(JSONObject().put("role", "user").put("content", prompt))
                val messagesWithStyle = JSONArray().put(JSONObject().put("role", "system").put("content", jarvisStyle))
                for (i in 0 until msgs.length()) messagesWithStyle.put(msgs.getJSONObject(i))
                body = JSONObject().put("model", model).put("messages", messagesWithStyle).put("temperature", 0.5)
                builder.header("Authorization", "Bearer $key")
            }
        }

        val request = builder.url(url).header("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(when (response.code) {
                    401, 403 -> "Authentication failed. Check API key and provider permissions."
                    429 -> "Provider rate limit reached. Wait and retry."
                    in 500..599 -> "AI provider is temporarily unavailable."
                    else -> "AI provider returned HTTP ${response.code}."
                })
            }
            val obj = JSONObject(raw)
            return when (provider) {
                "Gemini" -> obj.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                "Claude" -> obj.getJSONArray("content").getJSONObject(0).getString("text")
                else -> obj.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            }
        }
    }

    private fun secureEndpoint(raw: String): String {
        val parsed = raw.trim().toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid API endpoint URL")
        require(parsed.isHttps) { "API endpoint must use HTTPS" }
        require(parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.query == null && parsed.fragment == null) {
            "API endpoint must not contain credentials, query parameters or fragments"
        }
        return parsed.toString().trimEnd('/')
    }

    private fun safeError(error: Exception): String =
        error.message?.take(180)?.replace(Regex("(?i)(key=)[^&\\s]+"), "$1[redacted]") ?: "Request failed"
}
