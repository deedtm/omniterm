package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SubjectHealth(val labelRu: String) {
    CRITICAL("Срочно"),
    BEHIND("Скоро"),
    ON_TRACK("В темпе"),
    AHEAD("Опережение"),
    COMPLETED("Сдан"),
}

/**
 * Output of the zero-token local deterministic priority engine.
 */
@Serializable
data class DeterministicSubjectScore(
    val subjectId: String,
    val subjectName: String,
    val urgencyScore: Int,
    val healthBadge: SubjectHealth,
    val focusSharePercent: Int,
    val primaryGradeSummary: CanonicalGradeSummary? = null,
    val metricForecasts: Map<String, MetricPaceForecast> = emptyMap(),
    val weakSpots: List<String> = emptyList(),
    val strongSpots: List<String> = emptyList(),
    val reasons: List<String> = emptyList(),
)
