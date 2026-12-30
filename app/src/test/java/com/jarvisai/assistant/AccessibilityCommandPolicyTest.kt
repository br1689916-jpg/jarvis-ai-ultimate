package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityCommandPolicyTest {
    @Test fun normalizesEnglishAndHindiCommands() {
        assertEquals("go back", AccessibilityCommandPolicy.normalize("Please GO BACK!"))
        assertEquals("होम स्क्रीन", AccessibilityCommandPolicy.normalize("कृपया होम स्क्रीन"))
    }

    @Test fun extractsOnlyExplicitTapCommands() {
        assertEquals("settings", AccessibilityCommandPolicy.extractTapTarget("Tap Settings"))
        assertEquals("सेटिंग", AccessibilityCommandPolicy.extractTapTarget("पर टैप सेटिंग"))
        assertNull(AccessibilityCommandPolicy.extractTapTarget("open settings"))
    }

    @Test fun extractsEnglishAndHindiTextEntryWithoutChangingText() {
        assertEquals("Hello, JARVIS!", AccessibilityCommandPolicy.extractTypeText("type Hello, JARVIS!"))
        assertEquals("नमस्ते दुनिया", AccessibilityCommandPolicy.extractTypeText("लिखो नमस्ते दुनिया"))
        assertNull(AccessibilityCommandPolicy.extractTypeText("open settings"))
        assertNull(AccessibilityCommandPolicy.extractTypeText("type "))
    }

    @Test fun limitsAndProtectsSensitiveTextEntry() {
        assertNull(AccessibilityCommandPolicy.extractTypeText("type " + "a".repeat(501)))
        assertTrue(AccessibilityCommandPolicy.containsSensitiveTextCue("type my password is secret"))
        assertTrue(AccessibilityCommandPolicy.containsSensitiveTextCue("OTP 123456"))
        assertTrue(AccessibilityCommandPolicy.containsSensitiveTextCue("my PIN is 1234"))
        assertFalse(AccessibilityCommandPolicy.containsSensitiveTextCue("Hello JARVIS"))
    }

    @Test fun blocksHighImpactEnglishActions() {
        listOf("send", "pay now", "allow", "continue", "delete account", "sign in", "save").forEach {
            assertTrue("Expected '$it' to be blocked", AccessibilityCommandPolicy.isSensitiveTapTarget(it))
        }
    }

    @Test fun blocksHighImpactHindiActions() {
        listOf("भुगतान करें", "भेजो", "हटाओ", "अनुमति", "जारी रखें").forEach {
            assertTrue("Expected '$it' to be blocked", AccessibilityCommandPolicy.isSensitiveTapTarget(it))
        }
    }

    @Test fun allowsLowRiskNavigationLabels() {
        assertFalse(AccessibilityCommandPolicy.isSensitiveTapTarget("settings"))
        assertFalse(AccessibilityCommandPolicy.isSensitiveTapTarget("wifi"))
    }
}
