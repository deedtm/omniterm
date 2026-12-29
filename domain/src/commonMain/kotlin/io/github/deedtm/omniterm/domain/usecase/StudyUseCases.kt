package io.github.deedtm.omniterm.domain.usecase

import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.engine.CalculationsReportFormatter
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.IcsCalendarExporter
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.engine.WeekOverloadCalculator
import io.github.deedtm.omniterm.domain.model.AiPlanPreview
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.BatchBlueprintCompileReport
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.ImportedScheduleSubject
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.WeekOverloadSummary
import io.github.deedtm.omniterm.domain.model.WidgetDeadlineItem
import io.github.deedtm.omniterm.domain.model.WidgetSnapshot
import io.github.deedtm.omniterm.domain.model.WidgetSubjectItem
import io.github.deedtm.omniterm.domain.repository.AnalyticsRepository
import io.github.deedtm.omniterm.domain.repository.BackupRepository
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class SyncSourceUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        sourceId: String,
        allowLlmNormalization: Boolean = false,
        allowAiSheetEvaluation: Boolean = false,
    ): AppResult<DataSource> {
        return sourceRepository.syncSource(
            sourceId = sourceId,
            allowLlmNormalization = allowLlmNormalization,
            allowAiSheetEvaluation = allowAiSheetEvaluation,
        )
    }
}

data class SyncAllReport(
    val total: Int,
    val succeeded: Int,
    val failedMessages: List<String>,
)

class SyncAllSourcesUseCase(
    private val sourceRepository: SourceRepository,
    private val llmSettingsRepository: LlmSettingsRepository? = null,
) {
    suspend operator fun invoke(
        subjectId: String? = null,
        allowLlmNormalization: Boolean = false,
        allowAiSheetEvaluation: Boolean = false,
    ): SyncAllReport = supervisorScope {
        val sources = if (subjectId == null) {
            sourceRepository.observeAllSources().first()
        } else {
            sourceRepository.observeSources(subjectId).first()
        }
        if (sources.isEmpty()) return@supervisorScope SyncAllReport(0, 0, emptyList())

        val isLocalAi = llmSettingsRepository?.observeConfig()?.first()?.activeProvider?.isLocal == true
        val runSequentially = (allowLlmNormalization || allowAiSheetEvaluation) && isLocalAi

        val results = if (runSequentially) {
            sources.map { source ->
                source.title to sourceRepository.syncSource(
                    sourceId = source.id,
                    allowLlmNormalization = allowLlmNormalization,
                    allowAiSheetEvaluation = allowAiSheetEvaluation,
                )
            }
        } else {
            sources.map { source ->
                async {
                    source.title to sourceRepository.syncSource(
                        sourceId = source.id,
                        allowLlmNormalization = allowLlmNormalization,
                        allowAiSheetEvaluation = allowAiSheetEvaluation,
                    )
                }
            }.awaitAll()
        }

        val failures = results.mapNotNull { (title, res) ->
            (res as? AppResult.Failure)?.let { "$title: ${it.error.message}" }
        }
        SyncAllReport(
            total = results.size,
            succeeded = results.size - failures.size,
            failedMessages = failures,
        )
    }
}

class InferSheetSchemaWithAiUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        sourceId: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<SheetSchemaMapping> {
        return sourceRepository.inferSheetSchemaWithAi(
            sourceId = sourceId,
            overrideProvider = overrideProvider,
            overrideModelId = overrideModelId,
        )
    }
}

class NormalizeMaterialWithAiUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        sourceId: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<CanonicalMaterialIndex> {
        return sourceRepository.normalizeMaterialWithAi(
            sourceId = sourceId,
            overrideProvider = overrideProvider,
            overrideModelId = overrideModelId,
        )
    }
}

class CompileSubjectBlueprintUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        subjectId: String,
        userInstruction: String = "",
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<CourseBlueprint> {
        return sourceRepository.compileSubjectBlueprintWithAi(
            subjectId = subjectId,
            userInstruction = userInstruction,
            overrideProvider = overrideProvider,
            overrideModelId = overrideModelId,
        )
    }
}

class CompileAllSubjectsWithAiUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<BatchBlueprintCompileReport> {
        return sourceRepository.compileAllSubjectsWithAi(
            overrideProvider = overrideProvider,
            overrideModelId = overrideModelId,
        )
    }
}

class ParseInboxWithAiUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        rawText: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
        attachments: List<InboxAttachment> = emptyList(),
    ): AppResult<InboxParseResult> {
        return sourceRepository.parseInboxWithAi(
            rawText = rawText,
            overrideProvider = overrideProvider,
            overrideModelId = overrideModelId,
            attachments = attachments,
        )
    }
}

class ApplyInboxProposalsUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(proposals: List<InboxProposal>): AppResult<Int> {
        return sourceRepository.applyInboxProposals(proposals)
    }
}

class ImportSubjectsFromScheduleUseCase(
    private val sourceRepository: SourceRepository,
    private val subjectRepository: SubjectRepository,
) {
    private val palette = listOf(
        0xFF4F46E5L,
        0xFF0284C7L,
        0xFF059669L,
        0xFFD97706L,
        0xFFDC2626L,
        0xFF7C3AEDL,
        0xFF0D9488L,
    )

    @OptIn(ExperimentalUuidApi::class)
    suspend operator fun invoke(scheduleUrl: String, groupCode: String): AppResult<List<Subject>> {
        val importedResult = sourceRepository.importSubjectsFromSchedule(scheduleUrl, groupCode)
        val imported: List<ImportedScheduleSubject> = when (importedResult) {
            is AppResult.Failure -> return importedResult
            is AppResult.Success -> importedResult.value
        }

        val existing = subjectRepository.observeSubjects(includeArchived = true).first()
        val existingByName = existing.associateBy { it.name.trim().lowercase() }
        val createdOrUpdated = mutableListOf<Subject>()

        imported.forEachIndexed { idx, item ->
            val match = existingByName[item.name.trim().lowercase()]
            val subject = if (match != null) {
                match.copy(
                    weeklyClassHours = item.weeklyClassHours,
                    submissionDaysOfWeek = match.submissionDaysOfWeek.ifEmpty { item.classDaysOfWeek },
                    archived = false,
                )
            } else {
                Subject(
                    id = Uuid.random().toString(),
                    name = item.name,
                    colorHex = palette[(existing.size + idx) % palette.size],
                    weeklyClassHours = item.weeklyClassHours,
                    submissionDaysOfWeek = item.classDaysOfWeek,
                )
            }
            subjectRepository.upsertSubject(subject)
            createdOrUpdated.add(subject)
        }
        return AppResult.Success(createdOrUpdated)
    }
}

class AttachLocalDocumentUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        subjectId: String,
        uriString: String,
        displayName: String,
        typeHint: SourceType? = null,
    ): AppResult<DataSource> = sourceRepository.attachLocalDocument(subjectId, uriString, displayName, typeHint)
}

