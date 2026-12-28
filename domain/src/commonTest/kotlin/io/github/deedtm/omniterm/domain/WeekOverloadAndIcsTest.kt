package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.IcsCalendarExporter
import io.github.deedtm.omniterm.domain.engine.WeekOverloadCalculator
import io.github.deedtm.omniterm.domain.usecase.ObserveDashboardUseCase
import io.github.deedtm.omniterm.domain.model.CalendarEventKind
import io.github.deedtm.omniterm.domain.model.CalendarScheduleItem
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.OverloadLevel
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.TaskKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WeekOverloadAndIcsTest {

    @Test
    fun `detects overload week and excludes completed subjects`() {
        val today = 20_400L
        val s1 = Subject(id = "s1", name = "Алгоритмы", colorHex = 0xFF0F766E)
        val sDone = Subject(
            id = "s2",
            name = "История",
            rules = AcademicRules(lifecycleStatus = CourseLifecycleStatus.COMPLETED),
        )
        val tasks = listOf(
            StudyChecklistItem(id = "t1", subjectId = "s1", title = "Лаб 1", kind = TaskKind.LAB, dueEpochDay = today + 1, hasLatePenalty = true),
            StudyChecklistItem(id = "t2", subjectId = "s1", title = "КР 1", kind = TaskKind.TEST, dueEpochDay = today + 1, hasLatePenalty = true),
            StudyChecklistItem(id = "t3", subjectId = "s1", title = "ДЗ 2", kind = TaskKind.HOMEWORK, dueEpochDay = today + 1),
            StudyChecklistItem(id = "t4", subjectId = "s2", title = "Архивное эссе", kind = TaskKind.HOMEWORK, dueEpochDay = today + 1),
        )

        val horizon = WeekOverloadCalculator.buildHorizon(
            subjects = listOf(s1, sDone),
            checklist = tasks,
            metrics = emptyList(),
            todayEpochDay = today,
        )
        assertEquals(8, horizon.size)
        val allTitles = horizon.flatMap { w -> w.days.flatMap { it.items } }.map { it.title }
        assertFalse(allTitles.contains("Архивное эссе"))
        assertTrue(horizon.any { it.level == OverloadLevel.OVERLOAD || it.level == OverloadLevel.HEAVY })
    }

    @Test
    fun `ics exporter produces valid rfc5545 with escaped cyrillic and line folding`() {
        val event = CalendarScheduleItem(
            stableId = "ev_1",
            subjectId = "s1",
            subjectName = "Алгоритмы и структуры данных",
            subjectColorHex = 0xFF0F766E,
            title = "Защита лабораторной №4, группа; проверка",
            kind = CalendarEventKind.DEADLINE,
            epochDay = 20_405L,
            hasLatePenalty = true,
            detail = "Очень длинное описание на кириллице для проверки корректного переноса строк по 75 октетов UTF-8 без разрыва символов.",
        )

        val ics = IcsCalendarExporter.exportCalendar(listOf(event))
        assertTrue(ics.contains("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.contains("BEGIN:VEVENT\r\n"))
        assertTrue(ics.contains("DTSTART;VALUE=DATE:"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:"))
        assertTrue(ics.contains("\\,"))
        assertTrue(ics.contains("\\;"))
        assertTrue(ics.contains("END:VCALENDAR\r\n"))
        ics.split("\r\n").filter { it.isNotEmpty() }.forEach { line ->
            assertTrue(line.encodeToByteArray().size <= 75, "Line exceeded 75 UTF-8 octets: $line")
        }
    }

    @Test
    fun `hides weekly submission windows after term end while keeping exams`() {
        val today = 20_400L
        val termEnd = today + 3L
        val examDay = today + 10L
        val subj = Subject(
            id = "s1",
            name = "Матан",
            submissionDaysOfWeek = listOf(1, 2, 3, 4, 5, 6, 7),
            examEpochDay = examDay,
        )

        val horizon = WeekOverloadCalculator.buildHorizon(
            subjects = listOf(subj),
            checklist = emptyList(),
            metrics = emptyList(),
            todayEpochDay = today,
            weeksBefore = 0,
            weeksAfter = 3,
            termEndEpochDay = termEnd,
        )
        val allItems = horizon.flatMap { w -> w.days.flatMap { it.items } }
        val submissions = allItems.filter { it.kind == CalendarEventKind.SUBMISSION_WINDOW }
        val exams = allItems.filter { it.kind == CalendarEventKind.EXAM }

        assertTrue(submissions.isNotEmpty())
        assertTrue(submissions.all { it.epochDay <= termEnd })
        assertEquals(1, exams.size)
        assertEquals(examDay, exams.first().epochDay)

        assertEquals(
            null,
            ObserveDashboardUseCase.computeDaysUntilNextSubmission(
                submissionDaysOfWeek = listOf(1, 2, 3, 4, 5, 6, 7),
                todayIsoDow = 1,
                todayEpochDay = termEnd + 1L,
                classesEndEpochDay = termEnd,
                examEpochDay = examDay,
            ),
        )
        assertEquals(
            null,
            ObserveDashboardUseCase.computeDaysUntilNextSubmission(
                submissionDaysOfWeek = listOf(5),
                todayIsoDow = 1,
                todayEpochDay = today,
                classesEndEpochDay = today + 2L,
                examEpochDay = examDay,
            ),
        )
        assertEquals(
            2,
            ObserveDashboardUseCase.computeDaysUntilNextSubmission(
                submissionDaysOfWeek = listOf(3),
                todayIsoDow = 1,
                todayEpochDay = today,
                classesEndEpochDay = today + 5L,
                examEpochDay = examDay,
            ),
        )
    }
}
