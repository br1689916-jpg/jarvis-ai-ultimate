package com.jarvisai.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Only explicit allow-listed user phrases are accepted; AI prose is never executed here. */
    fun runVoiceCommand(raw: String): String? {
        val q = raw.lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")
        return when (q) {
            "back", "go back", "पीछे जाओ", "वापस जाओ", "पीछे" ->
                globalAction(GLOBAL_ACTION_BACK, "Back")
            "home", "go home", "होम स्क्रीन", "होम पर जाओ" ->
                globalAction(GLOBAL_ACTION_HOME, "Home")
            "recent", "recent apps", "हाल के ऐप", "हाल के ऐप खोलो" ->
                globalAction(GLOBAL_ACTION_RECENTS, "Recent apps")
            "notifications", "open notifications", "नोटिफिकेशन खोलो" ->
                globalAction(GLOBAL_ACTION_NOTIFICATIONS, "Notifications")
            "quick settings", "open quick settings", "क्विक सेटिंग खोलो" ->
                globalAction(GLOBAL_ACTION_QUICK_SETTINGS, "Quick settings")
            "swipe left", "बाएं स्वाइप", "बाईं तरफ स्वाइप" ->
                swipe(0.85f, 0.5f, 0.15f, 0.5f, "Swipe left")
            "swipe right", "दाएं स्वाइप", "दाईं तरफ स्वाइप" ->
                swipe(0.15f, 0.5f, 0.85f, 0.5f, "Swipe right")
            "swipe up", "ऊपर स्वाइप" -> swipe(0.5f, 0.8f, 0.5f, 0.2f, "Swipe up")
            "swipe down", "नीचे स्वाइप" -> swipe(0.5f, 0.2f, 0.5f, 0.8f, "Swipe down")
            "scroll down", "नीचे स्क्रॉल" ->
                scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "Scroll down")
            "scroll up", "ऊपर स्क्रॉल" ->
                scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "Scroll up")
            else -> if (q.startsWith("tap ") || q.startsWith("click ") ||
                q.startsWith("पर टैप ")) tapTarget(q) else null
        }
    }

    private fun globalAction(action: Int, message: String): String =
        if (performGlobalAction(action)) message else "$message action failed"

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, message: String): String {
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * x1, metrics.heightPixels * y1)
            lineTo(metrics.widthPixels * x2, metrics.heightPixels * y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 350)).build()
        return if (dispatchGesture(gesture, null, null)) "$message dispatched" else "$message action failed"
    }

    private fun scroll(action: Int, message: String): String {
        val root = rootInActiveWindow ?: return "Screen is not available"
        val target = try { findScrollable(root) } finally { root.recycle() }
            ?: return "No scrollable area found"
        return try {
            if (target.performAction(action)) "$message completed" else "$message failed"
        } finally { target.recycle() }
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return AccessibilityNodeInfo.obtain(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = try { findScrollable(child) } finally { child.recycle() }
            if (found != null) return found
        }
        return null
    }

    private fun tapTarget(raw: String): String {
        val target = raw.removePrefix("tap ").removePrefix("click ").removePrefix("पर टैप ").trim()
        if (target.isBlank()) return "Please specify what to tap"
        val sensitiveActions = listOf(
            "delete", "remove", "send", "pay", "payment", "purchase", "buy", "transfer",
            "uninstall", "logout", "log out", "clear", "factory reset",
            "डिलीट", "हटाओ", "भेजो", "भुगतान", "खरीद", "ट्रांसफर", "अनइंस्टॉल", "लॉगआउट", "मिटाओ"
        )
        if (sensitiveActions.any { target.contains(it) }) {
            return "For safety, JARVIS will not perform this sensitive action automatically. Please confirm it manually on screen."
        }
        val root = rootInActiveWindow ?: return "Screen is not available"
        val matches = try { root.findAccessibilityNodeInfosByText(target) } finally { root.recycle() }
        if (matches.isNullOrEmpty()) return "Couldn't find $target"
        return try {
            val clickable = matches.firstOrNull { it.isClickable && it.isVisibleToUser }
            if (clickable == null) "No clickable item named $target"
            else if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "Tapped $target"
            else "Tap action failed for $target"
        } finally { matches.forEach { it.recycle() } }
    }

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
            private set
    }
}
