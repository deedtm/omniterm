package io.github.deedtm.omniterm.domain.usecase

import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.domain.engine.CalculationsReportFormatter
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.AiPlanPreview
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.BatchBlueprintCompileReport
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.ImportedScheduleSubject
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.repository.BackupRepository
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class SyncSourceUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(sourceId: String, allowLlmNormalization: Boolean = false): AppResult<DataSource> {
        return sourceRepository.syncSource(sourceId, allowLlmNormalization)
    }
}

data class SyncAllReport(
    val total: Int,
    val succeeded: Int,
    val failedMessages: List<String>,
)

class SyncAllSourcesUseCase(
    private val sourceRepository: SourceRepository,
) {
    suspend operator fun invoke(
        subjectId: String? = null,
        allowLlmNormalization: Boolean = false,
    ): SyncAllReport = supervisorScope {
        val sources = if (subjectId == null) {
            sourceRepository.observeAllSources().first()
        } else {
            sourceRepository.observeSources(subjectId).first()
        }
        if (sources.isEmpty()) return@supervisorScope SyncAllReport(0, 0, emptyList())

        val results = sources.map { source ->
            async { source.title to sourceRepository.syncSource(source.id, allowLlmNormalization) }
        }.awaitAll()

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
        attachments: List<io.github.deedtm.omniterm.domain.model.InboxAttachment> = emptyList(),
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
        if (state.canonicalStates.isEmpty()) {
            return AppResult.Failure(AppError.Parse("Сначала добавьте хотя бы один предмет"))
        }
        val config = llmSettingsRepository.observeConfig().first()
        val provider = overrideProvider ?: config.activeProvider
        val modelId = config.selectedModelByProvider[provider]?.takeIf { it.isNotBlank() }
            ?: provider.defaultModels.firstOrNull().orEmpty()

        val scores = priorityEngine.evaluate(state.canonicalStates, todayEpochDay)
        val built = promptBudgetBuilder.buildStrategicPrompt(
            profile = state.profile,
            subjects = state.canonicalStates,
            baselineScores = scores,
            provider = provider,
            todayIsoDate = DateTimeUtils.formatIsoDate(todayEpochDay),
        )
        val isCacheHit = state.latestAiPlan?.dossierHash == built.dossierHash &&
            state.latestAiPlan.providerId == provider.name &&
            state.latestAiPlan.modelId == modelId

        val changedNames = if (state.latestAiPlan == null) {
            state.canonicalStates.map { it.subjectName }
        } else {
            val prevAllocNames = state.latestAiPlan.allocations.map { it.subjectName }.toSet()
            state.canonicalStates.filter { st ->
                st.subjectName !in prevAllocNames ||
                    st.gradeSummaries.any { (it.scoreDeltaSinceLastSync ?: 0.0) != 0.0 }
            }.map { it.subjectName }.ifEmpty {
                if (isCacheHit) emptyList() else state.canonicalStates.map { it.subjectName }
            }
        }

        val estCompletion = 650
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
                subjectCount = state.canonicalStates.size,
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
    suspend operator fun invoke(
        forceRegenerate: Boolean = false,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): AppResult<AiStudyPlan> {
        val state = observeDashboard(todayEpochDay).first()
        if (state.canonicalStates.isEmpty()) {
            return AppResult.Failure(AppError.Parse("Добавьте предметы перед генерацией плана"))
        }

        val config = llmSettingsRepository.observeConfig().first()
        val provider = overrideProvider ?: config.activeProvider
        val modelId = overrideModelId?.takeIf { it.isNotBlank() }
            ?: config.selectedModelByProvider[provider]?.takeIf { it.isNotBlank() }
            ?: provider.defaultModels.firstOrNull()
            ?: "default"

        val scores = priorityEngine.evaluate(state.canonicalStates, todayEpochDay)
        val built = promptBudgetBuilder.buildStrategicPrompt(
            profile = state.profile,
            subjects = state.canonicalStates,
            baselineScores = scores,
            provider = provider,
            todayIsoDate = DateTimeUtils.formatIsoDate(todayEpochDay),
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

        return planRepository.generatePlan(
            systemPrompt = built.systemPrompt,
            userPrompt = built.userPrompt,
            dossierHash = built.dossierHash,
            provider = provider,
            modelId = modelId,
        )
    }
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
