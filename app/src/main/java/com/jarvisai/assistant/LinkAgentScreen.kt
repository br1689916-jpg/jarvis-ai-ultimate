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
import java.util.Locale

internal fun extractAgentJson(response: String): JSONObject? {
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
            else if (ch == '\\') escaped = true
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

internal fun isSafePublicAgentHost(rawHost: String): Boolean {
    val host = rawHost.trim().lowercase(Locale.ROOT).trimEnd('.')
    if (host.isBlank() || host == "localhost" || host.endsWith(".localhost") ||
        host.endsWith(".local") || host.endsWith(".internal")) return false

    // Reject literal non-public IPv4 ranges so the privileged WebView cannot be
    // pointed directly at common router, loopback, link-local or private services.
    val ipv4 = host.split('.')
    if (host.all { it.isDigit() || it == '.' } && (ipv4.size != 4 || ipv4.any { part -> part.toIntOrNull()?.let { it !in 0..255 } != false })) return false
    if (ipv4.size == 4 && ipv4.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }) {
        val octets = ipv4.map { it.toInt() }
        val a = octets[0]
        val b = octets[1]
        if (a == 0 || a == 10 || a == 127 || a >= 224 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 100 && b in 64..127)) return false
    }
    val ipv6 = host.removePrefix("[").removeSuffix("]")
    if (':' in ipv6 && (ipv6 == "::" || ipv6 == "::1" ||
        ipv6.startsWith("fc", true) || ipv6.startsWith("fd", true) ||
        ipv6.startsWith("fe8", true) || ipv6.startsWith("fe9", true) ||
        ipv6.startsWith("fea", true) || ipv6.startsWith("feb", true))) return false

    return host.contains('.') && !host.startsWith('.') && !host.endsWith('.')
}

