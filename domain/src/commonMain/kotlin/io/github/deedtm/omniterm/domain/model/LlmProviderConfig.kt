package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModels: List<String>,
    val isLocal: Boolean,
) {
    AICORE_LOCAL(
        displayName = "Pixel AICore (Gemini Nano)",
        defaultBaseUrl = "aicore://local",
        defaultModels = listOf("gemini-nano"),
        isLocal = true,
    ),
    DEEPSEEK(
        displayName = "DeepSeek API",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModels = listOf("deepseek-flash", "deepseek-v4-pro"),
        isLocal = false,
    ),
    CUSTOM_OPENAI(
        displayName = "Custom OpenAI-compatible",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModels = emptyList(),
        isLocal = false,
    ),
}

sealed interface ProviderBalanceState {
    data object Idle : ProviderBalanceState
    data object Loading : ProviderBalanceState
    data object MissingKey : ProviderBalanceState
    data class Available(
        val formattedBalance: String,
        val details: String = "",
        val isLowOrEmpty: Boolean = false,
        val checkedAtEpochMs: Long = 0L,
    ) : ProviderBalanceState
    data class Unsupported(val reason: String) : ProviderBalanceState
    data class Error(val message: String) : ProviderBalanceState
}

@Serializable
data class LlmProviderConfig(
    val activeProvider: ProviderType = ProviderType.DEEPSEEK,
    val selectedModelByProvider: Map<ProviderType, String> = mapOf(
        ProviderType.AICORE_LOCAL to "gemini-nano",
        ProviderType.DEEPSEEK to "deepseek-flash",
        ProviderType.CUSTOM_OPENAI to "",
    ),
    val customBaseUrl: String = "https://api.openai.com/v1",
    val hybridUseLocalForNormalization: Boolean = false,
    val requirePreFlightConfirm: Boolean = false,
    val autoBackgroundSheetSync: Boolean = true,
    val syncIntervalHours: Int = 12,
    val syncOnlyOnWifi: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val deadlineRemindersEnabled: Boolean = true,
    val telegramDigestNotificationsEnabled: Boolean = true,
) {
    fun activeModel(): String {
        return selectedModelByProvider[activeProvider]?.takeIf { it.isNotBlank() }
            ?: activeProvider.defaultModels.firstOrNull().orEmpty()
    }
}

@Serializable
data class TokenUsageRecord(
    val id: String,
    val timestampEpochMs: Long,
    val providerId: String,
    val modelId: String,
    val operation: String,
    val promptTokens: Int,
    val cachedPromptTokens: Int,
    val completionTokens: Int,
    val estimatedCostUsd: Double,
)

data class AiPlanPreview(
    val provider: ProviderType,
    val modelId: String,
    val dossierHash: String,
    val isCacheHit: Boolean,
    val isAnonymized: Boolean,
    val changedSubjectNames: List<String>,
    val estimatedPromptTokens: Int,
    val estimatedCostUsd: Double,
    val subjectCount: Int,
)

@Serializable
data class ImportedScheduleSubject(
    val name: String,
    val weeklyClassHours: Float,
    val classDaysOfWeek: List<Int> = emptyList(),
)

@Serializable
data class WorkspaceBackup(
    val schemaVersion: Int = 4,
    val exportedAtEpochMs: Long,
    val profile: StudentProfile,
    val subjects: List<Subject>,
    val sources: List<DataSource>,
    val checklistItems: List<StudyChecklistItem>,
    val metrics: List<SubjectMetric> = emptyList(),
    val metricHistory: List<MetricHistoryPoint> = emptyList(),
    val studyInfoNotes: List<StudyInfoNote> = emptyList(),
    val subjectMemories: List<SubjectMemoryEntry> = emptyList(),
)
