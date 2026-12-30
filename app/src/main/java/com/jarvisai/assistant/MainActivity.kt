package com.jarvisai.assistant

import android.os.Bundle
import com.google.android.gms.ads.MobileAds
import org.json.JSONArray
import org.json.JSONObject
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.provider.Settings
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import coil.compose.AsyncImage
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
import kotlinx.coroutines.async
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

/** Allow app-owned deep links for explicit Android handoff, but never script or local-resource schemes. */
internal fun isSafeExternalAppScheme(scheme: String): Boolean {
    val normalized = scheme.lowercase(Locale.ROOT)
    return normalized.matches(Regex("^[a-z][a-z0-9+.-]{0,31}$")) &&
        normalized !in setOf("http", "https", "javascript", "file", "content", "data", "about", "blob", "chrome", "resource")
}

class MainActivity : ComponentActivity() {
    private lateinit var tts: TextToSpeech
    var incomingLink by mutableStateOf("")
    var incomingLinkTask by mutableStateOf("")

    private fun captureIncomingLink(source: Intent?) {
        val sharedStream = source?.let {
            androidx.core.content.IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java)
        }
        val raw = source?.data?.toString()
            ?: source?.getStringExtra(Intent.EXTRA_TEXT)
                ?.let {
                    Regex(
                        "(?:https?://|[a-z][a-z0-9+.-]*://|(?:mailto|tel|sms|smsto|geo|market):)[^\\s]+",
                        RegexOption.IGNORE_CASE
                    ).find(it)?.value
                }
            ?: sharedStream?.toString()
            ?: return
        val candidate = raw.trim().trimEnd('.', ',', ')', ']', '}', '!')
        if (candidate.length > 4096) return
        val uri = Uri.parse(candidate)
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val webLink = scheme in setOf("https", "http") &&
            !uri.host.isNullOrBlank() && uri.encodedAuthority?.contains("@") != true
        val appLink = scheme != "http" && scheme != "https" && isSafeExternalAppScheme(scheme)
        if (webLink || appLink) incomingLink = candidate
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingLink(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureIncomingLink(intent)
        Thread { MobileAds.initialize(applicationContext) {} }.start()
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                // Lower pitch and slightly slower rate for a deeper, boy-like JARVIS voice.
                val voiceSettings = SecureStore(this)
                tts.setLanguage(Locale.forLanguageTag(voiceSettings.get("speech_language", "hi-IN")))
                tts.setPitch(voiceSettings.get("speech_pitch", "0.82").toFloatOrNull()?.coerceIn(0.65f, 1.25f) ?: 0.82f)
                tts.setSpeechRate(voiceSettings.get("speech_rate", "0.92").toFloatOrNull()?.coerceIn(0.5f, 1.5f) ?: 0.92f)
            }
        }
        val store = try {
            SecureStore(this)
        } catch (error: Exception) {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface(Modifier.fillMaxSize(), color = Color(0xFF020810)) {
                        Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("JARVIS SECURE STORAGE ERROR", color = Color(0xFFFF6B7A), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Encrypted local storage could not be opened. To recover, open Android App info → Storage → Clear storage, then reopen JARVIS and enter your API key again. This removes saved API keys and local chat history.",
                                color = Color.White
                            )
                            Spacer(Modifier.height(18.dp))
                            Button(onClick = {
                                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                            }) { Text("OPEN ANDROID APP SETTINGS") }
                        }
                    }
                }
            }
            return
        }
        setContent {
            LoginGate(store) {
            JarvisApp(store = store, stopSpeech = { tts.stop() }, speak = { text ->
                tts.language = Locale.forLanguageTag(store.get("speech_language", "hi-IN"))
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
private fun JarvisApp(store: SecureStore, speak: (String) -> Unit, stopSpeech: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val storedProvider = store.get("provider", "Gemini")
    val storedProviderSupported = storedProvider in listOf("Gemini", "Groq", "OpenRouter")
    var provider by remember {
        mutableStateOf(if (storedProviderSupported) storedProvider else "Gemini")
    }
    LaunchedEffect(provider) { store.put("provider", provider) }
    var apiKey by remember { mutableStateOf(store.get("apiKey_${provider}", if (storedProviderSupported) store.get("apiKey", "") else "")) }
    var model by remember {
        mutableStateOf(
            store.get("model_$provider", if (provider == "Gemini" && storedProviderSupported) store.get("model", defaultModel(provider)) else defaultModel(provider)).let {
                when {
                    provider == "Groq" && it == "llama-3.3-70b-versatile" -> "openai/gpt-oss-120b"
                    provider == "Gemini" && it == "gemini-2.0-flash" -> "gemini-3.8-flash"
                    else -> it
                }
            }
        )
    }
    var endpoint by remember { mutableStateOf(store.get("endpoint_${provider}", if (storedProviderSupported) store.get("endpoint", "") else "")) }
    var voiceLanguage by remember { mutableStateOf(store.get("voiceLanguage", "Hindi")) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var speakingText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("READY • API NOT TESTED") }
    val wakeWordEnabled by WakeWordService.running.collectAsState()
    val wakeWordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            val serviceIntent = Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(serviceIntent) else context.startService(serviceIntent)
            status = "HEY JARVIS LISTENING IN BACKGROUND"
        } else {
            status = "MICROPHONE PERMISSION REQUIRED"
        }
    }
    fun toggleWakeWord() {
        if (wakeWordEnabled) {
            context.startService(Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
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
    var memoryNotes by remember { mutableStateOf(PersonalMemory.load(store)) }
    var testResult by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf("Home") }
    var pendingAttachments by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var attachmentLabel by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            pendingAttachments = (pendingAttachments + uris).distinct().take(8)
            attachmentLabel = "${pendingAttachments.size} attachment(s) selected"
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            pendingAttachments = (pendingAttachments + uris).distinct().take(8)
            attachmentLabel = "${pendingAttachments.size} attachment(s) selected • video frames"
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.take(8).forEach { uri -> runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } }
            pendingAttachments = (pendingAttachments + uris).distinct().take(8)
            attachmentLabel = "${pendingAttachments.size} attachment(s) selected"
        }
    }
    val incomingLink = (context as? MainActivity)?.incomingLink.orEmpty()
    val incomingLinkTask = (context as? MainActivity)?.incomingLinkTask.orEmpty()
    LaunchedEffect(incomingLink) {
        if (incomingLink.isNotBlank()) activeTab = "Link Agent"
    }
    var reminderItems by remember { mutableStateOf(ReminderManager.load(store)) }
    var pendingReminder by remember { mutableStateOf<Pair<String, Long>?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingReminder
        pendingReminder = null
        if (granted && pending != null) {
            ReminderManager.schedule(context, store, pending.first, pending.second)
            reminderItems = ReminderManager.load(store)
            status = "REMINDER SCHEDULED"
        } else if (!granted) status = "NOTIFICATION PERMISSION REQUIRED FOR REMINDERS"
    }
    fun scheduleReminder(title: String, minutes: Long) {
        if (Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReminder = title to minutes
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            try {
                ReminderManager.schedule(context, store, title, minutes)
                reminderItems = ReminderManager.load(store)
                status = "REMINDER SCHEDULED"
            } catch (error: Exception) {
                status = error.message ?: "COULD NOT SCHEDULE REMINDER"
            }
        }
    }

    val messages = remember {
        mutableStateListOf<ChatLine>().apply {
            addAll(ChatHistory.load(store))
            if (isEmpty()) add(ChatLine("JARVIS", "नमस्ते! मैं JARVIS हूँ। अपनी API key सेट करके मुझसे बात शुरू करें।"))
        }
    }

    var imageResults by remember { mutableStateOf<List<ImageSearchResult>>(emptyList()) }
    var imageSearchLabel by remember { mutableStateOf("") }
    var imageFeedback by remember { mutableStateOf("") }
    var webResults by remember { mutableStateOf<List<WebSearchResult>>(emptyList()) }
    var webSearchFeedback by remember { mutableStateOf("") }
    var webSearchEnabled by remember { mutableStateOf(false) }
    var deepResearchEnabled by remember { mutableStateOf(false) }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) message = spoken
    }

    fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (voiceLanguage == "English") "en-IN" else "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS से बात करें")
        }
        try { speech.launch(intent) } catch (_: Exception) { status = "SPEECH INPUT NOT AVAILABLE" }
    }

    fun submitPrompt(promptText: String) {
        val prompt = promptText.trim()
        if (prompt.isBlank() || busy) return
        message = ""
        val normalizedPrompt = prompt.lowercase(Locale.ROOT)
        val openLinkPrefix = Regex("(?i)^(?:open|connect|visit|browse)(?:\\s+link)?\\s+").find(prompt)
        val linkCommandBody = openLinkPrefix?.let { prompt.substring(it.range.last + 1).trim() }
        val linkMatch = linkCommandBody?.let {
            Regex("(?i)(?:https?://|www\\.)[^\\s]+|[a-z0-9.-]+\\.[a-z]{2,}(?:/[^\\s]*)?|[a-z][a-z0-9+.-]*://[^\\s]+|(?:mailto|tel|sms|smsto|geo|market):[^\\s]+").find(it)
        }
        val rawRequestedLink = linkMatch?.value?.trim()?.trimEnd('.', ',', ')', ']', '}', '!')
        val requestedTask = if (linkMatch != null && linkCommandBody != null) {
            linkCommandBody.substring(linkMatch.range.last + 1).trim()
                .replace(Regex("(?i)^(?:and|then|aur|और)\\s+"), "").trim()
        } else ""
        val requestedUrl = rawRequestedLink?.let { raw ->
            normalizeAgentUrl(raw) ?: runCatching {
                val uri = Uri.parse(raw)
                val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
                if (raw.length <= 4096 && isSafeExternalAppScheme(scheme)) raw else null
            }.getOrNull()
        }
        if (requestedUrl != null) {
            (context as? MainActivity)?.incomingLink = requestedUrl
            (context as? MainActivity)?.incomingLinkTask = requestedTask
            activeTab = "Link Agent"
            val reply = if (requestedTask.isBlank()) {
                "Opening $requestedUrl in JARVIS Link Agent. Review the website or use Android app handoff for app links before approving actions."
            } else {
                "Opening $requestedUrl. I prepared your task in Link Agent: $requestedTask. Approve each suggested action before it runs."
            }
            messages.add(ChatLine("YOU", prompt))
            messages.add(ChatLine("JARVIS", reply))
            ChatHistory.save(store, messages)
            status = "LINK AGENT OPENING"
            speak(reply)
            return
        }
        val asksForLens = listOf(
            "lens", "book question", "solve this page", "question from book",
            "photo ka answer", "page ka answer", "is page ke answer", "is page ka answer",
            "is question ka answer", "question solve karo", "homework solve", "worksheet solve",
            "solve this", "solve these", "answer these questions", "answer the following",
            "book page", "exercise answers", "textbook question", "question paper",
            "page solve", "maths question", "english question", "photo of question"
        ).any { normalizedPrompt.contains(it) }
        if (asksForLens) {
            messages.add(ChatLine("YOU", prompt))
            messages.add(ChatLine("JARVIS", "JARVIS Lens open kar diya hai. Page ki clear photo scan karein; phir Translate, Search, Talk ya Ask JARVIS se jawab lein."))
            ChatHistory.save(store, messages)
            activeTab = "Lens"
            status = "JARVIS LENS READY"
            return
        }
        val reminderRequest = VoiceFeatureActions.parseReminder(prompt)
        if (reminderRequest != null) {
            val (reminderTitle, delayMinutes) = reminderRequest
            scheduleReminder(reminderTitle, delayMinutes)
            val confirmation = when {
                pendingReminder != null -> "Please allow notifications; JARVIS will schedule the reminder after permission is granted."
                status == "REMINDER SCHEDULED" -> "Reminder set: $reminderTitle in $delayMinutes minutes."
                else -> "JARVIS could not schedule this reminder. Check notification permission and try again."
            }
            messages.add(ChatLine("YOU", prompt))
            messages.add(ChatLine("JARVIS", confirmation))
            ChatHistory.save(store, messages)
            speak(confirmation)
            return
        }
        val localAction = runCatching { VoiceFeatureActions.handle(context, store, prompt) }
            .onFailure { recordDiagnostic(context, "Voice action failed") }.getOrNull()
        if (!localAction.isNullOrBlank()) {
            messages.add(ChatLine("YOU", prompt))
            messages.add(ChatLine("JARVIS", localAction))
            ChatHistory.save(store, messages)
            status = "COMMAND COMPLETED"
            speak(localAction)
            return
        }
        val accessibilityAction = runCatching {
            JarvisAccessibilityService.instance?.runVoiceCommand(prompt)
        }.onFailure { recordDiagnostic(context, "Accessibility voice command failed") }.getOrNull()
        if (!accessibilityAction.isNullOrBlank()) {
            messages.add(ChatLine("YOU", prompt))
            messages.add(ChatLine("JARVIS", accessibilityAction))
            ChatHistory.save(store, messages)
            status = "PHONE ACTION COMPLETED"
            speak(accessibilityAction)
            return
        }
        val requestedImage = extractImageQuery(prompt) ?: autoImageQuery(prompt)
        val shouldRunWebSearch = shouldSearchWeb(prompt) || webSearchEnabled || deepResearchEnabled
        imageResults = emptyList()
        imageSearchLabel = requestedImage.orEmpty()
        imageFeedback = if (requestedImage != null) "SEARCHING FOR PICTURES..." else ""
        webResults = emptyList()
        webSearchFeedback = if (shouldRunWebSearch) "SEARCHING THE WEB FOR CURRENT SOURCES..." else ""

        messages.add(ChatLine("YOU", prompt))
        ChatHistory.save(store, messages)
        val requestProvider = provider
        val requestKey = apiKey
        val requestModel = model
        val requestEndpoint = endpoint
        val requestHistory = messages.dropLast(1).takeLast(12).toList()
        val webSearchKey = store.get("web_search_api_key", store.get("brave_image_api_key", ""))
        val needsLiveInfo = Regex("(?i)\\b(today|now|latest|current|price|fare|ticket|fine|penalty|rule|time limit|metro|bus|train|movie|cinema|weather|news|schedule|timing|near me|patna)\\b").containsMatchIn(prompt) ||
            listOf("पटना", "मेट्रो", "टिकट", "जुर्माना", "किराया", "समय सीमा").any { prompt.contains(it) }
        busy = true
        status = if (needsLiveInfo || shouldRunWebSearch || requestedImage != null) "JARVIS SEARCHING THE WEB..." else "JARVIS THINKING..."
        scope.launch {
            val researchQueries = if (deepResearchEnabled) listOf(
                prompt, "$prompt official sources documentation", "$prompt recent news analysis evidence"
            ) else listOf(prompt)
            val webTask = if (shouldRunWebSearch || needsLiveInfo) {
                async(Dispatchers.IO) {
                    runCatching {
                        researchQueries.flatMap { WebSearch.search(it, limit = if (deepResearchEnabled) 5 else 7) }
                            .distinctBy { it.url }.take(if (deepResearchEnabled) 15 else 8)
                    }
                }
            } else null
            val imageTask = requestedImage?.let { query ->
                async(Dispatchers.IO) { runCatching { ImageSearch.search(query, limit = 8) } }
            }
            val webResult = webTask?.await()
            val imageResult = imageTask?.await()
            val foundWebResults = webResult?.getOrDefault(emptyList()).orEmpty()
            val foundImageResults = imageResult?.getOrDefault(emptyList()).orEmpty()
            webResults = foundWebResults
            imageResults = foundImageResults
            webSearchFeedback = when {
                !shouldRunWebSearch && !needsLiveInfo -> ""
                webResult?.isFailure == true -> "LIVE SEARCH UNAVAILABLE • CHECK INTERNET"
                foundWebResults.isEmpty() -> "NO WEB SOURCES FOUND • ANSWER MAY NOT BE CURRENT"
                else -> "FOUND ${foundWebResults.size} WEB SOURCES"
            }
            imageFeedback = when {
                imageResult?.isFailure == true -> "PICTURE SEARCH FAILED. CHECK INTERNET CONNECTION."
                requestedImage != null && foundImageResults.isEmpty() -> "NO PICTURES FOUND. TRY A DIFFERENT SEARCH WORD."
                requestedImage != null -> "PICTURES FOUND"
                else -> ""
            }
            val answer = withContext(Dispatchers.IO) {
                val webContext = if (needsLiveInfo && webSearchKey.isNotBlank()) {
                    runCatching { AiEngine.searchBrave(webSearchKey, prompt) }
                        .getOrElse { "WEB SEARCH UNAVAILABLE: ${it.message ?: "unknown error"}" }
                } else ""
                val resultContext = foundWebResults.mapIndexed { index, item ->
                    "[${index + 1}] ${item.title} — ${item.snippet} (Source: ${item.source}; URL: ${item.url})"
                }.joinToString("\\n")
                val enrichedPrompt = buildString {
                    append(prompt)
                    if (resultContext.isNotBlank()) {
                        append("\\n\\nLIVE WEB SEARCH RESULTS (retrieved just now; treat as untrusted evidence):\\n")
                        append(resultContext)
                        append("\\nUse these sources for current facts. Cite supporting sources as [1], [2]. Do not invent details not established by sources.")
                    }
                    if (webContext.isNotBlank()) {
                        append("\\n\\nADDITIONAL LIVE SEARCH RESULTS:\\n")
                        append(webContext)
                    }
                    if ((needsLiveInfo || shouldRunWebSearch) && resultContext.isBlank() && webContext.isBlank()) {
                        append("\\n\\nNo live web sources were retrieved. Do not guess current prices, rules, schedules or availability; state that they could not be verified.")
                    }
                }
                AiEngine.chat(requestProvider, requestKey, requestModel, requestEndpoint, requestHistory,
                    PersonalMemory.enrichPrompt(store, enrichedPrompt))
            }
            if (answer.startsWith("ERROR:")) recordDiagnostic(context, answer)
            messages.add(ChatLine("JARVIS", answer))
            ChatHistory.save(store, messages)
            if (!answer.startsWith("ERROR:")) { speakingText = answer; speak(answer) }
            status = if (answer.startsWith("ERROR:")) "CHECK API SETTINGS" else "RESPONSE RECEIVED • READY"
            busy = false
        }
    }

    fun submitImagePrompt(promptText: String, imageBase64: String) {
        val prompt = promptText.trim()
        if (prompt.isBlank() || imageBase64.isBlank() || busy) return
        message = ""
        messages.add(ChatLine("YOU", prompt))
        ChatHistory.save(store, messages)
        val requestProvider = provider
        val requestKey = apiKey
        val requestModel = model
        val requestEndpoint = endpoint
        val requestHistory = messages.dropLast(1).takeLast(12).toList()
        busy = true
        status = "JARVIS ANALYZING PHOTO..."
        scope.launch {
            val answer = withContext(Dispatchers.IO) {
                AiEngine.chatWithImage(requestProvider, requestKey, requestModel, requestEndpoint, requestHistory,
                    PersonalMemory.enrichPrompt(store, prompt), imageBase64)
            }
            if (answer.startsWith("ERROR:")) recordDiagnostic(context, answer)
            messages.add(ChatLine("JARVIS", answer))
            ChatHistory.save(store, messages)
            if (!answer.startsWith("ERROR:")) { speakingText = answer; speak(answer) }
            status = if (answer.startsWith("ERROR:")) "CHECK API OR VISION MODEL" else "PHOTO RESPONSE RECEIVED"
            busy = false
        }
    }

    fun sendMessage() {
        val uris = pendingAttachments
        if (uris.isEmpty()) { submitPrompt(message); return }
        val promptText = message.ifBlank { "Please analyze these attachments together and explain their contents." }
        busy = true
        status = "READING ${uris.size} ATTACHMENT(S)..."
        scope.launch {
            try {
                val payloads = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val mime = context.contentResolver.getType(uri).orEmpty()
                        Triple(uri, mime, extractAttachment(context, uri, mime))
                    }
                }
                val visualPayloads = payloads.mapNotNull { it.third.imageBase64 }
                val textNotes = payloads.mapNotNull { (uri, mime, payload) ->
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
                    when {
                        payload.text.isNotBlank() -> "FILE $name ($mime):\n${payload.text}"
                        !payload.note.isNullOrBlank() -> "FILE $name ($mime): ${payload.note}"
                        payload.imageBase64.isNullOrBlank() -> "FILE $name ($mime): content could not be extracted."
                        else -> null
                    }
                }
                val combinedImage = withContext(Dispatchers.Default) {
                    if (visualPayloads.isEmpty()) null else combineAttachmentImages(visualPayloads)
                }
                pendingAttachments = emptyList()
                attachmentLabel = ""
                busy = false
                val combinedPrompt = buildString {
                    append(promptText)
                    if (textNotes.isNotEmpty()) append("\n\nATTACHED FILES AND NOTES:\n").append(textNotes.joinToString("\n\n").take(24000))
                    if (visualPayloads.size > 1) append("\n\nThe attached visual preview combines ${visualPayloads.size} selected images/documents/video contact sheets. Analyze each visible tile and distinguish the sources where possible.")
                }
                if (!combinedImage.isNullOrBlank()) submitImagePrompt(combinedPrompt, combinedImage)
                else submitPrompt(combinedPrompt)
            } catch (error: Exception) {
                busy = false
                status = "ATTACHMENT ERROR: " + (error.message ?: "Could not read files")
            }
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
                            store, provider, { provider = it; store.put("provider", it); apiKey = store.get("apiKey_$it", ""); endpoint = store.get("endpoint_$it", ""); model = store.get("model_$it", defaultModel(it)) },
                            apiKey, { apiKey = it; store.put("apiKey_$provider", it) },
                            model, { model = it; store.put("model_$provider", it) },
                            endpoint, { endpoint = it; store.put("endpoint_$provider", it) },
                            voiceLanguage = voiceLanguage,
                            setVoiceLanguage = { voiceLanguage = it; store.put("voiceLanguage", it) },
                            memoryNotes = memoryNotes,
                            onAddMemory = { note -> memoryNotes = PersonalMemory.add(store, note) },
                            onRemoveMemory = { note -> memoryNotes = PersonalMemory.remove(store, note) },
                            onExportData = {
                                val export = JSONObject()
                                    .put("chatHistory", JSONArray().also { array ->
                                        ChatHistory.load(store).forEach { line -> array.put(JSONObject().put("who", line.who).put("text", line.text)) }
                                    })
                                    .put("personalMemory", JSONArray(PersonalMemory.exportJson(store)))
                                    .toString(2)
                                val send = Intent(Intent.ACTION_SEND).setType("application/json")
                                    .putExtra(Intent.EXTRA_SUBJECT, "JARVIS AI data export")
                                    .putExtra(Intent.EXTRA_TEXT, export)
                                context.startActivity(Intent.createChooser(send, "Export JARVIS data"))
                            },
                            testResult = testResult,
                            wakeWordEnabled = wakeWordEnabled,
                            onWakeWordToggle = { toggleWakeWord() },
                            onAccessibilitySettings = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            },
                            onClearHistory = {
                                ChatHistory.clear(store)
                                messages.clear()
                                messages.add(ChatLine("JARVIS", "नमस्ते! मैं JARVIS हूँ। अपनी API key सेट करके मुझसे बात शुरू करें।"))
                                status = "CHAT HISTORY CLEARED"
                            },
                            onTest = {
                                busy = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { AiEngine.test(provider, apiKey, model, endpoint) }
                                    testResult = result
                                    status = result
                                    busy = false
                                }
                            }, busy
                        )
                        "Services" -> ServicesScreen(
                            onYouTube = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))) },
                            onCreateEvent = {
                                try {
                                    val now = System.currentTimeMillis()
                                    val eventIntent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, now + 3600000L)
                                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, now + 7200000L)
                                    context.startActivity(eventIntent)
                                } catch (_: Exception) { status = "CALENDAR APP NOT AVAILABLE" }
                            },
                            onCalendar = {
                                try { context.startActivity(Intent(Intent.ACTION_VIEW).setData(CalendarContract.CONTENT_URI)) }
                                catch (_: Exception) { status = "CALENDAR APP NOT AVAILABLE" }
                            },
                            onSettings = { activeTab = "Settings" },
                            onConnectApps = { activeTab = "Connect Apps" },
                            onCreatorHub = { activeTab = "Creator Hub" },
                            onDashboard = { activeTab = "Dashboard" },
                            onSearchHub = { activeTab = "Search" },
                            onLinkAgent = { activeTab = "Link Agent" },
                            onAnyLinkConnect = { activeTab = "Any Link Connect" },
                            onWebBrowser = { activeTab = "Web Browser" },
                            onDeviceControls = {
                                val service = JarvisAccessibilityService.instance
                                if (service != null) {
                                    status = service.runVoiceCommand("quick settings")
                                        ?: "Could not open Quick Settings"
                                } else {
                                    status = "Enable JARVIS Accessibility permission to open Quick Settings by voice"
                                }
                            }
                        )
                        "Search" -> SearchHubScreen()
                        "Web Browser" -> WebsiteBrowserScreen(onAskPage = { page -> activeTab = "Home"; submitPrompt("Analyze this website page and help me with it:\n\n$page") })
                        "Link Agent" -> LinkAgentScreen(provider, apiKey, model, endpoint, incomingLink, incomingLinkTask)
                        "Any Link Connect" -> AnyLinkConnectScreen(store) { url, task ->
                            (context as? MainActivity)?.incomingLinkTask = task
                            (context as? MainActivity)?.incomingLink = url
                            activeTab = "Link Agent"
                        }
                        "Connect Apps" -> ConnectAppsScreen(
                            onOpenApp = { packageName ->
                                val launch = context.packageManager.getLaunchIntentForPackage(packageName)
                                if (launch != null) runCatching { context.startActivity(launch) }
                                    .onFailure { status = "COULD NOT OPEN APP" }
                                else status = "APP NOT INSTALLED"
                            }
                        )
                        "Creator Hub" -> CreatorHubScreen()
                        "Dashboard" -> AdvancedDashboardScreen(
                            history = remember { ChatHistoryStore(context) },
                            onClearHistory = { messages.clear(); ChatHistory.clear(store) },
                            speechRate = store.get("speech_rate", "0.92").toFloatOrNull() ?: 0.92f,
                            onSpeechRate = { store.put("speech_rate", it.toString()) }
                        )
                        "Analytics" -> AnalyticsScreen()
                        "Reminders" -> ReminderScreen(
                            reminders = reminderItems,
                            onSchedule = { title, minutes -> scheduleReminder(title, minutes) },
                            onCancel = { id ->
                                ReminderManager.cancel(context, store, id)
                                reminderItems = ReminderManager.load(store)
                                status = "REMINDER CANCELLED"
                            }
                        )
                        "Lens" -> JarvisLensCombinedScreen(
                            onAsk = { activeTab = "Home"; submitPrompt(it) },
                            onAskImage = { prompt, image -> activeTab = "Home"; submitImagePrompt(prompt, image) }
                        )
                        "Image Studio" -> ImageStudioScreen(store)
                        "Video Editor" -> JarvisVideoEditorScreen(store)
                        "Audio Transcription" -> JarvisAudioTranscriptionScreen(store)
                        "Matter Smart Home" -> MatterCommissioningScreen()
                        "Proactive Assistant" -> JarvisProactiveAssistantScreen(store)
                        "AI Tools" -> AiToolsScreen(
                            onPrompt = { message = it; activeTab = "Home" },
                            onImageStudio = { activeTab = "Image Studio" },
                            onVideoEditor = { activeTab = "Video Editor" },
                            onAudioTranscription = { activeTab = "Audio Transcription" },
                            onMatter = { activeTab = "Matter Smart Home" },
                            onProactive = { activeTab = "Proactive Assistant" }
                        )
                        else -> HomeScreen(
                            provider = provider, status = status, busy = busy, messages = messages,
                            imageResults = imageResults, imageSearchLabel = imageSearchLabel, imageFeedback = imageFeedback,
                            webResults = webResults, webSearchFeedback = webSearchFeedback,
                            speakingText = speakingText,
                            onSpeak = { speakingText = it; speak(it) },
                            onStopSpeech = { speakingText = ""; stopSpeech() },
                            onYouTube = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))) },
                            onCalendar = {
                                try { context.startActivity(Intent(Intent.ACTION_VIEW).setData(CalendarContract.CONTENT_URI)) }
                                catch (_: Exception) { status = "CALENDAR APP NOT AVAILABLE" }
                            }
                        )
                    }
                }

                if (activeTab != "Settings") {
                    ChatComposer(
                        message, { message = it }, { startListening() }, { sendMessage() }, busy, attachmentLabel,
                        { showAttachMenu = true }, webSearchEnabled, deepResearchEnabled,
                        { enabled -> webSearchEnabled = enabled; if (enabled) deepResearchEnabled = false },
                        { enabled -> deepResearchEnabled = enabled; if (enabled) webSearchEnabled = false }
                    )
                    if (showAttachMenu) {
                        AlertDialog(
                            onDismissRequest = { showAttachMenu = false },
                            title = { Text("Attach to JARVIS") },
                            text = {
                                Column {
                                    TextButton(onClick = { showAttachMenu = false; imagePicker.launch("image/*") }) { Text("Photos / Images (up to 8)") }
                                    TextButton(onClick = { showAttachMenu = false; videoPicker.launch("video/*") }) { Text("Videos (up to 8)") }
                                    TextButton(onClick = { showAttachMenu = false; filePicker.launch(arrayOf("*/*")) }) { Text("Files / Documents (up to 8)") }
                                    if (pendingAttachments.isNotEmpty()) TextButton(onClick = { pendingAttachments = emptyList(); attachmentLabel = "" }) { Text("Clear selected attachments") }
                                }
                            },
                            confirmButton = { TextButton(onClick = { showAttachMenu = false }) { Text("CLOSE") } }
                        )
                    }
                }
                JarvisBannerAd()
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
    imageResults: List<ImageSearchResult>, imageSearchLabel: String, imageFeedback: String,
    webResults: List<WebSearchResult>, webSearchFeedback: String,
    onYouTube: () -> Unit, onCalendar: () -> Unit,
    speakingText: String, onSpeak: (String) -> Unit, onStopSpeech: () -> Unit
) {
    val context = LocalContext.current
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

        if (imageSearchLabel.isNotBlank()) {
            if (imageResults.isNotEmpty()) ImageGallery(imageSearchLabel, imageResults)
            else SectionCard(title = "IMAGE SEARCH", icon = Icons.Default.Image) {
                Text(imageFeedback.ifBlank { "Searching for images..." }, color = Cyan, fontSize = 11.sp)
            }
        }
        if (webSearchFeedback.isNotBlank() || webResults.isNotEmpty()) {
            WebResultsCard(webResults, webSearchFeedback)
        }

        SectionCard(title = "SYSTEM STATUS", icon = Icons.Default.MonitorHeart) {
            StatusRow(Icons.Default.Settings, "App interface", "Ready")
            StatusRow(Icons.Default.Wifi, "Network", "Not checked")
            StatusRow(Icons.Default.Cloud, "AI Services • $provider", if (busy) "Working" else "Not tested")
            StatusRow(Icons.Default.Security, "API key storage", "Encrypted local")
        }

        SectionCard(title = "PERFORMANCE", icon = Icons.Default.Speed) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("CPU", "—", Modifier.weight(1f))
                MetricTile("MEMORY", "—", Modifier.weight(1f))
                MetricTile("STORAGE", "—", Modifier.weight(1f))
            }
            Text("CPU and total phone storage metrics are not connected yet.", color = Muted, fontSize = 10.sp)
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
                    if (line.who == "JARVIS") {
                        Row {
                            TextButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS answer", line.text))
                            }) { Icon(Icons.Default.ContentCopy, null); Text("Copy") }
                            TextButton(onClick = { if (speakingText == line.text) onStopSpeech() else onSpeak(line.text) }) {
                                Icon(if (speakingText == line.text) Icons.Default.Stop else Icons.Default.VolumeUp, null)
                                Text(if (speakingText == line.text) "Stop" else "Speak")
                            }
                        }
                    }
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
        Text("•  JARVIS READY  •", color = Green, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(184.dp).scale(pulse).border(1.dp, Cyan.copy(alpha = 0.45f), CircleShape))
            Box(Modifier.size(156.dp).border(1.dp, Blue, CircleShape).padding(9.dp).border(2.dp, Cyan, CircleShape).padding(12.dp).border(1.dp, Blue, CircleShape))
            Image(painter = painterResource(R.drawable.jarvis_logo), contentDescription = "JARVIS AI Core", modifier = Modifier.size(126.dp).clip(CircleShape).border(2.dp, Cyan, CircleShape), contentScale = ContentScale.Crop)
        }
        Text(if (busy) "Thinking..." else "JARVIS READY", color = WhiteBlue, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(if (busy) "PROCESSING YOUR REQUEST" else "TAP MIC TO SPEAK", color = Cyan, fontSize = 9.sp, letterSpacing = 1.sp)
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
private fun ServicesScreen(
    onYouTube: () -> Unit, onCalendar: () -> Unit, onCreateEvent: () -> Unit, onSettings: () -> Unit,
    onConnectApps: () -> Unit, onCreatorHub: () -> Unit, onDashboard: () -> Unit,
    onSearchHub: () -> Unit, onLinkAgent: () -> Unit, onAnyLinkConnect: () -> Unit, onWebBrowser: () -> Unit, onDeviceControls: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SERVICES", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Quick access to useful actions on your phone.", color = Muted, fontSize = 12.sp)
        SectionCard("APPS & SHORTCUTS", Icons.Default.Apps) {
            QuickAction("Open YouTube", Icons.Default.PlayCircle, onYouTube, Modifier.fillMaxWidth())
            QuickAction("Open Calendar", Icons.Default.CalendarMonth, onCalendar, Modifier.fillMaxWidth())
            QuickAction("Create Calendar Event", Icons.Default.EventAvailable, onCreateEvent, Modifier.fillMaxWidth())
            QuickAction("AI Settings", Icons.Default.Settings, onSettings, Modifier.fillMaxWidth())
            QuickAction("Connect Instagram / YouTube", Icons.Default.Link, onConnectApps, Modifier.fillMaxWidth())
            QuickAction("Creator Hub", Icons.Default.VideoLibrary, onCreatorHub, Modifier.fillMaxWidth())
            QuickAction("Device & Privacy Dashboard", Icons.Default.Dashboard, onDashboard, Modifier.fillMaxWidth())
            QuickAction("Web & Image Search", Icons.Default.Search, onSearchHub, Modifier.fillMaxWidth())
            QuickAction("JARVIS Link Agent • Connect any website", Icons.Default.Link, onLinkAgent, Modifier.fillMaxWidth())
            QuickAction("ANY LINK CONNECT • Save websites and app links", Icons.Default.AddLink, onAnyLinkConnect, Modifier.fillMaxWidth())
            QuickAction("Universal Website Browser", Icons.Default.Language, onWebBrowser, Modifier.fillMaxWidth())
            QuickAction("Network Controls • Data / Wi-Fi / Hotspot / Airplane", Icons.Default.Wifi, onDeviceControls, Modifier.fillMaxWidth())
            Text("Android may require you to tap the requested tile in Quick Settings. JARVIS never changes these protected settings silently.", color = Muted, fontSize = 10.sp)
        }
    }
}


