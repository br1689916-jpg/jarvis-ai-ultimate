package com.jarvisai.assistant

import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

@Composable
fun JarvisLensScreen(onAsk: (String) -> Unit) {
    var recognizedText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Camera se photo scan karein. Text recognition device par hota hai.") }
    var scanning by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { image ->
        if (image == null) {
            status = "Photo capture cancel hua."
        } else {
            scanning = true
            status = "Image scan ho rahi hai..."
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(InputImage.fromBitmap(image, 0))
                .addOnSuccessListener { result ->
                    recognizedText = result.text
                    status = if (result.text.isBlank()) "Koi readable text nahi mila. Clear photo dobara lein." else "Scan complete • ${result.text.length} characters"
                    scanning = false
                    recognizer.close()
                }
                .addOnFailureListener {
                    status = "Scan fail hua: ${it.localizedMessage ?: "Unknown error"}"
                    scanning = false
                    recognizer.close()
                }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("JARVIS LENS", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF12D9FF))
        Text("Kisi kitab, document, board ya printed question ko camera se scan karein. OCR device par chalega; AI ko bhejne se pehle text aap dekh sakte hain.")
        Button(onClick = { camera.launch(null) }, modifier = Modifier.fillMaxWidth(), enabled = !scanning) {
            Icon(Icons.Default.CameraAlt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (scanning) "SCANNING..." else "OPEN CAMERA & SCAN")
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
            Text("Tip: Achhi roshni rakhein, page ko seedha rakhein aur text ko frame mein poora laayein.")
        }
        Text("Privacy: OCR on-device hai. 'Ask JARVIS' dabane par recognized text configured AI provider ko bheja jayega.", style = MaterialTheme.typography.bodySmall)
    }
}
