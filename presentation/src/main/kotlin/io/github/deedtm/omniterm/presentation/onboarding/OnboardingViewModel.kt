package io.github.deedtm.omniterm.presentation.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.usecase.ImportSubjectsFromScheduleUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val step: Int = 0,
    val fullName: String = "",
    val groupCode: String = "",
    val scheduleUrl: String = "",
    val isImportingSchedule: Boolean = false,
    val importedSubjectNames: List<String> = emptyList(),
    val importMessage: String? = null,
    val aiCoreStatus: LlmAvailability = LlmAvailability.Unavailable("Проверка..."),
    val downloadProgressBytes: Long? = null,
    val selectedProvider: ProviderType = ProviderType.DEEPSEEK,
    val customBaseUrl: String = "",
    val cloudApiKey: String = "",
)

class OnboardingViewModel(
    private val profileRepository: ProfileRepository,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val importSubjectsFromSchedule: ImportSubjectsFromScheduleUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    init {
        refreshAiCore()
    }

    fun updateIdentity(fullName: String, groupCode: String) {
        _state.update {
            it.copy(fullName = fullName, groupCode = groupCode)
        }
    }

    fun updateScheduleUrl(url: String) {
        _state.update { it.copy(scheduleUrl = url, importMessage = null) }
    }

    fun nextStep() {
        _state.update { it.copy(step = (it.step + 1).coerceAtMost(1)) }
    }

    fun previousStep() {
        _state.update { it.copy(step = (it.step - 1).coerceAtLeast(0)) }
    }

    fun importFromSchedule() {
        val current = _state.value
        val isGoogleSheet = current.scheduleUrl.contains("docs.google.com/spreadsheets", ignoreCase = true)
        if (current.scheduleUrl.isBlank() || (isGoogleSheet && current.groupCode.isBlank())) {
            _state.update {
                it.copy(importMessage = if (isGoogleSheet) "Укажи группу и ссылку" else "Укажи ссылку на расписание")
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isImportingSchedule = true, importMessage = null) }
            when (val res = importSubjectsFromSchedule(current.scheduleUrl, current.groupCode)) {
                is AppResult.Success -> _state.update {
                    it.copy(
                        isImportingSchedule = false,
                        importedSubjectNames = res.value.map { s -> s.name },
                        importMessage = "Добавлено курсов: ${res.value.size}",
                    )
                }
                is AppResult.Failure -> _state.update {
                    it.copy(
                        isImportingSchedule = false,
                        importMessage = res.error.message,
                    )
                }
            }
        }
    }

    fun refreshAiCore() {
        viewModelScope.launch {
            val status = llmSettingsRepository.checkAiCoreAvailability()
            _state.update {
                it.copy(
                    aiCoreStatus = status,
                    selectedProvider = if (status is LlmAvailability.Available) {
                        ProviderType.AICORE_LOCAL
                    } else {
                        it.selectedProvider
                    },
                )
            }
        }
    }

    fun downloadAiCore() {
        viewModelScope.launch {
            llmSettingsRepository.downloadAiCoreModel().collect { progress ->
                when (progress) {
                    AiCoreDownloadProgress.Started -> _state.update { it.copy(downloadProgressBytes = 0L) }
                    is AiCoreDownloadProgress.Progress -> _state.update { it.copy(downloadProgressBytes = progress.bytesDownloaded) }
                    AiCoreDownloadProgress.Completed -> {
                        _state.update { it.copy(downloadProgressBytes = null) }
                        refreshAiCore()
                    }
                    is AiCoreDownloadProgress.Failed -> _state.update {
                        it.copy(downloadProgressBytes = null, aiCoreStatus = LlmAvailability.Unavailable(progress.message))
                    }
                }
            }
        }
    }

    fun selectProvider(provider: ProviderType) {
        _state.update { it.copy(selectedProvider = provider) }
    }

    fun updateCustomBaseUrl(url: String) {
        _state.update { it.copy(customBaseUrl = url) }
    }

    fun updateCloudApiKey(key: String) {
        _state.update { it.copy(cloudApiKey = key) }
    }

    fun finishOnboarding(onCompleted: () -> Unit) {
        val current = _state.value
        viewModelScope.launch {
            val existingProfile = profileRepository.observeProfile().first()
            profileRepository.saveProfile(
                existingProfile.copy(
                    fullName = current.fullName.trim(),
                    groupCode = current.groupCode.trim(),
                    onboardingCompleted = true,
                ),
            )
            val existingConfig = llmSettingsRepository.observeConfig().first()
            llmSettingsRepository.saveConfig(
                existingConfig.copy(
                    activeProvider = current.selectedProvider,
                    customBaseUrl = if (current.selectedProvider == ProviderType.CUSTOM_OPENAI && current.customBaseUrl.isNotBlank()) {
                        current.customBaseUrl.trim()
                    } else {
                        existingConfig.customBaseUrl
                    },
                ),
            )
            if (!current.selectedProvider.isLocal && current.cloudApiKey.isNotBlank()) {
                llmSettingsRepository.saveApiKey(current.selectedProvider, current.cloudApiKey)
            }
            onCompleted()
        }
    }
}
