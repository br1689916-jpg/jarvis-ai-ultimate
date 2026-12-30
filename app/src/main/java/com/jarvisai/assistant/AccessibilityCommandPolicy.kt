package com.jarvisai.assistant

import java.util.Locale

/**
 * Pure command parsing and conservative tap safety rules.
 * This is intentionally an allow-more-carefully policy, not a guarantee that every
 * app screen can be classified as safe by Accessibility.
 */
object AccessibilityCommandPolicy {
    private val sensitiveTerms = setOf(
        "delete", "remove", "send", "pay", "payment", "purchase", "buy", "confirm",
        "call", "share", "install", "uninstall", "transfer", "submit", "allow", "accept",
        "deny", "continue", "next", "yes", "ok", "agree", "authorize", "verify",
        "otp", "password", "login", "sign in", "checkout", "subscribe", "save",
        "post", "publish", "order", "refund", "withdraw", "deposit", "upi", "bank", "card",
        "डिलीट", "हटाओ", "भेज", "भेजो", "भेजें", "पेमेंट", "भुगतान", "खरीद",
        "पुष्टि", "कॉल", "शेयर", "अनुमति", "स्वीकार", "अस्वीकार", "जारी रखें",
        "आगे", "हाँ", "ठीक", "ओटीपी", "पासवर्ड", "लॉगिन", "आदेश", "भुगतान करें"
    )

    fun normalize(raw: String): String {
        val cleaned = raw.lowercase(Locale.ROOT)
            .filter {
                val type = Character.getType(it)
                it.isLetterOrDigit() || it.isWhitespace() ||
                    type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt()
            }
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.removePrefix("please ").removePrefix("कृपया ").trim()
    }

    fun extractTapTarget(command: String): String? {
        val normalized = normalize(command)
        val target = when {
            normalized.startsWith("tap ") -> normalized.removePrefix("tap ")
            normalized.startsWith("click ") -> normalized.removePrefix("click ")
            normalized.startsWith("पर टैप ") -> normalized.removePrefix("पर टैप ")
            normalized.endsWith(" दबाओ") -> normalized.removeSuffix(" दबाओ")
            else -> return null
        }.trim()
        return target.takeIf { it.isNotBlank() }
    }

    /** Extracts explicit text-entry commands while preserving the dictated text. */
    fun extractTypeText(raw: String): String? {
        val patterns = listOf(
            Regex("""^\s*(?:please\s+)?type\s+(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^\s*(?:कृपया\s*)?(?:टाइप करो|लिखो|लिख दीजिए|लिखें)\s+(.+)$""")
        )
        return patterns.firstNotNullOfOrNull { pattern ->
            pattern.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }?.takeIf { it.length <= 500 }
    }

    fun containsSensitiveTextCue(text: String): Boolean {
        val normalized = normalize(text)
        val cues = listOf("password", "passcode", "one time password", "otp", "pin", "cvv",
            "security code", "verification code", "card number", "credit card", "debit card",
            "bank account", "account number", "upi", "पासवर्ड", "ओटीपी", "पिन", "सीवीवी")
        return cues.any { normalized.contains(normalize(it)) }
    }

    fun isSensitiveTapTarget(target: String): Boolean {
        val normalized = normalize(target)
        if (normalized.isBlank()) return true
        // Conservative substring matching intentionally fails closed for risky labels.
        return sensitiveTerms.any { term -> normalized.contains(normalize(term)) }
    }
}
