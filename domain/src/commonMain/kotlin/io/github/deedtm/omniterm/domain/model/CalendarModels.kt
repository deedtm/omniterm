package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class CalendarEventKind(val labelRu: String) {
    EXAM("Экзамен / зачёт"),
    DEADLINE("Дедлайн"),
    BARRIER("Барьер"),
    SUBMISSION_WINDOW("Окно сдачи"),
}

@Serializable
enum class OverloadLevel(val labelRu: String) {
    LIGHT("Спокойно"),
    MODERATE("Умеренно"),
    HEAVY("Плотно"),
    OVERLOAD("Перегруз"),
}

@Serializable
data class CalendarScheduleItem(
    val stableId: String,
    val subjectId: String,
    val subjectName: String,
    val subjectColorHex: Long,
    val title: String,
    val kind: CalendarEventKind,
    val epochDay: Long,
    val weight: Double = 2.0,
    val hasLatePenalty: Boolean = false,
    val isDone: Boolean = false,
    val detail: String = "",
)

@Serializable
data class DayScheduleBucket(
    val epochDay: Long,
    val isoDayOfWeek: Int,
    val items: List<CalendarScheduleItem> = emptyList(),
    val totalWeight: Double = 0.0,
) {
    val actionableCount: Int
        get() = items.count { it.kind != CalendarEventKind.SUBMISSION_WINDOW && !it.isDone }

    val isOverloaded: Boolean
        get() = actionableCount >= 3 || items.any { it.kind == CalendarEventKind.EXAM && actionableCount >= 2 }
}

@Serializable
data class WeekOverloadSummary(
    val weekStartEpochDay: Long,
    val weekEndEpochDay: Long,
    val days: List<DayScheduleBucket>,
    val actionableCount: Int,
    val totalWeight: Double,
    val level: OverloadLevel,
    val peakDayEpochDay: Long? = null,
    val warningNote: String? = null,
)
