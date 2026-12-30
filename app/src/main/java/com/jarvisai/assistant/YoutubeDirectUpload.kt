package com.jarvisai.assistant

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val JARVIS_SOCIAL_BACKEND = "https://late-bonus-cae6jarvis-social-backend.br1689916.workers.dev"

internal suspend fun fetchYoutubeChannelTitle(context: Context, deviceId: String): String = withContext(Dispatchers.IO) {
    val connection = URL("$JARVIS_SOCIAL_BACKEND/api/youtube/channel?device_id=$deviceId").openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        check(code in 200..299) { "YouTube account is not connected (HTTP $code)." }
        JSONObject(raw).optJSONObject("channel")?.optString("title")?.takeIf { it.isNotBlank() }
            ?: "Connected, but no YouTube channel was returned."
    } finally { connection.disconnect() }
}

internal suspend fun uploadVideoToYoutube(
    context: Context, uri: Uri, deviceId: String, title: String, description: String
): String = withContext(Dispatchers.IO) {
    val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
    } ?: -1L
    require(size in 1..(2L * 1024L * 1024L * 1024L)) { "Video size is unavailable or exceeds the 2 GB limit." }
    val contentType = context.contentResolver.getType(uri)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
    val safeTitle = title.trim().take(100)
    require(safeTitle.isNotBlank()) { "Enter a video title first." }

    val session = URL("$JARVIS_SOCIAL_BACKEND/api/youtube/upload-session").openConnection() as HttpURLConnection
    val sessionText: String
    try {
        session.requestMethod = "POST"
        session.connectTimeout = 20000
        session.readTimeout = 30000
        session.doOutput = true
        session.setRequestProperty("Content-Type", "application/json")
        val payload = JSONObject().apply {
            put("device_id", deviceId)
            put("title", safeTitle)
            put("description", description.take(5000))
            put("content_type", contentType)
            put("content_length", size)
            put("privacy_status", "private")
        }.toString().toByteArray(Charsets.UTF_8)
        session.setFixedLengthStreamingMode(payload.size)
        session.outputStream.use { it.write(payload) }
        val code = session.responseCode
        val stream = if (code in 200..299) session.inputStream else session.errorStream
        sessionText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        check(code in 200..299) {
            runCatching { JSONObject(sessionText).optString("error") }.getOrDefault("Could not create YouTube upload session.")
        }
    } finally { session.disconnect() }

    val uploadUrl = JSONObject(sessionText).getString("upload_url")
    require(uploadUrl.startsWith("https://www.googleapis.com/upload/")) { "YouTube returned an unsafe upload URL." }
    val upload = URL(uploadUrl).openConnection() as HttpURLConnection
    try {
        upload.requestMethod = "PUT"
        upload.connectTimeout = 30000
        upload.readTimeout = 120000
        upload.doOutput = true
        upload.setRequestProperty("Content-Type", contentType)
        upload.setFixedLengthStreamingMode(size)
        context.contentResolver.openInputStream(uri)?.use { input ->
            upload.outputStream.use { output -> input.copyTo(output, 64 * 1024) }
        } ?: error("Could not read the selected video.")
        val code = upload.responseCode
        val stream = if (code in 200..299) upload.inputStream else upload.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        check(code in 200..299) { "YouTube upload failed (HTTP $code)." }
        val id = runCatching { JSONObject(response).optString("id") }.getOrDefault("")
        if (id.isBlank()) "Upload sent to YouTube. Check YouTube Studio for processing status."
        else "YouTube upload completed. Video ID: $id"
    } finally { upload.disconnect() }
}
