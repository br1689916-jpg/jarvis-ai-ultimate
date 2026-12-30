package com.jarvisai.assistant

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsiteBrowserScreen(onAskPage: (String) -> Unit) {
    val context = LocalContext.current
    var address by remember { mutableStateOf("https://www.google.com") }
    var currentUrl by remember { mutableStateOf(address) }
    var pageTitle by remember { mutableStateOf("Website Browser") }
    var loading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageText by remember { mutableStateOf("") }

    fun loadAddress(raw: String) {
        val input = raw.trim()
        if (input.isBlank()) return
        val candidate = if (input.contains(" ") || (!input.contains(".") && !input.startsWith("http"))) {
            "https://www.google.com/search?q=" + java.net.URLEncoder.encode(input, "UTF-8")
        } else if (input.startsWith("https://") || input.startsWith("http://")) input else "https://$input"
        val parsed = runCatching { android.net.Uri.parse(candidate) }.getOrNull()
        if (parsed == null || parsed.scheme !in listOf("https", "http") || parsed.host.isNullOrBlank()) return
        address = candidate
        webView?.loadUrl(candidate)
    }

    BackHandler(enabled = canGoBack) { webView?.goBack() }

    Column(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
        Text("UNIVERSAL WEBSITE CONNECT", color = androidx.compose.ui.graphics.Color(0xFF12D9FF),
            style = MaterialTheme.typography.titleMedium)
        Text("Open websites and sign in directly. Passwords stay in the website session; JARVIS does not collect them.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = address, onValueChange = { address = it },
                modifier = Modifier.weight(1f), singleLine = true,
                label = { Text("Website URL or search") }, shape = RoundedCornerShape(14.dp)
            )
            IconButton(onClick = { loadAddress(address) }) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Open website")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { webView?.goBack() }, enabled = canGoBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            IconButton(onClick = { webView?.goForward() }, enabled = canGoForward) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Forward")
            }
            IconButton(onClick = { webView?.reload() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Reload")
            }
            IconButton(onClick = { loadAddress("https://www.google.com"); address = "https://www.google.com" }) {
                Icon(Icons.Default.Home, contentDescription = "Home")
            }
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                val uri = android.net.Uri.parse(currentUrl)
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
            }) { Icon(Icons.Default.OpenInBrowser, contentDescription = "Open in external browser") }
        }
        Text(pageTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = { if (pageText.isNotBlank()) onAskPage(pageText) }, enabled = pageText.isNotBlank()) {
                Text("Ask JARVIS about this page")
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = true
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            loading = true
                            if (!url.isNullOrBlank()) { currentUrl = url; address = url }
                        }
                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                            pageTitle = view.title ?: "Website"
                            canGoBack = view.canGoBack()
                            canGoForward = view.canGoForward()
                            if (!url.isNullOrBlank()) { currentUrl = url; address = url }
                            view.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})();") { result ->
                                pageText = runCatching { org.json.JSONArray("[$result]").getString(0).take(18000) }.getOrDefault("")
                            }
                        }
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (!request.isForMainFrame) return false
                            val target = request.url
                            val scheme = target.scheme.orEmpty().lowercase()
                            if (scheme == "https") return false
                            if (scheme == "http") {
                                return runCatching {
                                    val external = android.content.Intent(android.content.Intent.ACTION_VIEW, target)
                                    if (external.resolveActivity(ctx.packageManager) != null) ctx.startActivity(external)
                                    true
                                }.getOrDefault(true)
                            }
                            if (scheme in setOf("javascript", "file", "content", "data", "about", "blob")) return true
                            return runCatching {
                                val external = if (scheme == "intent") {
                                    android.content.Intent.parseUri(target.toString(), android.content.Intent.URI_INTENT_SCHEME)
                                } else {
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, target)
                                }
                                external.component = null
                                external.selector = null
                                external.addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                                if (external.resolveActivity(ctx.packageManager) != null) {
                                    ctx.startActivity(external)
                                } else {
                                    val fallback = external.getStringExtra("browser_fallback_url")
                                    val fallbackUri = fallback?.let { android.net.Uri.parse(it) }
                                    if (fallbackUri != null && fallbackUri.scheme.equals("https", true) && !fallbackUri.host.isNullOrBlank()) {
                                        view.loadUrl(fallbackUri.toString())
                                    }
                                }
                                true
                            }.getOrDefault(true)
                        }
                        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                            handler.cancel()
                        }
                    }
                    webChromeClient = WebChromeClient()
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        settings.safeBrowsingEnabled = true
                    }
                    webView = this
                    loadUrl(currentUrl)
                }
            },
            update = { webView = it }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply { stopLoading(); webChromeClient = null; webViewClient = WebViewClient(); destroy() }
            webView = null
        }
    }
}
