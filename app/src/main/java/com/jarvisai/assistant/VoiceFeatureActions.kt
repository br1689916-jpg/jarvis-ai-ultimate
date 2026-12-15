package com.jarvisai.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder
import java.util.Locale

/** Exact spoken shortcuts. Reminders reuse the app's single ReminderManager. */
object VoiceFeatureActions {
    fun handle(context: Context, store: SecureStore, raw: String): String? {
        val q = raw.trim()
        val lower = q.lowercase(Locale.ROOT)
        // Protected Android connectivity controls are exposed through Quick Settings.
        // Android 10+ blocks ordinary apps from silently changing Wi-Fi/mobile data,
        // and airplane mode/hotspot require privileged system access.
        val controlTarget = when {
            listOf("mobile data", "cellular data", "internet data", "मोबाइल डेटा", "मोबाइल डाटा", "डेटा").any { lower.contains(it) } -> "Mobile Data"
            listOf("wi-fi", "wifi", "वाइफाइ", "वाईफाई", "वाई फाई").any { lower.contains(it) } -> "Wi-Fi"
            listOf("hotspot", "hot spot", "हॉटस्पॉट", "हॉट स्पॉट").any { lower.contains(it) } -> "Hotspot"
            listOf("airplane mode", "flight mode", "एयरप्लेन मोड", "फ्लाइट मोड").any { lower.contains(it) } -> "Airplane mode"
            else -> null
        }
        val asksToToggle = listOf(
            "turn on", "turn off", "switch on", "switch off", "enable", "disable",
            "on karo", "off karo", "chalu karo", "band karo", "चालू करो", "बंद करो",
            "ऑन करो", "ऑफ करो", "चालू", "बंद"
        ).any { lower.contains(it) } || Regex("\\b(on|off)\\b").containsMatchIn(lower)
        if (controlTarget != null && asksToToggle) {
            val service = JarvisAccessibilityService.instance
            return if (service != null) {
                val opened = service.runVoiceCommand("quick settings")
                if (opened != null) {
                    "Quick Settings opened. Tap the $controlTarget tile to change it. Android requires a user-confirmed tile tap for this protected setting."
                } else {
                    "Could not open Quick Settings. Please open the notification shade and tap $controlTarget."
                }
            } else {
                "Please enable JARVIS Accessibility permission, then say this command again. Android does not allow JARVIS to change $controlTarget silently."
            }
        }
        val cameraPhrases = listOf(
            "open lens", "open camera lens", "open camera", "take a photo", "scan text", "read text with camera",
            "lens kholo", "लेंस खोलो", "लेंस", "स्कैनर खोलो", "कैमरा से टेक्स्ट पढ़ो", "लिखा हुआ पढ़ो",
            "कैमरा खोलो", "फोटो खींचो", "कैमरा से फोटो लो"
        )
        if (cameraPhrases.any { lower == it }) {
            context.startActivity(Intent(context, CameraOcrActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "JARVIS Lens opened. Take a photo to read and solve the page."
        }
        val imageIntent = listOf("image", "images", "photo", "picture", "pics", "tasveer", "तस्वीर", "फोटो", "चित्र", "इमेज")
            .any { lower.contains(it) }
        val imageRequest = listOf(
            "bhejo", "bhej", "dikhao", "dikha", "show", "send", "find", "search", "give",
            "chahiye", "want", "do", "mujhe", "भेजो", "भेज", "दिखाओ", "दिखा", "चाहिए", "दो"
        ).any { lower.contains(it) } ||
            listOf(
                "ka image", "ki image", "का इमेज", "की इमेज", "का फोटो", "की फोटो",
                "image of", "image for", "photo of", "photo for", "picture of", "picture for",
                "bike image", "car image", "person image", "place image", "animal image"
            ).any { lower.contains(it) }
        if (imageIntent && imageRequest) {
            val clean = q.replace(
                Regex("(?i)\\b(please|send me|show me|find|search|give|mujhe|me|bhej do|bhejo|bhej|dikha do|dikhao|dikha|chahiye|image|images|photo|photos|picture|pictures|pics|tasveer|of|for|the|a|an|ki|ka|ke)\\b"),
                " "
            ).replace(Regex("\\s+"), " ").trim().ifBlank { q }
            context.startActivity(Intent(context, ImageSearchActivity::class.java)
                .putExtra(ImageSearchActivity.EXTRA_QUERY, clean)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Opening real image search for $clean."
        }
        val youtubePrefixes = listOf(
            "play song ", "play ", "search youtube for ", "youtube par ",
            "यूट्यूब पर ", "गाना चलाओ ", "गाना बजाओ "
        )
        val youtubePrefix = youtubePrefixes.firstOrNull { lower.startsWith(it) }
        if (youtubePrefix != null) {
            val query = q.substring(youtubePrefix.length).trim()
            if (query.isNotBlank()) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                context.startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "YouTube search opened for: $query. Select a result to play."
            }
        }
        val reminderPatterns = listOf(
            Regex("(?i)^remind me to (.+) in (\\d+) minutes?$"),
            Regex("(?i)^remind me to (.+) in (\\d+) hours?$"),
            Regex("(?i)^(.+?) yaad dilana (\\d+) minute baad$"),
            Regex("^(.+?) याद दिलाना (\\d+) मिनट बाद$")
        )
        reminderPatterns.forEachIndexed { index, pattern ->
            val match = pattern.matchEntire(q) ?: return@forEachIndexed
            val title = match.groupValues[1].trim()
            val amount = match.groupValues[2].toLongOrNull() ?: return "Please say a valid reminder time."
            val minutes = if (index == 1) amount * 60L else amount
            if (minutes !in 1L..525600 || title.isBlank()) return "Reminder time must be between 1 minute and 365 days."
            return try {
                ReminderManager.schedule(context, store, title, minutes)
                "Reminder set for $title in $minutes minutes."
            } catch (e: Exception) {
                "Could not save reminder: " + (e.message ?: "please try again")
            }
        }
        return null
    }
}
