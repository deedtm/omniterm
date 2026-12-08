package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class DiagnosticLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
}

@Serializable
data class DiagnosticLogEntry(
    val id: String,
    val timestampEpochMs: Long,
    val level: DiagnosticLevel,
    val tag: String,
    val message: String,
    val details: String? = null,
)
