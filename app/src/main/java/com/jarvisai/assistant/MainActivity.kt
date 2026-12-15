package com.jarvisai.assistant

import android.os.Bundle
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.provider.Settings
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.speech.tts.TextToSpeech
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Navy = Color(0xFF020810)
private val Panel = Color(0xFF061522)
private val Panel2 = Color(0xFF091D2D)
private val Cyan = Color(0xFF12D9FF)
private val Blue = Color(0xFF168BFF)
private val WhiteBlue = Color(0xFFEAF8FF)
private val Muted = Color(0xFF91AEC3)
private val Green = Color(0xFF00E6B0)
private val Line = Color(0xFF12364B)

class MainActivity : ComponentActivity() {
    private lateinit var tts: TextToSpeech

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                // Lower pitch and slightly slower rate for a deeper, boy-like JARVIS voice.
                val voiceSettings = SecureStore(this)
                tts.setLanguage(Locale.forLanguageTag(voiceSettings.get("speech_language", "hi-IN")))
                tts.setPitch(voiceSettings.get("speech_pitch", "0.82").toFloatOrNull()?.coerceIn(0.65f, 1.25f) ?: 0.82f)
                tts.setSpeechRate(voiceSettings.get("speech_rate", "0.92").toFloatOrNull()?.coerceIn(0.5f, 1.5f) ?: 0.92f)
            }
        }
        val store = SecureStore(this)
        setContent {
            LoginGate(store) {
                JarvisApp(store = store, speak = { text ->
                    tts.setLanguage(Locale.forLanguageTag(store.get("speech_language", "hi-IN")))
                    tts.setPitch(store.get("speech_pitch", "0.82").toFloatOrNull()?.coerceIn(0.65f, 1.25f) ?: 0.82f)
                    tts.setSpeechRate(store.get("speech_rate", "0.92").toFloatOrNull()?.coerceIn(0.5f, 1.5f) ?: 0.92f)
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
                })
            }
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
    val context = LocalContext.current
    var provider by remember { mutableStateOf(store.get("provider", "Gemini")) }
    var featureProvider by remember { mutableStateOf(store.get("feature_provider", "Gemini")) }
    var featureApiKey by remember { mutableStateOf(store.get("feature_api_key", "")) }
    var apiKey by remember { mutableStateOf(store.get("apiKey", "")) }
    var geminiKey by remember { mutableStateOf(store.get("gemini_api_key", if (store.get("provider", "Gemini") == "Gemini") store.get("apiKey", "") else "")) }
    var braveKey by remember { mutableStateOf(store.get("brave_image_api_key", "")) }
    var lensKey by remember { mutableStateOf(store.get("lens_api_key", "")) }
    var imageGenKey by remember { mutableStateOf(store.get("image_generation_api_key", "")) }
    var imageEditKey by remember { mutableStateOf(store.get("image_editing_api_key", "")) }
    var videoGenKey by remember { mutableStateOf(store.get("video_generation_api_key", "")) }
    var videoEditKey by remember { mutableStateOf(store.get("video_editing_api_key", "")) }
    var model by remember {
        mutableStateOf(
            store.get("model", defaultModel(provider)).let {
                when {
                    provider == "Gemini" && it in setOf("gemini-2.0-flash", "gemini-2.0-flash-001", "gemini-2.5-flash") -> defaultModel(provider)
                    provider == "Groq" && it == "llama-3.3-70b-versatile" -> "openai/gpt-oss-120b"
                    else -> it
                }
            }
        )
    }
    if (store.get("model", model) != model) store.put("model", model)
    var endpoint by remember { mutableStateOf(store.get("endpoint", "")) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (store.isAvailable) "SYSTEM ONLINE • READY" else "SECURE STORAGE UNAVAILABLE • API KEY NOT SAVED") }
    var wakeWordEnabled by remember { mutableStateOf(false) }
    val wakeWordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            val serviceIntent = Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent) else context.startService(serviceIntent)
            wakeWordEnabled = true
            status = "HEY JARVIS LISTENING IN BACKGROUND"
        } else {
            wakeWordEnabled = false
            status = "MICROPHONE PERMISSION REQUIRED"
        }
    }
    fun toggleWakeWord() {
        if (wakeWordEnabled) {
            context.startService(Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
            wakeWordEnabled = false
            status = "WAKE WORD STOPPED"
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                status = "ALLOW DISPLAY OVER OTHER APPS, THEN TAP START AGAIN"
                val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                context.startActivity(overlayIntent)
                return
            }
            val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            wakeWordPermission.launch(permissions.toTypedArray())
        }
    }
    var testResult by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf("Home") }

    val historyStore = remember { ChatHistoryStore(context) }
    val messages = remember {
        mutableStateListOf<ChatLine>().apply {
            addAll(historyStore.loadLast(100))
            if (isEmpty()) add(ChatLine("JARVIS", "नमस्ते! मैं JARVIS हूँ। अपनी API key सेट करके मुझसे बात शुरू करें।"))
        }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) message = spoken
    }

    fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS से बात करें")
        }
        try { speech.launch(intent) } catch (_: Exception) { status = "SPEECH INPUT NOT AVAILABLE" }
    }

    fun sendMessage(promptOverride: String? = null) {
        val prompt = (promptOverride ?: message).trim()
        if (prompt.isBlank() || busy) return
        val normalizedPrompt = prompt.lowercase(Locale.ROOT)
        val asksForLens = listOf(
            "lens", "book question", "solve this page", "question from book",
            "photo ka answer", "page ka answer", "is page ke answer", "is page ka answer",
            "is question ka answer", "question solve karo", "homework solve", "worksheet solve",
            "solve this", "solve these", "answer these questions", "answer the following",
            "book page", "exercise answers", "textbook question", "question paper",
            "page solve", "maths question", "english question", "photo of question"
        ).any { normalizedPrompt.contains(it) }
        if (asksForLens) {
            context.startActivity(Intent(context, CameraOcrActivity::class.java))
            val userAction = ChatLine("YOU", prompt)
            val assistantAction = ChatLine("JARVIS", "Lens khul gaya hai. Book page ki clear photo lo; main visible questions ke answers dunga.")
            messages.add(userAction); messages.add(assistantAction)
            historyStore.save(userAction); historyStore.save(assistantAction)
            message = ""; return
        }
        val hasImageWord = Regex("(?i)\\b(image|images|photo|photos|picture|pictures|tasveer)\\b").containsMatchIn(prompt)
        val hasImageAction = Regex("(?i)\\b(show|send|find|search|give|bhejo|dikhao|dikha|chahiye|mujhe|please)\\b").containsMatchIn(prompt)
        val hasImagePhrase = Regex("(?i)\\b(image|photo|picture)\\s+(of|for)\\b|\\b(bike|car|person|place|building|animal)\\s+(image|photo|picture)\\b").containsMatchIn(prompt)
        val asksForImage = hasImageWord && (hasImageAction || hasImagePhrase)
        if (asksForImage) {
            val query = prompt.replace(
                Regex("(?i)\\b(show|send|find|search|give|me|mujhe|please|bhejo|dikhao|dikha|chahiye|image|images|photo|photos|picture|pictures|tasveer|of|for|the|a|an|ki|ka|ke)\\b"),
                " "
            ).replace(Regex("\\s+"), " ").trim().ifBlank { prompt }
            context.startActivity(Intent(context, ImageSearchActivity::class.java).putExtra(ImageSearchActivity.EXTRA_QUERY, query))
            val userAction = ChatLine("YOU", prompt)
            val assistantAction = ChatLine("JARVIS", "Image search khol raha hoon: $query")
            messages.add(userAction); messages.add(assistantAction)
            historyStore.save(userAction); historyStore.save(assistantAction)
            message = ""; return
        }
        val action = try { VoiceFeatureActions.handle(context, prompt) } catch (e: Exception) {
            recordDiagnostic(context, "Voice action failed")
            "Could not complete that action. Check the required app or permission."
        }
        if (action != null) {
            val userAction = ChatLine("YOU", prompt)
            val assistantAction = ChatLine("JARVIS", action)
            messages.add(userAction); messages.add(assistantAction)
            historyStore.save(userAction); historyStore.save(assistantAction)
            message = ""; status = action; speak(action)
            return
        }
        message = ""
        val userLine = ChatLine("YOU", prompt)
        messages.add(userLine)
        historyStore.save(userLine)
        val requestHistory = messages.dropLast(1).takeLast(12).toList()
        busy = true
        status = "JARVIS THINKING..."
        scope.launch {
            val answer = withContext(Dispatchers.IO) {
                val needsLiveInfo = Regex("(?i)\\b(today|now|latest|current|price|fare|ticket|fine|penalty|rule|time limit|metro|bus|train|movie|cinema|weather|news|schedule|timing|near me|patna)\\b").containsMatchIn(prompt) ||
                    listOf("पटना", "मेट्रो", "टिकट", "जुर्माना", "किराया", "समय सीमा").any { prompt.contains(it) }
                val webContext = if (needsLiveInfo && braveKey.isNotBlank()) {
                    runCatching { AiEngine.searchBrave(braveKey, prompt) }.getOrElse { "WEB SEARCH UNAVAILABLE: ${it.message ?: "unknown error"}" }
                } else ""
                val enrichedPrompt = if (needsLiveInfo) {
                    prompt + if (webContext.isNotBlank()) {
                        "\\n\\nLIVE WEB SEARCH RESULTS (use these sources, compare dates and do not invent missing details):\\n" + webContext
                    } else {
                        "\\n\\nNo separate web search results were retrieved for this request. Do not guess current/local prices, fines, rules or schedules. State clearly if you cannot verify them."
                    }
                } else prompt
                AiEngine.chat(provider, if (provider == "Gemini") geminiKey else apiKey, model, endpoint, requestHistory, enrichedPrompt)
            }
            if (answer.startsWith("ERROR:")) recordDiagnostic(context, answer)
            val assistantLine = ChatLine("JARVIS", answer)
            messages.add(assistantLine)
            historyStore.save(assistantLine)
            if (!answer.startsWith("ERROR:")) speak(answer)
            status = if (answer.startsWith("ERROR:")) "CHECK API SETTINGS" else "SYSTEM ONLINE • READY"
            busy = false
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Cyan, secondary = Blue, background = Navy, surface = Panel,
        onPrimary = Navy, onBackground = WhiteBlue, onSurface = WhiteBlue
    )) {
        Surface(Modifier.fillMaxSize(), color = Navy) {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                HeaderBar(onSettings = { activeTab = "Settings" })
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (activeTab) {
                        "Settings" -> SettingsScreen(
                            provider, { provider = it; if (!store.put("provider", it)) status = "SECURE STORAGE ERROR"; model = defaultModel(it); if (!store.put("model", model)) status = "SECURE STORAGE ERROR" },
                            featureProvider, { featureProvider = it; if (!store.put("feature_provider", it)) status = "SECURE STORAGE ERROR" },
                            featureApiKey, { featureApiKey = it; status = if (store.put("feature_api_key", it)) "FEATURE PROVIDER KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            apiKey, { apiKey = it; status = if (store.put("apiKey", it)) "API KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            geminiKey, { geminiKey = it; status = if (store.put("gemini_api_key", it)) "GEMINI KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            braveKey, { braveKey = it; status = if (store.put("brave_image_api_key", it)) "BRAVE SEARCH KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            lensKey, { lensKey = it; status = if (store.put("lens_api_key", it)) "LENS KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            imageGenKey, { imageGenKey = it; status = if (store.put("image_generation_api_key", it)) "IMAGE GENERATION KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            imageEditKey, { imageEditKey = it; status = if (store.put("image_editing_api_key", it)) "IMAGE EDITING KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            videoGenKey, { videoGenKey = it; status = if (store.put("video_generation_api_key", it)) "VIDEO GENERATION KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            videoEditKey, { videoEditKey = it; status = if (store.put("video_editing_api_key", it)) "VIDEO EDITING KEY SAVED SECURELY" else "SECURE STORAGE ERROR • KEY NOT SAVED" },
                            model, { model = it; if (!store.put("model", it)) status = "SECURE STORAGE ERROR" },
                            endpoint, { endpoint = it; if (!store.put("endpoint", it)) status = "SECURE STORAGE ERROR" },
                            testResult = testResult,
                            wakeWordEnabled = wakeWordEnabled,
                            onWakeWordToggle = { toggleWakeWord() },
                            onAccessibilitySettings = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            },
                            onTest = {
                                busy = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { AiEngine.test(provider, if (provider == "Gemini") geminiKey else apiKey, model, endpoint) }
                                    testResult = result
                                    status = result
                                    busy = false
                                }
                            }, busy
                        )
                        "Services" -> ServicesScreen(
                            onYouTube = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))) },
                            onCalendar = {
                                try { context.startActivity(Intent(Intent.ACTION_VIEW).setData(CalendarContract.CONTENT_URI)) }
                                catch (_: Exception) { status = "CALENDAR APP NOT AVAILABLE" }
                            },
                            onSettings = { activeTab = "Settings" }
                        )
                        "Analytics" -> AdvancedDashboardScreen(
                            history = historyStore,
                            onClearHistory = { messages.clear() },
                            speechRate = store.get("speech_rate", "0.92").toFloatOrNull() ?: 0.92f,
                            onSpeechRate = { store.put("speech_rate", it.toString()) }
                        )
                        "Lens" -> JarvisLensScreen(onAsk = { prompt -> activeTab = "Home"; sendMessage(prompt) })
                        "AI Tools" -> AiToolsScreen(onPrompt = { message = it; activeTab = "Home" })
                        else -> HomeScreen(
                            provider = provider, status = status, busy = busy, messages = messages,
                            onYouTube = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))) },
                            onCalendar = {
                                try { context.startActivity(Intent(Intent.ACTION_VIEW).setData(CalendarContract.CONTENT_URI)) }
                                catch (_: Exception) { status = "CALENDAR APP NOT AVAILABLE" }
                            }
                        )
                    }
                }

                if (activeTab != "Settings") {
                    ChatComposer(message, { message = it }, { startListening() }, { sendMessage() }, busy)
                }
                BottomNavigation(activeTab = activeTab, onSelect = { activeTab = it })
                Text(
                    "JARVIS AI • YOUR PERSONAL ASSISTANT",
                    color = Muted.copy(alpha = 0.65f), fontSize = 9.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun HeaderBar(onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painter = painterResource(R.drawable.jarvis_logo), contentDescription = "JARVIS AI", modifier = Modifier.size(48.dp).clip(CircleShape).border(1.dp, Cyan, CircleShape), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("JARVIS AI", color = Cyan, fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Text("PERSONAL AI ASSISTANT", color = Muted, fontSize = 8.sp, letterSpacing = 1.4.sp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSettings) {
                Icon(Icons.Default.Tune, contentDescription = "Settings", tint = Cyan)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(SimpleDateFormat("hh:mm", Locale.getDefault()).format(Date()), color = Cyan, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date()), color = Muted, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun CoreLogo() {
    Box(Modifier.size(42.dp).border(2.dp, Cyan, CircleShape).padding(5.dp).border(1.dp, Blue, CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(18.dp).background(Cyan.copy(alpha = 0.25f), CircleShape).border(1.dp, Cyan, CircleShape))
    }
}

@Composable
private fun HomeScreen(
    provider: String, status: String, busy: Boolean, messages: List<ChatLine>,
    onYouTube: () -> Unit, onCalendar: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("Good Evening, Bikram", color = WhiteBlue, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text("How can I help you today?", color = Muted, fontSize = 13.sp)
        }
        Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(30.dp)).border(1.dp, Line, RoundedCornerShape(30.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(7.dp).background(Green, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(status, color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }

        CorePanel(busy = busy)

        SectionCard(title = "SYSTEM STATUS", icon = Icons.Default.MonitorHeart) {
            StatusRow(Icons.Default.Settings, "Core System", "Optimal")
            StatusRow(Icons.Default.Wifi, "Network", "Connected")
            StatusRow(Icons.Default.Cloud, "AI Services • $provider", if (busy) "Working" else "Online")
            StatusRow(Icons.Default.Security, "Security", "On device")
        }

        SectionCard(title = "PERFORMANCE", icon = Icons.Default.Speed) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("CPU", "—", Modifier.weight(1f))
                MetricTile("MEMORY", "—", Modifier.weight(1f))
                MetricTile("STORAGE", "—", Modifier.weight(1f))
            }
            Text("Live device metrics will be connected in a later update.", color = Muted, fontSize = 10.sp)
        }

        SectionCard(title = "TODAY'S OVERVIEW", icon = Icons.Default.CalendarMonth) {
            Text(SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(Date()), color = WhiteBlue, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("Open your phone calendar to view today's events.", color = Muted, fontSize = 12.sp)
            OutlinedButton(onClick = onCalendar, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Event, contentDescription = null, tint = Cyan)
                Spacer(Modifier.width(8.dp))
                Text("OPEN CALENDAR")
            }
        }

        SectionCard(title = "AI INSIGHTS", icon = Icons.Default.Lightbulb) {
            Text("Ask JARVIS to summarize your day, help with tasks, or write code.", color = WhiteBlue, fontSize = 13.sp)
            Text("AI Provider: $provider", color = Cyan, fontSize = 11.sp)
        }

        SectionCard(title = "RECENT CONVERSATION", icon = Icons.Default.Forum) {
            messages.takeLast(3).forEach { line ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(line.who, color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(line.text, color = WhiteBlue, fontSize = 12.sp)
                }
                Divider(color = Line)
            }
        }

        Text("QUICK ACTIONS", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickAction("YouTube", Icons.Default.PlayCircle, onYouTube, Modifier.weight(1f))
            QuickAction("Calendar", Icons.Default.CalendarMonth, onCalendar, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CorePanel(busy: Boolean) {
    val transition = rememberInfiniteTransition(label = "core")
    val pulse by transition.animateFloat(
        initialValue = 0.94f, targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "pulse"
    )
    Column(
        Modifier.fillMaxWidth().background(
            androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF061B2A), Navy)),
            RoundedCornerShape(22.dp)
        ).border(1.dp, Line, RoundedCornerShape(22.dp)).padding(vertical = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("•  SYSTEM ONLINE  •", color = Green, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(184.dp).scale(pulse).border(1.dp, Cyan.copy(alpha = 0.45f), CircleShape))
            Box(Modifier.size(156.dp).border(1.dp, Blue, CircleShape).padding(9.dp).border(2.dp, Cyan, CircleShape).padding(12.dp).border(1.dp, Blue, CircleShape))
            Image(painter = painterResource(R.drawable.jarvis_logo), contentDescription = "JARVIS AI Core", modifier = Modifier.size(126.dp).clip(CircleShape).border(2.dp, Cyan, CircleShape), contentScale = ContentScale.Crop)
        }
        Text(if (busy) "Thinking..." else "JARVIS READY", color = WhiteBlue, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(if (busy) "PROCESSING YOUR REQUEST" else "LISTENING • READY WHEN YOU ARE", color = Cyan, fontSize = 9.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Cyan, modifier = Modifier.size(25.dp))
            Icon(Icons.Default.Mic, contentDescription = "Voice", tint = Cyan, modifier = Modifier.size(32.dp))
            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Cyan, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Cyan, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, color = WhiteBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            Spacer(Modifier.weight(1f))
            Text("•••", color = Muted, fontSize = 13.sp)
        }
        Divider(color = Line)
        content()
    }
}

@Composable
private fun StatusRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Cyan, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, color = WhiteBlue, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = Green, fontSize = 11.sp)
        Spacer(Modifier.width(5.dp))
        Box(Modifier.size(6.dp).background(Green, CircleShape))
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Navy, RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Muted, fontSize = 9.sp)
        Text(value, color = Cyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(58.dp), shape = RoundedCornerShape(13.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = Cyan, modifier = Modifier.size(19.dp))
            Text(label, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ServicesScreen(onYouTube: () -> Unit, onCalendar: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SERVICES", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Quick access to useful actions on your phone.", color = Muted, fontSize = 12.sp)
        SectionCard("APPS & SHORTCUTS", Icons.Default.Apps) {
            QuickAction("Open YouTube", Icons.Default.PlayCircle, onYouTube, Modifier.fillMaxWidth())
            QuickAction("Open Calendar", Icons.Default.CalendarMonth, onCalendar, Modifier.fillMaxWidth())
            QuickAction("AI Settings", Icons.Default.Settings, onSettings, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AnalyticsScreen() {
    val runtime = Runtime.getRuntime()
    val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
    val maxMb = runtime.maxMemory() / (1024 * 1024)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ANALYTICS", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        SectionCard("APP MEMORY", Icons.Default.Memory) {
            Text("$usedMb MB used by JARVIS app", color = WhiteBlue, fontSize = 16.sp)
            Text("Maximum app heap: $maxMb MB", color = Muted, fontSize = 12.sp)
            Text("These figures describe this app's memory use, not total phone RAM.", color = Muted, fontSize = 10.sp)
        }
        SectionCard("SYSTEM CHECK", Icons.Default.MonitorHeart) {
            StatusRow(Icons.Default.CheckCircle, "JARVIS interface", "Running")
            StatusRow(Icons.Default.Security, "Local API key storage", "Enabled")
        }
    }
}

@Composable
private fun AiToolsScreen(onPrompt: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AI TOOLS", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Choose a prompt to send to JARVIS.", color = Muted, fontSize = 12.sp)
        QuickAction("Write code", Icons.Default.Code, { onPrompt("Help me write and explain code.") }, Modifier.fillMaxWidth())
        QuickAction("Explain a topic", Icons.Default.Lightbulb, { onPrompt("Explain a topic in simple Hindi and English.") }, Modifier.fillMaxWidth())
        QuickAction("Make a plan", Icons.Default.EventNote, { onPrompt("Help me make a practical plan for today.") }, Modifier.fillMaxWidth())
        QuickAction("Translate", Icons.Default.Translate, { onPrompt("Translate my next message into Hindi and English.") }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun SettingsScreen(
    provider: String, setProvider: (String) -> Unit,
    featureProvider: String, setFeatureProvider: (String) -> Unit,
    featureApiKey: String, setFeatureApiKey: (String) -> Unit,
    apiKey: String, setApiKey: (String) -> Unit,
    geminiKey: String, setGeminiKey: (String) -> Unit,
    braveKey: String, setBraveKey: (String) -> Unit,
    lensKey: String, setLensKey: (String) -> Unit,
    imageGenKey: String, setImageGenKey: (String) -> Unit,
    imageEditKey: String, setImageEditKey: (String) -> Unit,
    videoGenKey: String, setVideoGenKey: (String) -> Unit,
    videoEditKey: String, setVideoEditKey: (String) -> Unit,
    model: String, setModel: (String) -> Unit,
    endpoint: String, setEndpoint: (String) -> Unit,
    testResult: String, wakeWordEnabled: Boolean, onWakeWordToggle: () -> Unit,
    onAccessibilitySettings: () -> Unit,
    onTest: () -> Unit, busy: Boolean
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AI CONFIGURATION", color = Cyan, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        SettingsPanel(provider, setProvider, featureProvider, setFeatureProvider, featureApiKey, setFeatureApiKey, apiKey, setApiKey, geminiKey, setGeminiKey, braveKey, setBraveKey,
            lensKey, setLensKey, imageGenKey, setImageGenKey, imageEditKey, setImageEditKey,
            videoGenKey, setVideoGenKey, videoEditKey, setVideoEditKey,
            model, setModel, endpoint, setEndpoint, testResult, onTest, busy)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("HEY JARVIS • HOME SCREEN MODE", color = Cyan, fontWeight = FontWeight.Bold)
            Text("Say Hey Jarvis from your Home Screen. A floating assistant panel will listen and speak the AI reply.", color = WhiteBlue, fontSize = 12.sp)
            Button(onClick = onWakeWordToggle, modifier = Modifier.fillMaxWidth()) {
                Text(if (wakeWordEnabled) "STOP BACKGROUND LISTENING" else "ENABLE HEY JARVIS")
            }
            Text("Requires microphone and Display over other apps permission. Android shows a listening notification.", color = Muted, fontSize = 10.sp)
            OutlinedButton(onClick = onAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Accessibility, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("ENABLE JARVIS ACCESSIBILITY")
            }
            Text("Enable JARVIS AI in Android Accessibility settings to allow voice-requested Back, Home, scroll and visible-button tap actions.", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun SettingsPanel(
    provider: String, setProvider: (String) -> Unit,
    featureProvider: String, setFeatureProvider: (String) -> Unit,
    featureApiKey: String, setFeatureApiKey: (String) -> Unit,
    apiKey: String, setApiKey: (String) -> Unit,
    geminiKey: String, setGeminiKey: (String) -> Unit,
    braveKey: String, setBraveKey: (String) -> Unit,
    lensKey: String, setLensKey: (String) -> Unit,
    imageGenKey: String, setImageGenKey: (String) -> Unit,
    imageEditKey: String, setImageEditKey: (String) -> Unit,
    videoGenKey: String, setVideoGenKey: (String) -> Unit,
    videoEditKey: String, setVideoEditKey: (String) -> Unit,
    model: String, setModel: (String) -> Unit,
    endpoint: String, setEndpoint: (String) -> Unit,
    testResult: String, onTest: () -> Unit, busy: Boolean
) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AI PROVIDER SETTINGS", color = Cyan, fontWeight = FontWeight.Bold)
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("Provider: $provider") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf("Gemini", "Groq", "OpenRouter").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { setProvider(option); setModel(defaultModel(option)); expanded = false })
                }
            }
        }
        if (provider == "Gemini") {
            OutlinedTextField(value = geminiKey, onValueChange = setGeminiKey, modifier = Modifier.fillMaxWidth(), label = { Text("Gemini API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            Text("Gemini key is stored separately and used when Gemini is selected.", color = Muted, fontSize = 10.sp)
        } else {
            OutlinedTextField(value = apiKey, onValueChange = setApiKey, modifier = Modifier.fillMaxWidth(), label = { Text("$provider API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        }
        Text("FEATURE-SPECIFIC API KEYS", color = Cyan, fontWeight = FontWeight.Bold)
        var featureProviderExpanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { featureProviderExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Feature Provider: $featureProvider")
            }
            DropdownMenu(expanded = featureProviderExpanded, onDismissRequest = { featureProviderExpanded = false }) {
                listOf("Gemini", "Groq", "OpenRouter").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { setFeatureProvider(option); featureProviderExpanded = false })
                }
            }
        }
        OutlinedTextField(value = featureApiKey, onValueChange = setFeatureApiKey, modifier = Modifier.fillMaxWidth(), label = { Text("$featureProvider Feature API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        Text("Main AI Provider and Feature Provider are independent. Example: Main AI = Groq, Feature Provider = Gemini. The six feature sections below use this feature key. Each feature still requires its provider integration and model support.", color = Muted, fontSize = 10.sp)
        val featureKeyStatus = if (featureApiKey.isBlank()) "Add the $featureProvider key above" else "$featureProvider key saved on this device"
        OutlinedTextField(value = featureKeyStatus, onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Lens / Photo Understanding • $featureProvider") }, readOnly = true, singleLine = true)
        OutlinedTextField(value = featureKeyStatus, onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Image Generation • $featureProvider") }, readOnly = true, singleLine = true)
        OutlinedTextField(value = featureKeyStatus, onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Image Editing • $featureProvider") }, readOnly = true, singleLine = true)
        OutlinedTextField(value = featureKeyStatus, onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Video Generation • $featureProvider") }, readOnly = true, singleLine = true)
        OutlinedTextField(value = featureKeyStatus, onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Video Editing • $featureProvider") }, readOnly = true, singleLine = true)
        OutlinedTextField(value = featureKeyStatus, onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Web + Image Search • $featureProvider") }, readOnly = true, singleLine = true)

        var modelMenuExpanded by remember { mutableStateOf(false) }
        Text("AVAILABLE MODEL PRESETS", color = Cyan, fontWeight = FontWeight.Bold)
        Box {
            OutlinedButton(onClick = { modelMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Choose $provider model • $model")
            }
            DropdownMenu(expanded = modelMenuExpanded, onDismissRequest = { modelMenuExpanded = false }) {
                modelPresets(provider).forEach { preset ->
                    DropdownMenuItem(
                        text = { Column { Text(preset.first); Text(preset.second, color = Muted, fontSize = 10.sp) } },
                        onClick = { setModel(preset.first); modelMenuExpanded = false }
                    )
                }
            }
        }
        OutlinedTextField(value = model, onValueChange = setModel, modifier = Modifier.fillMaxWidth(), label = { Text("Model ID (editable)") }, singleLine = true)
        Text("Choose a preset or enter an exact model ID supported by your provider. Availability, billing and API access depend on your account.", color = Muted, fontSize = 10.sp)
        OutlinedTextField(value = endpoint, onValueChange = setEndpoint, modifier = Modifier.fillMaxWidth(), label = { Text("Custom API URL (optional)") }, singleLine = true)
        Button(onClick = onTest, enabled = !busy && (if (provider == "Gemini") geminiKey.isNotBlank() else apiKey.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Testing..." else "TEST API CONNECTION")
        }
        if (testResult.isNotBlank()) {
            Text(testResult, color = if (testResult.startsWith("CONNECTION SUCCESS")) Green else Color(0xFFFF6B7A), fontSize = 12.sp)
        }
        Text("API key आपके डिवाइस पर सेव रहती है।", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun ChatComposer(message: String, onMessage: (String) -> Unit, onMic: () -> Unit, onSend: () -> Unit, busy: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 5.dp).background(Panel, RoundedCornerShape(28.dp)).border(1.dp, Cyan.copy(alpha = 0.65f), RoundedCornerShape(28.dp)).padding(start = 13.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Circle, contentDescription = null, tint = Cyan, modifier = Modifier.size(12.dp))
        OutlinedTextField(
            value = message, onValueChange = onMessage, modifier = Modifier.weight(1f),
            placeholder = { Text("Ask anything...", color = Muted, fontSize = 13.sp) },
            singleLine = true, shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                focusedTextColor = WhiteBlue, unfocusedTextColor = WhiteBlue,
                cursorColor = Cyan
            )
        )
        IconButton(onClick = onSend, enabled = !busy && message.isNotBlank()) {
            Icon(Icons.Default.Send, contentDescription = "Send", tint = Cyan)
        }
        IconButton(onClick = onMic) {
            Icon(Icons.Default.Mic, contentDescription = "Voice input", tint = Cyan)
        }
    }
}

@Composable
private fun BottomNavigation(activeTab: String, onSelect: (String) -> Unit) {
    val items = listOf(
        Triple("Home", Icons.Default.Home, "Home"),
        Triple("Services", Icons.Default.Apps, "Services"),
        Triple("Analytics", Icons.Default.ShowChart, "Analytics"),
        Triple("Lens", Icons.Default.CameraAlt, "Lens"),
        Triple("AI Tools", Icons.Default.Psychology, "AI Tools"),
        Triple("Settings", Icons.Default.Settings, "Settings")
    )
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = activeTab == item.first
            Column(
                Modifier.weight(1f).clickable { onSelect(item.first) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(item.second, contentDescription = item.third, tint = if (selected) Cyan else Muted, modifier = Modifier.size(20.dp))
                Text(item.first, color = if (selected) Cyan else Muted, fontSize = 8.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

private fun defaultModel(provider: String): String = when (provider) {
    "Gemini" -> "gemini-3.8-flash"
    "OpenAI" -> "gpt-5.5"
    "Claude" -> "claude-sonnet-5"
    "Groq" -> "openai/gpt-oss-120b"
    "OpenRouter" -> "google/gemini-2.5-flash"
    "DeepSeek" -> "deepseek-chat"
    else -> "your-model-name"
}

private fun modelPresets(provider: String): List<Pair<String, String>> = when (provider) {
    "Gemini" -> listOf(
        "gemini-3.8-flash" to "General chat, reasoning and multimodal understanding",
        "gemini-3.7-flash" to "Fast multimodal chat",
        "gemini-3.6-flash" to "Stable Flash model",
        "gemini-3.5-flash" to "General-purpose chat",
        "gemini-3.5-flash-lite" to "Lower-cost, high-volume tasks",
        "gemini-3.1-pro-preview" to "Advanced reasoning and coding • preview",
        "gemini-3.1-flash-lite" to "Fast, cost-efficient tasks",
        "gemini-3.1-flash-image" to "Image generation and editing model",
        "gemini-3.1-flash-lite-image" to "Lightweight image generation model",
        "gemini-3-pro-image" to "High-quality image generation and editing",
        "gemini-2.5-flash-image" to "Image generation model",
        "gemini-omni-1.1-flash" to "Video generation and editing • paid tier"
    )
    "OpenAI" -> listOf(
        "gpt-6.2-astra" to "Advanced reasoning and coding",
        "gpt-6.2-sol" to "General work and coding",
        "gpt-6.1-terra" to "Visual reasoning and writing",
        "gpt-6-luna" to "Fast general workloads",
        "gpt-5.6-sol" to "Previous-generation general model",
        "gpt-5.5" to "General chat and coding",
        "gpt-5.4-mini" to "Fast, lower-cost tasks",
        "gpt-5.2" to "General-purpose model",
        "gpt-4o-mini" to "Legacy-compatible lightweight model",
        "gpt-image-2.6-sunburst" to "Image generation and precision editing",
        "gpt-image-2.6-flare" to "Fast image generation and editing",
        "gpt-image-2.5-sunburst" to "Image generation and precision editing",
        "gpt-image-2.5-flare" to "Fast image generation and editing"
    )
    "Claude" -> listOf(
        "claude-fable-5" to "Advanced reasoning",
        "claude-opus-5" to "Advanced reasoning and coding",
        "claude-sonnet-5" to "Balanced speed and intelligence",
        "claude-opus-4-8" to "Advanced reasoning",
        "claude-opus-4-7" to "Advanced coding and reasoning",
        "claude-sonnet-4-6" to "Balanced general-purpose model",
        "claude-haiku-4-5-20251001" to "Fast, lower-latency tasks"
    )
    "Groq" -> listOf(
        "openai/gpt-oss-120b" to "Reasoning and coding",
        "openai/gpt-oss-20b" to "Fast, efficient model",
        "llama-3.3-70b-versatile" to "General-purpose Llama",
        "llama-3.1-8b-instant" to "Very fast lightweight model",
        "qwen/qwen3.8-27b" to "Vision-capable model for Lens"
    )
    "OpenRouter" -> listOf(
        "google/gemini-3.8-flash" to "Gemini fast model",
        "openai/gpt-5.5" to "OpenAI general-purpose",
        "anthropic/claude-sonnet-5" to "Claude balanced model",
        "deepseek/deepseek-flash" to "DeepSeek fast model"
    )
    "DeepSeek" -> listOf(
        "deepseek-flash" to "Fast model with vision and reasoning",
        "deepseek-v4-pro" to "Advanced reasoning and coding"
    )
    else -> listOf("your-model-name" to "Enter the model ID supported by your custom API")
}class ChatLine(val who: String, val text: String)
