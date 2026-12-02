package com.jarvisai.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    fun runVoiceCommand(raw: String): String? {
        val q = raw.lowercase(Locale.ROOT)
        return when {
            q.contains("back") || q.contains("पीछे") || q.contains("वापस") -> globalAction(GLOBAL_ACTION_BACK, "Going back")
            q.contains("home") || q.contains("होम स्क्रीन") || q.contains("होम पर") -> globalAction(GLOBAL_ACTION_HOME, "Going home")
            q.contains("recent") || q.contains("recent apps") || q.contains("हाल के ऐप") -> globalAction(GLOBAL_ACTION_RECENTS, "Opening recent apps")
            q.contains("notification") || q.contains("नोटिफिकेशन") -> globalAction(GLOBAL_ACTION_NOTIFICATIONS, "Opening notifications")
            q.contains("quick settings") || q.contains("क्विक सेटिंग") -> globalAction(GLOBAL_ACTION_QUICK_SETTINGS, "Opening quick settings")
            q.contains("swipe left") || q.contains("बाएं स्वाइप") || q.contains("बाईं तरफ स्वाइप") -> swipe(0.85f, 0.5f, 0.15f, 0.5f, "Swiping left")
            q.contains("swipe right") || q.contains("दाएं स्वाइप") || q.contains("दाईं तरफ स्वाइप") -> swipe(0.15f, 0.5f, 0.85f, 0.5f, "Swiping right")
            q.contains("swipe up") || q.contains("ऊपर स्वाइप") -> swipe(0.5f, 0.8f, 0.5f, 0.2f, "Swiping up")
            q.contains("swipe down") || q.contains("नीचे स्वाइप") -> swipe(0.5f, 0.2f, 0.5f, 0.8f, "Swiping down")
            q.contains("scroll down") || q.contains("नीचे स्क्रॉल") || q.contains("नीचे करो") -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "Scrolling down")
            q.contains("scroll up") || q.contains("ऊपर स्क्रॉल") || q.contains("ऊपर करो") -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "Scrolling up")
            q.contains("tap ") || q.contains("click ") || q.contains("पर टैप") || q.contains("दबाओ") -> tapTarget(raw)
            else -> null
        }
    }

    private fun globalAction(action: Int, message: String): String {
        performGlobalAction(action)
        return message
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, message: String): String {
        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(metrics.widthPixels * x1, metrics.heightPixels * y1)
            lineTo(metrics.widthPixels * x2, metrics.heightPixels * y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 350))
            .build()
        val accepted = dispatchGesture(gesture, null, null)
        return if (accepted) message else "Swipe could not be performed"
    }

    private fun scroll(action: Int, message: String): String {
        val root = rootInActiveWindow ?: return "Screen is not available for scrolling"
        val node = findScrollable(root)
        val ok = node?.performAction(action) == true
        root.recycle()
        return if (ok) message else "No scrollable area found"
    }

    private fun findScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findScrollable(child)
            if (found != null) return found
        }
        return null
    }

    private fun tapTarget(raw: String): String {
        val target = raw.lowercase(Locale.ROOT)
            .replace("tap", "").replace("click", "")
            .replace("पर टैप", "").replace("दबाओ", "").trim()
        val root = rootInActiveWindow ?: return "Screen is not available"
        val nodes = root.findAccessibilityNodeInfosByText(target)
        val node = nodes.firstOrNull { it.isClickable } ?: nodes.firstOrNull()
        val ok = node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        root.recycle()
        return if (ok) "Tapped $target" else "Couldn't find a tappable $target"
    }

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
            private set
    }
}
