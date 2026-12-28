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

/**
 * Single-page cross-subject summary row for the current user's own results.
 * Peer-derived metrics (rank/median/delta) are strictly local-only.
 */
@Serializable
data class SubjectPersonalResultRow(
    val subjectId: String,
    val subjectName: String,
    val colorHex: Long,
    val isCompleted: Boolean,
    val finalResultLabel: String = "",
    val score: Double? = null,
    val maxScore: Double? = null,
    val gradeLabel: String = "",
    val admissionStatus: String = "",
    val groupMedian: Double? = null,
    val deltaFromMedian: Double? = null,
    val groupMax: Double? = null,
    val rank: Int? = null,
    val rankedCount: Int = 0,
    val percentile: Float? = null,
    val roster: GroupRosterSnapshot? = null,
)

@Serializable
data class PeerSubjectScore(
    val subjectId: String,
    val subjectName: String,
    val score: Double? = null,
    val maxScore: Double? = null,
    val gradeLabel: String = "",
    val rank: Int = 0,
    val rankedCount: Int = 0,
    val percentile: Float? = null,
    val currentUserScore: Double? = null,
    val currentUserRank: Int? = null,
    val deltaVsCurrentUser: Double? = null,
)

@Serializable
data class AggregatedGroupPeer(
    val peerKey: String,
    val overallRank: Int,
    val displayName: String,
    val anonymizedLabel: String,
    val isCurrentUser: Boolean,
    val subjectsCoveredCount: Int,
    val totalGroupSubjectsCount: Int,
    val averagePercentile: Float,
    val averageRank: Float? = null,
    val subjectScores: List<PeerSubjectScore> = emptyList(),
)

/**
 * Strictly LOCAL-ONLY cross-subject overview for the "Итоги и группа" view.
 */
@Serializable
data class GroupSemesterOverview(
    val groupCode: String = "",
    val personalResults: List<SubjectPersonalResultRow> = emptyList(),
    val rankedPeers: List<AggregatedGroupPeer> = emptyList(),
    val rostersBySubject: List<GroupRosterSnapshot> = emptyList(),
    val subjectNamesById: Map<String, String> = emptyMap(),
    val currentUserOverallRank: Int? = null,
    val totalRankedPeers: Int = 0,
    val currentUserAveragePercentile: Float? = null,
    val subjectsAboveMedianCount: Int = 0,
    val subjectsWithMedianCount: Int = 0,
    val subjectsWithGroupDataCount: Int = 0,
)
