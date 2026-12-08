package io.github.deedtm.omniterm.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.github.deedtm.omniterm.domain.usecase.ExportBackupUseCase
import io.github.deedtm.omniterm.domain.usecase.ExportCalculationsReportUseCase
import io.github.deedtm.omniterm.domain.usecase.ImportBackupUseCase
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

data class SettingsUiState(
    val profile: StudentProfile = StudentProfile(),
    val subjects: List<Subject> = emptyList(),
    val config: LlmProviderConfig = LlmProviderConfig(),
    val tokenUsage: List<TokenUsageRecord> = emptyList(),
    val maskedKeys: Map<ProviderType, String> = emptyMap(),
    val fetchedModels: List<String> = emptyList(),
    val balanceByProvider: Map<ProviderType, ProviderBalanceState> = emptyMap(),
    val aiCoreStatus: LlmAvailability = LlmAvailability.Unavailable("Проверка..."),
    val aiCoreDownloadBytes: Long? = null,
    val pingStatus: String? = null,
    val isPingingAiCore: Boolean = false,
    val isAiBusy: Boolean = false,
    val isFetchingModels: Boolean = false,
    val diagnosticLogs: List<DiagnosticLogEntry> = emptyList(),
    val telegramStatus: TelegramStatus = TelegramStatus(),
    val telegramConfig: TelegramConfig = TelegramConfig(),
    val hasTelegramApiHash: Boolean = false,
    val isTelegramBusy: Boolean = false,
    val appVersionName: String = "",
    val isCheckingUpdate: Boolean = false,
    val latestUpdateInfo: io.github.deedtm.omniterm.domain.model.AppUpdateInfo? = null,
)

