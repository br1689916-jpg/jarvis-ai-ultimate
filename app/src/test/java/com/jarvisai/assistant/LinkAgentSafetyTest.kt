package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkAgentSafetyTest {
    @Test fun upgradesHttpAndPreservesDeepLinkParts() {
        assertEquals(
            "https://example.com/path/to/page?q=jarvis#results",
            normalizeAgentUrl("http://example.com/path/to/page?q=jarvis#results")
        )
    }

    @Test fun acceptsHttpsAndBareDomains() {
        assertEquals("https://example.com/a", normalizeAgentUrl("https://example.com/a"))
        assertEquals("https://example.com", normalizeAgentUrl("example.com"))
    }

    @Test fun rejectsUnsafeSchemesAndCredentialUrls() {
        assertNull(normalizeAgentUrl("javascript:alert(1)"))
        assertNull(normalizeAgentUrl("file:///etc/passwd"))
        assertNull(normalizeAgentUrl("intent://example.com"))
        assertNull(normalizeAgentUrl("https://user:pass@example.com"))
    }

    @Test fun rejectsMalformedAndHostlessUrls() {
        assertNull(normalizeAgentUrl(""))
        assertNull(normalizeAgentUrl("https://"))
        assertNull(normalizeAgentUrl("https://not a host"))
    }

    @Test fun rejectsPrivateAndLocalNetworkDestinations() {
        listOf(
            "http://127.0.0.1",
            "http://10.0.0.8/admin",
            "http://192.168.1.1",
            "http://172.16.0.1",
            "http://169.254.169.254",
            "http://localhost",
            "http://printer.local",
            "http://service.internal",
            "http://[::1]"
        ).forEach { assertNull("Should reject $it", normalizeAgentUrl(it)) }
    }

    @Test fun allowsPublicDomainAndPublicIp() {
        assertEquals("https://example.org/path", normalizeAgentUrl("example.org/path"))
        assertEquals("https://8.8.8.8", normalizeAgentUrl("https://8.8.8.8"))
    }

    @Test fun extractsJsonFromMarkdownAndIgnoresBracesInsideStrings() {
        val parsed = extractAgentJson(
            """Result:
               ```json
               {"summary":"Keep {this} text","actions":[{"type":"fill","elementId":2,"value":"hello"}]}
               ```"""
        )
        assertNotNull(parsed)
        assertEquals("Keep {this} text", parsed!!.getString("summary"))
        assertEquals(2, parsed.getJSONArray("actions").getJSONObject(0).getInt("elementId"))
    }

    @Test fun returnsNullForIncompleteJson() {
        assertNull(extractAgentJson("{\"summary\":\"unfinished"))
    }

    @Test fun acceptsCustomAppSchemesButRejectsDangerousSchemes() {
        assertTrue(isSafeExternalAppScheme("mybankapp"))
        assertTrue(isSafeExternalAppScheme("com.example.app"))
        assertTrue(isSafeExternalAppScheme("whatsapp"))
        listOf("javascript", "file", "content", "data", "https", "http").forEach {
            assertFalse(isSafeExternalAppScheme(it))
        }
    }
}
