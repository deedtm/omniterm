@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.deedtm.omniterm.shared

import io.github.deedtm.omniterm.core.coroutines.DefaultDispatcherProvider
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.ai.AiJobManager
import io.github.deedtm.omniterm.data.ai.LlmRouter
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.data.parser.document.TextAndDocxParser
import io.github.deedtm.omniterm.data.parser.web.WebAndGitParser
import io.github.deedtm.omniterm.data.platform.IosDataFactories
import io.github.deedtm.omniterm.data.platform.IosKeychainCipher
import io.github.deedtm.omniterm.data.platform.IosPdfDocumentReader
import io.github.deedtm.omniterm.data.platform.IosPlatformEnvironment
import io.github.deedtm.omniterm.data.platform.UnavailableLocalLlmProvider
import io.github.deedtm.omniterm.data.repository.AnalyticsRepositoryImpl
import io.github.deedtm.omniterm.data.repository.BackupRepositoryImpl
import io.github.deedtm.omniterm.data.repository.LlmSettingsRepositoryImpl
import io.github.deedtm.omniterm.data.repository.PlanRepositoryImpl
import io.github.deedtm.omniterm.data.repository.ProfileRepositoryImpl
import io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl
import io.github.deedtm.omniterm.data.repository.StudyInfoRepositoryImpl
import io.github.deedtm.omniterm.data.repository.SubjectMemoryRepositoryImpl
import io.github.deedtm.omniterm.data.repository.SubjectRepositoryImpl
import io.github.deedtm.omniterm.data.telegram.TelegramTdLibRepository
import io.github.deedtm.omniterm.data.update.GitHubUpdateChecker
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AppUpdateInfo
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.engine.GroupOverviewAggregator
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.GroupSemesterOverview
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.StudyInfoNote
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.TelegramAuthStep
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.domain.model.TelegramFolderItem
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import io.github.deedtm.omniterm.domain.model.WeekOverloadSummary
import io.github.deedtm.omniterm.domain.usecase.ApplyInboxProposalsUseCase
import io.github.deedtm.omniterm.domain.usecase.AttachLocalDocumentUseCase
import io.github.deedtm.omniterm.domain.usecase.BuildWidgetSnapshotUseCase
import io.github.deedtm.omniterm.domain.usecase.CompileSubjectBlueprintUseCase
import io.github.deedtm.omniterm.domain.usecase.DashboardState
import io.github.deedtm.omniterm.domain.usecase.ExportBackupUseCase
import io.github.deedtm.omniterm.domain.usecase.ExportCalculationsReportUseCase
import io.github.deedtm.omniterm.domain.usecase.ExportCalendarIcsUseCase
import io.github.deedtm.omniterm.domain.usecase.GenerateAiStudyPlanUseCase
import io.github.deedtm.omniterm.domain.usecase.ImportBackupUseCase
import io.github.deedtm.omniterm.domain.usecase.ImportSubjectsFromScheduleUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveCalendarScheduleUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveChangeFeedUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveDashboardUseCase
import io.github.deedtm.omniterm.domain.usecase.ParseInboxWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.SyncAllSourcesUseCase
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlin.concurrent.Volatile
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.uuid.Uuid

data class IosActionResult(
    val ok: Boolean,
    val message: String,
    val payload: String = "",
)

data class IosInboxParseOutcome(
    val ok: Boolean,
    val errorMessage: String = "",
    val result: InboxParseResult? = null,
)

/**
 * Root KMP facade exposed to SwiftUI (OmniTermApp) via OmniTermShared.xcframework + SKIE.
 */
class IosAppBridge {

    private val dispatchers = DefaultDispatcherProvider()
    private val platform = IosPlatformEnvironment()
    private val cipher = IosKeychainCipher()
    private val dataStore = IosDataFactories.createDataStore()
    private val preferencesStore = PreferencesStore(dataStore, cipher)
    private val database = IosDataFactories.createDatabase(dispatchers)
    private val httpClient = IosDataFactories.createHttpClient()

    private val logger = DiagnosticLogger(database.diagnosticLogDao(), dispatchers)
    private val pdfReader = IosPdfDocumentReader(platform)
    private val textAndDocxParser = TextAndDocxParser(platform)
    private val webAndGitParser = WebAndGitParser(httpClient)
    private val localLlmProvider = UnavailableLocalLlmProvider()

    @Volatile
    private var isForeground: Boolean = true
    private var bgTaskId: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid

    private val aiJobManager = AiJobManager(
        dispatchers = dispatchers,
        logger = logger,
        onKeepAliveStart = { beginIosBackgroundTask() },
        onKeepAliveUpdate = { },
        onKeepAliveStop = { endIosBackgroundTask() },
        onBackgroundCompleted = { title, body ->
            if (!isForeground) {
                postLocalCompletionNotification(title, body)
            }
        },
    )

