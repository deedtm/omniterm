package io.github.deedtm.omniterm.domain.usecase

import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.CanonicalChecklistSummary
import io.github.deedtm.omniterm.domain.model.CanonicalDeadlineInfo
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DeterministicSubjectScore
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

enum class TemperatureSource(val labelRu: String) {
    MANUAL("Вручную"),
    AI("ИИ"),
    AUTO("Авто"),
}

data class DashboardSubjectStatus(
    val subject: Subject,
    val temperature: CourseTemperature,
    val temperatureSource: TemperatureSource,
    val statusNote: String,
    val primaryGradeSummary: CanonicalGradeSummary?,
    val examDaysRemaining: Int?,
    val daysUntilNextSubmission: Int?,
    val activeFactsCount: Int,
    val aiPriorityRank: Int?,
    val fallbackUrgencyScore: Int,
)

data class DashboardState(
    val profile: StudentProfile = StudentProfile(),
    val subjects: List<Subject> = emptyList(),
    val canonicalStates: List<CanonicalSubjectState> = emptyList(),
    val deterministicScores: List<DeterministicSubjectScore> = emptyList(),
    val subjectStatuses: List<DashboardSubjectStatus> = emptyList(),
    val topActionItems: List<Pair<Subject, StudyChecklistItem>> = emptyList(),
    val latestAiPlan: AiStudyPlan? = null,
    val isAiPlanStale: Boolean = false,
    val lastSyncedEpochMs: Long? = null,
)

