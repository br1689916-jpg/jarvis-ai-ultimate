package com.jarvisai.assistant

import org.junit.Assert.*
import org.junit.Test

class HomeAssistantClientTest {
    @Test fun parsesOnlyAllowListedHomeActions() {
        assertEquals("light", HomeAssistantClient.parseCommand("smart home turn on light.kitchen")?.domain)
        assertEquals("turn_off", HomeAssistantClient.parseCommand("smart home turn off switch.plug")?.service)
        assertEquals("open_cover", HomeAssistantClient.parseCommand("smart home open cover.blinds")?.service)
        assertNull(HomeAssistantClient.parseCommand("smart home unlock lock.front_door"))
        assertNull(HomeAssistantClient.parseCommand("smart home turn on camera.front_door"))
        assertNull(HomeAssistantClient.parseCommand("smart home turn on light.kitchen; reboot"))
    }
}