    private val llmRouter = LlmRouter(
        httpClient = httpClient,
        dispatchers = dispatchers,
        preferencesStore = preferencesStore,
        logger = logger,
        aiCoreProvider = localLlmProvider,
    )

    private val profileRepository = ProfileRepositoryImpl(preferencesStore)
    private val subjectRepository = SubjectRepositoryImpl(
        subjectDao = database.subjectDao(),
        checklistDao = database.checklistDao(),
        metricDao = database.subjectMetricDao(),
        metricHistoryDao = database.metricHistoryDao(),
        subjectMemoryDao = database.subjectMemoryDao(),
    )
    private val studyInfoRepository = StudyInfoRepositoryImpl(database.studyInfoNoteDao())
    private val subjectMemoryRepository = SubjectMemoryRepositoryImpl(database.subjectMemoryDao())
    private val analyticsRepository = AnalyticsRepositoryImpl(
        changeEventDao = database.changeEventDao(),
        gradeHistoryDao = database.gradeHistoryDao(),
        groupRosterDao = database.groupRosterDao(),
    )
    private val sourceRepository = SourceRepositoryImpl(
        platform = platform,
        dispatchers = dispatchers,
        httpClient = httpClient,
        subjectDao = database.subjectDao(),
        dataSourceDao = database.dataSourceDao(),
        gradeSnapshotDao = database.gradeSnapshotDao(),
        materialDigestDao = database.materialDigestDao(),
        checklistDao = database.checklistDao(),
        metricDao = database.subjectMetricDao(),
        metricHistoryDao = database.metricHistoryDao(),
        tokenUsageDao = database.tokenUsageDao(),
        studyInfoNoteDao = database.studyInfoNoteDao(),
        subjectMemoryDao = database.subjectMemoryDao(),
        changeEventDao = database.changeEventDao(),
        gradeHistoryDao = database.gradeHistoryDao(),
        groupRosterDao = database.groupRosterDao(),
        preferencesStore = preferencesStore,
        pdfDocumentParser = pdfReader,
        textAndDocxParser = textAndDocxParser,
        webAndGitParser = webAndGitParser,
        llmRouter = llmRouter,
        logger = logger,
        aiJobManager = aiJobManager,
    )
    private val telegramRepository = TelegramTdLibRepository(
        platform = platform,
        dispatchers = dispatchers,
        preferencesStore = preferencesStore,
        subjectDao = database.subjectDao(),
        sourceRepository = sourceRepository,
        logger = logger,
    )
    private val planRepository = PlanRepositoryImpl(
        aiStudyPlanDao = database.aiStudyPlanDao(),
        tokenUsageDao = database.tokenUsageDao(),
        preferencesStore = preferencesStore,
        llmRouter = llmRouter,
        logger = logger,
        aiJobManager = aiJobManager,
    )
    private val llmSettingsRepository = LlmSettingsRepositoryImpl(
        preferencesStore = preferencesStore,
        llmRouter = llmRouter,
        logger = logger,
        aiJobManager = aiJobManager,
    )
    private val backupRepository = BackupRepositoryImpl(
        preferencesStore = preferencesStore,
        subjectDao = database.subjectDao(),
        dataSourceDao = database.dataSourceDao(),
        checklistDao = database.checklistDao(),
        metricDao = database.subjectMetricDao(),
        metricHistoryDao = database.metricHistoryDao(),
        studyInfoNoteDao = database.studyInfoNoteDao(),
        subjectMemoryDao = database.subjectMemoryDao(),
    )
    private val updateChecker = GitHubUpdateChecker(
        platform = platform,
        httpClient = httpClient,
        dispatchers = dispatchers,
    )

    private val priorityEngine = DeterministicPriorityEngine()
    private val promptBudgetBuilder = PromptBudgetBuilder()

