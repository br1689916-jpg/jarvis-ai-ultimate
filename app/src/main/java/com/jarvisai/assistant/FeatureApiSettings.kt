package com.jarvisai.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun FeatureApiSettingsPanel(store: SecureStore) {
    var provider by remember { mutableStateOf(store.get("feature_provider", "Gemini")) }
    var expanded by remember { mutableStateOf(false) }
    var lensKey by remember { mutableStateOf(store.get("feature_api_key", store.get("lens_api_key", ""))) }
    var imageGenKey by remember { mutableStateOf(store.get("image_generation_api_key", "")) }
    var imageEditKey by remember { mutableStateOf(store.get("image_editing_api_key", "")) }
    var videoGenKey by remember { mutableStateOf(store.get("video_generation_api_key", "")) }
    var videoEditKey by remember { mutableStateOf(store.get("video_editing_api_key", "")) }
    var searchKey by remember { mutableStateOf(store.get("web_search_api_key", store.get("brave_image_api_key", ""))) }
    var homeUrl by remember { mutableStateOf(store.get("home_assistant_url", "")) }
    var homeToken by remember { mutableStateOf(store.get("home_assistant_token", "")) }
    var homeStatus by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("FEATURE-SPECIFIC API KEYS")
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Feature Provider: $provider")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf("Gemini", "Groq", "OpenRouter").forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    provider = option
                    store.put("feature_provider", option)
                    expanded = false
                })
            }
        }
        Text("Main AI provider aur Feature provider independent hain. Yahan save ki gayi keys main AI key ko replace nahi karti.")
        OutlinedTextField(
            value = lensKey, onValueChange = { lensKey = it; store.put("feature_api_key", it); store.put("lens_api_key", it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Lens / Photo Understanding API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true
        )
        OutlinedTextField(
            value = imageGenKey, onValueChange = { imageGenKey = it; store.put("image_generation_api_key", it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Image Generation API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true
        )
        OutlinedTextField(
            value = imageEditKey, onValueChange = { imageEditKey = it; store.put("image_editing_api_key", it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Image Editing API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true
        )
        OutlinedTextField(
            value = videoGenKey, onValueChange = { videoGenKey = it; store.put("video_generation_api_key", it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Video Generation API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true
        )
        OutlinedTextField(
            value = videoEditKey, onValueChange = { videoEditKey = it; store.put("video_editing_api_key", it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Video Editing API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true
        )
        OutlinedTextField(
            value = searchKey, onValueChange = { searchKey = it; store.put("web_search_api_key", it); store.put("brave_image_api_key", it) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Web + Image Search API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true
        )
        Text("SMART HOME / HOME ASSISTANT")
        Text("Optional integration. HTTPS server + long-lived token required. Actions are allow-listed and require voice confirmation.")
        OutlinedTextField(value = homeUrl, onValueChange = { homeUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Home Assistant HTTPS URL") }, singleLine = true)
        OutlinedTextField(value = homeToken, onValueChange = { homeToken = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Long-lived access token") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { homeStatus = HomeAssistantClient.saveSettings(store, homeUrl, homeToken) ?: "Home Assistant settings saved securely." }) { Text("SAVE SMART HOME") }
            OutlinedButton(onClick = { HomeAssistantClient.clearSettings(store); homeUrl = ""; homeToken = ""; homeStatus = "Home Assistant disconnected." }) { Text("DISCONNECT") }
        }
        if (homeStatus.isNotBlank()) Text(homeStatus)
        Text("Voice: 'smart home turn on light.kitchen' → preview → 'confirm smart home'. Cancel with 'cancel smart home'.")
        Text("Note: API key save karna provider integration ko automatically activate nahi karta. Har feature ko supported model/API endpoint chahiye.")
    }
}
