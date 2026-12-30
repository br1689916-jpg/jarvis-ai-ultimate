package com.jarvisai.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.media.AudioManager
import android.hardware.camera2.CameraManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import java.net.URLEncoder
import java.util.Locale

/** Exact spoken shortcuts. Reminders reuse the app's single ReminderManager. */
object VoiceFeatureActions {
    /** Returns a task and delay for explicit spoken reminder phrases. */
    fun parseReminder(raw: String): Pair<String, Long>? {
        val input = raw.trim()
        val patterns = listOf(
            Regex("(?i)^remind me to (.+?) in (\\d+)\\s*(minutes?|mins?|hours?|hrs?|days?)$"),
            Regex("(?i)^remind me (.+?) after (\\d+)\\s*(minutes?|mins?|hours?|hrs?|days?)$"),
            Regex("(?i)^mujhe (.+?) yaad dilana (\\d+)\\s*(minute|minutes|ghante|hours|din|days?) baad$"),
            Regex("(?i)^(.+?) yaad dilana (\\d+)\\s*(minute|minutes|ghante|hours|din|days?) baad$"),
            Regex("^मुझे (.+?) याद दिलाना (\\d+)\\s*(मिनट|मिनटों|घंटे|दिन) बाद$")
        )
        for ((index, pattern) in patterns.withIndex()) {
            val match = pattern.matchEntire(input) ?: continue
            val task = match.groupValues[1].trim().take(160)
            val amount = match.groupValues[2].toLongOrNull() ?: return null
            val unit = match.groupValues[3].lowercase(Locale.ROOT)
            val minutes = when {
                unit.startsWith("hour") || unit.startsWith("hr") || unit == "ghante" || unit == "घंटे" -> amount * 60L
                unit.startsWith("day") || unit == "din" || unit == "दिन" -> amount * 1440L
                else -> amount
            }
            if (task.isBlank() || minutes !in 1L..525600L) return null
            return task to minutes
        }
        return null
    }

    /** Explicit flashlight commands; null means this is not a flashlight request. */
    fun parseFlashlightCommand(raw: String): Boolean? {
        val command = raw.trim().lowercase(Locale.ROOT)
            .replace(Regex("[.!?,।]+$"), "").trim()
        return when (command) {
            "flashlight on", "turn flashlight on", "torch on", "turn torch on",
            "flash on", "टॉर्च चालू", "टॉर्च चालू करो", "फ्लैशलाइट चालू करो",
            "टॉर्च ऑन करो", "लाइट चालू करो" -> true
            "flashlight off", "turn flashlight off", "torch off", "turn torch off",
            "flash off", "टॉर्च बंद", "टॉर्च बंद करो", "फ्लैशलाइट बंद करो",
            "टॉर्च ऑफ करो", "लाइट बंद करो" -> false
            else -> null
        }
    }

