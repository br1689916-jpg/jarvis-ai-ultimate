package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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

    fun analyzeGeminiImage(key: String, model: String, imageDataUrl: String, prompt: String): String {
        require(key.isNotBlank()) { "Gemini API key is empty. Open Settings and save your key." }
        val prefix = "data:image/jpeg;base64,"
        require(imageDataUrl.startsWith(prefix)) { "Invalid image data." }
        val encoded = imageDataUrl.removePrefix(prefix)
        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", encoded)))
        val body = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("role", "user").put("parts", parts)
        )).put("generationConfig", JSONObject().put("temperature", 0.2).put("maxOutputTokens", 2200))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", key).header("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException(providerError(response.code, raw))
            val outputParts = JSONObject(raw).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val answer = (0 until outputParts.length()).mapNotNull { i ->
                outputParts.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() }
            }.joinToString("\n").trim()
            if (answer.isBlank()) throw IllegalStateException("Gemini vision returned an empty answer.")
            return answer
        }
    }

    fun analyzeGroqImage(key: String, imageDataUrl: String, prompt: String): String {
        require(key.isNotBlank()) { "Groq API key is empty. Open Settings and save your key." }
        require(imageDataUrl.startsWith("data:image/jpeg;base64,")) { "Invalid image data." }
        val content = JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url")
                .put("image_url", JSONObject().put("url", imageDataUrl)))
        val body = JSONObject()
            .put("model", "qwen/qwen3.8-27b")
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            .put("temperature", 0.2)
            .put("max_completion_tokens", 1800)
        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .header("Authorization", "Bearer " + key)
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException(providerError(response.code, raw))
            val answer = JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content").trim()
            if (answer.isBlank()) throw IllegalStateException("Vision model returned an empty answer.")
            return answer
        }
    }

    fun searchBrave(key: String, query: String): String {
        require(key.isNotBlank()) { "Brave Search API key is not configured." }
        val url = "https://api.search.brave.com/res/v1/web/search".toHttpUrlOrNull()!!
            .newBuilder().addQueryParameter("q", query.take(400))
            .addQueryParameter("count", "6").addQueryParameter("safesearch", "moderate").build()
        val request = Request.Builder().url(url)
            .header("X-Subscription-Token", key)
            .header("Accept", "application/json").get().build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Web search failed (HTTP ${response.code}).")
            val results = JSONObject(raw).optJSONObject("web")?.optJSONArray("results")
                ?: return "No web search results were returned."
            val items = (0 until minOf(results.length(), 6)).mapNotNull { i ->
                val item = results.optJSONObject(i) ?: return@mapNotNull null
                val title = item.optString("title").take(180)
                val description = item.optString("description").take(500)
                val link = item.optString("url").take(500)
                if (title.isBlank() || link.isBlank()) null else "- $title\n  $description\n  Source: $link"
            }
            return if (items.isEmpty()) "No useful web search results were found." else items.joinToString("\n")
        }
    }

    private fun executeWithRetry(request: Request, groundingFallback: Request? = null): String {
        var lastFailure: Exception? = null
        for (attempt in 0..2) {
            try {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) return response.body?.string().orEmpty()
                    val rawError = response.body?.string().orEmpty()
                    val groundingLimit = response.code == 429 && groundingFallback != null &&
                        listOf("grounding", "google search", "google_search", "billing", "free tier")
                            .any { rawError.contains(it, ignoreCase = true) }
                    if (groundingLimit) {
                        client.newCall(groundingFallback!!).execute().use { fallbackResponse ->
                            val fallbackBody = fallbackResponse.body?.string().orEmpty()
                            if (fallbackResponse.isSuccessful) return fallbackBody
                            throw IllegalStateException(providerError(fallbackResponse.code, fallbackBody))
                        }
                    }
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

    private fun providerError(code: Int, raw: String): String {
        val detail = runCatching {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("").take(220)
        val generic = when (code) {
            401, 403 -> "Authentication failed. Check API key and provider permissions."
            429 -> "Provider rate limit reached. Wait and retry."
            in 500..599 -> "AI provider is temporarily unavailable."
            else -> "AI provider returned HTTP $code."
        }
        return if (detail.isBlank()) generic else "$generic $detail"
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
                val assistantRules = """
                    You are JARVIS, a careful, friendly and accurate assistant.
                    Answer the exact question asked; do not invent facts, names, prices, dates or sources.
                    Use clear, complete answers in the user's language (Hindi, English or Hinglish).
                    For school questions, preserve the original question meaning and give numbered, age-appropriate answers.
                    For current facts, local business details, ticket prices, schedules and news, use Google Search grounding when available.
                    If a current price or fact cannot be verified, say clearly that it could not be verified.
                    For image requests, never pretend a text answer is an image.
                    Be concise but useful.
                """.trimIndent()
                body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", assistantRules))))
                    .put("contents", contents)
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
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
        val groundingFallback = if (provider == "Gemini") {
            val fallbackBody = JSONObject(body.toString()).apply { remove("tools") }
            request.newBuilder().post(fallbackBody.toString().toRequestBody(jsonType)).build()
        } else null
        val raw = executeWithRetry(request, groundingFallback)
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
