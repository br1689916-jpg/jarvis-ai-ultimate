package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceFeatureActionsTest {
    @Test fun parsesEnglishFlashlightCommands() {
        assertEquals(true, VoiceFeatureActions.parseFlashlightCommand("turn flashlight on"))
        assertEquals(true, VoiceFeatureActions.parseFlashlightCommand("torch on"))
        assertEquals(false, VoiceFeatureActions.parseFlashlightCommand("turn torch off"))
    }

    @Test fun parsesHindiFlashlightCommands() {
        assertEquals(true, VoiceFeatureActions.parseFlashlightCommand("टॉर्च चालू करो"))
        assertEquals(false, VoiceFeatureActions.parseFlashlightCommand("फ्लैशलाइट बंद करो"))
    }

    @Test fun ignoresUnrelatedCommands() {
        assertNull(VoiceFeatureActions.parseFlashlightCommand("open camera"))
        assertNull(VoiceFeatureActions.parseFlashlightCommand("turn on wifi"))
    }
}
