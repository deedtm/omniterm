package io.github.deedtm.omniterm.presentation.debug

import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AppUpdateInfo
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DebugInboxPreview(
    val open: Boolean = true,
    val rawText: String = "",
    val isDictatingSpeech: Boolean = false,
    val livePartialSpeech: String = "",
    val isRecordingAudio: Boolean = false,
    val recordingSeconds: Int = 0,
    val voiceStatusHint: String? = null,
    val attachments: List<InboxAttachment> = emptyList(),
    val parseError: String? = null,
    val isParsing: Boolean = false,
    val autoApply: Boolean = false,
    val parseResult: InboxParseResult? = null,
)

data class DebugOnboardingPreview(
    val step: Int = 0,
    val fullName: String? = null,
    val groupCode: String? = null,
    val scheduleUrl: String? = null,
    val isImportingSchedule: Boolean? = null,
    val importMessage: String? = null,
    val importedSubjectNames: List<String>? = null,
    val aiCoreStatus: LlmAvailability? = null,
    val downloadProgressBytes: Long? = null,
    val selectedProvider: ProviderType? = null,
)

data class DebugSettingsPreview(
    val expandProfile: Boolean? = null,
    val expandAi: Boolean? = null,
    val expandTelegram: Boolean? = null,
    val expandNotifications: Boolean? = null,
    val expandDiagnostics: Boolean? = null,
    val activeProvider: ProviderType? = null,
    val aiCoreStatus: LlmAvailability? = null,
    val aiCoreDownloadBytes: Long? = null,
    val pingStatus: String? = null,
    val balanceState: ProviderBalanceState? = null,
    val maskedKey: String? = null,
    val fetchedModels: List<String>? = null,
    val telegramStatus: TelegramStatus? = null,
    val telegramFolderId: Int? = null,
    val telegramFolderTitle: String? = null,
    val telegramChatBindings: Map<String, String>? = null,
    val telegramCachedStreams: List<TelegramChatStream>? = null,
    val isTelegramBusy: Boolean? = null,
    val openTelegramBindingsDialog: Boolean? = null,
    val openTelegramStreamPickerKey: String? = null,
    val hasNotificationPermission: Boolean? = null,
    val notificationsEnabled: Boolean? = null,
    val latestUpdateInfo: AppUpdateInfo? = null,
    val emptyDiagnosticLogs: Boolean? = null,
    val openLogsDialog: Boolean? = null,
    val openModelPickerSheet: Boolean? = null,
    val openReportDialog: Boolean? = null,
    val openUpdateDialog: Boolean? = null,
    val forceMissingKey: Boolean? = null,
)

data class DebugSubjectTelegramPreview(
    val streams: List<TelegramChatStream> = emptyList(),
    val bindings: Map<String, String> = emptyMap(),
    val openBindDialog: Boolean = false,
)

data class DebugUiPreviewOverrides(
    val availableUpdate: AppUpdateInfo? = null,
    val aiJobState: AiJobState? = null,
    val snackbarMessage: String? = null,
    val inboxPreview: DebugInboxPreview? = null,
    val onboardingPreview: DebugOnboardingPreview? = null,
    val settingsPreview: DebugSettingsPreview? = null,
    val subjectDetailTelegramPreview: DebugSubjectTelegramPreview? = null,
    val widgetShowcaseMode: String? = null,
)

/**
 * Read-only in Release (never populated outside BuildConfig.DEBUG deep-links in MainActivity).
 * Lets automated Waydroid screenshot verification render every transient, hardware-gated,
 * and network-gated state using the real production composables.
 */
object DebugUiPreviewBridge {
    private val _overrides = MutableStateFlow<DebugUiPreviewOverrides?>(null)
    val overrides: StateFlow<DebugUiPreviewOverrides?> = _overrides.asStateFlow()

    fun set(overrides: DebugUiPreviewOverrides?) {
        _overrides.value = overrides
    }

    fun clear() {
        _overrides.value = null
    }
}
