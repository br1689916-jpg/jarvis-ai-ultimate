package com.jarvisai.assistant

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
fun ImageStudioScreen(store: SecureStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var output by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Create a new image or select a photo to edit.") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        sourceUri = uri
        output = null
        status = if (uri == null) "No photo selected." else "Photo selected. Enter an edit instruction."
    }

    fun runImageTask(edit: Boolean) {
        if (busy || prompt.isBlank()) return
        val featureProvider = store.get("feature_provider", "Gemini")
        if (featureProvider != "Gemini") {
            status = "Image Studio currently uses Gemini image API. Select Gemini as Feature Provider in Settings."
            return
        }
        val key = if (edit) {
            store.get("image_editing_api_key", "").ifBlank { store.get("image_generation_api_key", store.get("feature_api_key", "")) }
        } else {
            store.get("image_generation_api_key", "").ifBlank { store.get("feature_api_key", "") }
        }
        if (key.isBlank()) {
            status = "Add the Gemini key in Settings → Feature-specific API Keys."
            return
        }
        val uri = sourceUri
        if (edit && uri == null) {
            status = "Choose a photo before using AI Edit."
            return
        }
        busy = true
        status = if (edit) "AI is editing your photo..." else "AI is generating your image..."
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (edit && uri != null) {
                        val bytes = compressForEditing(context, uri)
                        GeminiImageGenerator.edit(key, prompt.trim(), bytes, "image/jpeg")
                    } else {
                        GeminiImageGenerator.generate(key, prompt.trim())
                    }
                }
                output = result
                status = "Image ready. You can share it or save it from the share sheet."
            } catch (e: Exception) {
                status = e.message?.take(220) ?: "Image request failed. Check the Gemini key, model access and network."
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("JARVIS IMAGE STUDIO", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Gemini image generation and photo editing. Video generation/editing keys are stored separately, but no video provider workflow is included in the current branches.")
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it.take(1200) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Describe the image or photo edit") },
            minLines = 3
        )
        OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            Text(if (sourceUri == null) "SELECT PHOTO TO EDIT" else "CHANGE SELECTED PHOTO")
        }
        if (sourceUri != null) {
            AsyncImage(model = sourceUri, contentDescription = "Photo selected for editing", modifier = Modifier.fillMaxWidth().height(190.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { runImageTask(false) }, enabled = !busy && prompt.isNotBlank(), modifier = Modifier.weight(1f)) {
                Text(if (busy) "PLEASE WAIT" else "GENERATE")
            }
            OutlinedButton(onClick = { runImageTask(true) }, enabled = !busy && prompt.isNotBlank() && sourceUri != null, modifier = Modifier.weight(1f)) {
                Text("AI EDIT")
            }
        }
        if (busy) Text("Please keep JARVIS open until the request finishes.")
        Text(status, color = MaterialTheme.colorScheme.secondary)
        output?.let { bytes ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(model = bytes, contentDescription = "Generated or edited image", modifier = Modifier.fillMaxWidth().height(260.dp))
                    Button(onClick = {
                        runCatching {
                            val file = File(context.cacheDir, "jarvis-image-${System.currentTimeMillis()}.png")
                            file.writeBytes(bytes)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val share = Intent(Intent.ACTION_SEND).setType("image/png")
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                .setClipData(ClipData.newUri(context.contentResolver, "JARVIS image", uri))
                            context.startActivity(Intent.createChooser(share, "Save or share JARVIS image"))
                        }.onFailure { status = "Could not open the share sheet." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("SAVE / SHARE IMAGE") }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Use your own Gemini API key. Provider availability, quotas and billing depend on your Google AI account.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun compressForEditing(context: Context, uri: Uri): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Could not read the selected photo." }
    var sample = 1
    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1280) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: throw IllegalStateException("Could not open the selected photo.")
    return try {
        ByteArrayOutputStream().use { stream ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            val bytes = stream.toByteArray()
            require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) { "Compressed photo is still larger than 8 MB." }
            bytes
        }
    } finally {
        bitmap.recycle()
    }
}
