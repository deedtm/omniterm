package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

/**
 * Daily canonical grade snapshot point powering score & percentile history charts.
 */
@Serializable
data class GradeHistoryPoint(
    val sourceId: String,
    val subjectId: String,
    val epochDay: Long,
    val studentScore: Double? = null,
    val maxScore: Double? = null,
    val groupMedian: Double? = null,
    val groupP25: Double? = null,
    val groupP75: Double? = null,
    val studentPercentile: Float? = null,
    val gradeLabel: String = "",
    val recordedAtEpochMs: Long = 0L,
)
