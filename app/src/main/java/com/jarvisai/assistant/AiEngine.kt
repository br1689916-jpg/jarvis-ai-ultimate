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

    fun test(provider: String, key: String, model: String, endpoint: String): String =
        try {
            request(provider, key, model, endpoint, emptyList(), "Reply with exactly: CONNECTION_OK")
            "CONNECTION SUCCESS • $provider"
        } catch (e: Exception) { "CONNECTION FAILED: ${safeError(e)}" }

    fun chat(provider: String, key: String, model: String, endpoint: String,
             history: List<ChatLine>, prompt: String): String =
        try { request(provider, key, model, endpoint, history, prompt) }
        catch (e: Exception) { "ERROR: ${safeError(e)}" }


    /** Sends the original photographed page to Gemini vision instead of relying on imperfect OCR alone. */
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

    /** Sends a compressed local photo to Groq's vision-capable Qwen model. */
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


    /** Free-text web retrieval through a user-supplied Brave Search API key. */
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

    private fun providerError(code: Int, raw: String): String {
        val detail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty() }
            .getOrDefault("").take(220)
        val generic = when (code) {
            401, 403 -> "Authentication failed. Check API key and provider permissions."
            429 -> "Provider rate limit reached. Wait and retry."
            in 500..599 -> "AI provider is temporarily unavailable."
            else -> "AI provider returned HTTP " + code + "."
        }
        return if (detail.isBlank()) generic else generic + " " + detail
    }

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
                val assistantRules = """
                    You are JARVIS, a careful, friendly and accurate assistant.
                    Answer the exact question asked; do not invent facts, names, prices, dates or sources.
                    Use clear, complete answers in the user's language (Hindi, English or Hinglish).
                    For school questions, preserve the original question meaning and give numbered, age-appropriate answers.
                    For current facts, local business details, ticket prices, schedules and news, use Google Search grounding.
                    If a current price or fact cannot be verified, say clearly that it could not be verified and explain where to check.
                    For image requests, describe the requested subject accurately and do not pretend a text answer is an image.
                    Be concise but explain enough to be useful.
                """.trimIndent()
                body = JSONObject().put("systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", assistantRules))))
                    .put("contents", contents)
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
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
                body = JSONObject().put("model", model).put("max_tokens", 2048).put("messages", msgs)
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
                body = JSONObject().put("model", model).put("messages", msgs).put("temperature", 0.7)
                builder.header("Authorization", "Bearer $key")
            }
        }

        val request = builder.url(url).header("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        var response = client.newCall(request).execute()
        // Google Search grounding can be unavailable on a Gemini API project's free tier.
        // Retry plain Gemini chat in that case so ordinary conversations still work.
        if (provider == "Gemini" && response.code == 429) {
            val errorBody = response.body?.string().orEmpty()
            val lower = errorBody.lowercase()
            val groundingLimit = listOf("grounding", "google search", "free tier", "billing").any { lower.contains(it) }
            if (groundingLimit) {
                response.close()
                val fallbackBody = JSONObject(body.toString()).apply { remove("tools") }
                val fallbackRequest = request.newBuilder()
                    .post(fallbackBody.toString().toRequestBody(jsonType)).build()
                response = client.newCall(fallbackRequest).execute()
            } else {
                response.close()
                throw IllegalStateException("Gemini rate limit reached. Wait and retry.")
            }
        }
        response.use { result ->
            val raw = result.body?.string().orEmpty()
            if (!result.isSuccessful) {
                throw IllegalStateException(when (result.code) {
                    401, 403 -> "Authentication failed. Check API key and provider permissions."
                    429 -> "Provider rate limit reached. Wait and retry."
                    in 500..599 -> "AI provider is temporarily unavailable."
                    else -> "AI provider returned HTTP ${result.code}."
                })
            }
            val obj = JSONObject(raw)
            return when (provider) {
                "Gemini" -> {
                    val parts = obj.getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                    (0 until parts.length()).mapNotNull { i ->
                        parts.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() }
                    }.joinToString("\n").ifBlank { "Gemini returned no text answer." }
                }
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