    private val observeDashboardUseCase = ObserveDashboardUseCase(
        profileRepository = profileRepository,
        subjectRepository = subjectRepository,
        sourceRepository = sourceRepository,
        planRepository = planRepository,
        llmSettingsRepository = llmSettingsRepository,
        priorityEngine = priorityEngine,
        promptBudgetBuilder = promptBudgetBuilder,
        subjectMemoryRepository = subjectMemoryRepository,
    )
    private val syncAllSourcesUseCase = SyncAllSourcesUseCase(sourceRepository, llmSettingsRepository)
    private val observeCalendarScheduleUseCase = ObserveCalendarScheduleUseCase(subjectRepository, profileRepository)
    private val exportCalendarIcsUseCase = ExportCalendarIcsUseCase(subjectRepository)
    private val observeChangeFeedUseCase = ObserveChangeFeedUseCase(analyticsRepository)
    private val buildWidgetSnapshotUseCase = BuildWidgetSnapshotUseCase(
        observeDashboard = observeDashboardUseCase,
        observeCalendarSchedule = observeCalendarScheduleUseCase,
        analyticsRepository = analyticsRepository,
    )
    private val widgetJson = Json { encodeDefaults = true }
    private val generateAiPlanUseCase = GenerateAiStudyPlanUseCase(
        observeDashboard = observeDashboardUseCase,
        llmSettingsRepository = llmSettingsRepository,
        planRepository = planRepository,
        promptBudgetBuilder = promptBudgetBuilder,
        priorityEngine = priorityEngine,
    )
    private val compileSubjectBlueprintUseCase = CompileSubjectBlueprintUseCase(sourceRepository)
    private val parseInboxUseCase = ParseInboxWithAiUseCase(sourceRepository)
    private val applyInboxProposalsUseCase = ApplyInboxProposalsUseCase(sourceRepository)
    private val importScheduleUseCase = ImportSubjectsFromScheduleUseCase(sourceRepository, subjectRepository)
    private val attachLocalDocumentUseCase = AttachLocalDocumentUseCase(sourceRepository)
    private val exportBackupUseCase = ExportBackupUseCase(backupRepository)
    private val importBackupUseCase = ImportBackupUseCase(backupRepository)
    private val exportReportUseCase = ExportCalculationsReportUseCase(
        observeDashboard = observeDashboardUseCase,
        sourceRepository = sourceRepository,
        llmSettingsRepository = llmSettingsRepository,
        promptBudgetBuilder = promptBudgetBuilder,
    )

    fun onAppForegrounded() {
        isForeground = true
        UNUserNotificationCenter.currentNotificationCenter()
            .removeDeliveredNotificationsWithIdentifiers(listOf(AI_DONE_NOTIFICATION_ID))
    }

    fun onAppBackgrounded() {
        isForeground = false
    }

    fun observeDashboard(): Flow<DashboardState> = observeDashboardUseCase()
    fun observeAiJobState(): StateFlow<AiJobState> = aiJobManager.state
    fun observeProfile(): Flow<StudentProfile> = profileRepository.observeProfile()
    fun observeSubjects(): Flow<List<Subject>> = subjectRepository.observeSubjects(includeArchived = false)
    fun observeAllSources(): Flow<List<DataSource>> = sourceRepository.observeAllSources()
    fun observeSources(subjectId: String): Flow<List<DataSource>> = sourceRepository.observeSources(subjectId)
    fun observeChecklist(subjectId: String): Flow<List<StudyChecklistItem>> = subjectRepository.observeChecklist(subjectId)
    fun observeMetrics(subjectId: String): Flow<List<SubjectMetric>> = subjectRepository.observeMetrics(subjectId)
    fun observeGradeSummaries(subjectId: String): Flow<List<CanonicalGradeSummary>> = sourceRepository.observeGradeSummaries(subjectId)
    fun observeLlmConfig(): Flow<LlmProviderConfig> = llmSettingsRepository.observeConfig()
    fun observeTelegramStatus(): StateFlow<TelegramStatus> = telegramRepository.status
    fun observeTelegramConfig(): Flow<TelegramConfig> = telegramRepository.observeConfig()
    fun observeStudyInfoNotes(): Flow<List<StudyInfoNote>> = studyInfoRepository.observeAll()
    fun observeSubjectMemories(subjectId: String): Flow<List<SubjectMemoryEntry>> = subjectMemoryRepository.observeBySubject(subjectId)
    fun observeGeneralMemories(): Flow<List<SubjectMemoryEntry>> = subjectMemoryRepository.observeGeneral()
    fun observeChangeEvents(): Flow<List<ChangeEvent>> = observeChangeFeedUseCase.observeEvents(80)
    fun observeUnreadChangesCount(): Flow<Int> = observeChangeFeedUseCase.observeUnreadCount()
    fun observeGradeHistory(subjectId: String): Flow<List<GradeHistoryPoint>> = analyticsRepository.observeGradeHistory(subjectId)
    fun observeGroupRosters(subjectId: String): Flow<List<GroupRosterSnapshot>> = analyticsRepository.observeGroupRosters(subjectId)
    fun observeGroupOverview(): Flow<GroupSemesterOverview> = kotlinx.coroutines.flow.combine(
        subjectRepository.observeSubjects(includeArchived = false),
        sourceRepository.observeAllSources(),
        sourceRepository.observeAllGradeSummaries(),
        analyticsRepository.observeAllGroupRosters(),
        profileRepository.observeProfile(),
    ) { subjects, sources, grades, rosters, profile ->
        val subjectBySourceId = sources.associate { it.id to it.subjectId }
        val summariesBySubject = grades.mapNotNull { g ->
            val sid = subjectBySourceId[g.sourceId] ?: return@mapNotNull null
            sid to g
        }.groupBy({ it.first }, { it.second })
        GroupOverviewAggregator.aggregateMapped(
            subjects = subjects,
            summariesBySubjectId = summariesBySubject,
            rosters = rosters,
            userGroupCode = profile.groupCode,
        )
    }
    fun emptyGroupOverview(): GroupSemesterOverview = GroupSemesterOverview()
    fun observeCalendarSchedule(): Flow<List<WeekOverloadSummary>> = observeCalendarScheduleUseCase()
    fun observeDiagnosticLogs(): Flow<List<DiagnosticLogEntry>> = logger.observeLogs()