    fun handle(context: Context, store: SecureStore, raw: String): String? {
        val q = raw.trim()
        val lower = q.lowercase(Locale.ROOT)
        if (lower in setOf("read notifications", "read my notifications", "notification summary",
                "notifications read karo", "notification padho", "मेरे नोटिफिकेशन पढ़ो", "नोटिफिकेशन पढ़ो")) {
            return if (NotificationDigestService.isEnabled(context)) NotificationDigestService.digest(context)
            else NotificationDigestService.openSettings(context)
        }
        CalendarAgendaReader.parseRange(q)?.let { range -> return CalendarAgendaReader.read(context, range) }
        HomeAssistantClient.handle(context, store, q)?.let { return it }
        StarkRoutineEngine.handle(context, store, q)?.let { return it }
        val affection = lower.replace(Regex("[.!?,।❤️💕]+"), "").trim()
        if (affection in setOf("i love you", "love you", "i love u", "luv u",
                "आई लव यू", "मैं तुमसे प्यार करता हूं", "मैं तुमसे प्यार करती हूं",
                "मुझे तुमसे प्यार है", "तुमसे प्यार है")) {
            return "I love you too! ❤️ Main hamesha tumhara supportive JARVIS dost hoon."
        }
        // Use Android's CameraManager torch API; no camera image is captured.
        val flashlightAction = parseFlashlightCommand(q)
        if (flashlightAction != null) {
            return try {
                val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val torchCameraId = cameraManager.cameraIdList.firstOrNull { id ->
                    cameraManager.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: return "This phone does not expose a controllable camera flashlight."
                cameraManager.setTorchMode(torchCameraId, flashlightAction)
                if (flashlightAction) "Flashlight turned on." else "Flashlight turned off."
            } catch (_: SecurityException) {
                "Please allow JARVIS camera permission to control the flashlight."
            } catch (_: Exception) {
                "Android could not change the flashlight state."
            }
        }

        // Stark-inspired media volume control through Android's supported AudioManager API.
        val volumeAction = when {
            listOf("volume up", "increase volume", "turn volume up", "louder", "आवाज बढ़ाओ", "वॉल्यूम बढ़ाओ", "आवाज तेज करो").any { lower == it } -> AudioManager.ADJUST_RAISE
            listOf("volume down", "decrease volume", "turn volume down", "quieter", "आवाज कम करो", "वॉल्यूम कम करो", "आवाज धीमी करो").any { lower == it } -> AudioManager.ADJUST_LOWER
            listOf("mute", "mute volume", "mute sound", "आवाज बंद करो", "वॉल्यूम म्यूट करो").any { lower == it } -> AudioManager.ADJUST_MUTE
            listOf("unmute", "unmute volume", "sound on", "आवाज चालू करो", "वॉल्यूम अनम्यूट करो").any { lower == it } -> AudioManager.ADJUST_UNMUTE
            else -> null
        }
        if (volumeAction != null) {
            return try {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, volumeAction, AudioManager.FLAG_SHOW_UI)
                when (volumeAction) {
                    AudioManager.ADJUST_RAISE -> "Media volume increased."
                    AudioManager.ADJUST_LOWER -> "Media volume decreased."
                    AudioManager.ADJUST_MUTE -> "Media volume muted."
                    else -> "Media volume unmuted."
                }
            } catch (_: Exception) {
                "Android could not change media volume."
            }
        }

        // Protected Android connectivity controls are exposed through Quick Settings.
        // Android 10+ blocks ordinary apps from silently changing Wi-Fi/mobile data,
        // and airplane mode/hotspot require privileged system access.
        val controlTarget = when {
            listOf("mobile data", "cellular data", "internet data", "मोबाइल डेटा", "मोबाइल डाटा", "डेटा").any { lower.contains(it) } -> "Mobile Data"
            listOf("wi-fi", "wifi", "वाइफाइ", "वाईफाई", "वाई फाई").any { lower.contains(it) } -> "Wi-Fi"
            listOf("hotspot", "hot spot", "हॉटस्पॉट", "हॉट स्पॉट").any { lower.contains(it) } -> "Hotspot"
            listOf("airplane mode", "flight mode", "एयरप्लेन मोड", "फ्लाइट मोड").any { lower.contains(it) } -> "Airplane mode"
            listOf("bluetooth", "ब्लूटूथ").any { lower.contains(it) } -> "Bluetooth"
            listOf("do not disturb", "dnd", "disturb mode", "डू नॉट डिस्टर्ब", "परेशान मत करो").any { lower.contains(it) } -> "Do Not Disturb"
            listOf("auto rotate", "screen rotation", "rotation lock", "ऑटो रोटेट", "स्क्रीन घुमाना").any { lower.contains(it) } -> "Auto-rotate"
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
        // Stark-inspired hands-free phone actions. Android opens the system UI;
        // the user reviews and confirms the alarm, timer or calendar event.
        val alarmMatch = Regex(
            "(?i)^(?:(?:set|create)\\s+alarm(?:\\s+for)?|alarm\\s+lagao|alarm\\s+set\\s+karo)\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$"
        ).matchEntire(q)
        if (alarmMatch != null) {
            var hour = alarmMatch.groupValues[1].toIntOrNull() ?: return "Please say a valid alarm time."
            val minute = alarmMatch.groupValues[2].ifBlank { "0" }.toIntOrNull() ?: return "Please say a valid alarm time."
            val meridiem = alarmMatch.groupValues[3].lowercase(Locale.ROOT)
            if (hour !in 1..12 || minute !in 0..59) return "Please say a valid alarm time."
            if (meridiem == "pm" && hour < 12) hour += 12
            if (meridiem == "am" && hour == 12) hour = 0
            return try {
                context.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, "JARVIS alarm")
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Clock app opened with your alarm time. Please review and save it."
            } catch (_: Exception) { "No compatible Clock app is available to set this alarm." }
        }

        val timerMatch = Regex(
            "(?i)^(?:(?:set\\s+)?timer(?:\\s+for)?|timer\\s+lagao)\\s+(\\d+)\\s*(seconds?|minutes?|hours?)$"
        ).matchEntire(q)
        if (timerMatch != null) {
            val amount = timerMatch.groupValues[1].toIntOrNull() ?: return "Please say a valid timer duration."
            val unit = timerMatch.groupValues[2].lowercase(Locale.ROOT)
            val seconds = when {
                unit.startsWith("hour") -> amount * 3600
                unit.startsWith("minute") -> amount * 60
                else -> amount
            }
            if (seconds !in 1..86400) return "Timer duration must be between 1 second and 24 hours."
            return try {
                context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, "JARVIS timer")
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Clock app opened with your timer. Please review and start it."
            } catch (_: Exception) { "No compatible Clock app is available to set a timer." }
        }

