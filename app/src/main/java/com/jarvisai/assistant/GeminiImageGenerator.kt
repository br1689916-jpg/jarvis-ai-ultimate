package com.jarvisai.assistant

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import android.util.Base64
import java.util.concurrent.TimeUnit

object GeminiImageGenerator {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(100, TimeUnit.SECONDS)
        .build()

    fun generate(apiKey: String, prompt: String): ByteArray {
        require(apiKey.isNotBlank()) { "Gemini API key is missing. Add it in Settings." }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-image:generateContent"
            .toHttpUrl().newBuilder().addQueryParameter("key", apiKey).build()
        val requestJson = JSONObject()
            .put("contents", org.json.JSONArray().put(
                JSONObject().put("role", "user").put("parts", org.json.JSONArray().put(
                    JSONObject().put("text", "Generate one high-quality image for this request. Return an image, not only a description. Prompt: $prompt")
                ))
            ))
            .put("generationConfig", JSONObject().put("responseModalities", org.json.JSONArray().put("TEXT").put("IMAGE")))
        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Gemini image service returned HTTP ${response.code}")
            }
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini did not return an image. Try another prompt.")
            for (i in 0 until candidates.length()) {
                val parts = candidates.optJSONObject(i)?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                for (j in 0 until parts.length()) {
                    val inline = parts.optJSONObject(j)?.optJSONObject("inlineData") ?: continue
                    val encoded = inline.optString("data")
                    if (encoded.isNotBlank()) return Base64.decode(encoded, Base64.DEFAULT)
                }
            }
            throw IllegalStateException("Gemini returned text but no image. Try saying: Generate an image of ...")
        }
    }
    fun edit(apiKey: String, prompt: String, imageBytes: ByteArray, mimeType: String): ByteArray {
        require(apiKey.isNotBlank()) { "Gemini API key is missing. Add it in Settings." }
        require(mimeType in setOf("image/jpeg", "image/png", "image/webp")) { "Use a JPG, PNG or WEBP photo for AI editing." }
        require(imageBytes.isNotEmpty() && imageBytes.size <= 8 * 1024 * 1024) { "Photo is empty or larger than 8 MB." }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-image:generateContent"
            .toHttpUrl().newBuilder().addQueryParameter("key", apiKey).build()
        val parts = org.json.JSONArray()
            .put(JSONObject().put("text", "Edit the supplied photo according to this instruction: $prompt. Preserve the main subject and realistic details unless the instruction requests otherwise. Return the edited image, not only a description."))
            .put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", mimeType)
                .put("data", Base64.encodeToString(imageBytes, Base64.NO_WRAP))))
        val requestJson = JSONObject()
            .put("contents", org.json.JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseModalities", org.json.JSONArray().put("TEXT").put("IMAGE")))
        val request = Request.Builder().url(url).header("Content-Type", "application/json")
            .post(requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Gemini image edit failed: HTTP ${response.code}")
            }
            val candidates = JSONObject(body).optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini did not return an edited image.")
            for (i in 0 until candidates.length()) {
                val responseParts = candidates.optJSONObject(i)?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                for (j in 0 until responseParts.length()) {
                    val inline = responseParts.optJSONObject(j)?.optJSONObject("inlineData") ?: continue
                    val encoded = inline.optString("data")
                    if (encoded.isNotBlank()) return Base64.decode(encoded, Base64.DEFAULT)
                }
            }
            throw IllegalStateException("AI returned no edited image. Try a shorter edit instruction.")
        }
    }

}
