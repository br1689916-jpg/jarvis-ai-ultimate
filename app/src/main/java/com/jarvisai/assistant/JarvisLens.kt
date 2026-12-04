package com.jarvisai.assistant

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
import com.google.mlkit.vision.common.InputImage
import android.net.Uri
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions

@Composable
fun JarvisLensScreen(onAsk: (String) -> Unit) {
    var recognizedText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Camera se photo scan karein. Text recognition device par hota hai.") }
    var scanning by remember { mutableStateOf(false) }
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
                status = if (recognizedText.isBlank()) "Readable text nahi mila. Clear photo dobara lein." else "Scan complete • Hindi + English OCR"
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
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { image ->
        if (image == null) status = "Photo capture cancel hua."
        else scanImage(InputImage.fromBitmap(image, 0))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) status = "Gallery selection cancel hua."
        else try { scanImage(InputImage.fromFilePath(context, uri)) }
        catch (_: Exception) { status = "Selected image could not be opened." }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("JARVIS LENS", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF12D9FF))
        Text("Kitab, document, board ya printed question scan karein. Hindi aur English OCR device par chalega; AI ko bhejne se pehle text aap review aur edit kar sakte hain.")
        Button(onClick = { camera.launch(null) }, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
            Icon(Icons.Default.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (scanning) "SCANNING..." else "OPEN CAMERA & SCAN")
        }
        OutlinedButton(onClick = { gallery.launch("image/*") }, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
            Text("CHOOSE IMAGE FROM GALLERY")
        }
        Text(status, color = MaterialTheme.colorScheme.secondary)
        if (recognizedText.isNotBlank()) {
            OutlinedTextField(value = recognizedText, onValueChange = { recognizedText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Recognized text (editable)") }, minLines = 5)
            Button(onClick = { onAsk("I scanned this with JARVIS Lens. Explain and answer it in simple Hindi/Hinglish. If it is a question, solve it step by step:\n\n$recognizedText") }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("ASK JARVIS ABOUT THIS")
            }
        } else {
            Text("Tip: Achhi roshni rakhein, page seedha rakhein aur text ko frame mein poora laayein.")
        }
        Text("Privacy: OCR on-device hai. 'Ask JARVIS' dabane par recognized text configured AI provider ko bheja jayega.", style = MaterialTheme.typography.bodySmall)
    }
}