class PreviewAiPlanGenerationUseCase(
    private val observeDashboard: ObserveDashboardUseCase,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val promptBudgetBuilder: PromptBudgetBuilder,
    private val priorityEngine: DeterministicPriorityEngine,
) {
    suspend operator fun invoke(
        overrideProvider: ProviderType? = null,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): AppResult<AiPlanPreview> {
        val state = observeDashboard(todayEpochDay).first()
        val activeStates = state.canonicalStates.filter {
            it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED
        }
        if (activeStates.isEmpty()) {
            return AppResult.Failure(AppError.Parse("Нет активных курсов для плана"))
        }
        val config = llmSettingsRepository.observeConfig().first()
        val provider = overrideProvider ?: config.activeProvider
        val modelId = config.selectedModelByProvider[provider]?.takeIf { it.isNotBlank() }
            ?: provider.defaultModels.firstOrNull().orEmpty()

        val scores = priorityEngine.evaluate(activeStates, todayEpochDay)
        val built = promptBudgetBuilder.buildStrategicPrompt(
            profile = state.profile,
            subjects = activeStates,
            baselineScores = scores,
            provider = provider,
            todayIsoDate = DateTimeUtils.formatIsoDate(todayEpochDay),
            todayEpochDay = todayEpochDay,
        )
        val isCacheHit = state.latestAiPlan?.dossierHash == built.dossierHash &&
            state.latestAiPlan.providerId == provider.name &&
            state.latestAiPlan.modelId == modelId

        val changedNames = if (state.latestAiPlan == null) {
            activeStates.map { it.subjectName }
        } else {
            val prevAllocNames = state.latestAiPlan.allocations.map { it.subjectName }.toSet()
            activeStates.filter { st ->
                st.subjectName !in prevAllocNames ||
                    st.gradeSummaries.any { (it.scoreDeltaSinceLastSync ?: 0.0) != 0.0 }
            }.map { it.subjectName }.ifEmpty {
                if (isCacheHit) emptyList() else activeStates.map { it.subjectName }
            }
        }

        val estCompletion = if (provider == ProviderType.AICORE_LOCAL) 380 else 650
        val estCost = TokenEstimator.estimateCostUsd(
            modelId = modelId,
            promptTokens = built.estimatedPromptTokens,
            cachedPromptTokens = 0,
            completionTokens = estCompletion,
        )

        return AppResult.Success(
            AiPlanPreview(
                provider = provider,
                modelId = modelId,
                dossierHash = built.dossierHash,
                isCacheHit = isCacheHit,
                isAnonymized = built.isAnonymized,
                changedSubjectNames = changedNames,
                estimatedPromptTokens = built.estimatedPromptTokens,
                estimatedCostUsd = estCost,
                subjectCount = activeStates.size,
            ),
        )
    }
}

class GenerateAiStudyPlanUseCase(
    private val observeDashboard: ObserveDashboardUseCase,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val planRepository: PlanRepository,
    private val promptBudgetBuilder: PromptBudgetBuilder,
    private val priorityEngine: DeterministicPriorityEngine,
) {
    @OptIn(ExperimentalUuidApi::class)
    suspend operator fun invoke(
        forceRegenerate: Boolean = false,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): AppResult<AiStudyPlan> {
        val state = observeDashboard(todayEpochDay).first()
        val activeStates = state.canonicalStates.filter {
            it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED
        }
        if (state.canonicalStates.isEmpty()) {
            return AppResult.Failure(AppError.Parse("Добавь курсы перед генерацией плана"))
        }
        if (activeStates.isEmpty()) {
            val nowMs = DateTimeUtils.currentEpochMillis()
            val calmPlan = AiStudyPlan(
                id = Uuid.random().toString(),
                generatedAtEpochMs = nowMs,
                providerId = "DETERMINISTIC",
                modelId = "calm-all-done",
                dossierHash = "all-completed",
                executiveSummary = "Все курсы завершены — можно отдыхать.",
            )
            planRepository.savePlan(
                calmPlan,
                io.github.deedtm.omniterm.domain.model.TokenUsageRecord(
                    id = Uuid.random().toString(),
                    timestampEpochMs = nowMs,
                    providerId = "DETERMINISTIC",
                    modelId = "calm-all-done",
                    operation = "STRATEGIC_PLAN",
                    promptTokens = 0,
                    cachedPromptTokens = 0,
                    completionTokens = 0,
                    estimatedCostUsd = 0.0,
                ),
            )
            return AppResult.Success(calmPlan)
        }

        val config = llmSettingsRepository.observeConfig().first()
        val provider = overrideProvider ?: config.activeProvider
        val modelId = overrideModelId?.takeIf { it.isNotBlank() }
            ?: config.selectedModelByProvider[provider]?.takeIf { it.isNotBlank() }
            ?: provider.defaultModels.firstOrNull()
            ?: "default"

        val scores = priorityEngine.evaluate(activeStates, todayEpochDay)
        val built = promptBudgetBuilder.buildStrategicPrompt(
            profile = state.profile,
            subjects = activeStates,
            baselineScores = scores,
            provider = provider,
            todayIsoDate = DateTimeUtils.formatIsoDate(todayEpochDay),
            todayEpochDay = todayEpochDay,
        )

        val existing = state.latestAiPlan
        if (!forceRegenerate &&
            existing != null &&
            existing.dossierHash == built.dossierHash &&
            existing.providerId == provider.name &&
            existing.modelId == modelId
        ) {
            return AppResult.Success(existing)
        }

        val fallbackWeak = scores.flatMap { sc -> sc.weakSpots.take(1).map { "${sc.subjectName}: $it" } }.take(3)
        val fallbackStrong = scores.flatMap { sc -> sc.strongSpots.take(1).map { "${sc.subjectName}: $it" } }.take(3)
        return planRepository.generatePlan(
            systemPrompt = built.systemPrompt,
            userPrompt = built.userPrompt,
            dossierHash = built.dossierHash,
            provider = provider,
            modelId = modelId,
            fallbackWeakSpots = fallbackWeak,
            fallbackStrongSpots = fallbackStrong,
        )
    }
}

