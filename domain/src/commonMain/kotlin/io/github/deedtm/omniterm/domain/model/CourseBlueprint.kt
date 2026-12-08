package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AssessmentFormat(val labelRu: String) {
    GRADED("Оценка"),
    PASS_FAIL("Зачёт"),
}

@Serializable
enum class CourseScoringMode(val labelRu: String) {
    NUMERIC("Баллы"),
    COLOR("Цвет ячеек"),
    EXAM_ONLY("Экзамен / зачёт"),
}

@Serializable
enum class TaskRetakePolicy(val labelRu: String) {
    UNKNOWN("Авто"),
    ONE_SHOT("Разовая сдача"),
    RETAKEABLE("Можно досдать"),
    CONTINUOUS_POOL("Набор задач"),
}

/**
 * Curated, non-overlapping widgets for a subject Overview screen.
 * Each widget renders only when relevant to the specific course's mechanics.
 */
@Serializable
enum class CourseWidgetType(val defaultTitleRu: String) {
    STATUS("Состояние курса"),
    PACE_BARRIERS("Темп и барьеры"),
    OPEN_TASKS("К сдаче"),
    UPCOMING_EVENTS("Ближайшие работы"),
}

@Serializable
data class CourseWidgetConfig(
    val type: CourseWidgetType,
    val visible: Boolean = true,
    val showPeerComparison: Boolean = true,
)

@Serializable
enum class TrackerExtractionMode {
    COLUMN_VALUE,
    COUNT_COMPLETED_COLUMNS,
    SUM_COLUMNS,
    MANUAL_ONLY,
}

@Serializable
data class AutoTrackerSpec(
    val id: String,
    val title: String,
    val unit: String = "баллов",
    val targetNumeric: Double? = null,
    val maxNumeric: Double? = null,
    val isHardBarrier: Boolean = false,
    val maxWeeklyRate: Double? = null,
    val deadlineIsoDate: String? = null,
    val sourceId: String? = null,
    val mode: TrackerExtractionMode = TrackerExtractionMode.COLUMN_VALUE,
    val columnIndex: Int? = null,
    val columnHeaderHint: String? = null,
    val columnIndices: List<Int> = emptyList(),
    val tabName: String? = null,
)

@Serializable
data class CourseUrgencyPolicy(
    val defaultTaskPolicy: TaskRetakePolicy = TaskRetakePolicy.UNKNOWN,
    val trackPeerComparison: Boolean = true,
    val trackColorHealth: Boolean = false,
    val trackLaggingTasks: Boolean = true,
    val ignoreMidSemesterFailGrades: Boolean = true,
)

/**
 * Compile-once adaptive course passport produced by catalog-grounded AI setup
 * (or synthesized deterministically before AI compilation).
 * Routine syncs execute locally with 0 LLM tokens using verified column/tab bindings.
 */
@Serializable
data class CourseBlueprint(
    val version: Int = 2,
    val generatedAtEpochMs: Long = 0L,
    val generatedBy: String = "HEURISTIC",
    val assessmentFormat: AssessmentFormat = AssessmentFormat.GRADED,
    val scoringMode: CourseScoringMode = CourseScoringMode.NUMERIC,
    val passThresholdScore: Double? = null,
    val targetThresholdScore: Double? = null,
    val gradingSummary: String = "",
    val urgencyPolicy: CourseUrgencyPolicy = CourseUrgencyPolicy(),
    val widgets: List<CourseWidgetConfig> = emptyList(),
    val autoTrackers: List<AutoTrackerSpec> = emptyList(),
    val upcomingEvents: List<ExtractedSheetEvent> = emptyList(),
)

@Serializable
data class BatchBlueprintCompileReport(
    val totalEligible: Int,
    val succeeded: Int,
    val failed: Int,
    val skipped: Int,
    val details: List<String> = emptyList(),
)
