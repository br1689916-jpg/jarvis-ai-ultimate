package com.jarvisai.assistant

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.home.matter.Matter
import com.google.android.gms.home.matter.commissioning.CommissioningRequest

@Composable
fun MatterCommissioningScreen() {
    val context = LocalContext.current
    var status by remember { mutableStateOf("Matter commissioning uses Google Play services. Your phone must support Google Play services Matter APIs.") }
    var busy by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        busy = false
        status = if (result.resultCode == android.app.Activity.RESULT_OK) {
            "Matter commissioning flow completed. Check Google Home / Android device controls for the commissioned device."
        } else {
            "Matter commissioning was cancelled or did not complete (result ${result.resultCode})."
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("JARVIS MATTER SMART HOME", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text("Add Matter devices through the official Google Play services commissioning UI. Pairing QR/PIN, device attestation and network steps stay inside the system flow.")
        Button(onClick = {
            if (busy) return@Button
            busy = true
            status = "Requesting secure Matter commissioning…"
            try {
                Matter.getCommissioningClient(context)
                    .commissionDevice(CommissioningRequest.builder().build())
                    .addOnSuccessListener { sender ->
                        try {
                            launcher.launch(IntentSenderRequest.Builder(sender).build())
                        } catch (e: Exception) {
                            busy = false
                            status = "Could not launch the Matter pairing screen: ${e.message ?: "unknown error"}"
                        }
                    }
                    .addOnFailureListener { error ->
                        busy = false
                        status = "Matter API unavailable: ${error.message ?: "Check Google Play services and device support."}"
                    }
            } catch (e: Exception) {
                busy = false
                status = "Matter commissioning could not start: ${e.message ?: "unsupported device"}"
            }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "STARTING…" else "ADD MATTER DEVICE")
        }
        OutlinedButton(onClick = {
            val intent = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.chromecast.app")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://home.google.com/"))
            runCatching { context.startActivity(intent) }
                .onFailure { status = "Google Home could not be opened. Install or update Google Home first." }
        }, modifier = Modifier.fillMaxWidth()) { Text("OPEN GOOGLE HOME") }
        Text(status, color = MaterialTheme.colorScheme.secondary)
        Text("Important: This flow commissions to the Android local Matter fabric. In-app device discovery/control through Google Home Home APIs requires a registered Google Home developer project, supported hub and API access. The current Home Assistant bridge can separately control Matter devices already exposed by your Home Assistant server.", style = MaterialTheme.typography.bodySmall)
    }
}
