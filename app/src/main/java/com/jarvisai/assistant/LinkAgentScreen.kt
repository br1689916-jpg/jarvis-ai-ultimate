package com.jarvisai.assistant

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

private fun extractAgentJson(response: String): JSONObject? {
    val text = response.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val start = text.indexOf('{')
    if (start < 0) return null
    var depth = 0
    var quoted = false
    var escaped = false
    for (index in start until text.length) {
        val ch = text[index]
        if (quoted) {
            if (escaped) escaped = false
            else if (ch == '\\\\') escaped = true
            else if (ch == '"') quoted = false
        } else {
            when (ch) {
                '"' -> quoted = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return runCatching { JSONObject(text.substring(start, index + 1)) }.getOrNull()
                    }
                }
            }
        }
    }
    return null
}

private data class LinkAgentAction(
    val type: String,
    val elementId: Int,
    val label: String,
    val value: String = ""
)

/**
 * User-controlled browser with AI page understanding and explicit approval for each
 * batch of low-risk page interactions. It deliberately never submits forms or
 * automates credentials, payments, purchases, publishing, deletion, or messages.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LinkAgentScreen(
    provider: String,
    apiKey: String,
    model: String,
    endpoint: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("https://") }
    var task by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("No page loaded") }
    var pageText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Connect a website link to begin.") }
    var loading by remember { mutableStateOf(false) }
    var allowPageAnalysis by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(emptyList<LinkAgentAction>()) }
    var explanation by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun normalizeUrl(raw: String): String? {
        val entered = raw.trim()
        if (entered.isBlank()) return null
        // Upgrade pasted HTTP links to HTTPS; accept ordinary domains and deep URL paths,
        // including query strings and #anchors, while rejecting credentials and unsafe schemes.
        val candidate = when {
            entered.startsWith("https://", true) -> entered
            entered.startsWith("http://", true) -> "https://" + entered.substringAfter("://")
            entered.contains("://") -> return null
            else -> "https://$entered"
        }
        return runCatching {
            val uri = URI(candidate)
            require(uri.scheme.equals("https", true))
            require(!uri.host.isNullOrBlank() && uri.userInfo == null)
            require(uri.host!!.contains('.') || uri.host.equals("localhost", true))
            uri.toASCIIString()
        }.getOrNull()
    }

    fun inspectPage() {
        val view = webView ?: return
        if (task.isBlank()) { status = "First describe what you want JARVIS to do."; return }
        if (apiKey.isBlank()) { status = "Add your AI provider API key in Settings first."; return }
        if (!allowPageAnalysis) { status = "Approve sending visible page text to your selected AI provider first."; return }
        loading = true
        status = "JARVIS is reading the visible page…"
        val script = """
            (function(){
              const blocked = /password|passwd|otp|one.time|cvv|card.number|credit.card|debit.card|secret|token/i;
              const safeText = e => (e.innerText || e.getAttribute('aria-label') || e.getAttribute('placeholder') || e.value || '').trim().slice(0,180);
              let id = 0, elements = [];
              document.querySelectorAll('a,button,input,textarea,select,[role=button]').forEach(e => {
                if (elements.length >= 100) return;
                const tag = e.tagName.toLowerCase(), type = (e.type || '').toLowerCase();
                const label = safeText(e);
                const meta = [label,e.name,e.id,e.getAttribute('autocomplete')].join(' ');
                if (e.disabled || e.type === 'hidden' || type === 'password' || blocked.test(meta)) return;
                if (tag === 'input' && !['text','search','email','tel','url','number'].includes(type)) return;
                if (tag === 'button' && (type === 'submit' || /pay|purchase|buy|delete|remove|send|post|publish|confirm|checkout|log ?out/i.test(label))) return;
                if (/pay|purchase|buy|delete|remove|send|post|publish|checkout|log ?out/i.test(label)) return;
                const n = id++; e.setAttribute('data-jarvis-agent-id', String(n));
                elements.push({id:n,tag:tag,type:type,label:label,placeholder:e.getAttribute('placeholder')||'',href:tag==='a'?e.href:''});
              });
              return JSON.stringify({title:document.title,url:location.href,text:(document.body?.innerText||'').slice(0,9000),elements:elements});
            })()
        """.trimIndent()
        view.evaluateJavascript(script) { encoded ->
            val raw = runCatching { JSONArray().put(JSONObject()).toString(); JSONArray("[$encoded]").getString(0) }.getOrNull()
            if (raw.isNullOrBlank()) {
                loading = false
                status = "Could not inspect this page. Some websites block in-app browser access."
                return@evaluateJavascript
            }
            val snapshot = runCatching { JSONObject(raw) }.getOrNull()
            if (snapshot == null) {
                loading = false
                status = "This page did not provide readable content."
                return@evaluateJavascript
            }
            pageTitle = snapshot.optString("title", "Website")
            pageText = snapshot.optString("text", "")
            val elements = snapshot.optJSONArray("elements") ?: JSONArray()
            val pageSummary = buildString {
                append("Page: ").append(pageTitle).append("\nURL: ").append(snapshot.optString("url")).append("\nVisible text:\n").append(pageText.take(7000))
                append("\nInteractive elements (id,tag,type,label,placeholder,href):\n")
                for (i in 0 until elements.length()) append(elements.optJSONObject(i)?.toString()).append("\n")
            }
            scope.launch {
                try {
                    val response = withContext(Dispatchers.IO) {
                        AiEngine.chat(
                            provider, apiKey, model, endpoint, emptyList(),
                            "You are JARVIS Link Agent. User task: $task\nAnalyze only the supplied page snapshot. Return ONLY valid JSON: {\"summary\":\"short explanation\",\"actions\":[{\"type\":\"fill\"|\"click\",\"elementId\":0,\"label\":\"visible label\",\"value\":\"text for fill only\"}]}. Use only listed element IDs. Suggest at most 5 actions. Never propose submit, login, password/OTP entry, payment, purchase, checkout, sending messages, posting/publishing, deleting, account changes, or actions that expose private data. Do not invent elements. Filling is allowed only for ordinary visible text/search fields. Clicking is allowed only for safe navigation links or non-submit buttons. If the task needs a blocked action, return no actions and explain why.\nPAGE SNAPSHOT:\n$pageSummary"
                        )
                    }
                    val parsed = extractAgentJson(response)
                    val proposed = mutableListOf<LinkAgentAction>()
                    val list = parsed?.optJSONArray("actions") ?: JSONArray()
                    for (i in 0 until minOf(list.length(), 5)) {
                        val item = list.optJSONObject(i) ?: continue
                        val type = item.optString("type")
                        val id = item.optInt("elementId", -1)
                        val label = item.optString("label").take(120)
                        val value = item.optString("value").take(500)
                        if ((type == "fill" || type == "click") && id in 0..99) {
                            proposed.add(LinkAgentAction(type, id, label, value))
                        }
                    }
                    explanation = parsed?.optString("summary").orEmpty().ifBlank {
                        if (parsed == null) "AI response was not valid structured JSON. Try again or simplify the task."
                        else response.take(700)
                    }
                    actions = proposed
                    status = if (proposed.isEmpty()) "Page analyzed. No safe automatic actions suggested." else "Review the proposed actions before approving."
                } catch (error: Exception) {
                    actions = emptyList()
                    explanation = ""
                    status = "JARVIS could not analyze this page: ${error.message ?: "AI request failed"}"
                } finally {
                    loading = false
                }
            }
        }
    }

    fun runApprovedActions() {
        val view = webView ?: return
        if (actions.isEmpty()) return
        val safeActions = JSONArray()
        actions.forEach { action ->
            safeActions.put(JSONObject().put("type", action.type).put("id", action.elementId).put("value", action.value))
        }
        val payload = safeActions.toString()
        val script = """
            (function(){
              const list = $payload, results = [];
              for (const a of list) {
                const e = document.querySelector('[data-jarvis-agent-id="'+a.id+'"]');
                if (!e || e.disabled) { results.push('Skipped unavailable element '+a.id); continue; }
                const label = (e.innerText || e.getAttribute('aria-label') || e.getAttribute('placeholder') || '').trim();
                if (/password|otp|pay|purchase|buy|delete|remove|send|post|publish|checkout|log ?out/i.test(label)) { results.push('Blocked sensitive action'); continue; }
                if (a.type === 'fill' && (e.tagName === 'INPUT' || e.tagName === 'TEXTAREA') && !['password','hidden','submit'].includes((e.type||'').toLowerCase())) {
                  e.focus(); e.value = a.value; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); results.push('Filled '+(label || 'text field'));
                } else if (a.type === 'click' && e.tagName === 'A' && /^https?:/.test(e.href) && !/logout|delete|checkout|payment|purchase/i.test(e.href)) {
                  e.click(); results.push('Opened '+(label || e.href));
                } else if (a.type === 'click' && e.tagName === 'BUTTON' && (e.type||'').toLowerCase() === 'button' && !/submit|pay|buy|delete|send|post|publish/i.test(label)) {
                  e.click(); results.push('Clicked '+(label || 'button'));
                } else { results.push('Skipped action not allowed by safety rules'); }
              }
              return results.join('\n');
            })()
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            status = "Approved safe actions attempted. Check the website result before continuing."
            actions = emptyList()
        }
    }

    Column(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("JARVIS LINK AGENT", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Connect a website link, describe a task, and let JARVIS inspect the page and prepare safe actions. HTTPS links, deep paths, query strings and page anchors are supported.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(address, { address = it }, Modifier.weight(1f), singleLine = true, label = { Text("Website link") })
            Button(onClick = {
                val url = normalizeUrl(address)
                if (url == null) status = "Enter a valid website URL."
                else { address = url; actions = emptyList(); webView?.loadUrl(url); status = "Opening website…" }
            }) { Text("CONNECT") }
        }
        OutlinedTextField(task, { task = it }, Modifier.fillMaxWidth(), label = { Text("What should JARVIS do on this site?") }, minLines = 2)
        Row(Modifier.fillMaxWidth()) {
            Checkbox(checked = allowPageAnalysis, onCheckedChange = { allowPageAnalysis = it })
            Text("I allow visible page text (not passwords/OTP fields) to be sent to my selected AI provider for this task.", style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = { inspectPage() }, enabled = !loading && webView != null, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "ANALYZING…" else "ASK JARVIS TO ANALYZE PAGE")
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        if (explanation.isNotBlank()) Text(explanation, style = MaterialTheme.typography.bodyMedium)
        if (actions.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("PROPOSED ACTIONS — REVIEW FIRST", style = MaterialTheme.typography.titleSmall)
                    actions.forEach { action ->
                        Text("• ${action.type.uppercase()}: ${action.label}" + if (action.type == "fill") " → ${action.value}" else "")
                    }
                    Button(onClick = { runApprovedActions() }, modifier = Modifier.fillMaxWidth()) { Text("APPROVE & RUN SAFE ACTIONS") }
                }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.safeBrowsingEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                            val scheme = request.url.scheme.orEmpty()
                            return !scheme.equals("https", true)
                        }
                        override fun onPageFinished(view: WebView, url: String) {
                            pageTitle = view.title ?: url
                            status = "Connected: $url"
                        }
                    }
                    webChromeClient = WebChromeClient()
                    webView = this
                }
            },
            update = { webView = it }
        )
        Text("Safety: JARVIS will not automate passwords, OTPs, payments, purchases, deletion, publishing, or sending messages. Website compatibility varies; some sites block embedded browsers.", style = MaterialTheme.typography.labelSmall)
    }
}