    fun emptyDashboardState(): DashboardState = DashboardState()
    fun defaultAiJobState(): AiJobState = AiJobState.Idle
    fun defaultLlmConfig(): LlmProviderConfig = LlmProviderConfig()
    fun defaultTelegramStatus(): TelegramStatus = TelegramStatus()
    fun defaultTelegramConfig(): TelegramConfig = TelegramConfig()

    fun currentAppVersion(): String = updateChecker.currentVersionName

    suspend fun checkForAppUpdate(): AppUpdateInfo? =
        when (val res = updateChecker.checkForUpdate()) {
            is AppResult.Success -> res.value
            is AppResult.Failure -> null
        }

    suspend fun saveProfile(profile: StudentProfile): IosActionResult = runAction("Профиль сохранён") {
        profileRepository.saveProfile(profile)
    }

    suspend fun completeOnboarding(
        fullName: String,
        groupCode: String,
        provider: ProviderType,
        apiKey: String,
        customBaseUrl: String,
        modelId: String,
    ): IosActionResult = runAction("Настройка завершена") {
        val currentProfile = profileRepository.observeProfile().first()
        profileRepository.saveProfile(
            currentProfile.copy(
                fullName = fullName.trim(),
                groupCode = groupCode.trim(),
                onboardingCompleted = true,
            ),
        )
        val cfg = llmSettingsRepository.observeConfig().first()
        val chosenProvider = if (provider == ProviderType.AICORE_LOCAL) ProviderType.DEEPSEEK else provider
        val updatedModels = cfg.selectedModelByProvider.toMutableMap()
        if (modelId.isNotBlank()) {
            updatedModels[chosenProvider] = modelId.trim()
        }
        llmSettingsRepository.saveConfig(
            cfg.copy(
                activeProvider = chosenProvider,
                customBaseUrl = customBaseUrl.trim().ifBlank { cfg.customBaseUrl },
                selectedModelByProvider = updatedModels,
            ),
        )
        if (apiKey.isNotBlank()) {
            llmSettingsRepository.saveApiKey(chosenProvider, apiKey.trim())
        }
    }

    suspend fun refreshAllAndGeneratePlan(): IosActionResult {
        val parts = mutableListOf<String>()
        val report = syncAllSourcesUseCase(subjectId = null, allowLlmNormalization = false)
        if (report.total > 0) {
            parts.add("Источники: ${report.succeeded}/${report.total}")
        }
        val tgStatus = telegramRepository.status.value
        val tgCfg = telegramRepository.observeConfig().first()
        if (tgStatus.step == TelegramAuthStep.READY && tgCfg.selectedFolderId != null) {
            when (val tgRes = telegramRepository.syncSelectedFolder(resetWatermarks = false)) {
                is AppResult.Success -> parts.add("Telegram: +${tgRes.value.autoAppliedCount}")
                is AppResult.Failure -> parts.add("Telegram: ${tgRes.error.message}")
            }
        }
        return when (val planRes = generateAiPlanUseCase(forceRegenerate = true)) {
            is AppResult.Success -> {
                parts.add("AI-план обновлён")
                IosActionResult(ok = true, message = parts.joinToString(" · "))
            }
            is AppResult.Failure -> {
                IosActionResult(
                    ok = false,
                    message = (parts + planRes.error.message).joinToString(" · "),
                )
            }
        }
    }

    suspend fun syncAllSources(): IosActionResult {
        val report = syncAllSourcesUseCase(subjectId = null, allowLlmNormalization = false)
        val ok = report.failedMessages.isEmpty()
        val msg = if (report.total == 0) {
            "Источники не подключены"
        } else if (ok) {
            "Обновлено источников: ${report.succeeded}/${report.total}"
        } else {
            "Обновлено ${report.succeeded}/${report.total}: ${report.failedMessages.first()}"
        }
        return IosActionResult(ok = ok, message = msg)
    }

