package io.github.deedtm.omniterm.presentation.subjects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.engine.DefaultBlueprintSynthesizer
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseImportance
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.CourseWidgetConfig
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.MetricPaceForecast
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SheetColumnOption
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.AnalyticsRepository
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectMemoryRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.github.deedtm.omniterm.domain.usecase.AttachLocalDocumentUseCase
import io.github.deedtm.omniterm.domain.usecase.CompileSubjectBlueprintUseCase
import io.github.deedtm.omniterm.domain.usecase.InferSheetSchemaWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.NormalizeMaterialWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.SyncSourceUseCase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

data class SubjectDetailUiState(
    val subject: Subject? = null,
    val sources: List<DataSource> = emptyList(),
    val grades: List<CanonicalGradeSummary> = emptyList(),
    val materials: List<CanonicalMaterialIndex> = emptyList(),
    val checklist: List<StudyChecklistItem> = emptyList(),
    val metrics: List<SubjectMetric> = emptyList(),
    val memories: List<SubjectMemoryEntry> = emptyList(),
    val gradeHistoryBySourceId: Map<String, List<GradeHistoryPoint>> = emptyMap(),
    val groupRostersBySourceId: Map<String, GroupRosterSnapshot> = emptyMap(),
    val metricForecasts: Map<String, MetricPaceForecast> = emptyMap(),
    val availableColumnsBySourceId: Map<String, List<String>> = emptyMap(),
    val availableColumnOptionsBySourceId: Map<String, List<SheetColumnOption>> = emptyMap(),
    val pinnedSummaryBySourceId: Map<String, String> = emptyMap(),
    val effectiveBlueprint: CourseBlueprint = CourseBlueprint(),
    val isBlueprintAiCompiled: Boolean = false,
    val llmConfig: LlmProviderConfig = LlmProviderConfig(),
    val anonymizeCloudPrompts: Boolean = true,
    val termEndEpochDay: Long? = null,
    val linkedTelegramStreams: List<TelegramChatStream> = emptyList(),
    val allTelegramStreams: List<TelegramChatStream> = emptyList(),
    val telegramBindings: Map<String, String> = emptyMap(),
    val isBusy: Boolean = false,
    val isAiBusy: Boolean = false,
)

