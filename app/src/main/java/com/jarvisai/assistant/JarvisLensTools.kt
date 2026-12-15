package com.jarvisai.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import org.json.JSONArray

@Composable
fun JarvisLensToolsScreen(onAsk: (String) -> Unit) {
    val context = LocalContext.current
    var recognizedText by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Camera ya gallery se text scan karein.") }
    var scanning by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(loadLensHistory(context)) }

    fun rememberAction(action: String) {
        history = (listOf(action) + history).distinct().take(12)
        saveLensHistory(context, history)
    }

    fun processImage(uri: Uri) {
        scanning = true
        status = "Hindi aur English text scan ho raha hai..."
        try {
            val image = InputImage.fromFilePath(context, uri)
            val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            var latinText = ""
            var hindiText = ""
            var finished = 0
            fun finish() {
                finished++
                if (finished == 2) {
                    recognizedText = listOf(latinText, hindiText).filter { it.isNotBlank() }.distinct().joinToString("\n")
                    status = if (recognizedText.isBlank()) "Text nahi mila. Search box mein apna sawal likhein." else "Scan complete • Hindi + English"
                    scanning = false
                    latin.close()
                    devanagari.close()
                    if (recognizedText.isNotBlank()) rememberAction(recognizedText.take(180))
                }
            }
            latin.process(image).addOnSuccessListener { latinText = it.text; finish() }.addOnFailureListener { finish() }
            devanagari.process(image).addOnSuccessListener { hindiText = it.text; finish() }.addOnFailureListener { finish() }
        } catch (e: Exception) {
            scanning = false
            status = "Image open nahi hui. Dusri photo try karein."
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) processImage(uri) else status = "Gallery selection cancel hua."
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap == null) {
            status = "Camera capture cancel hua."
        } else {
            scanning = true
            status = "Camera photo ka text scan ho raha hai..."
            val image = InputImage.fromBitmap(bitmap, 0)
            val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            var a = ""; var b = ""; var count = 0
            fun finish() {
                count++
                if (count == 2) {
                    recognizedText = listOf(a, b).filter { it.isNotBlank() }.distinct().joinToString("\n")
                    status = if (recognizedText.isBlank()) "Text nahi mila. Gallery se clear photo choose karein." else "Scan complete • Hindi + English"
                    scanning = false
                    latin.close(); devanagari.close()
                    if (recognizedText.isNotBlank()) rememberAction(recognizedText.take(180))
                }
            }
            latin.process(image).addOnSuccessListener { a = it.text; finish() }.addOnFailureListener { finish() }
            devanagari.process(image).addOnSuccessListener { b = it.text; finish() }.addOnFailureListener { finish() }
        }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (spoken.isNotBlank()) {
            query = spoken
            val contextText = recognizedText.takeIf { it.isNotBlank() }?.let { "\n\nScanned text:\n$it" }.orEmpty()
            rememberAction("Talk: $spoken")
            onAsk("You are JARVIS Lens. Answer the user's spoken question in clear Hindi/Hinglish. Use this scanned context if relevant:$contextText\n\nUser question: $spoken")
        }
    }

    fun startTalk() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS Lens se baat karein")
        }
        try { voice.launch(intent) } catch (_: Exception) { status = "Voice input available nahi hai." }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("JARVIS LENS", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text("Translate • Search • Talk — Hindi aur English text scan ke saath.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { camera.launch(null) }, modifier = Modifier.weight(1f), enabled = !scanning) {
                Icon(Icons.Default.CameraAlt, contentDescription = null); Spacer(Modifier.width(5.dp)); Text("Camera")
            }
            OutlinedButton(onClick = { gallery.launch("image/*") }, modifier = Modifier.weight(1f), enabled = !scanning) { Text("Gallery") }
        }
        if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status, color = MaterialTheme.colorScheme.secondary)
        OutlinedTextField(
            value = recognizedText, onValueChange = { recognizedText = it },
            modifier = Modifier.fillMaxWidth(), label = { Text("Scanned text (editable)") }, minLines = 4
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (recognizedText.isNotBlank()) {
                        rememberAction("Translate: " + recognizedText.take(150))
                        onAsk("Translate the following text. First identify its source language, then provide a faithful natural translation in Hindi and English. Preserve names, numbers and formatting. Explain unclear phrases briefly.\n\n$recognizedText")
                    } else status = "Pehle text scan ya paste karein."
                }, modifier = Modifier.weight(1f), enabled = !scanning
            ) { Icon(Icons.Default.Translate, contentDescription = null); Spacer(Modifier.width(4.dp)); Text("Translate") }
            OutlinedButton(
                onClick = {
                    val q = query.ifBlank { recognizedText }.trim()
                    if (q.isNotBlank()) {
                        rememberAction("Search: " + q.take(150))
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))) }
                        catch (_: Exception) { status = "Search open nahi ho paya." }
                    } else status = "Search ke liye text ya query likhein."
                }, modifier = Modifier.weight(1f)
            ) { Icon(Icons.Default.Search, contentDescription = null); Spacer(Modifier.width(4.dp)); Text("Search") }
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Ask or search anything") }, singleLine = true)
        Button(onClick = { startTalk() }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Mic, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("TALK TO JARVIS")
        }
        Button(
            onClick = {
                if (recognizedText.isNotBlank()) {
                    rememberAction("Ask JARVIS: " + recognizedText.take(150))
                    onAsk("I scanned this with JARVIS Lens. Read it carefully and explain/solve it step by step in simple Hindi/Hinglish.\n\n$recognizedText")
                } else if (query.isNotBlank()) onAsk(query.trim())
                else status = "Pehle text scan karein ya sawal likhein."
            }, modifier = Modifier.fillMaxWidth(), enabled = !scanning
        ) { Text("ASK JARVIS ABOUT THIS") }
        if (history.isNotEmpty()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Default.History, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("LENS HISTORY", style = MaterialTheme.typography.titleMedium)
            }
            history.forEach { item ->
                TextButton(onClick = { recognizedText = item; query = item }) {
                    Text(item, maxLines = 2)
                }
            }
        }
        Text("Privacy: OCR phone par hota hai. Text AI ko sirf tab bheja jata hai jab aap Translate, Talk ya Ask JARVIS dabate hain.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun loadLensHistory(context: Context): List<String> = try {
    val json = JSONArray(context.getSharedPreferences("jarvis_lens", Context.MODE_PRIVATE).getString("history", "[]"))
    (0 until json.length()).map { json.optString(it) }.filter { it.isNotBlank() }.take(12)
} catch (_: Exception) { emptyList() }

private fun saveLensHistory(context: Context, values: List<String>) {
    val json = JSONArray()
    values.take(12).forEach { json.put(it) }
    context.getSharedPreferences("jarvis_lens", Context.MODE_PRIVATE).edit().putString("history", json.toString()).apply()
}