    suspend fun syncSubjectSources(subjectId: String): IosActionResult {
        val report = syncAllSourcesUseCase(subjectId = subjectId, allowLlmNormalization = false)
        val ok = report.failedMessages.isEmpty()
        val msg = if (report.total == 0) {
            "У предмета нет источников"
        } else if (ok) {
            "Обновлено: ${report.succeeded}/${report.total}"
        } else {
            report.failedMessages.first()
        }
        return IosActionResult(ok = ok, message = msg)
    }

    suspend fun generateAiPlan(force: Boolean): IosActionResult =
        when (val res = generateAiPlanUseCase(forceRegenerate = force)) {
            is AppResult.Success -> IosActionResult(ok = true, message = "AI-план обновлён")
            is AppResult.Failure -> IosActionResult(ok = false, message = res.error.message)
        }

    suspend fun createOrUpdateSubject(
        id: String?,
        name: String,
        targetGrade: String,
        examEpochDay: Long?,
        weeklyClassHours: Float,
        submissionDays: List<Int>,
        gradingSystem: String,
        passThreshold: String,
        freeformNotes: String,
        filterByAcademicGroup: Boolean = true,
        customCohortMarker: String = "",
    ): IosActionResult = runAction("Предмет сохранён") {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Введите название предмета" }
        val existing = id?.let { subjectRepository.observeSubject(it).first() }
        val resolvedMarker = customCohortMarker.trim()
        val cohortChanged = existing != null && (
            existing.rules.filterByAcademicGroup != filterByAcademicGroup ||
                existing.rules.customCohortMarker.trim() != resolvedMarker
            )
        val palette = listOf(0xFF4F46E5L, 0xFF0284C7L, 0xFF059669L, 0xFFD97706L, 0xFFDC2626L, 0xFF7C3AEDL)
        val baseRules = existing?.rules ?: AcademicRules()
        val subject = (existing ?: Subject(
            id = Uuid.random().toString(),
            name = trimmed,
            colorHex = palette[(trimmed.hashCode().and(0x7FFFFFFF)) % palette.size],
        )).copy(
            name = trimmed,
            targetGrade = targetGrade.trim().ifBlank { "5" },
            examEpochDay = examEpochDay,
            weeklyClassHours = weeklyClassHours,
            submissionDaysOfWeek = submissionDays,
            rules = baseRules.copy(
                gradingSystem = gradingSystem.trim(),
                passThreshold = passThreshold.trim(),
                freeformNotes = freeformNotes.trim(),
                filterByAcademicGroup = filterByAcademicGroup,
                customCohortMarker = resolvedMarker,
            ),
        )
        subjectRepository.upsertSubject(subject)
        if (cohortChanged) {
            val report = syncAllSourcesUseCase(subjectId = subject.id, allowLlmNormalization = false)
            if (report.failedMessages.isNotEmpty()) {
                error("Предмет сохранён, но не удалось обновить таблицы (${report.failedMessages.size}/${report.total})")
            }
        }
    }

    suspend fun deleteSubject(subjectId: String): IosActionResult = runAction("Предмет удалён") {
        subjectRepository.deleteSubject(subjectId)
    }

    suspend fun setSubjectManualTemperature(subjectId: String, temp: CourseTemperature?): IosActionResult =
        runAction("Статус обновлён") {
            val existing = subjectRepository.observeSubject(subjectId).first() ?: error("Предмет не найден")
            subjectRepository.upsertSubject(
                existing.copy(rules = existing.rules.copy(manualTemperature = temp)),
            )
        }

    suspend fun resolveSubjectFact(subjectId: String, factId: String): IosActionResult =
        runAction("Факт закрыт") {
            val existing = subjectRepository.observeSubject(subjectId).first() ?: error("Предмет не найден")
            val updated = existing.rules.activeFacts.map { f ->
                if (f.id == factId) f.copy(resolved = true) else f
            }
            subjectRepository.upsertSubject(
                existing.copy(rules = existing.rules.copy(activeFacts = updated)),
            )
        }

    suspend fun addChecklistItem(
        subjectId: String,
        title: String,
        kind: TaskKind,
        dueEpochDay: Long?,
    ): IosActionResult = runAction("Задача добавлена") {
        val clean = title.trim()
        require(clean.isNotEmpty()) { "Введите название задачи" }
        subjectRepository.upsertChecklistItems(
            listOf(
                StudyChecklistItem(
                    id = Uuid.random().toString(),
                    subjectId = subjectId,
                    title = clean,
                    kind = kind,
                    dueEpochDay = dueEpochDay,
                    status = TaskStatus.TODO,
                ),
            ),
        )
    }

