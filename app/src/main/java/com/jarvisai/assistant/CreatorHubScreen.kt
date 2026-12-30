package com.jarvisai.assistant

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.launch
import java.util.UUID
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

@Composable
fun CreatorHubScreen() {
    val context = LocalContext.current
    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var videoName by remember { mutableStateOf("No video selected") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var youtubeChannel by remember { mutableStateOf("Checking YouTube connection…") }
    var youtubeInsights by remember { mutableStateOf("YouTube analytics not loaded.") }
    var instagramInsights by remember { mutableStateOf("Instagram insights not loaded.") }
    var uploading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val deviceId = remember {
        val prefs = context.getSharedPreferences("jarvis_social", android.content.Context.MODE_PRIVATE)
        prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
    }

    fun refreshYoutube() {
        scope.launch {
            youtubeChannel = "Checking YouTube connection…"
            try { youtubeChannel = "Connected: " + fetchYoutubeChannelTitle(context, deviceId) }
            catch (_: Exception) { youtubeChannel = "YouTube is not connected. Connect it in Connect Apps first." }
        }
    }

    fun refreshYoutubeInsights() {
        scope.launch {
            youtubeInsights = "Loading YouTube analytics…"
            try { youtubeInsights = fetchYoutubeAnalyticsSummary(deviceId) }
            catch (error: Exception) { youtubeInsights = error.message ?: "YouTube analytics unavailable." }
        }
    }

    fun refreshInstagramInsights() {
        scope.launch {
            instagramInsights = "Loading Instagram insights…"
            try { instagramInsights = fetchInstagramInsightsSummary(deviceId) }
            catch (error: Exception) { instagramInsights = error.message ?: "Instagram insights unavailable." }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            videoUri = uri
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            videoName = uri.lastPathSegment?.substringAfterLast('/')?.take(70) ?: "Video selected"
            status = "Video selected. Choose Share to App to continue."
        }
    }

    fun openPlatform(packageName: String, url: String) {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)
        try {
            if (launch != null) context.startActivity(launch)
            else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            status = "Could not open this platform on your phone."
        }
    }

    LaunchedEffect(Unit) { refreshYoutube() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("JARVIS CREATOR HUB", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(
            "YouTube aur Instagram ke liye video workflow ek jagah. Platform par final upload aapke apne account se hoga.",
            style = MaterialTheme.typography.bodyMedium
        )

        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("VIDEO PUBLISHING", style = MaterialTheme.typography.titleMedium)
                Text(videoName, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { picker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("SELECT VIDEO FROM PHONE")
                }
                Text(youtubeChannel, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { refreshYoutube() }, modifier = Modifier.fillMaxWidth()) {
                    Text("REFRESH YOUTUBE CONNECTION")
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Video title") }, singleLine = true
                )
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Description / hashtags") }, minLines = 3
                )
                Button(
                    onClick = {
                        val uri = videoUri
                        if (uri == null) {
                            status = "Please select a video first."
                        } else if (uploading) {
                            status = "Upload is already running."
                        } else {
                            uploading = true
                            status = "Uploading video to YouTube as private…"
                            scope.launch {
                                try {
                                    status = uploadVideoToYoutube(context, uri, deviceId, title.ifBlank { videoName }, description)
                                    refreshYoutube()
                                } catch (error: Exception) {
                                    status = error.message ?: "YouTube upload failed."
                                } finally { uploading = false }
                            }
                        }
                    },
                    enabled = videoUri != null && !uploading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (uploading) "UPLOADING TO YOUTUBE…" else "UPLOAD DIRECT TO YOUTUBE (PRIVATE)") }
                Button(
                    onClick = {
                        val uri = videoUri
                        if (uri == null) {
                            status = "Please select a video first."
                        } else {
                            try {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/*"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, title)
                                    putExtra(Intent.EXTRA_TEXT, listOf(title, description).filter { it.isNotBlank() }.joinToString("\n\n"))
                                    clipData = ClipData.newUri(context.contentResolver, "JARVIS video", uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Choose an app to share your video"))
                                status = "Choose YouTube, Instagram or another compatible app. Finish upload inside that app."
                            } catch (_: Exception) {
                                status = "Sharing failed. Check the selected video and app permissions."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("SHARE VIDEO TO APP") }
                Text(
                    "Note: Android share sheet opens compatible apps. Each app controls its own upload form, account login, rules and final Publish button.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CONNECT / OPEN PLATFORMS", style = MaterialTheme.typography.titleMedium)
                Text("Connect or sign in inside the official app. JARVIS does not collect your platform password.")
                OutlinedButton(onClick = { openPlatform("com.google.android.youtube", "https://www.youtube.com") }, modifier = Modifier.fillMaxWidth()) { Text("OPEN YOUTUBE") }
                OutlinedButton(onClick = { openPlatform("com.instagram.android", "https://www.instagram.com") }, modifier = Modifier.fillMaxWidth()) { Text("OPEN INSTAGRAM") }
}
        }

        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CREATOR & MONETIZATION", style = MaterialTheme.typography.titleMedium)
                Text("These official dashboards show channel insights, eligibility and earnings when your account has access.")
                OutlinedButton(onClick = { refreshYoutubeInsights() }, modifier = Modifier.fillMaxWidth()) { Text("LOAD YOUTUBE ANALYTICS (28 DAYS)") }
                Text(youtubeInsights, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { refreshInstagramInsights() }, modifier = Modifier.fillMaxWidth()) { Text("LOAD INSTAGRAM INSIGHTS") }
                Text(instagramInsights, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { openPlatform("com.google.android.youtube", "https://studio.youtube.com") }) { Text("YouTube Studio / Monetization") }
TextButton(onClick = { openPlatform("com.instagram.android", "https://www.instagram.com") }) { Text("Instagram Professional Dashboard") }
            }
        }
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
    }
}
