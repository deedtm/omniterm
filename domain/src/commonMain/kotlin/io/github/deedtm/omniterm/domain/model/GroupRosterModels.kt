package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

/**
 * Strictly LOCAL-ONLY peer standings extracted from a Google Sheet.
 * Never included in CanonicalSubjectState, cloud LLM prompts, or JSON backups.
 */
@Serializable
data class GroupPeerEntry(
    val rank: Int,
    val displayName: String,
    val anonymizedLabel: String,
    val isCurrentUser: Boolean,
    val totalScore: Double? = null,
    val gradeLabel: String = "",
    val admissionStatus: String = "",
    val completedTasksCount: Int = 0,
    val totalTasksCount: Int = 0,
    val overallColorHex: String? = null,
)

@Serializable
data class ScoreHistogramBucket(
    val rangeLabel: String,
    val minInclusive: Double,
    val maxExclusive: Double,
    val count: Int,
    val containsCurrentUser: Boolean,
)

@Serializable
data class GroupRosterSnapshot(
    val sourceId: String,
    val subjectId: String,
    val sourceTitle: String,
    val groupCode: String,
    val maxScore: Double? = null,
    val meanScore: Double? = null,
    val medianScore: Double? = null,
    val p25: Double? = null,
    val p75: Double? = null,
    val currentUserRank: Int? = null,
    val rankedCount: Int = 0,
    val peers: List<GroupPeerEntry> = emptyList(),
    val histogram: List<ScoreHistogramBucket> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
)