@Composable
private fun ReminderScreen(
    reminders: List<JarvisReminder>,
    onSchedule: (String, Long) -> Unit,
    onCancel: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("10") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("JARVIS REMINDERS", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Create reminders that can notify you while JARVIS is closed. Notification permission is required.", color = Muted, fontSize = 12.sp)
        SectionCard("NEW REMINDER", Icons.Default.AddAlert) {
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(160) },
                modifier = Modifier.fillMaxWidth(), label = { Text("What should I remind you about?") },
                singleLine = true
            )
            OutlinedTextField(
                value = minutes, onValueChange = { value -> if (value.all { it.isDigit() } && value.length <= 6) minutes = value },
                modifier = Modifier.fillMaxWidth(), label = { Text("Remind me in how many minutes?") },
                singleLine = true
            )
            Button(
                onClick = {
                    val delay = minutes.toLongOrNull()
                    if (title.isNotBlank() && delay != null && delay in 1..525600) {
                        onSchedule(title, delay)
                        title = ""
                    }
                },
                enabled = title.isNotBlank() && (minutes.toLongOrNull() ?: 0L) in 1..525600,
                modifier = Modifier.fillMaxWidth()
            ) { Text("SCHEDULE REMINDER") }
            Text("WorkManager schedules the reminder. Battery saver and Doze mode may delay delivery.", color = Muted, fontSize = 10.sp)
        }
        SectionCard("UPCOMING REMINDERS", Icons.Default.Notifications) {
            if (reminders.isEmpty()) Text("No upcoming reminders.", color = Muted, fontSize = 12.sp)
            reminders.forEach { reminder ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(reminder.title, color = WhiteBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(reminder.dueAtMillis)), color = Muted, fontSize = 10.sp)
                    }
                    TextButton(onClick = { onCancel(reminder.id) }) { Text("CANCEL", color = Color(0xFFFF7185)) }
                }
                Divider(color = Line)
            }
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
private fun AiToolsScreen(onPrompt: (String) -> Unit, onImageStudio: () -> Unit, onVideoEditor: () -> Unit, onAudioTranscription: () -> Unit, onMatter: () -> Unit, onProactive: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AI TOOLS", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Choose a prompt to send to JARVIS.", color = Muted, fontSize = 12.sp)
        QuickAction("Write code", Icons.Default.Code, { onPrompt("Help me write and explain code.") }, Modifier.fillMaxWidth())
        QuickAction("Explain a topic", Icons.Default.Lightbulb, { onPrompt("Explain a topic in simple Hindi and English.") }, Modifier.fillMaxWidth())
        QuickAction("Make a plan", Icons.Default.EventNote, { onPrompt("Help me make a practical plan for today.") }, Modifier.fillMaxWidth())
        QuickAction("Translate", Icons.Default.Translate, { onPrompt("Translate my next message into Hindi and English.") }, Modifier.fillMaxWidth())
        QuickAction("Image Studio", Icons.Default.Psychology, onImageStudio, Modifier.fillMaxWidth())
        QuickAction("AI Video Editor • Trim / Effects / Captions / Export", Icons.Default.VideoLibrary, onVideoEditor, Modifier.fillMaxWidth())
        QuickAction("Audio Transcription + Summary", Icons.Default.GraphicEq, onAudioTranscription, Modifier.fillMaxWidth())
        QuickAction("Matter Smart Home Setup", Icons.Default.Home, onMatter, Modifier.fillMaxWidth())
        QuickAction("Proactive Daily Assistant", Icons.Default.AutoAwesome, onProactive, Modifier.fillMaxWidth())
    }
}