class ObserveCalendarScheduleUseCase(
    private val subjectRepository: SubjectRepository,
    private val profileRepository: ProfileRepository,
) {
    operator fun invoke(
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
        weeksBefore: Int = 1,
        weeksAfter: Int = 6,
    ): Flow<List<WeekOverloadSummary>> = combine(
        subjectRepository.observeSubjects(includeArchived = false),
        subjectRepository.observeAllChecklist(),
        subjectRepository.observeAllMetrics(),
        profileRepository.observeProfile(),
    ) { subjects, checklist, metrics, profile ->
        WeekOverloadCalculator.buildHorizon(
            subjects = subjects,
            checklist = checklist,
            metrics = metrics,
            todayEpochDay = todayEpochDay,
            weeksBefore = weeksBefore,
            weeksAfter = weeksAfter,
            termEndEpochDay = profile.termEndEpochDay,
        )
    }
}

class ExportCalendarIcsUseCase(
    private val subjectRepository: SubjectRepository,
) {
    suspend operator fun invoke(
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): AppResult<String> = runCatching {
        val subjects = subjectRepository.observeSubjects(includeArchived = false).first()
        val checklist = subjectRepository.observeAllChecklist().first()
        val metrics = subjectRepository.observeAllMetrics().first()
        val events = WeekOverloadCalculator.collectAllExportableEvents(
            subjects = subjects,
            checklist = checklist,
            metrics = metrics,
            todayEpochDay = todayEpochDay,
        )
        IcsCalendarExporter.exportCalendar(events)
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage(it.message ?: "Ошибка экспорта календаря")) },
    )
}

class ObserveChangeFeedUseCase(
    private val analyticsRepository: AnalyticsRepository,
) {
    fun observeEvents(limit: Int = 80): Flow<List<ChangeEvent>> =
        analyticsRepository.observeChangeEvents(limit)

    fun observeUnreadCount(): Flow<Int> =
        analyticsRepository.observeUnreadChangesCount()

    suspend fun markAllRead() = analyticsRepository.markAllChangesRead()

    suspend fun clear() = analyticsRepository.clearChangeEvents()
}