        val calendarMatch = Regex(
            "(?i)^(?:create|add|schedule)\\s+(?:a\\s+)?(?:calendar\\s+)?event(?:\\s+titled)?\\s+(.+)$"
        ).matchEntire(q)
        if (calendarMatch != null) {
            val title = calendarMatch.groupValues[1].trim().take(120)
            if (title.isBlank()) return "Please say the calendar event title."
            return try {
                context.startActivity(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, title)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Calendar opened with a draft event: $title. Add the date and time, then save it."
            } catch (_: Exception) { "No compatible Calendar app is available." }
        }

        val directionsMatch = Regex("(?i)^(?:navigate|directions|route)\\s+to\\s+(.+)$").matchEntire(q)
        if (directionsMatch != null) {
            val destination = directionsMatch.groupValues[1].trim()
            if (destination.isNotBlank()) {
                val encoded = URLEncoder.encode(destination, "UTF-8")
                return try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Opening navigation to $destination."
                } catch (_: Exception) { "No compatible navigation app is available." }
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

        // Launch explicitly requested installed apps through Android's package manager.
        val appShortcuts = listOf(
            Triple("whatsapp", "com.whatsapp", listOf("whatsapp", "व्हाट्सएप")),
            Triple("instagram", "com.instagram.android", listOf("instagram", "इंस्टाग्राम")),
            Triple("youtube", "com.google.android.youtube", listOf("youtube", "यूट्यूब")),
            Triple("chrome", "com.android.chrome", listOf("chrome", "क्रोम")),
            Triple("maps", "com.google.android.apps.maps", listOf("maps", "google maps", "मैप्स", "गूगल मैप्स")),
            Triple("gmail", "com.google.android.gm", listOf("gmail", "जीमेल")),
            Triple("photos", "com.google.android.apps.photos", listOf("photos", "google photos", "गूगल फोटो")),
            Triple("calendar", "com.google.android.calendar", listOf("calendar", "कैलेंडर")),
            Triple("settings", "com.android.settings", listOf("settings", "सेटिंग", "सेटिंग्स")),
            Triple("telegram", "org.telegram.messenger", listOf("telegram", "टेलीग्राम")),
            Triple("spotify", "com.spotify.music", listOf("spotify", "स्पॉटिफाई")),
            Triple("snapchat", "com.snapchat.android", listOf("snapchat", "स्नैपचैट")),
            Triple("phone", "com.google.android.dialer", listOf("phone", "dialer", "फोन")),
            Triple("messages", "com.google.android.apps.messaging", listOf("messages", "messaging", "मैसेज"))
        )
        val requestedApp = appShortcuts.firstOrNull { (_, _, aliases) ->
            aliases.any { alias ->
                lower == "open $alias" || lower == "launch $alias" || lower == "start $alias" ||
                    lower == "$alias kholo" || lower == "$alias खोलो" ||
                    lower == "खोलो $alias" || lower == "ओपन $alias"
            }
        }
        if (requestedApp != null) {
            val (label, packageName) = requestedApp
            val launch = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return "$label app is not installed or does not expose a launch screen."
            return try {
                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Opening $label."
            } catch (_: Exception) {
                "Android could not open $label."
            }
        }

        // Restore direct voice shortcuts to common Google services.
        val googleServices = listOf(
            listOf("google maps", "maps kholo", "गूगल मैप", "गूगल मैप्स") to "https://maps.google.com/",
            listOf("google drive", "drive kholo", "गूगल ड्राइव") to "https://drive.google.com/",
            listOf("gmail", "जीमेल", "gmail kholo") to "https://mail.google.com/",
            listOf("google photos", "photos kholo", "गूगल फोटो") to "https://photos.google.com/",
            listOf("google docs", "docs kholo", "गूगल डॉक्स") to "https://docs.google.com/",
            listOf("google sheets", "sheets kholo", "गूगल शीट्स") to "https://sheets.google.com/",
            listOf("google translate", "translate kholo", "गूगल ट्रांसलेट") to "https://translate.google.com/",
            listOf("google calendar", "calendar kholo", "गूगल कैलेंडर") to "https://calendar.google.com/",
            listOf("google meet", "meet kholo", "गूगल मीट") to "https://meet.google.com/",
            listOf("google play store", "play store kholo", "प्ले स्टोर खोलो") to "https://play.google.com/store"
        )
        val googleService = googleServices.firstOrNull { (phrases, _) ->
            phrases.any { phrase -> lower == phrase || lower == "open $phrase" || lower == "खोलो $phrase" }
        }
        if (googleService != null) {
            val uri = Uri.parse(googleService.second)
            return try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Google service opened: ${uri.host}"
            } catch (_: Exception) {
                "यह Google service खोलने के लिए browser या संबंधित app उपलब्ध नहीं है।"
            }
        }