    suspend fun toggleChecklistDone(itemId: String): IosActionResult = runAction("Обновлено") {
        val all = subjectRepository.observeAllChecklist().first()
        val item = all.firstOrNull { it.id == itemId } ?: return@runAction
        val next = if (item.status == TaskStatus.DONE) TaskStatus.TODO else TaskStatus.DONE
        subjectRepository.toggleChecklistStatus(itemId, next)
    }

    suspend fun deleteChecklistItem(itemId: String): IosActionResult = runAction("Задача удалена") {
        subjectRepository.deleteChecklistItem(itemId)
    }

    suspend fun dismissSheetTask(subjectId: String, taskTitle: String): IosActionResult =
        runAction("Пункт скрыт") {
            val clean = taskTitle.trim()
            if (clean.isEmpty()) return@runAction
            val subj = subjectRepository.observeSubject(subjectId).first() ?: error("Предмет не найден")
            val existing = subj.rules.dismissedSheetTaskTitles
            if (existing.none { it.equals(clean, ignoreCase = true) }) {
                subjectRepository.upsertSubject(
                    subj.copy(rules = subj.rules.copy(dismissedSheetTaskTitles = existing + clean)),
                )
            }
        }

    suspend fun clearGradeSummary(sourceId: String): IosActionResult = runAction("Данные таблицы очищены") {
        sourceRepository.clearGradeSummary(sourceId)
    }

    suspend fun clearGradeAiNote(sourceId: String): IosActionResult = runAction("Комментарий ИИ убран") {
        sourceRepository.clearGradeAiNote(sourceId)
    }

    suspend fun clearMaterialSummary(sourceId: String): IosActionResult = runAction("Сводка очищена") {
        sourceRepository.clearMaterialSummary(sourceId)
    }

    suspend fun clearCourseGradingSummary(subjectId: String): IosActionResult = runAction("Описание очищено") {
        val subj = subjectRepository.observeSubject(subjectId).first() ?: error("Предмет не найден")
        subjectRepository.upsertSubject(
            subj.copy(
                rules = subj.rules.copy(
                    gradingSystem = "",
                    blueprint = subj.rules.blueprint?.copy(gradingSummary = ""),
                ),
            ),
        )
    }

    suspend fun resetCourseBlueprint(subjectId: String): IosActionResult = runAction("ИИ-настройка курса сброшена") {
        val subj = subjectRepository.observeSubject(subjectId).first() ?: error("Предмет не найден")
        subjectRepository.upsertSubject(
            subj.copy(
                rules = subj.rules.copy(
                    blueprint = null,
                    gradingSystem = "",
                    checkingFormat = "",
                    passThreshold = "",
                ),
            ),
        )
    }

    suspend fun deleteMemories(memoryIds: List<String>): IosActionResult = runAction("Удалено: ${memoryIds.size}") {
        subjectMemoryRepository.deleteMany(memoryIds)
    }

    suspend fun deleteAllMemories(subjectId: String?): IosActionResult = runAction("Заметки очищены") {
        subjectMemoryRepository.deleteAllForSubject(subjectId)
    }

    suspend fun addWebOrSheetSource(
        subjectId: String,
        title: String,
        type: SourceType,
        url: String,
    ): IosActionResult {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return IosActionResult(false, "Укажите ссылку")
        val src = DataSource(
            id = Uuid.random().toString(),
            subjectId = subjectId,
            title = title.trim().ifBlank { type.labelRu },
            type = type,
            location = cleanUrl,
        )
        sourceRepository.upsertSource(src)
        return when (val sync = sourceRepository.syncSource(src.id, allowLlmNormalization = false)) {
            is AppResult.Success -> IosActionResult(true, "Источник добавлен и синхронизирован")
            is AppResult.Failure -> IosActionResult(false, "Добавлен, но ошибка синхронизации: ${sync.error.message}")
        }
    }

