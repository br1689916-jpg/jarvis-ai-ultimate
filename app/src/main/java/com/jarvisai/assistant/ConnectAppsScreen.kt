package com.jarvisai.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ConnectableApp(
    val name: String,
    val packageName: String,
    val purpose: String,
    val accountApi: String
)

private val connectableApps = listOf(
    ConnectableApp("Instagram", "com.instagram.android", "Photos, Reels and creator account", "Official Meta OAuth/API setup required"),
    ConnectableApp("YouTube", "com.google.android.youtube", "Videos, channel and creator tools", "Google OAuth and YouTube API setup required"),
    ConnectableApp("WhatsApp", "com.whatsapp", "Messaging app shortcut", "Business messaging API requires separate approval"),
    ConnectableApp("Facebook", "com.facebook.katana", "Social app shortcut", "Meta app review and permissions required"),
    ConnectableApp("Telegram", "org.telegram.messenger", "Messaging app shortcut", "Bot API supports bots, not personal-account control"),
    ConnectableApp("Spotify", "com.spotify.music", "Music app shortcut", "Spotify OAuth and approved scopes required"),
    ConnectableApp("Google Maps", "com.google.android.apps.maps", "Maps and navigation shortcut", "Deep links available; account API is separate"),
    ConnectableApp("Gmail", "com.google.android.gm", "Email app shortcut", "Google OAuth and Gmail scopes required"),
    ConnectableApp("Google Photos", "com.google.android.apps.photos", "Photos app shortcut", "Photos API access is restricted and separate")
)

@Composable
fun ConnectAppsScreen(onOpenApp: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val installed = connectableApps.filter {
        runCatching { context.packageManager.getPackageInfo(it.packageName, 0) }.isSuccess
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("CONNECT APPS", color = Color(0xFF12D9FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("JARVIS can open installed apps. Linking an account for posting, messages or analytics needs that service's official authorization.", color = Color(0xFF91AEC3), fontSize = 12.sp)
        Column(
            Modifier.fillMaxWidth().background(Color(0xFF061522), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF12364B), RoundedCornerShape(16.dp)).padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF12D9FF), modifier = Modifier.size(18.dp))
                Text("SECURITY & CONNECTION STATUS", color = Color(0xFFEAF8FF), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Text("No account passwords are collected by JARVIS. OAuth account linking is not active yet; do not enter passwords or API secrets into this screen.", color = Color(0xFF91AEC3), fontSize = 11.sp)
            Text("Installed apps found: ${installed.size} / ${connectableApps.size}", color = Color(0xFF00E6B0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        connectableApps.forEach { app ->
            val isInstalled = app in installed
            Column(
                Modifier.fillMaxWidth().background(Color(0xFF061522), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFF12364B), RoundedCornerShape(14.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Apps, contentDescription = null, tint = Color(0xFF12D9FF), modifier = Modifier.size(20.dp))
                    Text(app.name, color = Color(0xFFEAF8FF), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 9.dp))
                    Text(if (isInstalled) "INSTALLED" else "NOT INSTALLED", color = if (isInstalled) Color(0xFF00E6B0) else Color(0xFF91AEC3), fontSize = 9.sp)
                }
                Text(app.purpose, color = Color(0xFF91AEC3), fontSize = 11.sp)
                Text("Account link: ${app.accountApi}", color = Color(0xFF91AEC3), fontSize = 10.sp)
                OutlinedButton(onClick = { onOpenApp(app.packageName) }, enabled = isInstalled, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null)
                    Text(if (isInstalled) "OPEN ${app.name}" else "INSTALL APP FIRST")
                }
            }
        }
        Text("IMPORTANT: The Connect Apps screen currently detects and opens these apps only. Publishing, uploading, inbox access and monetization analytics are not enabled until each provider's OAuth/API integration is configured and tested.", color = Color(0xFFFFC46B), fontSize = 11.sp)
    }
}