class BuildWidgetSnapshotUseCase(
    private val observeDashboard: ObserveDashboardUseCase,
    private val observeCalendarSchedule: ObserveCalendarScheduleUseCase,
    private val analyticsRepository: AnalyticsRepository? = null,
) {
    suspend operator fun invoke(
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): WidgetSnapshot {
        val dash = observeDashboard(todayEpochDay).first()
        val weeks = observeCalendarSchedule(todayEpochDay, weeksBefore = 0, weeksAfter = 1).first()
        val thisWeek = weeks.firstOrNull()
        val unreadCount = analyticsRepository?.observeUnreadChangesCount()?.first() ?: 0

        val urgent = dash.subjectStatuses.count { it.temperature == CourseTemperature.BURNING }
        val soon = dash.subjectStatuses.count { it.temperature == CourseTemperature.ATTENTION }
        val calm = dash.subjectStatuses.count { it.temperature == CourseTemperature.CALM }

        val headlineTemp = when {
            urgent > 0 -> CourseTemperature.BURNING
            soon > 0 -> CourseTemperature.ATTENTION
            else -> CourseTemperature.CALM
        }
        val headlineText = when {
            dash.subjectStatuses.isEmpty() && dash.completedSubjects.isNotEmpty() -> "Всё сдано"
            dash.subjectStatuses.isEmpty() -> "Добавь курс"
            urgent > 0 -> "Срочно: ${pluralCoursesRuDomain(urgent)}"
            soon > 0 -> "Скоро: ${pluralCoursesRuDomain(soon)}"
            else -> "Всё спокойно"
        }

        val topDeadlines = dash.topActionItems.take(6).map { (subj, item) ->
            WidgetDeadlineItem(
                id = item.id,
                subjectId = subj.id,
                subjectName = subj.name,
                subjectColorHex = subj.colorHex,
                title = item.title,
                dueEpochDay = item.dueEpochDay,
                hasLatePenalty = item.hasLatePenalty,
            )
        }
        val topSubjects = dash.subjectStatuses.take(5).map { st ->
            val scoreText = st.primaryGradeSummary?.studentScore?.let { s ->
                val max = st.primaryGradeSummary.maxScore
                val sFmt = formatCompactNum(s)
                if (max != null) "$sFmt/${formatCompactNum(max)}" else sFmt
            }.orEmpty()
            WidgetSubjectItem(
                id = st.subject.id,
                name = st.subject.name,
                colorHex = st.subject.colorHex,
                temperature = st.temperature.name,
                scoreText = scoreText,
                statusNote = st.statusNote.take(64),
            )
        }

        return WidgetSnapshot(
            generatedAtEpochMs = DateTimeUtils.currentEpochMillis(),
            generatedEpochDay = todayEpochDay,
            headlineTemp = headlineTemp.name,
            headlineText = headlineText,
            urgentCount = urgent,
            soonCount = soon,
            calmCount = calm,
            unreadChangesCount = unreadCount,
            weekLoadLevel = (thisWeek?.level?.name ?: "LIGHT"),
            weekDeadlinesCount = thisWeek?.actionableCount ?: 0,
            topDeadlines = topDeadlines,
            topSubjects = topSubjects,
        )
    }

    private fun pluralCoursesRuDomain(n: Int): String {
        val mod100 = n % 100
        val mod10 = n % 10
        val word = when {
            mod100 in 11..14 -> "курсов"
            mod10 == 1 -> "курс"
            mod10 in 2..4 -> "курса"
            else -> "курсов"
        }
        return "$n $word"
    }

    private fun formatCompactNum(v: Double): String =
        if (abs(v - v.toLong()) < 0.05) v.roundToInt().toString()
        else NumberFormatter.formatDecimal(v, 1)
}

class ExportBackupUseCase(
    private val backupRepository: BackupRepository,
) {
    suspend fun exportJson(): AppResult<String> = backupRepository.exportWorkspaceJson()
    suspend fun exportMarkdown(): AppResult<String> = backupRepository.exportWorkspaceMarkdown()
}

class ImportBackupUseCase(
    private val backupRepository: BackupRepository,
) {
    suspend operator fun invoke(json: String): AppResult<Int> = backupRepository.importWorkspaceJson(json)
}

class ExportCalculationsReportUseCase(
    private val observeDashboard: ObserveDashboardUseCase,
    private val sourceRepository: SourceRepository,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val promptBudgetBuilder: PromptBudgetBuilder,
) {
    suspend operator fun invoke(
        anonymizePersonalInfo: Boolean = true,
        includeAiPrompt: Boolean = false,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): AppResult<String> = runCatching {
        val dashboard = observeDashboard(todayEpochDay).first()
        val sources = sourceRepository.observeAllSources().first()
        val aiPrompt = if (includeAiPrompt && dashboard.canonicalStates.isNotEmpty()) {
            val cfg = llmSettingsRepository.observeConfig().first()
            val provider = cfg.activeProvider
            promptBudgetBuilder.buildStrategicPrompt(
                profile = dashboard.profile,
                subjects = dashboard.canonicalStates,
                baselineScores = dashboard.deterministicScores,
                provider = provider,
                todayIsoDate = DateTimeUtils.formatIsoDate(todayEpochDay),
                todayEpochDay = todayEpochDay,
            ).userPrompt
        } else {
            null
        }
        CalculationsReportFormatter.format(
            dashboard = dashboard,
            sources = sources,
            todayEpochDay = todayEpochDay,
            anonymizePersonalInfo = anonymizePersonalInfo,
            aiPromptText = aiPrompt,
        )
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage(it.message ?: "Ошибка выгрузки расчётов")) },
    )
}
