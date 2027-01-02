package com.jarvisai.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.openwakeword.OpenWakeWord
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow

class WakeWordService : Service() {
    private var detector: OpenWakeWord? = null
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var overlay: View? = null
    private var statusView: TextView? = null
    private var windowManager: WindowManager? = null
    private val main = Handler(Looper.getMainLooper())
    private var restartRunnable: Runnable? = null
    private var restartAttempts = 0
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var active = false
    private var speechLocale = "hi-IN"

    override fun onCreate() {
        super.onCreate()
        createChannel()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        speechLocale = try {
            if (SecureStore(this).get("voiceLanguage", "Hindi") == "English") "en-IN" else "hi-IN"
        } catch (_: Exception) { "hi-IN" }
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                tts?.language = Locale.forLanguageTag(speechLocale)
                tts?.setPitch(0.82f)
                tts?.setSpeechRate(0.92f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (active) main.postDelayed({ if (active) startDetector() }, 800)
                    }
                    override fun onError(utteranceId: String?) {
                        if (active) main.post { if (active) startDetector() }
                    }
                })
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        active = true
        isRunning = true
        running.value = true
        try {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                updateNotification("Microphone permission is required. Open JARVIS to enable it.")
                active = false
                isRunning = false
                running.value = false
                stopSelf()
                return START_NOT_STICKY
            }
            val n = notification("JARVIS background assistant is starting")
            if (Build.VERSION.SDK_INT >= 29) {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, n,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else startForeground(NOTIFICATION_ID, n)
            startDetector()
        } catch (e: Exception) {
            Log.e(TAG, "Could not start foreground microphone service", e)
            active = false
            isRunning = false
            running.value = false
            stopDetector()
            stopRecognizer()
            removeOverlay()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_STICKY
    }

    private fun startDetector() {
        if (!active || detector != null) return
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            updateNotification("Overlay permission is off. Background listening stopped. Enable overlay permission and start again.")
            stopEverything()
            return
        }
        try {
            // Preserve the classic always-visible overlay, while also supporting the
            // newer popup-only-after-wake behavior as a user-selectable setting.
            val showBeforeWake = SecureStore(this).get("overlay_before_wake", "false").toBoolean()
            if (showBeforeWake) showOverlay("JARVIS ready • Say Hey Jarvis or tap TALK")

            detector = OpenWakeWord.Builder(this)
                .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                .setThreshold(0.5f)
                .setDebounceMs(5000L)
                .build()
            detector?.start {
                main.post {
                    if (!active) return@post
                    restartAttempts = 0
                    restartRunnable?.let { main.removeCallbacks(it) }
                    restartRunnable = null
                    stopDetector()
                    showOverlay("Hey! I'm listening…")
                    updateNotification("Hey Jarvis detected • Listening")
                    startCommandRecognition()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Wake word startup failed", e)
            stopDetector()
            updateNotification("Wake word failed to start. Retrying automatically…")
            scheduleDetectorRestart()
        }
    }

    private fun scheduleDetectorRestart() {
        if (!active) return
        restartRunnable?.let { main.removeCallbacks(it) }
        val delay = (2_000L shl restartAttempts.coerceAtMost(5)).coerceAtMost(60_000L)
        restartAttempts = (restartAttempts + 1).coerceAtMost(6)
        val task = Runnable {
            restartRunnable = null
            if (active && detector == null) startDetector()
        }
        restartRunnable = task
        main.postDelayed(task, delay)
    }

    private fun showOverlay(message: String) {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return
        if (overlay != null) { statusView?.text = message; return }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 14, 20, 14)
            setBackgroundColor(Color.rgb(4, 22, 35))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.jarvis_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "JARVIS AI"
        }
        val logoParams = LinearLayout.LayoutParams(52, 52).apply { rightMargin = 12 }
        header.addView(logo, logoParams)
        val title = TextView(this).apply { text = "JARVIS AI"; textSize = 17f; setTextColor(Color.CYAN) }
        val close = Button(this).apply {
            text = "STOP"
            contentDescription = "Stop JARVIS background listening"
            setOnClickListener { stopEverything() }
        }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(close)
        statusView = TextView(this).apply { text = message; textSize = 14f; setTextColor(Color.WHITE); setPadding(0, 12, 0, 12) }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val talk = Button(this).apply { text = "TALK"; setOnClickListener { startCommandRecognition() } }
        val minimize = Button(this).apply {
            text = "MINIMIZE"
            setOnClickListener {
                val hidden = statusView?.visibility == View.VISIBLE
                statusView?.visibility = if (hidden) View.GONE else View.VISIBLE
                talk.visibility = if (hidden) View.GONE else View.VISIBLE
                text = if (hidden) "EXPAND" else "MINIMIZE"
            }
        }
        controls.addView(talk, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(minimize, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)
        root.addView(statusView)
        root.addView(controls)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 16; y = 170 }

        var x0 = 0; var y0 = 0; var rawX = 0f; var rawY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { x0 = params.x; y0 = params.y; rawX = event.rawX; rawY = event.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    params.x = x0 - (event.rawX - rawX).toInt()
                    params.y = y0 + (event.rawY - rawY).toInt()
                    try { windowManager?.updateViewLayout(root, params) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }
        try { windowManager?.addView(root, params); overlay = root }
        catch (e: Exception) { Log.e(TAG, "Could not show floating assistant", e) }
    }

    private fun startCommandRecognition() {
        if (!active) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusView?.text = "Speech recognition unavailable on this device."
            main.postDelayed({ startDetector() }, 2500)
            return
        }
        stopRecognizer()
        statusView?.text = "Listening… बोलिए"
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) { statusView?.text = "Listening… बोलिए" }
                    override fun onBeginningOfSpeech() { statusView?.text = "I'm hearing you…" }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { statusView?.text = "Thinking…" }
                    override fun onError(error: Int) {
                        if (!active) return
                        stopRecognizer()
                        statusView?.text = "Couldn't hear that. Tap TALK to retry."
                        main.postDelayed({ startDetector() }, 2500)
                    }
                    override fun onResults(results: android.os.Bundle?) {
                        if (!active) return
                        val query = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        stopRecognizer()
                        if (query.isBlank()) { statusView?.text = "No speech detected."; main.postDelayed({ startDetector() }, 1800); return }
                        statusView?.text = "You: " + query + "\nThinking…"
                        askAi(query)
                    }
                    override fun onPartialResults(partialResults: android.os.Bundle?) {}
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })
                val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLocale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLocale)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                startListening(speechIntent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Speech recognition failed", e)
            statusView?.text = "Voice input unavailable. Tap TALK to retry."
            main.postDelayed({ startDetector() }, 2500)
        }
    }

    private fun handleDeviceCommand(raw: String): Boolean {
        val q = raw.lowercase(Locale.ROOT).trim()
        val openWords = listOf(
            "open", "launch", "start", "kholo", "khol do", "kholna", "chalao",
            "खोलो", "खोल दो", "खोलना", "खोलिए", "चालू करो", "चलाओ", "ओपन"
        )
        // Accept both direct play requests and compound commands such as
        // "open YouTube and play song of Arijit Singh of Hamari Adhuri Kahani".
        // YouTube controls the final playback UI; JARVIS opens the matching search.
        val compoundYouTubePlay = Regex(
            """(?i)^(?:open\s+)?youtube(?:\s+and)?\s+(?:play|search)(?:\s+(?:the\s+)?song)?(?:\s+of)?\s+(.+)$"""
        ).find(q)?.groupValues?.getOrNull(1)?.trim()
        val playQuery = compoundYouTubePlay ?: when {
            q.startsWith("play ") -> q.removePrefix("play ")
            q.startsWith("youtube par ") -> q.removePrefix("youtube par ")
            q.startsWith("youtube pe ") -> q.removePrefix("youtube pe ")
            q.startsWith("गाना चलाओ ") -> q.removePrefix("गाना चलाओ ")
            q.startsWith("गाना बजाओ ") -> q.removePrefix("गाना बजाओ ")
            else -> ""
        }.removeSuffix(" on youtube").removeSuffix(" youtube par").removeSuffix(" chalao").removeSuffix(" चलाओ").trim()
        if (playQuery.isNotBlank() && playQuery != "youtube") {
            try {
                val searchUri = android.net.Uri.parse(
                    "https://www.youtube.com/results?search_query=" + android.net.Uri.encode(playQuery)
                )
                val youtubeIntent = Intent(Intent.ACTION_VIEW, searchUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .setPackage("com.google.android.youtube")
                val browserFallback = Intent(Intent.ACTION_VIEW, searchUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(youtubeIntent)
                } catch (_: Exception) {
                    startActivity(browserFallback)
                }
                statusView?.text = "Opened YouTube search for: $playQuery. Select the matching result to play."
                tts?.speak("YouTube par $playQuery search kar raha hoon. Sahi result select karke play karein.", TextToSpeech.QUEUE_FLUSH, null, "jarvis-youtube-search")
                main.postDelayed({ if (active) startDetector() }, 1800)
                return true
            } catch (e: Exception) {
                statusView?.text = "Could not open YouTube search"
                main.postDelayed({ if (active) startDetector() }, 1800)
                return true
            }
        }
        data class AppTarget(val aliases: List<String>, val packageName: String, val fallbackUrl: String = "")
        val apps = listOf(
            AppTarget(listOf("instagram", "इंस्टाग्राम"), "com.instagram.android", "https://www.instagram.com"),
            AppTarget(listOf("youtube", "you tube", "यूट्यूब"), "com.google.android.youtube", "https://www.youtube.com"),
            AppTarget(listOf("whatsapp", "व्हाट्सएप", "व्हाट्सऐप"), "com.whatsapp", "https://www.whatsapp.com/android"),
            AppTarget(listOf("chrome", "क्रोम", "browser", "ब्राउज़र"), "com.android.chrome", "https://www.google.com"),
            AppTarget(listOf("camera", "कैमरा"), "com.android.camera"),
            AppTarget(listOf("maps", "google maps", "मैप", "गूगल मैप"), "com.google.android.apps.maps", "https://maps.google.com"),
            AppTarget(listOf("gmail", "जीमेल", "email", "ईमेल"), "com.google.android.gm", "https://mail.google.com"),
            AppTarget(listOf("photos", "google photos", "फोटो", "गूगल फोटो"), "com.google.android.apps.photos", "https://photos.google.com"),
            AppTarget(listOf("phone", "dialer", "कॉल", "फोन"), "com.google.android.dialer"),
            AppTarget(listOf("contacts", "कॉन्टैक्ट", "संपर्क"), "com.google.android.contacts"),
            AppTarget(listOf("messages", "message", "sms", "मैसेज", "संदेश"), "com.google.android.apps.messaging"),
            AppTarget(listOf("calendar", "कैलेंडर"), "com.google.android.calendar"),
            AppTarget(listOf("settings", "सेटिंग", "सेटिंग्स"), "com.android.settings"),
            AppTarget(listOf("play store", "playstore", "प्ले स्टोर"), "com.android.vending"),
            AppTarget(listOf("facebook", "फेसबुक"), "com.facebook.katana", "https://www.facebook.com"),
            AppTarget(listOf("telegram", "टेलीग्राम"), "org.telegram.messenger", "https://telegram.org"),
            AppTarget(listOf("spotify", "स्पॉटिफाई"), "com.spotify.music", "https://open.spotify.com"),
            AppTarget(listOf("snapchat", "स्नैपचैट"), "com.snapchat.android", "https://www.snapchat.com")
        )
        if (openWords.any { q.contains(it) }) {
            val app = apps.firstOrNull { target -> target.aliases.any { q.contains(it) } }
            if (app != null) {
                try {
                    val launch = packageManager.getLaunchIntentForPackage(app.packageName)
                    val intent = launch ?: if (app.fallbackUrl.isNotBlank())
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(app.fallbackUrl)) else null
                    if (intent == null) {
                        statusView?.text = "App not installed: " + app.aliases.first()
                        tts?.speak("यह ऐप आपके फोन में इंस्टॉल नहीं है।", TextToSpeech.QUEUE_FLUSH, null, "jarvis-not-installed")
                    } else {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                        statusView?.text = "Opening " + app.aliases.first()
                        // If the user chained a safe screen command, forward it after the app has time to render.
                        val alias = app.aliases.firstOrNull { q.contains(it) }
                        val task = alias?.let { matched ->
                            val afterApp = q.substring(q.indexOf(matched) + matched.length)
                            afterApp.replaceFirst(Regex("^\\s*(?:and|then|aur|phir|और|फिर)\\s*"), "").trim()
                        }.orEmpty()
                        if (task.isNotBlank()) {
                            main.postDelayed({
                                if (!active) return@postDelayed
                                val result = JarvisAccessibilityService.instance?.runVoiceCommand(task)
                                val message = result ?: "App opened. For screen actions, say a visible button name to tap, or 'type' after focusing a normal text field."
                                statusView?.text = message
                                tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis-follow-up-action")
                                main.postDelayed({ if (active) startDetector() }, 1800)
                            }, 2200)
                            return true
                        }
                    }
                } catch (e: Exception) {
                    statusView?.text = "Could not open " + app.aliases.first()
                }
                main.postDelayed({ if (active) startDetector() }, 1800)
                return true
            }

            // Fall back to the launcher list so apps outside the built-in aliases can open too.
            val targetText = openWords.fold(q) { text, word -> text.replace(word, " ") }
                .replace(Regex("\\s+"), " ").trim()
            if (targetText.length >= 3) {
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val matchedPackages = packageManager.queryIntentActivities(launcherIntent, 0)
                    .filter { info ->
                        val label = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT).trim()
                        label.length >= 3 && (targetText.contains(label) || label.contains(targetText))
                    }
                    .mapNotNull { it.activityInfo?.packageName }
                    .distinct()
                if (matchedPackages.size == 1) {
                    val launchIntent = packageManager.getLaunchIntentForPackage(matchedPackages.first())
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(launchIntent)
                        statusView?.text = "Opening installed app"
                        main.postDelayed({ if (active) startDetector() }, 1800)
                        return true
                    }
                } else if (matchedPackages.size > 1) {
                    statusView?.text = "More than one app matches. Please say its full name."
                    tts?.speak("एक से अधिक ऐप मिले। कृपया पूरा नाम बोलें।", TextToSpeech.QUEUE_FLUSH, null, "jarvis-app-ambiguous")
                    main.postDelayed({ if (active) startDetector() }, 1800)
                    return true
                }
            }
        }
        val actionResult = JarvisAccessibilityService.instance?.runVoiceCommand(raw)
        if (actionResult != null) {
            statusView?.text = actionResult
            tts?.speak(actionResult, TextToSpeech.QUEUE_FLUSH, null, "jarvis-device-action")
            main.postDelayed({ startDetector() }, 1800)
            return true
        }
        return false
    }

    private fun askAi(query: String) {
        if (!active) return
        if (handleDeviceCommand(query)) return
        worker.execute {
            val store = SecureStore(this)
            val provider = store.get("provider", "Gemini")
            val history = ChatHistory.load(store)
            val answer = AiEngine.chat(
                provider,
                store.get("apiKey_$provider", store.get("apiKey", "")),
                store.get("model_$provider", if (provider == "Gemini") store.get("model", "gemini-3.8-flash") else defaultModelFor(provider)),
                store.get("endpoint_$provider", store.get("endpoint", "")),
                history, PersonalMemory.enrichPrompt(store, query)
            )
            ChatHistory.save(store, history + ChatLine("YOU", query) + ChatLine("JARVIS", answer))
            main.post {
                if (!active) return@post
                statusView?.text = answer
                if (answer.startsWith("ERROR:")) {
                    tts?.speak("API settings check kijiye.", TextToSpeech.QUEUE_FLUSH, null, "jarvis-error")
                    main.postDelayed({ startDetector() }, 2500)
                } else {
                    updateNotification("JARVIS is speaking")
                    tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "jarvis-answer")
                }
            }
        }
    }

    private fun defaultModelFor(provider: String): String = when (provider) {
        "Gemini" -> "gemini-3.8-flash"
        "OpenAI" -> "gpt-4o-mini"
        "Claude" -> "claude-3-5-haiku-latest"
        "Groq" -> "openai/gpt-oss-120b"
        "OpenRouter" -> "openai/gpt-4o-mini"
        "DeepSeek" -> "deepseek-chat"
        else -> "your-model-name"
    }

    private fun stopRecognizer() {
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
    }

    private fun stopDetector() {
        try { detector?.stop(); detector?.release() } catch (e: Exception) { Log.w(TAG, "Stop detector", e) }
        detector = null
    }

    private fun removeOverlay() {
        try { overlay?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        overlay = null
        statusView = null
    }

    private fun stopEverything() {
        active = false
        isRunning = false
        running.value = false
        restartRunnable?.let { main.removeCallbacks(it) }
        restartRunnable = null
        main.removeCallbacksAndMessages(null)
        stopDetector()
        stopRecognizer()
        removeOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateNotification(text: String) {
        try { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text)) } catch (_: Exception) {}
    }

    private fun notification(text: String): Notification {
        val open = Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP }
        val pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = Intent(this, WakeWordService::class.java).setAction(ACTION_STOP)
        val stopPi = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS AI").setContentText(text)
            .setContentIntent(pi)
            .addAction(android.R.drawable.ic_media_pause, "Stop listening", stopPi)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS Wake Word", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        active = false
        isRunning = false
        running.value = false
        main.removeCallbacksAndMessages(null)
        stopDetector()
        stopRecognizer()
        removeOverlay()
        tts?.shutdown()
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.jarvisai.assistant.WAKE_START"
        const val ACTION_STOP = "com.jarvisai.assistant.WAKE_STOP"
        @Volatile var isRunning: Boolean = false
            private set
        val running = MutableStateFlow(false)
        private const val TAG = "WakeWordService"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 4107
    }
}
