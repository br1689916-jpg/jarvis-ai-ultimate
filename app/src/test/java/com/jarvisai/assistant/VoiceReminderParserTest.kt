package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceReminderParserTest {
    @Test fun parsesEnglishMinuteAndHourReminders() {
        assertEquals("call mom" to 120L, VoiceFeatureActions.parseReminder("remind me to call mom in 2 hours"))
        assertEquals("drink water" to 15L, VoiceFeatureActions.parseReminder("remind me drink water after 15 minutes"))
    }

    @Test fun parsesHindiAndHinglishReminders() {
        assertEquals("dawai" to 30L, VoiceFeatureActions.parseReminder("mujhe dawai yaad dilana 30 minute baad"))
        assertEquals("walk" to 2880L, VoiceFeatureActions.parseReminder("walk yaad dilana 2 din baad"))
        assertEquals("दवा" to 60L, VoiceFeatureActions.parseReminder("मुझे दवा याद दिलाना 1 घंटे बाद"))
    }

    @Test fun rejectsUnclearOrOutOfRangeReminders() {
        assertNull(VoiceFeatureActions.parseReminder("remind me to call mom"))
        assertNull(VoiceFeatureActions.parseReminder("remind me to call mom in 0 minutes"))
        assertNull(VoiceFeatureActions.parseReminder("remind me to call mom in 400 days"))
    }
}
