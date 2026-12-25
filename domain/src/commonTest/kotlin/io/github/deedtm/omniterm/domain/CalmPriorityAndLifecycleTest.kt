package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.CanonicalDeadlineInfo
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalmPriorityAndLifecycleTest {

    private val engine = DeterministicPriorityEngine()
    private val promptBuilder = PromptBudgetBuilder()

    @Test
    fun `all calm subjects yield zero burning courses and omit completed from prompt`() {
        val calm = CanonicalSubjectState(
            subjectId = "alg",
            subjectName = "Алгоритмы",
            targetGrade = "A",
            examDaysRemaining = 25,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "s1",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G101",
                    studentScore = 82.0,
                    maxScore = 100.0,
                    groupMedian = 65.0,
                    studentPercentile = 0.85f,
                ),
            ),
        )
        val done = CanonicalSubjectState(
            subjectId = "eng",
            subjectName = "Английский",
            targetGrade = "Зачёт",
            examDaysRemaining = 0,
            rules = AcademicRules(lifecycleStatus = CourseLifecycleStatus.COMPLETED),
        )

        val scores = engine.evaluate(listOf(calm, done), todayEpochDay = 20_000L)
        val calmScore = scores.first { it.subjectId == "alg" }
        val doneScore = scores.first { it.subjectId == "eng" }

        assertEquals(SubjectHealth.COMPLETED, doneScore.healthBadge)
        assertTrue(calmScore.healthBadge == SubjectHealth.ON_TRACK || calmScore.healthBadge == SubjectHealth.AHEAD)

        val built = promptBuilder.buildStrategicPrompt(
            profile = StudentProfile(fullName = "Демо Студент", groupCode = "G101"),
            subjects = listOf(calm, done),
            baselineScores = scores,
            provider = ProviderType.AICORE_LOCAL,
            todayIsoDate = "2026-12-25",
            todayEpochDay = 20_000L,
        )
        assertFalse(built.userPrompt.contains("Английский"))
        assertTrue(built.userPrompt.contains("СПОКОЙНО"))
        assertTrue(built.systemPrompt.contains("0 срочных курсов"))
    }

    @Test
    fun `relaxed course stays calm even with distant deadlines`() {
        val relaxed = CanonicalSubjectState(
            subjectId = "hist",
            subjectName = "История",
            targetGrade = "B",
            examDaysRemaining = 14,
            upcomingDeadlines = listOf(
                CanonicalDeadlineInfo(title = "Эссе", daysUntilDue = 3, hasLatePenalty = false),
            ),
            rules = AcademicRules(lifecycleStatus = CourseLifecycleStatus.RELAXED),
        )
        val scores = engine.evaluate(listOf(relaxed), todayEpochDay = 20_000L)
        val score = scores.single()
        assertTrue(score.urgencyScore < 65, "Relaxed course should not spike urgency, got ${score.urgencyScore}")
        assertTrue(score.healthBadge != SubjectHealth.CRITICAL)
    }

    @Test
    fun `exam within 3 days raises urgency without false panic on distant exam`() {
        val urgent = CanonicalSubjectState(
            subjectId = "db",
            subjectName = "Базы данных",
            targetGrade = "A",
            examDaysRemaining = 2,
            rules = AcademicRules(manualTemperature = CourseTemperature.BURNING),
        )
        val distant = CanonicalSubjectState(
            subjectId = "lin",
            subjectName = "Линейная алгебра",
            targetGrade = "B",
            examDaysRemaining = 30,
        )
        val scores = engine.evaluate(listOf(urgent, distant), todayEpochDay = 20_000L)
        val urgentScore = scores.first { it.subjectId == "db" }
        val distantScore = scores.first { it.subjectId == "lin" }
        assertTrue(urgentScore.urgencyScore > distantScore.urgencyScore)
    }
}
