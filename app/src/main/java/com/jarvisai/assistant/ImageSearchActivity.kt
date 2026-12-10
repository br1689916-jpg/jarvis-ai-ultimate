package com.jarvisai.assistant

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Searches the Brave image index and displays actual thumbnail results. */
class ImageSearchActivity : Activity() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val query = intent.getStringExtra(EXTRA_QUERY).orEmpty()
            .ifBlank { "Aprilia RS 457 GP Replica bike" }.take(400)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(2, 8, 16))
        }
        val heading = TextView(this).apply {
            text = "JARVIS • IMAGE SEARCH\n$query"
            textSize = 17f
            setTextColor(Color.CYAN)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 16, 18, 16)
        }
        val status = TextView(this).apply {
            text = "Searching Brave Images…"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(18, 8, 18, 8)
        }
        val web = WebView(this)
        web.settings.javaScriptEnabled = false
        web.settings.domStorageEnabled = true
        web.settings.loadsImagesAutomatically = true
        web.settings.userAgentString = "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36"
        web.webChromeClient = WebChromeClient()
        web.webViewClient = WebViewClient()
        root.addView(heading)
        root.addView(status)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        val key = SecureStore(this).get("brave_image_api_key", "")
        if (key.isBlank()) {
            status.text = "Free image search • Google Images"
            val imageUrl = "https://www.google.com/search?tbm=isch&q=" +
                java.net.URLEncoder.encode(query, "UTF-8")
            web.settings.javaScriptEnabled = true
            web.loadUrl(imageUrl)
            return
        }

        Thread {
            try {
                val url = "https://api.search.brave.com/res/v1/images/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", query)
                    .addQueryParameter("country", "IN")
                    .addQueryParameter("search_lang", "en")
                    .addQueryParameter("count", "40")
                    .addQueryParameter("safesearch", "strict")
                    .build()
                val request = Request.Builder().url(url)
                    .header("X-Subscription-Token", key)
                    .header("Accept", "application/json")
                    .header("User-Agent", "JARVIS-AI-Android")
                    .get().build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val message = when (response.code) {
                            401, 403 -> "Brave rejected the API key. Check the key in Settings."
                            400 -> "Brave Image Search may not be included in your current plan (HTTP 400)."
                            429 -> "Brave image-search rate limit reached. Please wait and retry."
                            else -> "Brave image search failed (HTTP ${response.code})."
                        }
                        throw IllegalStateException(message)
                    }
                    val results = JSONObject(raw).optJSONArray("results")
                    val cards = StringBuilder()
                    if (results != null) {
                        for (i in 0 until results.length()) {
                            val item = results.optJSONObject(i) ?: continue
                            val thumbnail = item.optJSONObject("thumbnail")?.optString("src").orEmpty()
                            val page = item.optString("url").orEmpty()
                            val title = item.optString("title").ifBlank { query }
                            if (!thumbnail.startsWith("https://")) continue
                            cards.append(
                                """<a class="card" href="${html(page)}"><img loading="lazy" src="${html(thumbnail)}"><div>${html(title)}</div><small>${html(item.optString("source"))}</small></a>"""
                            )
                        }
                    }
                    if (cards.isEmpty()) throw IllegalStateException("No image results found. Try a more specific name.")
                    val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>
                        body{margin:0;padding:10px;background:#020810;color:#eaf8ff;font-family:Arial}
                        .grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}
                        .card{display:block;color:#eaf8ff;text-decoration:none;background:#091d2d;border:1px solid #12364b;border-radius:12px;overflow:hidden}
                        img{width:100%;height:150px;object-fit:cover;background:#061522}
                        .card div{padding:7px;font-size:13px}.card small{display:block;padding:0 7px 8px;color:#91aec3;font-size:10px}
                        </style></head><body><div class="grid">$cards</div></body></html>"""
                    runOnUiThread {
                        status.text = "Showing Brave image results • Tap an image to open its source page."
                        web.loadDataWithBaseURL("https://search.brave.com", html, "text/html", "UTF-8", null)
                    }
                }
            } catch (e: Exception) {
                val message = e.message ?: "Could not search images."
                runOnUiThread {
                    // Fall back to a public image-search page instead of leaving an error-only screen.
                    status.text = "$message • Opening free Google Images results."
                    web.settings.javaScriptEnabled = true
                    web.loadUrl("https://www.google.com/search?tbm=isch&q=" +
                        java.net.URLEncoder.encode(query, "UTF-8"))
                }
            }
        }.start()
    }

    private fun pageMessage(message: String): String =
        "<html><body style='background:#020810;color:#eaf8ff;font-family:Arial;padding:18px'>" +
            html(message) + "</body></html>"

    private fun html(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    companion object {
        const val EXTRA_QUERY = "jarvis_image_query"
    }
}
