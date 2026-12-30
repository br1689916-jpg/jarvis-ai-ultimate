package com.jarvisai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarAgendaReaderTest {
    @Test fun recognizesSupportedAgendaRanges() {
        assertEquals(CalendarAgendaReader.Range.TODAY, CalendarAgendaReader.parseRange("what's on my calendar today"))
        assertEquals(CalendarAgendaReader.Range.TOMORROW, CalendarAgendaReader.parseRange("kal ka calendar"))
        assertEquals(CalendarAgendaReader.Range.WEEK, CalendarAgendaReader.parseRange("events this week"))
        assertNull(CalendarAgendaReader.parseRange("create calendar event titled dentist"))
    }
}
