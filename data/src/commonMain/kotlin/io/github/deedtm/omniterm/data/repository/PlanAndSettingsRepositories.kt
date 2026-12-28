@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package io.github.deedtm.omniterm.data.repository

import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.data.ai.AiJobManager
import io.github.deedtm.omniterm.data.ai.JsonExtractor
import io.github.deedtm.omniterm.data.ai.LlmRouter
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.db.AiStudyPlanDao
import io.github.deedtm.omniterm.data.local.db.ChangeEventDao
import io.github.deedtm.omniterm.data.local.db.ChecklistDao
import io.github.deedtm.omniterm.data.local.db.DataSourceDao
import io.github.deedtm.omniterm.data.local.db.GradeHistoryDao
import io.github.deedtm.omniterm.data.local.db.GroupRosterDao
import io.github.deedtm.omniterm.data.local.db.MetricHistoryDao
import io.github.deedtm.omniterm.data.local.db.SubjectDao
import io.github.deedtm.omniterm.data.local.db.SubjectMemoryDao
import io.github.deedtm.omniterm.data.local.db.SubjectMetricDao
import io.github.deedtm.omniterm.data.local.db.TokenUsageDao
import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.data.local.db.toDomain
import io.github.deedtm.omniterm.data.local.db.toEntity
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.AiJobKind
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.engine.GroupOverviewAggregator
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import io.github.deedtm.omniterm.domain.model.WorkspaceBackup
import io.github.deedtm.omniterm.domain.repository.AnalyticsRepository
import io.github.deedtm.omniterm.domain.repository.BackupRepository
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.SubjectMemoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlin.uuid.Uuid

class PlanRepositoryImpl(
    private val aiStudyPlanDao: AiStudyPlanDao,
    private val tokenUsageDao: TokenUsageDao,
    private val preferencesStore: PreferencesStore,
    private val llmRouter: LlmRouter,
    private val logger: DiagnosticLogger,
    private val aiJobManager: AiJobManager,
) : PlanRepository {

    override fun observeLatestPlan(): Flow<AiStudyPlan?> =
        aiStudyPlanDao.observeLatest().map { it?.toDomain() }

    override fun observePlanHistory(): Flow<List<AiStudyPlan>> =
        aiStudyPlanDao.observeHistory().map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeTokenUsage(): Flow<List<TokenUsageRecord>> =
        tokenUsageDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun savePlan(plan: AiStudyPlan, usage: TokenUsageRecord) {
        aiStudyPlanDao.insert(plan.toEntity())
        tokenUsageDao.insert(usage.toEntity())
    }

    override suspend fun generatePlan(
        systemPrompt: String,
        userPrompt: String,
        dossierHash: String,
        provider: ProviderType,
        modelId: String,
        fallbackWeakSpots: List<String>,
        fallbackStrongSpots: List<String>,
    ): AppResult<AiStudyPlan> {
        val label = if (provider.isLocal) "План учёбы (локальный ИИ)" else "План учёбы ($modelId)"
        val estMs = if (provider == ProviderType.AICORE_LOCAL) 45_000L else 14_000L
        return aiJobManager.runExclusive(
            kind = AiJobKind.PLAN_GENERATION,
            label = label,
            provider = provider,
            modelId = modelId,
            estimatedDurationMs = estMs,
            summarizeSuccess = { "Готово: ${it.prioritizedTasks.size} задач" },
        ) {
            val config = preferencesStore.observeLlmConfig().first()
            val client = llmRouter.providerFor(provider, config)
            val maxTokens = if (provider == ProviderType.AICORE_LOCAL) 520 else 8192
            val raw = when (val res = client.completeJson(systemPrompt, userPrompt, modelId, maxOutputTokens = maxTokens)) {
                is AppResult.Failure -> return@runExclusive res
                is AppResult.Success -> res.value
            }

            val now = DateTimeUtils.currentEpochMillis()
            val usedModel = raw.modelUsed.ifBlank { modelId }
            val cost = TokenEstimator.estimateCostUsd(
                modelId = usedModel,
                promptTokens = raw.promptTokens,
                cachedPromptTokens = raw.cachedPromptTokens,
                completionTokens = raw.completionTokens,
            )

            val (plan, parseErr) = JsonExtractor.parsePlanWithError(
                rawContent = raw.content,
                id = Uuid.random().toString(),
                generatedAtEpochMs = now,
                providerId = provider.name,
                modelId = usedModel,
                dossierHash = dossierHash,
                promptTokens = raw.promptTokens,
                cachedPromptTokens = raw.cachedPromptTokens,
                completionTokens = raw.completionTokens,
                estimatedCostUsd = cost,
            )
            if (plan == null) {
                logger.error(
                    "PlanRepo",
                    "Не удалось распарсить JSON плана от ${provider.name}/$usedModel: ${parseErr ?: "пустой результат"}",
                    raw.content.take(1500),
                )
                return@runExclusive AppResult.Failure(
                    AppError.Parse("Модель вернула ответ с ошибкой JSON (подробности в журнале диагностики)"),
                )
            }

            val usage = TokenUsageRecord(
                id = Uuid.random().toString(),
                timestampEpochMs = now,
                providerId = provider.name,
                modelId = usedModel,
                operation = "STRATEGIC_PLAN",
                promptTokens = raw.promptTokens,
                cachedPromptTokens = raw.cachedPromptTokens,
                completionTokens = raw.completionTokens,
                estimatedCostUsd = cost,
            )
            val mergedPlan = plan.copy(
                weakSpots = plan.weakSpots.ifEmpty { fallbackWeakSpots },
                strongSpots = plan.strongSpots.ifEmpty { fallbackStrongSpots },
            )
            savePlan(mergedPlan, usage)
            logger.info("PlanRepo", "План сохранён ($usedModel): вх=${raw.promptTokens}, вых=${raw.completionTokens}")
            AppResult.Success(mergedPlan)
        }
    }
}

