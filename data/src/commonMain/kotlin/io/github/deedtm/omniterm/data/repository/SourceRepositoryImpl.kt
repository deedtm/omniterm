@file:OptIn(
    kotlin.uuid.ExperimentalUuidApi::class,
    kotlin.io.encoding.ExperimentalEncodingApi::class,
)

package io.github.deedtm.omniterm.data.repository

import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.data.platform.PdfDocumentReader
import io.github.deedtm.omniterm.data.platform.PlatformEnvironment
import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.core.text.VolatileCellFilter
import io.github.deedtm.omniterm.data.ai.AiJobManager
import io.github.deedtm.omniterm.data.ai.JsonExtractor
import io.github.deedtm.omniterm.data.ai.LlmRouter
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.db.ChangeEventDao
import io.github.deedtm.omniterm.data.local.db.ChecklistDao
import io.github.deedtm.omniterm.data.local.db.ChecklistItemEntity
import io.github.deedtm.omniterm.data.local.db.DataSourceDao
import io.github.deedtm.omniterm.data.local.db.GradeHistoryDao
import io.github.deedtm.omniterm.data.local.db.GradeSnapshotDao
import io.github.deedtm.omniterm.data.local.db.GroupRosterDao
import io.github.deedtm.omniterm.data.local.db.MaterialDigestDao
import io.github.deedtm.omniterm.data.local.db.MetricHistoryDao
import io.github.deedtm.omniterm.data.local.db.MetricHistoryEntity
import io.github.deedtm.omniterm.data.local.db.SubjectDao
import io.github.deedtm.omniterm.data.local.db.SubjectMemoryDao
import io.github.deedtm.omniterm.data.local.db.SubjectMetricDao
import io.github.deedtm.omniterm.data.local.db.TokenUsageDao
import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.data.local.db.toDomain
import io.github.deedtm.omniterm.data.local.db.toEntity
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.data.parser.document.TextAndDocxParser
import io.github.deedtm.omniterm.data.parser.sheets.CanonicalSheetApplier
import io.github.deedtm.omniterm.data.parser.sheets.GoogleSheetsUrlResolver
import io.github.deedtm.omniterm.data.parser.sheets.GroupRosterExtractor
import io.github.deedtm.omniterm.data.parser.sheets.HeuristicSheetSchemaDetector
import io.github.deedtm.omniterm.data.parser.sheets.PureKotlinXlsxParser
import io.github.deedtm.omniterm.data.parser.sheets.Rfc4180CsvParser
import io.github.deedtm.omniterm.data.parser.sheets.ScheduleSubjectImporter
import io.github.deedtm.omniterm.data.parser.sheets.SheetCatalogBuilder
import io.github.deedtm.omniterm.data.parser.sheets.SheetCellPinningPromptBuilder
import io.github.deedtm.omniterm.data.parser.sheets.SheetEventsExtractor
import io.github.deedtm.omniterm.data.parser.web.WebAndGitParser
import io.github.deedtm.omniterm.domain.engine.CanonicalSchemaPromptBuilder
import io.github.deedtm.omniterm.domain.engine.ChecklistDeduplicator
import io.github.deedtm.omniterm.domain.engine.CourseBlueprintPromptBuilder
import io.github.deedtm.omniterm.domain.engine.GradeSummaryDiffEngine
import io.github.deedtm.omniterm.domain.engine.InboxPromptBuilder
import io.github.deedtm.omniterm.domain.engine.MemoryConsolidator
import io.github.deedtm.omniterm.data.ai.LlmProvider
import io.github.deedtm.omniterm.domain.model.AiJobKind
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.BatchBlueprintCompileReport
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.ChangeEventKind
import io.github.deedtm.omniterm.domain.model.ChangeEventSource
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.ExtractedSheetEvent
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.model.ImportedScheduleSubject
import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.OneOffSheetExtract
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.PinnedCellRole
import io.github.deedtm.omniterm.domain.model.SheetCellRef
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SheetSourceCatalog
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectFactKind
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.SyncStatus
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.io.encoding.Base64
import kotlin.uuid.Uuid

