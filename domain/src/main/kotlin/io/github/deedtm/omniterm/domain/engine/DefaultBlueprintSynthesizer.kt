package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseScoringMode
import io.github.deedtm.omniterm.domain.model.CourseUrgencyPolicy
import io.github.deedtm.omniterm.domain.model.CourseWidgetConfig
import io.github.deedtm.omniterm.domain.model.CourseWidgetType
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy

/**
 * Resolves the active [CourseBlueprint] for a subject: returns the AI-compiled v2 blueprint when present
 * (migrating legacy v1 blueprints gracefully), or deterministically synthesizes a clean, minimal widget
 * layout from currently available course data so subjects never show empty or useless cards.
 */
object DefaultBlueprintSynthesizer {

    fun resolve(
        subject: Subject?,
        grades: List<CanonicalGradeSummary>,
        metrics: List<SubjectMetric>,
        checklist: List<StudyChecklistItem>,
    ): CourseBlueprint {
        val compiled = subject?.rules?.blueprint
        val inferredScoringMode = inferScoringMode(grades)

        if (compiled != null) {
            val resolvedScoring = if (compiled.version >= 2) {
                compiled.scoringMode
            } else {
                when {
                    compiled.urgencyPolicy.trackColorHealth || grades.any { it.usesColorBasedGrading } -> CourseScoringMode.COLOR
                    grades.none { it.syllabusRowsSummary.isEmpty() && (it.studentScore != null || it.groupPeerCount > 0 || it.gradeLabel.isNotBlank()) } ->
                        CourseScoringMode.EXAM_ONLY
                    else -> CourseScoringMode.NUMERIC
                }
            }
            val resolvedWidgets = if (compiled.widgets.isNotEmpty()) {
                compiled.widgets
            } else {
                synthesizeWidgets(
                    policy = compiled.urgencyPolicy,
                    grades = grades,
                    metrics = metrics,
                    checklist = checklist,
                    scoringMode = resolvedScoring,
                )
            }
            return compiled.copy(
                version = 2,
                scoringMode = resolvedScoring,
                widgets = resolvedWidgets,
            )
        }

        val format = subject?.effectiveAssessmentFormat ?: AssessmentFormat.GRADED
        val policy = CourseUrgencyPolicy(
            trackColorHealth = inferredScoringMode == CourseScoringMode.COLOR,
            trackPeerComparison = inferredScoringMode == CourseScoringMode.NUMERIC,
        )
        val widgets = synthesizeWidgets(
            policy = policy,
            grades = grades,
            metrics = metrics,
            checklist = checklist,
            scoringMode = inferredScoringMode,
        )

        val summary = buildString {
            subject?.rules?.passThreshold?.takeIf { it.isNotBlank() }?.let { append("Порог: $it. ") }
            subject?.rules?.gradingSystem?.takeIf { it.isNotBlank() }?.let { append(it) }
            if (isEmpty()) {
                subject?.rules?.freeformNotes?.takeIf { it.isNotBlank() }?.let { append(it.take(160)) }
            }
        }.trim()

        return CourseBlueprint(
            version = 2,
            generatedBy = "HEURISTIC",
            assessmentFormat = format,
            scoringMode = inferredScoringMode,
            gradingSummary = summary,
            urgencyPolicy = policy,
            widgets = widgets,
        )
    }

    fun allWidgetsWithDefaults(current: List<CourseWidgetConfig>): List<CourseWidgetConfig> {
        val byType = current.associateBy { it.type }
        val ordered = mutableListOf<CourseWidgetConfig>()
        current.forEach { if (it.type in CourseWidgetType.entries) ordered.add(it) }
        CourseWidgetType.entries.forEach { widgetType ->
            if (widgetType !in byType) {
                ordered.add(
                    CourseWidgetConfig(
                        type = widgetType,
                        visible = widgetType == CourseWidgetType.STATUS,
                        showPeerComparison = true,
                    ),
                )
            }
        }
        return ordered
    }

    fun inferScoringMode(grades: List<CanonicalGradeSummary>): CourseScoringMode {
        val gradeTables = grades.filter { it.syllabusRowsSummary.isEmpty() }
        return when {
            gradeTables.any { it.usesColorBasedGrading } -> CourseScoringMode.COLOR
            gradeTables.any {
                it.studentScore != null || it.groupPeerCount > 0 || it.gradeLabel.isNotBlank() || it.matchedStudentDisplay.isNotBlank()
            } -> CourseScoringMode.NUMERIC
            else -> CourseScoringMode.EXAM_ONLY
        }
    }

    fun synthesizeWidgets(
        policy: CourseUrgencyPolicy,
        grades: List<CanonicalGradeSummary>,
        metrics: List<SubjectMetric>,
        checklist: List<StudyChecklistItem>,
        scoringMode: CourseScoringMode,
    ): List<CourseWidgetConfig> {
        val hasOpenTasks = policy.trackLaggingTasks && grades.any { g ->
            g.taskComparisons.any {
                it.isLaggingBehindGroup &&
                    !it.isExpired &&
                    it.retakePolicy != TaskRetakePolicy.CONTINUOUS_POOL
            }
        }
        val hasUpcomingEvents = checklist.any { it.dueEpochDay != null || it.sourceId == null }

        return listOf(
            CourseWidgetConfig(
                type = CourseWidgetType.STATUS,
                visible = true,
                showPeerComparison = policy.trackPeerComparison && scoringMode == CourseScoringMode.NUMERIC,
            ),
            CourseWidgetConfig(
                type = CourseWidgetType.PACE_BARRIERS,
                visible = metrics.isNotEmpty(),
            ),
            CourseWidgetConfig(
                type = CourseWidgetType.OPEN_TASKS,
                visible = hasOpenTasks,
            ),
            CourseWidgetConfig(
                type = CourseWidgetType.UPCOMING_EVENTS,
                visible = hasUpcomingEvents,
            ),
        )
    }
}
