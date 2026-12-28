package io.github.deedtm.omniterm.domain.repository

import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.BatchBlueprintCompileReport
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.ChangeEventSource
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.ImportedScheduleSubject
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ProfileRepository {
    fun observeProfile(): Flow<StudentProfile>
    suspend fun saveProfile(profile: StudentProfile)
}

interface SubjectRepository {
    fun observeSubjects(includeArchived: Boolean = false): Flow<List<Subject>>
    fun observeSubject(subjectId: String): Flow<Subject?>
    suspend fun upsertSubject(subject: Subject)
    suspend fun deleteSubject(subjectId: String)
    fun observeChecklist(subjectId: String): Flow<List<StudyChecklistItem>>
    fun observeAllChecklist(): Flow<List<StudyChecklistItem>>
    suspend fun upsertChecklistItems(items: List<StudyChecklistItem>)
    suspend fun toggleChecklistStatus(itemId: String, newStatus: TaskStatus)
    suspend fun deleteChecklistItem(itemId: String)
    fun observeMetrics(subjectId: String): Flow<List<SubjectMetric>>
    fun observeAllMetrics(): Flow<List<SubjectMetric>>
    suspend fun upsertMetric(metric: SubjectMetric)
    suspend fun upsertMetrics(metrics: List<SubjectMetric>)
    suspend fun deleteMetric(metricId: String)
    fun observeMetricHistory(metricId: String): Flow<List<MetricHistoryPoint>>
    fun observeAllMetricHistory(): Flow<List<MetricHistoryPoint>>
}

interface SourceRepository {
    fun observeSources(subjectId: String): Flow<List<DataSource>>
    fun observeAllSources(): Flow<List<DataSource>>
    suspend fun getSource(sourceId: String): DataSource?
    suspend fun upsertSource(source: DataSource)
    suspend fun deleteSource(sourceId: String)
    fun observeGradeSummaries(subjectId: String): Flow<List<CanonicalGradeSummary>>
    fun observeAllGradeSummaries(): Flow<List<CanonicalGradeSummary>>
    fun observeMaterialIndices(subjectId: String): Flow<List<CanonicalMaterialIndex>>
    fun observeAllMaterialIndices(): Flow<List<CanonicalMaterialIndex>>
    suspend fun clearGradeSummary(sourceId: String)
    suspend fun clearGradeAiNote(sourceId: String)
    suspend fun clearMaterialSummary(sourceId: String)
    suspend fun syncSource(
        sourceId: String,
        allowLlmNormalization: Boolean = false,
        allowAiSheetEvaluation: Boolean = true,
    ): AppResult<DataSource>
    suspend fun inferSheetSchemaWithAi(
        sourceId: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<SheetSchemaMapping>
    suspend fun applyManualSheetMapping(sourceId: String, mapping: SheetSchemaMapping): AppResult<CanonicalGradeSummary?>
    suspend fun normalizeMaterialWithAi(
        sourceId: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<CanonicalMaterialIndex>
    suspend fun compileSubjectBlueprintWithAi(
        subjectId: String,
        userInstruction: String = "",
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<CourseBlueprint>
    suspend fun compileAllSubjectsWithAi(
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ): AppResult<BatchBlueprintCompileReport>
    suspend fun parseInboxWithAi(
        rawText: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
        attachments: List<InboxAttachment> = emptyList(),
    ): AppResult<InboxParseResult>
    suspend fun applyInboxProposals(
        proposals: List<InboxProposal>,
        origin: ChangeEventSource = ChangeEventSource.INBOX_APPLY,
    ): AppResult<Int>
    suspend fun importSubjectsFromSchedule(scheduleUrl: String, groupCode: String): AppResult<List<ImportedScheduleSubject>>
    suspend fun attachLocalDocument(
        subjectId: String,
        uriString: String,
        displayName: String,
        typeHint: SourceType? = null,
    ): AppResult<DataSource>
}

interface PlanRepository {
    fun observeLatestPlan(): Flow<AiStudyPlan?>
    fun observePlanHistory(): Flow<List<AiStudyPlan>>
    fun observeTokenUsage(): Flow<List<TokenUsageRecord>>
    suspend fun savePlan(plan: AiStudyPlan, usage: TokenUsageRecord)
    suspend fun generatePlan(
        systemPrompt: String,
        userPrompt: String,
        dossierHash: String,
        provider: ProviderType,
        modelId: String,
        fallbackWeakSpots: List<String> = emptyList(),
        fallbackStrongSpots: List<String> = emptyList(),
    ): AppResult<AiStudyPlan>
}

interface LlmSettingsRepository {
    fun observeConfig(): Flow<LlmProviderConfig>
    suspend fun saveConfig(config: LlmProviderConfig)
    suspend fun hasApiKey(provider: ProviderType): Boolean
    suspend fun getMaskedApiKey(provider: ProviderType): String
    suspend fun saveApiKey(provider: ProviderType, apiKey: String)
    suspend fun checkAiCoreAvailability(): LlmAvailability
    fun downloadAiCoreModel(): Flow<AiCoreDownloadProgress>
    suspend fun runAiCorePingTest(): AppResult<String>
    suspend fun fetchAvailableModels(provider: ProviderType): AppResult<List<String>>
    suspend fun checkProviderAvailability(provider: ProviderType): LlmAvailability
    suspend fun fetchAccountBalance(provider: ProviderType): ProviderBalanceState
    fun observeDiagnosticLogs(): Flow<List<DiagnosticLogEntry>>
    suspend fun clearDiagnosticLogs()
}

interface BackupRepository {
    suspend fun exportWorkspaceJson(): AppResult<String>
    suspend fun exportWorkspaceMarkdown(): AppResult<String>
    suspend fun importWorkspaceJson(json: String): AppResult<Int>
}

interface AiJobTracker {
    val state: StateFlow<AiJobState>
    fun cancelActive()
    fun dismiss()
    suspend fun <T> runWithKeepAlive(
        label: String,
        notifyTitle: String? = null,
        summarize: (T) -> String? = { null },
        block: suspend () -> T,
    ): T
}

interface AppUpdateRepository {
    val currentVersionName: String
    suspend fun checkForUpdate(): AppResult<io.github.deedtm.omniterm.domain.model.AppUpdateInfo>
}