class SettingsViewModel(
    private val profileRepository: ProfileRepository,
    subjectRepository: SubjectRepository,
    private val llmSettingsRepository: LlmSettingsRepository,
    planRepository: PlanRepository,
    private val telegramRepository: TelegramRepository,
    private val sharedInboxHolder: SharedInboxHolder,
    private val exportBackup: ExportBackupUseCase,
    private val importBackup: ImportBackupUseCase,
    private val exportCalculationsReport: ExportCalculationsReportUseCase,
    private val onSyncScheduleChanged: (LlmProviderConfig) -> Unit,
    private val aiJobTracker: AiJobTracker,
    private val appUpdateRepository: io.github.deedtm.omniterm.domain.repository.AppUpdateRepository,
) : ViewModel() {

    private val maskedKeys = MutableStateFlow<Map<ProviderType, String>>(emptyMap())
    private val fetchedModels = MutableStateFlow<List<String>>(emptyList())
    private val balanceByProvider = MutableStateFlow<Map<ProviderType, ProviderBalanceState>>(emptyMap())
    private val aiCoreStatus = MutableStateFlow<LlmAvailability>(LlmAvailability.Unavailable("Проверка..."))
    private val aiCoreDownloadBytes = MutableStateFlow<Long?>(null)
    private val pingStatus = MutableStateFlow<String?>(null)
    private val isPingingAiCore = MutableStateFlow(false)
    private val isFetchingModels = MutableStateFlow(false)
    private val hasTelegramApiHash = MutableStateFlow(false)
    private val isTelegramBusy = MutableStateFlow(false)
    private val isCheckingUpdate = MutableStateFlow(false)
    private val latestUpdateInfo = MutableStateFlow<io.github.deedtm.omniterm.domain.model.AppUpdateInfo?>(null)

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val updateFlow = combine(isCheckingUpdate, latestUpdateInfo) { checking, info -> checking to info }

    private val persistedFlow = combine(
        profileRepository.observeProfile(),
        subjectRepository.observeSubjects(includeArchived = false),
        llmSettingsRepository.observeConfig(),
        planRepository.observeTokenUsage(),
        llmSettingsRepository.observeDiagnosticLogs(),
    ) { profile, subjects, config, usage, logs ->
        PersistedPart(profile, subjects, config, usage, logs)
    }

    private val aiStatusFlow = combine(
        maskedKeys,
        fetchedModels,
        aiCoreStatus,
        aiCoreDownloadBytes,
        pingStatus,
    ) { keys, models, ai, dl, ping ->
        AiPart(keys, models, ai, dl, ping)
    }

    private val balanceAndFlagsFlow = combine(
        balanceByProvider,
        isPingingAiCore,
        isFetchingModels,
        aiJobTracker.state,
    ) { balances, pinging, fetching, aiJob ->
        StatusPart(balances, pinging, fetching, aiJob)
    }

    private val telegramFlow = combine(
        telegramRepository.status,
        telegramRepository.observeConfig(),
        hasTelegramApiHash,
        isTelegramBusy,
    ) { st, cfg, hasHash, busy ->
        TelegramPart(st, cfg, hasHash, busy)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        persistedFlow,
        aiStatusFlow,
        balanceAndFlagsFlow,
        telegramFlow,
        updateFlow,
    ) { persisted, ai, statusPart, tg, (checkingUpd, updInfo) ->
        SettingsUiState(
            profile = persisted.profile,
            subjects = persisted.subjects,
            config = persisted.config,
            tokenUsage = persisted.usage,
            maskedKeys = ai.keys,
            fetchedModels = ai.models,
            balanceByProvider = statusPart.balances,
            aiCoreStatus = ai.aiStatus,
            aiCoreDownloadBytes = ai.dlBytes,
            pingStatus = ai.ping,
            isPingingAiCore = statusPart.pinging,
            isAiBusy = statusPart.aiJob is AiJobState.Running,
            isFetchingModels = statusPart.fetching,
            diagnosticLogs = persisted.logs,
            telegramStatus = tg.status,
            telegramConfig = tg.config,
            hasTelegramApiHash = tg.hasHash,
            isTelegramBusy = tg.busy,
            appVersionName = appUpdateRepository.currentVersionName,
            isCheckingUpdate = checkingUpd,
            latestUpdateInfo = updInfo,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(appVersionName = appUpdateRepository.currentVersionName),
    )

    fun checkForAppUpdate() {
        if (isCheckingUpdate.value) return
        viewModelScope.launch {
            isCheckingUpdate.value = true
            when (val res = appUpdateRepository.checkForUpdate()) {
                is AppResult.Success -> {
                    latestUpdateInfo.value = res.value
                    val msg = if (res.value.isUpdateAvailable) {
                        "Доступно обновление v${res.value.latestVersion}"
                    } else {
                        "Установлена актуальная версия v${res.value.currentVersion}"
                    }
                    _events.emit(msg)
                }
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isCheckingUpdate.value = false
        }
    }

    init {
        refreshAiCore()
        refreshMaskedKeys()
        viewModelScope.launch {
            hasTelegramApiHash.value = telegramRepository.hasApiHash()
            telegramRepository.connectIfConfigured()
        }
    }

    fun saveProfile(profile: StudentProfile, silent: Boolean = false) {
        viewModelScope.launch {
            profileRepository.saveProfile(profile)
            if (!silent) _events.emit("Профиль сохранён")
        }
    }

    fun saveConfig(config: LlmProviderConfig) {
        val prev = uiState.value.config
        viewModelScope.launch {
            llmSettingsRepository.saveConfig(config)
            onSyncScheduleChanged(config)
            if (prev.activeProvider != config.activeProvider || prev.customBaseUrl != config.customBaseUrl) {
                fetchedModels.value = emptyList()
            }
        }
    }

    fun saveApiKey(provider: ProviderType, plainKey: String, silent: Boolean = false) {
        viewModelScope.launch {
            llmSettingsRepository.saveApiKey(provider, plainKey)
            refreshMaskedKeys()
            refreshBalance(provider)
            if (!silent) _events.emit("Ключ сохранён")
        }
    }

    fun refreshBalance(provider: ProviderType) {
        if (provider.isLocal) return
        viewModelScope.launch {
            balanceByProvider.value = balanceByProvider.value + (provider to ProviderBalanceState.Loading)
            val result = llmSettingsRepository.fetchAccountBalance(provider)
            balanceByProvider.value = balanceByProvider.value + (provider to result)
        }
    }

    fun refreshAiCore() {
        viewModelScope.launch {
            aiCoreStatus.value = llmSettingsRepository.checkAiCoreAvailability()
        }
    }

    fun runAiCorePing() {
        if (isPingingAiCore.value || aiJobTracker.state.value is AiJobState.Running) return
        viewModelScope.launch {
            isPingingAiCore.value = true
            pingStatus.value = null
            when (val res = llmSettingsRepository.runAiCorePingTest()) {
                is AppResult.Success -> {
                    pingStatus.value = res.value
                    _events.emit("Пинг AICore успешен")
                }
                is AppResult.Failure -> {
                    pingStatus.value = "Ошибка: ${res.error.message}"
                    _events.emit(res.error.message)
                }
            }
            aiCoreStatus.value = llmSettingsRepository.checkAiCoreAvailability()
            isPingingAiCore.value = false
        }
    }

    fun downloadAiCore() {
        viewModelScope.launch {
            llmSettingsRepository.downloadAiCoreModel().collect { p ->
                when (p) {
                    AiCoreDownloadProgress.Started -> aiCoreDownloadBytes.value = 0L
                    is AiCoreDownloadProgress.Progress -> aiCoreDownloadBytes.value = p.bytesDownloaded
                    AiCoreDownloadProgress.Completed -> {
                        aiCoreDownloadBytes.value = null
                        refreshAiCore()
                        _events.emit("Модель AICore загружена")
                    }
                    is AiCoreDownloadProgress.Failed -> {
                        aiCoreDownloadBytes.value = null
                        _events.emit(p.message)
                    }
                }
            }
        }
    }

    fun fetchModels(provider: ProviderType) {
        viewModelScope.launch {
            isFetchingModels.value = true
            when (val res = llmSettingsRepository.fetchAvailableModels(provider)) {
                is AppResult.Success -> {
                    fetchedModels.value = res.value
                    _events.emit("Моделей: ${res.value.size}")
                }
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isFetchingModels.value = false
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            llmSettingsRepository.clearDiagnosticLogs()
            _events.emit("Журнал очищен")
        }
    }

    suspend fun buildBackupJson(): AppResult<String> = exportBackup.exportJson()
    suspend fun buildBackupMarkdown(): AppResult<String> = exportBackup.exportMarkdown()
    suspend fun buildCalculationsReport(
        anonymizePersonalInfo: Boolean,
        includeAiPrompt: Boolean,
    ): AppResult<String> = exportCalculationsReport(
        anonymizePersonalInfo = anonymizePersonalInfo,
        includeAiPrompt = includeAiPrompt,
    )

    fun notifyMessage(message: String) {
        viewModelScope.launch { _events.emit(message) }
    }

    fun restoreFromJson(jsonText: String) {
        viewModelScope.launch {
            when (val res = importBackup(jsonText)) {
                is AppResult.Success -> _events.emit("Восстановлено предметов: ${res.value}")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
        }
    }

    private fun refreshMaskedKeys() {
        viewModelScope.launch {
            val map = ProviderType.entries.filter { !it.isLocal }.associateWith { p ->
                llmSettingsRepository.getMaskedApiKey(p)
            }
            maskedKeys.value = map
        }
    }

    fun connectTelegram(apiIdRaw: String, apiHash: String) {
        val apiId = apiIdRaw.trim().toIntOrNull()
        if (apiId == null || apiId <= 0) {
            viewModelScope.launch { _events.emit("API ID должен быть числом (с my.telegram.org)") }
            return
        }
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.saveCredentialsAndStart(apiId, apiHash)) {
                is AppResult.Success -> {
                    hasTelegramApiHash.value = true
                    _events.emit("Клиент Telegram запущен")
                }
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun submitTelegramPhone(phone: String) {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.submitPhone(phone)) {
                is AppResult.Success -> _events.emit("Запрос отправлен — проверьте чат «Telegram» или используйте QR")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun requestTelegramQrLogin() {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.requestQrLogin()) {
                is AppResult.Success -> _events.emit("QR-код запрошен")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun resendTelegramCode() {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.resendCode()) {
                is AppResult.Success -> _events.emit("Запрошена повторная отправка кода")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun submitTelegramCode(code: String) {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.submitCode(code)) {
                is AppResult.Success -> _events.emit("Код принят")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun submitTelegramPassword(password: String) {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.submitPassword(password)) {
                is AppResult.Success -> _events.emit("Вход выполнен")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun selectTelegramFolder(folderId: Int?, folderTitle: String) {
        viewModelScope.launch {
            telegramRepository.selectFolder(folderId, folderTitle)
            _events.emit("Учебная папка: ${folderTitle.ifBlank { "не выбрана" }}")
        }
    }

    fun updateTelegramLookbackDays(days: Int) {
        viewModelScope.launch {
            telegramRepository.updateLookbackDays(days)
        }
    }

    fun refreshTelegramFolders() {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.refreshFolders()) {
                is AppResult.Success -> _events.emit("Найдено папок: ${res.value.size}")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun setTelegramAutoApply(enabled: Boolean) {
        viewModelScope.launch {
            telegramRepository.setAutoApplyUpdates(enabled)
        }
    }

    fun setTelegramStreamBinding(streamKey: String, subjectId: String?) {
        viewModelScope.launch {
            telegramRepository.setStreamBinding(streamKey, subjectId)
        }
    }

    fun refreshTelegramStreams() {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.loadFolderStreams()) {
                is AppResult.Success -> _events.emit("Найдено чатов и топиков: ${res.value.size}")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun autoBindTelegramStreams() {
        viewModelScope.launch {
            isTelegramBusy.value = true
            when (val res = telegramRepository.autoBindStreams(uiState.value.subjects)) {
                is AppResult.Success -> _events.emit("Авто-подвязано чатов: ${res.value}")
                is AppResult.Failure -> _events.emit(res.error.message)
            }
            isTelegramBusy.value = false
        }
    }

    fun syncTelegramNow(resetWatermarks: Boolean = false) {
        if (isTelegramBusy.value) return
        viewModelScope.launch {
            isTelegramBusy.value = true
            try {
                val msg = aiJobTracker.runWithKeepAlive(
                    label = "Синхронизация Telegram",
                    notifyTitle = "OmniTerm · Telegram синхронизирован",
                    summarize = { it },
                ) {
                    when (val res = telegramRepository.syncSelectedFolder(resetWatermarks)) {
                        is AppResult.Success -> {
                            val r = res.value
                            val parsed = r.parseResult
                            when {
                                r.autoAppliedCount > 0 ->
                                    "ТГ «${r.folderTitle}»: применено ${r.autoAppliedCount} обновлений (чатов ${r.chatsScanned}, топиков ${r.topicsScanned})"
                                parsed == null || parsed.proposals.isEmpty() ->
                                    "Папка «${r.folderTitle}»: чатов ${r.chatsScanned}, топиков ${r.topicsScanned} — новых важных сообщений нет"
                                else -> {
                                    sharedInboxHolder.publishTelegramResult(r)
                                    "ТГ «${r.folderTitle}»: найдено ${parsed.proposals.size} обновлений"
                                }
                            }
                        }
                        is AppResult.Failure -> res.error.message
                    }
                }
                if (msg.isNotBlank()) _events.emit(msg)
            } finally {
                isTelegramBusy.value = false
            }
        }
    }

    fun disconnectTelegram() {
        viewModelScope.launch {
            isTelegramBusy.value = true
            telegramRepository.logoutAndDisconnect()
            hasTelegramApiHash.value = false
            isTelegramBusy.value = false
            _events.emit("Telegram отключён")
        }
    }

    private data class PersistedPart(
        val profile: StudentProfile,
        val subjects: List<Subject>,
        val config: LlmProviderConfig,
        val usage: List<TokenUsageRecord>,
        val logs: List<DiagnosticLogEntry>,
    )

    private data class AiPart(
        val keys: Map<ProviderType, String>,
        val models: List<String>,
        val aiStatus: LlmAvailability,
        val dlBytes: Long?,
        val ping: String?,
    )

    private data class StatusPart(
        val balances: Map<ProviderType, ProviderBalanceState>,
        val pinging: Boolean,
        val fetching: Boolean,
        val aiJob: AiJobState,
    )

    private data class TelegramPart(
        val status: TelegramStatus,
        val config: TelegramConfig,
        val hasHash: Boolean,
        val busy: Boolean,
    )
}
