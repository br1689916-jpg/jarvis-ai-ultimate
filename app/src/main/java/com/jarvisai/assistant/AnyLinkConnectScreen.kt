package com.jarvisai.assistant

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

private data class SavedJarvisLink(val label: String, val url: String, val task: String)

private fun readSavedJarvisLinks(store: SecureStore): List<SavedJarvisLink> {
    val raw = store.get("jarvis_any_links_v1", "[]")
    return runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url").take(2048)
            if (url.isBlank()) null else SavedJarvisLink(
                item.optString("label").take(60).ifBlank { Uri.parse(url).host ?: "Saved link" },
                url,
                item.optString("task").take(300)
            )
        }
    }.getOrDefault(emptyList())
}

private fun writeSavedJarvisLinks(store: SecureStore, links: List<SavedJarvisLink>) {
    val array = JSONArray()
    links.take(30).forEach { link ->
        array.put(JSONObject().put("label", link.label).put("url", link.url).put("task", link.task))
    }
    store.put("jarvis_any_links_v1", array.toString())
}

private fun validateJarvisLink(raw: String): String? {
    val value = raw.trim().takeIf { it.isNotBlank() && it.length <= 2048 } ?: return null
    val scheme = Uri.parse(value).scheme?.lowercase().orEmpty()
    return if (scheme in setOf("http", "https") || !value.contains("://")) {
        normalizeAgentUrl(value)
    } else if (isSafeExternalAppScheme(scheme)) {
        value
    } else null
}

@Composable
fun AnyLinkConnectScreen(store: SecureStore, onConnect: (String, String) -> Unit) {
    var address by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var task by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Paste a website URL or supported Android app/deep link.") }
    var saved by remember { mutableStateOf(readSavedJarvisLinks(store)) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("JARVIS • ANY LINK CONNECT", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Website, HTTPS service page, shared URL, or supported Android app link ko save karke JARVIS Link Agent se open karo.")
        OutlinedTextField(value = label, onValueChange = { label = it.take(60) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Connection name (optional)") })
        OutlinedTextField(value = address, onValueChange = { address = it.take(2048) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Paste any website / app link") }, placeholder = { Text("https://example.com") })
        OutlinedTextField(value = task, onValueChange = { task = it.take(300) }, modifier = Modifier.fillMaxWidth(), minLines = 2, label = { Text("Optional task for JARVIS") }, placeholder = { Text("Summarize this page or find the information I need") })
        Button(onClick = {
            val safe = validateJarvisLink(address)
            if (safe == null) {
                status = "Invalid or blocked link. Use a valid HTTPS website or supported app deep link."
            } else {
                val name = label.trim().ifBlank { Uri.parse(safe).host ?: Uri.parse(safe).scheme ?: "Saved link" }
                val next = (saved.filterNot { it.url.equals(safe, true) } + SavedJarvisLink(name, safe, task.trim())).takeLast(30)
                saved = next
                writeSavedJarvisLinks(store, saved)
                address = safe
                status = "Link saved securely on this phone. Tap CONNECT to open it in JARVIS."
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("SAVE LINK") }
        OutlinedButton(onClick = {
            val safe = validateJarvisLink(address)
            if (safe == null) status = "Enter a valid HTTPS or supported app link first."
            else onConnect(safe, task.trim())
        }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Link, contentDescription = null)
            Text("CONNECT LINK IN JARVIS")
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Text("SAVED CONNECTIONS (${saved.size}/30)", style = MaterialTheme.typography.titleMedium)
        if (saved.isEmpty()) Text("No links saved yet.")
        saved.forEach { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.label, style = MaterialTheme.typography.titleSmall)
                    Text(item.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    if (item.task.isNotBlank()) Text("Task: ${item.task}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onConnect(item.url, item.task) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null)
                            Text("CONNECT")
                        }
                        OutlinedButton(onClick = {
                            saved = saved.filterNot { it.url == item.url }
                            writeSavedJarvisLinks(store, saved)
                            status = "Saved link removed."
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                            Text("REMOVE")
                        }
                    }
                }
            }
        }
        Text("Security: JARVIS rejects javascript/file/content links and private-network website targets in its AI browser. Page analysis is opt-in. Passwords, OTPs, payments and sensitive actions are not automated. External account authorization still uses each provider's official OAuth/API flow.", style = MaterialTheme.typography.bodySmall)
    }
}
