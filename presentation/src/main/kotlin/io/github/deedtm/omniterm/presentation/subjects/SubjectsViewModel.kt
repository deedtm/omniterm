package io.github.deedtm.omniterm.presentation.subjects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.engine.GroupOverviewAggregator
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.GroupSemesterOverview
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.AnalyticsRepository
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectMemoryRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.domain.usecase.CompileAllSubjectsWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.ImportSubjectsFromScheduleUseCase
import io.github.deedtm.omniterm.domain.usecase.SyncAllSourcesUseCase
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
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
import java.util.UUID

data class SubjectsUiState(
    val subjects: List<Subject> = emptyList(),
    val sourcesBySubject: Map<String, List<DataSource>> = emptyMap(),
    val generalMemories: List<SubjectMemoryEntry> = emptyList(),
    val groupOverview: GroupSemesterOverview = GroupSemesterOverview(),
    val userGroupCode: String = "",
    val llmConfig: LlmProviderConfig = LlmProviderConfig(),
    val anonymizeCloudPrompts: Boolean = true,
    val isBusy: Boolean = false,
    val isAiBusy: Boolean = false,
) {
    val activeSubjects: List<Subject>
        get() = subjects.filter { it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED }

    val completedSubjects: List<Subject>
        get() = subjects.filter { it.rules.lifecycleStatus == CourseLifecycleStatus.COMPLETED }
}