class LlmSettingsRepositoryImpl(
    private val preferencesStore: PreferencesStore,
    private val llmRouter: LlmRouter,
    private val logger: DiagnosticLogger,
    private val aiJobManager: AiJobManager,
) : LlmSettingsRepository {

    override fun observeConfig(): Flow<LlmProviderConfig> = preferencesStore.observeLlmConfig()

    override suspend fun saveConfig(config: LlmProviderConfig) {
        preferencesStore.saveLlmConfig(config)
    }

    override suspend fun hasApiKey(provider: ProviderType): Boolean {
        if (provider.isLocal) return true
        return preferencesStore.getApiKey(provider).isNotBlank()
    }

    override suspend fun getMaskedApiKey(provider: ProviderType): String {
        val raw = preferencesStore.getApiKey(provider)
        if (raw.isBlank()) return ""
        return if (raw.length <= 8) "••••" else "${raw.take(4)}••••${raw.takeLast(4)}"
    }

    override suspend fun saveApiKey(provider: ProviderType, apiKey: String) {
        preferencesStore.saveApiKey(provider, apiKey)
    }

    override suspend fun checkAiCoreAvailability(): LlmAvailability =
        llmRouter.aiCoreProvider.checkAvailability()

    override fun downloadAiCoreModel(): Flow<AiCoreDownloadProgress> =
        llmRouter.aiCoreProvider.downloadModel()

    override suspend fun runAiCorePingTest(): AppResult<String> =
        aiJobManager.runExclusive(
            kind = AiJobKind.CONNECTION_PING,
            label = "Тест Gemini Nano",
            provider = ProviderType.AICORE_LOCAL,
            modelId = "gemini-nano",
            estimatedDurationMs = 3_000L,
            summarizeSuccess = { it },
        ) {
            llmRouter.aiCoreProvider.runPingTest()
        }

    override suspend fun fetchAvailableModels(provider: ProviderType): AppResult<List<String>> {
        val config = preferencesStore.observeLlmConfig().first()
        return llmRouter.providerFor(provider, config).listModels()
    }

    override suspend fun checkProviderAvailability(provider: ProviderType): LlmAvailability {
        val config = preferencesStore.observeLlmConfig().first()
        return llmRouter.providerFor(provider, config).checkAvailability()
    }

    override suspend fun fetchAccountBalance(provider: ProviderType): ProviderBalanceState {
        if (provider.isLocal) return ProviderBalanceState.Idle
        val config = preferencesStore.observeLlmConfig().first()
        return llmRouter.providerFor(provider, config).fetchBalance()
    }

    override fun observeDiagnosticLogs(): Flow<List<DiagnosticLogEntry>> =
        logger.observeLogs()

    override suspend fun clearDiagnosticLogs() {
        logger.clear()
    }
}

