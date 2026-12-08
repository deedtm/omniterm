package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SubjectAllocation(
    val subjectName: String = "",
    val sharePercent: Int = 0,
    val weeklyHours: Float = 0f,
    val priorityRank: Int = 1,
    val statusNote: String = "",
    val temperature: String = "",
) {
    fun resolvedTemperature(): CourseTemperature? = CourseTemperature.parseOrNull(temperature)
}

@Serializable
data class PlannedAction(
    val subjectName: String = "",
    val taskTitle: String = "",
    val effort: String = "M",
    val estimatedHours: Float = 0f,
    val priority: String = "HIGH",
    val rationale: String = "",
    val dueHint: String = "",
)

@Serializable
data class AiStudyPlan(
    val id: String,
    val generatedAtEpochMs: Long,
    val providerId: String,
    val modelId: String,
    val dossierHash: String,
    val executiveSummary: String,
    val allocations: List<SubjectAllocation> = emptyList(),
    val prioritizedTasks: List<PlannedAction> = emptyList(),
    val weakSpots: List<String> = emptyList(),
    val strongSpots: List<String> = emptyList(),
    val tacticalAdvice: List<String> = emptyList(),
    val promptTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val completionTokens: Int = 0,
    val estimatedCostUsd: Double = 0.0,
)
