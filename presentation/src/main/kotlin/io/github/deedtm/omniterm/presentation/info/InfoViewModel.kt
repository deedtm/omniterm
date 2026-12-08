package io.github.deedtm.omniterm.presentation.info

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.StudyInfoCategory
import io.github.deedtm.omniterm.domain.model.StudyInfoNote
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramAuthStep
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.StudyInfoRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class InfoUiState(
    val notes: List<StudyInfoNote> = emptyList(),
    val subjects: List<Subject> = emptyList(),
    val telegramStatus: TelegramStatus = TelegramStatus(),
    val telegramConfig: TelegramConfig = TelegramConfig(),
    val isSyncingTelegram: Boolean = false,
    val isAiBusy: Boolean = false,
) {
    val isTelegramReady: Boolean
        get() = telegramStatus.step == TelegramAuthStep.READY || telegramConfig.apiId > 0
}

class InfoViewModel(
    private val studyInfoRepository: StudyInfoRepository,
    subjectRepository: SubjectRepository,
    private val telegramRepository: TelegramRepository,
    private val sharedInboxHolder: SharedInboxHolder,
    aiJobTracker: AiJobTracker,
) : ViewModel() {

    private val isSyncingTelegram = MutableStateFlow(false)
    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<InfoUiState> = combine(
        studyInfoRepository.observeAll(),
        subjectRepository.observeSubjects(includeArchived = false),
        telegramRepository.status,
        telegramRepository.observeConfig(),
        combine(isSyncingTelegram, aiJobTracker.state) { syncing, job ->
            syncing to (job is AiJobState.Running)
        },
    ) { notes, subjects, tgStatus, tgConfig, (syncing, aiBusy) ->
        InfoUiState(
            notes = notes,
            subjects = subjects,
            telegramStatus = tgStatus,
            telegramConfig = tgConfig,
            isSyncingTelegram = syncing,
            isAiBusy = aiBusy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InfoUiState(),
    )

    fun addManualNote(
        subjectId: String?,
        category: StudyInfoCategory,
        title: String,
        content: String,
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch {
            studyInfoRepository.upsert(
                StudyInfoNote(
                    id = UUID.randomUUID().toString(),
                    subjectId = subjectId?.takeIf { it.isNotBlank() },
                    category = category,
                    title = cleanTitle,
                    content = content.trim(),
                    sourceLabel = "Вручную",
                    pinned = false,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            _events.emit("Сохранено в «Инфо»")
        }
    }

    fun togglePinned(note: StudyInfoNote) {
        viewModelScope.launch {
            studyInfoRepository.togglePinned(note.id, !note.pinned)
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            studyInfoRepository.delete(noteId)
            _events.emit("Удалено")
        }
    }

    fun syncTelegramFolder() {
        if (isSyncingTelegram.value) return
        viewModelScope.launch {
            isSyncingTelegram.value = true
            when (val res = telegramRepository.syncSelectedFolder(resetWatermarks = false)) {
                is AppResult.Success -> {
                    val r = res.value
                    val parsed = r.parseResult
                    when {
                        r.autoAppliedCount > 0 -> {
                            _events.emit(
                                "ТГ «${r.folderTitle}»: применено ${r.autoAppliedCount} обновлений (чатов ${r.chatsScanned}, топиков ${r.topicsScanned})",
                            )
                        }
                        parsed == null || parsed.proposals.isEmpty() -> {
                            _events.emit(
                                "ТГ «${r.folderTitle}»: чатов ${r.chatsScanned}, топиков ${r.topicsScanned} — новых важных сообщений нет",
                            )
                        }
                        else -> sharedInboxHolder.publishTelegramResult(r)
                    }
                }
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isSyncingTelegram.value = false
        }
    }
}
