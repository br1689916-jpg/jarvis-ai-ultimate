package com.jarvisai.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val INSIGHTS_BACKEND = "https://late-bonus-cae6jarvis-social-backend.br1689916.workers.dev"

internal suspend fun fetchYoutubeAnalyticsSummary(deviceId: String): String = withContext(Dispatchers.IO) {
    val connection = URL("$INSIGHTS_BACKEND/api/youtube/analytics?device_id=$deviceId&days=28").openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        check(code in 200..299) { "YouTube analytics unavailable. Check account connection and API permissions." }
        val data = JSONObject(raw)
        val headers = data.optJSONArray("column_headers")
        val rows = data.optJSONArray("rows")
        if (headers == null || rows == null || rows.length() == 0) return@withContext "No YouTube analytics data for the selected period."
        val latest = rows.optJSONArray(rows.length() - 1) ?: return@withContext "No YouTube analytics data for the selected period."
        (0 until headers.length()).joinToString(" • ") { index ->
            val name = headers.optJSONObject(index)?.optString("name").orEmpty().ifBlank { "Metric ${index + 1}" }
            "$name: ${latest.opt(index)}"
        }
    } finally { connection.disconnect() }
}

internal suspend fun fetchInstagramInsightsSummary(deviceId: String): String = withContext(Dispatchers.IO) {
    val connection = URL("$INSIGHTS_BACKEND/api/instagram/insights?device_id=$deviceId").openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        check(code in 200..299) { "Instagram insights unavailable. Check professional account and Meta permissions." }
        val metrics = JSONObject(raw).optJSONArray("data")
        if (metrics == null || metrics.length() == 0) return@withContext "No Instagram insights were returned."
        (0 until metrics.length()).joinToString(" • ") { index ->
            val metric = metrics.optJSONObject(index) ?: JSONObject()
            val values = metric.optJSONArray("values")
            val value = metric.optJSONObject("total_value")?.opt("value") ?: values?.optJSONObject(values.length() - 1)?.opt("value") ?: "N/A"
            "${metric.optString("name", "Metric")}: $value"
        }
    } finally { connection.disconnect() }
}
