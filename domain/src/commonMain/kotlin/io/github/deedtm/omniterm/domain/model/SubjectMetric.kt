package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PaceStatus(val labelRu: String) {
    CLEARED("Готово"),
    ON_TRACK("В темпе"),
    ACCELERATE("Ускориться"),
    CRITICAL("Не в темпе"),
    UNKNOWN("Нет срока"),
}

@Serializable
data class MetricHistoryPoint(
    val metricId: String,
    val epochDay: Long,
    val effectiveNumeric: Double,
    val recordedAtEpochMs: Long = 0L,
)

@Serializable
data class MetricPaceForecast(
    val metricId: String,
    val requiredPerWeek: Double? = null,
    val observedPerWeek: Double? = null,
    val weeksLeft: Double? = null,
    val status: PaceStatus = PaceStatus.UNKNOWN,
)

/**
 * Flexible per-subject progress metric supporting numeric points, oral/manual adjustments,
 * hard pass barriers, trajectory pace forecasting, and optional auto-sync from Google Sheets.
 */
@Serializable
data class SubjectMetric(
    val id: String,
    val subjectId: String,
    val title: String,
    val currentNumeric: Double? = null,
    val manualAdjustment: Double = 0.0,
    val targetNumeric: Double? = null,
    val maxNumeric: Double? = null,
    val currentText: String = "",
    val unit: String = "баллов",
    val isHardBarrier: Boolean = false,
    val deadlineEpochDay: Long? = null,
    val maxWeeklyRate: Double? = null,
    val linkedSourceId: String? = null,
    val linkedColumnHeader: String? = null,
    val updatedAtEpochMs: Long = 0L,
) {
    val effectiveNumeric: Double?
        get() = currentNumeric?.let { it + manualAdjustment }
            ?: if (manualAdjustment != 0.0) manualAdjustment else null

    /**
     * Mid-semester values below [targetNumeric] are evaluated via pace forecasting in
     * DeterministicPriorityEngine; static [isBarrierBreached] triggers only on explicit
     * failure statuses. Use [isBarrierBreachedAt] when an explicit deadline is available.
     */
    val isBarrierBreached: Boolean
        get() = isBarrierBreachedAt(todayEpochDay = null)

    fun isBarrierBreachedAt(todayEpochDay: Long?): Boolean {
        if (!isHardBarrier) return false
        val text = currentText.lowercase()
        if (text.contains("незач") || text.contains("недоп") || text.contains("долг") || text.contains("fail")) {
            return true
        }
        val effective = effectiveNumeric
        val target = targetNumeric
        if (todayEpochDay != null && deadlineEpochDay != null && todayEpochDay >= deadlineEpochDay) {
            if (target != null && (effective == null || effective + 1e-6 < target)) {
                return true
            }
        }
        return false
    }
}
