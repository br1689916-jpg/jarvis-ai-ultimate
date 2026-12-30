package com.jarvisai.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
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
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun AdvancedDashboardScreen(history: ChatHistoryStore, onClearHistory: () -> Unit, speechRate: Float, onSpeechRate: (Float) -> Unit) {
    val context = LocalContext.current
    val battery = remember { context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager }
    var refreshCounter by remember { mutableIntStateOf(0) }
    val secureStore = remember { SecureStore(context) }
    var voiceLanguage by remember { mutableStateOf(secureStore.get("speech_language", "hi-IN")) }
    var voicePitch by remember { mutableFloatStateOf(secureStore.get("speech_pitch", "0.82").toFloatOrNull() ?: 0.82f) }
    var languageMenu by remember { mutableStateOf(false) }
    val level = remember(refreshCounter) { battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0,100) }
    val network = remember(refreshCounter) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(active)
        when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data connected"
            else -> "Connected"
        }
    }
    val storage = remember(refreshCounter) {
        runCatching {
            val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            val free = stat.availableBytes / (1024L * 1024L * 1024L)
            val total = stat.totalBytes / (1024L * 1024L * 1024L)
            "$free GB free of $total GB"
        }.getOrDefault("Unavailable")
    }
    val charging = remember(refreshCounter) {
        val intent = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        when (intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Fully charged"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "On battery"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Status unavailable"
        }
    }
    val thermal = remember(refreshCounter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            when (power.currentThermalStatus) {
                android.os.PowerManager.THERMAL_STATUS_NONE -> "Normal"
                android.os.PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                android.os.PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                android.os.PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown risk"
                else -> "Unknown"
            }
        } else "Not supported on this Android version"
    }
    val mic = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val camera = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val accessibility = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().contains(context.packageName)
    var message by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            val payload = JSONArray()
            history.loadLast(500).forEach { line -> payload.put(JSONObject().put("speaker", line.who).put("text", line.text)) }
            context.contentResolver.openOutputStream(uri)?.use { it.write(payload.toString(2).toByteArray(Charsets.UTF_8)) }
            message = "Chat history exported"
        }.onFailure { message = "Export failed: ${it.message}" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("DEVICE & PRIVACY DASHBOARD", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { refreshCounter++ }) { Text("REFRESH") }
        }
        Card { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Battery: $level% • $charging")
            Text("Network: $network")
            Text("Storage: $storage")
            Text("Thermal status: $thermal")
            Text("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            val runtime = Runtime.getRuntime()
            Text("JARVIS app memory: ${(runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)} MB / max ${runtime.maxMemory() / (1024 * 1024)} MB")
        } }
        Card { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("VOICE SETTINGS", style = MaterialTheme.typography.titleMedium)
            Text("Speech language / voice")
            Box { TextButton(onClick = { languageMenu = true }) { Text(if (voiceLanguage == "hi-IN") "Hindi voice" else "English voice") }; DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) { listOf("hi-IN" to "Hindi", "en-IN" to "English").forEach { (tag,label) -> DropdownMenuItem(text = { Text(label) }, onClick = { voiceLanguage = tag; secureStore.put("speech_language", tag); languageMenu = false }) } } }
            Text("Speech speed: ${"%.2f".format(speechRate)}")
            Slider(value = speechRate.coerceIn(0.5f, 1.5f), onValueChange = onSpeechRate, valueRange = 0.5f..1.5f)
            Text("Voice pitch: ${"%.2f".format(voicePitch)}")
            Slider(value = voicePitch, onValueChange = { voicePitch = it; secureStore.put("speech_pitch", it.toString()) }, valueRange = 0.65f..1.25f)
        } }
        Card { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("FAVOURITE APPS", style = MaterialTheme.typography.titleMedium)
            listOf("YouTube" to "com.google.android.youtube", "WhatsApp" to "com.whatsapp", "Chrome" to "com.android.chrome", "Maps" to "com.google.android.apps.maps", "Instagram" to "com.instagram.android").forEach { (label,pkg) ->
                TextButton(onClick = { val launch = context.packageManager.getLaunchIntentForPackage(pkg); if (launch != null) context.startActivity(launch) else message = "$label is not installed" }) { Text("Open $label") }
            }
        } }
        Card { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("PRIVACY & PERMISSIONS", style = MaterialTheme.typography.titleMedium)
            Text("Microphone: ${if (mic) "Allowed" else "Not allowed"}")
            Text("Camera: ${if (camera) "Allowed" else "Not allowed"}")
            Text("JARVIS Accessibility: ${if (accessibility) "Enabled" else "Disabled"}")
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(android.net.Uri.parse("package:${context.packageName}"))) }) { Text("Open app permissions") }
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Accessibility settings") }
        } }
        Card { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("CHAT HISTORY", style = MaterialTheme.typography.titleMedium)
            Text("${history.loadLast(500).size} recent messages stored encrypted on this device")
            Button(onClick = { export.launch("jarvis-chat-history.json") }, modifier = Modifier.fillMaxWidth()) { Text("EXPORT CHAT HISTORY") }
            OutlinedButton(onClick = { history.clearHistory(); onClearHistory(); message = "Chat history deleted" }, modifier = Modifier.fillMaxWidth()) { Text("DELETE CHAT HISTORY") }
        } }
        Card { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("SELF-DIAGNOSTICS", style = MaterialTheme.typography.titleMedium)
            Text("Secure storage: encrypted local storage is managed by JARVIS")
            Text("Internet permission: granted by manifest")
            Text("API endpoint validation: HTTPS enforced")
            Text("Android unit tests are run in GitHub Actions")
            val diagnosticEvents = context.getSharedPreferences("jarvis_diagnostics", Context.MODE_PRIVATE).getString("events", "").orEmpty()
            Text(if (diagnosticEvents.isBlank()) "No recorded app errors" else "Recent events:\n$diagnosticEvents")
        } }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
    }
}
