package com.jarvisai.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    fun runVoiceCommand(raw: String): String? {
        val q = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        val normalized = q.removePrefix("please ").removePrefix("कृपया ")
        return when (normalized) {
            "back", "go back", "press back", "पीछे", "वापस", "वापस जाओ" -> globalAction(GLOBAL_ACTION_BACK, "Going back")
            "home", "go home", "home screen", "होम", "होम स्क्रीन", "होम पर जाओ" -> globalAction(GLOBAL_ACTION_HOME, "Going home")
            "recent", "recent apps", "open recent apps", "हाल के ऐप", "हाल के ऐप खोलो" -> globalAction(GLOBAL_ACTION_RECENTS, "Opening recent apps")
            "notifications", "open notifications", "notification panel", "नोटिफिकेशन", "नोटिफिकेशन खोलो" -> globalAction(GLOBAL_ACTION_NOTIFICATIONS, "Opening notifications")
            "quick settings", "open quick settings", "क्विक सेटिंग", "क्विक सेटिंग खोलो" -> globalAction(GLOBAL_ACTION_QUICK_SETTINGS, "Opening quick settings")
            "swipe left", "बाएं स्वाइप", "बाईं तरफ स्वाइप" -> swipe(0.85f, 0.5f, 0.15f, 0.5f, "Swiping left")
            "swipe right", "दाएं स्वाइप", "दाईं तरफ स्वाइप" -> swipe(0.15f, 0.5f, 0.85f, 0.5f, "Swiping right")
            "swipe up", "ऊपर स्वाइप" -> swipe(0.5f, 0.8f, 0.5f, 0.2f, "Swiping up")
            "swipe down", "नीचे स्वाइप" -> swipe(0.5f, 0.2f, 0.5f, 0.8f, "Swiping down")
            "scroll down", "नीचे स्क्रॉल" -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "Scrolling down")
            "scroll up", "ऊपर स्क्रॉल" -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "Scrolling up")
            else -> if (normalized.startsWith("tap ") || normalized.startsWith("click ") ||
                normalized.startsWith("पर टैप ") || normalized.endsWith(" दबाओ")) tapTarget(normalized) else null
        }
    }

    private fun globalAction(action: Int, message: String): String =
        if (performGlobalAction(action)) message else "Android could not perform this action"

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, message: String): String {
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * x1, metrics.heightPixels * y1)
            lineTo(metrics.widthPixels * x2, metrics.heightPixels * y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 350))
            .build()
        return if (dispatchGesture(gesture, null, null)) message else "Swipe could not be performed"
    }

    private fun scroll(action: Int, message: String): String {
        val root = rootInActiveWindow ?: return "Screen is not available for scrolling"
        val success = try { scrollTree(root, action) } finally { root.recycle() }
        return if (success) message else "No scrollable area found"
    }

    private fun scrollTree(node: AccessibilityNodeInfo, action: Int): Boolean {
        if (node.isScrollable) return node.performAction(action)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val didScroll = try { scrollTree(child, action) } finally { child.recycle() }
            if (didScroll) return true
        }
        return false
    }

    private fun tapTarget(command: String): String {
        val target = command.removePrefix("tap ").removePrefix("click ")
            .removePrefix("पर टैप ").removeSuffix(" दबाओ").trim()
        if (target.isBlank()) return "Please specify which visible button to tap"
        val sensitiveWords = listOf(
            "delete", "remove", "send", "pay", "payment", "purchase", "buy", "confirm",
            "call", "share", "install", "uninstall", "transfer", "submit", "allow", "accept",
            "डिलीट", "हटाओ", "भेज", "पेमेंट", "खरीद", "पुष्टि", "कॉल", "शेयर", "अनुमति", "स्वीकार"
        )
        if (sensitiveWords.any { target.contains(it, ignoreCase = true) }) {
            return "For safety, JARVIS will not tap sensitive actions. Please review and tap this yourself."
        }
        val root = rootInActiveWindow ?: return "Screen is not available"
        val matches = root.findAccessibilityNodeInfosByText(target)
        try {
            val clickable = matches.filter { it.isClickable && it.isEnabled }
            if (clickable.size > 1) return "More than one '$target' match found. Please be more specific"
            val selected = clickable.singleOrNull() ?: return "No unique clickable '$target' found"
            return if (selected.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "Tapped $target"
                else "Android rejected the tap on $target"
        } finally {
            matches.forEach { it.recycle() }
            root.recycle()
        }
    }

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
            private set
    }
}
