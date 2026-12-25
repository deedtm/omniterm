package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.ChecklistDeduplicator
import io.github.deedtm.omniterm.domain.engine.WeekOverloadCalculator
import io.github.deedtm.omniterm.domain.model.OverloadLevel
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ChecklistDeduplicatorTest {

    @Test
    fun `collapses six same-day defense variants into one item`() {
        val day = LocalDate(2026, 12, 22).toEpochDays()
        val items = listOf(
            StudyChecklistItem(id = "d1", subjectId = "py", title = "Защита (после 7-й темы)", kind = TaskKind.EXAM_QUESTION, dueEpochDay = day),
            StudyChecklistItem(id = "d2", subjectId = "py", title = "Защита 22.12 для не защищавшихся", kind = TaskKind.EXAM_QUESTION, dueEpochDay = day),
            StudyChecklistItem(id = "d3", subjectId = "py", title = "Защита ДЗ (после 7й темы)", kind = TaskKind.HOMEWORK, dueEpochDay = day),
            StudyChecklistItem(id = "d4", subjectId = "py", title = "Защиты 22.12 (2-я половина курса)", kind = TaskKind.EXAM_QUESTION, dueEpochDay = day),
            StudyChecklistItem(id = "d5", subjectId = "py", title = "Защиты по python-course", kind = TaskKind.EXAM_QUESTION, dueEpochDay = day),
            StudyChecklistItem(id = "d6", subjectId = "py", title = "Защиты по курсу (осенний семестр)", kind = TaskKind.EXAM_QUESTION, dueEpochDay = day),
        )

        val result = ChecklistDeduplicator.deduplicate(items, mapOf("py" to "python-course"))
        assertEquals(1, result.kept.size)
        assertEquals(5, result.removedIds.size)
    }

    @Test
    fun `preserves distinct numbered assignments on same day`() {
        val day = LocalDate(2026, 12, 22).toEpochDays()
        val items = listOf(
            StudyChecklistItem(id = "l1", subjectId = "s1", title = "Лабораторная 1", kind = TaskKind.LAB, dueEpochDay = day),
            StudyChecklistItem(id = "l2", subjectId = "s1", title = "Лабораторная 2", kind = TaskKind.LAB, dueEpochDay = day),
            StudyChecklistItem(id = "h4", subjectId = "s1", title = "ДЗ №4", kind = TaskKind.HOMEWORK, dueEpochDay = day),
            StudyChecklistItem(id = "h5", subjectId = "s1", title = "ДЗ №5", kind = TaskKind.HOMEWORK, dueEpochDay = day),
        )

        val result = ChecklistDeduplicator.deduplicate(items)
        assertEquals(4, result.kept.size)
        assertTrue(result.removedIds.isEmpty())
    }

    @Test
    fun `preserves DONE status when merging duplicate`() {
        val day = LocalDate(2026, 12, 22).toEpochDays()
        val items = listOf(
            StudyChecklistItem(id = "a", subjectId = "s1", sourceId = "src1", title = "Вторая контрольная работа", kind = TaskKind.TEST, dueEpochDay = day, status = TaskStatus.TODO),
            StudyChecklistItem(id = "b", subjectId = "s1", sourceId = "src2", title = "КР 2", kind = TaskKind.TEST, dueEpochDay = day, status = TaskStatus.DONE),
        )

        val result = ChecklistDeduplicator.deduplicate(items)
        assertEquals(1, result.kept.size)
        assertEquals(TaskStatus.DONE, result.kept.first().status)
        assertEquals(listOf("a"), result.removedIds)
    }

    @Test
    fun `purges legacy bogus decimal sheet tasks`() {
        val day = LocalDate(2027, 5, 1).toEpochDays()
        val items = listOf(
            StudyChecklistItem(id = "bogus1", subjectId = "m1", sourceId = "sheet_1", title = "Домашнее задание №5 · 1.0 · 1.5", kind = TaskKind.HOMEWORK, dueEpochDay = day),
            StudyChecklistItem(id = "real1", subjectId = "m1", sourceId = null, title = "Экзамены 22-23.01", kind = TaskKind.OTHER, dueEpochDay = LocalDate(2027, 1, 22).toEpochDays()),
        )

        val result = ChecklistDeduplicator.deduplicate(items)
        assertEquals(listOf("real1"), result.kept.map { it.id })
        assertEquals(listOf("bogus1"), result.removedIds)
    }

    @Test
    fun `week overload calculator does not flag peak overload for duplicate defense entries`() {
        val today = LocalDate(2026, 12, 21).toEpochDays()
        val tue = LocalDate(2026, 12, 22).toEpochDays()
        val subjects = listOf(Subject(id = "py", name = "python-course", targetGrade = "5", colorHex = 0xFF4F46E5L))
        val items = listOf(
            StudyChecklistItem(id = "d1", subjectId = "py", title = "Защита (после 7-й темы)", kind = TaskKind.EXAM_QUESTION, dueEpochDay = tue),
            StudyChecklistItem(id = "d2", subjectId = "py", title = "Защита 22.12 для не защищавшихся", kind = TaskKind.EXAM_QUESTION, dueEpochDay = tue),
            StudyChecklistItem(id = "d3", subjectId = "py", title = "Защита ДЗ (после 7й темы)", kind = TaskKind.HOMEWORK, dueEpochDay = tue),
            StudyChecklistItem(id = "d4", subjectId = "py", title = "Защиты 22.12 (2-я половина курса)", kind = TaskKind.EXAM_QUESTION, dueEpochDay = tue),
            StudyChecklistItem(id = "d5", subjectId = "py", title = "Защиты по python-course", kind = TaskKind.EXAM_QUESTION, dueEpochDay = tue),
            StudyChecklistItem(id = "d6", subjectId = "py", title = "Защиты по курсу (осенний семестр)", kind = TaskKind.EXAM_QUESTION, dueEpochDay = tue),
        )

        val weeks = WeekOverloadCalculator.buildHorizon(subjects, items, emptyList(), todayEpochDay = today, weeksBefore = 0, weeksAfter = 1)
        val currentWeek = weeks.first()
        assertEquals(1, currentWeek.actionableCount)
        assertNotEquals(OverloadLevel.OVERLOAD, currentWeek.level)
    }
}
