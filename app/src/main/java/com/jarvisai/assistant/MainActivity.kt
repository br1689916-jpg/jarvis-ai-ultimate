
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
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

private val Navy = Color(0xFF020914)
private val Panel = Color(0xFF071729)
private val Cyan = Color(0xFF16DFFF)
private val Blue = Color(0xFF287BFF)
private val WhiteBlue = Color(0xFFE7F8FF)
private val Muted = Color(0xFF91AFC8)
private val Green = Color(0xFF00E6AE)

class MainActivity : ComponentActivity() {
    private lateinit var tts: TextToSpeech

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { }
        val store = SecureStore(this)

        setContent {
            JarvisApp(
                store = store,
                speak = { text ->
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
                }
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

    val messages = remember {
        mutableStateListOf(
            ChatLine("JARVIS", "नमस्ते! मैं JARVIS हूँ। अपनी API key सेट करके मुझसे बात शुरू करें।")
        )
    }

    val speech = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()

        if (!spoken.isNullOrBlank()) message = spoken
    }

    fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS से बात करें")
        }

        try {
            speech.launch(intent)
        } catch (_: Exception) {
            status = "SPEECH INPUT NOT AVAILABLE"
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan,
            background = Navy,
            surface = Panel,
            onPrimary = Navy,
            onBackground = WhiteBlue,
            onSurface = WhiteBlue
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Navy
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 15.dp, vertical = 12.dp)
            ) {

                // TOP HEADER
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "J.A.R.V.I.S",
                            color = Cyan,
                            fontSize = 27.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            "PERSONAL AI ASSISTANT",
                            color = Muted,
                            fontSize = 10.sp,
                            letterSpacing = 2.sp
                        )
                    }

                    IconButton(onClick = {
                        showSettings = !showSettings
                    }) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = Cyan
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (showSettings) {

                    Text(
                        "AI CONFIGURATION",
                        color = Cyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )

                    Spacer(Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        SettingsPanel(
                            provider,
                            {
                                provider = it
                                store.put("provider", it)
                                model = defaultModel(it)
                                store.put("model", model)
                            },
                            apiKey,
                            {
                                apiKey = it
                                store.put("apiKey", it)
                            },
                            model,
                            {
                                model = it
                                store.put("model", it)
                            },
                            endpoint,
                            {
                                endpoint = it
                                store.put("endpoint", it)
                            },
                            onTest = {
                                busy = true
                                status = "TESTING CONNECTION..."

                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        AiEngine.test(provider, apiKey, model, endpoint)
                                    }
                                    status = result
                                    busy = false
                                }
                            },
                            busy = busy
                        )
                    }

                } else {

                    // GREETING
                    Column {
                        Text(
                            "Good Evening, Alex",
                            color = WhiteBlue,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "How can I help you today?",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    // SYSTEM STATUS
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = Panel,
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, Color(0xFF123B55)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    "SYSTEM STATUS",
                                    color = Cyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Core System  •  Optimal",
                                    color = WhiteBlue,
                                    fontSize = 12.sp
                                )
                                Text(
                                    "AI Services  •  ${provider.uppercase()}",
                                    color = Muted,
                                    fontSize = 11.sp
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text("● ONLINE", color = Green, fontSize = 11.sp)
                                Text("● SECURE", color = Green, fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // CENTRAL JARVIS CORE
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "•  SYSTEM ONLINE  •",
                            color = Cyan,
                            fontSize = 11.sp,
                            letterSpacing = 3.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(8.dp))

                        Box(
                            modifier = Modifier.size(190.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(188.dp)
                                    .border(1.dp, Color(0x5535DDF5), CircleShape)
                            )

                            Box(
                                Modifier
                                    .size(158.dp)
                                    .border(2.dp, Blue, CircleShape)
                            )

                            Box(
                                Modifier
                                    .size(128.dp)
                                    .border(2.dp, Cyan, CircleShape)
                            )

                            Box(
                                Modifier
                                    .size(98.dp)
                                    .border(3.dp, Color(0xFF168BFF), CircleShape)
                                    .background(Color(0x3323CFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    Modifier
                                        .size(65.dp)
                                        .background(
                                            Cyan.copy(alpha = 0.15f),
                                            CircleShape
                                        )
                                        .border(2.dp, Cyan, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = "JARVIS Core",
                                        tint = Cyan,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            if (busy) "Thinking..." else "JARVIS READY",
                            color = WhiteBlue,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Text(
                            status,
                            color = Cyan,
                            fontSize = 10.sp
                        )

                        Spacer(Modifier.height(10.dp))

                        // VOICE CONTROLS
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(onClick = { startListening() }) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(5.dp))
                                Text("VOICE")
                            }

                            Spacer(Modifier.width(12.dp))

                            Button(
                                onClick = { startListening() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Cyan,
                                    contentColor = Navy
                                ),
                                shape = CircleShape,
                                modifier = Modifier.size(65.dp),
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = "Speak",
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            OutlinedButton(onClick = {
                                status = "SYSTEM ONLINE • READY"
                            }) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(5.dp))
                                Text("AUDIO")
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // PERFORMANCE CARDS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "CPU" to "34%",
                            "MEMORY" to "68%",
                            "STORAGE" to "78%"
                        ).forEach { item ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                color = Panel,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, Color(0xFF123B55)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        item.first,
                                        color = Muted,
                                        fontSize = 9.sp
                                    )
                                    Text(
                                        item.second,
                                        color = Cyan,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // CHAT AREA
                    Text(
                        "JARVIS CONVERSATION",
                        color = Cyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(messages) { line ->
                            Surface(
                                color = if (line.who == "YOU") {
                                    Color(0xFF102F50)
                                } else {
                                    Panel
                                },
                                shape = RoundedCornerShape(13.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp, Color(0xFF123B55)
                                )
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(11.dp)
                                ) {
                                    Text(
                                        line.who,
                                        color = Cyan,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(line.text, color = WhiteBlue, fontSize = 14.sp)
                                }
                            }
                        }
                    }

                    // QUICK ACTIONS
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("JARVIS से बात करें...") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp)
                        )
                        IconButton(onClick = { startListening() }) {
                            Icon(Icons.Default.Mic, contentDescription = "Voice input", tint = Cyan)
                        }
                        IconButton(
                            enabled = !busy && message.isNotBlank(),
                            onClick = {
                                val prompt = message.trim()
                                message = ""
                                messages.add(ChatLine("YOU", prompt))
                                busy = true
                                status = "JARVIS THINKING..."
                                scope.launch {
                                    val answer = withContext(Dispatchers.IO) {
                                        AiEngine.chat(
                                            provider, apiKey, model, endpoint,
                                            messages.dropLast(1).takeLast(12), prompt
                                        )
                                    }
                                    messages.add(ChatLine("JARVIS", answer))
                                    if (!answer.startsWith("ERROR:")) speak(answer)
                                    status = if (answer.startsWith("ERROR:")) "CHECK API SETTINGS" else "SYSTEM ONLINE • READY"
                                    busy = false
                                }
                            }
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Send", tint = Cyan)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "JARVIS AI • API KEY STAYS ON THIS DEVICE",
                    color = Color.Gray,
                    fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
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
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("AI PROVIDER SETTINGS", color = Cyan, fontWeight = FontWeight.Bold)
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Provider: $provider") }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                listOf(
                    "Gemini", "OpenAI", "Claude", "Groq",
                    "OpenRouter", "DeepSeek", "Custom OpenAI-compatible"
                ).forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            setProvider(option)
                            setModel(defaultModel(option))
                            expanded = false
                        }
                    )
                }
            }
        }
        OutlinedTextField(
            value = apiKey,
            onValueChange = setApiKey,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true
        )
        OutlinedTextField(
            value = model,
            onValueChange = setModel,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model ID") },
            singleLine = true
        )
        OutlinedTextField(
            value = endpoint,
            onValueChange = setEndpoint,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Custom API URL (optional)") },
            singleLine = true
        )
        Button(
            onClick = onTest,
            enabled = !busy && apiKey.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Testing..." else "TEST API CONNECTION")
        }
        Text(
            "Gemini, OpenAI, Claude और compatible providers के लिए अलग request format इस्तेमाल होता है।",
            color = Muted,
            fontSize = 11.sp
        )
    }
}

private fun defaultModel(provider: String): String = when (provider) {
    "Gemini" -> "gemini-2.0-flash"
    "OpenAI" -> "gpt-4o-mini"
    "Claude" -> "claude-3-5-haiku-latest"
    "Groq" -> "llama-3.3-70b-versatile"
    "OpenRouter" -> "openai/gpt-4o-mini"
    "DeepSeek" -> "deepseek-chat"
    else -> "your-model-name"
}

data class ChatLine(val who: String, val text: String)
