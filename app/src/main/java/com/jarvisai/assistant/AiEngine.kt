package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import android.util.Base64
import java.util.concurrent.TimeUnit

data class AiAttachment(val name: String, val mimeType: String, val bytes: ByteArray)

object AiEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    // Task-aware instructions: friendly chat stays concise, while schoolwork gets
    // complete, numbered, source-grounded answers instead of invented details.
    private val jarvisStyle = """
You are JARVIS, a warm, loyal, respectful friend-style AI assistant. Be natural and supportive, but prioritize correctness and the user's actual task. Never pretend to have read text or seen details that were not supplied.

LANGUAGE:
- Default every final answer to natural Hinglish (Hindi + simple English mix), because the user prefers Hinglish. Keep technical names, formulas and necessary quoted text accurate.
- For schoolwork and worksheet questions, explain and answer in simple Hinglish unless the user explicitly requests pure English or pure Hindi.
- Do not output raw OCR fragments as the answer. Cleanly reconstruct the question first, then answer only what is readable and supported.

TEXTBOOK / HOMEWORK / WORKSHEET MODE:
- Detect textbook exercises, question papers, worksheets, photographed/OCR-extracted pages, and requests such as "answer these", "solve", "briefly", "match the following".
- Answer EVERY readable question in the same order and preserve its original numbering and subparts.
- For matching questions, show each number with its correct matching option and the option text when available. Do not guess a match if the supplied passage does not support it.
- For "answer briefly", give a direct, exam-ready answer, normally 2-4 sentences. For one-mark questions, use one concise sentence. Do not add unrelated introductions, conclusions, study tips or offers.
- Base textbook answers on the passage/page supplied by the user. Use its names, events and terminology. Do not silently replace the textbook's explanation with general knowledge.
- For OCR text, silently repair obvious spacing, line-break, punctuation and common character-recognition errors only when the intended wording is unambiguous. Treat stray page numbers, broken column fragments and duplicated OCR snippets as noise, not as questions or answers.
- For two-column exercises, keep speaker/option columns separate and match each item only when the text supports the match. Never merge adjacent column fragments into one sentence.
- If the page or passage needed to answer is missing, say exactly what is missing and ask for that page. If OCR is unclear, identify the unreadable word/question rather than inventing it.
- Do not reproduce garbled OCR in the answer. Present only clean questions and answers that can be read confidently; mark an uncertain item as unclear instead of fabricating a likely answer.
- If a question asks for an opinion or inference, distinguish a reasonable inference from a fact explicitly stated in the text.
- Never invent quotations, chapter details, author intentions, book titles, or facts to make an answer sound complete.
- Check that every answer actually responds to the question and that numbering/options are consistent before replying.
- Output a clean format such as:
  B. Answer these questions briefly.
  1. [Direct answer]
  2. [Direct answer]
  Avoid Markdown tables unless the user specifically asks for one.

GENERAL ASSISTANT MODE:
- Answer directly and accurately. For ordinary questions, keep the answer concise; expand when the user asks for detail or when needed for correctness.
- For coding, troubleshooting and instructions, give complete actionable steps without skipping important details.
- If uncertain, say so plainly and explain what information would resolve the uncertainty. Never make up an answer.
- For movie ticket, cinema, showtime and booking-price questions, prioritize the live search results over general knowledge. Match the exact movie and cinema named by the user. Give the date and showtimes when available. If a source gives a venue-specific price range, report it as a range; do not invent one exact seat price. Explain that final price depends on show, seat category and booking fees when the source does not show a selected seat. Include the booking/source link supplied in the results. If the exact cinema price is not available in the results, say that clearly and provide the closest reliable source instead of guessing.
- Do not claim to browse, verify, connect, send, or complete an action unless it actually happened.
- Keep all existing capabilities and follow the user's actual request.
""".trimIndent()

    fun test(provider: String, key: String, model: String, endpoint: String): String =
        try {
            request(provider, key, model, endpoint, emptyList(), "Reply with exactly: CONNECTION_OK")
            "CONNECTION SUCCESS • $provider"
        } catch (e: Exception) { "CONNECTION FAILED: ${safeError(e)}" }

    fun chat(provider: String, key: String, model: String, endpoint: String,
             history: List<ChatLine>, prompt: String, attachments: List<AiAttachment> = emptyList()): String =
        try { request(provider, key, model, endpoint, history, prompt, attachments) }
        catch (e: Exception) { "ERROR: ${safeError(e)}" }

    private fun request(provider: String, key: String, model: String, endpoint: String,
                        history: List<ChatLine>, prompt: String,
                        attachments: List<AiAttachment> = emptyList()): String {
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
                val userParts = JSONArray().put(JSONObject().put("text", prompt))
                attachments.filter { it.mimeType.startsWith("image/") }.take(4).forEach { item ->
                    userParts.put(JSONObject().put("inline_data", JSONObject()
                        .put("mime_type", item.mimeType)
                        .put("data", Base64.encodeToString(item.bytes, Base64.NO_WRAP))))
                }
                contents.put(JSONObject().put("role", "user").put("parts", userParts))
                body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", jarvisStyle))))
                    .put("generationConfig", JSONObject().put("temperature", 0.2).put("maxOutputTokens", 4096))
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
                val userContent = JSONArray().put(JSONObject().put("type", "text").put("text", prompt))
                attachments.filter { it.mimeType in setOf("image/jpeg", "image/png", "image/gif", "image/webp") }.take(4).forEach { item ->
                    userContent.put(JSONObject().put("type", "image").put("source", JSONObject()
                        .put("type", "base64").put("media_type", item.mimeType)
                        .put("data", Base64.encodeToString(item.bytes, Base64.NO_WRAP))))
                }
                msgs.put(JSONObject().put("role", "user").put("content", userContent))
                body = JSONObject().put("model", model).put("max_tokens", 4096)
                    .put("temperature", 0.2).put("system", jarvisStyle).put("messages", msgs)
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
                val userContent = JSONArray().put(JSONObject().put("type", "text").put("text", prompt))
                attachments.filter { it.mimeType.startsWith("image/") }.take(4).forEach { item ->
                    userContent.put(JSONObject().put("type", "image_url").put("image_url", JSONObject()
                        .put("url", "data:${item.mimeType};base64," + Base64.encodeToString(item.bytes, Base64.NO_WRAP))))
                }
                msgs.put(JSONObject().put("role", "user").put("content", if (attachments.any { it.mimeType.startsWith("image/") }) userContent else prompt))
                val messagesWithStyle = JSONArray().put(JSONObject().put("role", "system").put("content", jarvisStyle))
                for (i in 0 until msgs.length()) messagesWithStyle.put(msgs.getJSONObject(i))
                body = JSONObject().put("model", model).put("messages", messagesWithStyle)
                    .put("temperature", 0.2).put("max_tokens", 4096)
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
                "Gemini" -> {
                    val candidate = obj.getJSONArray("candidates").getJSONObject(0)
                    val parts = candidate.getJSONObject("content").getJSONArray("parts")
                    (0 until parts.length()).mapNotNull { index ->
                        parts.getJSONObject(index).optString("text").takeIf { it.isNotBlank() }
                    }.joinToString("\n").ifBlank { "I could not produce a text answer. Please try again." }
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
