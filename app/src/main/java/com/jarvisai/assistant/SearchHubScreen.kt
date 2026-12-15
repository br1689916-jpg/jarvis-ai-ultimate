package com.jarvisai.assistant

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SearchHubScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("Web") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var webResults by remember { mutableStateOf<List<WebSearchResult>>(emptyList()) }
    var imageResults by remember { mutableStateOf<List<ImageSearchResult>>(emptyList()) }

    fun runSearch() {
        if (query.isBlank() || loading) return
        loading = true
        error = ""
        webResults = emptyList()
        imageResults = emptyList()
        val requestedQuery = query.trim()
        scope.launch {
            try {
                if (mode == "Web") {
                    webResults = withContext(Dispatchers.IO) { WebSearch.search(requestedQuery, 8) }
                    if (webResults.isEmpty()) error = "No web results found. Try a more specific query."
                } else {
                    imageResults = withContext(Dispatchers.IO) { ImageSearch.search(requestedQuery, 12) }
                    if (imageResults.isEmpty()) error = "No image results found. Try another search phrase."
                }
            } catch (e: Exception) {
                error = e.message?.take(180) ?: "Search failed. Check your internet connection."
            } finally {
                loading = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("JARVIS WEB & IMAGE SEARCH", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        OutlinedTextField(
            value = query, onValueChange = { query = it.take(180) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Search anything") }, singleLine = true
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { mode = "Web" }, modifier = Modifier.weight(1f)) { Text(if (mode == "Web") "✓ Web Search" else "Web Search") }
            OutlinedButton(onClick = { mode = "Images" }, modifier = Modifier.weight(1f)) { Text(if (mode == "Images") "✓ Image Search" else "Image Search") }
        }
        Button(onClick = { runSearch() }, enabled = query.isNotBlank() && !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "SEARCHING..." else "SEARCH")
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (mode == "Web") {
            webResults.forEach { item ->
                Card(Modifier.fillMaxWidth().clickable {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                }) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(item.snippet, style = MaterialTheme.typography.bodySmall)
                        Text(item.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        } else {
            imageResults.forEach { item ->
                Card(Modifier.fillMaxWidth().clickable {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.pageUrl))) }
                }) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AsyncImage(model = item.imageUrl, contentDescription = item.title, modifier = Modifier.fillMaxWidth().height(170.dp))
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        Text("Source: ${item.license}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Text("Search results depend on public source availability and network access. Image source pages open when tapped.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
