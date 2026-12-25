package io.github.deedtm.omniterm.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.TelegramAuthStep
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.github.deedtm.omniterm.domain.usecase.DashboardState
import io.github.deedtm.omniterm.domain.usecase.GenerateAiStudyPlanUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveChangeFeedUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveDashboardUseCase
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

data class InboxDialogState(
    val isOpen: Boolean = false,
    val initialText: String = "",
    val initialAttachments: List<InboxAttachment> = emptyList(),
    val hintTitle: String? = null,
    val startVoiceOnOpen: Boolean = false,
    val isParsing: Boolean = false,
    val parseError: String? = null,
    val parseResult: InboxParseResult? = null,
)

data class DashboardUiState(
    val dashboard: DashboardState = DashboardState(),
    val changeEvents: List<ChangeEvent> = emptyList(),
    val unreadChangesCount: Int = 0,
    val llmConfig: LlmProviderConfig = LlmProviderConfig(),
    val telegramConfig: TelegramConfig = TelegramConfig(),
    val isTelegramConnected: Boolean = false,
    val isSyncing: Boolean = false,
    val isAiBusy: Boolean = false,
)

class DashboardViewModel(
    observeDashboard: ObserveDashboardUseCase,
    private val observeChangeFeed: ObserveChangeFeedUseCase,
    private val syncAllSources: SyncAllSourcesUseCase,
    private val generateAiStudyPlan: GenerateAiStudyPlanUseCase,
    private val telegramRepository: TelegramRepository,
    private val sharedInboxHolder: SharedInboxHolder,
    llmSettingsRepository: LlmSettingsRepository,
    private val aiJobTracker: AiJobTracker,
) : ViewModel() {

    private val isSyncing = MutableStateFlow(false)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val tgFlow = combine(
        telegramRepository.observeConfig(),
        telegramRepository.status,
    ) { cfg, st ->
        cfg to (st.step == TelegramAuthStep.READY || cfg.apiId > 0)
    }

    private val changesFlow = combine(
        observeChangeFeed.observeEvents(60),
        observeChangeFeed.observeUnreadCount(),
    ) { evs, unread -> evs to unread }

    val uiState: StateFlow<DashboardUiState> = combine(
        observeDashboard(),
        changesFlow,
        llmSettingsRepository.observeConfig(),
        tgFlow,
        combine(isSyncing, aiJobTracker.state) { syncing, job -> syncing to (job is AiJobState.Running) },
    ) { dash, (changes, unread), llmCfg, (tgCfg, tgConnected), (syncing, aiBusy) ->
        DashboardUiState(
            dashboard = dash,
            changeEvents = changes,
            unreadChangesCount = unread,
            llmConfig = llmCfg,
            telegramConfig = tgCfg,
            isTelegramConnected = tgConnected,
            isSyncing = syncing,
            isAiBusy = aiBusy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState(),
    )

    fun markAllChangesRead() {
        viewModelScope.launch { observeChangeFeed.markAllRead() }
    }

    fun clearChangeEvents() {
        viewModelScope.launch { observeChangeFeed.clear() }
    }

    /**
     * Unified 1-tap refresh from Dashboard header:
     * 1) Updates all subject sources (tables, web, docs)
     * 2) Scans linked Telegram study folder if configured
     * 3) Regenerates the AI study plan
     * Runs inside app-scoped Foreground Service keep-alive so leaving the app never interrupts it.
     */
    fun syncAllData() {
        if (isSyncing.value || aiJobTracker.state.value is AiJobState.Running) return
        viewModelScope.launch {
            isSyncing.value = true
            try {
                val summary = aiJobTracker.runWithKeepAlive(
                    label = "Обновление источников, Telegram и плана ИИ",
                    notifyTitle = "OmniTerm · обновление готово",
                    summarize = { it },
                ) {
                    val report = syncAllSources(subjectId = null, allowLlmNormalization = false)
                    val sheetsPart = when {
                        report.total == 0 -> ""
                        report.failedMessages.isEmpty() -> "Источники: ${report.succeeded}/${report.total}"
                        else -> "Источники: ${report.succeeded}/${report.total} (${report.failedMessages.first()})"
                    }

                    val tgCfg = telegramRepository.observeConfig().first()
                    val hasTgFolder = tgCfg.apiId > 0 && (tgCfg.selectedFolderId != null || tgCfg.selectedFolderTitle.isNotBlank())
                    var tgPart = ""

                    if (hasTgFolder && aiJobTracker.state.value !is AiJobState.Running) {
                        when (val tgRes = telegramRepository.syncSelectedFolder(resetWatermarks = false)) {
                            is AppResult.Success -> {
                                val r = tgRes.value
                                val parsed = r.parseResult
                                tgPart = when {
                                    r.autoAppliedCount > 0 -> "ТГ: применено ${r.autoAppliedCount}"
                                    parsed != null && parsed.proposals.isNotEmpty() -> {
                                        sharedInboxHolder.publishTelegramResult(r)
                                        "ТГ: найдено ${parsed.proposals.size}"
                                    }
                                    else -> "ТГ: без новостей"
                                }
                            }
                            is AppResult.Failure -> {
                                tgPart = "ТГ: ${tgRes.error.message}"
                            }
                        }
                    }

                    var planPart = ""
                    if (uiState.value.dashboard.subjects.isNotEmpty() && aiJobTracker.state.value !is AiJobState.Running) {
                        planPart = when (val planRes = generateAiStudyPlan(forceRegenerate = true)) {
                            is AppResult.Success -> "План ИИ обновлён"
                            is AppResult.Failure -> "План ИИ: ${planRes.error.message}"
                        }
                    }

                    listOf(sheetsPart, tgPart, planPart)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .ifBlank { "Нет подключённых источников" }
                }
                _events.tryEmit(summary)
            } finally {
                isSyncing.value = false
            }
        }
    }

    fun refreshAiPriorities(
        overrideProvider: ProviderType? = null,
        overrideModelId: String? = null,
    ) {
        if (aiJobTracker.state.value is AiJobState.Running) {
            _events.tryEmit("ИИ уже выполняет задачу")
            return
        }
        viewModelScope.launch {
            val res = generateAiStudyPlan(
                forceRegenerate = true,
                overrideProvider = overrideProvider,
                overrideModelId = overrideModelId,
            )
            when (res) {
                is AppResult.Success -> _events.tryEmit("План и приоритеты обновлены")
                is AppResult.Failure -> _events.tryEmit(res.error.message)
            }
        }
    }

    fun openSemesterSetup() {
        sharedInboxHolder.publish(
            text = "",
            openEvenIfEmpty = true,
            hintTitle = "Настройка семестра ИИ",
        )
    }
}
