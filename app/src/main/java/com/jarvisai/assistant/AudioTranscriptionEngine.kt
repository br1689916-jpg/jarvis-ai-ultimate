package com.jarvisai.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AudioTranscriptionEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()

    fun transcribe(apiKey: String, filename: String, mimeType: String, bytes: ByteArray): String {
        require(apiKey.isNotBlank()) { "Groq API key missing. Add it in Settings → AI Provider." }
        require(bytes.isNotEmpty() && bytes.size <= 25 * 1024 * 1024) { "Audio must be between 1 byte and 25 MB." }
        val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "audio-file" }
        val mediaType = (mimeType.takeIf { it.startsWith("audio/") } ?: "application/octet-stream").toMediaType()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", "whisper-large-v3-turbo")
            .addFormDataPart("response_format", "json")
            .addFormDataPart("file", safeName, bytes.toRequestBody(mediaType))
            .build()
        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/audio/transcriptions")
            .header("Authorization", "Bearer " + apiKey)
            .post(body).build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException("Audio transcription failed (HTTP ${response.code}): ${detail.take(180)}")
            }
            val transcript = JSONObject(raw).optString("text").trim()
            if (transcript.isBlank()) throw IllegalStateException("No speech was detected in this audio.")
            return transcript
        }
    }
}
