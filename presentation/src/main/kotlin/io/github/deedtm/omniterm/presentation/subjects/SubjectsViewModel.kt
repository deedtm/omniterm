package io.github.deedtm.omniterm.presentation.subjects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class SubjectsUiState(
    val subjects: List<Subject> = emptyList(),
    val sourcesBySubject: Map<String, List<DataSource>> = emptyMap(),
    val userGroupCode: String = "",
    val llmConfig: LlmProviderConfig = LlmProviderConfig(),
    val anonymizeCloudPrompts: Boolean = true,
    val isBusy: Boolean = false,
    val isAiBusy: Boolean = false,
)

class SubjectsViewModel(
    private val subjectRepository: SubjectRepository,
    sourceRepository: SourceRepository,
    private val profileRepository: ProfileRepository,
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

    private val isBusy = MutableStateFlow(false)
    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val dataFlow = combine(
        subjectRepository.observeSubjects(includeArchived = false),
        sourceRepository.observeAllSources(),
        profileRepository.observeProfile(),
    ) { subjects, sources, profile ->
        Triple(subjects, sources, profile)
    }

    val uiState: StateFlow<SubjectsUiState> = combine(
        dataFlow,
        llmSettingsRepository.observeConfig(),
        aiJobTracker.state,
        isBusy,
    ) { (subjects, sources, profile), llmCfg, aiState, busy ->
        SubjectsUiState(
            subjects = subjects,
            sourcesBySubject = sources.groupBy { it.subjectId },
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
                subj.copy(rules = subj.rules.copy(assessmentFormat = assessmentFormat, iconKey = iconKey)),
            )
        }
    }

    fun deleteSubject(subjectId: String) {
        viewModelScope.launch {
            subjectRepository.deleteSubject(subjectId)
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
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val resolvedTarget = if (assessmentFormat == AssessmentFormat.PASS_FAIL) {
                "Зачёт"
            } else {
                targetGrade.ifBlank { "A" }
            }
            subjectRepository.upsertSubject(
                subject.copy(
                    name = name.trim(),
                    targetGrade = resolvedTarget,
                    examEpochDay = examEpochDay,
                    submissionDaysOfWeek = submissionDays,
                    rules = subject.rules.copy(
                        assessmentFormat = assessmentFormat,
                        iconKey = iconKey,
                        blueprint = subject.rules.blueprint?.copy(assessmentFormat = assessmentFormat),
                    ),
                ),
            )
            _events.emit("Предмет обновлён")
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
        val currentById = uiState.value.subjects.associateBy { it.id }
        viewModelScope.launch {
            var updatedCount = 0
            datesBySubjectId.forEach { (id, examDay) ->
                val subj = currentById[id] ?: return@forEach
                if (subj.examEpochDay != examDay) {
                    subjectRepository.upsertSubject(subj.copy(examEpochDay = examDay))
                    updatedCount++
                }
            }
            if (updatedCount > 0) {
                _events.emit("Даты экзаменов обновлены ($updatedCount)")
            } else {
                _events.emit("Изменений по датам не было")
            }
        }
    }

    fun importSchedule(url: String, groupCode: String) {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val msg = aiJobTracker.runWithKeepAlive(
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
                _events.emit(msg)
            } finally {
                isBusy.value = false
            }
        }
    }

    fun syncAll() {
        viewModelScope.launch {
            isBusy.value = true
            try {
                val msg = aiJobTracker.runWithKeepAlive(
                    label = "Обновление источников предметов",
                    notifyTitle = "OmniTerm · источники обновлены",
                    summarize = { it },
                ) {
                    val report = syncAllSources(subjectId = null, allowLlmNormalization = false)
                    "Синхронизировано ${report.succeeded} из ${report.total}"
                }
                _events.emit(msg)
            } finally {
                isBusy.value = false
            }
        }
    }
}
