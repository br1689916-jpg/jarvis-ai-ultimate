package com.jarvisai.assistant

import android.os.Bundle
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val Navy = Color(0xFF071321)
private val Panel = Color(0xFF10263A)
private val Cyan = Color(0xFF35DDF5)
private val WhiteBlue = Color(0xFFE7F8FF)

class MainActivity : ComponentActivity() {
    private lateinit var tts: TextToSpeech
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { }
        val store = SecureStore(this)
        setContent {
            JarvisApp(
                store = store,
                speak = { text -> tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis") }
            )
        }
    }
    override fun onDestroy() {
        if (::tts.isInitialized) tts.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun JarvisApp(store: SecureStore, speak: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(store.get("provider", "Gemini")) }
    var apiKey by remember { mutableStateOf(store.get("apiKey", "")) }
    var model by remember { mutableStateOf(store.get("model", "gemini-2.0-flash")) }
    var endpoint by remember { mutableStateOf(store.get("endpoint", "")) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("SYSTEM ONLINE • READY") }
    var showSettings by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf(ChatLine("JARVIS", "नमस्ते! मैं JARVIS हूँ। अपनी API key सेट करके मुझसे बात शुरू करें।")) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) message = spoken
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Cyan, background = Navy, surface = Panel, onPrimary = Navy,
        onBackground = WhiteBlue, onSurface = WhiteBlue
    )) {
        Surface(Modifier.fillMaxSize(), color = Navy) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("J.A.R.V.I.S", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Black)
                        Text("PERSONAL AI • ${provider.uppercase()}", color = Color.LightGray, fontSize = 10.sp)
                    }
                    IconButton(onClick = { showSettings = !showSettings }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Cyan)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(142.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(128.dp).background(Color(0x2235DDF5), CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(98.dp).background(Color(0x3335DDF5), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Cyan, modifier = Modifier.size(54.dp))
                        }
                    }
                }
                Text(status, color = Cyan, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(12.dp))
                if (showSettings) {
                    SettingsPanel(provider, { provider = it; store.put("provider", it); model = defaultModel(it) },
                        apiKey, { apiKey = it; store.put("apiKey", it) },
                        model, { model = it; store.put("model", it) },
                        endpoint, { endpoint = it; store.put("endpoint", it) },
                        onTest = {
                            busy = true; status = "TESTING CONNECTION..."
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { AiEngine.test(provider, apiKey, model, endpoint) }
                                status = result
                                busy = false
                            }
                        }, busy = busy)
                } else {
                    Text("CONVERSATION", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(messages) { line ->
                            Surface(color = if (line.who == "YOU") Color(0xFF173B52) else Panel, shape = RoundedCornerShape(14.dp)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(line.who, color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(4.dp))
                                    Text(line.text, color = WhiteBlue)
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = message, onValueChange = { message = it }, modifier = Modifier.weight(1f),
                            placeholder = { Text("JARVIS से बात करें...") }, singleLine = true)
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                action = RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                            }
                            try { speech.launch(intent) } catch (_: Exception) { status = "SPEECH INPUT NOT AVAILABLE" }
                        }) { Icon(Icons.Default.Mic, contentDescription = "Voice", tint = Cyan) }
                        IconButton(enabled = !busy && message.isNotBlank(), onClick = {
                            val prompt = message.trim()
                            message = ""; messages.add(ChatLine("YOU", prompt))
                            busy = true; status = "JARVIS THINKING..."
                            scope.launch {
                                val answer = withContext(Dispatchers.IO) { AiEngine.chat(provider, apiKey, model, endpoint, messages.dropLast(1).takeLast(12), prompt) }
                                messages.add(ChatLine("JARVIS", answer))
                                if (!answer.startsWith("ERROR:")) speak(answer)
                                status = if (answer.startsWith("ERROR:")) "CHECK API SETTINGS" else "SYSTEM ONLINE • READY"
                                busy = false
                            }
                        }) { Icon(Icons.Default.Send, contentDescription = "Send", tint = Cyan) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("JARVIS AI • API KEY STAYS ON THIS DEVICE", color = Color.Gray, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun SettingsPanel(
    provider: String, setProvider: (String) -> Unit,
    apiKey: String, setApiKey: (String) -> Unit,
    model: String, setModel: (String) -> Unit,
    endpoint: String, setEndpoint: (String) -> Unit,
    onTest: () -> Unit, busy: Boolean
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AI PROVIDER SETTINGS", color = Cyan, fontWeight = FontWeight.Bold)
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Provider: $provider") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf("Gemini", "OpenAI", "Claude", "Groq", "OpenRouter", "DeepSeek", "Custom OpenAI-compatible").forEach {
                    DropdownMenuItem(text = { Text(it) }, onClick = { setProvider(it); setModel(defaultModel(it)); expanded = false })
                }
            }
        }
        OutlinedTextField(value = apiKey, onValueChange = setApiKey, modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        OutlinedTextField(value = model, onValueChange = setModel, modifier = Modifier.fillMaxWidth(), label = { Text("Model ID") }, singleLine = true)
        OutlinedTextField(value = endpoint, onValueChange = setEndpoint, modifier = Modifier.fillMaxWidth(),
            label = { Text("Custom API URL (optional)") }, singleLine = true)
        Button(onClick = onTest, enabled = !busy && apiKey.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Testing..." else "TEST API CONNECTION")
        }
        Text("Gemini, OpenAI, Claude और compatible providers के लिए अलग request format इस्तेमाल होता है।", color = Color.LightGray, fontSize = 11.sp)
    }
}

private fun defaultModel(p: String) = when (p) {
    "Gemini" -> "gemini-2.0-flash"
    "OpenAI" -> "gpt-4o-mini"
    "Claude" -> "claude-3-5-haiku-latest"
    "Groq" -> "llama-3.3-70b-versatile"
    "OpenRouter" -> "openai/gpt-4o-mini"
    "DeepSeek" -> "deepseek-chat"
    else -> "your-model-name"
}
data class ChatLine(val who: String, val text: String)