class SourceRepositoryImpl(
    private val platform: PlatformEnvironment,
    private val dispatchers: DispatcherProvider,
    private val httpClient: HttpClient,
    private val subjectDao: SubjectDao,
    private val dataSourceDao: DataSourceDao,
    private val gradeSnapshotDao: GradeSnapshotDao,
    private val materialDigestDao: MaterialDigestDao,
    private val checklistDao: ChecklistDao,
    private val metricDao: SubjectMetricDao,
    private val metricHistoryDao: MetricHistoryDao,
    private val tokenUsageDao: TokenUsageDao,
    private val studyInfoNoteDao: io.github.deedtm.omniterm.data.local.db.StudyInfoNoteDao,
    private val subjectMemoryDao: SubjectMemoryDao,
    private val changeEventDao: ChangeEventDao,
    private val gradeHistoryDao: GradeHistoryDao,
    private val groupRosterDao: GroupRosterDao,
    private val preferencesStore: PreferencesStore,
    private val pdfDocumentParser: PdfDocumentReader,
    private val textAndDocxParser: TextAndDocxParser,
    private val webAndGitParser: WebAndGitParser,
    private val llmRouter: LlmRouter,
    private val logger: DiagnosticLogger,
    private val aiJobManager: AiJobManager,
) : SourceRepository {

    private data class FetchedSheet(
        val rows: List<List<String>>,
        val cellColors: List<List<String?>>,
        val availableTabs: List<String>,
        val selectedTab: String?,
        val contentHash: String,
        val secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
        val sampleFormulasByCol: Map<Int, String> = emptyMap(),
    )

    override fun observeSources(subjectId: String): Flow<List<DataSource>> =
        dataSourceDao.observeBySubject(subjectId).map { list -> list.map { it.toDomain() } }

    override fun observeAllSources(): Flow<List<DataSource>> =
        dataSourceDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun getSource(sourceId: String): DataSource? =
        dataSourceDao.getById(sourceId)?.toDomain()

    override suspend fun upsertSource(source: DataSource) {
        dataSourceDao.upsert(source.toEntity())
    }

    override suspend fun deleteSource(sourceId: String) {
        val existing = dataSourceDao.getById(sourceId)?.toDomain()
        dataSourceDao.deleteById(sourceId)
        if (existing != null && (existing.type == SourceType.LOCAL_PDF || existing.type == SourceType.LOCAL_DOCUMENT)) {
            platform.deleteLocalSourceCopyIfOwned(existing.location)
        }
    }

    override fun observeGradeSummaries(subjectId: String): Flow<List<CanonicalGradeSummary>> =
        gradeSnapshotDao.observeBySubject(subjectId).map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeAllGradeSummaries(): Flow<List<CanonicalGradeSummary>> =
        gradeSnapshotDao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeMaterialIndices(subjectId: String): Flow<List<CanonicalMaterialIndex>> =
        materialDigestDao.observeBySubject(subjectId).map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeAllMaterialIndices(): Flow<List<CanonicalMaterialIndex>> =
        materialDigestDao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }

    override suspend fun clearGradeSummary(sourceId: String) = withContext(dispatchers.io) {
        gradeSnapshotDao.deleteBySourceId(sourceId)
        groupRosterDao.deleteBySourceId(sourceId)
    }

    override suspend fun clearGradeAiNote(sourceId: String) = withContext(dispatchers.io) {
        val entity = gradeSnapshotDao.getBySourceId(sourceId) ?: return@withContext
        val domain = entity.toDomain() ?: return@withContext
        gradeSnapshotDao.upsert(domain.copy(aiSummaryNote = "").toEntity(entity.subjectId))
    }

    override suspend fun clearMaterialSummary(sourceId: String) = withContext(dispatchers.io) {
        val entity = materialDigestDao.getBySourceId(sourceId) ?: return@withContext
        val domain = entity.toDomain() ?: return@withContext
        val cleared = domain.copy(
            compactSummary = "",
            topics = emptyList(),
            rulesExtracted = emptyList(),
            tocOutline = emptyList(),
            normalizedBy = "DETERMINISTIC",
        )
        materialDigestDao.upsert(
            cleared.toEntity(
                subjectId = entity.subjectId,
                compactTextCache = entity.compactTextCache,
                updatedAtEpochMs = entity.updatedAtEpochMs,
            ),
        )
    }

    override suspend fun syncSource(
        sourceId: String,
        allowLlmNormalization: Boolean,
        allowAiSheetEvaluation: Boolean,
    ): AppResult<DataSource> =
        withContext(dispatchers.io) {
            val entity = dataSourceDao.getById(sourceId)
                ?: return@withContext AppResult.Failure(AppError.Storage("Источник не найден"))
            val source = entity.toDomain()
            dataSourceDao.upsert(source.copy(syncStatus = SyncStatus.SYNCING, lastError = null).toEntity())

            val profile = preferencesStore.observeProfile().first()
            val now = DateTimeUtils.currentEpochMillis()

            try {
                val updated = when (source.type) {
                    SourceType.GOOGLE_SHEET_GRADES,
                    SourceType.GOOGLE_SHEET_SYLLABUS,
                    -> syncGoogleSheet(source, profile, now, allowAiSheetEvaluation)
                    SourceType.LOCAL_PDF -> syncLocalPdf(source, now)
                    SourceType.LOCAL_DOCUMENT -> syncLocalTextDoc(source, now)
                    SourceType.WEB_PAGE,
                    SourceType.GIT_REPO,
                    -> syncWebOrGit(source, now)
                    SourceType.PASTED_NOTE -> syncPastedNote(source, now)
                }

                dataSourceDao.upsert(updated.toEntity())
                checklistDao.deleteUndatedAutoImportedBySubject(source.subjectId)
                cleanupAndDeduplicateChecklist(source.subjectId)
                if (allowLlmNormalization && updated.type != SourceType.GOOGLE_SHEET_GRADES) {
                    val semanticChanged = updated.contentHash != source.contentHash
                    if (semanticChanged || materialDigestDao.getBySourceId(updated.id)?.toDomain()?.normalizedBy == "DETERMINISTIC") {
                        normalizeMaterialWithAi(updated.id)
                    }
                }
                AppResult.Success(updated)
            } catch (ex: Exception) {
                val rawErr = ex.message ?: "Ошибка синхронизации"
                logger.error("Sync", "Ошибка источника «${source.title}»: $rawErr", ex.stackTraceToString().take(800))
                val friendlyErr = io.github.deedtm.omniterm.data.util.toFriendlyUserError(rawErr, "Не удалось обновить источник")
                val failed = source.copy(syncStatus = SyncStatus.ERROR, lastError = friendlyErr)
                dataSourceDao.upsert(failed.toEntity())
                AppResult.Failure(AppError.Network(friendlyErr))
            }
        }

    override suspend fun inferSheetSchemaWithAi(
        sourceId: String,
        overrideProvider: ProviderType?,
        overrideModelId: String?,
    ): AppResult<SheetSchemaMapping> =
        withContext(dispatchers.io) {
            val source = dataSourceDao.getById(sourceId)?.toDomain()
                ?: return@withContext AppResult.Failure(AppError.Storage("Источник не найден"))
            val subject = subjectDao.getById(source.subjectId)?.toDomain()
            val profile = preferencesStore.observeProfile().first()
            val (providerType, llm) = llmRouter.selectNormalizationProvider(overrideProvider)
            val config = preferencesStore.observeLlmConfig().first()
            val modelId = overrideModelId?.takeIf { it.isNotBlank() }
                ?: config.selectedModelByProvider[providerType]?.takeIf { it.isNotBlank() }
                ?: providerType.defaultModels.firstOrNull().orEmpty()

            aiJobManager.runExclusive(
                kind = AiJobKind.SHEET_SCHEMA_INFERENCE,
                label = "Разбор ячеек: ${source.title}",
                provider = providerType,
                modelId = modelId,
                summarizeSuccess = { m ->
                    if (m.sheetKind == SheetKind.SYLLABUS_TABLE) {
                        "Программа / без баллов"
                    } else {
                        val scoreRef = m.pinnedScoreCell?.a1Ref ?: m.pinnedSumScoreCells.firstOrNull()?.a1Ref
                        val gradeRef = m.pinnedGradeCell?.a1Ref
                        val admRef = m.pinnedAdmissionCell?.a1Ref
                        listOfNotNull(
                            scoreRef?.let { "Балл $it" },
                            gradeRef?.let { "Оценка $it" },
                            admRef?.let { "Статус $it" },
                        ).joinToString(" · ").ifBlank {
                            when {
                                m.useColorBasedEvaluation -> "Оценка по цвету"
                                m.totalScoreMode == TotalScoreMode.NONE -> "Таблица без учёта баллов"
                                else -> "Ячейки закреплены"
                            }
                        }
                    }
                },
            ) {
                val effectiveGroupCode = if (subject?.rules?.filterByAcademicGroup == false) "" else profile.groupCode
                val fetched = runCatching {
                    fetchGoogleSheet(source.location, source.selectedTab, effectiveGroupCode)
                }.getOrElse { ex ->
                    logger.error("SheetSchema", "Ошибка загрузки таблицы: ${ex.message}")
                    return@runExclusive AppResult.Failure(
                        AppError.Network(io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось загрузить таблицу")),
                    )
                }
                val baseline = HeuristicSheetSchemaDetector.detect(
                    rows = fetched.rows,
                    userFullName = profile.fullName,
                    userGroupCode = profile.groupCode,
                ).let {
                    if (source.type == SourceType.GOOGLE_SHEET_SYLLABUS) it.copy(sheetKind = SheetKind.SYLLABUS_TABLE) else it
                }
                val compact = providerType.isLocal
                val anonymizeCloud = profile.anonymizeCloudPrompts && !providerType.isLocal
                val (sysPrompt, usrPrompt) = SheetCellPinningPromptBuilder.build(
                    sourceTitle = source.title,
                    primaryTabName = fetched.selectedTab ?: source.selectedTab ?: "Основной лист",
                    primaryRows = fetched.rows,
                    primaryColors = fetched.cellColors,
                    secondaryTabs = fetched.secondaryTabs,
                    sampleFormulasByCol = fetched.sampleFormulasByCol,
                    profile = profile,
                    subject = subject,
                    anonymize = anonymizeCloud,
                    compactMode = compact,
                )
                val maxTokens = if (compact) 512 else 1024
                val response = when (val res = llm.completeJson(sysPrompt, usrPrompt, modelId, maxOutputTokens = maxTokens)) {
                    is AppResult.Failure -> return@runExclusive res
                    is AppResult.Success -> res.value
                }
                val now = DateTimeUtils.currentEpochMillis()
                val usedModel = response.modelUsed.ifBlank { modelId }
                tokenUsageDao.insert(
                    TokenUsageRecord(
                        id = Uuid.random().toString(),
                        timestampEpochMs = now,
                        providerId = providerType.name,
                        modelId = usedModel,
                        operation = "SHEET_CELL_PIN",
                        promptTokens = response.promptTokens,
                        cachedPromptTokens = response.cachedPromptTokens,
                        completionTokens = response.completionTokens,
                        estimatedCostUsd = TokenEstimator.estimateCostUsd(
                            modelId = usedModel,
                            promptTokens = response.promptTokens,
                            cachedPromptTokens = response.cachedPromptTokens,
                            completionTokens = response.completionTokens,
                        ),
                    ).toEntity(),
                )
                val (pinnedMapping, parseErr) = JsonExtractor.parseCellPinnedMappingWithError(
                    rawContent = response.content,
                    baseline = baseline,
                    primaryRows = fetched.rows,
                    secondaryTabs = fetched.secondaryTabs,
                    userFullName = profile.fullName,
                    primaryTabName = fetched.selectedTab ?: source.selectedTab,
                )
                if (pinnedMapping == null) {
                    logger.error(
                        "SheetCellPin",
                        "Не удалось разобрать координаты ячеек «${source.title}» от ${providerType.name}/$usedModel: ${parseErr ?: "пусто"}",
                        response.content.take(1200),
                    )
                    return@runExclusive AppResult.Failure(
                        AppError.Parse("Модель не смогла закрепить ячейки таблицы (подробности в журнале)"),
                    )
                }
                applyMappingAndPersist(
                    source = source,
                    fetched = fetched,
                    mapping = pinnedMapping,
                    profile = profile,
                    now = now,
                    forceAiReevaluate = false,
                    allowAiSheetEvaluation = false,
                )
                AppResult.Success(pinnedMapping)
            }
        }

    override suspend fun applyManualSheetMapping(
        sourceId: String,
        mapping: SheetSchemaMapping,
    ): AppResult<CanonicalGradeSummary?> = withContext(dispatchers.io) {
        val source = dataSourceDao.getById(sourceId)?.toDomain()
            ?: return@withContext AppResult.Failure(AppError.Storage("Источник не найден"))
        val subject = subjectDao.getById(source.subjectId)?.toDomain()
        val profile = preferencesStore.observeProfile().first()
        val effectiveGroupCode = if (subject?.rules?.filterByAcademicGroup == false) "" else profile.groupCode
        val fetched = runCatching {
            fetchGoogleSheet(source.location, source.selectedTab, effectiveGroupCode)
        }.getOrElse { ex ->
            logger.error("SheetMapping", "Ошибка загрузки таблицы: ${ex.message}")
            return@withContext AppResult.Failure(
                AppError.Network(io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось загрузить таблицу")),
            )
        }
        val detectedStudentRow = findStudentRowIndex(fetched.rows, mapping.nameColumnIndex, profile.fullName)
            ?: mapping.studentRowIndex?.takeIf { it in fetched.rows.indices }
        val resolvedMode = when {
            mapping.pinnedScoreCell != null -> TotalScoreMode.SINGLE_COLUMN
            mapping.totalScoreColumnIndex != null -> TotalScoreMode.SINGLE_COLUMN
            mapping.sumScoreColumnIndices.isNotEmpty() -> TotalScoreMode.SUM_OF_COLUMNS
            else -> TotalScoreMode.NONE
        }
        val manualPinnedScore = mapping.pinnedScoreCell
        val manualTotalCol = mapping.totalScoreColumnIndex
        val manualPinnedGrade = mapping.pinnedGradeCell
        val manualGradeCol = mapping.gradeColumnIndex
        val manualPinnedAdm = mapping.pinnedAdmissionCell
        val manualAdmCol = mapping.admissionColumnIndex
        val syncedScorePin = when {
            manualPinnedScore != null &&
                manualPinnedScore.colIndex == manualTotalCol &&
                manualPinnedScore.tabName == null -> manualPinnedScore
            manualPinnedScore != null && manualTotalCol == null -> manualPinnedScore
            manualTotalCol != null && detectedStudentRow != null -> SheetCellRef(
                tabName = null,
                rowIndex = detectedStudentRow,
                colIndex = manualTotalCol,
                a1Ref = SheetCoordUtils.formatA1(detectedStudentRow, manualTotalCol),
                label = "Балл",
                role = PinnedCellRole.TOTAL_SCORE,
                isStudentRowRelative = true,
            )
            else -> null
        }
        val syncedGradePin = when {
            manualPinnedGrade != null &&
                manualPinnedGrade.colIndex == manualGradeCol &&
                manualPinnedGrade.tabName == null -> manualPinnedGrade
            manualGradeCol != null && detectedStudentRow != null -> SheetCellRef(
                tabName = null,
                rowIndex = detectedStudentRow,
                colIndex = manualGradeCol,
                a1Ref = SheetCoordUtils.formatA1(detectedStudentRow, manualGradeCol),
                label = "Оценка",
                role = PinnedCellRole.GRADE,
                isStudentRowRelative = true,
            )
            else -> null
        }
        val syncedAdmissionPin = when {
            manualPinnedAdm != null &&
                manualPinnedAdm.colIndex == manualAdmCol &&
                manualPinnedAdm.tabName == null -> manualPinnedAdm
            manualAdmCol != null && detectedStudentRow != null -> SheetCellRef(
                tabName = null,
                rowIndex = detectedStudentRow,
                colIndex = manualAdmCol,
                a1Ref = SheetCoordUtils.formatA1(detectedStudentRow, manualAdmCol),
                label = "Допуск",
                role = PinnedCellRole.ADMISSION,
                isStudentRowRelative = true,
            )
            else -> null
        }
        val clearStaleCrossTabScores = mapping.totalScoreColumnIndex != null
        val manual = mapping.copy(
            totalScoreMode = resolvedMode,
            sumScoreColumnIndices = if (clearStaleCrossTabScores) emptyList() else mapping.sumScoreColumnIndices,
            crossTabScoreRefs = if (clearStaleCrossTabScores) emptyList() else mapping.crossTabScoreRefs,
            studentRowIndex = detectedStudentRow,
            pinnedScoreCell = syncedScorePin,
            pinnedSumScoreCells = if (clearStaleCrossTabScores) emptyList() else mapping.pinnedSumScoreCells,
            pinnedGradeCell = syncedGradePin,
            pinnedAdmissionCell = syncedAdmissionPin,
            generatedBy = "MANUAL",
        )
        val summary = applyMappingAndPersist(source, fetched, manual, profile, DateTimeUtils.currentEpochMillis())
        AppResult.Success(summary)
    }

    override suspend fun compileSubjectBlueprintWithAi(
        subjectId: String,
        userInstruction: String,
        overrideProvider: ProviderType?,
        overrideModelId: String?,
    ): AppResult<CourseBlueprint> = withContext(dispatchers.io) {
        val subject = subjectDao.getById(subjectId)?.toDomain()
            ?: return@withContext AppResult.Failure(AppError.Storage("Курс не найден"))
        val (providerType, llm) = llmRouter.selectNormalizationProvider(overrideProvider)
        val config = preferencesStore.observeLlmConfig().first()
        val modelId = overrideModelId?.takeIf { it.isNotBlank() }
            ?: config.selectedModelByProvider[providerType]?.takeIf { it.isNotBlank() }
            ?: providerType.defaultModels.firstOrNull().orEmpty()

        aiJobManager.runExclusive(
            kind = AiJobKind.COURSE_BLUEPRINT_COMPILE,
            label = "Настройка: ${subject.name}",
            provider = providerType,
            modelId = modelId,
            summarizeSuccess = { bp ->
                "Готово: ${bp.assessmentFormat.labelRu} · ${bp.widgets.count { it.visible }} видж."
            },
        ) {
            compileSingleSubjectInternal(
                subject = subject,
                userInstruction = userInstruction,
                providerType = providerType,
                llm = llm,
                modelId = modelId,
            )
        }
    }

    override suspend fun compileAllSubjectsWithAi(
        overrideProvider: ProviderType?,
        overrideModelId: String?,
    ): AppResult<BatchBlueprintCompileReport> = withContext(dispatchers.io) {
        val allSubjects = subjectDao.getActiveSubjects().map { it.toDomain() }
        if (allSubjects.isEmpty()) {
            return@withContext AppResult.Failure(AppError.Parse("Сначала добавь хотя бы один курс"))
        }
        val (providerType, llm) = llmRouter.selectNormalizationProvider(overrideProvider)
        val config = preferencesStore.observeLlmConfig().first()
        val modelId = overrideModelId?.takeIf { it.isNotBlank() }
            ?: config.selectedModelByProvider[providerType]?.takeIf { it.isNotBlank() }
            ?: providerType.defaultModels.firstOrNull().orEmpty()

        aiJobManager.runExclusive(
            kind = AiJobKind.COURSE_BLUEPRINT_COMPILE,
            label = "Настройка всех курсов",
            provider = providerType,
            modelId = modelId,
            estimatedDurationMs = (allSubjects.size.coerceAtLeast(1) * if (providerType.isLocal) 25_000L else 10_000L),
            summarizeSuccess = { rep -> "Готово: ${rep.succeeded} из ${rep.totalEligible}" },
        ) {
            val eligible = mutableListOf<Subject>()
            var skipped = 0
            allSubjects.forEach { subj ->
                val sources = dataSourceDao.observeBySubject(subj.id).first()
                if (sources.isEmpty() && subj.rules.freeformNotes.isBlank()) {
                    skipped++
                } else {
                    eligible.add(subj)
                }
            }
            if (eligible.isEmpty()) {
                return@runExclusive AppResult.Success(
                    BatchBlueprintCompileReport(
                        totalEligible = 0,
                        succeeded = 0,
                        failed = 0,
                        skipped = skipped,
                        details = listOf("Нет курсов с источниками или заметками"),
                    ),
                )
            }

            var succeeded = 0
            var failed = 0
            val details = mutableListOf<String>()
            eligible.forEachIndexed { idx, subj ->
                currentCoroutineContext().ensureActive()
                aiJobManager.updateActiveProgress(
                    label = "Настройка (${idx + 1}/${eligible.size}): ${subj.name}",
                    detail = if (providerType.isLocal) "Локально на устройстве" else providerType.displayName,
                )
                when (val res = compileSingleSubjectInternal(subj, "", providerType, llm, modelId)) {
                    is AppResult.Success -> {
                        succeeded++
                        details.add("${subj.name}: ${res.value.assessmentFormat.labelRu}")
                    }
                    is AppResult.Failure -> {
                        failed++
                        details.add("${subj.name}: ${res.error.message}")
                        logger.error("BlueprintBatch", "Ошибка настройки «${subj.name}»: ${res.error.message}")
                    }
                }
            }
            AppResult.Success(
                BatchBlueprintCompileReport(
                    totalEligible = eligible.size,
                    succeeded = succeeded,
                    failed = failed,
                    skipped = skipped,
                    details = details,
                ),
            )
        }
    }

    override suspend fun parseInboxWithAi(
        rawText: String,
        overrideProvider: ProviderType?,
        overrideModelId: String?,
        attachments: List<io.github.deedtm.omniterm.domain.model.InboxAttachment>,
    ): AppResult<InboxParseResult> = withContext(dispatchers.io) {
        val cleanedText = rawText.trim()
        if (cleanedText.isBlank() && attachments.isEmpty()) {
            return@withContext AppResult.Failure(AppError.Parse("Введи текст, ссылку или прикрепи фото/файл"))
        }
        val subjects = subjectDao.getActiveSubjects().map { it.toDomain() }

        val (providerType, llm) = llmRouter.selectNormalizationProvider(overrideProvider)
        val config = preferencesStore.observeLlmConfig().first()
        val modelId = overrideModelId?.takeIf { it.isNotBlank() }
            ?: config.selectedModelByProvider[providerType]?.takeIf { it.isNotBlank() }
            ?: providerType.defaultModels.firstOrNull().orEmpty()

        aiJobManager.runExclusive(
            kind = AiJobKind.INBOX_PARSE,
            label = if (attachments.isNotEmpty()) "Разбор файлов и вброса" else "Разбор вброса",
            provider = providerType,
            modelId = modelId,
            estimatedDurationMs = if (providerType.isLocal) 15_000L else 6_000L,
            summarizeSuccess = { res -> "Распознано: ${res.proposals.size}" },
        ) {
            val profile = preferencesStore.observeProfile().first()
            val allMetrics = metricDao.observeAll().first().map { it.toDomain() }
            val metricsBySubject = allMetrics.groupBy { it.subjectId }
            val now = DateTimeUtils.currentEpochMillis()
            val today = DateTimeUtils.currentLocalDate()

            // Process multimodal attachments (images -> JPEG base64; audio -> base64; .ics/.xlsx/.csv/.pdf/.docx/.txt -> text/sheet extracts)
            val imageBase64List = mutableListOf<String>()
            val audioInputs = mutableListOf<io.github.deedtm.omniterm.data.ai.LlmAudioInput>()
            val attachmentTextBlocks = mutableListOf<String>()
            val localSheetExtracts = mutableListOf<OneOffSheetExtract>()

            for (att in attachments.take(4)) {
                val uriStr = att.uriString.takeIf { it.isNotBlank() } ?: continue
                val lowName = att.displayName.lowercase()
                val lowMime = att.mimeType.lowercase()
                when {
                    att.isImage -> {
                        val b64 = platform.encodeImageAttachmentToBase64Jpeg(uriStr)
                        if (b64 != null) {
                            imageBase64List.add(b64)
                            attachmentTextBlocks.add("[Приложено изображение: ${att.displayName}]")
                        } else {
                            logger.warn("InboxAttach", "Не удалось прочитать изображение ${att.displayName}")
                        }
                    }
                    att.isAudio -> {
                        val clip = encodeAudioAttachment(uriStr, att.displayName, att.mimeType)
                        if (clip != null) {
                            audioInputs.add(clip)
                            attachmentTextBlocks.add("[Приложено голосовое сообщение: ${att.displayName}]")
                        } else {
                            logger.warn("InboxAttach", "Не удалось прочитать аудио ${att.displayName}")
                        }
                    }
                    lowName.endsWith(".ics") || lowMime.contains("calendar") -> {
                        val rawIcs = platform.readTextFromUri(uriStr).orEmpty()
                        val compact = io.github.deedtm.omniterm.domain.engine.IcsScheduleParser.toCompactScheduleText(rawIcs)
                        if (compact.isNotBlank()) {
                            attachmentTextBlocks.add("=== Файл расписания: ${att.displayName} ===\n$compact")
                        }
                    }
                    lowName.endsWith(".xlsx") || lowMime.contains("spreadsheetml") -> {
                        runCatching {
                            val bytes = platform.readBytesFromUri(uriStr) ?: return@runCatching
                            val wb = PureKotlinXlsxParser.parse(bytes, preferredTabName = null)
                            val extract = summarizeLocalSheetRows(
                                title = att.displayName,
                                tabName = wb.selectedTab.ifBlank { att.displayName },
                                rows = wb.rows,
                                cellColors = wb.cellColors,
                                profile = profile,
                                now = now,
                            )
                            localSheetExtracts.add(extract.first)
                            if (extract.second.isNotBlank()) {
                                attachmentTextBlocks.add("=== Таблица: ${att.displayName} ===\n${extract.second}")
                            }
                        }.onFailure { logger.warn("InboxAttach", "Ошибка XLSX ${att.displayName}: ${it.message}") }
                    }
                    lowName.endsWith(".csv") || lowMime.contains("csv") -> {
                        runCatching {
                            val txt = platform.readTextFromUri(uriStr) ?: return@runCatching
                            val rows = Rfc4180CsvParser.parse(txt)
                            val extract = summarizeLocalSheetRows(
                                title = att.displayName,
                                tabName = att.displayName,
                                rows = rows,
                                cellColors = emptyList(),
                                profile = profile,
                                now = now,
                            )
                            localSheetExtracts.add(extract.first)
                            if (extract.second.isNotBlank()) {
                                attachmentTextBlocks.add("=== Таблица CSV: ${att.displayName} ===\n${extract.second}")
                            }
                        }.onFailure { logger.warn("InboxAttach", "Ошибка CSV ${att.displayName}: ${it.message}") }
                    }
                    lowName.endsWith(".html") || lowName.endsWith(".htm") || lowMime.contains("html") -> {
                        runCatching {
                            val rawHtml = platform.readTextFromUri(uriStr) ?: return@runCatching
                            val compact = io.github.deedtm.omniterm.data.parser.web.HtmlScheduleImporter
                                .toCompactScheduleText(rawHtml, maxChars = 5_500)
                            if (compact.isNotBlank()) {
                                attachmentTextBlocks.add("=== HTML-файл: ${att.displayName} ===\n$compact")
                            }
                        }.onFailure { logger.warn("InboxAttach", "Ошибка HTML ${att.displayName}: ${it.message}") }
                    }
                    lowName.endsWith(".pdf") || lowMime.contains("pdf") -> {
                        runCatching {
                            val parsed = pdfDocumentParser.parse(
                                sourceId = "inbox_pdf",
                                sourceTitle = att.displayName,
                                uriString = att.uriString,
                            )
                            val txt = parsed.extracted.compactText.trim().take(4_000)
                            if (txt.isNotBlank()) {
                                attachmentTextBlocks.add("=== PDF: ${att.displayName} ===\n$txt")
                            }
                        }.onFailure { logger.warn("InboxAttach", "Ошибка PDF ${att.displayName}: ${it.message}") }
                    }
                    else -> {
                        runCatching {
                            val parsed = textAndDocxParser.parseUri(
                                sourceId = "inbox_doc",
                                sourceTitle = att.displayName,
                                uriString = att.uriString,
                            )
                            val txt = parsed.extracted.compactText.trim().take(4_000)
                            if (txt.isNotBlank()) {
                                attachmentTextBlocks.add("=== Файл: ${att.displayName} ===\n$txt")
                            }
                        }.onFailure { logger.warn("InboxAttach", "Ошибка файла ${att.displayName}: ${it.message}") }
                    }
                }
            }

            // Deterministically fetch any one-off Google Sheet URLs pasted from Telegram/chat (0 LLM tokens!)
            val sheetUrls = googleSheetUrlRegex.findAll(cleanedText).map { it.value.trimEnd('.', ',', ';', ')', ']') }.distinct().take(3).toList()
            val remoteSheets = sheetUrls.mapNotNull { url ->
                runCatching {
                    val fetched = fetchGoogleSheet(url, selectedTab = null, userGroupCode = profile.groupCode)
                    val mapping = HeuristicSheetSchemaDetector.detect(fetched.rows, profile.fullName, profile.groupCode)
                    val summary = CanonicalSheetApplier.apply(
                        sourceId = "oneoff_${ContentHasher.sha256(url).take(8)}",
                        sourceTitle = fetched.selectedTab ?: "Таблица",
                        rows = fetched.rows,
                        mapping = mapping,
                        userFullName = profile.fullName,
                        userGroupCode = profile.groupCode,
                        previousScore = null,
                        nowEpochMs = now,
                        cellColors = fetched.cellColors,
                        secondaryTabs = fetched.secondaryTabs,
                    )
                    val scoreStr = summary.studentScore?.let {
                        val maxPart = summary.maxScore?.let { m -> "/${formatCompactNumber(m)}" } ?: ""
                        "${formatCompactNumber(it)}$maxPart"
                    }.orEmpty()
                    val medStr = summary.groupMedian?.let { formatCompactNumber(it) }.orEmpty()
                    val pctStr = summary.studentPercentile?.let { "${(it * 100f).toInt()}%" }.orEmpty()
                    val compact = buildList {
                        if (scoreStr.isNotEmpty()) add("балл=$scoreStr")
                        if (summary.gradeLabel.isNotBlank()) add("оценка=${summary.gradeLabel}")
                        if (summary.admissionStatus.isNotBlank()) add("статус=${summary.admissionStatus}")
                        if (medStr.isNotEmpty()) add("мед=$medStr")
                        if (pctStr.isNotEmpty()) add("перц=$pctStr")
                        if (isEmpty() && summary.syllabusRowsSummary.isNotEmpty()) {
                            add(summary.syllabusRowsSummary.take(3).joinToString("; "))
                        }
                    }.joinToString(", ").ifBlank { "данные строки не распознаны" }

                    OneOffSheetExtract(
                        url = url,
                        tabName = fetched.selectedTab ?: "Лист 1",
                        studentFound = summary.matchedStudentDisplay.isNotBlank(),
                        scoreText = scoreStr,
                        gradeLabel = summary.gradeLabel,
                        groupMedianText = medStr,
                        percentileText = pctStr,
                        compactSummary = compact,
                    )
                }.getOrElse { ex ->
                    logger.warn("InboxSheet", "Не удалось прочитать разовую таблицу: ${ex.message}")
                    null
                }
            }
            val oneOffSheets = localSheetExtracts + remoteSheets

            // Also pre-fetch non-Sheet web/HTML URLs pasted in «Вброс» (e.g. university HTML schedule pages or syllabus links)
            val generalUrls = Regex("""https://[^\s<>()\[\]"']+""", RegexOption.IGNORE_CASE)
                .findAll(cleanedText)
                .map { it.value.trimEnd('.', ',', ';', ')', ']') }
                .filterNot { u ->
                    u.contains("docs.google.com/spreadsheets", ignoreCase = true) ||
                        u.contains("t.me/", ignoreCase = true) ||
                        u.contains("telegram.me/", ignoreCase = true) ||
                        isDisallowedFetchHost(u)
                }
                .distinct()
                .take(2)
                .toList()
            for (webUrl in generalUrls) {
                runCatching {
                    val rawHtml = httpClient.get(webUrl).bodyAsText()
                    val scheduleSubjects = io.github.deedtm.omniterm.data.parser.web.HtmlScheduleImporter
                        .extractSubjectsFromHtml(rawHtml, profile.groupCode)
                    val compact = io.github.deedtm.omniterm.data.parser.web.HtmlScheduleImporter
                        .toCompactScheduleText(rawHtml, maxChars = 4_500)
                    val block = buildString {
                        appendLine("=== Веб-страница ($webUrl) ===")
                        if (scheduleSubjects.isNotEmpty()) {
                            appendLine("Найдены курсы из HTML-расписания:")
                            scheduleSubjects.take(25).forEach { s ->
                                val days = s.classDaysOfWeek.joinToString(",")
                                appendLine("- ${s.name} (~${formatCompactNumber(s.weeklyClassHours.toDouble())} ч/нед, дни: [$days])")
                            }
                        }
                        if (compact.isNotBlank()) {
                            appendLine(compact)
                        }
                    }.trim()
                    if (block.isNotBlank()) {
                        attachmentTextBlocks.add(block)
                    }
                }.onFailure { ex ->
                    logger.warn("InboxWeb", "Не удалось загрузить страницу $webUrl: ${ex.message}")
                }
            }

            val combinedInputText = buildString {
                if (cleanedText.isNotBlank()) appendLine(cleanedText)
                if (attachmentTextBlocks.isNotEmpty()) {
                    if (isNotEmpty()) appendLine()
                    append(attachmentTextBlocks.joinToString("\n\n"))
                }
                if (isBlank() && (imageBase64List.isNotEmpty() || audioInputs.isNotEmpty())) {
                    append("Разбери приложенные фото или голосовое сообщение (оценки, расписание, устные обновления) и разложи по курсам и «Инфо».")
                }
            }.trim()

            val anonymizeCloud = profile.anonymizeCloudPrompts && !providerType.isLocal
            ensureLegacyFactsMigrated(subjects, now)
            val allMemories = subjectMemoryDao.getAllActive().map { it.toDomain() }
            val allDeadlinesBySubject = checklistDao.getAllOnce()
                .map { it.toDomain() }
                .filter { it.status != TaskStatus.DONE }
                .groupBy { it.subjectId }
            val (sysPrompt, usrPrompt) = InboxPromptBuilder.build(
                profile = profile,
                subjects = subjects,
                metricsBySubjectId = metricsBySubject,
                rawText = combinedInputText,
                oneOffSheets = oneOffSheets,
                todayIsoDate = today.toString(),
                anonymize = anonymizeCloud,
                memoryBySubjectId = allMemories.groupBy { it.subjectId },
                todayEpochDay = today.toEpochDays(),
                upcomingDeadlinesBySubjectId = allDeadlinesBySubject,
            )

            val maxTokens = if (providerType.isLocal) 600 else 2200
            val response = when (
                val res = llm.completeJson(
                    systemPrompt = sysPrompt,
                    userPrompt = usrPrompt,
                    modelId = modelId,
                    maxOutputTokens = maxTokens,
                    imagesBase64Jpeg = imageBase64List,
                    audioInputs = audioInputs,
                )
            ) {
                is AppResult.Failure -> return@runExclusive res
                is AppResult.Success -> res.value
            }

            val usedModel = response.modelUsed.ifBlank { modelId }
            tokenUsageDao.insert(
                TokenUsageRecord(
                    id = Uuid.random().toString(),
                    timestampEpochMs = now,
                    providerId = providerType.name,
                    modelId = usedModel,
                    operation = "INBOX_PARSE",
                    promptTokens = response.promptTokens,
                    cachedPromptTokens = response.cachedPromptTokens,
                    completionTokens = response.completionTokens,
                    estimatedCostUsd = TokenEstimator.estimateCostUsd(
                        modelId = usedModel,
                        promptTokens = response.promptTokens,
                        cachedPromptTokens = response.cachedPromptTokens,
                        completionTokens = response.completionTokens,
                    ),
                ).toEntity(),
            )

            val (parsed, parseErr) = JsonExtractor.parseInboxProposalsWithError(
                rawContent = response.content,
                subjects = subjects,
                metricsBySubjectId = metricsBySubject,
                oneOffSheets = oneOffSheets,
            )
            if (parsed == null) {
                logger.error("InboxParse", "Ошибка разбора JSON вброса: ${parseErr ?: "пусто"}", response.content.take(1200))
                return@runExclusive AppResult.Failure(AppError.Parse("Не удалось разобрать ответ ИИ (подробности в журнале)"))
            }
            AppResult.Success(parsed)
        }
    }

    override suspend fun applyInboxProposals(
        proposals: List<InboxProposal>,
        origin: ChangeEventSource,
    ): AppResult<Int> = withContext(dispatchers.io) {
        val selected = proposals.filter { it.selected }
        if (selected.isEmpty()) return@withContext AppResult.Success(0)
        val now = DateTimeUtils.currentEpochMillis()
        val todayEpochDay = DateTimeUtils.currentLocalDate().toEpochDays()
        var applied = 0

        val existingSubjects = subjectDao.getActiveSubjects().map { it.toDomain() }.toMutableList()
        ensureLegacyFactsMigrated(existingSubjects, now)
        val activeMemories = subjectMemoryDao.getAllActive().map { it.toDomain() }.toMutableList()
        val newChangeEvents = mutableListOf<ChangeEvent>()
        val palette = listOf(0xFF4F46E5L, 0xFF0EA5E9L, 0xFF10B981L, 0xFFF59E0BL, 0xFFEF4444L, 0xFF8B5CF6L, 0xFFEC4899L)

        suspend fun recordChange(
            subjectId: String?,
            subjectName: String,
            kind: ChangeEventKind,
            title: String,
            detail: String = "",
            delta: Double? = null,
        ) {
            newChangeEvents.add(
                ChangeEvent(
                    id = Uuid.random().toString(),
                    subjectId = subjectId,
                    subjectName = subjectName,
                    sourceType = origin,
                    eventKind = kind,
                    title = title,
                    detail = detail,
                    deltaNumeric = delta,
                    timestampEpochMs = now,
                ),
            )
        }

        suspend fun upsertConsolidatedMemory(
            subjectId: String?,
            subjectName: String,
            category: MemoryCategory,
            rawTopicKey: String?,
            title: String,
            detail: String,
            sourceLabel: String,
            validUntilIsoDate: String?,
            explicitReplacesIds: List<String>,
        ) {
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) return
            val validUntilEpoch = validUntilIsoDate?.let { runCatching { LocalDate.parse(it).toEpochDays() }.getOrNull() }
            if (category == MemoryCategory.LIVE_STATUS && validUntilEpoch != null && validUntilEpoch < todayEpochDay) {
                return
            }
            val topicKey = MemoryConsolidator.canonicalizeTopicKey(rawTopicKey.orEmpty(), cleanTitle, category)
            val entry = SubjectMemoryEntry(
                id = Uuid.random().toString(),
                subjectId = subjectId,
                category = category,
                topicKey = topicKey,
                title = cleanTitle.take(120),
                detail = detail.trim().take(600),
                sourceLabel = sourceLabel.ifBlank { origin.labelRu },
                status = MemoryStatus.ACTIVE,
                observedAtEpochMs = now,
                validUntilEpochDay = validUntilEpoch,
            )
            val supersededIds = MemoryConsolidator.findSupersededIds(
                incoming = entry,
                existingActive = activeMemories,
                explicitReplacesIds = explicitReplacesIds,
            )
            for (oldId in supersededIds) {
                subjectMemoryDao.updateStatus(oldId, MemoryStatus.SUPERSEDED.name, entry.id)
                activeMemories.removeAll { it.id == oldId }
            }
            subjectMemoryDao.upsert(entry.toEntity())
            activeMemories.add(entry)
            recordChange(
                subjectId = subjectId,
                subjectName = subjectName.ifBlank { "Общее" },
                kind = ChangeEventKind.MEMORY_UPDATED,
                title = cleanTitle.take(80),
                detail = category.labelRu,
            )
        }

        // Execute CREATE_SUBJECT first, then settings/sources, then deadlines/metrics/memories so same-batch references resolve cleanly
        val ordered = selected.sortedBy { p ->
            when (p.type) {
                InboxActionType.CREATE_SUBJECT -> 0
                InboxActionType.UPDATE_SUBJECT_SETTINGS, InboxActionType.MARK_COURSE_COMPLETED -> 1
                InboxActionType.ATTACH_SOURCE, InboxActionType.ATTACH_PERMANENT_SHEET -> 2
                InboxActionType.ADD_DEADLINE, InboxActionType.COMPLETE_DEADLINE,
                InboxActionType.ADJUST_METRIC, InboxActionType.SET_TEMPERATURE,
                -> 3
                InboxActionType.RESOLVE_MEMORY -> 4
                InboxActionType.UPSERT_MEMORY, InboxActionType.ADD_FACT, InboxActionType.ADD_INFO_NOTE -> 5
                InboxActionType.DELETE_SUBJECT -> 6
            }
        }

        suspend fun resolveTargetSubject(p: InboxProposal): Subject? {
            if (p.subjectId.isNotBlank()) {
                subjectDao.getById(p.subjectId)?.toDomain()?.let { return it }
            }
            val wanted = p.subjectName.trim()
            if (wanted.isNotBlank() && !wanted.equals("общее", ignoreCase = true)) {
                val match = existingSubjects.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
                    ?: existingSubjects.firstOrNull {
                        it.name.contains(wanted, ignoreCase = true) || wanted.contains(it.name, ignoreCase = true)
                    }
                if (match != null) {
                    return subjectDao.getById(match.id)?.toDomain() ?: match
                }
            }
            return null
        }

        for (p in ordered) {
            if (p.type == InboxActionType.CREATE_SUBJECT) {
                val cleanName = p.subjectName.trim().ifBlank { p.title.trim() }
                if (cleanName.isBlank()) continue
                val existingSubj = existingSubjects.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
                val examEpoch = p.examIsoDate?.let { runCatching { LocalDate.parse(it).toEpochDays() }.getOrNull() }
                val format = p.assessmentFormat ?: io.github.deedtm.omniterm.domain.model.AssessmentFormat.GRADED
                val target = p.targetGrade?.takeIf { it.isNotBlank() }
                    ?: if (format == io.github.deedtm.omniterm.domain.model.AssessmentFormat.PASS_FAIL) "Зачёт" else "A"
                if (existingSubj != null) {
                    val fresh = subjectDao.getById(existingSubj.id)?.toDomain() ?: existingSubj
                    val mergedRules = fresh.rules.copy(
                        assessmentFormat = p.assessmentFormat ?: fresh.rules.assessmentFormat,
                        importance = p.importance ?: fresh.rules.importance,
                        gradingSystem = p.gradingSystem ?: fresh.rules.gradingSystem,
                        passThreshold = p.passThreshold ?: fresh.rules.passThreshold,
                        checkingFormat = p.checkingFormat ?: fresh.rules.checkingFormat,
                        iconKey = p.iconKey ?: fresh.rules.iconKey,
                        freeformNotes = if (p.detail.isNotBlank() && fresh.rules.freeformNotes.isBlank()) p.detail else fresh.rules.freeformNotes,
                    )
                    val updated = fresh.copy(
                        targetGrade = p.targetGrade?.takeIf { it.isNotBlank() } ?: fresh.targetGrade,
                        examEpochDay = examEpoch ?: fresh.examEpochDay,
                        weeklyClassHours = p.weeklyClassHours ?: fresh.weeklyClassHours,
                        submissionDaysOfWeek = p.submissionDaysOfWeek.ifEmpty { fresh.submissionDaysOfWeek },
                        rules = mergedRules,
                    )
                    subjectDao.upsert(updated.toEntity())
                    val idx = existingSubjects.indexOfFirst { it.id == updated.id }
                    if (idx >= 0) existingSubjects[idx] = updated
                } else {
                    val created = Subject(
                        id = Uuid.random().toString(),
                        name = cleanName,
                        colorHex = palette[existingSubjects.size % palette.size],
                        targetGrade = target,
                        examEpochDay = examEpoch,
                        weeklyClassHours = p.weeklyClassHours ?: 0f,
                        submissionDaysOfWeek = p.submissionDaysOfWeek,
                        rules = io.github.deedtm.omniterm.domain.model.AcademicRules(
                            importance = p.importance ?: io.github.deedtm.omniterm.domain.model.CourseImportance.NORMAL,
                            assessmentFormat = format,
                            gradingSystem = p.gradingSystem.orEmpty(),
                            passThreshold = p.passThreshold.orEmpty(),
                            checkingFormat = p.checkingFormat.orEmpty(),
                            freeformNotes = p.detail,
                            iconKey = p.iconKey,
                        ),
                    )
                    subjectDao.upsert(created.toEntity())
                    existingSubjects.add(created)
                    recordChange(created.id, created.name, ChangeEventKind.SUBJECT_CREATED, "Добавлен курс: ${created.name}")
                }
                applied++
                continue
            }
            if (p.type == InboxActionType.ADD_INFO_NOTE || p.type == InboxActionType.UPSERT_MEMORY) {
                val resolvedSubj = resolveTargetSubject(p)
                val targetSubjId = resolvedSubj?.id
                val cat = p.memoryCategory ?: when (p.infoCategory) {
                    io.github.deedtm.omniterm.domain.model.StudyInfoCategory.LINK,
                    io.github.deedtm.omniterm.domain.model.StudyInfoCategory.MATERIAL,
                    -> MemoryCategory.REFERENCE
                    else -> MemoryCategory.LIVE_STATUS
                }
                upsertConsolidatedMemory(
                    subjectId = targetSubjId,
                    subjectName = resolvedSubj?.name ?: p.subjectName,
                    category = cat,
                    rawTopicKey = p.topicKey,
                    title = p.title,
                    detail = p.detail,
                    sourceLabel = p.sourceLabel,
                    validUntilIsoDate = p.validUntilIsoDate,
                    explicitReplacesIds = p.replacesMemoryIds,
                )
                applied++
                continue
            }
            if (p.type == InboxActionType.RESOLVE_MEMORY) {
                val resolvedSubj = resolveTargetSubject(p)
                val hasExplicitSubjRef = p.subjectId.isNotBlank() ||
                    (p.subjectName.isNotBlank() && !p.subjectName.equals("общее", ignoreCase = true))
                val idsToClose = when {
                    p.replacesMemoryIds.isNotEmpty() -> p.replacesMemoryIds
                    hasExplicitSubjRef && resolvedSubj == null -> emptyList()
                    else -> {
                        val candidates = if (resolvedSubj != null) {
                            activeMemories.filter { it.subjectId == resolvedSubj.id }
                        } else {
                            activeMemories.filter { it.subjectId == null }
                        }
                        MemoryConsolidator.findMatchingEntriesForCompletedTask(
                            taskTitle = p.title,
                            activeEntries = candidates,
                        )
                    }
                }
                idsToClose.forEach { oldId ->
                    subjectMemoryDao.updateStatus(oldId, MemoryStatus.RESOLVED.name, null)
                    activeMemories.removeAll { it.id == oldId }
                }
                applied++
                continue
            }
            val subject = resolveTargetSubject(p) ?: continue
            when (p.type) {
                InboxActionType.CREATE_SUBJECT,
                InboxActionType.ADD_INFO_NOTE,
                InboxActionType.UPSERT_MEMORY,
                InboxActionType.RESOLVE_MEMORY,
                -> Unit
                InboxActionType.MARK_COURSE_COMPLETED -> {
                    val finalLabel = p.finalResultLabel?.takeIf { it.isNotBlank() }
                        ?: p.targetGrade?.takeIf { it.isNotBlank() }
                        ?: p.detail.takeIf { it.length <= 24 }
                        ?: "Сдан"
                    val updated = subject.copy(
                        rules = subject.rules.copy(
                            lifecycleStatus = CourseLifecycleStatus.COMPLETED,
                            finalResultLabel = finalLabel,
                            manualTemperature = null,
                        ),
                    )
                    subjectDao.upsert(updated.toEntity())
                    val idx = existingSubjects.indexOfFirst { it.id == updated.id }
                    if (idx >= 0) existingSubjects[idx] = updated
                    activeMemories
                        .filter {
                            it.subjectId == subject.id &&
                                (it.category == MemoryCategory.LIVE_STATUS || it.category == MemoryCategory.RESULT_OVERRIDE)
                        }
                        .toList()
                        .forEach { mem ->
                            subjectMemoryDao.updateStatus(mem.id, MemoryStatus.RESOLVED.name, null)
                            activeMemories.removeAll { it.id == mem.id }
                        }
                    recordChange(
                        subjectId = subject.id,
                        subjectName = subject.name,
                        kind = ChangeEventKind.SUBJECT_COMPLETED,
                        title = "Курс завершён ($finalLabel)",
                        detail = p.title,
                    )
                    applied++
                }
                InboxActionType.UPDATE_SUBJECT_SETTINGS -> {
                    val examEpoch = p.examIsoDate?.let { runCatching { LocalDate.parse(it).toEpochDays() }.getOrNull() }
                    val newFormat = p.assessmentFormat ?: subject.rules.assessmentFormat
                    val resolvedTarget = p.targetGrade?.takeIf { it.isNotBlank() }
                        ?: if (p.assessmentFormat == io.github.deedtm.omniterm.domain.model.AssessmentFormat.PASS_FAIL) "Зачёт" else subject.targetGrade
                    val mergedNotes = when {
                        p.detail.isBlank() -> subject.rules.freeformNotes
                        subject.rules.freeformNotes.isBlank() -> p.detail
                        subject.rules.freeformNotes.contains(p.detail, ignoreCase = true) -> subject.rules.freeformNotes
                        else -> "${subject.rules.freeformNotes}\n${p.detail}"
                    }
                    val newLifecycle = p.lifecycleStatus ?: subject.rules.lifecycleStatus
                    val updated = subject.copy(
                        name = p.newSubjectName?.takeIf { it.isNotBlank() } ?: subject.name,
                        targetGrade = resolvedTarget,
                        examEpochDay = examEpoch ?: subject.examEpochDay,
                        weeklyClassHours = p.weeklyClassHours ?: subject.weeklyClassHours,
                        submissionDaysOfWeek = p.submissionDaysOfWeek.ifEmpty { subject.submissionDaysOfWeek },
                        rules = subject.rules.copy(
                            importance = p.importance ?: subject.rules.importance,
                            assessmentFormat = newFormat,
                            gradingSystem = p.gradingSystem ?: subject.rules.gradingSystem,
                            passThreshold = p.passThreshold ?: subject.rules.passThreshold,
                            checkingFormat = p.checkingFormat ?: subject.rules.checkingFormat,
                            freeformNotes = mergedNotes,
                            iconKey = p.iconKey ?: subject.rules.iconKey,
                            lifecycleStatus = newLifecycle,
                            finalResultLabel = p.finalResultLabel ?: subject.rules.finalResultLabel,
                            manualTemperature = if (newLifecycle == CourseLifecycleStatus.COMPLETED) null else subject.rules.manualTemperature,
                            blueprint = subject.rules.blueprint?.copy(assessmentFormat = newFormat),
                        ),
                    )
                    subjectDao.upsert(updated.toEntity())
                    val idx = existingSubjects.indexOfFirst { it.id == updated.id }
                    if (idx >= 0) existingSubjects[idx] = updated
                    applied++
                }
                InboxActionType.DELETE_SUBJECT -> {
                    subjectDao.deleteById(subject.id)
                    subjectMemoryDao.deleteBySubjectId(subject.id)
                    activeMemories.removeAll { it.subjectId == subject.id }
                    existingSubjects.removeAll { it.id == subject.id }
                    applied++
                }
                InboxActionType.ADD_FACT -> {
                    val cat = if (p.factKind == SubjectFactKind.ONE_OFF_RESULT) {
                        MemoryCategory.RESULT_OVERRIDE
                    } else {
                        MemoryCategory.LIVE_STATUS
                    }
                    upsertConsolidatedMemory(
                        subjectId = subject.id,
                        subjectName = subject.name,
                        category = p.memoryCategory ?: cat,
                        rawTopicKey = p.topicKey,
                        title = p.title,
                        detail = p.detail,
                        sourceLabel = p.sourceLabel,
                        validUntilIsoDate = p.validUntilIsoDate,
                        explicitReplacesIds = p.replacesMemoryIds,
                    )
                    applied++
                }
                InboxActionType.ADD_DEADLINE -> {
                    val dueEpoch = p.dueIsoDate?.let { runCatching { LocalDate.parse(it).toEpochDays() }.getOrNull() }
                    // Guard against creating past deadlines from stale chat messages
                    if (dueEpoch != null && dueEpoch < todayEpochDay) {
                        continue
                    }
                    val existingForSubject = checklistDao.getBySubjectOnce(subject.id).map { it.toDomain() }
                    val candidate = StudyChecklistItem(
                        id = Uuid.random().toString(),
                        subjectId = subject.id,
                        sourceId = null,
                        title = p.title,
                        kind = p.taskKind,
                        dueEpochDay = dueEpoch,
                        hasLatePenalty = p.hasLatePenalty,
                        maxLateWeeks = null,
                        status = TaskStatus.TODO,
                        sortOrder = 0,
                    )
                    val matchingExisting = ChecklistDeduplicator.findMatchingExisting(
                        candidate = candidate,
                        existingForSubject = existingForSubject,
                        subjectName = subject.name,
                    )
                    if (matchingExisting != null) {
                        if (matchingExisting.status == TaskStatus.TODO &&
                            ((p.hasLatePenalty && !matchingExisting.hasLatePenalty) ||
                                (matchingExisting.dueEpochDay == null && dueEpoch != null))
                        ) {
                            checklistDao.upsertAll(
                                listOf(
                                    matchingExisting.copy(
                                        hasLatePenalty = matchingExisting.hasLatePenalty || p.hasLatePenalty,
                                        dueEpochDay = matchingExisting.dueEpochDay ?: dueEpoch,
                                    ).toEntity(),
                                ),
                            )
                        }
                        applied++
                        continue
                    }
                    checklistDao.upsertAll(listOf(candidate.toEntity()))
                    recordChange(
                        subjectId = subject.id,
                        subjectName = subject.name,
                        kind = ChangeEventKind.DEADLINE_ADDED,
                        title = p.title,
                        detail = p.dueIsoDate.orEmpty(),
                    )
                    applied++
                }
                InboxActionType.COMPLETE_DEADLINE -> {
                    val needle = p.title.trim().lowercase()
                    val existingTasks = checklistDao.observeBySubject(subject.id).first()
                    var closedAny = false
                    for (t in existingTasks) {
                        if (t.status == "DONE") continue
                        val hay = t.title.trim().lowercase()
                        if (needle.isNotEmpty() && (hay.contains(needle) || needle.contains(hay))) {
                            checklistDao.updateStatus(t.id, "DONE")
                            closedAny = true
                        }
                    }
                    val matchingMemories = MemoryConsolidator.findMatchingEntriesForCompletedTask(
                        taskTitle = p.title,
                        activeEntries = activeMemories.filter { it.subjectId == subject.id },
                    )
                    matchingMemories.forEach { memId ->
                        subjectMemoryDao.updateStatus(memId, MemoryStatus.RESOLVED.name, null)
                        activeMemories.removeAll { it.id == memId }
                        closedAny = true
                    }
                    if (!closedAny && p.detail.isNotBlank()) {
                        upsertConsolidatedMemory(
                            subjectId = subject.id,
                            subjectName = subject.name,
                            category = MemoryCategory.RESULT_OVERRIDE,
                            rawTopicKey = p.topicKey,
                            title = "Сдано: ${p.title}",
                            detail = p.detail,
                            sourceLabel = p.sourceLabel,
                            validUntilIsoDate = p.validUntilIsoDate,
                            explicitReplacesIds = p.replacesMemoryIds,
                        )
                    }
                    recordChange(
                        subjectId = subject.id,
                        subjectName = subject.name,
                        kind = ChangeEventKind.DEADLINE_COMPLETED,
                        title = "Закрыто: ${p.title}",
                        detail = p.detail.take(80),
                    )
                    applied++
                }
                InboxActionType.ADJUST_METRIC -> {
                    val delta = p.metricDelta ?: continue
                    val targetMetric = p.metricId?.let { mid ->
                        metricDao.getBySubject(subject.id).firstOrNull { it.id == mid }?.toDomain()
                    }
                    if (targetMetric != null) {
                        val updatedMetric = targetMetric.copy(
                            manualAdjustment = targetMetric.manualAdjustment + delta,
                            updatedAtEpochMs = now,
                        )
                        metricDao.upsert(updatedMetric.toEntity())
                        recordChange(
                            subjectId = subject.id,
                            subjectName = subject.name,
                            kind = ChangeEventKind.METRIC_CHANGED,
                            title = "${targetMetric.title}: ${if (delta >= 0) "+" else ""}${formatCompactNumber(delta)}",
                            delta = delta,
                        )
                    } else {
                        upsertConsolidatedMemory(
                            subjectId = subject.id,
                            subjectName = subject.name,
                            category = MemoryCategory.RESULT_OVERRIDE,
                            rawTopicKey = p.topicKey,
                            title = p.title,
                            detail = p.detail.ifBlank { "Корректировка: ${if (delta >= 0) "+" else ""}${formatCompactNumber(delta)}" },
                            sourceLabel = p.sourceLabel,
                            validUntilIsoDate = p.validUntilIsoDate,
                            explicitReplacesIds = p.replacesMemoryIds,
                        )
                    }
                    applied++
                }
                InboxActionType.SET_TEMPERATURE -> {
                    val temp = p.temperature ?: continue
                    subjectDao.upsert(
                        subject.copy(rules = subject.rules.copy(manualTemperature = temp)).toEntity(),
                    )
                    applied++
                }
                InboxActionType.ATTACH_SOURCE,
                InboxActionType.ATTACH_PERMANENT_SHEET,
                -> {
                    val url = p.sheetUrl?.takeIf { it.isNotBlank() } ?: continue
                    val existingForSubject = dataSourceDao.observeBySubject(subject.id).first()
                    if (existingForSubject.any { it.location.equals(url, ignoreCase = true) }) {
                        applied++
                        continue
                    }
                    val inferredType = p.sourceType ?: when {
                        url.contains("docs.google.com/spreadsheets", ignoreCase = true) -> SourceType.GOOGLE_SHEET_GRADES
                        url.contains("github.com", ignoreCase = true) || url.contains("gitlab", ignoreCase = true) || url.contains("/git/", ignoreCase = true) ->
                            SourceType.GIT_REPO
                        else -> SourceType.WEB_PAGE
                    }
                    val src = DataSource(
                        id = Uuid.random().toString(),
                        subjectId = subject.id,
                        title = p.title.ifBlank {
                            if (inferredType == SourceType.GOOGLE_SHEET_GRADES) "Таблица курса" else "Источник курса"
                        },
                        type = inferredType,
                        location = url,
                    )
                    dataSourceDao.upsert(src.toEntity())
                    runCatching { syncSource(src.id, allowLlmNormalization = false, allowAiSheetEvaluation = false) }
                    applied++
                }
            }
        }
        if (newChangeEvents.isNotEmpty()) {
            changeEventDao.insertAll(newChangeEvents.map { it.toEntity() })
            changeEventDao.trimExcess()
        }
        cleanupAndDeduplicateChecklist()
        AppResult.Success(applied)
    }

    private suspend fun compileSingleSubjectInternal(
        subject: Subject,
        userInstruction: String,
        providerType: ProviderType,
        llm: LlmProvider,
        modelId: String,
    ): AppResult<CourseBlueprint> {
        val freshSubject = subjectDao.getById(subject.id)?.toDomain() ?: subject
        val profile = preferencesStore.observeProfile().first()
        val sources = dataSourceDao.observeBySubject(freshSubject.id).first().map { it.toDomain() }
        val now = DateTimeUtils.currentEpochMillis()
        val compact = providerType.isLocal
        val anonymizeCloud = profile.anonymizeCloudPrompts && !providerType.isLocal

        val sheetSources = sources.filter {
            it.type == SourceType.GOOGLE_SHEET_GRADES || it.type == SourceType.GOOGLE_SHEET_SYLLABUS
        }
        val docSources = sources.filter {
            it.type != SourceType.GOOGLE_SHEET_GRADES && it.type != SourceType.GOOGLE_SHEET_SYLLABUS
        }

        val fetchedBySourceId = linkedMapOf<String, FetchedSheet>()
        val baselineBySourceId = linkedMapOf<String, SheetSchemaMapping>()
        val catalogsBySourceId = linkedMapOf<String, SheetSourceCatalog>()
        val today = DateTimeUtils.currentLocalDate()

        sheetSources.forEach { src ->
            val srcSubject = subjectDao.getById(src.subjectId)?.toDomain()
            val effectiveGroupCode = if (srcSubject?.rules?.filterByAcademicGroup == false) "" else profile.groupCode
            val fetched = runCatching {
                fetchGoogleSheet(src.location, src.selectedTab, effectiveGroupCode)
            }.getOrElse { ex ->
                logger.error("BlueprintCompile", "Не удалось загрузить таблицу «${src.title}»: ${ex.message}")
                return@forEach
            }
            val baseline = HeuristicSheetSchemaDetector.detect(
                rows = fetched.rows,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
            ).let {
                if (src.type == SourceType.GOOGLE_SHEET_SYLLABUS) it.copy(sheetKind = SheetKind.SYLLABUS_TABLE) else it
            }
            val catalog = SheetCatalogBuilder.build(
                sourceId = src.id,
                sourceTitle = src.title,
                primaryTabName = fetched.selectedTab ?: src.selectedTab ?: "Основной лист",
                primaryRows = fetched.rows,
                primaryColors = fetched.cellColors,
                secondaryTabs = fetched.secondaryTabs,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
                today = today,
            )
            fetchedBySourceId[src.id] = fetched
            baselineBySourceId[src.id] = baseline
            catalogsBySourceId[src.id] = catalog
        }

        val materialBundles = mutableListOf<CourseBlueprintPromptBuilder.MaterialSourceBundle>()
        docSources.forEach { src ->
            var digest = materialDigestDao.getBySourceId(src.id)
            if (digest == null || digest.compactTextCache.isBlank()) {
                runCatching {
                    val synced = when (src.type) {
                        SourceType.LOCAL_PDF -> syncLocalPdf(src, now)
                        SourceType.LOCAL_DOCUMENT -> syncLocalTextDoc(src, now)
                        SourceType.WEB_PAGE,
                        SourceType.GIT_REPO -> syncWebOrGit(src, now)
                        SourceType.PASTED_NOTE -> syncPastedNote(src, now)
                        else -> src
                    }
                    dataSourceDao.upsert(synced.toEntity())
                }
                digest = materialDigestDao.getBySourceId(src.id)
            }
            val idxDomain = digest?.toDomain()
            val bodyText = digest?.compactTextCache.orEmpty().ifBlank { idxDomain?.compactSummary.orEmpty() }
            if (bodyText.isNotBlank()) {
                materialBundles.add(
                    CourseBlueprintPromptBuilder.MaterialSourceBundle(
                        sourceId = src.id,
                        title = src.title,
                        docKind = idxDomain?.docKind ?: src.type.name,
                        compactText = bodyText,
                    ),
                )
            }
        }

        ensureLegacyFactsMigrated(listOf(freshSubject), now)
        val subjectMemories = subjectMemoryDao.observeBySubject(freshSubject.id).first().map { it.toDomain() }
        val (sysPrompt, usrPrompt) = CourseBlueprintPromptBuilder.buildCompilePrompt(
            profile = profile,
            subject = freshSubject,
            catalogs = catalogsBySourceId.values.toList(),
            materials = materialBundles,
            existingBlueprint = freshSubject.rules.blueprint,
            userInstruction = userInstruction,
            anonymize = anonymizeCloud,
            compactMode = compact,
            todayIsoDate = today.toString(),
            memoryEntries = subjectMemories,
            todayEpochDay = today.toEpochDays(),
        )

        val maxTokens = if (compact) 700 else 2048
        val response = when (val res = llm.completeJson(sysPrompt, usrPrompt, modelId, maxOutputTokens = maxTokens)) {
            is AppResult.Failure -> return res
            is AppResult.Success -> res.value
        }

        val usedModel = response.modelUsed.ifBlank { modelId }
        tokenUsageDao.insert(
            TokenUsageRecord(
                id = Uuid.random().toString(),
                timestampEpochMs = now,
                providerId = providerType.name,
                modelId = usedModel,
                operation = "COURSE_BLUEPRINT_COMPILE",
                promptTokens = response.promptTokens,
                cachedPromptTokens = response.cachedPromptTokens,
                completionTokens = response.completionTokens,
                estimatedCostUsd = TokenEstimator.estimateCostUsd(
                    modelId = usedModel,
                    promptTokens = response.promptTokens,
                    cachedPromptTokens = response.cachedPromptTokens,
                    completionTokens = response.completionTokens,
                ),
            ).toEntity(),
        )

        val (parsed, parseErr) = JsonExtractor.parseCourseBlueprintWithError(
            rawContent = response.content,
            generatedBy = providerType.name,
            generatedAtEpochMs = now,
            catalogsBySourceId = catalogsBySourceId,
            baselinesBySourceId = baselineBySourceId,
        )
        if (parsed == null) {
            logger.error(
                "BlueprintCompile",
                "Не удалось разобрать JSON паспорта курса «${freshSubject.name}» от ${providerType.name}/$usedModel: ${parseErr ?: "пусто"}",
                response.content.take(1500),
            )
            return AppResult.Failure(
                AppError.Parse("Модель вернула некорректный паспорт курса (подробности в журнале)"),
            )
        }

        val finalBlueprint = parsed.blueprint.copy(version = 2)
        val updatedTargetGrade = if (
            finalBlueprint.assessmentFormat == AssessmentFormat.PASS_FAIL &&
            (freshSubject.targetGrade == "A" || freshSubject.targetGrade == "5" || freshSubject.targetGrade.isBlank())
        ) {
            "Зачёт"
        } else {
            freshSubject.targetGrade
        }
        val updatedSubject = freshSubject.copy(
            targetGrade = updatedTargetGrade,
            rules = freshSubject.rules.copy(
                assessmentFormat = finalBlueprint.assessmentFormat,
                gradingSystem = finalBlueprint.gradingSummary.ifBlank { freshSubject.rules.gradingSystem },
                blueprint = finalBlueprint,
            ),
        )
        subjectDao.upsert(updatedSubject.toEntity())

        // Remove legacy auto-imported undated lecture/exam-question clutter
        checklistDao.deleteUndatedAutoImportedBySubject(updatedSubject.id)

        materializeBlueprintTrackers(
            subject = updatedSubject,
            blueprint = finalBlueprint,
            sheetSourceIds = fetchedBySourceId.keys.toList(),
            now = now,
        )

        sheetSources.forEach { src ->
            val fetched = fetchedBySourceId[src.id] ?: return@forEach
            val baseline = baselineBySourceId[src.id] ?: return@forEach
            val existingMapping = src.schemaMappingJson?.let {
                runCatching { dataJson.decodeFromString<SheetSchemaMapping>(it) }.getOrNull()
            }
            val aiMapping = parsed.sheetMappingsBySourceId[src.id]
            val baseMapping = aiMapping ?: baseline
            val resolvedUseColor = if (existingMapping?.generatedBy == "MANUAL") {
                existingMapping.useColorBasedEvaluation
            } else {
                baseMapping.useColorBasedEvaluation
            }
            val resolvedDefaultPolicy = baseMapping.defaultTaskRetakePolicy
                .takeIf { it != TaskRetakePolicy.UNKNOWN }
                ?: finalBlueprint.urgencyPolicy.defaultTaskPolicy
            val resolvedMapping = baseMapping.copy(
                taskColumns = baseMapping.taskColumns.ifEmpty { baseline.taskColumns },
                commentColumnIndices = baseMapping.commentColumnIndices.ifEmpty { baseline.commentColumnIndices },
                useColorBasedEvaluation = resolvedUseColor,
                defaultTaskRetakePolicy = resolvedDefaultPolicy,
                headerFingerprint = baseline.headerFingerprint,
            )
            applyMappingAndPersist(
                source = src,
                fetched = fetched,
                mapping = resolvedMapping,
                profile = profile,
                now = now,
                forceAiReevaluate = false,
                allowAiSheetEvaluation = true,
            )
        }

        syncExtractedSheetEventsForSourceId(
            sourceId = "bp_${updatedSubject.id}",
            subjectId = updatedSubject.id,
            events = finalBlueprint.upcomingEvents,
            today = today,
        )
        cleanupAndDeduplicateChecklist(updatedSubject.id)

        return AppResult.Success(finalBlueprint)
    }

    private suspend fun materializeBlueprintTrackers(
        subject: Subject,
        blueprint: CourseBlueprint,
        sheetSourceIds: List<String>,
        now: Long,
    ) {
        val existingAll = metricDao.getBySubject(subject.id).map { it.toDomain() }
        val prefix = "bp_${subject.id}_"
        val existingById = existingAll.associateBy { it.id }

        val desiredIds = mutableSetOf<String>()
        val singleFallbackSheetId = sheetSourceIds.singleOrNull()
        val toUpsert = blueprint.autoTrackers.map { spec ->
            val metricId = "$prefix${spec.id}"
            desiredIds.add(metricId)
            val prev = existingById[metricId]
            val dueEpoch = spec.deadlineIsoDate?.let { raw ->
                runCatching { LocalDate.parse(raw).toEpochDays() }.getOrNull()
            }
            SubjectMetric(
                id = metricId,
                subjectId = subject.id,
                title = spec.title,
                currentNumeric = prev?.currentNumeric,
                manualAdjustment = prev?.manualAdjustment ?: 0.0,
                targetNumeric = spec.targetNumeric,
                maxNumeric = spec.maxNumeric,
                currentText = prev?.currentText.orEmpty(),
                unit = spec.unit,
                isHardBarrier = spec.isHardBarrier,
                deadlineEpochDay = dueEpoch,
                maxWeeklyRate = spec.maxWeeklyRate,
                linkedSourceId = spec.sourceId ?: singleFallbackSheetId,
                linkedColumnHeader = spec.columnHeaderHint,
                updatedAtEpochMs = now,
            )
        }

        existingAll.filter { it.id.startsWith(prefix) && it.id !in desiredIds }
            .forEach { obsolete -> metricDao.deleteById(obsolete.id) }

        if (toUpsert.isNotEmpty()) {
            metricDao.upsertAll(toUpsert.map { it.toEntity() })
        }
    }

    override suspend fun normalizeMaterialWithAi(
        sourceId: String,
        overrideProvider: ProviderType?,
        overrideModelId: String?,
    ): AppResult<CanonicalMaterialIndex> =
        withContext(dispatchers.io) {
            val source = dataSourceDao.getById(sourceId)?.toDomain()
                ?: return@withContext AppResult.Failure(AppError.Storage("Источник не найден"))
            val digest = materialDigestDao.getBySourceId(sourceId)
                ?: return@withContext AppResult.Failure(AppError.Parse("Сначала синхронизируй материал"))
            val currentIndex = digest.toDomain()
                ?: return@withContext AppResult.Failure(AppError.Parse("Индекс материала пуст"))

            if (digest.compactTextCache.isBlank()) {
                return@withContext AppResult.Success(currentIndex)
            }

            val (providerType, llm) = llmRouter.selectNormalizationProvider(overrideProvider)
            val config = preferencesStore.observeLlmConfig().first()
            val modelId = overrideModelId?.takeIf { it.isNotBlank() }
                ?: config.selectedModelByProvider[providerType]?.takeIf { it.isNotBlank() }
                ?: providerType.defaultModels.firstOrNull().orEmpty()

            aiJobManager.runExclusive(
                kind = AiJobKind.MATERIAL_NORMALIZATION,
                label = "Нормализация: ${source.title}",
                provider = providerType,
                modelId = modelId,
                estimatedDurationMs = if (providerType.isLocal) 22_000L else 8_000L,
                summarizeSuccess = { "Выделено ${it.topics.size} тем" },
            ) {
                val compact = providerType.isLocal
                val (sysPrompt, usrPrompt) = CanonicalSchemaPromptBuilder.buildMaterialNormalizationPrompt(
                    sourceTitle = source.title,
                    rawCompactText = digest.compactTextCache,
                    compactMode = compact,
                )

                val maxTokens = if (compact) 450 else 4096
                val response = when (val res = llm.completeJson(sysPrompt, usrPrompt, modelId, maxOutputTokens = maxTokens)) {
                    is AppResult.Failure -> return@runExclusive res
                    is AppResult.Success -> res.value
                }

                val usedModel = response.modelUsed.ifBlank { modelId }
                val (norm, parseErr) = JsonExtractor.parseMaterialNormWithError(response.content)
                if (norm == null) {
                    logger.error(
                        "MaterialNorm",
                        "Не удалось разобрать JSON материала (${providerType.name}/$usedModel): ${parseErr ?: "пусто"}",
                        response.content.take(1500),
                    )
                    return@runExclusive AppResult.Failure(
                        AppError.Parse("Не удалось разобрать ответ нормализации (подробности в журнале)"),
                    )
                }

                val now = DateTimeUtils.currentEpochMillis()
                tokenUsageDao.insert(
                    TokenUsageRecord(
                        id = Uuid.random().toString(),
                        timestampEpochMs = now,
                        providerId = providerType.name,
                        modelId = usedModel,
                        operation = "MATERIAL_NORMALIZATION",
                        promptTokens = response.promptTokens,
                        cachedPromptTokens = response.cachedPromptTokens,
                        completionTokens = response.completionTokens,
                        estimatedCostUsd = TokenEstimator.estimateCostUsd(
                            modelId = usedModel,
                            promptTokens = response.promptTokens,
                            cachedPromptTokens = response.cachedPromptTokens,
                            completionTokens = response.completionTokens,
                        ),
                    ).toEntity(),
                )

                val updatedIndex = currentIndex.copy(
                    topics = norm.topics.ifEmpty { currentIndex.topics },
                    rulesExtracted = norm.rulesExtracted.ifEmpty { currentIndex.rulesExtracted },
                    compactSummary = norm.compactSummary.ifBlank { currentIndex.compactSummary },
                    normalizedBy = providerType.name,
                )
                materialDigestDao.upsert(updatedIndex.toEntity(source.subjectId, digest.compactTextCache, now))
                AppResult.Success(updatedIndex)
            }
        }

    override suspend fun importSubjectsFromSchedule(
        scheduleUrl: String,
        groupCode: String,
    ): AppResult<List<ImportedScheduleSubject>> = withContext(dispatchers.io) {
        val url = scheduleUrl.trim()
        if (url.isBlank()) {
            return@withContext AppResult.Failure(AppError.Parse("Укажи ссылку на расписание (Google Таблица или сайт HTML)"))
        }
        val isGoogleSheet = url.contains("docs.google.com/spreadsheets", ignoreCase = true)
        try {
            if (isGoogleSheet) {
                if (groupCode.isBlank()) {
                    return@withContext AppResult.Failure(AppError.Parse("Укажи код группы (например, M9101)"))
                }
                val fetched = fetchGoogleSheet(url, selectedTab = null)
                val subjects = ScheduleSubjectImporter.extractSubjectsForGroup(fetched.rows, groupCode)
                if (subjects.isNotEmpty()) {
                    return@withContext AppResult.Success(subjects)
                }
                return@withContext AppResult.Failure(AppError.Parse("Группа «$groupCode» не найдена в таблице расписания"))
            }

            // HTML webpage schedule import (supports any university HTML schedule portal)
            val html = httpClient.get(url).bodyAsText()
            val deterministic = io.github.deedtm.omniterm.data.parser.web.HtmlScheduleImporter
                .extractSubjectsFromHtml(html, groupCode)
            if (deterministic.isNotEmpty()) {
                return@withContext AppResult.Success(deterministic)
            }

            // Fallback: let the user's configured AI extract subjects from the compact HTML text
            val compactText = io.github.deedtm.omniterm.data.parser.web.HtmlScheduleImporter
                .toCompactScheduleText(html, maxChars = 6_000)
            if (compactText.isBlank()) {
                return@withContext AppResult.Failure(AppError.Parse("На странице не найдено текста расписания"))
            }
            val aiExtracted = extractScheduleSubjectsWithAi(compactText, groupCode)
            if (aiExtracted.isNotEmpty()) {
                AppResult.Success(aiExtracted)
            } else {
                AppResult.Failure(AppError.Parse("Не удалось распознать курсы со страницы расписания — попробуй кинуть ссылку во «Вброс»"))
            }
        } catch (ex: Exception) {
            logger.error("ScheduleImport", "Ошибка загрузки расписания: ${ex.message}")
            AppResult.Failure(
                AppError.Network(io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось загрузить расписание")),
            )
        }
    }

    private suspend fun extractScheduleSubjectsWithAi(
        compactScheduleText: String,
        groupCode: String,
    ): List<ImportedScheduleSubject> {
        val cfg = preferencesStore.observeLlmConfig().first()
        val providerType = cfg.activeProvider
        val llm = llmRouter.providerFor(providerType, cfg)
        if (llm.checkAvailability() != io.github.deedtm.omniterm.domain.model.LlmAvailability.Available) {
            return emptyList()
        }
        val modelId = cfg.activeModel()
        val profile = preferencesStore.observeProfile().first()
        val anonymize = profile.anonymizeCloudPrompts && !providerType.isLocal
        val safeScheduleText = if (anonymize) {
            PromptAnonymizer.anonymizeText(compactScheduleText, profile.fullName, profile.groupCode)
        } else {
            compactScheduleText
        }
        val sys = """
Извлеки список уникальных учебных курсов из текста расписания.
Верни СТРОГО JSON без markdown:
{"subjects":[{"name":"Название курса","weeklyClassHours":3.0,"classDaysOfWeek":[1,3]}]}
Дни недели: 1=Пн..7=Вс. Игнорируй номера аудиторий, ФИО преподавателей и названия дней недели.
        """.trimIndent()
        val usr = buildString {
            if (!anonymize && groupCode.isNotBlank()) appendLine("Группа: $groupCode")
            append(safeScheduleText)
        }
        val res = llm.completeJson(sys, usr, modelId, maxOutputTokens = if (providerType.isLocal) 500 else 1200)
        val raw = (res as? AppResult.Success)?.value?.content ?: return emptyList()
        val repaired = JsonExtractor.repairJson(raw)
        return runCatching {
            val obj = dataJson.parseToJsonElement(repaired) as? kotlinx.serialization.json.JsonObject ?: return emptyList()
            val arr = obj["subjects"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val item = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                val name = (item["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()
                    ?.takeIf { it.length >= 2 } ?: return@mapNotNull null
                val hours = (item["weeklyClassHours"] as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content?.toFloatOrNull()?.coerceIn(1f, 16f) ?: 3f
                val days = (item["classDaysOfWeek"] as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() }
                    ?.filter { it in 1..7 }
                    ?.distinct()
                    ?.sorted()
                    .orEmpty()
                ImportedScheduleSubject(name = name, weeklyClassHours = hours, classDaysOfWeek = days)
            }.distinctBy { it.name.lowercase() }
        }.getOrDefault(emptyList())
    }

    override suspend fun attachLocalDocument(
        subjectId: String,
        uriString: String,
        displayName: String,
        typeHint: SourceType?,
    ): AppResult<DataSource> = withContext(dispatchers.io) {
        runCatching {
            val durableLocation = platform.persistLocalSourceCopy(uriString, displayName)
            val inferredType = typeHint ?: if (displayName.endsWith(".pdf", ignoreCase = true)) {
                SourceType.LOCAL_PDF
            } else {
                SourceType.LOCAL_DOCUMENT
            }
            val source = DataSource(
                id = Uuid.random().toString(),
                subjectId = subjectId,
                title = displayName.ifBlank { "Локальный файл" },
                type = inferredType,
                location = durableLocation,
                syncStatus = SyncStatus.NEVER_SYNCED,
            )
            dataSourceDao.upsert(source.toEntity())
            source
        }.fold(
            onSuccess = { syncSource(it.id, allowLlmNormalization = false) },
            onFailure = { ex ->
                logger.error("FileAttach", "Ошибка привязки файла: ${ex.message}")
                AppResult.Failure(
                    AppError.Storage(io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось прикрепить файл")),
                )
            },
        )
    }

    private suspend fun syncGoogleSheet(
        source: DataSource,
        profile: StudentProfile,
        now: Long,
        allowAiSheetEvaluation: Boolean = false,
    ): DataSource {
        val subject = subjectDao.getById(source.subjectId)?.toDomain()
        val effectiveGroupCode = if (subject?.rules?.filterByAcademicGroup == false) "" else profile.groupCode
        val fetched = fetchGoogleSheet(source.location, source.selectedTab, effectiveGroupCode)
        val existingMapping = source.schemaMappingJson?.let {
            runCatching { dataJson.decodeFromString<SheetSchemaMapping>(it) }.getOrNull()
        }

        val heuristic = HeuristicSheetSchemaDetector.detect(
            rows = fetched.rows,
            userFullName = profile.fullName,
            userGroupCode = profile.groupCode,
        )

        val chosenMapping: SheetSchemaMapping
        val status: SyncStatus

        if (existingMapping != null) {
            val isUserOrAiPinned = existingMapping.generatedBy == "MANUAL" || existingMapping.generatedBy == "AI_CELL_PINNED"
            val newFp = HeuristicSheetSchemaDetector.computeHeaderFingerprint(
                fetched.rows,
                existingMapping.headerRowCount,
            )
            val existingPoisoned = !isUserOrAiPinned &&
                isCachedMappingPoisoned(existingMapping, fetched.rows, heuristic)
            if (isUserOrAiPinned) {
                val pinnedValid = arePinnedCellsStillValid(existingMapping, fetched.rows, fetched.secondaryTabs)
                if (pinnedValid) {
                    chosenMapping = existingMapping
                    status = SyncStatus.SYNCED
                } else {
                    chosenMapping = heuristic.copy(
                        useColorBasedEvaluation = existingMapping.useColorBasedEvaluation,
                        sheetNotes = existingMapping.sheetNotes,
                        extractedEvents = existingMapping.extractedEvents,
                    )
                    status = SyncStatus.NEEDS_SCHEMA_REVIEW
                }
            } else if (existingMapping.generatedBy != "HEURISTIC" &&
                existingMapping.headerFingerprint == newFp &&
                !existingPoisoned
            ) {
                chosenMapping = existingMapping
                status = SyncStatus.SYNCED
            } else if (existingMapping.generatedBy == "HEURISTIC" || existingPoisoned) {
                chosenMapping = heuristic.copy(
                    useColorBasedEvaluation = existingMapping.useColorBasedEvaluation,
                    sheetNotes = existingMapping.sheetNotes,
                    extractedEvents = existingMapping.extractedEvents,
                )
                status = SyncStatus.SYNCED
            } else {
                chosenMapping = heuristic.copy(
                    useColorBasedEvaluation = existingMapping.useColorBasedEvaluation,
                    sheetNotes = existingMapping.sheetNotes,
                    extractedEvents = existingMapping.extractedEvents,
                )
                status = SyncStatus.NEEDS_SCHEMA_REVIEW
            }
        } else {
            chosenMapping = heuristic.let {
                if (source.type == SourceType.GOOGLE_SHEET_SYLLABUS) it.copy(sheetKind = SheetKind.SYLLABUS_TABLE) else it
            }
            status = SyncStatus.SYNCED
        }

        applyMappingAndPersist(
            source = source,
            fetched = fetched,
            mapping = chosenMapping,
            profile = profile,
            now = now,
            overrideStatus = status,
            allowAiSheetEvaluation = allowAiSheetEvaluation,
        )
        return dataSourceDao.getById(source.id)?.toDomain() ?: source.copy(syncStatus = status)
    }

    /**
     * Sends ONLY the anonymized academic-group slice + formula hints to the user's single configured
     * AI model so the AI directly determines true score, group median, percentile, and lagging tasks
     * without fragile column-guessing heuristics. Falls back cleanly to null when offline/unconfigured.
     */
    private suspend fun evaluateGroupSliceWithAi(
        source: DataSource,
        subject: Subject?,
        slice: io.github.deedtm.omniterm.data.parser.sheets.GroupSliceExtractor.GroupSliceResult,
        effectiveSliceHash: String,
        previousScore: Double?,
        todayIsoDate: String,
        now: Long,
    ): CanonicalGradeSummary? {
        val cfg = preferencesStore.observeLlmConfig().first()
        val providerType = cfg.activeProvider
        val llm = llmRouter.providerFor(providerType, cfg)
        if (llm.checkAvailability() != io.github.deedtm.omniterm.domain.model.LlmAvailability.Available) {
            return null
        }
        val modelId = cfg.activeModel()
        val profile = preferencesStore.observeProfile().first()
        val anonymize = profile.anonymizeCloudPrompts && !providerType.isLocal
        val todayEpochDay = DateTimeUtils.currentLocalDate().toEpochDays()
        val memories = subject?.let { subjectMemoryDao.observeBySubject(it.id).first().map { m -> m.toDomain() } }.orEmpty()
        val (sysPrompt, usrPrompt) = io.github.deedtm.omniterm.domain.engine.AiSheetEvaluationPromptBuilder.build(
            subject = subject,
            sourceTitle = source.title,
            groupSliceText = slice.sliceText,
            todayIsoDate = todayIsoDate,
            profile = profile,
            anonymize = anonymize,
            memoryEntries = memories,
            todayEpochDay = todayEpochDay,
        )

        val maxOut = if (providerType.isLocal) 512 else 1400
        val raw = when (val res = llm.completeJson(sysPrompt, usrPrompt, modelId, maxOutputTokens = maxOut)) {
            is AppResult.Success -> res.value
            is AppResult.Failure -> {
                logger.warn("AiSheetEval", "Не удалось разобрать кусок группы ИИ (${source.title}): ${res.error.message}")
                return null
            }
        }

        val usedModel = raw.modelUsed.ifBlank { modelId }
        tokenUsageDao.insert(
            TokenUsageRecord(
                id = Uuid.random().toString(),
                timestampEpochMs = now,
                providerId = providerType.name,
                modelId = usedModel,
                operation = "SHEET_GROUP_EVAL",
                promptTokens = raw.promptTokens,
                cachedPromptTokens = raw.cachedPromptTokens,
                completionTokens = raw.completionTokens,
                estimatedCostUsd = TokenEstimator.estimateCostUsd(
                    modelId = usedModel,
                    promptTokens = raw.promptTokens,
                    cachedPromptTokens = raw.cachedPromptTokens,
                    completionTokens = raw.completionTokens,
                ),
            ).toEntity(),
        )

        val (eval, parseErr) = JsonExtractor.parseAiSheetEvaluationWithError(raw.content)
        if (eval == null) {
            logger.warn("AiSheetEval", "Ошибка JSON разбора таблицы (${source.title}): ${parseErr ?: "пусто"}", raw.content.take(800))
            return null
        }

        val deltaMed = if (eval.studentScore != null && eval.groupMedian != null) {
            kotlin.math.round((eval.studentScore - eval.groupMedian) * 100.0) / 100.0
        } else {
            null
        }
        val deltaPrev = if (eval.studentScore != null && previousScore != null) {
            kotlin.math.round((eval.studentScore - previousScore) * 100.0) / 100.0
        } else {
            null
        }
        val taskComparisons = eval.laggingTasks.map { t ->
            io.github.deedtm.omniterm.domain.model.CanonicalTaskComparison(
                taskTitle = t.title,
                studentRawValue = t.studentValue,
                groupCompletionRate = t.groupCompletionRate,
                isLaggingBehindGroup = true,
            )
        }

        logger.info(
            "AiSheetEval",
            "ИИ разобрал группу (${source.title}): score=${eval.studentScore}, med=${eval.groupMedian}, n=${slice.peerCount}",
        )

        return CanonicalGradeSummary(
            sourceId = source.id,
            sourceTitle = source.title,
            matchedStudentDisplay = slice.matchedStudentDisplay,
            matchedGroup = slice.matchedGroup,
            studentScore = eval.studentScore,
            maxScore = eval.maxScore,
            gradeLabel = eval.gradeLabel,
            admissionStatus = eval.admissionStatus,
            groupPeerCount = slice.peerCount,
            groupMedian = eval.groupMedian,
            groupMax = eval.groupMax,
            studentPercentile = eval.studentPercentile,
            deltaFromMedian = deltaMed,
            scoreDeltaSinceLastSync = deltaPrev,
            taskComparisons = taskComparisons,
            availableColumnHeaders = slice.availableColumnHeaders,
            rawStudentRowDigest = slice.myRowSummary,
            aiEvaluatedSliceHash = effectiveSliceHash,
            aiSummaryNote = eval.summaryNote,
            updatedAtEpochMs = now,
        )
    }

    /**
     * Detects stale non-manual cached schemas whose single total or grade column points to
     * a broken formula (#REF!), a constant column (e.g. semester number), or a per-assignment
     * repeated leaf header (e.g. one HW's "Оценка" or "Сумма" repeated across multiple blocks).
     */
    private fun isCachedMappingPoisoned(
        cached: SheetSchemaMapping,
        rows: List<List<String>>,
        freshHeuristic: SheetSchemaMapping,
    ): Boolean {
        if (cached.sheetKind != SheetKind.GRADE_TABLE || rows.isEmpty()) return false
        val headerRows = rows.take(cached.headerRowCount.coerceIn(1, 6))
        val maxCols = (headerRows + rows.drop(cached.dataStartRow).take(15)).maxOfOrNull { it.size } ?: 0
        val stacked = HeuristicSheetSchemaDetector.buildStackedColumnHeaders(headerRows, maxCols)
        val leafCounts = stacked
            .map { it.substringAfterLast(" > ").trim().lowercase() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()

        val dataRows = rows.drop(cached.dataStartRow).take(20)

        fun isColBrokenOrConstant(col: Int): Boolean {
            val cells = dataRows.mapNotNull { it.getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
            if (cells.isEmpty()) return true
            val errors = cells.count { HeuristicSheetSchemaDetector.isFormulaError(it) }
            val nums = cells.mapNotNull { if (HeuristicSheetSchemaDetector.isFormulaError(it)) null else HeuristicSheetSchemaDetector.parseLocaleDouble(it) }
            if (errors >= 2 && nums.isEmpty()) return true
            if (nums.size >= 3 && nums.distinct().size <= 1) return true
            return false
        }

        val totalCol = cached.totalScoreColumnIndex
        if (cached.totalScoreMode == TotalScoreMode.SINGLE_COLUMN && totalCol != null) {
            val totalLeaf = stacked.getOrNull(totalCol)?.substringAfterLast(" > ")?.trim()?.lowercase().orEmpty()
            if ((leafCounts[totalLeaf] ?: 0) >= 2) return true
            if (isColBrokenOrConstant(totalCol)) return true
        }
        if (cached.totalScoreMode == TotalScoreMode.SINGLE_COLUMN &&
            totalCol == null &&
            cached.sumScoreColumnIndices.isEmpty() &&
            (freshHeuristic.totalScoreColumnIndex != null || freshHeuristic.sumScoreColumnIndices.size >= 2)
        ) {
            return true
        }
        val gradeCol = cached.gradeColumnIndex
        if (gradeCol != null) {
            val gradeLeaf = stacked.getOrNull(gradeCol)?.substringAfterLast(" > ")?.trim()?.lowercase().orEmpty()
            if ((leafCounts[gradeLeaf] ?: 0) >= 2) return true
        }
        return false
    }

    private suspend fun applyMappingAndPersist(
        source: DataSource,
        fetched: FetchedSheet,
        mapping: SheetSchemaMapping,
        profile: StudentProfile,
        now: Long,
        overrideStatus: SyncStatus = SyncStatus.SYNCED,
        forceAiReevaluate: Boolean = false,
        allowAiSheetEvaluation: Boolean = false,
    ): CanonicalGradeSummary {
        val previous = gradeSnapshotDao.getBySourceId(source.id)?.toDomain()
        val subject = subjectDao.getById(source.subjectId)?.toDomain()
        val today = DateTimeUtils.currentLocalDate()
        val todayEpochDay = today.toEpochDays()
        if (subject != null) {
            ensureLegacyFactsMigrated(listOf(subject), now)
        }
        val subjectMemories = subject?.let {
            subjectMemoryDao.observeBySubject(it.id).first().map { m -> m.toDomain() }
        }.orEmpty()

        val filterByAcademicGroup = subject?.rules?.filterByAcademicGroup ?: true
        val customCohortMarker = subject?.rules?.customCohortMarker.orEmpty()

        val deterministicSummary = CanonicalSheetApplier.apply(
            sourceId = source.id,
            sourceTitle = source.title,
            rows = fetched.rows,
            mapping = mapping,
            userFullName = profile.fullName,
            userGroupCode = profile.groupCode,
            previousScore = previous?.studentScore,
            nowEpochMs = now,
            cellColors = fetched.cellColors,
            secondaryTabs = fetched.secondaryTabs,
            filterByAcademicGroup = filterByAcademicGroup,
            customCohortMarker = customCohortMarker,
        )

        val groupSlice = io.github.deedtm.omniterm.data.parser.sheets.GroupSliceExtractor.extract(
            tabName = fetched.selectedTab ?: source.title,
            rows = fetched.rows,
            cellColors = fetched.cellColors,
            sampleFormulasByCol = fetched.sampleFormulasByCol,
            userFullName = profile.fullName,
            userGroupCode = profile.groupCode,
            filterByAcademicGroup = filterByAcademicGroup,
            customCohortMarker = customCohortMarker,
        )
        val rulesFingerprint = subject?.let { s ->
            val memSig = subjectMemories
                .filter { it.category.feedsPlanner && it.decayTier(todayEpochDay) != MemoryDecayTier.EXPIRED }
                .take(8)
                .joinToString(";") { "${it.id}:${it.title}" }
            "${s.rules.gradingSystem}|${s.rules.passThreshold}|${s.rules.checkingFormat}|${s.rules.freeformNotes.take(400)}|${s.rules.blueprint?.gradingSummary.orEmpty()}|$memSig"
        }.orEmpty()
        val effectiveSliceHash = ContentHasher.sha256("${groupSlice.sliceHash}|$rulesFingerprint")

        val sheetNeedsAi = forceAiReevaluate || (
            mapping.totalScoreMode != TotalScoreMode.NONE && (
                deterministicSummary.studentScore == null ||
                    (mapping.totalScoreMode == TotalScoreMode.SINGLE_COLUMN && mapping.totalScoreColumnIndex == null)
                )
            )

        val aiEvaluatedSummary: CanonicalGradeSummary? = if (
            allowAiSheetEvaluation &&
            sheetNeedsAi &&
            mapping.generatedBy != "MANUAL" &&
            mapping.generatedBy != "AI_CELL_PINNED" &&
            mapping.sheetKind == SheetKind.GRADE_TABLE &&
            groupSlice.hasStudentRow &&
            groupSlice.sliceText.isNotBlank()
        ) {
            if (!forceAiReevaluate && previous != null && previous.aiEvaluatedSliceHash == effectiveSliceHash) {
                previous.copy(updatedAtEpochMs = now)
            } else {
                evaluateGroupSliceWithAi(
                    source = source,
                    subject = subject,
                    slice = groupSlice,
                    effectiveSliceHash = effectiveSliceHash,
                    previousScore = previous?.studentScore,
                    todayIsoDate = today.toString(),
                    now = now,
                )
            }
        } else {
            null
        }

        // Merge AI results onto deterministic summary so we never discard deterministic P25/P75/task metadata
        val baseSummary = if (aiEvaluatedSummary != null) {
            deterministicSummary.copy(
                studentScore = aiEvaluatedSummary.studentScore ?: deterministicSummary.studentScore,
                maxScore = aiEvaluatedSummary.maxScore ?: deterministicSummary.maxScore,
                gradeLabel = aiEvaluatedSummary.gradeLabel.ifBlank { deterministicSummary.gradeLabel },
                admissionStatus = aiEvaluatedSummary.admissionStatus.ifBlank { deterministicSummary.admissionStatus },
                groupMedian = aiEvaluatedSummary.groupMedian ?: deterministicSummary.groupMedian,
                groupMax = aiEvaluatedSummary.groupMax ?: deterministicSummary.groupMax,
                studentPercentile = aiEvaluatedSummary.studentPercentile ?: deterministicSummary.studentPercentile,
                deltaFromMedian = aiEvaluatedSummary.deltaFromMedian ?: deterministicSummary.deltaFromMedian,
                scoreDeltaSinceLastSync = aiEvaluatedSummary.scoreDeltaSinceLastSync ?: deterministicSummary.scoreDeltaSinceLastSync,
                taskComparisons = aiEvaluatedSummary.taskComparisons.ifEmpty { deterministicSummary.taskComparisons },
                aiEvaluatedSliceHash = aiEvaluatedSummary.aiEvaluatedSliceHash,
                aiSummaryNote = aiEvaluatedSummary.aiSummaryNote.ifBlank { deterministicSummary.aiSummaryNote },
                rawStudentRowDigest = aiEvaluatedSummary.rawStudentRowDigest.ifBlank { deterministicSummary.rawStudentRowDigest },
            )
        } else {
            deterministicSummary
        }

        // Strictly LOCAL-ONLY peer standings extraction (never leaves device / never in prompts or backups)
        val roster = runCatching {
            GroupRosterExtractor.extract(
                sourceId = source.id,
                subjectId = source.subjectId,
                sourceTitle = source.title,
                rows = fetched.rows,
                mapping = mapping,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
                nowEpochMs = now,
                cellColors = fetched.cellColors,
                filterByAcademicGroup = filterByAcademicGroup,
                customCohortMarker = customCohortMarker,
            )
        }.getOrNull()
        if (roster != null && roster.rankedCount > 0) {
            groupRosterDao.upsert(roster.toEntity())
        } else {
            groupRosterDao.deleteBySourceId(source.id)
        }

        val extraSummaries = mutableListOf<String>()
        val extraColumnHeaders = mutableListOf<String>()
        val secondaryRowValues = linkedMapOf<String, String>()
        val deterministicEvents = mutableListOf<ExtractedSheetEvent>()
        deterministicEvents += SheetEventsExtractor.extract(
            rows = fetched.rows,
            sourceTitle = source.title,
            tabName = fetched.selectedTab,
            today = today,
            headerRowCount = mapping.headerRowCount,
        )

        fetched.secondaryTabs.forEach { (tabName, tabPair) ->
            val (tabRows, tabColors) = tabPair
            if (tabRows.isEmpty()) return@forEach
            deterministicEvents += SheetEventsExtractor.extract(
                rows = tabRows,
                sourceTitle = source.title,
                tabName = tabName,
                today = today,
            )

            val isRosterTab = HeuristicSheetSchemaDetector.isStudentRoster(tabRows)
            val tabMapping = HeuristicSheetSchemaDetector.detect(
                rows = tabRows,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
            )
            val tabSummary = CanonicalSheetApplier.apply(
                sourceId = "${source.id}#$tabName",
                sourceTitle = tabName,
                rows = tabRows,
                mapping = tabMapping,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
                previousScore = null,
                nowEpochMs = now,
                cellColors = tabColors,
                filterByAcademicGroup = filterByAcademicGroup,
                customCohortMarker = customCohortMarker,
            )
            val targetPresentInRoster = !isRosterTab || tabSummary.matchedStudentDisplay.isNotBlank()
            if (!targetPresentInRoster) {
                // Skip secondary gradebook/roster tabs that belong to other cohorts and omit target student
                return@forEach
            }

            tabSummary.availableColumnHeaders.forEach { hdr ->
                extraColumnHeaders.add("$tabName / $hdr")
            }
            val tabValues = CanonicalSheetApplier.extractTargetRowValues(
                rows = tabRows,
                mapping = tabMapping,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
            )
            tabValues.forEach { (hdr, value) ->
                secondaryRowValues["$tabName / $hdr"] = value
            }
            val formatted = formatSecondaryTabSummary(tabName, tabSummary, tabRows, isRosterTab)
            if (formatted.isNotBlank()) {
                extraSummaries.add(formatted)
            }
        }

        val summary = baseSummary.copy(
            availableColumnHeaders = (baseSummary.availableColumnHeaders + extraColumnHeaders).distinct(),
            availableColumnOptions = baseSummary.availableColumnOptions,
            pinnedCellsSummary = baseSummary.pinnedCellsSummary,
            extraTabsSummary = extraSummaries,
            studentRank = roster?.currentUserRank ?: baseSummary.studentRank,
            lastSyncedEpochMs = now,
        )

        // Semantic equality check: if only volatile timestamp cells changed and canonical student/group
        // summary is identical, keep the existing snapshot so UI/LLM cache is never needlessly invalidated.
        val semanticNew = semanticSummaryFingerprint(summary)
        val semanticOld = previous?.let(::semanticSummaryFingerprint)
        if (semanticOld == null || semanticOld != semanticNew) {
            gradeSnapshotDao.upsert(summary.toEntity(source.subjectId))
            val diffs = GradeSummaryDiffEngine.computeDiffs(
                subject = subject,
                previous = previous,
                current = summary,
                nowEpochMs = now,
            )
            if (diffs.isNotEmpty()) {
                changeEventDao.insertAll(diffs.map { it.toEntity() })
                changeEventDao.trimExcess()
            }
            val prevScore = previous?.studentScore
            val currScore = summary.studentScore
            val scoreImproved = prevScore != null &&
                currScore != null &&
                currScore > prevScore + 0.05
            MemoryConsolidator.findAutoResolvedScoreOverrides(
                activeEntries = subjectMemories,
                sheetUpdatedAtEpochMs = now,
                scoreImproved = scoreImproved,
            ).forEach { memId ->
                subjectMemoryDao.updateStatus(memId, MemoryStatus.RESOLVED.name, null)
            }
        }

        // Persist daily GradeHistoryPoint (and ensure initial backfill when history is empty)
        if (summary.studentScore != null || summary.studentPercentile != null) {
            if (previous != null && gradeHistoryDao.countForSource(source.id) == 0 && previous.updatedAtEpochMs > 0L) {
                gradeHistoryDao.upsert(
                    GradeHistoryPoint(
                        sourceId = source.id,
                        subjectId = source.subjectId,
                        epochDay = previous.updatedAtEpochMs / 86_400_000L,
                        studentScore = previous.studentScore,
                        maxScore = previous.maxScore,
                        groupMedian = previous.groupMedian,
                        groupP25 = previous.groupP25,
                        groupP75 = previous.groupP75,
                        studentPercentile = previous.studentPercentile,
                        gradeLabel = previous.gradeLabel,
                        recordedAtEpochMs = previous.updatedAtEpochMs,
                    ).toEntity(),
                )
            }
            gradeHistoryDao.upsert(
                GradeHistoryPoint(
                    sourceId = source.id,
                    subjectId = source.subjectId,
                    epochDay = todayEpochDay,
                    studentScore = summary.studentScore,
                    maxScore = summary.maxScore,
                    groupMedian = summary.groupMedian,
                    groupP25 = summary.groupP25,
                    groupP75 = summary.groupP75,
                    studentPercentile = summary.studentPercentile,
                    gradeLabel = summary.gradeLabel,
                    recordedAtEpochMs = now,
                ).toEntity(),
            )
        }
        syncLinkedMetrics(source, fetched, mapping, summary, secondaryRowValues, profile, now)
        syncExtractedSheetEvents(
            source = source,
            events = (mapping.extractedEvents + deterministicEvents),
            today = today,
        )

        val updatedSource = source.copy(
            selectedTab = fetched.selectedTab ?: source.selectedTab,
            availableTabs = fetched.availableTabs.ifEmpty { source.availableTabs },
            contentHash = fetched.contentHash,
            headerFingerprint = mapping.headerFingerprint,
            schemaMappingJson = dataJson.encodeToString(mapping),
            lastSyncedEpochMs = now,
            syncStatus = overrideStatus,
            lastError = null,
        )
        dataSourceDao.upsert(updatedSource.toEntity())
        return if (previous != null && semanticOld == semanticNew) previous else summary
    }

    private fun formatSecondaryTabSummary(
        tabName: String,
        tabSummary: CanonicalGradeSummary,
        tabRows: List<List<String>>,
        isRosterTab: Boolean = false,
    ): String {
        if (isRosterTab && tabSummary.matchedStudentDisplay.isBlank()) {
            return ""
        }
        val parts = mutableListOf<String>()
        tabSummary.studentScore?.let { sc ->
            val maxPart = tabSummary.maxScore?.let { "/${formatCompactNumber(it)}" } ?: ""
            parts += "балл ${formatCompactNumber(sc)}$maxPart"
        }
        if (tabSummary.gradeLabel.isNotBlank()) parts += tabSummary.gradeLabel
        if (tabSummary.admissionStatus.isNotBlank()) parts += tabSummary.admissionStatus
        val lagging = tabSummary.taskComparisons.filter { it.isLaggingBehindGroup && !it.isExpired }
        if (lagging.isNotEmpty()) {
            parts += "отставания: ${lagging.take(2).joinToString(", ") { it.taskTitle }}"
        }
        if (parts.isNotEmpty()) {
            return "$tabName: ${parts.joinToString(", ")}"
        }
        if (isRosterTab) {
            return ""
        }
        if (tabSummary.syllabusRowsSummary.isNotEmpty()) {
            return "$tabName: ${tabSummary.syllabusRowsSummary.take(4).joinToString("; ")}"
        }
        val fallbackLines = tabRows.take(12).mapNotNull { rawRow ->
            val cleaned = VolatileCellFilter.stripVolatileCells(rawRow)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (cleaned.size >= 2) cleaned.take(4).joinToString(": ") else null
        }.take(4)
        return if (fallbackLines.isNotEmpty()) "$tabName: ${fallbackLines.joinToString("; ")}" else ""
    }

    private suspend fun syncExtractedSheetEvents(
        source: DataSource,
        events: List<ExtractedSheetEvent>,
        today: LocalDate,
    ) {
        syncExtractedSheetEventsForSourceId(
            sourceId = source.id,
            subjectId = source.subjectId,
            events = events,
            today = today,
        )
    }

    private suspend fun syncExtractedSheetEventsForSourceId(
        sourceId: String,
        subjectId: String,
        events: List<ExtractedSheetEvent>,
        today: LocalDate,
    ) {
        val subjectName = subjectDao.getById(subjectId)?.name.orEmpty()
        val minEpoch = today.minus(DatePeriod(days = 3)).toEpochDays()
        val existingForSource = checklistDao.getBySourceId(sourceId)
        val preservedNonTodoByKey = existingForSource
            .filter { it.status != "TODO" }
            .associateBy { "${it.title.lowercase().trim()}|${it.dueEpochDay}" }

        checklistDao.deletePendingBySource(sourceId)

        val existingOther = checklistDao.getBySubjectOnce(subjectId)
            .filter { it.sourceId != sourceId || it.status != "TODO" }
            .map { it.toDomain() }
            .toMutableList()

        val candidates = mutableListOf<StudyChecklistItem>()
        for (ev in events) {
            val dueEpoch = ev.dueIsoDate?.let { raw ->
                runCatching { LocalDate.parse(raw).toEpochDays() }.getOrNull()
            } ?: continue // Strictly require real dates for auto-extracted events
            if (dueEpoch < minEpoch) continue
            val key = "${ev.title.lowercase().trim()}|$dueEpoch"
            val preserved = preservedNonTodoByKey[key]
            val candidate = StudyChecklistItem(
                id = preserved?.id ?: "sheet_${sourceId}_${ContentHasher.sha256(key).take(12)}",
                subjectId = subjectId,
                sourceId = sourceId,
                title = ev.title,
                kind = ev.kind,
                dueEpochDay = dueEpoch,
                hasLatePenalty = preserved?.hasLatePenalty ?: false,
                maxLateWeeks = preserved?.maxLateWeeks,
                status = if (preserved?.status == "DONE") TaskStatus.DONE else TaskStatus.TODO,
                sortOrder = candidates.size,
            )
            if (ChecklistDeduplicator.isBogusDecimalSheetTask(candidate)) continue
            if (ChecklistDeduplicator.findMatchingExisting(candidate, existingOther, subjectName) != null) continue
            if (ChecklistDeduplicator.findMatchingExisting(candidate, candidates, subjectName) != null) continue
            candidates.add(candidate)
        }
        if (candidates.isEmpty()) return

        checklistDao.upsertAll(candidates.map { it.toEntity() })
    }

    private suspend fun cleanupAndDeduplicateChecklist(subjectId: String? = null) {
        val subjectNames = subjectDao.getActiveSubjects().associate { it.id to it.name }
        val rows = if (subjectId != null) {
            checklistDao.getBySubjectOnce(subjectId)
        } else {
            checklistDao.getAllOnce()
        }.map { it.toDomain() }
        val dedup = ChecklistDeduplicator.deduplicate(rows, subjectNames)
        if (dedup.updatedWinners.isNotEmpty()) {
            checklistDao.upsertAll(dedup.updatedWinners.map { it.toEntity() })
        }
        if (dedup.removedIds.isNotEmpty()) {
            dedup.removedIds.chunked(100).forEach { chunk ->
                checklistDao.deleteByIds(chunk)
            }
        }
    }

    private fun findStudentRowIndex(
        rows: List<List<String>>,
        nameCol: Int,
        userFullName: String,
    ): Int? {
        if (userFullName.isBlank()) return null
        val cols = (listOf(nameCol) + (0..3)).distinct().filter { it >= 0 }
        var bestIdx: Int? = null
        var bestScore = 0.0
        for (rIdx in rows.indices) {
            for (c in cols) {
                val cell = rows[rIdx].getOrNull(c)?.trim().orEmpty()
                if (cell.isEmpty()) continue
                val sc = FuzzyNameMatcher.matchScore(userFullName, cell)
                if (sc > bestScore) {
                    bestScore = sc
                    bestIdx = rIdx
                }
            }
        }
        return if (bestScore >= 0.82) bestIdx else null
    }

    private fun arePinnedCellsStillValid(
        mapping: SheetSchemaMapping,
        primaryRows: List<List<String>>,
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>>,
    ): Boolean {
        val refs = buildList {
            mapping.pinnedScoreCell?.let { add(it) }
            addAll(mapping.pinnedSumScoreCells)
            mapping.pinnedGradeCell?.let { add(it) }
            mapping.pinnedAdmissionCell?.let { add(it) }
        }
        if (refs.isEmpty()) {
            // Legacy manual column-only mapping without pinned cell refs
            val col = mapping.totalScoreColumnIndex ?: mapping.gradeColumnIndex ?: return true
            return primaryRows.any { it.size > col }
        }
        return refs.any { ref ->
            val refTab = ref.tabName
            val tabRows = if (refTab.isNullOrBlank()) {
                primaryRows
            } else {
                secondaryTabs.entries.firstOrNull { (t, _) ->
                    t.equals(refTab, ignoreCase = true) || t.contains(refTab, ignoreCase = true)
                }?.value?.first.orEmpty()
            }
            if (tabRows.isEmpty() || ref.rowIndex !in tabRows.indices) return@any false
            val cell = tabRows[ref.rowIndex].getOrNull(ref.colIndex)?.trim().orEmpty()
            !HeuristicSheetSchemaDetector.isFormulaError(cell)
        }
    }

    private fun formatCompactNumber(value: Double): String {
        val rounded = value.toLong()
        return if (value == rounded.toDouble()) rounded.toString() else NumberFormatter.formatDecimal(value, 1)
    }

    private fun semanticSummaryFingerprint(summary: CanonicalGradeSummary): String {
        val normalized = summary.copy(
            updatedAtEpochMs = 0L,
            lastSyncedEpochMs = 0L,
            scoreDeltaSinceLastSync = null,
        )
        return ContentHasher.sha256(dataJson.encodeToString(normalized))
    }

    /**
     * Idempotently backfills any legacy `Subject.rules.activeFacts` into unified `subject_memory`.
     */
    private suspend fun ensureLegacyFactsMigrated(subjects: List<Subject>, nowEpochMs: Long) {
        val existingIds = subjectMemoryDao.getAllOnce().map { it.id }.toSet()
        val toInsert = mutableListOf<SubjectMemoryEntry>()
        subjects.forEach { subj ->
            subj.rules.activeFacts.forEach { fact ->
                val memId = "fact_${fact.id}"
                if (memId in existingIds) return@forEach
                val cat = if (fact.kind == SubjectFactKind.ONE_OFF_RESULT) {
                    MemoryCategory.RESULT_OVERRIDE
                } else {
                    MemoryCategory.LIVE_STATUS
                }
                toInsert.add(
                    SubjectMemoryEntry(
                        id = memId,
                        subjectId = subj.id,
                        category = cat,
                        topicKey = MemoryConsolidator.normalizeTopicKey(fact.title, cat),
                        title = fact.title,
                        detail = fact.summary,
                        sourceLabel = fact.kind.labelRu,
                        status = if (fact.resolved) MemoryStatus.RESOLVED else MemoryStatus.ACTIVE,
                        observedAtEpochMs = if (fact.createdAtEpochMs > 0L) fact.createdAtEpochMs else nowEpochMs,
                    ),
                )
            }
        }
        if (toInsert.isNotEmpty()) {
            subjectMemoryDao.upsertAll(toInsert.map { it.toEntity() })
        }
    }

    private suspend fun syncLocalPdf(source: DataSource, now: Long): DataSource {
        val effectiveLocation = migrateLegacyLocalLocationIfPossible(source)
        return try {
            val parsed = pdfDocumentParser.parse(source.id, source.title, effectiveLocation)
            materialDigestDao.upsert(
                parsed.extracted.index.toEntity(source.subjectId, parsed.extracted.compactText, now),
            )
            source.copy(
                location = effectiveLocation,
                contentHash = parsed.contentHash,
                lastSyncedEpochMs = now,
                syncStatus = SyncStatus.SYNCED,
                lastError = null,
            )
        } catch (ex: Exception) {
            handleLocalFileSyncFailure(source, effectiveLocation, now, ex)
        }
    }

    private suspend fun syncLocalTextDoc(source: DataSource, now: Long): DataSource {
        val effectiveLocation = migrateLegacyLocalLocationIfPossible(source)
        return try {
            val parsed = textAndDocxParser.parseUri(source.id, source.title, effectiveLocation)
            materialDigestDao.upsert(
                parsed.extracted.index.toEntity(source.subjectId, parsed.extracted.compactText, now),
            )
            source.copy(
                location = effectiveLocation,
                contentHash = parsed.contentHash,
                lastSyncedEpochMs = now,
                syncStatus = SyncStatus.SYNCED,
                lastError = null,
            )
        } catch (ex: Exception) {
            handleLocalFileSyncFailure(source, effectiveLocation, now, ex)
        }
    }

    private fun migrateLegacyLocalLocationIfPossible(source: DataSource): String {
        if (source.location.startsWith("file://", ignoreCase = true)) return source.location
        return platform.persistLocalSourceCopy(source.location, source.title)
    }

    private suspend fun handleLocalFileSyncFailure(
        source: DataSource,
        effectiveLocation: String,
        now: Long,
        ex: Exception,
    ): DataSource {
        if (!isLocalFileAccessError(ex)) throw ex
        val cachedDigest = materialDigestDao.getBySourceId(source.id)
        if (cachedDigest != null && cachedDigest.compactTextCache.isNotBlank()) {
            logger.warn(
                "Sync",
                "Доступ к внешнему файлу «${source.title}» отозван системой — сохранён кэшированный дайджест в БД",
                ex.message,
            )
            return source.copy(
                location = effectiveLocation,
                lastSyncedEpochMs = now,
                syncStatus = SyncStatus.SYNCED,
                lastError = null,
            )
        }
        throw IllegalStateException(
            "Нет доступа к файлу «${source.title}» (система отозвала разрешение) — прикрепи файл заново",
            ex,
        )
    }

    private suspend fun syncWebOrGit(source: DataSource, now: Long): DataSource {
        val parsed = webAndGitParser.fetchAndParse(
            sourceId = source.id,
            sourceTitle = source.title,
            rawUrl = source.location,
            isGitRepo = source.type == SourceType.GIT_REPO,
        )
        materialDigestDao.upsert(
            parsed.index.toEntity(source.subjectId, parsed.compactText, now),
        )
        return source.copy(
            contentHash = parsed.contentHash,
            lastSyncedEpochMs = now,
            syncStatus = SyncStatus.SYNCED,
            lastError = null,
        )
    }

    private suspend fun syncPastedNote(source: DataSource, now: Long): DataSource {
        val cleanText = source.location.trim()
        val lines = cleanText.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        val ruleKeywords = listOf("порог", "допуск", "автомат", "штраф", "экзам", "балл", "критер", "устн", "%")
        val rules = lines.filter { line ->
            val lower = line.lowercase()
            ruleKeywords.any { lower.contains(it) }
        }.take(8)
        val topics = lines.filter { it.length in 4..100 }.take(10)

        val index = CanonicalMaterialIndex(
            sourceId = source.id,
            sourceTitle = source.title,
            docKind = "NOTE",
            pageCount = 0,
            topics = topics,
            rulesExtracted = rules,
            tocOutline = emptyList(),
            compactSummary = cleanText.take(650),
            normalizedBy = "DETERMINISTIC",
        )
        materialDigestDao.upsert(index.toEntity(source.subjectId, cleanText.take(4000), now))
        return source.copy(
            contentHash = ContentHasher.sha256(cleanText),
            lastSyncedEpochMs = now,
            syncStatus = SyncStatus.SYNCED,
            lastError = null,
        )
    }

    private suspend fun syncLinkedMetrics(
        source: DataSource,
        fetched: FetchedSheet,
        mapping: SheetSchemaMapping,
        summary: CanonicalGradeSummary,
        extraRowValues: Map<String, String>,
        profile: StudentProfile,
        now: Long,
    ) {
        val subject = subjectDao.getById(source.subjectId)?.toDomain()
        val bpSpecsByMetricId = subject?.rules?.blueprint?.autoTrackers
            .orEmpty()
            .associateBy { "bp_${source.subjectId}_${it.id}" }

        val linked = metricDao.getBySubject(source.subjectId)
            .filter { metric ->
                val spec = bpSpecsByMetricId[metric.id]
                metric.linkedSourceId == source.id || (spec != null && spec.sourceId == null)
            }
            .map { it.toDomain() }
        if (linked.isEmpty()) return

        val rowValues = linkedMapOf<String, String>().apply {
            putAll(
                CanonicalSheetApplier.extractTargetRowValues(
                    rows = fetched.rows,
                    mapping = mapping,
                    userFullName = profile.fullName,
                    userGroupCode = profile.groupCode,
                ),
            )
            putAll(extraRowValues)
        }

        val updated = linked.mapNotNull { metric ->
            val bpSpec = bpSpecsByMetricId[metric.id]
            if (bpSpec != null) {
                val evaluated = CanonicalSheetApplier.evaluateAutoTracker(
                    spec = bpSpec,
                    primaryRows = fetched.rows,
                    primaryColors = fetched.cellColors,
                    primaryMapping = mapping,
                    secondaryTabs = fetched.secondaryTabs,
                    userFullName = profile.fullName,
                    userGroupCode = profile.groupCode,
                )
                if (evaluated != null) {
                    val (num, text) = evaluated
                    return@mapNotNull metric.copy(
                        currentNumeric = num ?: metric.currentNumeric,
                        currentText = text.ifBlank { metric.currentText },
                        updatedAtEpochMs = now,
                    )
                }
            }

            val colKey = metric.linkedColumnHeader?.trim().orEmpty()
            if (colKey.isEmpty() || colKey.equals("__TOTAL__", ignoreCase = true)) {
                val score = summary.studentScore
                val text = score?.toString() ?: summary.gradeLabel
                if (score == null && text.isBlank()) return@mapNotNull null
                metric.copy(
                    currentNumeric = score ?: metric.currentNumeric,
                    currentText = text.ifBlank { metric.currentText },
                    updatedAtEpochMs = now,
                )
            } else {
                val matchedEntry = rowValues.entries.firstOrNull { (hdr, _) ->
                    hdr.equals(colKey, ignoreCase = true)
                } ?: rowValues.entries.firstOrNull { (hdr, _) ->
                    hdr.contains(colKey, ignoreCase = true)
                }
                val rawCell = matchedEntry?.value
                    ?: summary.taskComparisons.firstOrNull { it.taskTitle.equals(colKey, ignoreCase = true) }?.studentRawValue
                    ?: return@mapNotNull null

                val num = HeuristicSheetSchemaDetector.parseLocaleDouble(rawCell)
                metric.copy(
                    currentNumeric = num ?: metric.currentNumeric,
                    currentText = rawCell.ifBlank { metric.currentText },
                    updatedAtEpochMs = now,
                )
            }
        }
        if (updated.isNotEmpty()) {
            metricDao.upsertAll(updated.map { it.toEntity() })
            val epochDay = DateTimeUtils.currentLocalDate().toEpochDays()
            val historyPoints = updated.mapNotNull { m ->
                val eff = m.effectiveNumeric ?: return@mapNotNull null
                MetricHistoryEntity(
                    metricId = m.id,
                    epochDay = epochDay,
                    effectiveNumeric = eff,
                    recordedAtEpochMs = now,
                )
            }
            if (historyPoints.isNotEmpty()) {
                metricHistoryDao.upsertAll(historyPoints)
            }
        }
    }

    private fun shouldIncludeSecondaryTab(tabName: String, userGroupCode: String): Boolean =
        Companion.shouldIncludeSecondaryTab(tabName, userGroupCode)

    private suspend fun fetchGoogleSheet(
        rawUrl: String,
        selectedTab: String?,
        userGroupCode: String = "",
    ): FetchedSheet {
        val resolved = GoogleSheetsUrlResolver.resolve(rawUrl)
            ?: error("Некорректная ссылка на Google Таблицу")

        val xlsxBytes: ByteArray? = resolved.xlsxUrl?.let { xlsxUrl ->
            runCatching {
                val resp = httpClient.get(xlsxUrl) {
                    header("User-Agent", "OmniTerm/1.0")
                }
                if (resp.status.isSuccess()) {
                    val bytes = resp.bodyAsBytes()
                    if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
                        bytes
                    } else {
                        null
                    }
                } else {
                    null
                }
            }.getOrNull()
        }

        // 1) Explicit tab selected by name + XLSX available -> parse primary + secondary tabs at once
        if (xlsxBytes != null && !selectedTab.isNullOrBlank()) {
            val multi = PureKotlinXlsxParser.parseWithSecondaryTabs(
                xlsxBytes = xlsxBytes,
                preferredTabName = selectedTab,
                maxSecondaryTabs = 8,
            ) { shouldIncludeSecondaryTab(it, userGroupCode) }
            val wb = multi.primary
            return FetchedSheet(
                rows = wb.rows,
                cellColors = wb.cellColors,
                availableTabs = wb.tabNames,
                selectedTab = wb.selectedTab,
                contentHash = hashSheetGrid(wb.rows, wb.cellColors, multi.secondaryTabs),
                secondaryTabs = multi.secondaryTabs,
                sampleFormulasByCol = wb.sampleFormulasByCol,
            )
        }

        // 2) URL includes explicit ?gid=... and XLSX is available -> resolve exact matching tab inside XLSX
        // so we preserve BOTH the targeted tab AND full RGB background colors + secondary tabs!
        if (xlsxBytes != null && resolved.requestedGid != null) {
            val probeWb = PureKotlinXlsxParser.parse(xlsxBytes, preferredTabName = null)
            val gidMatchedTab = probeWb.sheetIdsByName.entries
                .firstOrNull { (_, sheetId) -> sheetId == resolved.requestedGid }?.key

            if (gidMatchedTab != null) {
                val multi = PureKotlinXlsxParser.parseWithSecondaryTabs(
                    xlsxBytes = xlsxBytes,
                    preferredTabName = gidMatchedTab,
                    maxSecondaryTabs = 8,
                ) { shouldIncludeSecondaryTab(it, userGroupCode) }
                val wb = multi.primary
                return FetchedSheet(
                    rows = wb.rows,
                    cellColors = wb.cellColors,
                    availableTabs = wb.tabNames,
                    selectedTab = wb.selectedTab,
                    contentHash = hashSheetGrid(wb.rows, wb.cellColors, multi.secondaryTabs),
                    secondaryTabs = multi.secondaryTabs,
                    sampleFormulasByCol = wb.sampleFormulasByCol,
                )
            }

            // Google Sheet gid values don't always equal sequential sheetId; match via CSV top rows
            val csvRows = runCatching {
                val resp = httpClient.get(resolved.csvUrl) { header("User-Agent", "OmniTerm/1.0") }
                if (resp.status.isSuccess()) Rfc4180CsvParser.parse(resp.bodyAsText()) else null
            }.getOrNull()

            if (csvRows != null) {
                val csvSig = rowSignature(csvRows)
                for (tabName in probeWb.tabNames) {
                    val candidateWb = PureKotlinXlsxParser.parse(xlsxBytes, preferredTabName = tabName)
                    if (rowSignature(candidateWb.rows) == csvSig) {
                        val multi = PureKotlinXlsxParser.parseWithSecondaryTabs(
                            xlsxBytes = xlsxBytes,
                            preferredTabName = tabName,
                            maxSecondaryTabs = 8,
                        ) { shouldIncludeSecondaryTab(it, userGroupCode) }
                        val wb = multi.primary
                        return FetchedSheet(
                            rows = wb.rows,
                            cellColors = wb.cellColors,
                            availableTabs = wb.tabNames,
                            selectedTab = wb.selectedTab,
                            contentHash = hashSheetGrid(wb.rows, wb.cellColors, multi.secondaryTabs),
                            secondaryTabs = multi.secondaryTabs,
                            sampleFormulasByCol = wb.sampleFormulasByCol,
                        )
                    }
                }
                // Fallback to CSV rows if tab match failed, preserving available tab list
                return FetchedSheet(
                    rows = csvRows,
                    cellColors = emptyList(),
                    availableTabs = probeWb.tabNames,
                    selectedTab = selectedTab,
                    contentHash = hashSheetGrid(csvRows, emptyList()),
                )
            }
        }

        // 3) Standard XLSX without gid or multi-tab workbook
        if (xlsxBytes != null) {
            val multi = PureKotlinXlsxParser.parseWithSecondaryTabs(
                xlsxBytes = xlsxBytes,
                preferredTabName = null,
                maxSecondaryTabs = 8,
            ) { shouldIncludeSecondaryTab(it, userGroupCode) }
            val wb = multi.primary
            return FetchedSheet(
                rows = wb.rows,
                cellColors = wb.cellColors,
                availableTabs = wb.tabNames,
                selectedTab = wb.selectedTab,
                contentHash = hashSheetGrid(wb.rows, wb.cellColors, multi.secondaryTabs),
                secondaryTabs = multi.secondaryTabs,
                sampleFormulasByCol = wb.sampleFormulasByCol,
            )
        }

        // 4) Published pubhtml fallback (CSV only)
        val resp = httpClient.get(resolved.csvUrl) {
            header("User-Agent", "OmniTerm/1.0")
        }
        if (!resp.status.isSuccess()) {
            error("HTTP ${resp.status.value} при загрузке таблицы (проверь доступ «по ссылке»)")
        }
        val csvRows = Rfc4180CsvParser.parse(resp.bodyAsText())
        return FetchedSheet(
            rows = csvRows,
            cellColors = emptyList(),
            availableTabs = emptyList(),
            selectedTab = selectedTab,
            contentHash = hashSheetGrid(csvRows, emptyList()),
        )
    }

    private fun hashSheetGrid(
        rows: List<List<String>>,
        colors: List<List<String?>>,
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
    ): String {
        val normalized = buildString {
            rows.forEachIndexed { rIdx, row ->
                val stripped = VolatileCellFilter.stripVolatileCells(row)
                append(stripped.joinToString("|"))
                val rowColors = colors.getOrNull(rIdx)
                if (!rowColors.isNullOrEmpty()) {
                    append("#")
                    append(rowColors.joinToString(",") { it.orEmpty() })
                }
                append('\n')
            }
            secondaryTabs.forEach { (tabName, pair) ->
                append("TAB:").append(tabName).append('\n')
                pair.first.forEach { row ->
                    append(VolatileCellFilter.stripVolatileCells(row).joinToString("|")).append('\n')
                }
            }
        }
        return ContentHasher.sha256(normalized)
    }

    companion object {
        private val googleSheetUrlRegex = Regex("""https?://docs\.google\.com/spreadsheets/[^\s<>"]+""", RegexOption.IGNORE_CASE)
        private val tabGroupRegex = Regex("""\b[A-ZА-ЯЁ]{1,4}[-]?\d{3,5}[a-zа-яё]?\b""", RegexOption.IGNORE_CASE)
        private val tabTwoDigitRangeRegex = Regex("""\b(\d{2})\s*[-–]\s*(\d{2})\b""")
        private val standaloneTwoDigitTabRegex = Regex("""^\d{2}(?:\s+.*)?$|^(?:гр\.?|gr\.?|group|form)\s*\d{2}\b""", RegexOption.IGNORE_CASE)
        private val twoDigitExtractRegex = Regex("""\b(\d{2})\b""")

        internal fun isLocalFileAccessError(ex: Throwable): Boolean {
            var cur: Throwable? = ex
            while (cur != null) {
                val cls = cur::class.simpleName.orEmpty()
                val msg = cur.message.orEmpty()
                if (cls.contains("SecurityException", ignoreCase = true) ||
                    cls.contains("FileNotFoundException", ignoreCase = true) ||
                    msg.contains("Permission Denial", ignoreCase = true) ||
                    msg.contains("ACTION_OPEN_DOCUMENT", ignoreCase = true) ||
                    msg.contains("MediaDocumentsProvider", ignoreCase = true) ||
                    msg.contains("Не удалось открыть PDF-файл", ignoreCase = true) ||
                    msg.contains("Не удалось прочитать файл", ignoreCase = true)
                ) {
                    return true
                }
                cur = cur.cause
            }
            return false
        }

        internal fun shouldIncludeSecondaryTab(tabName: String, userGroupCode: String): Boolean {
            val cleanTab = tabName.trim()
            if (cleanTab.isEmpty()) return false
            if (cleanTab.startsWith("_") || cleanTab.equals("template", ignoreCase = true)) return false
            if (userGroupCode.isBlank()) return true

            val groupMatches = tabGroupRegex.findAll(cleanTab).map { it.value }.toList()
            if (groupMatches.isNotEmpty()) {
                return groupMatches.any { FuzzyNameMatcher.groupsMatch(it, userGroupCode) }
            }

            val userTwoDigits = Regex("""(\d{2})$""").find(userGroupCode.trim())?.groupValues?.get(1)?.toIntOrNull()
                ?: return true

            val rangeMatches = tabTwoDigitRangeRegex.findAll(cleanTab)
                .mapNotNull { m ->
                    val lo = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                    val hi = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                    if (lo in 10..69 && hi in lo..69 && (hi - lo) <= 15) lo..hi else null
                }
                .toList()
            if (rangeMatches.isNotEmpty()) {
                return rangeMatches.any { range -> userTwoDigits in range }
            }

            if (standaloneTwoDigitTabRegex.containsMatchIn(cleanTab)) {
                val nums = twoDigitExtractRegex.findAll(cleanTab)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .filter { it in 10..69 }
                    .toList()
                if (nums.isNotEmpty()) {
                    return userTwoDigits in nums
                }
            }
            return true
        }
    }

    private fun encodeAudioAttachment(
        uriString: String,
        displayName: String,
        mimeType: String,
    ): io.github.deedtm.omniterm.data.ai.LlmAudioInput? {
        return runCatching {
            val bytes = platform.readBytesFromUri(uriString) ?: return@runCatching null
            if (bytes.isEmpty() || bytes.size > 6 * 1024 * 1024) return@runCatching null
            val lowName = displayName.lowercase()
            val lowMime = mimeType.lowercase()
            val format = when {
                lowName.endsWith(".wav") || lowMime.contains("wav") -> "wav"
                lowName.endsWith(".mp3") || lowMime.contains("mpeg") -> "mp3"
                lowName.endsWith(".ogg") || lowName.endsWith(".opus") || lowMime.contains("ogg") -> "ogg"
                lowName.endsWith(".m4a") || lowMime.contains("mp4") || lowMime.contains("aac") -> "m4a"
                else -> "wav"
            }
            io.github.deedtm.omniterm.data.ai.LlmAudioInput(
                base64Data = Base64.encode(bytes),
                format = format,
                fileName = displayName.ifBlank { "voice.$format" },
            )
        }.getOrNull()
    }

    private fun summarizeLocalSheetRows(
        title: String,
        tabName: String,
        rows: List<List<String>>,
        cellColors: List<List<String?>>,
        profile: StudentProfile,
        now: Long,
    ): Pair<OneOffSheetExtract, String> {
        val mapping = HeuristicSheetSchemaDetector.detect(rows, profile.fullName, profile.groupCode)
        val summary = CanonicalSheetApplier.apply(
            sourceId = "local_${ContentHasher.sha256(title).take(8)}",
            sourceTitle = tabName,
            rows = rows,
            mapping = mapping,
            userFullName = profile.fullName,
            userGroupCode = profile.groupCode,
            previousScore = null,
            nowEpochMs = now,
            cellColors = cellColors,
        )
        val scoreStr = summary.studentScore?.let {
            val maxPart = summary.maxScore?.let { m -> "/${formatCompactNumber(m)}" } ?: ""
            "${formatCompactNumber(it)}$maxPart"
        }.orEmpty()
        val medStr = summary.groupMedian?.let { formatCompactNumber(it) }.orEmpty()
        val pctStr = summary.studentPercentile?.let { "${(it * 100f).toInt()}%" }.orEmpty()
        val compact = buildList {
            if (scoreStr.isNotEmpty()) add("балл=$scoreStr")
            if (summary.gradeLabel.isNotBlank()) add("оценка=${summary.gradeLabel}")
            if (summary.admissionStatus.isNotBlank()) add("статус=${summary.admissionStatus}")
            if (medStr.isNotEmpty()) add("мед=$medStr")
            if (pctStr.isNotEmpty()) add("перц=$pctStr")
        }.joinToString(", ").ifBlank { "строк: ${rows.size}" }

        // Avoid leaking classmate names & grades from local gradebooks to cloud LLM prompts.
        // Only send a top-row preview when the table is NOT a student roster (e.g. a schedule).
        val isRoster = summary.matchedStudentDisplay.isNotBlank() ||
            HeuristicSheetSchemaDetector.isStudentRoster(rows) ||
            mapping.sumScoreColumnIndices.isNotEmpty() ||
            (rows.size >= 3 && mapping.nameColumnIndex >= 0)
        val previewText = if (isRoster) {
            ""
        } else {
            rows.take(25).mapNotNull { row ->
                val joined = row.take(8).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" | ")
                joined.takeIf { it.isNotBlank() }
            }.joinToString("\n").take(2_500)
        }

        return OneOffSheetExtract(
            url = "local://$title",
            tabName = tabName,
            studentFound = summary.matchedStudentDisplay.isNotBlank(),
            scoreText = scoreStr,
            gradeLabel = summary.gradeLabel,
            groupMedianText = medStr,
            percentileText = pctStr,
            compactSummary = compact,
        ) to previewText
    }

    private fun isDisallowedFetchHost(url: String): Boolean {
        val host = url.substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .lowercase()
            .trim('[', ']')
        if (host.isEmpty() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return true
        if (host == "127.0.0.1" || host == "0.0.0.0" || host == "::1") return true
        val octets = host.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size == 4) {
            val (a, b) = octets[0] to octets[1]
            if (a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168)) {
                return true
            }
        }
        return false
    }

    private fun rowSignature(rows: List<List<String>>): String {
        return rows.take(4)
            .map(VolatileCellFilter::stripVolatileCells)
            .joinToString("\n") { row ->
                row.take(8).joinToString("|") { it.trim() }
            }
    }
}
