package io.github.deedtm.omniterm.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsScheduleParserTest {

    @Test
    fun `parses unfolded events with escaped commas and recurring weekdays`() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            SUMMARY:Линейная алгебра\,
             лекция
            DTSTART;TZID=Europe/Moscow:20260907T100000
            LOCATION:Ауд. 305\, корпус Б
            RRULE:FREQ=WEEKLY;BYDAY=MO
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:Линейная алгебра\, лекция
            DTSTART:20260909T114000Z
            LOCATION:Ауд. 305\, корпус Б
            RRULE:FREQ=WEEKLY;BYDAY=WE
            END:VEVENT
            BEGIN:VEVENT
            SUMMARY:Экзамен по физике
            DTSTART;VALUE=DATE:20261224
            LOCATION:Актовый зал
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val events = IcsScheduleParser.parseEvents(ics)
        assertEquals(3, events.size)

        val first = events[0]
        assertEquals("Линейная алгебра,лекция", first.summary)
        assertEquals("2026-09-07", first.isoDate)
        assertEquals(1, first.dayOfWeek)
        assertEquals("10:00", first.timeText)
        assertEquals("Ауд. 305, корпус Б", first.location)
        assertTrue(first.isRecurring)

        val exam = events[2]
        assertEquals("Экзамен по физике", exam.summary)
        assertEquals("2026-12-24", exam.isoDate)
        assertEquals("", exam.timeText)
        assertFalse(exam.isRecurring)

        val summaryText = IcsScheduleParser.toCompactScheduleText(ics)
        assertTrue(summaryText.contains("Экзамен по физике"))
        assertTrue(summaryText.contains("дата 2026-12-24"))
        assertTrue(summaryText.contains("Пн"))
        assertTrue(summaryText.contains("Ср"))
    }

    @Test
    fun `returns empty string when calendar has no events`() {
        val emptyIcs = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nEND:VCALENDAR"
        assertEquals("", IcsScheduleParser.toCompactScheduleText(emptyIcs))
    }
}
