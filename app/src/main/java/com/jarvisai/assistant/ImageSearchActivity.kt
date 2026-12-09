package com.jarvisai.assistant

import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView

/** Shows real image-search results inside JARVIS; retrieval, not AI image generation. */
class ImageSearchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val query = intent.getStringExtra(EXTRA_QUERY).orEmpty().ifBlank { "Aprilia RS 457 GP Replica bike" }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(2, 8, 16))
        }
        val heading = TextView(this).apply {
            text = "JARVIS • IMAGE SEARCH\n" + query
            textSize = 17f
            setTextColor(Color.CYAN)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 16, 18, 16)
        }
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.loadsImagesAutomatically = true
        web.webChromeClient = WebChromeClient()
        web.webViewClient = WebViewClient()
        root.addView(heading)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl("https://www.google.com/search?tbm=isch&q=" + Uri.encode(query))
    }

    companion object {
        const val EXTRA_QUERY = "jarvis_image_query"
    }
}
