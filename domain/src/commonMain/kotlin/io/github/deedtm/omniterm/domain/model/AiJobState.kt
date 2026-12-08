package io.github.deedtm.omniterm.domain.model

enum class AiJobKind {
    PLAN_GENERATION,
    SHEET_SCHEMA_INFERENCE,
    MATERIAL_NORMALIZATION,
    COURSE_BLUEPRINT_COMPILE,
    INBOX_PARSE,
    TELEGRAM_SYNC,
    CONNECTION_PING,
}

/**
 * Shared live execution state for single-flight AI jobs across all screens.
 */
sealed interface AiJobState {
    data object Idle : AiJobState

    data class Running(
        val jobId: String,
        val kind: AiJobKind,
        val label: String,
        val provider: ProviderType,
        val modelId: String,
        val startedAtEpochMs: Long,
        val estimatedDurationMs: Long,
        val detail: String = "",
    ) : AiJobState

    data class Completed(
        val jobId: String,
        val kind: AiJobKind,
        val label: String,
        val durationMs: Long,
        val summary: String,
        val finishedAtEpochMs: Long,
    ) : AiJobState

    data class Failed(
        val jobId: String,
        val kind: AiJobKind,
        val label: String,
        val errorMessage: String,
        val durationMs: Long,
        val finishedAtEpochMs: Long,
    ) : AiJobState
}