class ObserveDashboardUseCase(
    private val profileRepository: ProfileRepository,
    private val subjectRepository: SubjectRepository,
    private val sourceRepository: SourceRepository,
    private val planRepository: PlanRepository,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val priorityEngine: DeterministicPriorityEngine,
    private val promptBudgetBuilder: PromptBudgetBuilder,
) {
    operator fun invoke(todayEpochDay: Long = DateTimeUtils.currentEpochDay()): Flow<DashboardState> {
        val coreFlow = combine(
            profileRepository.observeProfile(),
            subjectRepository.observeSubjects(includeArchived = false),
            sourceRepository.observeAllSources(),
            sourceRepository.observeAllGradeSummaries(),
            sourceRepository.observeAllMaterialIndices(),
        ) { profile, subjects, sources, grades, materials ->
            CoreSnapshot(profile, subjects, sources, grades, materials)
        }

        val activityFlow = combine(
            subjectRepository.observeAllChecklist(),
            subjectRepository.observeAllMetrics(),
            subjectRepository.observeAllMetricHistory(),
            planRepository.observeLatestPlan(),
            llmSettingsRepository.observeConfig(),
        ) { checklist, metrics, metricHistory, latestPlan, llmConfig ->
            ActivitySnapshot(checklist, metrics, metricHistory, latestPlan, llmConfig)
        }

        return combine(coreFlow, activityFlow) { snap, activity ->
            val sourcesBySubject = snap.sources.groupBy { it.subjectId }
            val gradesBySourceId = snap.grades.associateBy { it.sourceId }
            val materialsBySourceId = snap.materials.associateBy { it.sourceId }
            val filteredChecklist = activity.checklist.filter { item ->
                // Ignore legacy auto-imported undated lecture/exam-question items; keep dated events and manual tasks
                item.dueEpochDay != null || item.sourceId == null
            }
            val checklistBySubject = filteredChecklist.groupBy { it.subjectId }
            val metricsBySubject = activity.metrics.groupBy { it.subjectId }
            val historyByMetricId = activity.metricHistory.groupBy { it.metricId }
            val termDaysRemaining = snap.profile.termEndEpochDay?.let { (it - todayEpochDay).toInt() }
            val todayIsoDow = DateTimeUtils.isoDayOfWeek(todayEpochDay)

            val canonicalStates = snap.subjects.map { subject ->
                val subjSources = sourcesBySubject[subject.id].orEmpty()
                val subjGrades = subjSources.mapNotNull { gradesBySourceId[it.id] }
                val subjMaterials = subjSources.mapNotNull { materialsBySourceId[it.id] }
                val subjMetrics = metricsBySubject[subject.id].orEmpty()
                val subjHistory = subjMetrics.flatMap { historyByMetricId[it.id].orEmpty() }
                val subjTasks = checklistBySubject[subject.id].orEmpty()
                val pending = subjTasks.filter {
                    it.status == TaskStatus.TODO || it.status == TaskStatus.IN_PROGRESS
                }
                val overdue = pending.count { it.dueEpochDay != null && it.dueEpochDay < todayEpochDay }
                val examDays = subject.examEpochDay?.let { (it - todayEpochDay).toInt() }
                val nextSubDays = computeDaysUntilNextSubmission(subject.submissionDaysOfWeek, todayIsoDow)
                val sortedPending = pending.sortedWith(
                    compareBy<StudyChecklistItem> { it.dueEpochDay ?: Long.MAX_VALUE }
                        .thenByDescending { it.hasLatePenalty }
                        .thenBy { it.sortOrder },
                )

                CanonicalSubjectState(
                    subjectId = subject.id,
                    subjectName = subject.name,
                    targetGrade = subject.targetGrade,
                    examDaysRemaining = examDays,
                    termDaysRemaining = termDaysRemaining,
                    daysUntilNextSubmission = nextSubDays,
                    weeklyClassHours = subject.weeklyClassHours,
                    gradeSummaries = subjGrades,
                    metrics = subjMetrics,
                    metricHistory = subjHistory,
                    upcomingDeadlines = sortedPending.take(6).map { item ->
                        CanonicalDeadlineInfo(
                            title = item.title,
                            kind = item.kind,
                            daysUntilDue = item.dueEpochDay?.let { (it - todayEpochDay).toInt() },
                            hasLatePenalty = item.hasLatePenalty,
                            maxLateWeeks = item.maxLateWeeks,
                        )
                    },
                    checklistSummary = CanonicalChecklistSummary(
                        total = subjTasks.size,
                        done = subjTasks.count { it.status == TaskStatus.DONE },
                        inProgress = subjTasks.count { it.status == TaskStatus.IN_PROGRESS },
                        overdue = overdue,
                        upcomingTitles = sortedPending.take(6).map { it.title },
                    ),
                    materialSummaries = subjMaterials,
                    rules = subject.rules,
                )
            }

            val scores = priorityEngine.evaluate(canonicalStates, todayEpochDay)
            val scoresById = scores.associateBy { it.subjectId }
            val stateById = canonicalStates.associateBy { it.subjectId }
            val urgencyMap = scores.associateBy({ it.subjectId }, { it.urgencyScore })
            val subjectMap = snap.subjects.associateBy { it.id }
            val aiAllocsByLowerName = activity.latestPlan?.allocations
                .orEmpty()
                .associateBy { it.subjectName.trim().lowercase() }

            val subjectStatuses = snap.subjects.map { subj ->
                val state = stateById[subj.id]
                val det = scoresById[subj.id]
                val aiAlloc = aiAllocsByLowerName[subj.name.trim().lowercase()]
                    ?: activity.latestPlan?.allocations?.firstOrNull { alloc ->
                        val a = alloc.subjectName.trim().lowercase()
                        val b = subj.name.trim().lowercase()
                        a.isNotEmpty() && (a.contains(b) || b.contains(a))
                    }
                val activeFacts = subj.rules.activeFacts.filter { !it.resolved }

                val manualTemp = subj.rules.manualTemperature
                val aiTemp = aiAlloc?.resolvedTemperature()
                val (temp, source) = when {
                    manualTemp != null -> manualTemp to TemperatureSource.MANUAL
                    aiTemp != null -> aiTemp to TemperatureSource.AI
                    else -> deriveCalmAutoTemperature(state, det) to TemperatureSource.AUTO
                }

                val note = when {
                    aiAlloc != null && aiAlloc.statusNote.isNotBlank() -> aiAlloc.statusNote
                    activeFacts.isNotEmpty() -> {
                        val latest = activeFacts.maxByOrNull { it.createdAtEpochMs } ?: activeFacts.first()
                        "${latest.kind.labelRu}: ${latest.title}"
                    }
                    det?.weakSpots?.isNotEmpty() == true -> det.weakSpots.first()
                    state?.examDaysRemaining != null -> "До экзамена ${state.examDaysRemaining} дн."
                    else -> "Ровный темп"
                }

                DashboardSubjectStatus(
                    subject = subj,
                    temperature = temp,
                    temperatureSource = source,
                    statusNote = note,
                    primaryGradeSummary = det?.primaryGradeSummary,
                    examDaysRemaining = state?.examDaysRemaining,
                    daysUntilNextSubmission = state?.daysUntilNextSubmission,
                    activeFactsCount = activeFacts.size,
                    aiPriorityRank = aiAlloc?.priorityRank,
                    fallbackUrgencyScore = det?.urgencyScore ?: 20,
                )
            }.sortedWith(
                compareBy<DashboardSubjectStatus> { it.temperature.severityRank }
                    .thenBy { it.aiPriorityRank ?: Int.MAX_VALUE }
                    .thenByDescending { it.fallbackUrgencyScore }
                    .thenBy { it.subject.name.lowercase() },
            )

            val topActions = filteredChecklist
                .filter { it.status == TaskStatus.TODO || it.status == TaskStatus.IN_PROGRESS }
                .filter { item ->
                    val due = item.dueEpochDay
                    val maxWeeks = item.maxLateWeeks
                    if (due == null || maxWeeks == null || due >= todayEpochDay) {
                        true
                    } else {
                        val weeksLate = (((todayEpochDay - due) - 1) / 7) + 1
                        weeksLate <= maxWeeks
                    }
                }
                .mapNotNull { item -> subjectMap[item.subjectId]?.let { subj -> subj to item } }
                .sortedWith(
                    compareBy<Pair<Subject, StudyChecklistItem>> { (_, item) ->
                        when {
                            item.dueEpochDay != null && item.dueEpochDay < todayEpochDay && item.hasLatePenalty -> 0
                            item.dueEpochDay != null && item.dueEpochDay < todayEpochDay -> 1
                            else -> 2
                        }
                    }
                        .thenBy { (_, item) -> item.dueEpochDay ?: Long.MAX_VALUE }
                        .thenByDescending { (_, item) -> item.hasLatePenalty }
                        .thenByDescending { (subj, _) -> urgencyMap[subj.id] ?: 0 }
                        .thenBy { (_, item) -> item.sortOrder },
                )
                .take(4)

            val builtPrompt = if (canonicalStates.isNotEmpty()) {
                promptBudgetBuilder.buildStrategicPrompt(
                    profile = snap.profile,
                    subjects = canonicalStates,
                    baselineScores = scores,
                    provider = activity.llmConfig.activeProvider,
                    todayIsoDate = DateTimeUtils.formatIsoDate(todayEpochDay),
                )
            } else {
                null
            }

            val isStale = activity.latestPlan != null &&
                builtPrompt != null &&
                activity.latestPlan.dossierHash != builtPrompt.dossierHash

            DashboardState(
                profile = snap.profile,
                subjects = snap.subjects,
                canonicalStates = canonicalStates,
                deterministicScores = scores,
                subjectStatuses = subjectStatuses,
                topActionItems = topActions,
                latestAiPlan = activity.latestPlan,
                isAiPlanStale = isStale,
                lastSyncedEpochMs = snap.sources.mapNotNull { it.lastSyncedEpochMs }.maxOrNull(),
            )
        }
    }

    private fun deriveCalmAutoTemperature(
        state: CanonicalSubjectState?,
        det: DeterministicSubjectScore?,
    ): CourseTemperature {
        if (state == null || det == null) return CourseTemperature.CALM
        val hasCriticalBarrier = det.metricForecasts.values.any { it.status == PaceStatus.CRITICAL }
        val hasOverduePenalty = state.upcomingDeadlines.any {
            it.daysUntilDue != null && it.daysUntilDue < 0 && it.hasLatePenalty
        }
        val hasImminentDeadline = state.upcomingDeadlines.any { it.daysUntilDue != null && it.daysUntilDue <= 2 }
        val hasUpcomingWeekDeadline = state.upcomingDeadlines.any { it.daysUntilDue != null && it.daysUntilDue in 3..7 }
        val hasAccelerateBarrier = det.metricForecasts.values.any { it.status == PaceStatus.ACCELERATE }
        val hasOpenLagBeforeClass = det.primaryGradeSummary?.taskComparisons?.any {
            it.isLaggingBehindGroup && !it.isExpired
        } == true && (state.daysUntilNextSubmission != null && state.daysUntilNextSubmission <= 2)
        val examCritical = state.examDaysRemaining != null &&
            (state.examDaysRemaining <= 3 || (state.examDaysRemaining <= 7 && det.healthBadge == SubjectHealth.BEHIND))
        val examApproaching = state.examDaysRemaining != null && state.examDaysRemaining <= 7

        return when {
            hasCriticalBarrier || hasOverduePenalty || det.healthBadge == SubjectHealth.CRITICAL || examCritical ->
                CourseTemperature.BURNING
            hasImminentDeadline || hasOpenLagBeforeClass || hasAccelerateBarrier ||
                hasUpcomingWeekDeadline || examApproaching || det.healthBadge == SubjectHealth.BEHIND ->
                CourseTemperature.ATTENTION
            else -> CourseTemperature.CALM
        }
    }

    private data class CoreSnapshot(
        val profile: StudentProfile,
        val subjects: List<Subject>,
        val sources: List<DataSource>,
        val grades: List<CanonicalGradeSummary>,
        val materials: List<CanonicalMaterialIndex>,
    )

    private data class ActivitySnapshot(
        val checklist: List<StudyChecklistItem>,
        val metrics: List<SubjectMetric>,
        val metricHistory: List<MetricHistoryPoint>,
        val latestPlan: AiStudyPlan?,
        val llmConfig: LlmProviderConfig,
    )

    companion object {
        fun computeDaysUntilNextSubmission(submissionDaysOfWeek: List<Int>, todayIsoDow: Int): Int? {
            if (submissionDaysOfWeek.isEmpty()) return null
            return submissionDaysOfWeek.minOfOrNull { target ->
                val diff = target - todayIsoDow
                if (diff >= 0) diff else diff + 7
            }
        }
    }
}
