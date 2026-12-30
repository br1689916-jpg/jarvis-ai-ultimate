package com.jarvisai.assistant

import android.Manifest
import android.os.Build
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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun JarvisProactiveAssistantScreen(store: SecureStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(store.get("proactive_assistant_enabled", "false") == "true") }
    var briefing by remember { mutableStateOf("") }
    var aiAdvice by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Proactive features are off until you opt in.") }
    var busy by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            ProactiveAssistantScheduler.enable(context, store)
            enabled = true
            status = "Daily briefing enabled. JARVIS will show a notification around 9 AM."
        } else {
            enabled = false
            ProactiveAssistantScheduler.disable(context, store)
            status = "Notification permission denied. Daily proactive notifications remain off."
        }
    }

    fun makeBriefing() {
        if (busy) return
        busy = true
        scope.launch {
            briefing = withContext(Dispatchers.IO) { ProactiveAssistantEngine.localBriefing(context, store) }
            busy = false
            status = "Local briefing ready. Calendar and reminder details stay on this device unless you choose AI analysis."
        }
    }

    fun askAi() {
        if (briefing.isBlank() || busy) return
        val provider = store.get("provider", "Gemini")
        val key = store.get("apiKey_${provider}", store.get("apiKey", ""))
        val model = store.get("model_${provider}", when (provider) { "Groq" -> "openai/gpt-oss-120b"; "OpenRouter" -> "openai/gpt-4o-mini"; else -> "gemini-3.8-flash" })
        val endpoint = store.get("endpoint_${provider}", "")
        if (key.isBlank()) { status = "Configure your AI provider key in Settings first."; return }
        busy = true
        status = "Sending this briefing to your selected AI provider for analysis…"
        scope.launch {
            aiAdvice = withContext(Dispatchers.IO) {
                AiEngine.chat(provider, key, model, endpoint, emptyList(),
                    "Review this user-requested daily briefing. Give concise, practical suggestions and prioritize time-sensitive items. Do not invent details.\n\n" + briefing)
            }
            busy = false
            status = "AI analysis complete. This was sent only after you tapped Analyze with AI."
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("JARVIS PROACTIVE ASSISTANT", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Opt-in daily briefing, upcoming reminders, calendar context and battery-aware suggestions.")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Daily 9 AM briefing", style = MaterialTheme.typography.titleMedium)
                    Switch(checked = enabled, onCheckedChange = { turnOn ->
                        if (!turnOn) {
                            ProactiveAssistantScheduler.disable(context, store)
                            enabled = false
                            status = "Daily proactive briefing disabled."
                        } else if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            ProactiveAssistantScheduler.enable(context, store)
                            enabled = true
                            status = "Daily briefing enabled."
                        }
                    })
                }
                Text("Notification is generic; personal calendar and reminder details are only shown inside JARVIS when you open the briefing.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Button(onClick = { makeBriefing() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("BUILD MY LOCAL BRIEFING") }
        Text(status, color = MaterialTheme.colorScheme.secondary)
        if (briefing.isNotBlank()) {
            Text("ON-DEVICE BRIEFING", style = MaterialTheme.typography.titleMedium)
            Text(briefing)
            OutlinedButton(onClick = { askAi() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("ANALYZE WITH AI (OPTIONAL)") }
        }
        if (aiAdvice.isNotBlank()) {
            Text("JARVIS SUGGESTIONS", style = MaterialTheme.typography.titleMedium)
            Text(aiAdvice)
        }
        Text("Privacy: daily notifications do not contain calendar titles, notification contents or reminder names. AI analysis sends the displayed briefing only after your explicit tap.", style = MaterialTheme.typography.bodySmall)
    }
}
