package com.jarvisai.assistant

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

data class WebSearchResult(
    val title: String,
    val snippet: String,
    val url: String,
    val source: String
)

object WebSearch {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun search(query: String, limit: Int = 7): List<WebSearchResult> {
        val clean = query.trim().take(180)
        require(clean.isNotBlank()) { "Please enter a search query." }

        // Ticket prices vary by cinema, date, show and seat. Search ticketing sources
        // directly instead of relying on a broad general-web query alone.
        val queries = if (isMovieTicketQuery(clean)) listOf(
            "$clean site:seats.movie",
            "$clean site:in.bookmyshow.com/cinemas",
            "$clean movie ticket price showtimes"
        ) else listOf(clean)

        val results = queries.flatMap { q ->
            runCatching { searchDuckDuckGo(q, limit) }.getOrDefault(emptyList())
        }.distinctBy { it.url }.take((limit * 2).coerceIn(1, 14))

        if (results.isNotEmpty()) return results
        return queries.flatMap { q ->
            runCatching { searchBingRss(q, limit) }.getOrDefault(emptyList())
        }.distinctBy { it.url }.take((limit * 2).coerceIn(1, 14))
    }

    private fun isMovieTicketQuery(query: String): Boolean {
        val p = query.lowercase()
        val ticketWords = listOf("ticket", "tickets", "price", "fare", "booking", "showtime", "show time",
            "टिकट", "कीमत", "दाम", "कितने का", "कितनी है", "कितना है")
        val cinemaWords = listOf("movie", "film", "cinema", "cinepolis", "inox", "pvr", "theatre", "theater",
            "mall", "मूवी", "फिल्म", "सिनेमा", "थिएटर")
        return ticketWords.any { p.contains(it) } && cinemaWords.any { p.contains(it) }
    }

    private fun searchDuckDuckGo(query: String, limit: Int): List<WebSearchResult> {
        val url = "https://html.duckduckgo.com/html/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query).build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .header("Accept", "text/html").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Search service HTTP ${response.code}")
            val html = response.body?.string().orEmpty()
            val doc = Jsoup.parse(html)
            val results = doc.select(".result").mapNotNull { node ->
                val link = node.selectFirst(".result__a") ?: return@mapNotNull null
                val title = link.text().trim()
                val href = resolveDuckDuckGoUrl(link.attr("href"))
                val snippet = node.selectFirst(".result__snippet")?.text()?.trim().orEmpty()
                if (title.isBlank() || snippet.isBlank() || !href.startsWith("https://")) return@mapNotNull null
                WebSearchResult(title.take(180), snippet.take(500), href, hostOf(href))
            }.distinctBy { it.url }.take(limit.coerceIn(1, 10))
            return results
        }
    }

    private fun resolveDuckDuckGoUrl(raw: String): String {
        if (raw.startsWith("https://") || raw.startsWith("http://")) return raw
        val parsed = runCatching { ("https://duckduckgo.com" + raw).toHttpUrl() }.getOrNull() ?: return ""
        val target = parsed.queryParameter("uddg") ?: return ""
        return runCatching { URLDecoder.decode(target, "UTF-8") }.getOrDefault("")
    }

    private fun searchBingRss(query: String, limit: Int): List<WebSearchResult> {
        val url = "https://www.bing.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("format", "rss").addQueryParameter("q", query).build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "JARVIS-AI-Android/1.0")
            .header("Accept", "application/rss+xml, application/xml, text/xml").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Web search unavailable (HTTP ${response.code})")
            val doc = Jsoup.parse(response.body?.string().orEmpty(), "", org.jsoup.parser.Parser.xmlParser())
            return doc.select("item").mapNotNull { item ->
                val title = item.selectFirst("title")?.text()?.trim().orEmpty()
                val snippet = item.selectFirst("description")?.text()?.trim().orEmpty()
                val href = item.selectFirst("link")?.text()?.trim().orEmpty()
                if (title.isBlank() || href.isBlank() || !href.startsWith("https://")) return@mapNotNull null
                WebSearchResult(title.take(180), Jsoup.parse(snippet).text().take(500), href, hostOf(href))
            }.distinctBy { it.url }.take(limit.coerceIn(1, 10))
        }
    }

    private fun hostOf(url: String): String =
        runCatching { url.toHttpUrl().host.removePrefix("www.") }.getOrDefault("Web source")
}
