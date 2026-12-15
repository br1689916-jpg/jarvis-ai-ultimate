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
        val count = limit.coerceIn(1, 20)
        // Search the wider image web first so named vehicle models and product variants
        // are not limited to openly licensed archive collections.
        // Exact named models can be absent from open-license catalogs. Try the exact
        // phrase first, then common image-search variants without losing the model name.
        val queries = linkedSetOf(clean, "$clean official photos", "$clean motorcycle images")
        val collected = mutableListOf<ImageSearchResult>()
        queries.forEach { q ->
            if (collected.size < count) collected.addAll(runCatching { searchBingImages(q, count) }.getOrDefault(emptyList()))
            if (collected.size < count) collected.addAll(runCatching { searchDuckDuckGoImages(q, count) }.getOrDefault(emptyList()))
        }
        if (collected.size < count) collected.addAll(runCatching { searchOpenverse(clean, count) }.getOrDefault(emptyList()))
        if (collected.size < count) collected.addAll(runCatching { searchCommons(clean, count) }.getOrDefault(emptyList()))
        return collected.distinctBy { it.imageUrl }.take(count)
    }

    // Bing Images is an additional public image-search fallback. This helps find
    // exact commercial vehicle variants that may not exist in Commons/Openverse.
    private fun searchBingImages(query: String, limit: Int): List<ImageSearchResult> {
        val url = "https://www.bing.com/images/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("form", "HDRSC3")
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .header("Accept", "text/html").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Bing image search HTTP ${response.code}")
            val doc = org.jsoup.Jsoup.parse(response.body?.string().orEmpty())
            return doc.select("a.iusc").mapNotNull { node ->
                val metadata = runCatching { JSONObject(node.attr("m")) }.getOrNull() ?: return@mapNotNull null
                val image = metadata.optString("murl").ifBlank { metadata.optString("turl") }
                val page = metadata.optString("purl")
                if (!image.startsWith("https://") || !page.startsWith("https://")) return@mapNotNull null
                ImageSearchResult(
                    title = metadata.optString("t").ifBlank { query }.take(120),
                    imageUrl = image,
                    pageUrl = page,
                    license = "Web image • check original source terms"
                )
            }.distinctBy { it.imageUrl }.take(limit.coerceIn(1, 20))
        }
    }

    private fun searchDuckDuckGoImages(query: String, limit: Int): List<ImageSearchResult> {
        val landingUrl = "https://duckduckgo.com/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("iax", "images")
            .addQueryParameter("ia", "images")
            .build()
        val landingRequest = Request.Builder().url(landingUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .header("Accept", "text/html").get().build()
        val token = client.newCall(landingRequest).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Image search page HTTP ${response.code}")
            val html = response.body?.string().orEmpty()
            Regex("""vqd=['"]([^'"]+)['"]""").find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""vqd=([0-9-]+)""").find(html)?.groupValues?.getOrNull(1)
                ?: throw IllegalStateException("Image search token unavailable")
        }
        val apiUrl = "https://duckduckgo.com/i.js".toHttpUrl().newBuilder()
            .addQueryParameter("l", "us-en").addQueryParameter("o", "json")
            .addQueryParameter("q", query).addQueryParameter("vqd", token)
            .addQueryParameter("f", ",,,,,").addQueryParameter("p", "1").build()
        val apiRequest = Request.Builder().url(apiUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .header("Referer", landingUrl.toString()).header("Accept", "application/json").get().build()
        client.newCall(apiRequest).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Image results HTTP ${response.code}")
            val results = JSONObject(response.body?.string().orEmpty()).optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).mapNotNull { index ->
                val item = results.optJSONObject(index) ?: return@mapNotNull null
                val image = item.optString("image").ifBlank { item.optString("thumbnail") }
                val page = item.optString("url")
                if (!image.startsWith("https://") || !page.startsWith("https://")) return@mapNotNull null
                ImageSearchResult(
                    title = item.optString("title").ifBlank { query }.take(120),
                    imageUrl = image, pageUrl = page,
                    license = "Web image • check original source terms"
                )
            }.distinctBy { it.imageUrl }.take(limit.coerceIn(1, 20))
        }
    }

    private fun searchOpenverse(query: String, limit: Int): List<ImageSearchResult> {
        val url = "https://api.openverse.org/v1/images/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("page_size", limit.toString())
            .addQueryParameter("mature", "false")
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "JARVIS-AI-Android/1.0 (image search)")
            .header("Accept", "application/json").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Image search HTTP ${response.code}")
            val results = JSONObject(response.body?.string().orEmpty()).optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).mapNotNull { i ->
                val item = results.optJSONObject(i) ?: return@mapNotNull null
                val image = item.optString("thumbnail").ifBlank { item.optString("url") }
                val page = item.optString("foreign_landing_url")
                if (!image.startsWith("https://") || !page.startsWith("https://")) return@mapNotNull null
                ImageSearchResult(
                    title = item.optString("title").ifBlank { query }.take(120),
                    imageUrl = image,
                    pageUrl = page,
                    license = item.optString("license").ifBlank { "See source terms" }.take(80)
                )
            }
        }
    }

    private fun searchCommons(query: String, limit: Int): List<ImageSearchResult> {
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrsearch", "filetype:bitmap $query")
            .addQueryParameter("gsrnamespace", "6")
            .addQueryParameter("gsrlimit", limit.coerceIn(1, 20).toString())
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|extmetadata")
            .addQueryParameter("iiurlwidth", "640")
            .addQueryParameter("format", "json")
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "JARVIS-AI-Android/1.0 (image search)")
            .header("Accept", "application/json").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Wikimedia image search HTTP ${response.code}")
            val root = JSONObject(response.body?.string().orEmpty())
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
            val results = mutableListOf<ImageSearchResult>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val image = info.optString("thumburl").ifBlank { info.optString("url") }
                val pageUrl = info.optString("descriptionurl")
                if (!image.startsWith("https://upload.wikimedia.org/") ||
                    !pageUrl.startsWith("https://commons.wikimedia.org/")) continue
                val metadata = info.optJSONObject("extmetadata")
                val license = metadata?.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
                results.add(ImageSearchResult(
                    title = page.optString("title").removePrefix("File:").take(120),
                    imageUrl = image, pageUrl = pageUrl, license = license.take(80).ifBlank { "Wikimedia Commons" }
                ))
            }
            return results
        }
    }
}