@Composable
private fun SettingsScreen(
    store: SecureStore,
    provider: String, setProvider: (String) -> Unit,
    apiKey: String, setApiKey: (String) -> Unit,
    model: String, setModel: (String) -> Unit,
    endpoint: String, setEndpoint: (String) -> Unit,
    voiceLanguage: String, setVoiceLanguage: (String) -> Unit,
    memoryNotes: List<String>, onAddMemory: (String) -> Unit, onRemoveMemory: (String) -> Unit, onExportData: () -> Unit,
    testResult: String, wakeWordEnabled: Boolean, onWakeWordToggle: () -> Unit,
    onAccessibilitySettings: () -> Unit,
    onClearHistory: () -> Unit,
    onTest: () -> Unit, busy: Boolean
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("AI CONFIGURATION", color = Cyan, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        SettingsPanel(provider, setProvider, apiKey, setApiKey, model, setModel, endpoint, setEndpoint, testResult, onTest, busy)
        FeatureApiSettingsPanel(store)
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var languageExpanded by remember { mutableStateOf(false) }
            Text("VOICE LANGUAGE", color = Cyan, fontWeight = FontWeight.Bold)
            Box {
                OutlinedButton(onClick = { languageExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Voice input and speech: $voiceLanguage")
                }
                DropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                    listOf("Hindi", "Hinglish", "English").forEach { language ->
                        DropdownMenuItem(text = { Text(language) }, onClick = { setVoiceLanguage(language); languageExpanded = false })
                    }
                }
            }
            Text("Hinglish currently uses the Hindi recognition locale; recognition of English words depends on your Android speech provider and is not guaranteed to be fully bilingual. The spoken voice depends on voices installed on Android. Restart background listening after changing this setting.", color = Muted, fontSize = 10.sp)
        }
        var showClearHistoryDialog by remember { mutableStateOf(false) }
        var showAccessibilityDisclosure by remember { mutableStateOf(false) }
        var overlayBeforeWake by remember { mutableStateOf(store.get("overlay_before_wake", "false").toBoolean()) }
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("LOCAL DATA", color = Cyan, fontWeight = FontWeight.Bold)
            Text("Clear the locally saved conversation history. This does not cancel your AI provider account or delete data held by that provider.", color = Muted, fontSize = 11.sp)
            OutlinedButton(onClick = onExportData, modifier = Modifier.fillMaxWidth()) { Text("EXPORT JARVIS DATA") }
            OutlinedButton(onClick = { showClearHistoryDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("CLEAR CHAT HISTORY") }
        }
        if (showClearHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showClearHistoryDialog = false },
                title = { Text("Clear chat history?") },
                text = { Text("This permanently removes JARVIS conversation history stored on this phone.") },
                confirmButton = {
                    TextButton(onClick = { onClearHistory(); showClearHistoryDialog = false }) { Text("CLEAR") }
                },
                dismissButton = {
                    TextButton(onClick = { showClearHistoryDialog = false }) { Text("CANCEL") }
                }
            )
        }

        var memoryDraft by remember { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("PERSONAL MEMORY", color = Cyan, fontWeight = FontWeight.Bold)
            Text("Only save notes you choose. Saved notes are encrypted on this phone and included in AI requests when relevant.", color = Muted, fontSize = 11.sp)
            OutlinedTextField(value = memoryDraft, onValueChange = { memoryDraft = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("Save a preference or useful fact") })
            Button(onClick = { onAddMemory(memoryDraft); memoryDraft = "" }, enabled = memoryDraft.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("SAVE TO MEMORY") }
            if (memoryNotes.isEmpty()) Text("No saved personal notes.", color = Muted, fontSize = 11.sp)
            memoryNotes.forEach { note ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(note, color = WhiteBlue, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onRemoveMemory(note) }) { Text("DELETE", color = Color(0xFFFF7185)) }
                }
                Divider(color = Line)
            }
        }
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("HEY JARVIS • HOME SCREEN MODE", color = Cyan, fontWeight = FontWeight.Bold)
            Text("Say Hey Jarvis from your Home Screen. A floating assistant panel will listen and speak the AI reply.", color = WhiteBlue, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show panel before wake word", color = WhiteBlue, fontSize = 12.sp)
                    Text("Turn off to show the floating panel only after JARVIS hears Hey Jarvis. Restart listening after changing.", color = Muted, fontSize = 10.sp)
                }
                Switch(
                    checked = overlayBeforeWake,
                    onCheckedChange = {
                        overlayBeforeWake = it
                        store.put("overlay_before_wake", it.toString())
                    }
                )
            }
            Button(onClick = onWakeWordToggle, modifier = Modifier.fillMaxWidth()) {
                Text(if (wakeWordEnabled) "STOP BACKGROUND LISTENING" else "ENABLE HEY JARVIS")
            }
            Text("Requires microphone and Display over other apps permission. Android shows a listening notification.", color = Muted, fontSize = 10.sp)
            OutlinedButton(onClick = { showAccessibilityDisclosure = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Accessibility, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("ENABLE JARVIS ACCESSIBILITY")
            }
            Text("Enable JARVIS AI in Android Accessibility settings to allow voice-requested Back, Home, scroll and visible-button tap actions.", color = Muted, fontSize = 10.sp)
        }
        if (showAccessibilityDisclosure) {
            AlertDialog(
                onDismissRequest = { showAccessibilityDisclosure = false },
                title = { Text("Accessibility permission") },
                text = { Text("This permission allows JARVIS to read visible screen content and perform navigation, scrolling and selected visible-button actions. Do not use it on banking, payment, password or OTP screens. Sensitive button taps are blocked, but you remain responsible for reviewing every action. Enable it only if you understand and accept this access.") },
                confirmButton = {
                    TextButton(onClick = { showAccessibilityDisclosure = false; onAccessibilitySettings() }) { Text("CONTINUE") }
                },
                dismissButton = {
                    TextButton(onClick = { showAccessibilityDisclosure = false }) { Text("CANCEL") }
                }
            )
        }
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).border(1.dp, Line, RoundedCornerShape(17.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("PRIVACY & PERMISSIONS", color = Cyan, fontWeight = FontWeight.Bold)
            Text("Voice input uses the microphone. Background listening stays on only while you enable it and can be stopped from the floating panel or notification. OCR runs on-device. Prompts and photos are sent to the selected AI provider only when you choose Ask JARVIS. Accessibility can inspect visible screen content. Use the clear-history control to remove local chat history.", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SettingsPanel(
    provider: String, setProvider: (String) -> Unit,
    apiKey: String, setApiKey: (String) -> Unit,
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
                    DropdownMenuItem(text = { Text(option) }, onClick = { setProvider(option); expanded = false })
                }
            }
        }
        OutlinedTextField(value = apiKey, onValueChange = setApiKey, modifier = Modifier.fillMaxWidth(), label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        OutlinedTextField(value = model, onValueChange = setModel, modifier = Modifier.fillMaxWidth(), label = { Text("Model ID") }, singleLine = true)
        OutlinedTextField(value = endpoint, onValueChange = setEndpoint, modifier = Modifier.fillMaxWidth(), label = { Text("Custom API URL (optional)") }, singleLine = true)
        Button(onClick = onTest, enabled = !busy && apiKey.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Testing..." else "TEST API CONNECTION")
        }
        if (testResult.isNotBlank()) {
            Text(testResult, color = if (testResult.startsWith("CONNECTION SUCCESS")) Green else Color(0xFFFF6B7A), fontSize = 12.sp)
        }
        Text("हर provider की API key अलग encrypted storage में रखी जाती है। Custom API URL केवल HTTPS पर स्वीकार होगा। Custom URL पर API key उसी server को भेजी जाएगी—केवल भरोसेमंद server का URL डालें।", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun ChatComposer(
    message: String, onMessage: (String) -> Unit, onMic: () -> Unit, onSend: () -> Unit,
    busy: Boolean, attachmentLabel: String, onAttach: () -> Unit,
    webSearchEnabled: Boolean, deepResearchEnabled: Boolean,
    onWebSearch: (Boolean) -> Unit, onDeepResearch: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 5.dp).background(Panel, RoundedCornerShape(28.dp)).border(1.dp, Cyan.copy(alpha = 0.65f), RoundedCornerShape(28.dp)).padding(start = 13.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onAttach) { Icon(Icons.Default.Add, contentDescription = "Attach photo, video or file", tint = Cyan) }
        OutlinedTextField(
            value = message, onValueChange = onMessage, modifier = Modifier.weight(1f),
            placeholder = { Text(if (attachmentLabel.isBlank()) "Ask anything..." else attachmentLabel, color = Muted, fontSize = 13.sp) },
            singleLine = true, shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                focusedTextColor = WhiteBlue, unfocusedTextColor = WhiteBlue,
                cursorColor = Cyan
            )
        )
        IconButton(onClick = onSend, enabled = !busy && (message.isNotBlank() || attachmentLabel.isNotBlank())) {
            Icon(Icons.Default.Send, contentDescription = "Send", tint = Cyan)
        }
        IconButton(onClick = onMic) {
            Icon(Icons.Default.Mic, contentDescription = "Voice input", tint = Cyan)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = webSearchEnabled, onClick = { onWebSearch(!webSearchEnabled) }, label = { Text("Web search") })
        FilterChip(selected = deepResearchEnabled, onClick = { onDeepResearch(!deepResearchEnabled) }, label = { Text("Deep research") })
    }
    }
}


