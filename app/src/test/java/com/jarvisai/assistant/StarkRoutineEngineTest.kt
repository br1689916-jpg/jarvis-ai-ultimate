package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarkRoutineEngineTest {
    @Test fun parsesOnlySupportedSafeSteps() {
        assertEquals(
            "focus",
            StarkRoutineEngine.parseCreateCommand("create routine Focus: volume down; mute")?.first
        )
        assertEquals(
            listOf("volume down", "mute"),
            StarkRoutineEngine.parseCreateCommand("create routine Focus: volume down; mute")?.second
        )
        assertNull(StarkRoutineEngine.parseCreateCommand("create routine unsafe: open settings; delete all files"))
        assertNull(StarkRoutineEngine.parseCreateCommand("create routine too-many: volume up; mute; unmute; volume down; flashlight on; open maps"))
    }

    @Test fun rejectsSensitiveOrUnboundedActions() {
        assertTrue(StarkRoutineEngine.isAllowedStep("open maps"))
        assertFalse(StarkRoutineEngine.isAllowedStep("send message"))
        assertFalse(StarkRoutineEngine.isAllowedStep("transfer money"))
        assertFalse(StarkRoutineEngine.isAllowedStep("open banking app"))
        assertFalse(StarkRoutineEngine.isAllowedStep("confirm purchase"))
    }
}
