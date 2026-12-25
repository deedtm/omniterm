package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.CalculationsReportFormatter
import io.github.deedtm.omniterm.domain.engine.DefaultBlueprintSynthesizer
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalChecklistSummary
import io.github.deedtm.omniterm.domain.model.CanonicalDeadlineInfo
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CanonicalTaskComparison
import io.github.deedtm.omniterm.domain.model.CheatabilityLevel
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseImportance
import io.github.deedtm.omniterm.domain.model.CourseScoringMode
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.CourseWidgetType
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.PlannedAction
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectAllocation
import io.github.deedtm.omniterm.domain.model.SubjectFact
import io.github.deedtm.omniterm.domain.model.SubjectFactKind
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.SyncStatus
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.usecase.DashboardState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DomainEnginesTest {

    private val priorityEngine = DeterministicPriorityEngine()
    private val promptBuilder = PromptBudgetBuilder()

    @Test
    fun `priority engine ranks critical admission risk above comfortable ahead subject and normalizes 100 percent`() {
        val criticalSubject = CanonicalSubjectState(
            subjectId = "s1",
            subjectName = "Линейная алгебра",
            targetGrade = "A",
            examDaysRemaining = 5,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "g1",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 32.0,
                    maxScore = 100.0,
                    gradeLabel = "FX",
                    admissionStatus = "недопуск",
                    groupPeerCount = 20,
                    groupMedian = 55.0,
                    studentPercentile = 0.15f,
                    deltaFromMedian = -23.0,
                    graderComments = listOf("4: пропущен краевой случай"),
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "ДЗ-4",
                            studentRawValue = "0",
                            studentNumericScore = 0.0,
                            groupCompletionRate = 0.85f,
                            isLaggingBehindGroup = true,
                        ),
                    ),
                ),
            ),
            checklistSummary = CanonicalChecklistSummary(total = 10, done = 2, overdue = 2),
            rules = AcademicRules(importance = CourseImportance.CRITICAL, cheatability = CheatabilityLevel.NONE),
        )

        val aheadSubject = CanonicalSubjectState(
            subjectId = "s2",
            subjectName = "Python и АД",
            targetGrade = "A",
            examDaysRemaining = 45,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "g2",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 91.0,
                    maxScore = 100.0,
                    gradeLabel = "A",
                    groupPeerCount = 20,
                    groupMedian = 65.0,
                    studentPercentile = 0.90f,
                    deltaFromMedian = 26.0,
                ),
            ),
            checklistSummary = CanonicalChecklistSummary(total = 5, done = 5, overdue = 0),
            rules = AcademicRules(importance = CourseImportance.ELECTIVE, cheatability = CheatabilityLevel.HIGH),
        )

        val scores = priorityEngine.evaluate(listOf(aheadSubject, criticalSubject), todayEpochDay = 20_000L)

        assertEquals(2, scores.size)
        assertEquals("s1", scores[0].subjectId)
        assertEquals(SubjectHealth.CRITICAL, scores[0].healthBadge)
        assertEquals(SubjectHealth.AHEAD, scores[1].healthBadge)
        assertTrue(scores[0].focusSharePercent > scores[1].focusSharePercent)
        assertEquals(100, scores.sumOf { it.focusSharePercent })
        assertTrue(scores[0].weakSpots.any { it.contains("ДЗ-4") })
        assertTrue(scores[0].weakSpots.any { it.contains("краевой случай") })
    }

    @Test
    fun `prompt builder places stable prefix first anonymizes cloud and caps aicore budget`() {
        val profile = StudentProfile(
            fullName = "Соколов Игорь Дмитриевич",
            groupCode = "G901",
            globalStudyNotes = "Соколов Игорь Дмитриевич из группы G901 хочет закрыть сессию без долгов",
            anonymizeCloudPrompts = true,
        )
        val states = listOf(
            CanonicalSubjectState(
                subjectId = "s1",
                subjectName = "Дискретная математика",
                targetGrade = "A",
                rules = AcademicRules(
                    importance = CourseImportance.CRITICAL,
                    freeformNotes = "Устная защита у преподавателя",
                ),
            ),
        )
        val scores = priorityEngine.evaluate(states, todayEpochDay = 20_000L)

        val cloudPrompt1 = promptBuilder.buildStrategicPrompt(profile, states, scores, ProviderType.DEEPSEEK, "2026-11-30")
        val cloudPrompt2 = promptBuilder.buildStrategicPrompt(profile, states, scores, ProviderType.DEEPSEEK, "2026-12-01")

        // Calendar date change must NOT invalidate canonical semantic dossierHash
        assertEquals(cloudPrompt1.dossierHash, cloudPrompt2.dossierHash)
        assertTrue(cloudPrompt1.isAnonymized)
        assertFalse(cloudPrompt1.userPrompt.contains("Соколов"))
        assertFalse(cloudPrompt1.userPrompt.contains("G901"))
        assertTrue(cloudPrompt1.userPrompt.contains("TARGET_STUDENT"))

        val rulesIdx = cloudPrompt1.userPrompt.indexOf("=== ПРОФИЛЬ ===")
        val stateIdx = cloudPrompt1.userPrompt.indexOf("=== АКТИВНЫЕ ПРЕДМЕТЫ ===")
        assertTrue(rulesIdx in 0 until stateIdx)

        val aiCorePrompt = promptBuilder.buildStrategicPrompt(profile, states, scores, ProviderType.AICORE_LOCAL, "2026-11-30")
        assertTrue(aiCorePrompt.estimatedPromptTokens <= 1250)
        // Switching active provider between settings and generation must NEVER mark identical state as stale
        assertEquals(cloudPrompt1.dossierHash, aiCorePrompt.dossierHash)
    }

    @Test
    fun `color-graded course relies on cell colors rather than arbitrary raw scores`() {
        val redCourse = CanonicalSubjectState(
            subjectId = "c_red",
            subjectName = "Введение в программирование",
            targetGrade = "A",
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "s_color",
                    sourceTitle = "Ведомость (цветовая)",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 510.0,
                    groupPeerCount = 15,
                    groupMedian = 490.0,
                    studentPercentile = 0.60f,
                    overallColorHex = "#E53935",
                    overallColorScore = -0.82f,
                    overallColorText = "Критично / провал (красная, -82%)",
                    usesColorBasedGrading = true,
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "Зачёт 0",
                            studentRawValue = "12",
                            isLaggingBehindGroup = true,
                            cellColorHex = "#E53935",
                            cellColorScore = -0.82f,
                            cellColorText = "Критично / провал (красная, -82%)",
                        ),
                    ),
                ),
            ),
        )

        val greenCourse = CanonicalSubjectState(
            subjectId = "c_green",
            subjectName = "Дискретка",
            targetGrade = "A",
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "s_dm",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 100.0,
                    groupPeerCount = 15,
                    overallColorHex = "#43A047",
                    overallColorScore = 0.85f,
                    overallColorText = "Отлично (насыщенно-зелёная, +85%)",
                    usesColorBasedGrading = true,
                ),
            ),
        )

        val scores = priorityEngine.evaluate(listOf(greenCourse, redCourse), todayEpochDay = 20_000L)
        assertEquals("c_red", scores[0].subjectId)
        assertEquals(SubjectHealth.CRITICAL, scores[0].healthBadge)
        assertEquals(SubjectHealth.AHEAD, scores[1].healthBadge)
        assertTrue(scores[0].weakSpots.any { it.contains("красн", ignoreCase = true) })
        assertTrue(scores[1].strongSpots.any { it.contains("зелён", ignoreCase = true) })
    }

    @Test
    fun `barrier pacing stays calm when current velocity suffices and escalates only when falling behind`() {
        val today = 20_000L
        val metric = SubjectMetric(
            id = "m_dm",
            subjectId = "dm",
            title = "Заявленные задачи",
            currentNumeric = 80.0,
            manualAdjustment = 0.0,
            targetNumeric = 140.0,
            isHardBarrier = true,
            maxWeeklyRate = 20.0,
        )
        // Observed pace over 21 days = (80 - 50) / 3 = 10 tasks/week
        val history = listOf(
            MetricHistoryPoint("m_dm", today - 21, 50.0),
            MetricHistoryPoint("m_dm", today - 14, 60.0),
            MetricHistoryPoint("m_dm", today - 7, 70.0),
            MetricHistoryPoint("m_dm", today, 80.0),
        )

        // 10 weeks left -> required 6/week < observed 10/week => ON_TRACK, NOT CRITICAL!
        val comfortableState = CanonicalSubjectState(
            subjectId = "dm",
            subjectName = "Дискретная математика",
            targetGrade = "A",
            termDaysRemaining = 70,
            metrics = listOf(metric),
            metricHistory = history,
        )
        val comfortableScore = priorityEngine.evaluate(listOf(comfortableState), today).first()
        assertNotEquals(SubjectHealth.CRITICAL, comfortableScore.healthBadge)
        assertEquals(PaceStatus.ON_TRACK, comfortableScore.metricForecasts["m_dm"]?.status)

        // 4.5 weeks left -> required ~13.3/week vs observed 10/week => ACCELERATE
        val accelerateState = comfortableState.copy(termDaysRemaining = 31)
        val accelerateScore = priorityEngine.evaluate(listOf(accelerateState), today).first()
        assertEquals(PaceStatus.ACCELERATE, accelerateScore.metricForecasts["m_dm"]?.status)
        assertTrue(accelerateScore.urgencyScore > comfortableScore.urgencyScore)

        // 2.5 weeks left -> required 24/week > maxWeeklyRate(20) AND > 1.75x observed => CRITICAL
        val impossibleState = comfortableState.copy(termDaysRemaining = 17)
        val impossibleScore = priorityEngine.evaluate(listOf(impossibleState), today).first()
        assertEquals(PaceStatus.CRITICAL, impossibleScore.metricForecasts["m_dm"]?.status)
        assertEquals(SubjectHealth.CRITICAL, impossibleScore.healthBadge)
    }

    @Test
    fun `submission window cadence dampens missed class and escalates week 2 last chance before class`() {
        val today = 20_000L

        val justMissedDeadline = CanonicalSubjectState(
            subjectId = "prog_far",
            subjectName = "Программирование",
            targetGrade = "A",
            daysUntilNextSubmission = 6,
            upcomingDeadlines = listOf(
                CanonicalDeadlineInfo(
                    title = "HW-3",
                    kind = TaskKind.HOMEWORK,
                    daysUntilDue = -1,
                    hasLatePenalty = true,
                    maxLateWeeks = 3,
                ),
            ),
        )
        val farScore = priorityEngine.evaluate(listOf(justMissedDeadline), today).first()
        assertNotEquals(SubjectHealth.CRITICAL, farScore.healthBadge)

        val week0BeforeClass = CanonicalSubjectState(
            subjectId = "prog_w0",
            subjectName = "Программирование",
            targetGrade = "A",
            daysUntilNextSubmission = 1,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "s0",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "HW-4",
                            studentRawValue = "",
                            groupCompletionRate = 0.65f,
                            isLaggingBehindGroup = true,
                            inferredDelayWeeks = 0,
                            maxObservedDelayWeeks = 2,
                        ),
                    ),
                ),
            ),
        )
        val week2LastChanceBeforeClass = week0BeforeClass.copy(
            subjectId = "prog_w2",
            gradeSummaries = listOf(
                week0BeforeClass.gradeSummaries.first().copy(
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "HW-2",
                            studentRawValue = "",
                            groupCompletionRate = 0.90f,
                            isLaggingBehindGroup = true,
                            inferredDelayWeeks = 2,
                            maxObservedDelayWeeks = 2,
                        ),
                    ),
                ),
            ),
        )
        val expiredOnlyTask = week0BeforeClass.copy(
            subjectId = "prog_exp",
            gradeSummaries = listOf(
                week0BeforeClass.gradeSummaries.first().copy(
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "HW-1",
                            studentRawValue = "",
                            groupCompletionRate = 0.95f,
                            isLaggingBehindGroup = false,
                            inferredDelayWeeks = 2,
                            maxObservedDelayWeeks = 2,
                            isExpired = true,
                        ),
                    ),
                ),
            ),
        )

        val evaluated = priorityEngine.evaluate(
            listOf(expiredOnlyTask, week0BeforeClass, week2LastChanceBeforeClass),
            today,
        )
        val byId = evaluated.associateBy { it.subjectId }
        assertEquals(SubjectHealth.CRITICAL, byId["prog_w2"]!!.healthBadge)
        assertNotEquals(SubjectHealth.CRITICAL, byId["prog_w0"]!!.healthBadge)
        assertTrue(byId["prog_w2"]!!.urgencyScore > byId["prog_w0"]!!.urgencyScore)
        assertTrue(byId["prog_w0"]!!.urgencyScore > byId["prog_exp"]!!.urgencyScore)
        assertTrue(byId["prog_exp"]!!.weakSpots.isEmpty())
    }

    @Test
    fun `calculations report formatter outputs scores forecasts sheet details ai plan and masks pii`() {
        val today = 20_500L
        val profile = StudentProfile(
            fullName = "Соколов Алексей Петрович",
            groupCode = "M9101",
            termEndEpochDay = today + 28,
            globalStudyNotes = "Соколов Алексей хочет закрыть без троек",
        )
        val subject = Subject(
            id = "s_alg",
            name = "Линейная алгебра",
            targetGrade = "A",
            examEpochDay = today + 14,
            submissionDaysOfWeek = listOf(2, 5),
            weeklyClassHours = 4f,
            rules = AcademicRules(importance = CourseImportance.CRITICAL),
        )
        val metric = SubjectMetric(
            id = "m1",
            subjectId = "s_alg",
            title = "Задачи ДЗ",
            currentNumeric = 30.0,
            manualAdjustment = 5.0,
            targetNumeric = 70.0,
            maxNumeric = 100.0,
            unit = "баллов",
            isHardBarrier = true,
            linkedSourceId = "src1",
            linkedColumnHeader = "Итог",
        )
        val history = listOf(
            MetricHistoryPoint("m1", today - 14, 15.0),
            MetricHistoryPoint("m1", today, 35.0),
        )
        val canonical = CanonicalSubjectState(
            subjectId = "s_alg",
            subjectName = "Линейная алгебра",
            targetGrade = "A",
            examDaysRemaining = 14,
            termDaysRemaining = 28,
            daysUntilNextSubmission = 1,
            weeklyClassHours = 4f,
            metrics = listOf(metric),
            metricHistory = history,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "src1",
                    sourceTitle = "Ведомость Алгебра",
                    matchedStudentDisplay = "Соколов Алексей Петрович",
                    matchedGroup = "M9101",
                    studentScore = 30.0,
                    maxScore = 100.0,
                    groupPeerCount = 20,
                    groupMedian = 55.0,
                    studentPercentile = 0.25f,
                    extraTabsSummary = listOf("Правила: барьер 70 из 100"),
                    graderComments = listOf("Соколов не сдал защиту ДЗ-3"),
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "ДЗ-3",
                            studentRawValue = "0",
                            groupCompletionRate = 0.85f,
                            isLaggingBehindGroup = true,
                            inferredDelayWeeks = 2,
                            maxObservedDelayWeeks = 2,
                        ),
                    ),
                    availableColumnHeaders = listOf("Итог", "ДЗ-3"),
                ),
            ),
            checklistSummary = CanonicalChecklistSummary(total = 1, done = 0, overdue = 0, upcomingTitles = listOf("Защита")),
            upcomingDeadlines = listOf(CanonicalDeadlineInfo("Защита ДЗ-3", TaskKind.HOMEWORK, daysUntilDue = 2, hasLatePenalty = true)),
        )
        val scores = priorityEngine.evaluate(listOf(canonical), today)
        val plan = AiStudyPlan(
            id = "p1",
            generatedAtEpochMs = 1_700_000_000_000L,
            providerId = "DEEPSEEK",
            modelId = "deepseek-flash",
            dossierHash = "h",
            executiveSummary = "Ускорить Линейную алгебру",
            allocations = listOf(SubjectAllocation("Линейная алгебра", 100, priorityRank = 1)),
            prioritizedTasks = listOf(PlannedAction("Линейная алгебра", "Сдать ДЗ-3", effort = "M", priority = "CRITICAL")),
            promptTokens = 1000,
            completionTokens = 300,
        )
        val sources = listOf(
            DataSource(
                id = "src1",
                subjectId = "s_alg",
                type = SourceType.GOOGLE_SHEET_GRADES,
                title = "Ведомость Алгебра",
                location = "https://docs.google.com/spreadsheets/d/PRIVATE_SHEET_ID_12345/edit",
                selectedTab = "M9101",
                availableTabs = listOf("M9101", "Правила"),
                syncStatus = SyncStatus.SYNCED,
            ),
        )
        val dash = DashboardState(
            profile = profile,
            subjects = listOf(subject),
            canonicalStates = listOf(canonical),
            deterministicScores = scores,
            latestAiPlan = plan,
        )

        val masked = CalculationsReportFormatter.format(dash, sources, today, anonymizePersonalInfo = true)
        assertTrue(masked.contains("# OmniTerm — Выгрузка всех расчётов"))
        assertTrue(masked.contains("| Линейная алгебра |"))
        assertTrue(masked.contains("TARGET_GROUP"))
        assertTrue(masked.contains("TARGET_STUDENT"))
        assertTrue(masked.contains("Правила: барьер 70 из 100"))
        assertTrue(masked.contains("ПОСЛЕДНЯЯ НЕДЕЛЯ"))
        assertTrue(masked.contains("deepseek-flash"))
        assertFalse(masked.contains("Соколов"))
        assertFalse(masked.contains("Алексей"))
        assertFalse(masked.contains("M9101"))
        assertFalse(masked.contains("PRIVATE_SHEET_ID_12345"))

        val unmasked = CalculationsReportFormatter.format(dash, sources, today, anonymizePersonalInfo = false, aiPromptText = "SAMPLE PROMPT")
        assertTrue(unmasked.contains("M9101"))
        assertTrue(unmasked.contains("Соколов Алексей Петрович"))
        assertTrue(unmasked.contains("SAMPLE PROMPT"))
        assertFalse(unmasked.contains("PRIVATE_SHEET_ID_12345"))
    }

    @Test
    fun `mid semester fx at high percentile does not trigger critical alarm`() {
        val midSemesterFxSubject = CanonicalSubjectState(
            subjectId = "s_fx_ok",
            subjectName = "Алгоритмы",
            targetGrade = "A",
            examDaysRemaining = 45,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "g_fx",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 36.0,
                    gradeLabel = "FX",
                    groupPeerCount = 24,
                    groupMedian = 25.0,
                    studentPercentile = 0.78f,
                    deltaFromMedian = 11.0,
                ),
            ),
            rules = AcademicRules(importance = CourseImportance.NORMAL, cheatability = CheatabilityLevel.LOW),
        )
        val result = priorityEngine.evaluate(listOf(midSemesterFxSubject), todayEpochDay = 20_000L).single()
        assertNotEquals(SubjectHealth.CRITICAL, result.healthBadge)
        assertTrue(result.urgencyScore <= 50, "Expected non-inflated urgency <= 50, got ${result.urgencyScore}")
    }

    @Test
    fun `many undated checklist tasks do not outweigh real deadline urgency`() {
        val undatedBacklogCourse = CanonicalSubjectState(
            subjectId = "s_undated",
            subjectName = "Практикум ПО",
            targetGrade = "A",
            examDaysRemaining = 45,
            checklistSummary = CanonicalChecklistSummary(total = 28, done = 0, overdue = 0),
            upcomingDeadlines = emptyList(),
            rules = AcademicRules(importance = CourseImportance.NORMAL, cheatability = CheatabilityLevel.MEDIUM),
        )
        val urgentCourse = CanonicalSubjectState(
            subjectId = "s_urgent",
            subjectName = "Алгебра",
            targetGrade = "A",
            examDaysRemaining = 25,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "g_urg",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 15.0,
                    groupPeerCount = 20,
                    studentPercentile = 0.25f,
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "КР-2",
                            studentRawValue = "0",
                            groupCompletionRate = 0.80f,
                            isLaggingBehindGroup = true,
                        ),
                    ),
                ),
            ),
            upcomingDeadlines = listOf(CanonicalDeadlineInfo("Контрольная", TaskKind.TEST, daysUntilDue = 2, hasLatePenalty = true)),
            checklistSummary = CanonicalChecklistSummary(total = 1, done = 0),
            rules = AcademicRules(importance = CourseImportance.CRITICAL),
        )
        val ranked = priorityEngine.evaluate(listOf(undatedBacklogCourse, urgentCourse), todayEpochDay = 20_000L)
        assertEquals("s_urgent", ranked[0].subjectId)
        assertTrue(ranked[0].urgencyScore > ranked[1].urgencyScore)
        assertFalse(ranked[1].reasons.any { it.contains("Открытых дедлайнов: 28") })
    }

    @Test
    fun `green color sheet with lagging hw right before class blocks ahead badge`() {
        val greenButLaggingBeforeClass = CanonicalSubjectState(
            subjectId = "s_color_due",
            subjectName = "Программирование",
            targetGrade = "A",
            examDaysRemaining = 40,
            daysUntilNextSubmission = 2,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "g_color",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    usesColorBasedGrading = true,
                    overallColorScore = 0.80f,
                    overallColorText = "Отлично (зелёный)",
                    taskComparisons = listOf(
                        CanonicalTaskComparison(
                            taskTitle = "HW-15",
                            studentRawValue = "",
                            groupCompletionRate = 0.65f,
                            isLaggingBehindGroup = true,
                        ),
                    ),
                ),
            ),
            rules = AcademicRules(importance = CourseImportance.NORMAL),
        )
        val score = priorityEngine.evaluate(listOf(greenButLaggingBeforeClass), todayEpochDay = 20_000L).single()
        assertNotEquals(SubjectHealth.AHEAD, score.healthBadge)
        assertTrue(score.weakSpots.any { it.contains("HW-15") })
    }

    @Test
    fun `pass fail subject meeting threshold reduces urgency and default blueprint omits empty pace block`() {
        val passFailSubj = CanonicalSubjectState(
            subjectId = "s_pf",
            subjectName = "Иностранный язык",
            targetGrade = "Зачёт",
            examDaysRemaining = 30,
            gradeSummaries = listOf(
                CanonicalGradeSummary(
                    sourceId = "g_pf",
                    sourceTitle = "Ведомость",
                    matchedStudentDisplay = "TARGET",
                    matchedGroup = "G901",
                    studentScore = 64.0,
                    maxScore = 100.0,
                    groupPeerCount = 15,
                    groupMedian = 60.0,
                    studentPercentile = 0.60f,
                ),
            ),
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.PASS_FAIL,
                blueprint = CourseBlueprint(
                    assessmentFormat = AssessmentFormat.PASS_FAIL,
                    passThresholdScore = 60.0,
                    gradingSummary = "Зачёт от 60 баллов",
                ),
            ),
        )
        val result = priorityEngine.evaluate(listOf(passFailSubj), todayEpochDay = 20_000L).single()
        assertEquals(SubjectHealth.AHEAD, result.healthBadge)
        assertTrue(result.strongSpots.any { it.contains("Порог зачёта выполнен") })

        val heuristicBp = DefaultBlueprintSynthesizer.resolve(
            subject = Subject(
                id = "s_pf",
                name = "Иностранный язык",
                rules = AcademicRules(assessmentFormat = AssessmentFormat.PASS_FAIL),
            ),
            grades = passFailSubj.gradeSummaries,
            metrics = emptyList(),
            checklist = emptyList(),
        )
        assertEquals(CourseScoringMode.NUMERIC, heuristicBp.scoringMode)
        val visibleWidgets = heuristicBp.widgets.filter { it.visible }.map { it.type }
        assertEquals(listOf(CourseWidgetType.STATUS), visibleWidgets)
    }

    @Test
    fun `strategic prompt includes live facts and manual temperature without formula anchoring`() {
        val builder = PromptBudgetBuilder()
        val profile = StudentProfile(fullName = "Соколов Алексей", groupCode = "G901", anonymizeCloudPrompts = true)
        val nowMs = 20_000L * 86_400_000L
        val stateBase = CanonicalSubjectState(
            subjectId = "s_1",
            subjectName = "Алгоритмы",
            targetGrade = "A",
            examDaysRemaining = 40,
            rules = AcademicRules(
                manualTemperature = CourseTemperature.CALM,
            ),
            memoryEntries = listOf(
                SubjectMemoryEntry(
                    id = "m1",
                    subjectId = "s_1",
                    category = MemoryCategory.RESULT_OVERRIDE,
                    topicKey = "kr-2",
                    title = "КР-2",
                    detail = "балл=8/10, мед=6.5",
                    observedAtEpochMs = nowMs,
                ),
            ),
        )
        val scores = priorityEngine.evaluate(listOf(stateBase), todayEpochDay = 20_000L)
        val built1 = builder.buildStrategicPrompt(
            profile = profile,
            subjects = listOf(stateBase),
            baselineScores = scores,
            provider = ProviderType.DEEPSEEK,
            todayIsoDate = "2026-12-04",
            todayEpochDay = 20_000L,
        )
        assertTrue(built1.userPrompt.contains("Контекст [свежо, сегодня · Результаты и поправки]: КР-2 — балл=8/10, мед=6.5"))
        assertTrue(built1.systemPrompt.contains("0 срочных курсов"))
        assertTrue(built1.userPrompt.contains("ручной_статус=CALM"))
        assertFalse(built1.userPrompt.contains("приоритет="))
        assertFalse(built1.userPrompt.contains("база="))

        val stateChanged = stateBase.copy(
            memoryEntries = stateBase.memoryEntries + SubjectMemoryEntry(
                id = "m2",
                subjectId = "s_1",
                category = MemoryCategory.LIVE_STATUS,
                topicKey = "hw-wed",
                title = "Сдать ДЗ до среды",
                observedAtEpochMs = nowMs,
            ),
        )
        val built2 = builder.buildStrategicPrompt(
            profile = profile,
            subjects = listOf(stateChanged),
            baselineScores = scores,
            provider = ProviderType.DEEPSEEK,
            todayIsoDate = "2026-12-04",
            todayEpochDay = 20_000L,
        )
        assertNotEquals(built1.dossierHash, built2.dossierHash)
    }
}