class BackupRepositoryImpl(
    private val preferencesStore: PreferencesStore,
    private val subjectDao: SubjectDao,
    private val dataSourceDao: DataSourceDao,
    private val checklistDao: ChecklistDao,
    private val metricDao: SubjectMetricDao,
    private val metricHistoryDao: MetricHistoryDao,
    private val studyInfoNoteDao: io.github.deedtm.omniterm.data.local.db.StudyInfoNoteDao,
    private val subjectMemoryDao: SubjectMemoryDao,
) : BackupRepository {

    override suspend fun exportWorkspaceJson(): AppResult<String> = runCatching {
        val backup = WorkspaceBackup(
            exportedAtEpochMs = DateTimeUtils.currentEpochMillis(),
            profile = preferencesStore.observeProfile().first(),
            subjects = subjectDao.observeSubjects(includeArchived = true).first().map { it.toDomain() },
            sources = dataSourceDao.observeAll().first().map { it.toDomain() },
            checklistItems = checklistDao.observeAll().first().map { it.toDomain() },
            metrics = metricDao.observeAll().first().map { it.toDomain() },
            metricHistory = metricHistoryDao.observeAll().first().map { it.toDomain() },
            studyInfoNotes = studyInfoNoteDao.getAllOnce().map { it.toDomain() },
            subjectMemories = subjectMemoryDao.getAllOnce().map { it.toDomain() },
        )
        dataJson.encodeToString(backup)
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage(it.message ?: "Ошибка экспорта")) },
    )

    override suspend fun exportWorkspaceMarkdown(): AppResult<String> = runCatching {
        val profile = preferencesStore.observeProfile().first()
        val subjects = subjectDao.observeSubjects(includeArchived = false).first().map { it.toDomain() }
        val sources = dataSourceDao.observeAll().first().map { it.toDomain() }.groupBy { it.subjectId }
        val metrics = metricDao.observeAll().first().map { it.toDomain() }.groupBy { it.subjectId }
        val tasks = checklistDao.observeAll().first().map { it.toDomain() }.groupBy { it.subjectId }

        buildString {
            appendLine("# OmniTerm — Профиль обучения")
            appendLine("- Группа: ${profile.groupCode.ifBlank { "не указана" }}")
            if (profile.globalStudyNotes.isNotBlank()) {
                appendLine("- Заметки: ${profile.globalStudyNotes}")
            }
            appendLine()
            subjects.forEach { subj ->
                appendLine("## ${subj.name} (цель: ${subj.targetGrade}, важность: ${subj.rules.importance.labelRu})")
                if (subj.rules.freeformNotes.isNotBlank()) {
                    appendLine("- Правила: ${subj.rules.freeformNotes}")
                }
                val subjMetrics = metrics[subj.id].orEmpty()
                if (subjMetrics.isNotEmpty()) {
                    appendLine("### Метрики")
                    subjMetrics.forEach { m ->
                        val cur = m.effectiveNumeric?.toString() ?: m.currentText.ifBlank { "—" }
                        val tgt = m.targetNumeric?.let { " / порог $it" }.orEmpty()
                        val barrier = if (m.isHardBarrier) " [барьер]" else ""
                        appendLine("- ${m.title}: $cur$tgt (${m.unit})$barrier")
                    }
                }
                val subjSources = sources[subj.id].orEmpty()
                if (subjSources.isNotEmpty()) {
                    appendLine("### Источники")
                    subjSources.forEach { s -> appendLine("- [${s.type.labelRu}] ${s.title}") }
                }
                val subjTasks = tasks[subj.id].orEmpty()
                if (subjTasks.isNotEmpty()) {
                    appendLine("### Дедлайны (${subjTasks.count { it.status.name == "DONE" }}/${subjTasks.size})")
                    subjTasks.take(30).forEach { t ->
                        val mark = if (t.status.name == "DONE") "x" else " "
                        val pen = if (t.hasLatePenalty) " [штраф]" else ""
                        appendLine("- [$mark] ${t.title}$pen")
                    }
                }
                appendLine()
            }
        }
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Storage(it.message ?: "Ошибка экспорта Markdown")) },
    )

    override suspend fun importWorkspaceJson(json: String): AppResult<Int> = runCatching {
        val backup = dataJson.decodeFromString<WorkspaceBackup>(json)
        preferencesStore.saveProfile(backup.profile)
        backup.subjects.forEach { subjectDao.upsert(it.toEntity()) }
        backup.sources.forEach { dataSourceDao.upsert(it.toEntity()) }
        if (backup.checklistItems.isNotEmpty()) {
            checklistDao.upsertAll(backup.checklistItems.map { it.toEntity() })
        }
        if (backup.metrics.isNotEmpty()) {
            metricDao.upsertAll(backup.metrics.map { it.toEntity() })
        }
        if (backup.metricHistory.isNotEmpty()) {
            metricHistoryDao.upsertAll(backup.metricHistory.map { it.toEntity() })
        }
        if (backup.studyInfoNotes.isNotEmpty()) {
            studyInfoNoteDao.upsertAll(backup.studyInfoNotes.map { it.toEntity() })
            // Ensure legacy backups remain visible in v5 subject_memory
            if (backup.subjectMemories.isEmpty()) {
                val migrated = backup.studyInfoNotes.map { note ->
                    val cat = when (note.category) {
                        io.github.deedtm.omniterm.domain.model.StudyInfoCategory.LINK,
                        io.github.deedtm.omniterm.domain.model.StudyInfoCategory.MATERIAL,
                        -> io.github.deedtm.omniterm.domain.model.MemoryCategory.REFERENCE
                        else -> io.github.deedtm.omniterm.domain.model.MemoryCategory.LIVE_STATUS
                    }
                    SubjectMemoryEntry(
                        id = "note_${note.id}",
                        subjectId = note.subjectId,
                        category = cat,
                        topicKey = io.github.deedtm.omniterm.domain.engine.MemoryConsolidator.normalizeTopicKey(note.title, cat),
                        title = note.title,
                        detail = note.content,
                        sourceLabel = note.sourceLabel.ifBlank { "Бэкап" },
                        observedAtEpochMs = note.createdAtEpochMs,
                        pinned = note.pinned,
                    ).toEntity()
                }
                subjectMemoryDao.upsertAll(migrated)
            }
        }
        if (backup.subjectMemories.isNotEmpty()) {
            subjectMemoryDao.upsertAll(backup.subjectMemories.map { it.toEntity() })
        }
        backup.subjects.size
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { AppResult.Failure(AppError.Parse(it.message ?: "Некорректный JSON-файл резервной копии")) },
    )
}

