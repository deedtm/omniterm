package io.github.deedtm.omniterm.presentation.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiJobKind
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AiPlanPreview
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.usecase.GenerateAiStudyPlanUseCase
import io.github.deedtm.omniterm.domain.usecase.PreviewAiPlanGenerationUseCase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlanUiState(
    val latestPlan: AiStudyPlan? = null,
    val history: List<AiStudyPlan> = emptyList(),
    val config: LlmProviderConfig = LlmProviderConfig(),
    val preview: AiPlanPreview? = null,
    val showPreFlight: Boolean = false,
    val isGenerating: Boolean = false,
    val isAiBusy: Boolean = false,
    val lastError: String? = null,
    val diagnosticLogs: List<DiagnosticLogEntry> = emptyList(),
)

class PlanViewModel(
    planRepository: PlanRepository,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val previewAiPlanGeneration: PreviewAiPlanGenerationUseCase,
    private val generateAiStudyPlan: GenerateAiStudyPlanUseCase,
    private val aiJobTracker: AiJobTracker,
) : ViewModel() {

    private val previewState = MutableStateFlow<AiPlanPreview?>(null)
    private val showPreFlight = MutableStateFlow(false)
    private val lastError = MutableStateFlow<String?>(null)
    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val dataFlow = combine(
        planRepository.observeLatestPlan(),
        planRepository.observePlanHistory(),
        llmSettingsRepository.observeConfig(),
        llmSettingsRepository.observeDiagnosticLogs(),
    ) { latest, history, cfg, logs ->
        DataPart(latest, history, cfg, logs)
    }

    private val dialogFlow = combine(
        previewState,
        showPreFlight,
        aiJobTracker.state,
        lastError,
    ) { preview, showSheet, aiJob, err ->
        DialogPart(preview, showSheet, aiJob, err)
    }

    val uiState: StateFlow<PlanUiState> = combine(dataFlow, dialogFlow) { d, dlg ->
        val running = dlg.aiJob as? AiJobState.Running
        PlanUiState(
            latestPlan = d.latest,
            history = d.history,
            config = d.cfg,
            preview = dlg.preview,
            showPreFlight = dlg.showSheet,
            isGenerating = running?.kind == AiJobKind.PLAN_GENERATION,
            isAiBusy = running != null,
            lastError = dlg.err,
            diagnosticLogs = d.logs,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlanUiState(),
    )

    fun openPreFlight(overrideProvider: ProviderType? = null) {
        viewModelScope.launch {
            when (val res = previewAiPlanGeneration(overrideProvider)) {
                is AppResult.Success -> {
                    lastError.value = null
                    val preview = res.value
                    if (!uiState.value.config.requirePreFlightConfirm && overrideProvider == null && !preview.isCacheHit) {
                        generatePlan(forceRegenerate = false, overrideProvider = preview.provider)
                    } else {
                        previewState.value = preview
                        showPreFlight.value = true
                    }
                }
                is AppResult.Failure -> {
                    lastError.value = res.error.message
                    _events.emit(res.error.message)
                }
            }
        }
    }

    fun switchPreviewProvider(provider: ProviderType) {
        openPreFlight(overrideProvider = provider)
    }

    fun dismissPreFlight() {
        showPreFlight.value = false
    }

    fun clearError() {
        lastError.value = null
    }

    fun clearLogs() {
        viewModelScope.launch { llmSettingsRepository.clearDiagnosticLogs() }
    }

    fun generatePlan(forceRegenerate: Boolean, overrideProvider: ProviderType? = null) {
        if (aiJobTracker.state.value is AiJobState.Running) {
            viewModelScope.launch { _events.emit("ИИ уже выполняет задачу") }
            return
        }
        viewModelScope.launch {
            showPreFlight.value = false
            lastError.value = null
            val res = generateAiStudyPlan(
                forceRegenerate = forceRegenerate,
                overrideProvider = overrideProvider ?: previewState.value?.provider,
            )
            when (res) {
                is AppResult.Success -> _events.emit("План обновлён (${res.value.modelId})")
                is AppResult.Failure -> {
                    lastError.value = res.error.message
                    _events.emit(res.error.message)
                }
            }
        }
    }

    private data class DataPart(
        val latest: AiStudyPlan?,
        val history: List<AiStudyPlan>,
        val cfg: LlmProviderConfig,
        val logs: List<DiagnosticLogEntry>,
    )

    private data class DialogPart(
        val preview: AiPlanPreview?,
        val showSheet: Boolean,
        val aiJob: AiJobState,
        val err: String?,
    )
}