class SubjectsViewModel(
    private val subjectRepository: SubjectRepository,
    sourceRepository: SourceRepository,
    private val profileRepository: ProfileRepository,
    private val subjectMemoryRepository: SubjectMemoryRepository,
    analyticsRepository: AnalyticsRepository,
    private val importSubjectsFromSchedule: ImportSubjectsFromScheduleUseCase,
    private val syncAllSources: SyncAllSourcesUseCase,
    private val compileAllSubjectsWithAi: CompileAllSubjectsWithAiUseCase,
    private val sharedInboxHolder: SharedInboxHolder,
    llmSettingsRepository: LlmSettingsRepository,
    private val aiJobTracker: AiJobTracker,
) : ViewModel() {

    fun openAiSemesterSetup() {
        sharedInboxHolder.publish(
            text = "",
            openEvenIfEmpty = true,
            hintTitle = "Расписание и настройка семестра",
        )
    }

    fun openScheduleFileInInbox(attachment: io.github.deedtm.omniterm.domain.model.InboxAttachment) {
        sharedInboxHolder.publish(
            text = "Импортируй расписание из файла и создай или обнови предметы с днями занятий.",
            attachments = listOf(attachment),
            openEvenIfEmpty = true,
            hintTitle = "Импорт расписания",
        )
    }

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

    private val dataFlow = combine(
        subjectRepository.observeSubjects(includeArchived = false),
        sourceRepository.observeAllSources(),
        profileRepository.observeProfile(),
    ) { subjects, sources, profile ->
        Triple(subjects, sources, profile)
    }

    private val groupOverviewFlow = combine(
        dataFlow,
        sourceRepository.observeAllGradeSummaries(),
        analyticsRepository.observeAllGroupRosters(),
    ) { (subjects, sources, profile), grades, rosters ->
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

    val uiState: StateFlow<SubjectsUiState> = combine(
        dataFlow,
        groupOverviewFlow,
        subjectMemoryRepository.observeGeneral(),
        combine(llmSettingsRepository.observeConfig(), aiJobTracker.state) { cfg, ai -> cfg to ai },
        isBusy,
    ) { (subjects, sources, profile), overview, generalMemories, (llmCfg, aiState), busy ->
        SubjectsUiState(
            subjects = subjects,
            sourcesBySubject = sources.groupBy { it.subjectId },
            generalMemories = generalMemories.filter { it.status == MemoryStatus.ACTIVE },
            groupOverview = overview,
            userGroupCode = profile.groupCode,
            llmConfig = llmCfg,
            anonymizeCloudPrompts = profile.anonymizeCloudPrompts,
            isBusy = busy,
            isAiBusy = aiState is AiJobState.Running,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SubjectsUiState(),
    )

    fun addSubject(
        name: String,
        targetGrade: String,
        assessmentFormat: AssessmentFormat = AssessmentFormat.GRADED,
        examEpochDay: Long?,
        submissionDays: List<Int> = emptyList(),
        iconKey: String? = null,
        filterByAcademicGroup: Boolean = true,
        customCohortMarker: String = "",
    ) {
        if (name.isBlank()) return
        val palette = listOf(0xFF4F46E5L, 0xFF0284C7L, 0xFF059669L, 0xFFD97706L, 0xFFDC2626L, 0xFF7C3AEDL)
        viewModelScope.launch {
            val defaultTarget = if (assessmentFormat == AssessmentFormat.PASS_FAIL) "Зачёт" else targetGrade.ifBlank { "A" }
            val subj = Subject(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                targetGrade = defaultTarget,
                examEpochDay = examEpochDay,
                submissionDaysOfWeek = submissionDays,
                colorHex = palette[uiState.value.subjects.size % palette.size],
            )
            subjectRepository.upsertSubject(
                subj.copy(
                    rules = subj.rules.copy(
                        assessmentFormat = assessmentFormat,
                        iconKey = iconKey,
                        filterByAcademicGroup = filterByAcademicGroup,
                        customCohortMarker = customCohortMarker.trim(),
                    ),
                ),
            )
        }
    }

    fun deleteSubject(subjectId: String) {
        viewModelScope.launch {
            subjectRepository.deleteSubject(subjectId)
        }
    }

    fun setLifecycleStatus(subject: Subject, status: CourseLifecycleStatus) {
        viewModelScope.launch {
            val latest = subjectRepository.observeSubject(subject.id).first() ?: subject
            subjectRepository.upsertSubject(
                latest.copy(rules = latest.rules.copy(lifecycleStatus = status)),
            )
            _events.tryEmit("Статус «${latest.name}»: ${status.labelRu}")
        }
    }

    fun resolveGeneralMemory(memoryId: String) {
        viewModelScope.launch {
            subjectMemoryRepository.updateStatus(memoryId, MemoryStatus.RESOLVED, null)
            _events.tryEmit("Заметка закрыта")
        }
    }

    fun toggleGeneralMemoryPinned(entry: SubjectMemoryEntry) {
        viewModelScope.launch {
            subjectMemoryRepository.togglePinned(entry.id, !entry.pinned)
        }
    }

    fun deleteGeneralMemory(memoryId: String) {
        viewModelScope.launch {
            subjectMemoryRepository.delete(memoryId)
        }
    }

    fun deleteGeneralMemories(memoryIds: List<String>) {
        if (memoryIds.isEmpty()) return
        viewModelScope.launch {
            subjectMemoryRepository.deleteMany(memoryIds)
            _events.tryEmit("Удалено заметок: ${memoryIds.size}")
        }
    }

    fun deleteAllGeneralMemories() {
        viewModelScope.launch {
            subjectMemoryRepository.deleteAllForSubject(null)
            _events.tryEmit("Общие заметки очищены")
        }
    }

    fun updateSubject(
        subject: Subject,
        name: String,
        targetGrade: String,
        assessmentFormat: AssessmentFormat,
        examEpochDay: Long?,
        submissionDays: List<Int>,
        iconKey: String? = subject.rules.iconKey,
        filterByAcademicGroup: Boolean = subject.rules.filterByAcademicGroup,
        customCohortMarker: String = subject.rules.customCohortMarker,
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val latest = subjectRepository.observeSubject(subject.id).first() ?: subject
            val resolvedMarker = customCohortMarker.trim()
            val cohortChanged = latest.rules.filterByAcademicGroup != filterByAcademicGroup ||
                latest.rules.customCohortMarker.trim() != resolvedMarker
            val resolvedTarget = if (assessmentFormat == AssessmentFormat.PASS_FAIL) {
                "Зачёт"
            } else {
                targetGrade.ifBlank { "A" }
            }
            subjectRepository.upsertSubject(
                latest.copy(
                    name = name.trim(),
                    targetGrade = resolvedTarget,
                    examEpochDay = examEpochDay,
                    submissionDaysOfWeek = submissionDays,
                    rules = latest.rules.copy(
                        assessmentFormat = assessmentFormat,
                        iconKey = iconKey,
                        filterByAcademicGroup = filterByAcademicGroup,
                        customCohortMarker = resolvedMarker,
                        blueprint = latest.rules.blueprint?.copy(assessmentFormat = assessmentFormat),
                    ),
                ),
            )
            if (cohortChanged) {
                syncAllSources(subjectId = latest.id, allowLlmNormalization = false)
                _events.tryEmit("Предмет и выборка в таблицах обновлены")
            } else {
                _events.tryEmit("Предмет обновлён")
            }
        }
    }

    fun compileAllWithAi(overrideProvider: ProviderType?, overrideModelId: String?) {
        viewModelScope.launch {
            val msg = when (val res = compileAllSubjectsWithAi(overrideProvider, overrideModelId)) {
                is AppResult.Success -> {
                    val rep = res.value
                    "Настройка ИИ: готово ${rep.succeeded} из ${rep.totalEligible}"
                }
                is AppResult.Failure -> res.error.message
            }
            _events.emit(msg)
        }
    }

    fun applyBatchExamDates(datesBySubjectId: Map<String, Long?>) {
        if (datesBySubjectId.isEmpty()) return
        viewModelScope.launch {
            var updatedCount = 0
            datesBySubjectId.forEach { (id, examDay) ->
                val subj = subjectRepository.observeSubject(id).first() ?: return@forEach
                if (subj.examEpochDay != examDay) {
                    subjectRepository.upsertSubject(subj.copy(examEpochDay = examDay))
                    updatedCount++
                }
            }
            if (updatedCount > 0) {
                _events.tryEmit("Даты экзаменов обновлены ($updatedCount)")
            } else {
                _events.tryEmit("Изменений по датам не было")
            }
        }
    }

    fun importSchedule(url: String, groupCode: String) {
        viewModelScope.launch {
            val msg = withBusy {
                aiJobTracker.runWithKeepAlive(
                    label = "Импорт расписания",
                    notifyTitle = "OmniTerm · импорт расписания",
                    summarize = { it },
                ) {
                    val prof = profileRepository.observeProfile().first()
                    if (groupCode.isNotBlank() && prof.groupCode != groupCode.trim()) {
                        profileRepository.saveProfile(prof.copy(groupCode = groupCode.trim()))
                    }
                    when (val res = importSubjectsFromSchedule(url, groupCode)) {
                        is AppResult.Success -> "Добавлено/обновлено предметов: ${res.value.size}"
                        is AppResult.Failure -> res.error.message
                    }
                }
            }
            _events.tryEmit(msg)
        }
    }

    fun syncAll() {
        viewModelScope.launch {
            val msg = withBusy {
                aiJobTracker.runWithKeepAlive(
                    label = "Обновление источников предметов",
                    notifyTitle = "OmniTerm · источники обновлены",
                    summarize = { it },
                ) {
                    val report = syncAllSources(subjectId = null, allowLlmNormalization = false)
                    "Синхронизировано ${report.succeeded} из ${report.total}"
                }
            }
            _events.tryEmit(msg)
        }
    }
}