class SubjectMemoryRepositoryImpl(
    private val memoryDao: SubjectMemoryDao,
) : SubjectMemoryRepository {
    override fun observeAll(): Flow<List<SubjectMemoryEntry>> =
        memoryDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeBySubject(subjectId: String): Flow<List<SubjectMemoryEntry>> =
        memoryDao.observeBySubject(subjectId).map { list -> list.map { it.toDomain() } }

    override fun observeGeneral(): Flow<List<SubjectMemoryEntry>> =
        memoryDao.observeGeneral().map { list -> list.map { it.toDomain() } }

    override suspend fun upsert(entry: SubjectMemoryEntry) {
        memoryDao.upsert(entry.toEntity())
    }

    override suspend fun updateStatus(memoryId: String, status: MemoryStatus, supersededById: String?) {
        memoryDao.updateStatus(memoryId, status.name, supersededById)
    }

    override suspend fun togglePinned(memoryId: String, pinned: Boolean) {
        memoryDao.updatePinned(memoryId, pinned)
    }

    override suspend fun delete(memoryId: String) {
        memoryDao.deleteById(memoryId)
    }

    override suspend fun deleteMany(memoryIds: List<String>) {
        if (memoryIds.isEmpty()) return
        memoryIds.distinct().chunked(100).forEach { chunk ->
            memoryDao.deleteByIds(chunk)
        }
    }

    override suspend fun deleteAllForSubject(subjectId: String?) {
        if (subjectId == null) {
            memoryDao.deleteGeneralAll()
        } else {
            memoryDao.deleteBySubjectId(subjectId)
        }
    }
}

class AnalyticsRepositoryImpl(
    private val changeEventDao: ChangeEventDao,
    private val gradeHistoryDao: GradeHistoryDao,
    private val groupRosterDao: GroupRosterDao,
) : AnalyticsRepository {
    override fun observeChangeEvents(limit: Int): Flow<List<ChangeEvent>> =
        changeEventDao.observeLatest(limit).map { list -> list.map { it.toDomain() } }

    override fun observeUnreadChangesCount(): Flow<Int> =
        changeEventDao.observeUnreadCount()

    override suspend fun markAllChangesRead() {
        changeEventDao.markAllRead()
    }

    override suspend fun clearChangeEvents() {
        changeEventDao.clearAll()
    }

    override fun observeGradeHistory(subjectId: String): Flow<List<GradeHistoryPoint>> =
        gradeHistoryDao.observeBySubject(subjectId).map { list -> list.map { it.toDomain() } }

    override fun observeAllGradeHistory(): Flow<List<GradeHistoryPoint>> =
        gradeHistoryDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeGroupRosters(subjectId: String): Flow<List<GroupRosterSnapshot>> =
        groupRosterDao.observeBySubject(subjectId).map { list ->
            list.mapNotNull { it.toDomain()?.let(GroupOverviewAggregator::normalizeRosterDenseRanks) }
        }

    override fun observeAllGroupRosters(): Flow<List<GroupRosterSnapshot>> =
        groupRosterDao.observeAll().map { list ->
            list.mapNotNull { it.toDomain()?.let(GroupOverviewAggregator::normalizeRosterDenseRanks) }
        }
}
