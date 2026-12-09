package com.jarvisai.assistant

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.util.UUID
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ConnectableApp(
    val name: String,
    val packageName: String,
    val purpose: String,
    val accountApi: String,
    val setupUrl: String,
    val steps: List<String>,
    val capabilities: String
)

private val connectableApps = listOf(
    ConnectableApp(
        "Instagram", "com.instagram.android", "Photos, Reels and creator account",
        "Meta OAuth + Instagram Platform permissions and app review",
        "https://developers.facebook.com/apps/",
        listOf(
            "Instagram account ko Creator ya Business account par switch karo; personal account par publishing/API features limited ho sakte hain.",
            "Meta for Developers par app create karo aur Instagram product/API use case add karo.",
            "Instagram account ko required Facebook Page/Meta Business setup se link karo, as required by the chosen API.",
            "OAuth redirect URL, valid privacy policy URL aur app domains configure karo.",
            "Instagram permissions request karo; required permissions ke liye Meta App Review/Business Verification complete karo.",
            "Backend par OAuth callback aur encrypted token storage configure hone ke baad JARVIS ke Connect button se authorize karo."
        ),
        "Approved permissions ke hisaab se profile, media publishing/insights mil sakte hain; DMs, music, monetization aur har feature ki API availability alag hai."
    ),
    ConnectableApp(
        "YouTube", "com.google.android.youtube", "Videos, channel and creator tools",
        "Google OAuth + YouTube Data API; upload scope requires consent",
        "https://console.cloud.google.com/",
        listOf(
            "Google Cloud Console me project create/select karo.",
            "YouTube Data API v3 enable karo.",
            "OAuth consent screen/Google Auth Platform me app details aur test users configure karo.",
            "OAuth client ID banao; Android app identity aur backend web redirect configuration sahi set karo.",
            "Required YouTube scopes request karo; production use ke liye Google verification/audit lag sakta hai.",
            "Backend OAuth callback aur secure token storage configure hone ke baad JARVIS se Google account authorize karo."
        ),
        "Channel read/upload features API scopes, quota, verification aur YouTube policies par depend karte hain. Monetization enable/guarantee nahi hoti."
    ),
    ConnectableApp(
        "WhatsApp", "com.whatsapp", "Messaging app shortcut",
        "WhatsApp Business Platform Cloud API; personal WhatsApp is not a general bot API",
        "https://developers.facebook.com/apps/",
        listOf(
            "Business use ke liye Meta Business Portfolio aur WhatsApp Business Platform setup karo.",
            "Meta developer app me WhatsApp product add karo.",
            "Business phone number, business verification aur display-name approval complete karo.",
            "Webhook URL/token aur approved message templates configure karo.",
            "Required permissions aur production access approve karwao.",
            "JARVIS backend me credentials as encrypted secrets configure karo; personal WhatsApp account ka password share mat karo."
        ),
        "Official API business messaging ke liye hai; normal personal chats ko unrestricted read/send karna supported nahi."
    ),
    ConnectableApp(
        "Facebook", "com.facebook.katana", "Social app shortcut",
        "Meta OAuth, Graph API permissions and App Review",
        "https://developers.facebook.com/apps/",
        listOf(
            "Meta for Developers me app create karo.",
            "Facebook Login aur required Graph API products configure karo.",
            "Valid OAuth redirect URL, app domains aur privacy policy set karo.",
            "Minimum required permissions request karo.",
            "App Review aur Business Verification, where required, complete karo.",
            "Backend OAuth callback ready hone par JARVIS se account authorize karo."
        ),
        "Posting, Pages, insights aur personal-profile access alag permissions/policies se governed hain."
    ),
    ConnectableApp(
        "Telegram", "org.telegram.messenger", "Messaging app shortcut",
        "Telegram Bot API for bots; user-client API is a separate flow",
        "https://my.telegram.org/",
        listOf(
            "Bot integration ke liye Telegram me @BotFather open karo aur bot create karo.",
            "Bot token ko sirf backend secret me store karo; chat me paste mat karo.",
            "Webhook ya polling backend configure karo.",
            "Bot ko required group/channel me admin rights do, if needed.",
            "JARVIS backend me webhook/token setup aur access test karo."
        ),
        "Bot API bot ke messages handle karti hai; personal Telegram account ko automatically control nahi karti."
    ),
    ConnectableApp(
        "Spotify", "com.spotify.music", "Music app shortcut",
        "Spotify Developer app + OAuth scopes",
        "https://developer.spotify.com/dashboard",
        listOf(
            "Spotify Developer Dashboard me app create karo.",
            "Redirect URI configure karo.",
            "Required playback/library scopes select karo.",
            "OAuth authorization code flow backend me implement karo.",
            "Development-mode user limits aur production access requirements check karo.",
            "JARVIS se Spotify account authorize tabhi karo jab backend callback ready ho."
        ),
        "Playback control device, Premium status, SDK/API availability aur Spotify developer policies par depend karta hai."
    ),
    ConnectableApp(
        "Google Maps", "com.google.android.apps.maps", "Maps and navigation shortcut",
        "Maps deep links work without account OAuth; advanced APIs need Google Cloud",
        "https://console.cloud.google.com/",
        listOf(
            "Basic search/navigation ke liye Maps app install karke location permission do.",
            "JARVIS voice command ya Maps link se place/directions open karo.",
            "Custom Maps Platform API use karni ho to Cloud project aur billing configure karo.",
            "Required Maps APIs enable karo aur API key ko Android restrictions ke saath secure karo."
        ),
        "Basic navigation shortcut account connect nahi hai; API key-based Maps Platform access alag setup hai."
    ),
    ConnectableApp(
        "Gmail", "com.google.android.gm", "Email app shortcut",
        "Google OAuth + Gmail API scopes and verification",
        "https://console.cloud.google.com/",
        listOf(
            "Google Cloud project create/select karo.",
            "Gmail API enable karo.",
            "OAuth consent screen aur app details configure karo.",
            "Minimum required Gmail scopes request karo; sensitive/restricted scopes ke liye verification/security assessment lag sakta hai.",
            "Backend OAuth callback aur encrypted token storage configure karo.",
            "JARVIS se Google account authorize karo; password/API secret JARVIS chat me mat bhejo."
        ),
        "Email read/send ke liye explicit scopes and Google verification may be required."
    ),
    ConnectableApp(
        "Google Photos", "com.google.android.apps.photos", "Photos app shortcut",
        "Google Photos Picker/API access; API availability and scopes are restricted",
        "https://console.cloud.google.com/",
        listOf(
            "Google Cloud project create/select karo.",
            "Current Google Photos API documentation me supported use case aur API access eligibility check karo.",
            "Required OAuth consent and scopes configure karo.",
            "Backend OAuth callback/token storage configure karo.",
            "JARVIS ko sirf user-selected photos ya officially supported API data ka access do."
        ),
        "Photos APIs ki access/publishing capabilities limited aur policy-controlled hain; full gallery access assume mat karo."
    )
)

