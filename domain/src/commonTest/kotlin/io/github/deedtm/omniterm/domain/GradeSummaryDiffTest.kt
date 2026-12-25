package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.GradeSummaryDiffEngine
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalTaskComparison
import io.github.deedtm.omniterm.domain.model.ChangeEventKind
import io.github.deedtm.omniterm.domain.model.Subject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GradeSummaryDiffTest {

    @Test
    fun `emits score grade and new lagging diffs and stays silent when unchanged`() {
        val subj = Subject(id = "alg", name = "Алгоритмы")
        val prev = CanonicalGradeSummary(
            sourceId = "s1",
            sourceTitle = "Ведомость",
            matchedStudentDisplay = "Демо",
            matchedGroup = "G101",
            studentScore = 60.0,
            gradeLabel = "C",
            admissionStatus = "Нет",
            studentPercentile = 0.50f,
        )
        val curr = prev.copy(
            studentScore = 72.0,
            gradeLabel = "B",
            admissionStatus = "Допущен",
            studentPercentile = 0.72f,
            taskComparisons = listOf(
                CanonicalTaskComparison(
                    taskTitle = "Лаб-3",
                    studentRawValue = "",
                    groupCompletionRate = 0.8f,
                    isLaggingBehindGroup = true,
                ),
            ),
        )

        val diffs = GradeSummaryDiffEngine.computeDiffs(subj, prev, curr, nowEpochMs = 1_000L)
        val kinds = diffs.map { it.eventKind }.toSet()
        assertTrue(ChangeEventKind.SCORE_CHANGED in kinds)
        assertTrue(ChangeEventKind.GRADE_CHANGED in kinds)
        assertTrue(ChangeEventKind.ADMISSION_CHANGED in kinds)
        assertTrue(ChangeEventKind.TASK_LAGGING_NEW in kinds)

        val empty = GradeSummaryDiffEngine.computeDiffs(subj, curr, curr, nowEpochMs = 2_000L)
        assertEquals(0, empty.size)

        val initial = GradeSummaryDiffEngine.computeDiffs(subj, null, curr, nowEpochMs = 2_000L)
        assertEquals(0, initial.size)
    }
}
