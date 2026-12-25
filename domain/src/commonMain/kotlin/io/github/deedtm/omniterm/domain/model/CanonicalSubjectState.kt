package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class CanonicalTaskComparison(
    val taskTitle: String,
    val category: String = "",
    val studentRawValue: String,
    val studentNumericScore: Double? = null,
    val maxScore: Double? = null,
    val groupCompletionRate: Float = 0f,
    val groupMedianScore: Double? = null,
    val isLaggingBehindGroup: Boolean = false,
    val inferredDelayWeeks: Int? = null,
    val maxObservedDelayWeeks: Int? = null,
    val isExpired: Boolean = false,
    val cellColorHex: String? = null,
    val cellColorScore: Float? = null,
    val cellColorText: String = "",
    val retakePolicy: TaskRetakePolicy = TaskRetakePolicy.UNKNOWN,
)

@Serializable
data class SheetColumnOption(
    val columnIndex: Int,
    val colLetter: String,
    val header: String,
    val studentValuePreview: String = "",
    val tabName: String? = null,
)

@Serializable
data class CanonicalGradeSummary(
    val sourceId: String,
    val sourceTitle: String,
    val matchedStudentDisplay: String,
    val matchedGroup: String,
    val studentScore: Double? = null,
    val maxScore: Double? = null,
    val gradeLabel: String = "",
    val admissionStatus: String = "",
    val groupPeerCount: Int = 0,
    val groupMedian: Double? = null,
    val groupP25: Double? = null,
    val groupP75: Double? = null,
    val groupMax: Double? = null,
    val studentPercentile: Float? = null,
    val studentRank: Int? = null,
    val deltaFromMedian: Double? = null,
    val scoreDeltaSinceLastSync: Double? = null,
    val graderComments: List<String> = emptyList(),
    val taskComparisons: List<CanonicalTaskComparison> = emptyList(),
    val availableColumnHeaders: List<String> = emptyList(),
    val availableColumnOptions: List<SheetColumnOption> = emptyList(),
    val pinnedCellsSummary: String = "",
    val syllabusRowsSummary: List<String> = emptyList(),
    val extraTabsSummary: List<String> = emptyList(),
    val rawStudentRowDigest: String = "",
    val aiEvaluatedSliceHash: String = "",
    val aiSummaryNote: String = "",
    val overallColorHex: String? = null,
    val overallColorScore: Float? = null,
    val overallColorText: String = "",
    val usesColorBasedGrading: Boolean = false,
    val lastSyncedEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
data class CanonicalChecklistSummary(
    val total: Int = 0,
    val done: Int = 0,
    val inProgress: Int = 0,
    val overdue: Int = 0,
    val upcomingTitles: List<String> = emptyList(),
)

@Serializable
data class CanonicalMaterialIndex(
    val sourceId: String,
    val sourceTitle: String,
    val docKind: String,
    val pageCount: Int = 0,
    val topics: List<String> = emptyList(),
    val rulesExtracted: List<String> = emptyList(),
    val tocOutline: List<String> = emptyList(),
    val compactSummary: String = "",
    val normalizedBy: String = "DETERMINISTIC",
)

@Serializable
data class CanonicalDeadlineInfo(
    val title: String,
    val kind: TaskKind = TaskKind.OTHER,
    val daysUntilDue: Int? = null,
    val hasLatePenalty: Boolean = false,
    val maxLateWeeks: Int? = null,
)

/**
 * Unified canonical subject representation produced by deterministic + extract-once parsers.
 */
@Serializable
data class CanonicalSubjectState(
    val subjectId: String,
    val subjectName: String,
    val targetGrade: String,
    val examDaysRemaining: Int? = null,
    val termDaysRemaining: Int? = null,
    val daysUntilNextSubmission: Int? = null,
    val weeklyClassHours: Float = 0f,
    val gradeSummaries: List<CanonicalGradeSummary> = emptyList(),
    val metrics: List<SubjectMetric> = emptyList(),
    val metricHistory: List<MetricHistoryPoint> = emptyList(),
    val upcomingDeadlines: List<CanonicalDeadlineInfo> = emptyList(),
    val checklistSummary: CanonicalChecklistSummary = CanonicalChecklistSummary(),
    val materialSummaries: List<CanonicalMaterialIndex> = emptyList(),
    val memoryEntries: List<SubjectMemoryEntry> = emptyList(),
    val rules: AcademicRules = AcademicRules(),
) {
    val effectiveAssessmentFormat: AssessmentFormat
        get() = when {
            rules.blueprint?.assessmentFormat == AssessmentFormat.PASS_FAIL -> AssessmentFormat.PASS_FAIL
            rules.assessmentFormat == AssessmentFormat.PASS_FAIL -> AssessmentFormat.PASS_FAIL
            targetGrade.contains("зач", ignoreCase = true) ||
                targetGrade.equals("pass", ignoreCase = true) -> AssessmentFormat.PASS_FAIL
            else -> AssessmentFormat.GRADED
        }
}