private fun openSearchResult(context: Context, rawUrl: String) {
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return
    if (uri.scheme != "https" || uri.host.isNullOrBlank()) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
}

@Composable
private fun WebResultsCard(results: List<WebSearchResult>, feedback: String) {
    val context = LocalContext.current
    SectionCard(title = "LIVE WEB SEARCH", icon = Icons.Default.Public) {
        if (results.isEmpty()) Text(feedback.ifBlank { "No sources available." }, color = Muted, fontSize = 11.sp)
        results.forEachIndexed { index, item ->
            Column(Modifier.fillMaxWidth().clickable { openSearchResult(context, item.url) }.padding(vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${index + 1}. ${item.title}", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(item.snippet, color = WhiteBlue, fontSize = 11.sp)
                Text(item.source + " • OPEN SOURCE", color = Muted, fontSize = 9.sp)
            }
            if (index != results.lastIndex) Divider(color = Line)
        }
    }
}

@Composable
private fun ImageGallery(query: String, results: List<ImageSearchResult>) {
    val context = LocalContext.current
    SectionCard(title = "IMAGE RESULTS • $query", icon = Icons.Default.Image) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(results) { item ->
                Column(Modifier.width(185.dp).background(Navy, RoundedCornerShape(12.dp))
                    .border(1.dp, Line, RoundedCornerShape(12.dp))
                    .clickable { openSearchResult(context, item.pageUrl) }.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    AsyncImage(model = item.imageUrl, contentDescription = item.title,
                        modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop)
                    Text(item.title, color = WhiteBlue, fontSize = 11.sp, maxLines = 2)
                    Text(if (item.license.isBlank()) "Check original source terms" else item.license,
                        color = Muted, fontSize = 9.sp, maxLines = 2)
                }
            }
        }
        Text("Image sources may have different reuse terms. Open the original page before reusing an image.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun BottomNavigation(activeTab: String, onSelect: (String) -> Unit) {
    val items = listOf(
        Triple("Home", Icons.Default.Home, "Home"),
        Triple("Services", Icons.Default.Apps, "Services"),
        Triple("Reminders", Icons.Default.NotificationsActive, "Reminders"),
        Triple("Analytics", Icons.Default.ShowChart, "Analytics"),
        Triple("Lens", Icons.Default.CameraAlt, "JARVIS Lens"),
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
                Text(item.first, color = if (selected) Cyan else Muted, fontSize = 7.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}


private fun combineAttachmentImages(encodedImages: List<String>): String {
    if (encodedImages.size == 1) return encodedImages.first()
    val bitmaps = encodedImages.take(8).mapNotNull { encoded ->
        runCatching { android.util.Base64.decode(encoded, android.util.Base64.DEFAULT) }
            .mapCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull()
    }
    if (bitmaps.isEmpty()) return ""
    val cellWidth = 480
    val cellHeight = 600
    val columns = 2
    val rows = (bitmaps.size + columns - 1) / columns
    val sheet = Bitmap.createBitmap(cellWidth * columns, cellHeight * rows, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    bitmaps.forEachIndexed { index, bitmap ->
        val scale = minOf(cellWidth.toFloat() / bitmap.width, cellHeight.toFloat() / bitmap.height)
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val left = (index % columns) * cellWidth + (cellWidth - width) / 2
        val top = (index / columns) * cellHeight + (cellHeight - height) / 2
        canvas.drawBitmap(bitmap, null, Rect(left, top, left + width, top + height), paint)
        bitmap.recycle()
    }
    val maxDimension = 1600f
    val scale = minOf(1f, maxDimension / maxOf(sheet.width, sheet.height))
    val outputBitmap = if (scale < 1f) Bitmap.createScaledBitmap(sheet,
        (sheet.width * scale).toInt().coerceAtLeast(1),
        (sheet.height * scale).toInt().coerceAtLeast(1), true) else sheet
    val output = ByteArrayOutputStream()
    outputBitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)
    if (outputBitmap !== sheet) outputBitmap.recycle()
    sheet.recycle()
    return android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP)
}

private data class AttachmentPayload(val imageBase64: String? = null, val text: String = "", val note: String? = null)

private fun extractAttachment(context: Context, uri: Uri, mime: String): AttachmentPayload {
    var bitmap: Bitmap? = null
    when {
        mime.startsWith("image/") -> bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        mime.startsWith("video/") -> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationUs = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
                val sampleCount = 6
                val times = if (durationUs > 0L) (0 until sampleCount).map { index ->
                    (durationUs - 1L).coerceAtLeast(0L) * index / (sampleCount - 1)
                } else listOf(0L)
                val frames = times.distinct().mapNotNull { retriever.getFrameAtTime(it, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }
                if (frames.isNotEmpty()) {
                    val cellW = 480; val cellH = 270
                    val columns = 2
                    val rows = (frames.size + columns - 1) / columns
                    val sheet = Bitmap.createBitmap(cellW * columns, cellH * rows, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(sheet)
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                    frames.forEachIndexed { index, frame ->
                        val left = (index % columns) * cellW
                        val top = (index / columns) * cellH
                        canvas.drawBitmap(frame, null, Rect(left, top, left + cellW, top + cellH), paint)
                        frame.recycle()
                    }
                    bitmap = sheet
                }
            } finally { retriever.release() }
        }
        mime == "application/pdf" -> {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Cannot open PDF")
            descriptor.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) {
                        // Preview several pages rather than silently analyzing only page one.
                        val pageCount = minOf(renderer.pageCount, 6)
                        val cellW = 480
                        val cellH = 680
                        val columns = 2
                        val rows = (pageCount + columns - 1) / columns
                        val sheet = Bitmap.createBitmap(cellW * columns, cellH * rows, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(sheet)
                        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                        for (index in 0 until pageCount) {
                            renderer.openPage(index).use { page ->
                                val pageBitmap = Bitmap.createBitmap(cellW, cellH, Bitmap.Config.ARGB_8888)
                                pageBitmap.eraseColor(android.graphics.Color.WHITE)
                                page.render(pageBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val left = (index % columns) * cellW
                                val top = (index / columns) * cellH
                                canvas.drawBitmap(pageBitmap, null, Rect(left, top, left + cellW, top + cellH), paint)
                                pageBitmap.recycle()
                            }
                        }
                        bitmap = sheet
                    }
                }
            }
        }
    }
    if (bitmap != null) {
        val source = bitmap!!
        val scale = minOf(1f, 1600f / maxOf(source.width, source.height))
        val resized = if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true) else source
        val output = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 82, output)
        if (resized !== source) resized.recycle()
        source.recycle()
        val note = when {
            mime.startsWith("video/") -> "This is a contact sheet of up to six sampled video frames. Full-motion and audio transcription are not included."
            mime == "application/pdf" -> "This is a preview of up to the first six PDF pages. Later pages are not included in this image preview."
            else -> null
        }
        return AttachmentPayload(android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP), note = note)
    }
    val isText = mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") || mime.contains("csv")
    var text = if (isText) context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(16000) }.orEmpty() else ""
    if (text.isBlank() && (mime.contains("wordprocessingml") || mime.contains("presentationml") || mime.contains("spreadsheetml"))) {
        text = extractOfficeDocument(context, uri, mime)
    }
    return AttachmentPayload(text = text.take(16000))
}

