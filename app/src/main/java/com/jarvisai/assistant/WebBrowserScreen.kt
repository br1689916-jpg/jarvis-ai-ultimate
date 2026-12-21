package com.jarvisai.assistant

import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp

@Composable
fun WebBrowserScreen(onAskPage: (String) -> Unit) {
    var address by remember { mutableStateOf("https://www.google.com") }
    var currentUrl by remember { mutableStateOf("https://www.google.com") }
    var refresh by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageText by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("JARVIS UNIVERSAL WEBSITE BROWSER", color = Color(0xFF12D9FF), style = MaterialTheme.typography.titleMedium)
        Row {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Website URL or search") }
            )
            IconButton(onClick = {
                val raw = address.trim()
                currentUrl = when {
                    raw.startsWith("https://") || raw.startsWith("http://") -> raw
                    raw.contains(".") && !raw.contains(" ") -> "https://$raw"
                    else -> "https://www.google.com/search?q=" + Uri.encode(raw)
                }
                webView?.loadUrl(currentUrl)
            }) { Text("GO") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { if (webView?.canGoBack() == true) webView?.goBack() }) { Text("Back") }
            OutlinedButton(onClick = { if (webView?.canGoForward() == true) webView?.goForward() }) { Text("Forward") }
            OutlinedButton(onClick = { webView?.reload() }) { Text("Reload") }
            Button(onClick = { if (pageText.isNotBlank()) onAskPage(pageText) }, enabled = pageText.isNotBlank()) { Text("Ask JARVIS") }
        }
        key(refresh) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String?) {
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    address = url
                                }
                                view.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})();") { result ->
                                    pageText = runCatching { org.json.JSONArray().put(result).getString(0).take(18000) }.getOrDefault("")
                                }
                            }
                        }
                        loadUrl(currentUrl)
                        webView = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