class SubjectDetailViewModel(
    private val subjectId: String,
    private val subjectRepository: SubjectRepository,
    private val sourceRepository: SourceRepository,
    private val subjectMemoryRepository: SubjectMemoryRepository,
    analyticsRepository: AnalyticsRepository,
    profileRepository: ProfileRepository,
    private val priorityEngine: DeterministicPriorityEngine,
    private val syncSource: SyncSourceUseCase,
    private val inferSheetSchemaWithAi: InferSheetSchemaWithAiUseCase,
    private val normalizeMaterialWithAi: NormalizeMaterialWithAiUseCase,
    private val compileSubjectBlueprint: CompileSubjectBlueprintUseCase,
    private val attachLocalDocument: AttachLocalDocumentUseCase,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val telegramRepository: TelegramRepository,
    private val aiJobTracker: AiJobTracker,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val activeOps = MutableStateFlow(0)
    private val isBusy = activeOps.map { it > 0 }
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private suspend inline fun <T> withBusy(block: () -> T): T {
        activeOps.update { it + 1 }
        return try {
            block()
        } finally {
            activeOps.update { (it - 1).coerceAtLeast(0) }
        }
    }

    private val primaryFlow = combine(
        subjectRepository.observeSubject(subjectId),
        sourceRepository.observeSources(subjectId),
        sourceRepository.observeGradeSummaries(subjectId),
        sourceRepository.observeMaterialIndices(subjectId),
    ) { subject, sources, grades, materials ->
        PrimaryPart(subject, sources, grades, materials)
    }

    private val secondaryFlow = combine(
        subjectRepository.observeChecklist(subjectId),
        subjectRepository.observeMetrics(subjectId),
        subjectRepository.observeAllMetricHistory(),
        profileRepository.observeProfile(),
        isBusy,
    ) { tasks, metrics, allHistory, profile, busy ->
        SecondaryPart(tasks, metrics, allHistory, profile, busy)
    }

    private val telegramFlow = combine(
        telegramRepository.status,
        telegramRepository.observeConfig(),
    ) { st, cfg ->
        val streams = st.streams.ifEmpty { cfg.cachedStreams }
        streams to cfg.chatSubjectBindings
    }

    private val insightsFlow = combine(
        subjectMemoryRepository.observeBySubject(subjectId),
        analyticsRepository.observeGradeHistory(subjectId),
        analyticsRepository.observeGroupRosters(subjectId),
    ) { mems, history, rosters ->
        Triple(
            mems.filter { it.status == MemoryStatus.ACTIVE },
            history.groupBy { it.sourceId },
            rosters.associateBy { it.sourceId },
        )
    }

    val uiState: StateFlow<SubjectDetailUiState> = combine(
        primaryFlow,
        secondaryFlow,
        insightsFlow,
        combine(aiJobTracker.state, llmSettingsRepository.observeConfig()) { job, llm -> job to llm },
        telegramFlow,
    ) { p, s, (memories, historyBySrc, rostersBySrc), (aiJob, llmCfg), (tgStreams, tgBindings) ->
        val todayEpochDay = LocalDate.now().toEpochDay()
        val metricIds = s.metrics.map { it.id }.toSet()
        val subjHistory = s.allHistory.filter { it.metricId in metricIds }
        val subj = p.subject
        val forecasts = if (subj != null && s.metrics.isNotEmpty()) {
            val examDays = subj.examEpochDay?.let { (it - todayEpochDay).toInt() }
            val termDays = s.profile.termEndEpochDay?.let { (it - todayEpochDay).toInt() }
            priorityEngine.computeMetricForecasts(
                state = CanonicalSubjectState(
                    subjectId = subj.id,
                    subjectName = subj.name,
                    targetGrade = subj.targetGrade,
                    examDaysRemaining = examDays,
                    termDaysRemaining = termDays,
                    metrics = s.metrics,
                    metricHistory = subjHistory,
                    rules = subj.rules,
                ),
                todayEpochDay = todayEpochDay,
            )
        } else {
            emptyMap()
        }

        val cleanTasks = s.tasks.filter { item ->
            item.dueEpochDay != null || item.sourceId == null
        }.sortedWith(
            compareBy<StudyChecklistItem> { it.status == TaskStatus.DONE }
                .thenBy { it.dueEpochDay ?: Long.MAX_VALUE }
                .thenBy { it.sortOrder },
        )

        val blueprint = DefaultBlueprintSynthesizer.resolve(
            subject = subj,
            grades = p.grades,
            metrics = s.metrics,
            checklist = cleanTasks,
        )

        val linkedStreams = tgStreams.filter { tgBindings[it.streamKey] == subjectId }

        SubjectDetailUiState(
            subject = subj,
            sources = p.sources,
            grades = p.grades,
            materials = p.materials,
            checklist = cleanTasks,
            metrics = s.metrics,
            memories = memories,
            gradeHistoryBySourceId = historyBySrc,
            groupRostersBySourceId = rostersBySrc,
            metricForecasts = forecasts,
            availableColumnsBySourceId = p.grades.associate { it.sourceId to it.availableColumnHeaders },
            availableColumnOptionsBySourceId = p.grades.associate { it.sourceId to it.availableColumnOptions },
            pinnedSummaryBySourceId = p.grades.associate { it.sourceId to it.pinnedCellsSummary },
            effectiveBlueprint = blueprint,
            isBlueprintAiCompiled = subj?.rules?.blueprint?.let { it.generatedBy != "HEURISTIC" && it.version >= 2 } == true,
            llmConfig = llmCfg,
            anonymizeCloudPrompts = s.profile.anonymizeCloudPrompts,
            termEndEpochDay = s.profile.termEndEpochDay,
            linkedTelegramStreams = linkedStreams,
            allTelegramStreams = tgStreams,
            telegramBindings = tgBindings,
            isBusy = s.busy,
            isAiBusy = aiJob is AiJobState.Running,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SubjectDetailUiState(),
    )

    fun toggleTelegramStreamBinding(streamKey: String) {
        val current = uiState.value.telegramBindings[streamKey]
        val next = if (current == subjectId) null else subjectId
        viewModelScope.launch {
            telegramRepository.setStreamBinding(streamKey, next)
            _events.emit(if (next != null) "Чат привязан к курсу" else "Привязка снята")
        }
    }

    fun renameAndEditSubject(
        name: String,
        targetGrade: String,
        assessmentFormat: AssessmentFormat,
        examEpochDay: Long?,
        submissionDays: List<Int>,
        iconKey: String? = uiState.value.subject?.rules?.iconKey,
        filterByAcademicGroup: Boolean = uiState.value.subject?.rules?.filterByAcademicGroup ?: true,
        customCohortMarker: String = uiState.value.subject?.rules?.customCohortMarker.orEmpty(),
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            val resolvedMarker = customCohortMarker.trim()
            val cohortChanged = subj.rules.filterByAcademicGroup != filterByAcademicGroup ||
                subj.rules.customCohortMarker.trim() != resolvedMarker
            val resolvedTarget = if (assessmentFormat == AssessmentFormat.PASS_FAIL) {
                "Зачёт"
            } else {
                targetGrade.trim().ifBlank { "A" }
            }
            subjectRepository.upsertSubject(
                subj.copy(
                    name = name.trim(),
                    targetGrade = resolvedTarget,
                    examEpochDay = examEpochDay,
                    submissionDaysOfWeek = submissionDays,
                    rules = subj.rules.copy(
                        assessmentFormat = assessmentFormat,
                        iconKey = iconKey,
                        filterByAcademicGroup = filterByAcademicGroup,
                        customCohortMarker = resolvedMarker,
                        blueprint = subj.rules.blueprint?.copy(assessmentFormat = assessmentFormat),
                    ),
                ),
            )
            if (cohortChanged) {
                val sheetSources = uiState.value.sources.filter {
                    it.type == SourceType.GOOGLE_SHEET_GRADES || it.type == SourceType.GOOGLE_SHEET_SYLLABUS
                }
                if (sheetSources.isNotEmpty()) {
                    sheetSources.forEach { src ->
                        syncSource(src.id, allowLlmNormalization = false)
                    }
                    _events.tryEmit("Предмет и выборка в таблицах обновлены")
                } else {
                    _events.tryEmit("Предмет обновлён")
                }
            } else {
                _events.tryEmit("Предмет обновлён")
            }
        }
    }

    fun compileBlueprintWithAi(
        userInstruction: String,
        overrideProvider: ProviderType?,
        overrideModelId: String?,
    ) {
        viewModelScope.launch {
            val msg = when (
                val res = compileSubjectBlueprint(
                    subjectId = subjectId,
                    userInstruction = userInstruction,
                    overrideProvider = overrideProvider,
                    overrideModelId = overrideModelId,
                )
            ) {
                is AppResult.Success -> "Курс настроен: ${res.value.assessmentFormat.labelRu}"
                is AppResult.Failure -> res.error.message
            }
            _events.emit(msg)
        }
    }

    fun saveCustomWidgets(widgets: List<CourseWidgetConfig>) {
        val subj = uiState.value.subject ?: return
        val currentBp = uiState.value.effectiveBlueprint
        val updatedBp = currentBp.copy(
            version = 2,
            widgets = widgets,
        )
        viewModelScope.launch {
            subjectRepository.upsertSubject(
                subj.copy(rules = subj.rules.copy(blueprint = updatedBp)),
            )
            _events.emit("Виджеты обновлены")
        }
    }

    fun setManualTemperature(temperature: CourseTemperature?) {
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            subjectRepository.upsertSubject(
                subj.copy(rules = subj.rules.copy(manualTemperature = temperature)),
            )
            val label = temperature?.labelRu ?: "Авто (ИИ)"
            _events.tryEmit("Статус курса: $label")
        }
    }

    fun setLifecycleStatus(status: CourseLifecycleStatus) {
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            subjectRepository.upsertSubject(
                subj.copy(rules = subj.rules.copy(lifecycleStatus = status)),
            )
            _events.tryEmit("Статус курса: ${status.labelRu}")
        }
    }

    fun resolveMemory(memoryId: String) {
        viewModelScope.launch {
            subjectMemoryRepository.updateStatus(memoryId, MemoryStatus.RESOLVED, null)
            _events.emit("Заметка закрыта")
        }
    }

    fun toggleMemoryPinned(entry: SubjectMemoryEntry) {
        viewModelScope.launch {
            subjectMemoryRepository.togglePinned(entry.id, !entry.pinned)
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            subjectMemoryRepository.delete(memoryId)
        }
    }

    fun deleteMemories(memoryIds: List<String>) {
        if (memoryIds.isEmpty()) return
        viewModelScope.launch {
            subjectMemoryRepository.deleteMany(memoryIds)
            _events.tryEmit("Удалено заметок: ${memoryIds.size}")
        }
    }

    fun deleteAllMemories() {
        viewModelScope.launch {
            subjectMemoryRepository.deleteAllForSubject(subjectId)
            _events.tryEmit("Заметки курса очищены")
        }
    }

    fun dismissSheetTask(taskTitle: String) {
        val clean = taskTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            val existing = subj.rules.dismissedSheetTaskTitles
            if (existing.none { it.equals(clean, ignoreCase = true) }) {
                subjectRepository.upsertSubject(
                    subj.copy(rules = subj.rules.copy(dismissedSheetTaskTitles = existing + clean)),
                )
            }
            _events.tryEmit("Пункт скрыт")
        }
    }

    fun restoreAllDismissedSheetTasks() {
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            if (subj.rules.dismissedSheetTaskTitles.isNotEmpty()) {
                subjectRepository.upsertSubject(
                    subj.copy(rules = subj.rules.copy(dismissedSheetTaskTitles = emptyList())),
                )
                _events.tryEmit("Скрытые пункты возвращены")
            }
        }
    }

    fun clearGradeSummary(sourceId: String) {
        viewModelScope.launch {
            sourceRepository.clearGradeSummary(sourceId)
            _events.tryEmit("Данные таблицы очищены")
        }
    }

    fun clearGradeAiNote(sourceId: String) {
        viewModelScope.launch {
            sourceRepository.clearGradeAiNote(sourceId)
            _events.tryEmit("Комментарий ИИ убран")
        }
    }

    fun clearCourseGradingSummary() {
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            subjectRepository.upsertSubject(
                subj.copy(
                    rules = subj.rules.copy(
                        gradingSystem = "",
                        blueprint = subj.rules.blueprint?.copy(gradingSummary = ""),
                    ),
                ),
            )
            _events.tryEmit("Описание системы оценивания очищено")
        }
    }

    fun resetCourseBlueprint() {
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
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
            _events.tryEmit("ИИ-настройка курса сброшена")
        }
    }

    fun clearMaterialSummary(sourceId: String) {
        viewModelScope.launch {
            sourceRepository.clearMaterialSummary(sourceId)
            _events.tryEmit("Сводка очищена")
        }
    }

    fun saveRules(
        importance: CourseImportance,
        assessmentFormat: AssessmentFormat,
        freeformNotes: String,
        silent: Boolean = false,
    ) {
        viewModelScope.launch {
            val subj = subjectRepository.observeSubject(subjectId).first() ?: return@launch
            val resolvedTarget = if (assessmentFormat == AssessmentFormat.PASS_FAIL) {
                "Зачёт"
            } else if (subj.targetGrade.contains("зач", ignoreCase = true)) {
                "A"
            } else {
                subj.targetGrade
            }
            subjectRepository.upsertSubject(
                subj.copy(
                    targetGrade = resolvedTarget,
                    rules = subj.rules.copy(
                        importance = importance,
                        assessmentFormat = assessmentFormat,
                        freeformNotes = freeformNotes.trim(),
                        blueprint = subj.rules.blueprint?.copy(assessmentFormat = assessmentFormat),
                    ),
                ),
            )
            if (!silent) _events.tryEmit("Правила сохранены")
        }
    }

    fun saveMetric(
        existingId: String?,
        title: String,
        currentNumeric: Double?,
        manualAdjustment: Double,
        targetNumeric: Double?,
        unit: String,
        isHardBarrier: Boolean,
        maxWeeklyRate: Double?,
        linkedSourceId: String?,
        linkedColumnHeader: String?,
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val prev = existingId?.let { id -> uiState.value.metrics.firstOrNull { it.id == id } }
            val metric = SubjectMetric(
                id = prev?.id ?: UUID.randomUUID().toString(),
                subjectId = subjectId,
                title = title.trim(),
                currentNumeric = currentNumeric,
                manualAdjustment = manualAdjustment,
                targetNumeric = targetNumeric,
                maxNumeric = prev?.maxNumeric,
                currentText = prev?.currentText.orEmpty(),
                unit = unit.trim().ifBlank { "б." },
                isHardBarrier = isHardBarrier,
                deadlineEpochDay = prev?.deadlineEpochDay,
                maxWeeklyRate = maxWeeklyRate,
                linkedSourceId = linkedSourceId,
                linkedColumnHeader = linkedColumnHeader,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            subjectRepository.upsertMetric(metric)
            _events.emit("Метрика сохранена")
        }
    }

    fun adjustMetricManual(metric: SubjectMetric, delta: Double) {
        viewModelScope.launch {
            val latest = subjectRepository.observeMetrics(subjectId).first()
                .firstOrNull { it.id == metric.id } ?: metric
            subjectRepository.upsertMetric(
                latest.copy(
                    manualAdjustment = latest.manualAdjustment + delta,
                    updatedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun deleteMetric(metricId: String) {
        viewModelScope.launch { subjectRepository.deleteMetric(metricId) }
    }

    fun addRemoteSource(title: String, url: String, type: SourceType) {
        if (url.isBlank()) return
        viewModelScope.launch {
            val src = DataSource(
                id = UUID.randomUUID().toString(),
                subjectId = subjectId,
                title = title.ifBlank { type.labelRu },
                type = type,
                location = url.trim(),
            )
            sourceRepository.upsertSource(src)
            syncOneSource(src.id)
        }
    }

    fun addPastedNote(title: String, rawText: String) {
        if (rawText.isBlank()) return
        viewModelScope.launch {
            val src = DataSource(
                id = UUID.randomUUID().toString(),
                subjectId = subjectId,
                title = title.ifBlank { "Заметка курса" },
                type = SourceType.PASTED_NOTE,
                location = rawText.trim(),
            )
            sourceRepository.upsertSource(src)
            syncOneSource(src.id)
        }
    }

    fun attachLocalFile(uriString: String, displayName: String) {
        viewModelScope.launch {
            val res = withBusy { attachLocalDocument(subjectId, uriString, displayName) }
            when (res) {
                is AppResult.Success -> _events.tryEmit("Файл добавлен: ${res.value.title}")
                is AppResult.Failure -> _events.tryEmit(res.error.message)
            }
        }
    }

    fun syncOneSource(sourceId: String) {
        viewModelScope.launch {
            val res = withBusy { syncSource(sourceId, allowLlmNormalization = false) }
            when (res) {
                is AppResult.Success -> _events.tryEmit("Обновлено: ${res.value.title}")
                is AppResult.Failure -> _events.tryEmit(res.error.message)
            }
        }
    }

    fun selectTabAndSync(source: DataSource, tabName: String) {
        viewModelScope.launch {
            sourceRepository.upsertSource(source.copy(selectedTab = tabName))
            syncOneSource(source.id)
        }
    }

    fun runAiSchemaInference(
        sourceId: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ) {
        val active = aiJobTracker.state.value as? AiJobState.Running
        if (active != null) {
            _events.tryEmit("ИИ сейчас занят: ${active.label}")
            return
        }
        viewModelScope.launch {
            val res = withBusy {
                inferSheetSchemaWithAi(
                    sourceId = sourceId,
                    overrideProvider = overrideProvider,
                    overrideModelId = overrideModelId,
                )
            }
            when (res) {
                is AppResult.Success -> _events.tryEmit("Колонки распознаны")
                is AppResult.Failure -> _events.tryEmit(res.error.message)
            }
        }
    }

    fun saveManualSchemaMapping(sourceId: String, mapping: SheetSchemaMapping) {
        viewModelScope.launch {
            val res = withBusy { sourceRepository.applyManualSheetMapping(sourceId, mapping) }
            when (res) {
                is AppResult.Success -> _events.tryEmit("Настройки колонок применены")
                is AppResult.Failure -> _events.tryEmit(res.error.message)
            }
        }
    }

    fun normalizeMaterial(
        sourceId: String,
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ) {
        val active = aiJobTracker.state.value as? AiJobState.Running
        if (active != null) {
            _events.tryEmit("ИИ сейчас занят: ${active.label}")
            return
        }
        viewModelScope.launch {
            val res = withBusy {
                normalizeMaterialWithAi(
                    sourceId = sourceId,
                    overrideProvider = overrideProvider,
                    overrideModelId = overrideModelId,
                )
            }
            when (res) {
                is AppResult.Success -> _events.tryEmit("Сводка обновлена")
                is AppResult.Failure -> _events.tryEmit(res.error.message)
            }
        }
    }

    fun deleteSource(sourceId: String) {
        viewModelScope.launch { sourceRepository.deleteSource(sourceId) }
    }

    fun addManualTask(
        title: String,
        kind: TaskKind,
        dueEpochDay: Long?,
        hasLatePenalty: Boolean,
        maxLateWeeks: Int?,
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            subjectRepository.upsertChecklistItems(
                listOf(
                    StudyChecklistItem(
                        id = UUID.randomUUID().toString(),
                        subjectId = subjectId,
                        title = title.trim(),
                        kind = kind,
                        dueEpochDay = dueEpochDay,
                        hasLatePenalty = hasLatePenalty,
                        maxLateWeeks = maxLateWeeks,
                        sortOrder = uiState.value.checklist.size,
                    ),
                ),
            )
        }
    }

    fun toggleTask(item: StudyChecklistItem) {
        viewModelScope.launch {
            val next = if (item.status == TaskStatus.DONE) TaskStatus.TODO else TaskStatus.DONE
            subjectRepository.toggleChecklistStatus(item.id, next)
        }
    }

    fun deleteTask(itemId: String) {
        viewModelScope.launch { subjectRepository.deleteChecklistItem(itemId) }
    }

    fun decodeMapping(source: DataSource): SheetSchemaMapping? {
        return source.schemaMappingJson?.let { raw ->
            runCatching { json.decodeFromString<SheetSchemaMapping>(raw) }.getOrNull()
        }
    }

    private data class PrimaryPart(
        val subject: Subject?,
        val sources: List<DataSource>,
        val grades: List<CanonicalGradeSummary>,
        val materials: List<CanonicalMaterialIndex>,
    )

    private data class SecondaryPart(
        val tasks: List<StudyChecklistItem>,
        val metrics: List<SubjectMetric>,
        val allHistory: List<MetricHistoryPoint>,
        val profile: StudentProfile,
        val busy: Boolean,
    )
}
