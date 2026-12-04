package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.net.URI
import java.net.InetAddress

object AiEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun test(provider: String, key: String, model: String, endpoint: String): String =
        try {
            request(provider, key, model, endpoint, emptyList(), "Reply with exactly: CONNECTION_OK")
            "CONNECTION SUCCESS • $provider"
        } catch (e: Exception) {
            "CONNECTION FAILED • ${safeError(e)}"
        }

    fun chat(provider: String, key: String, model: String, endpoint: String, history: List<ChatLine>, prompt: String): String =
        chatWithImage(provider, key, model, endpoint, history, prompt, null)

    fun chatWithImage(
        provider: String, key: String, model: String, endpoint: String,
        history: List<ChatLine>, prompt: String, imageBase64: String?
    ): String = try {
        request(provider, key, model, endpoint, history, prompt, imageBase64)
    } catch (e: Exception) {
        "ERROR: ${safeError(e)}"
    }

    private fun executeWithRetry(request: Request): String {
        var lastFailure: Exception? = null
        for (attempt in 0..2) {
            try {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) return response.body?.string().orEmpty()
                    val failure = IllegalStateException("HTTP ${response.code}")
                    if ((response.code == 429 || response.code in 500..599) && attempt < 2) {
                        lastFailure = failure
                    } else {
                        throw failure
                    }
                }
            } catch (error: java.io.IOException) {
                lastFailure = error
                if (attempt == 2) throw error
            }
            Thread.sleep(500L * (attempt + 1))
        }
        throw lastFailure ?: IllegalStateException("Request failed after retries")
    }

    private fun safeError(error: Exception): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("401") || message.contains("403") -> "API key invalid or provider access denied"
            message.contains("429") -> "Rate limit or quota reached. Please retry later"
            message.contains("UnknownHost") || message.contains("timeout", true) -> "Network unavailable or request timed out"
            message.startsWith("HTTP ") -> message.substringBefore(":").take(80)
            else -> error.javaClass.simpleName.ifBlank { "Request failed" }
        }
    }

    private fun request(
        provider: String,
        key: String,
        model: String,
        endpoint: String,
        history: List<ChatLine>,
        prompt: String,
        imageBase64: String? = null
    ): String {
        require(key.isNotBlank()) { "API key is empty" }
        require(model.isNotBlank()) { "Model ID is empty" }

        val url: String
        val body: JSONObject
        val builder = Request.Builder().header("Content-Type", "application/json")

        when (provider) {
            "Gemini" -> {
                val base = endpoint.trim().ifBlank { "https://generativelanguage.googleapis.com" }.trimEnd('/')
                url = "$base/v1beta/models/$model:generateContent"
                val contents = JSONArray()
                history.takeLast(12).forEach { line ->
                    contents.put(
                        JSONObject()
                            .put("role", if (line.who == "YOU") "user" else "model")
                            .put("parts", JSONArray().put(JSONObject().put("text", line.text)))
                    )
                }
                val userParts = JSONArray().put(JSONObject().put("text", prompt))
                if (!imageBase64.isNullOrBlank()) {
                    userParts.put(JSONObject().put("inlineData",
                        JSONObject().put("mimeType", "image/jpeg").put("data", imageBase64)))
                }
                contents.put(JSONObject().put("role", "user").put("parts", userParts))
                body = JSONObject().put("contents", contents)
                    .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 2048))
                builder.header("x-goog-api-key", key)
            }
            "Claude" -> {
                url = endpoint.trim().ifBlank { "https://api.anthropic.com/v1/messages" }
                val msgs = JSONArray()
                history.takeLast(12).forEach { line ->
                    msgs.put(JSONObject().put("role", if (line.who == "YOU") "user" else "assistant").put("content", line.text))
                }
                val userContent: Any = if (imageBase64.isNullOrBlank()) prompt else JSONArray()
                    .put(JSONObject().put("type", "text").put("text", prompt))
                    .put(JSONObject().put("type", "image").put("source",
                        JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", imageBase64)))
                msgs.put(JSONObject().put("role", "user").put("content", userContent))
                body = JSONObject().put("model", model).put("max_tokens", 2048).put("messages", msgs)
                builder.header("x-api-key", key).header("anthropic-version", "2023-06-01")
            }
            else -> {
                val base = when (provider) {
                    "OpenAI" -> "https://api.openai.com/v1"
                    "Groq" -> "https://api.groq.com/openai/v1"
                    "OpenRouter" -> "https://openrouter.ai/api/v1"
                    "DeepSeek" -> "https://api.deepseek.com/v1"
                    else -> endpoint.trim()
                }
                require(base.isNotBlank()) { "Custom API URL required" }
                url = if (base.endsWith("/chat/completions")) base else base.trimEnd('/') + "/chat/completions"
                val msgs = JSONArray()
                history.takeLast(12).forEach { line ->
                    msgs.put(JSONObject().put("role", if (line.who == "YOU") "user" else "assistant").put("content", line.text))
                }
                val userContent: Any = if (imageBase64.isNullOrBlank()) prompt else JSONArray()
                    .put(JSONObject().put("type", "text").put("text", prompt))
                    .put(JSONObject().put("type", "image_url").put("image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")))
                msgs.put(JSONObject().put("role", "user").put("content", userContent))
                body = JSONObject().put("model", model).put("messages", msgs).put("temperature", 0.7)
                builder.header("Authorization", "Bearer $key")
            }
        }

        val parsedUrl = URI(url)
        require(parsedUrl.scheme.equals("https", ignoreCase = true)) { "API endpoint must use HTTPS" }
        require(!parsedUrl.host.isNullOrBlank() && parsedUrl.userInfo == null && parsedUrl.fragment == null) {
            "API endpoint URL is invalid"
        }
        val host = parsedUrl.host.lowercase().removePrefix("[").removeSuffix("]")
        require(!host.equals("localhost", true) && !host.endsWith(".local")) {
            "Private or local API endpoints are not allowed"
        }
        // Also inspect DNS results to reject custom hosts resolving to private addresses.
        val resolvedAddresses = InetAddress.getAllByName(host)
        require(resolvedAddresses.isNotEmpty() && resolvedAddresses.all { address ->
            !address.isAnyLocalAddress && !address.isLoopbackAddress &&
                !address.isLinkLocalAddress && !address.isSiteLocalAddress &&
                !address.isMulticastAddress
        }) { "Private or local API endpoints are not allowed" }
        val request = builder.url(url).post(body.toString().toRequestBody(jsonType)).build()
        val raw = executeWithRetry(request)
        val obj = JSONObject(raw)
            return when (provider) {
                "Gemini" -> {
                    val candidates = obj.optJSONArray("candidates") ?: throw IllegalStateException("No response candidate")
                    val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                        ?: throw IllegalStateException("Empty AI response")
                    (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text") }
                        .filter { it.isNotBlank() }.joinToString("\n")
                        .ifBlank { throw IllegalStateException("Empty AI response") }
                }
                "Claude" -> {
                    val blocks = obj.optJSONArray("content") ?: throw IllegalStateException("Empty AI response")
                    (0 until blocks.length()).mapNotNull { blocks.optJSONObject(it)?.optString("text") }
                        .filter { it.isNotBlank() }.joinToString("\n")
                        .ifBlank { throw IllegalStateException("Empty AI response") }
                }
                else -> obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                    ?.optString("content")?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Empty AI response")
            }
        }
    }
}
