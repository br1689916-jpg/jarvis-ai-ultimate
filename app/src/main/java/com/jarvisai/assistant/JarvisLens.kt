package com.jarvisai.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
fun JarvisLensVisionScreen(
    onAsk: (String) -> Unit,
    onAskImage: (String, String) -> Unit
) {
    var recognizedText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Camera se photo scan karein. Text recognition device par hota hai.") }
    var scanning by remember { mutableStateOf(false) }
    var imageBase64 by remember { mutableStateOf("") }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current

    fun scanImage(input: InputImage) {
        scanning = true
        status = "Hindi aur English text scan ho raha hai..."
        val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        var latinText = ""
        var devanagariText = ""
        var finished = 0
        fun finishOne() {
            finished += 1
            if (finished == 2) {
                val combined = listOf(latinText, devanagariText).filter { it.isNotBlank() }.distinct()
                recognizedText = combined.joinToString("\n")
                status = if (recognizedText.isBlank()) "Readable text nahi mila. Photo phir bhi AI ko bhej sakte hain." else "Scan complete • Hindi + English OCR"
                scanning = false
                latin.close()
                devanagari.close()
            }
        }
        latin.process(input)
            .addOnSuccessListener { latinText = it.text; finishOne() }
            .addOnFailureListener { finishOne() }
        devanagari.process(input)
            .addOnSuccessListener { devanagariText = it.text; finishOne() }
            .addOnFailureListener { finishOne() }
    }

    fun handleImage(uri: Uri) {
        imageBase64 = ""
        try {
            val encoded = compressImageForVision(context, uri)
            if (encoded != null) imageBase64 = encoded
            else status = "Photo AI upload ke liye prepare nahi ho paya."
            scanImage(InputImage.fromFilePath(context, uri))
        } catch (_: Exception) {
            status = "Selected image could not be opened."
            scanning = false
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingPhotoUri
        if (success && uri != null) handleImage(uri)
        else status = "Photo capture cancel hua."
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) status = "Gallery selection cancel hua."
        else handleImage(uri)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("JARVIS LENS", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF12D9FF))
        Text("Camera ya Gallery se photo chunein. Hindi/English OCR phone par hota hai. Photo ko AI vision model ko bhejne se pehle aap khud button dabayenge.")
        Button(onClick = {
            try {
                val file = File.createTempFile("jarvis_lens_", ".jpg", context.cacheDir)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                pendingPhotoUri = uri
                camera.launch(uri)
            } catch (_: Exception) {
                status = "Camera start nahi ho paya. Gallery se photo choose karein."
            }
        }, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
            Icon(Icons.Default.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (scanning) "SCANNING..." else "OPEN CAMERA & CAPTURE PHOTO")
        }
        OutlinedButton(onClick = { gallery.launch("image/*") }, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
            Text("CHOOSE IMAGE FROM GALLERY")
        }
        Text(status, color = MaterialTheme.colorScheme.secondary)
        if (recognizedText.isNotBlank()) {
            OutlinedTextField(value = recognizedText, onValueChange = { recognizedText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Recognized text (editable)") }, minLines = 5)
            Button(onClick = { onAsk("I scanned this with JARVIS Lens. Explain and answer it in simple Hindi/Hinglish. If it is a question, solve it step by step:\n\n$recognizedText") }, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
                Icon(Icons.Default.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("ASK JARVIS ABOUT THIS TEXT")
            }
        }
        if (imageBase64.isNotBlank()) {
            Button(
                onClick = { onAskImage("Please inspect this photo carefully. Describe what is visible and answer my question in simple Hindi/Hinglish. If it contains a document or question, read and explain it.", imageBase64) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !scanning
            ) {
                Text("ASK JARVIS TO UNDERSTAND THE PHOTO")
            }
            Text("Photo will be sent to your selected AI provider. Vision support depends on the selected model.", style = MaterialTheme.typography.bodySmall)
        } else if (recognizedText.isBlank()) {
            Text("Tip: Achhi roshni rakhein, page seedha rakhein aur text ko frame mein poora laayein.")
        }
        Text("Privacy: OCR on-device hai. Photo ya recognized text tabhi AI provider ko bheja jayega jab aap Ask JARVIS button dabayenge.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun compressImageForVision(context: Context, uri: Uri): String? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 1600) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    var bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null

    try {
        val maxDimension = maxOf(bitmap.width, bitmap.height)
        if (maxDimension > 1280) {
            val scale = 1280f / maxDimension
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
            if (scaled !== bitmap) {
                bitmap.recycle()
                bitmap = scaled
            }
        }
        val output = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 78, output)) return null
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    } finally {
        bitmap.recycle()
    }
}
