package com.jarvisai.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class JarvisAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    fun runVoiceCommand(raw: String): String? {
        // Explicit "type ..." commands only fill the currently focused, non-sensitive text field.
        // JARVIS never presses Send/Submit; the user remains in control of the final action.
        AccessibilityCommandPolicy.extractTypeText(raw)?.let { return typeIntoFocusedField(it) }
        val normalized = AccessibilityCommandPolicy.normalize(raw)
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
            else -> if (AccessibilityCommandPolicy.extractTapTarget(normalized) != null) tapTarget(normalized) else null
        }
    }

    private fun typeIntoFocusedField(value: String): String {
        if (value.isBlank()) return "Please say what text to enter"
        if (value.length > 500) return "For safety, voice text entry is limited to 500 characters"
        val root = rootInActiveWindow ?: return "The current screen is not available"
        val focused = try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } finally { root.recycle() }
            ?: return "Tap a text box first, then say: type followed by your text"
        try {
            if (!focused.isEditable) return "The focused item is not an editable text field"
            if (focused.isPassword) return "For safety, JARVIS will not type into password fields"
            val inputType = focused.inputType
            val passwordMask = android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD or
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            if ((inputType and passwordMask) != 0) return "For safety, JARVIS will not type into password fields"
            val fieldDescription = listOfNotNull(
                focused.hintText?.toString(),
                focused.contentDescription?.toString(),
                focused.viewIdResourceName
            ).joinToString(" ").lowercase(java.util.Locale.ROOT)
            val sensitiveFieldWords = listOf(
                "password", "passcode", "pin", "otp", "verification", "one time",
                "cvv", "card number", "bank", "upi", "पासवर्ड", "पिन", "ओटीपी", "बैंक"
            )
            if (sensitiveFieldWords.any { fieldDescription.contains(it) }) {
                return "For safety, JARVIS will not type into a sensitive field"
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
            return if (focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                "Text entered. Review it before sending or submitting."
            } else {
                "This app did not allow JARVIS to enter text"
            }
        } finally {
            focused.recycle()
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
        val target = AccessibilityCommandPolicy.extractTapTarget(command)
            ?: return "Please specify which visible button to tap"
        if (AccessibilityCommandPolicy.isSensitiveTapTarget(target)) {
            return "For safety, JARVIS will not tap this action. Please review and tap it yourself."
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
