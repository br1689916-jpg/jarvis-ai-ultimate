package com.jarvisai.assistant

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun JarvisAudioTranscriptionScreen(store: SecureStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var filename by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Select an audio file. Nothing uploads until you tap Transcribe.") }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        audioUri = uri
        transcript = ""
        summary = ""
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            filename = uri.lastPathSegment?.substringAfterLast('/')?.take(90) ?: "Audio file"
            status = "Audio selected. Tap Transcribe to send it securely to Groq Whisper."
        }
    }

    fun transcribe() {
        val uri = audioUri ?: return
        if (busy) return
        val key = store.get("apiKey_Groq", "")
        val selectedFilename = filename.ifBlank { "audio" }
        if (key.isBlank()) {
            status = "Groq API key required. Save it in Settings → AI Provider. Audio upload is not started."
            return
        }
        busy = true
        status = "Transcribing audio…"
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(64 * 1024)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 25 * 1024 * 1024) { "Audio file exceeds 25 MB. Choose a smaller file." }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IllegalStateException("Could not open audio file.")
                    AudioTranscriptionEngine.transcribe(key, selectedFilename, mime, bytes)
                }
                transcript = result
                status = "Transcription complete. You can now summarize it."
            } catch (e: Exception) {
                status = e.message?.take(240) ?: "Audio transcription failed."
            } finally { busy = false }
        }
    }

    fun summarize() {
        if (transcript.isBlank() || busy) return
        val provider = store.get("provider", "Gemini")
        val key = store.get("apiKey_${provider}", store.get("apiKey", ""))
        val model = store.get("model_${provider}", when (provider) { "Groq" -> "openai/gpt-oss-120b"; "OpenRouter" -> "openai/gpt-4o-mini"; else -> "gemini-3.8-flash" })
        val endpoint = store.get("endpoint_${provider}", "")
        if (key.isBlank()) {
            status = "Set your selected AI provider API key in Settings to summarize the transcript."
            return
        }
        busy = true
        status = "JARVIS is summarizing the transcript…"
        scope.launch {
            try {
                summary = withContext(Dispatchers.IO) {
                    AiEngine.chat(provider, key, model, endpoint, emptyList(),
                        "Summarize this user-provided audio transcript. Provide key points, action items, names/dates only when present, and a short Hindi-English Hinglish summary. Do not invent missing details.\n\nTRANSCRIPT:\n" + transcript.take(24000))
                }
                status = "Summary ready."
            } catch (e: Exception) {
                status = e.message?.take(220) ?: "Summary failed."
            } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("JARVIS AUDIO TRANSCRIPTION", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Audio file → Hindi/English/multilingual speech-to-text → AI summary and action items. File is uploaded only after you tap Transcribe.")
        OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (audioUri == null) "SELECT AUDIO FILE" else "CHANGE AUDIO FILE")
        }
        if (filename.isNotBlank()) Text(filename)
        Button(onClick = { transcribe() }, enabled = audioUri != null && !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "PLEASE WAIT…" else "TRANSCRIBE AUDIO")
        }
        Text(status, color = MaterialTheme.colorScheme.secondary)
        if (transcript.isNotBlank()) {
            Text("TRANSCRIPT", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = transcript, onValueChange = { transcript = it.take(24000) }, modifier = Modifier.fillMaxWidth(), minLines = 6)
            Button(onClick = { summarize() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("SUMMARIZE WITH JARVIS") }
        }
        if (summary.isNotBlank()) {
            Text("AI SUMMARY", style = MaterialTheme.typography.titleMedium)
            Text(summary)
            OutlinedButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "TRANSCRIPT\n$transcript\n\nSUMMARY\n$summary")
                context.startActivity(Intent.createChooser(send, "Export audio notes"))
            }, modifier = Modifier.fillMaxWidth()) { Text("SHARE / EXPORT NOTES") }
        }
        Text("Groq Whisper file upload limit in this app: 25 MB. Network access and API quota are required. Avoid uploading private recordings unless you consent to provider processing.", style = MaterialTheme.typography.bodySmall)
    }
}
