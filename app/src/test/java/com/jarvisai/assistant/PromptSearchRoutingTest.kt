package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptSearchRoutingTest {
    @Test fun detectsCurrentInformationRequests() {
        assertTrue(shouldSearchWeb("What is the latest Patna Metro fine?"))
        assertTrue(shouldSearchWeb("Find today's movie ticket price"))
        assertFalse(shouldSearchWeb("hello JARVIS"))
        assertFalse(shouldSearchWeb("Write code for a timer"))
    }

    @Test fun extractsExplicitImageQueries() {
        assertEquals("Aprilia RS 457", extractImageQuery("Show me photos of Aprilia RS 457"))
        assertNull(extractImageQuery("What is the price of this bike?"))
    }

    @Test fun automaticallyFindsVisualTopicsButSkipsHowToQuestions() {
        assertEquals("Aprilia RS 457 GP Replica", autoImageQuery("Tell me about Aprilia RS 457 GP Replica"))
        assertEquals("Golden Retriever", autoImageQuery("Golden Retriever"))
        assertNull(autoImageQuery("How to fix a bike chain?"))
        assertNull(autoImageQuery("Good morning JARVIS"))
    }
}
