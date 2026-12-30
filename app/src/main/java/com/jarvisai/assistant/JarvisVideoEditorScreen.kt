@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.jarvisai.assistant

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.SpannableString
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
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Contrast
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun JarvisVideoEditorScreen(store: SecureStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Uri?>(null) }
    var startSeconds by remember { mutableStateOf("0") }
    var endSeconds by remember { mutableStateOf("30") }
    var captionPrompt by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var effect by remember { mutableStateOf("Original") }
    var rotation by remember { mutableStateOf("0°") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Select a video to start editing.") }
    var exported by remember { mutableStateOf<Uri?>(null) }
    fun generateAiCaption() {
        if (busy || captionPrompt.isBlank()) return
        val provider = store.get("provider", "Gemini")
        val key = store.get("apiKey_${provider}", store.get("apiKey", ""))
        val model = store.get("model_${provider}", when (provider) { "Groq" -> "openai/gpt-oss-120b"; "OpenRouter" -> "openai/gpt-4o-mini"; else -> "gemini-3.8-flash" })
        val endpoint = store.get("endpoint_${provider}", "")
        if (key.isBlank()) { status = "Set your AI provider API key in Settings to generate a caption."; return }
        busy = true
        status = "JARVIS is drafting a short video caption…"
        scope.launch {
            try {
                caption = withContext(Dispatchers.IO) {
                    AiEngine.chat(provider, key, model, endpoint, emptyList(),
                        "Write one concise, engaging, accurate on-screen video caption (maximum 100 characters) for this user-provided description. Do not invent facts or hashtags. Return only the caption.\n\n" + captionPrompt.take(500))
                }.take(120)
                status = "AI caption draft ready. Review or edit it before exporting."
            } catch (e: Exception) {
                status = e.message?.take(200) ?: "AI caption generation failed."
            } finally { busy = false }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        source = uri
        exported = null
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            status = "Video selected. Set trim range, effect and optional caption."
        }
    }

    fun exportVideo() {
        val uri = source ?: run { status = "Select a video first."; return }
        val start = (startSeconds.toLongOrNull() ?: -1L) * 1000L
        val end = (endSeconds.toLongOrNull() ?: -1L) * 1000L
        if (start < 0 || end <= start || end - start > 30L * 60L * 1000L) {
            status = "Enter a valid trim range. Maximum export duration is 30 minutes."
            return
        }
        if (busy) return
        busy = true
        exported = null
        status = "Rendering video. Keep JARVIS open until export finishes."
        val output = File(context.cacheDir, "jarvis-edit-${System.currentTimeMillis()}.mp4")
        val mediaItem = MediaItem.Builder().setUri(uri)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(start).setEndPositionMs(end).build()).build()
        val effects = mutableListOf<androidx.media3.common.Effect>()
        when (effect) {
            "Grayscale" -> effects += RgbFilter.createGrayscaleFilter()
            "Inverted" -> effects += RgbFilter.createInvertedFilter()
            "High contrast" -> effects += Contrast(0.35f)
        }
        val degrees = rotation.removeSuffix("°").toFloatOrNull() ?: 0f
        if (degrees != 0f) effects += ScaleAndRotateTransformation.Builder().setRotationDegrees(degrees).build()
        if (caption.isNotBlank()) effects += OverlayEffect(listOf(
            TextOverlay.createStaticTextOverlay(SpannableString(caption.trim().take(120)))
        ))
        val edited = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), effects)).build()
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    scope.launch {
                        try {
                            val saved = withContext(Dispatchers.IO) { saveToMovies(context, output) }
                            exported = saved
                            status = "Export complete. Saved to Movies/JARVIS AI."
                        } catch (e: Exception) {
                            status = "Render completed, but saving failed: ${e.message ?: "storage error"}"
                        } finally {
                            output.delete()
                            busy = false
                        }
                    }
                }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    output.delete()
                    busy = false
                    status = "Video export failed: ${exportException.message ?: "unsupported codec or media"}"
                }
            }).build()
        try {
            transformer.start(edited, output.absolutePath)
        } catch (e: Exception) {
            output.delete()
            busy = false
            status = "Could not start video export: ${e.message ?: "unknown error"}"
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("JARVIS AI VIDEO EDITOR", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("On-device editing: trim, color effects, rotate, burn-in caption and MP4 export. Rendering load depends on phone codec, resolution and free storage.")
        OutlinedButton(onClick = { picker.launch(arrayOf("video/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (source == null) "SELECT VIDEO" else "CHANGE VIDEO") }
        if (source != null) Text("Selected: ${source?.lastPathSegment?.takeLast(70) ?: "Video"}")
        OutlinedTextField(value = startSeconds, onValueChange = { startSeconds = it.filter(Char::isDigit).take(6) }, label = { Text("Trim start (seconds)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = endSeconds, onValueChange = { endSeconds = it.filter(Char::isDigit).take(6) }, label = { Text("Trim end (seconds)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Video effect")
        var effectExpanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { effectExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(effect) }
            DropdownMenu(expanded = effectExpanded, onDismissRequest = { effectExpanded = false }) {
                listOf("Original", "Grayscale", "Inverted", "High contrast").forEach { value ->
                    DropdownMenuItem(text = { Text(value) }, onClick = { effect = value; effectExpanded = false })
                }
            }
        }
        Text("Rotation")
        var rotationExpanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { rotationExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text(rotation) }
            DropdownMenu(expanded = rotationExpanded, onDismissRequest = { rotationExpanded = false }) {
                listOf("0°", "90°", "180°", "270°").forEach { value ->
                    DropdownMenuItem(text = { Text(value) }, onClick = { rotation = value; rotationExpanded = false })
                }
            }
        }
        OutlinedTextField(value = captionPrompt, onValueChange = { captionPrompt = it.take(500) }, label = { Text("Describe your video for an AI caption") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        OutlinedButton(onClick = { generateAiCaption() }, enabled = !busy && captionPrompt.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("GENERATE AI CAPTION") }
        OutlinedTextField(value = caption, onValueChange = { caption = it.take(120) }, label = { Text("On-screen caption (review/edit before export)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Button(onClick = { exportVideo() }, enabled = source != null && !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "RENDERING..." else "EXPORT MP4")
        }
        Text(status, color = MaterialTheme.colorScheme.secondary)
        exported?.let { uri ->
            Button(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "Share edited JARVIS video"))
            }, modifier = Modifier.fillMaxWidth()) { Text("SHARE EXPORTED VIDEO") }
        }
        Text("Tip: Redmi 14C par pehle short 720p clips test karo. Very long/high-resolution exports can be slow or fail if the encoder runs out of memory.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun saveToMovies(context: android.content.Context, source: File): Uri {
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "JARVIS-${System.currentTimeMillis()}.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/JARVIS AI")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
    }
    val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("Could not create video in MediaStore.")
    try {
        context.contentResolver.openOutputStream(uri, "w")!!.use { output -> source.inputStream().use { it.copyTo(output) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        }
        return uri
    } catch (e: Exception) {
        context.contentResolver.delete(uri, null, null)
        throw e
    }
}
