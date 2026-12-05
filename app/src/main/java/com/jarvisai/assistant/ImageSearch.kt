package com.jarvisai.assistant

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ImageSearchResult(
    val title: String,
    val imageUrl: String,
    val pageUrl: String,
    val license: String
)

object ImageSearch {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    fun search(query: String, limit: Int = 12): List<ImageSearchResult> {
        val clean = query.trim().take(120)
        require(clean.isNotBlank()) { "Please provide an image search term." }
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrsearch", "filetype:bitmap $clean")
            .addQueryParameter("gsrnamespace", "6")
            .addQueryParameter("gsrlimit", limit.coerceIn(1, 20).toString())
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|extmetadata")
            .addQueryParameter("iiurlwidth", "640")
            .addQueryParameter("format", "json")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "JARVIS-AI-Android/1.0 (image search)")
            .header("Accept", "application/json")
            .get().build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Image search service returned HTTP ${response.code}")
            val root = JSONObject(response.body?.string().orEmpty())
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
            val results = mutableListOf<ImageSearchResult>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val image = info.optString("thumburl").ifBlank { info.optString("url") }
                val pageUrl = info.optString("descriptionurl")
                val parsedImage = image.toHttpUrlOrNullSafe() ?: continue
                if (parsedImage.host != "upload.wikimedia.org") continue
                if (!pageUrl.startsWith("https://commons.wikimedia.org/")) continue
                val metadata = info.optJSONObject("extmetadata")
                val license = metadata?.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
                results.add(
                    ImageSearchResult(
                        title = page.optString("title").removePrefix("File:").take(120),
                        imageUrl = image,
                        pageUrl = pageUrl,
                        license = license.take(80)
                    )
                )
            }
            return results
        }
    }

    private fun String.toHttpUrlOrNullSafe() = runCatching { this.toHttpUrl() }.getOrNull()
}
