package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class CourseImportance(val labelRu: String, val multiplier: Float) {
    CRITICAL("Важный", 1.25f),
    NORMAL("Обычный", 1.0f),
    ELECTIVE("Побочный", 0.75f),
}

@Serializable
enum class CheatabilityLevel(val labelRu: String, val loadMultiplier: Float) {
    NONE("Не списать", 1.15f),
    LOW("Сложно", 1.0f),
    MEDIUM("Средне", 0.85f),
    HIGH("Легко", 0.70f),
}

/**
 * High-level course lifecycle state separated from daily urgency temperature.
 */
@Serializable
enum class CourseLifecycleStatus(val labelRu: String) {
    ACTIVE("Идёт"),
    RELAXED("Спокойный режим"),
    COMPLETED("Сдан"),
}

/**
 * Simple 3-level calm urgency status shown on Dashboard and Subject screens.
 */
@Serializable
enum class CourseTemperature(val labelRu: String, val severityRank: Int) {
    BURNING("Срочно", 0),
    ATTENTION("Скоро", 1),
    CALM("Спокойно", 2);

    companion object {
        fun parseOrNull(raw: String?): CourseTemperature? {
            val norm = raw.orEmpty().trim().uppercase()
            return when {
                norm.contains("BURN") || norm.contains("CRIT") || norm.contains("ГОР") || norm.contains("СРОЧ") -> BURNING
                norm.contains("ATTEN") || norm.contains("WARN") || norm.contains("ВНИМ") || norm.contains("СКОР") || norm.contains("BEHIND") -> ATTENTION
                norm.contains("CALM") || norm.contains("OK") || norm.contains("СПОК") || norm.contains("AHEAD") || norm.contains("TRACK") -> CALM
                else -> null
            }
        }
    }
}

@Serializable
enum class SubjectFactKind(val labelRu: String) {
    ORAL_UPDATE("Устно"),
    ONE_OFF_RESULT("Разовая таблица"),
    STATUS_NOTE("Статус"),
}

/**
 * Ephemeral live context captured from class, Telegram messages, or one-off score tables.
 */
@Serializable
data class SubjectFact(
    val id: String,
    val kind: SubjectFactKind = SubjectFactKind.ORAL_UPDATE,
    val title: String,
    val summary: String = "",
    val createdAtEpochMs: Long = 0L,
    val resolved: Boolean = false,
)

/**
 * User-defined academic rules ("правила игры") and live context for a course.
 */
@Serializable
data class AcademicRules(
    val importance: CourseImportance = CourseImportance.NORMAL,
    val assessmentFormat: AssessmentFormat = AssessmentFormat.GRADED,
    val checkingFormat: String = "",
    val gradingSystem: String = "",
    val passThreshold: String = "",
    val teacherStrictness: Int = 3,
    val cheatability: CheatabilityLevel = CheatabilityLevel.LOW,
    val cheatabilityNotes: String = "",
    val freeformNotes: String = "",
    val blueprint: CourseBlueprint? = null,
    val manualTemperature: CourseTemperature? = null,
    val activeFacts: List<SubjectFact> = emptyList(),
    val iconKey: String? = null,
    val lifecycleStatus: CourseLifecycleStatus = CourseLifecycleStatus.ACTIVE,
    val finalResultLabel: String = "",
    val filterByAcademicGroup: Boolean = true,
    val customCohortMarker: String = "",
    val dismissedSheetTaskTitles: List<String> = emptyList(),
)

@Serializable
data class Subject(
    val id: String,
    val name: String,
    val colorHex: Long = 0xFF4F46E5,
    val targetGrade: String = "A",
    val examEpochDay: Long? = null,
    val weeklyClassHours: Float = 0f,
    val submissionDaysOfWeek: List<Int> = emptyList(),
    val rules: AcademicRules = AcademicRules(),
    val archived: Boolean = false,
) {
    val isCompleted: Boolean
        get() = archived || rules.lifecycleStatus == CourseLifecycleStatus.COMPLETED
    val effectiveAssessmentFormat: AssessmentFormat
        get() = when {
            rules.blueprint?.assessmentFormat == AssessmentFormat.PASS_FAIL -> AssessmentFormat.PASS_FAIL
            rules.assessmentFormat == AssessmentFormat.PASS_FAIL -> AssessmentFormat.PASS_FAIL
            targetGrade.contains("зач", ignoreCase = true) ||
                targetGrade.equals("pass", ignoreCase = true) -> AssessmentFormat.PASS_FAIL
            else -> AssessmentFormat.GRADED
        }

    val displayTargetLabel: String
        get() = if (effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) "Зачёт" else targetGrade
}