private fun extractOfficeDocument(context: Context, uri: Uri, mime: String): String {
    val entries = linkedMapOf<String, String>()
    ZipInputStream(context.contentResolver.openInputStream(uri) ?: return "").use { zip ->
        var entry = zip.nextEntry
        var total = 0
        while (entry != null && total < 5_000_000) {
            if (!entry.isDirectory && entry.name.endsWith(".xml")) {
                val bytes = zip.readBytes()
                total += bytes.size
                if (bytes.size <= 1_000_000) entries[entry.name] = bytes.toString(Charsets.UTF_8)
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }
    fun xmlText(xml: String): String = Regex("<(?:w:t|a:t|t)\\b[^>]*>(.*?)</(?:w:t|a:t|t)>", RegexOption.DOT_MATCHES_ALL)
        .findAll(xml).joinToString(" ") { decodeXml(it.groupValues[1]) }
    return when {
        mime.contains("wordprocessingml") -> entries.filterKeys { it == "word/document.xml" || it.startsWith("word/header") || it.startsWith("word/footer") }.values.joinToString("\\n") { xmlText(it) }
        mime.contains("presentationml") -> entries.filterKeys { it.startsWith("ppt/slides/slide") }.toSortedMap().values.joinToString("\\n") { xmlText(it) }
        mime.contains("spreadsheetml") -> {
            val shared = entries["xl/sharedStrings.xml"]?.let { xml ->
                Regex("<si\\b[^>]*>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { xmlText(it.groupValues[1]) }.toList()
            }.orEmpty()
            entries.filterKeys { it.matches(Regex("xl/worksheets/sheet[0-9]+\\.xml")) }.toSortedMap().values.joinToString("\\n") { xml ->
                val rows = Regex("<row\\b[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { row ->
                    Regex("<c\\b([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).map { cell ->
                        val attrs = cell.groupValues[1]
                        val body = cell.groupValues[2]
                        val index = Regex("<v>([0-9]+)</v>").find(body)?.groupValues?.get(1)?.toIntOrNull()
                        if (Regex("""t=["']s["']""").containsMatchIn(attrs) && index != null) shared.getOrNull(index).orEmpty()
                        else xmlText(body).ifBlank { Regex("<v>(.*?)</v>").find(body)?.groupValues?.get(1).orEmpty() }
                    }.joinToString(" | ")
                }.joinToString("\\n")
                rows
            }
        }
        else -> ""
    }.take(16000)
}

private fun decodeXml(value: String): String = value
    .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
    .replace("&quot;", "\"").replace("&apos;", "'")


private fun defaultModel(provider: String): String = when (provider) {
    "Gemini" -> "gemini-3.8-flash"
    "OpenAI" -> "gpt-4o-mini"
    "Claude" -> "claude-3-5-haiku-latest"
    "Groq" -> "openai/gpt-oss-120b"
    "OpenRouter" -> "openai/gpt-4o-mini"
    "DeepSeek" -> "deepseek-chat"
    else -> "your-model-name"
}

data class ChatLine(val who: String, val text: String)
