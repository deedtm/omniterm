package io.github.deedtm.omniterm.domain.usecase

import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.CanonicalChecklistSummary
import io.github.deedtm.omniterm.domain.model.CanonicalDeadlineInfo
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DeterministicSubjectScore
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectMemoryRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

enum class TemperatureSource(val labelRu: String) {
    MANUAL("Вручную"),
    AI("ИИ"),
    AUTO("Авто"),
    COMPLETED("Сдан"),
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
    val isCompleted: Boolean = false,
)

data class DashboardState(
    val profile: StudentProfile = StudentProfile(),
    val subjects: List<Subject> = emptyList(),
    val canonicalStates: List<CanonicalSubjectState> = emptyList(),
    val deterministicScores: List<DeterministicSubjectScore> = emptyList(),
    val subjectStatuses: List<DashboardSubjectStatus> = emptyList(),
    val completedSubjects: List<DashboardSubjectStatus> = emptyList(),
    val topActionItems: List<Pair<Subject, StudyChecklistItem>> = emptyList(),
    val staleOverdueItems: List<Pair<Subject, StudyChecklistItem>> = emptyList(),
    val memoryEntriesBySubject: Map<String?, List<SubjectMemoryEntry>> = emptyMap(),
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
    private val subjectMemoryRepository: SubjectMemoryRepository? = null,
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

        val memoryFlow = subjectMemoryRepository?.observeAll() ?: flowOf(emptyList())

        return combine(coreFlow, activityFlow, memoryFlow) { snap, activity, allMemories ->
            val sourcesBySubject = snap.sources.groupBy { it.subjectId }
            val gradesBySourceId = snap.grades.associateBy { it.sourceId }
            val materialsBySourceId = snap.materials.associateBy { it.sourceId }
            val memoriesBySubject = allMemories.groupBy { it.subjectId }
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
                val dismissedTitles = subject.rules.dismissedSheetTaskTitles
                    .map { it.trim().lowercase() }
                    .toSet()
                val subjGrades = subjSources.mapNotNull { src ->
                    val raw = gradesBySourceId[src.id] ?: return@mapNotNull null
                    if (dismissedTitles.isEmpty()) {
                        raw
                    } else {
                        raw.copy(
                            taskComparisons = raw.taskComparisons.filterNot {
                                it.taskTitle.trim().lowercase() in dismissedTitles
                            },
                        )
                    }
                }
                val subjMaterials = subjSources.mapNotNull { materialsBySourceId[it.id] }
                val subjMetrics = metricsBySubject[subject.id].orEmpty()
                val subjHistory = subjMetrics.flatMap { historyByMetricId[it.id].orEmpty() }
                val subjTasks = checklistBySubject[subject.id].orEmpty()
                val subjMemories = memoriesBySubject[subject.id].orEmpty()
                val pending = subjTasks.filter {
                    it.status == TaskStatus.TODO || it.status == TaskStatus.IN_PROGRESS
                }
                val freshPending = pending.filterNot { item ->
                    val due = item.dueEpochDay ?: return@filterNot false
                    isStaleOverdue(
                        daysUntilDue = (due - todayEpochDay).toInt(),
                        kind = item.kind,
                        maxLateWeeks = item.maxLateWeeks,
                    )
                }
                val overdue = freshPending.count { it.dueEpochDay != null && it.dueEpochDay < todayEpochDay }
                val examDays = subject.examEpochDay?.let { (it - todayEpochDay).toInt() }
                val nextSubDays = computeDaysUntilNextSubmission(
                    submissionDaysOfWeek = subject.submissionDaysOfWeek,
                    todayIsoDow = todayIsoDow,
                    todayEpochDay = todayEpochDay,
                    classesEndEpochDay = snap.profile.termEndEpochDay,
                    examEpochDay = subject.examEpochDay,
                )
                val sortedPending = freshPending.sortedWith(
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
                    memoryEntries = subjMemories,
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

            val allStatuses = snap.subjects.map { subj ->
                val state = stateById[subj.id]
                val det = scoresById[subj.id]
                val completed = subj.isCompleted
                val aiAlloc = if (completed) {
                    null
                } else {
                    aiAllocsByLowerName[subj.name.trim().lowercase()]
                        ?: activity.latestPlan?.allocations?.firstOrNull { alloc ->
                            val a = alloc.subjectName.trim().lowercase()
                            val b = subj.name.trim().lowercase()
                            a.isNotEmpty() && (a.contains(b) || b.contains(a))
                        }
                }
                val latestSheetTs = state?.gradeSummaries
                    ?.map { it.lastSyncedEpochMs.coerceAtLeast(it.updatedAtEpochMs) }
                    ?.maxOrNull()
                    ?.takeIf { it > 0L }
                val activeMemories = memoriesBySubject[subj.id].orEmpty()
                    .filter { it.decayTier(todayEpochDay, latestSheetTs) != MemoryDecayTier.EXPIRED }
                    .sortedByDescending { it.observedAtEpochMs }

                val manualTemp = subj.rules.manualTemperature
                val aiTemp = aiAlloc?.resolvedTemperature()
                val (temp, source) = when {
                    completed -> CourseTemperature.CALM to TemperatureSource.COMPLETED
                    manualTemp != null -> manualTemp to TemperatureSource.MANUAL
                    aiTemp != null -> {
                        val capped = if (subj.rules.lifecycleStatus == CourseLifecycleStatus.RELAXED && aiTemp == CourseTemperature.BURNING) {
                            CourseTemperature.ATTENTION
                        } else {
                            aiTemp
                        }
                        capped to TemperatureSource.AI
                    }
                    else -> deriveCalmAutoTemperature(state, det) to TemperatureSource.AUTO
                }

                val note = when {
                    completed -> subj.rules.finalResultLabel.ifBlank { "Курс завершён" }
                    aiAlloc != null && aiAlloc.statusNote.isNotBlank() -> aiAlloc.statusNote
                    activeMemories.any { it.category.feedsPlanner && it.decayTier(todayEpochDay, latestSheetTs) == MemoryDecayTier.FRESH } -> {
                        val latest = activeMemories.first {
                            it.category.feedsPlanner && it.decayTier(todayEpochDay, latestSheetTs) == MemoryDecayTier.FRESH
                        }
                        latest.title
                    }
                    det?.weakSpots?.isNotEmpty() == true -> det.weakSpots.first()
                    state?.examDaysRemaining != null && state.examDaysRemaining >= 0 ->
                        "Экзамен через ${state.examDaysRemaining} дн."
                    else -> "Всё ровно"
                }

                DashboardSubjectStatus(
                    subject = subj,
                    temperature = temp,
                    temperatureSource = source,
                    statusNote = note,
                    primaryGradeSummary = det?.primaryGradeSummary,
                    examDaysRemaining = state?.examDaysRemaining,
                    daysUntilNextSubmission = state?.daysUntilNextSubmission,
                    activeFactsCount = activeMemories.size,
                    aiPriorityRank = aiAlloc?.priorityRank,
                    fallbackUrgencyScore = det?.urgencyScore ?: 0,
                    isCompleted = completed,
                )
            }

            val activeStatuses = allStatuses
                .filter { !it.isCompleted }
                .sortedWith(
                    compareBy<DashboardSubjectStatus> { it.temperature.severityRank }
                        .thenBy { it.aiPriorityRank ?: Int.MAX_VALUE }
                        .thenByDescending { it.fallbackUrgencyScore }
                        .thenBy { it.subject.name.lowercase() },
                )

            val completedStatuses = allStatuses
                .filter { it.isCompleted }
                .sortedBy { it.subject.name.lowercase() }

            val pendingActive = filteredChecklist
                .filter { it.status == TaskStatus.TODO || it.status == TaskStatus.IN_PROGRESS }
                .mapNotNull { item ->
                    val subj = subjectMap[item.subjectId] ?: return@mapNotNull null
                    if (subj.isCompleted) return@mapNotNull null
                    subj to item
                }

            val staleOverdueItems = pendingActive.filter { (_, item) ->
                val due = item.dueEpochDay ?: return@filter false
                isStaleOverdue(
                    daysUntilDue = (due - todayEpochDay).toInt(),
                    kind = item.kind,
                    maxLateWeeks = item.maxLateWeeks,
                )
            }
            val staleIds = staleOverdueItems.map { it.second.id }.toSet()

            val topActions = pendingActive
                .filter { (_, item) -> item.id !in staleIds }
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

            val activeCanonicalStates = canonicalStates.filter { st ->
                subjectMap[st.subjectId]?.isCompleted != true
            }

            val dossierHash = if (activeCanonicalStates.isNotEmpty()) {
                promptBudgetBuilder.computeDossierHash(
                    profile = snap.profile,
                    subjects = activeCanonicalStates,
                    baselineScores = scores,
                    todayEpochDay = todayEpochDay,
                )
            } else {
                null
            }

            val isStale = activity.latestPlan != null &&
                dossierHash != null &&
                activity.latestPlan.dossierHash != dossierHash

            DashboardState(
                profile = snap.profile,
                subjects = snap.subjects,
                canonicalStates = canonicalStates,
                deterministicScores = scores,
                subjectStatuses = activeStatuses,
                completedSubjects = completedStatuses,
                topActionItems = topActions,
                staleOverdueItems = staleOverdueItems,
                memoryEntriesBySubject = memoriesBySubject,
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
        if (state.rules.lifecycleStatus == CourseLifecycleStatus.COMPLETED) return CourseTemperature.CALM
        val isRelaxed = state.rules.lifecycleStatus == CourseLifecycleStatus.RELAXED

        val hasCriticalBarrier = det.metricForecasts.values.any { it.status == PaceStatus.CRITICAL }
        val hasOverduePenalty = det.healthBadge != SubjectHealth.AHEAD && state.upcomingDeadlines.any {
            val d = it.daysUntilDue ?: return@any false
            d < 0 && it.hasLatePenalty && !isStaleOverdue(d, it.kind, it.maxLateWeeks)
        }
        val hasImminentDeadline = state.upcomingDeadlines.any { it.daysUntilDue != null && it.daysUntilDue in 0..2 }
        val hasUpcomingWeekDeadline = state.upcomingDeadlines.any { it.daysUntilDue != null && it.daysUntilDue in 3..7 }
        val hasAccelerateBarrier = det.metricForecasts.values.any { it.status == PaceStatus.ACCELERATE }
        val hasOpenLagBeforeClass = det.healthBadge != SubjectHealth.AHEAD &&
            det.primaryGradeSummary?.taskComparisons?.any {
                it.isLaggingBehindGroup && !it.isExpired
            } == true && (state.daysUntilNextSubmission != null && state.daysUntilNextSubmission <= 2)

        val examCritical = state.examDaysRemaining != null &&
            state.examDaysRemaining in 0..3 &&
            det.healthBadge != SubjectHealth.AHEAD
        val examApproaching = state.examDaysRemaining != null &&
            state.examDaysRemaining in 0..7 &&
            det.healthBadge != SubjectHealth.AHEAD

        val rawTemp = when {
            hasCriticalBarrier || hasOverduePenalty || det.healthBadge == SubjectHealth.CRITICAL || examCritical ->
                CourseTemperature.BURNING
            hasImminentDeadline || hasOpenLagBeforeClass || hasAccelerateBarrier ||
                hasUpcomingWeekDeadline || examApproaching || det.healthBadge == SubjectHealth.BEHIND ->
                CourseTemperature.ATTENTION
            else -> CourseTemperature.CALM
        }
        return if (isRelaxed && rawTemp == CourseTemperature.BURNING) CourseTemperature.ATTENTION else rawTemp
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
        const val STALE_OVERDUE_DAYS = 10L

        fun isStaleOverdue(
            daysUntilDue: Int,
            kind: TaskKind,
            maxLateWeeks: Int?,
        ): Boolean {
            if (daysUntilDue >= 0) return false
            val weeksLate = ((-daysUntilDue - 1) / 7) + 1
            if (maxLateWeeks != null) return weeksLate > maxLateWeeks
            val isTestLike = kind == TaskKind.TEST || kind == TaskKind.EXAM_QUESTION
            return (isTestLike && daysUntilDue < -2) || daysUntilDue < -STALE_OVERDUE_DAYS.toInt()
        }

        fun computeDaysUntilNextSubmission(
            submissionDaysOfWeek: List<Int>,
            todayIsoDow: Int,
            todayEpochDay: Long? = null,
            classesEndEpochDay: Long? = null,
            examEpochDay: Long? = null,
        ): Int? {
            val validDays = submissionDaysOfWeek.filter { it in 1..7 }
            if (validDays.isEmpty()) return null
            if (todayEpochDay != null && classesEndEpochDay != null && todayEpochDay > classesEndEpochDay) {
                return null
            }
            val nextDiff = validDays.minOfOrNull { target ->
                val diff = target - todayIsoDow
                if (diff >= 0) diff else diff + 7
            } ?: return null
            if (todayEpochDay != null) {
                val nextEpochDay = todayEpochDay + nextDiff
                if (classesEndEpochDay != null && nextEpochDay > classesEndEpochDay) return null
                if (examEpochDay != null && nextEpochDay > examEpochDay) return null
            }
            return nextDiff
        }
    }
}