    suspend fun attachLocalDocument(
        subjectId: String,
        fileUri: String,
        displayName: String,
    ): IosActionResult =
        when (val res = attachLocalDocumentUseCase(subjectId, fileUri, displayName)) {
            is AppResult.Success -> IosActionResult(true, "Файл «${res.value.title}» подключён")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun deleteSource(sourceId: String): IosActionResult = runAction("Источник удалён") {
        sourceRepository.deleteSource(sourceId)
    }

    suspend fun compileSubjectBlueprint(subjectId: String, userInstruction: String): IosActionResult =
        when (val res = compileSubjectBlueprintUseCase(subjectId, userInstruction)) {
            is AppResult.Success -> IosActionResult(true, "Паспорт курса обновлён")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun importSubjectsFromSchedule(scheduleUrlOrHtml: String, groupCode: String): IosActionResult =
        when (val res = importScheduleUseCase(scheduleUrlOrHtml.trim(), groupCode.trim())) {
            is AppResult.Success -> IosActionResult(true, "Импортировано предметов: ${res.value.size}")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun parseInbox(
        rawText: String,
        attachments: List<InboxAttachment>,
    ): IosInboxParseOutcome =
        when (val res = parseInboxUseCase(rawText = rawText, attachments = attachments)) {
            is AppResult.Success -> IosInboxParseOutcome(ok = true, result = res.value)
            is AppResult.Failure -> IosInboxParseOutcome(ok = false, errorMessage = res.error.message)
        }

    suspend fun applyInboxProposals(proposals: List<InboxProposal>): IosActionResult =
        when (val res = applyInboxProposalsUseCase(proposals)) {
            is AppResult.Success -> IosActionResult(true, "Применено изменений: ${res.value}")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun saveLlmSettings(
        provider: ProviderType,
        apiKey: String,
        customBaseUrl: String,
        selectedModel: String,
    ): IosActionResult = runAction("Настройки ИИ сохранены") {
        val current = llmSettingsRepository.observeConfig().first()
        val chosen = if (provider == ProviderType.AICORE_LOCAL) ProviderType.DEEPSEEK else provider
        val models = current.selectedModelByProvider.toMutableMap()
        if (selectedModel.isNotBlank()) {
            models[chosen] = selectedModel.trim()
        }
        llmSettingsRepository.saveConfig(
            current.copy(
                activeProvider = chosen,
                customBaseUrl = customBaseUrl.trim(),
                selectedModelByProvider = models,
            ),
        )
        if (apiKey.isNotBlank()) {
            llmSettingsRepository.saveApiKey(chosen, apiKey.trim())
        }
    }

    suspend fun hasApiKey(provider: ProviderType): Boolean =
        llmSettingsRepository.hasApiKey(provider)

    suspend fun getMaskedApiKey(provider: ProviderType): String =
        llmSettingsRepository.getMaskedApiKey(provider)

    suspend fun testLlmConnection(provider: ProviderType): IosActionResult =
        when (val res = llmSettingsRepository.fetchAvailableModels(provider)) {
            is AppResult.Success -> IosActionResult(true, "Подключение успешно (${res.value.size} моделей)")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun fetchProviderModels(provider: ProviderType): List<String> =
        when (val res = llmSettingsRepository.fetchAvailableModels(provider)) {
            is AppResult.Success -> res.value
            is AppResult.Failure -> provider.defaultModels
        }

    suspend fun telegramStart(apiId: Int, apiHash: String): IosActionResult =
        when (val res = telegramRepository.saveCredentialsAndStart(apiId, apiHash)) {
            is AppResult.Success -> IosActionResult(true, "Клиент Telegram запущен")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun telegramConnectIfConfigured() {
        telegramRepository.connectIfConfigured()
    }

    suspend fun telegramSubmitPhone(phone: String): IosActionResult =
        when (val res = telegramRepository.submitPhone(phone)) {
            is AppResult.Success -> IosActionResult(true, "Код запрошен")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun telegramRequestQr(): IosActionResult =
        when (val res = telegramRepository.requestQrLogin()) {
            is AppResult.Success -> IosActionResult(true, "QR-вход запрошен")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun telegramSubmitCode(code: String): IosActionResult =
        when (val res = telegramRepository.submitCode(code)) {
            is AppResult.Success -> IosActionResult(true, "Код отправлен")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun telegramSubmitPassword(password: String): IosActionResult =
        when (val res = telegramRepository.submitPassword(password)) {
            is AppResult.Success -> IosActionResult(true, "Пароль 2FA отправлен")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun telegramLoadFolders(): List<TelegramFolderItem> =
        when (val res = telegramRepository.refreshFolders()) {
            is AppResult.Success -> res.value
            is AppResult.Failure -> emptyList()
        }

    suspend fun telegramSelectFolder(folderId: Int, folderTitle: String): IosActionResult =
        runAction("Выбрана папка «$folderTitle»") {
            telegramRepository.selectFolder(folderId, folderTitle)
        }

    suspend fun telegramSyncFolder(): IosActionResult =
        when (val res = telegramRepository.syncSelectedFolder(resetWatermarks = false)) {
            is AppResult.Success -> IosActionResult(
                true,
                "Проверено чатов: ${res.value.chatsScanned}, применено: ${res.value.autoAppliedCount}",
            )
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun telegramDisconnect(): IosActionResult =
        when (val res = telegramRepository.logoutAndDisconnect()) {
            is AppResult.Success -> IosActionResult(true, "Telegram отключён")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun deleteStudyInfoNote(noteId: String): IosActionResult = runAction("Заметка удалена") {
        studyInfoRepository.delete(noteId)
    }

    suspend fun resolveMemory(memoryId: String): IosActionResult = runAction("Заметка закрыта") {
        subjectMemoryRepository.updateStatus(memoryId, MemoryStatus.RESOLVED)
    }

    suspend fun deleteMemory(memoryId: String): IosActionResult = runAction("Заметка удалена") {
        subjectMemoryRepository.delete(memoryId)
    }

    suspend fun toggleMemoryPinned(memoryId: String, pinned: Boolean): IosActionResult = runAction("Обновлено") {
        subjectMemoryRepository.togglePinned(memoryId, pinned)
    }

    suspend fun markAllChangesRead(): IosActionResult = runAction("Прочитано") {
        observeChangeFeedUseCase.markAllRead()
    }

    suspend fun clearChangeEvents(): IosActionResult = runAction("Лента очищена") {
        observeChangeFeedUseCase.clear()
    }

    suspend fun setCourseLifecycleStatus(
        subjectId: String,
        status: CourseLifecycleStatus,
        finalResultLabel: String = "",
    ): IosActionResult = runAction(
        when (status) {
            CourseLifecycleStatus.COMPLETED -> "Курс завершён"
            CourseLifecycleStatus.RELAXED -> "Спокойный режим"
            CourseLifecycleStatus.ACTIVE -> "Курс снова активен"
        },
    ) {
        val existing = subjectRepository.observeSubject(subjectId).first() ?: error("Предмет не найден")
        val updated = existing.copy(
            rules = existing.rules.copy(
                lifecycleStatus = status,
                finalResultLabel = finalResultLabel.ifBlank { existing.rules.finalResultLabel },
                manualTemperature = if (status == CourseLifecycleStatus.COMPLETED) null else existing.rules.manualTemperature,
            ),
        )
        subjectRepository.upsertSubject(updated)
    }

    suspend fun exportCalendarIcs(): IosActionResult =
        when (val res = exportCalendarIcsUseCase()) {
            is AppResult.Success -> IosActionResult(true, "Календарь экспортирован", payload = res.value)
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun buildWidgetSnapshotJson(): String = runCatching {
        widgetJson.encodeToString(buildWidgetSnapshotUseCase())
    }.getOrDefault("")

    suspend fun exportBackupJson(): IosActionResult =
        when (val res = exportBackupUseCase.exportJson()) {
            is AppResult.Success -> IosActionResult(true, "Бэкап готов", payload = res.value)
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun importBackupJson(json: String): IosActionResult =
        when (val res = importBackupUseCase(json)) {
            is AppResult.Success -> IosActionResult(true, "Восстановлено предметов: ${res.value}")
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun exportCalculationsReport(anonymize: Boolean): IosActionResult =
        when (val res = exportReportUseCase(anonymizePersonalInfo = anonymize)) {
            is AppResult.Success -> IosActionResult(true, "Отчёт сформирован", payload = res.value)
            is AppResult.Failure -> IosActionResult(false, res.error.message)
        }

    suspend fun clearDiagnosticLogs() {
        logger.clear()
    }

    fun cancelActiveAiJob() = aiJobManager.cancelActive()
    fun dismissAiJobBanner() = aiJobManager.dismiss()

    private fun beginIosBackgroundTask() {
        dispatch_async(dispatch_get_main_queue()) {
            if (bgTaskId != UIBackgroundTaskInvalid) return@dispatch_async
            bgTaskId = UIApplication.sharedApplication.beginBackgroundTaskWithName("OmniTermAI") {
                // Apple requires endBackgroundTask to run synchronously inside the expiration handler.
                val id = bgTaskId
                if (id != UIBackgroundTaskInvalid) {
                    bgTaskId = UIBackgroundTaskInvalid
                    UIApplication.sharedApplication.endBackgroundTask(id)
                }
            }
        }
    }

    private fun endIosBackgroundTask() {
        dispatch_async(dispatch_get_main_queue()) {
            val id = bgTaskId
            if (id != UIBackgroundTaskInvalid) {
                bgTaskId = UIBackgroundTaskInvalid
                UIApplication.sharedApplication.endBackgroundTask(id)
            }
        }
    }

    private fun postLocalCompletionNotification(title: String, body: String) {
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            setSound(UNNotificationSound.defaultSound)
        }
        val request = UNNotificationRequest.requestWithIdentifier(
            identifier = AI_DONE_NOTIFICATION_ID,
            content = content,
            trigger = null,
        )
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(request) { _ -> }
    }

    private suspend inline fun runAction(successMessage: String, block: () -> Unit): IosActionResult =
        try {
            block()
            IosActionResult(ok = true, message = successMessage)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            IosActionResult(ok = false, message = t.message ?: "Ошибка операции")
        }

    companion object {
        private const val AI_DONE_NOTIFICATION_ID = "omniterm_ai_done"
    }
}