@Composable
fun ConnectAppsScreen(onOpenApp: (String) -> Unit) {
    val context = LocalContext.current
    val installed = connectableApps.filter {
        runCatching { context.packageManager.getPackageInfo(it.packageName, 0) }.isSuccess
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("CONNECT APPS", color = Color(0xFF12D9FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Yahan app kholne, official account setup guide dekhne aur connection ki requirements samajhne ke steps hain.", color = Color(0xFF91AEC3), fontSize = 12.sp)

        SocialOAuthCard()

        Column(
            Modifier.fillMaxWidth().background(Color(0xFF061522), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF12364B), RoundedCornerShape(16.dp)).padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF12D9FF), modifier = Modifier.size(18.dp))
                Text("SECURITY & CONNECTION STATUS", color = Color(0xFFEAF8FF), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Text("Installed apps: ${installed.size} / ${connectableApps.size}", color = Color(0xFF00E6B0), fontSize = 12.sp)
            Text("Important: is build me app shortcuts aur guided setup available hain. Actual account OAuth connect abhi active nahi hai: backend OAuth routes, provider credentials, redirect URLs aur encrypted token storage configure/verify karna baaki hai.", color = Color(0xFFFFC46B), fontSize = 11.sp)
            Text("Kisi bhi app ka password, OTP, API key ya access token JARVIS chat me mat bhejo. Sirf official authorization screen use karo.", color = Color(0xFF91AEC3), fontSize = 11.sp)
        }

        connectableApps.forEach { app ->
            val isInstalled = app in installed
            val expanded = remember(app.name) { mutableStateOf(false) }
            Column(
                Modifier.fillMaxWidth().background(Color(0xFF061522), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFF12364B), RoundedCornerShape(14.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Apps, contentDescription = null, tint = Color(0xFF12D9FF), modifier = Modifier.size(20.dp))
                    Text(app.name, color = Color(0xFFEAF8FF), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 9.dp))
                    Text(if (isInstalled) "INSTALLED" else "NOT INSTALLED", color = if (isInstalled) Color(0xFF00E6B0) else Color(0xFF91AEC3), fontSize = 9.sp)
                }
                Text(app.purpose, color = Color(0xFF91AEC3), fontSize = 11.sp)
                Text("Account/API: ${app.accountApi}", color = Color(0xFF91AEC3), fontSize = 10.sp)
                OutlinedButton(onClick = { onOpenApp(app.packageName) }, enabled = isInstalled, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null)
                    Text(if (isInstalled) "OPEN ${app.name}" else "INSTALL APP FIRST")
                }
                OutlinedButton(onClick = { expanded.value = !expanded.value }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Link, contentDescription = null)
                    Text(if (expanded.value) "HIDE CONNECTION STEPS" else "SHOW FULL CONNECT STEPS")
                }
                if (expanded.value) {
                    Divider(color = Color(0xFF12364B))
                    Text("SETUP STEPS", color = Color(0xFF12D9FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    app.steps.forEachIndexed { index, step ->
                        Text("${index + 1}. $step", color = Color(0xFFEAF8FF), fontSize = 11.sp)
                    }
                    Text("WHAT JARVIS CAN ACCESS", color = Color(0xFF12D9FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(app.capabilities, color = Color(0xFF91AEC3), fontSize = 10.sp)
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.setupUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null)
                        Text("OPEN OFFICIAL SETUP PAGE")
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().background(Color(0xFF061522), RoundedCornerShape(14.dp))
                .border(1.dp, Color(0xFF12364B), RoundedCornerShape(14.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("CONNECT OTHER ANDROID APPS", color = Color(0xFF12D9FF), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("1. Android Settings > Apps me app ki permissions check karo.\n2. JARVIS ko Accessibility tabhi do jab screen par buttons/scroll automate karne hain.\n3. JARVIS ke Connect Apps me listed app ka shortcut kholo.\n4. Account-level connection ke liye us app ka official OAuth/API chahiye; har app ke liye alag integration banani padti hai.\n5. Kuch apps external automation/API ko allow nahi karte.", color = Color(0xFFEAF8FF), fontSize = 11.sp)
            Text("Android ka universal 'connect every app/account' button nahi hota. Accessibility bhi app restrictions, security prompts aur user confirmation ko bypass nahi kar sakti.", color = Color(0xFFFFC46B), fontSize = 10.sp)
        }
    }
}


@Composable
private fun SocialOAuthCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backend = "https://late-bonus-cae6jarvis-social-backend.br1689916.workers.dev"
    val deviceId = remember {
        val prefs = context.getSharedPreferences("jarvis_social", android.content.Context.MODE_PRIVATE)
        prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
    }
    var instagramConnected by remember { mutableStateOf(false) }
    var youtubeConnected by remember { mutableStateOf(false) }
    var connectionMessage by remember { mutableStateOf("Tap refresh to check your account connections.") }
    var loading by remember { mutableStateOf(false) }

    fun refreshStatus() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    URL("$backend/api/social/status?device_id=$deviceId").readText()
                }
                val data = JSONObject(raw)
                instagramConnected = data.optJSONObject("instagram")?.optBoolean("connected") == true
                youtubeConnected = data.optJSONObject("youtube")?.optBoolean("connected") == true
                connectionMessage = "Connection status updated."
            } catch (_: Exception) {
                connectionMessage = "Could not reach JARVIS backend. Check internet and try again."
            } finally {
                loading = false
            }
        }
    }

    fun openAuthorization(provider: String) {
        val uri = Uri.parse("$backend/oauth/$provider/start?device_id=$deviceId")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            .onFailure { connectionMessage = "Could not open the authorization page." }
    }

    LaunchedEffect(Unit) { refreshStatus() }

    Column(
        Modifier.fillMaxWidth().background(Color(0xFF061522), RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF12D9FF), RoundedCornerShape(16.dp)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text("JARVIS ACCOUNT CONNECTIONS", color = Color(0xFF12D9FF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("Accounts authorize through official Google and Instagram pages. Tokens stay on the Cloudflare backend; they are not stored in this APK.", color = Color(0xFF91AEC3), fontSize = 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Instagram", color = Color(0xFFEAF8FF), modifier = Modifier.weight(1f), fontSize = 12.sp)
            Text(if (instagramConnected) "CONNECTED" else "NOT CONNECTED", color = if (instagramConnected) Color(0xFF00E6B0) else Color(0xFFFFC46B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Button(onClick = { openAuthorization("instagram") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (instagramConnected) "RECONNECT INSTAGRAM" else "CONNECT INSTAGRAM")
        }
        Divider(color = Color(0xFF12364B))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("YouTube / Google", color = Color(0xFFEAF8FF), modifier = Modifier.weight(1f), fontSize = 12.sp)
            Text(if (youtubeConnected) "CONNECTED" else "NOT CONNECTED", color = if (youtubeConnected) Color(0xFF00E6B0) else Color(0xFFFFC46B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Button(onClick = { openAuthorization("google") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (youtubeConnected) "RECONNECT YOUTUBE" else "CONNECT YOUTUBE")
        }
        OutlinedButton(onClick = { refreshStatus() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "CHECKING..." else "REFRESH CONNECTION STATUS")
        }
        Text(connectionMessage, color = Color(0xFF91AEC3), fontSize = 10.sp)
        Text("YouTube channel access currently requests read-only permission. Instagram access depends on the Meta app permissions and review status.", color = Color(0xFFFFC46B), fontSize = 10.sp)
    }
}