internal fun normalizeAgentUrl(raw: String): String? {
    val entered = raw.trim()
    if (entered.isBlank()) return null
    // Upgrade pasted HTTP links to HTTPS; preserve deep paths, query strings and anchors.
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
        require(isSafePublicAgentHost(uri.host!!))
        require(uri.port == -1 || uri.port in 1..65535)
        uri.toASCIIString()
    }.getOrNull()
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
    endpoint: String,
    initialUrl: String = "",
    initialTask: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by remember(initialUrl) { mutableStateOf(initialUrl.ifBlank { "https://" }) }
    var task by remember(initialTask) { mutableStateOf(initialTask) }
    var pageTitle by remember { mutableStateOf("No page loaded") }
    var pageText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Connect a website link to begin.") }
    var loading by remember { mutableStateOf(false) }
    var allowPageAnalysis by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(emptyList<LinkAgentAction>()) }
    var explanation by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    LaunchedEffect(initialUrl, webView) {
        if (initialUrl.isNotBlank() && webView != null) {
            val safeUrl = normalizeAgentUrl(initialUrl)
            if (safeUrl != null) {
                address = safeUrl
                webView?.loadUrl(safeUrl)
                status = "Opening shared link…"
            } else status = "This looks like an app/deep link. Tap OPEN APP LINK to hand it to Android."
        }
    }
    var approvedRounds by remember { mutableIntStateOf(0) }
    var continueTask by remember { mutableStateOf(false) }

    fun openAppLink(raw: String) {
        val value = raw.trim()
        if (value.isBlank()) { status = "Paste an app/deep link first."; return }
        runCatching {
            val parsed = android.net.Uri.parse(value)
            val scheme = parsed.scheme.orEmpty().lowercase()
            if (scheme in setOf("javascript", "file", "content", "data", "about", "blob")) {
                status = "This link type is blocked for safety."
                return
            }
            val intent = if (scheme == "intent") {
                android.content.Intent.parseUri(value, android.content.Intent.URI_INTENT_SCHEME)
            } else {
                android.content.Intent(android.content.Intent.ACTION_VIEW, parsed)
            }
            intent.component = null
            intent.selector = null
            intent.addCategory(android.content.Intent.CATEGORY_BROWSABLE)
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                status = "Opened link with the Android app handler."
            } else {
                val fallback = intent.getStringExtra("browser_fallback_url")
                val fallbackUri = fallback?.let { android.net.Uri.parse(it) }
                if (fallbackUri != null && fallbackUri.scheme.equals("https", true) && !fallbackUri.host.isNullOrBlank()) {
                    address = fallbackUri.toString()
                    webView?.loadUrl(address)
                    status = "No app handler found. Opened the secure web fallback."
                } else {
                    status = "No installed app can handle this link. Install the required app or use its website URL."
                }
            }
        }.onFailure { status = "Could not open this app link: ${it.message ?: "unsupported link"}" }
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
              // Never read current field values: they may contain private user-entered data.
              const safeText = e => (e.innerText || e.getAttribute('aria-label') || e.getAttribute('placeholder') || '').trim().slice(0,180);
              let id = 0, elements = [];
              document.querySelectorAll('a,button,input,textarea,select,[role=button]').forEach(e => {
                if (elements.length >= 100) return;
                const tag = e.tagName.toLowerCase(), type = (e.type || '').toLowerCase();
                const label = safeText(e);
                const placeholder = e.getAttribute('placeholder') || '';
                const form = e.closest('form');
                const formMeta = [form?.action,form?.innerText].join(' ');
                const loginFlow = /log ?in|sign ?in|authenticate|password|one.time|otp/i.test(formMeta);
                const meta = [label,placeholder,e.name,e.id,e.getAttribute('autocomplete'),type].join(' ');
                const sensitiveAction = /pay|purchase|buy|delete|remove|send|post|publish|confirm|checkout|book|reserve|subscribe|transfer|withdraw|donate|log ?out|log ?in|sign ?in|authenticate/i.test(label);
                if (e.disabled || type === 'hidden' || type === 'password' || blocked.test(meta) || loginFlow) return;
                if (tag === 'input' && !['text','search','email','tel','url','number','checkbox','radio'].includes(type)) return;
                if ((tag === 'button' || e.getAttribute('role') === 'button') && (type === 'submit' || sensitiveAction || (e.getAttribute('role') === 'button' && !!form))) return;
                if (sensitiveAction) return;
                const n = id++; e.setAttribute('data-jarvis-agent-id', String(n));
                const options = tag === 'select' ? Array.from(e.options).slice(0,40).map(o => ({value:o.value,label:(o.textContent||'').trim().slice(0,100),disabled:o.disabled})) : [];
                elements.push({id:n,tag:tag,type:type,label:label,placeholder:placeholder,href:tag==='a'?e.href:'',checked:!!e.checked,options:options});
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
                            "You are JARVIS Link Agent. User task: $task\nAnalyze only the supplied page snapshot. Return ONLY valid JSON: {\"summary\":\"short explanation\",\"actions\":[{\"type\":\"fill\"|\"click\"|\"select\"|\"check\"|\"scroll\",\"elementId\":0,\"label\":\"visible label\",\"value\":\"value for fill/select or true/false for check\"}]}. Use only listed element IDs and existing select options. Suggest at most 5 actions. Never propose submit, login, password/OTP entry, payment, purchase, checkout, sending messages, posting/publishing, deleting, account changes, or actions that expose private data. Do not invent elements. Filling is allowed only for ordinary visible text/search fields. Clicking is allowed only for safe HTTPS navigation links or non-submit buttons. Select only an option shown in the snapshot. Check/uncheck only ordinary checkboxes or choose a radio option. Scroll only to a listed visible element. If the task needs a blocked action, return no actions and explain why.\nPAGE SNAPSHOT:\n$pageSummary"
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
                        if (type in setOf("fill", "click", "select", "check", "scroll") && id in 0..99) {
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
                const type = (e.type || '').toLowerCase();
                const form = e.closest('form');
                const formMeta = [form?.action,form?.innerText].join(' ');
                const meta = [label,e.getAttribute('placeholder'),e.name,e.id,e.getAttribute('autocomplete'),type,formMeta].join(' ');
                if (type === 'submit' || /password|passwd|otp|one.time|cvv|card.number|credit.card|debit.card|secret|token|pay|purchase|buy|delete|remove|send|post|publish|checkout|confirm|place.order|book.now|subscribe|transfer|withdraw|donate|log ?out|log ?in|sign ?in|authenticate/i.test(meta)) { results.push('Blocked sensitive action'); continue; }
                if (a.type === 'fill' && (e.tagName === 'INPUT' || e.tagName === 'TEXTAREA') && ['text','search','email','tel','url','number'].includes(type) && typeof a.value === 'string' && a.value.length <= 500 && !/password|passwd|otp|cvv|credit.card|debit.card|bank|upi/i.test(a.value)) {
                  e.focus(); e.value = a.value; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); results.push('Filled '+(label || 'text field'));
                } else if (a.type === 'select' && e.tagName === 'SELECT' && Array.from(e.options).some(o => !o.disabled && (o.value === a.value || (o.textContent||'').trim() === a.value))) {
                  const option = Array.from(e.options).find(o => !o.disabled && (o.value === a.value || (o.textContent||'').trim() === a.value));
                  e.value = option.value; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); results.push('Selected '+(option.textContent||option.value));
                } else if (a.type === 'check' && e.tagName === 'INPUT' && type === 'checkbox' && ['true','false'].includes(String(a.value))) {
                  e.checked = String(a.value) === 'true'; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); results.push((e.checked?'Checked ':'Unchecked ')+(label||'checkbox'));
                } else if (a.type === 'check' && e.tagName === 'INPUT' && type === 'radio' && String(a.value) === 'true') {
                  e.checked = true; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); results.push('Selected '+(label||'radio option'));
                } else if (a.type === 'scroll') {
                  e.scrollIntoView({behavior:'smooth',block:'center'}); results.push('Scrolled to '+(label||'element'));
                } else if (a.type === 'click' && e.tagName === 'A' && /^https:\/\//i.test(e.href) && !/logout|delete|checkout|payment|purchase|book|reserve|subscribe|transfer|withdraw|donate|send|publish/i.test(e.href)) {
                  e.click(); results.push('Opened '+(label || e.href));
                } else if (a.type === 'click' && ((e.tagName === 'BUTTON' && type === 'button') || (e.getAttribute('role') === 'button' && !form)) && !/submit|pay|buy|delete|send|post|publish|checkout|book|reserve|subscribe|transfer|withdraw|donate/i.test(label)) {
                  e.click(); results.push('Clicked '+(label || 'button'));
                } else { results.push('Skipped action not allowed by safety rules'); }
              }
              return results.join('\n');
            })()
        """.trimIndent()
        view.evaluateJavascript(script) { result ->
            val details = runCatching { JSONArray("[$result]").optString(0) }.getOrNull().orEmpty()
            approvedRounds += 1
            actions = emptyList()
            status = if (details.isBlank()) {
                "Approved action batch attempted. Check the website result."
            } else {
                "Step $approvedRounds completed for review. $details"
            }
            // Continue the same task by preparing the next proposal, never by auto-running it.
            // Every subsequent batch still requires the user to review and approve it.
            if (continueTask && approvedRounds < 8) {
                view.postDelayed({ inspectPage() }, 900L)
            } else if (approvedRounds >= 8) {
                continueTask = false
                status = "Stopped after 8 approved batches. Review the page and start a new task if needed."
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("JARVIS LINK AGENT", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Connect a website link, describe a task, and let JARVIS inspect the page and prepare safe actions. HTTPS links, deep paths, query strings and page anchors are supported.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedTextField(address, { address = it }, Modifier.weight(1f), singleLine = true, label = { Text("Website or app deep link") })
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = {
                    val url = normalizeAgentUrl(address)
                    if (url == null) status = "For website access, enter a valid HTTPS URL."
                    else { address = url; actions = emptyList(); approvedRounds = 0; continueTask = false; webView?.loadUrl(url); status = "Opening website…" }
                }) { Text("CONNECT") }
                OutlinedButton(onClick = { openAppLink(address) }) { Text("OPEN APP LINK") }
            }
        }
        OutlinedTextField(task, { task = it }, Modifier.fillMaxWidth(), label = { Text("What should JARVIS do on this site?") }, minLines = 2)
        Row(Modifier.fillMaxWidth()) {
            Checkbox(checked = allowPageAnalysis, onCheckedChange = { allowPageAnalysis = it })
            Text("I allow visible page text (not passwords/OTP fields) to be sent to my selected AI provider for this task.", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(checked = continueTask, onCheckedChange = { continueTask = it })
            Text("After each approved batch, prepare the next step for my review (max 8 batches).", style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = { approvedRounds = 0; inspectPage() }, enabled = !loading && webView != null, modifier = Modifier.fillMaxWidth()) {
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
                            if (!request.isForMainFrame) return false
                            val target = request.url
                            val scheme = target.scheme.orEmpty().lowercase()
                            if (scheme == "https") return false

                            // Plain HTTP is handed to the system browser instead of being
                            // loaded inside the privileged AI-assisted WebView.
                            if (scheme == "http") {
                                return runCatching {
                                    val external = android.content.Intent(android.content.Intent.ACTION_VIEW, target)
                                    if (external.resolveActivity(ctx.packageManager) != null) {
                                        ctx.startActivity(external)
                                    }
                                    true
                                }.getOrDefault(true)
                            }

                            // Support Android app links and common communication/navigation
                            // schemes through the OS resolver. Never execute web/script/file
                            // schemes inside this WebView.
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
                                val resolver = external.resolveActivity(ctx.packageManager)
                                if (resolver != null) {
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
        Text("Link handoff: HTTPS websites open here; HTTP and supported app/deep links are handed to Android's app chooser when available. Unsupported schemes are blocked.\nSafety: JARVIS will not automate passwords, OTPs, payments, purchases, deletion, publishing, or sending messages. Website compatibility varies; some sites block embedded browsers.", style = MaterialTheme.typography.labelSmall)
    }
}