        // Open an explicit user-provided HTTP(S) URL in the installed browser.
        val explicitLink = Regex(
            "(?i)^(?:open|visit|go to|open link|open url|link kholo|website kholo|लिंक खोलो|वेबसाइट खोलो)\\s*:?\\s*(https?://\\S+|www\\.\\S+|[a-z0-9.-]+\\.[a-z]{2,}(?:/\\S*)?)$"
        ).find(q)?.groupValues?.getOrNull(1)
        val directLink = explicitLink ?: q.takeIf {
            Regex("(?i)^(https?://|www\\.)\\S+$").matches(it) ||
                Regex("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(?:/\\S*)?$").matches(it)
        }
        if (directLink != null) {
            val normalized = when {
                directLink.startsWith("https://", true) || directLink.startsWith("http://", true) -> directLink
                else -> "https://$directLink"
            }
            val uri = runCatching { Uri.parse(normalized) }.getOrNull()
            if (uri == null || uri.host.isNullOrBlank() ||
                (uri.scheme != "https" && uri.scheme != "http") ||
                !uri.userInfo.isNullOrBlank()) {
                return "यह लिंक सही नहीं है। कृपया पूरा URL दोबारा भेजें।"
            }
            return try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "लिंक खोल दिया: ${uri.host}"
            } catch (_: Exception) {
                "इस लिंक को खोलने के लिए फोन में browser उपलब्ध नहीं है।"
            }
        }

        val googlePrefixes = listOf(
            "google par ", "google pe ", "search google for ", "search on google ",
            "गूगल पर ", "गूगल में ", "google me "
        )
        val googlePrefix = googlePrefixes.firstOrNull { lower.startsWith(it) }
        if (googlePrefix != null) {
            val query = q.substring(googlePrefix.length).trim()
            if (query.isNotBlank()) {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val searchUri = Uri.parse("https://www.google.com/search?q=$encoded")
                return try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, searchUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Google पर खोज खोली: $query"
                } catch (_: Exception) {
                    "Google search खोलने के लिए browser उपलब्ध नहीं है।"
                }
            }
        }
        return null
    }
}
