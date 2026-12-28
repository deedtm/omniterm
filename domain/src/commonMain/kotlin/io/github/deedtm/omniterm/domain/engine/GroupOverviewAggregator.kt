package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.domain.model.AggregatedGroupPeer
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.GroupPeerEntry
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.GroupSemesterOverview
import io.github.deedtm.omniterm.domain.model.PeerSubjectScore
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectPersonalResultRow
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Strictly LOCAL-ONLY cross-subject results & group standings aggregator.
 * Combines every subject's latest grade summary and group roster into a single
 * semester overview with normalized percentile ranking and head-to-head peer diffs.
 */
object GroupOverviewAggregator {

    private class PeerCluster(
        val key: String,
        var displayName: String,
        var isCurrentUser: Boolean,
        val scoresBySubject: LinkedHashMap<String, PeerSubjectScore> = linkedMapOf(),
    )

    /**
     * Recomputes standard competition ranks (`1, 1, 3`) over a [GroupRosterSnapshot] so cached
     * Room snapshots immediately reflect competition ranking even before the next Google Sheet sync.
     */
    fun normalizeRosterDenseRanks(roster: GroupRosterSnapshot): GroupRosterSnapshot {
        if (roster.peers.isEmpty()) return roster
        val sortedPeers = roster.peers.sortedWith(
            compareByDescending<GroupPeerEntry> { it.totalScore != null }
                .thenByDescending { it.totalScore ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { it.completedTasksCount }
                .thenBy { it.displayName.lowercase() },
        )
        var currentRank = 0
        var scoredCount = 0
        var prevScore: Double? = null
        val updatedPeers = sortedPeers.map { peer ->
            val score = peer.totalScore
            val rank = if (score != null) {
                scoredCount += 1
                val prev = prevScore
                if (prev == null || abs(score - prev) > 0.001) {
                    currentRank = scoredCount
                }
                prevScore = score
                currentRank
            } else {
                0
            }
            peer.copy(rank = rank)
        }
        val myRank = updatedPeers.firstOrNull { it.isCurrentUser && it.rank > 0 }?.rank
        return roster.copy(
            peers = updatedPeers,
            currentUserRank = myRank,
        )
    }

    fun aggregate(
        subjects: List<Subject>,
        gradeSummaries: List<CanonicalGradeSummary>,
        rosters: List<GroupRosterSnapshot>,
        userGroupCode: String = "",
    ): GroupSemesterOverview {
        val visibleSubjects = subjects.filter { !it.archived }
        if (visibleSubjects.isEmpty()) {
            return GroupSemesterOverview(groupCode = userGroupCode.trim())
        }
        val sourceToSubject = rosters.associate { it.sourceId to it.subjectId }
        val summariesBySubject = gradeSummaries
            .mapNotNull { s ->
                val sid = sourceToSubject[s.sourceId]
                    ?: visibleSubjects.firstOrNull { it.name.equals(s.sourceTitle, ignoreCase = true) }?.id
                    ?: return@mapNotNull null
                sid to s
            }
            .groupBy({ it.first }, { it.second })

        return aggregateMapped(
            subjects = visibleSubjects,
            summariesBySubjectId = summariesBySubject,
            rosters = rosters,
            userGroupCode = userGroupCode,
        )
    }

    fun aggregateMapped(
        subjects: List<Subject>,
        summariesBySubjectId: Map<String, List<CanonicalGradeSummary>>,
        rosters: List<GroupRosterSnapshot>,
        userGroupCode: String = "",
    ): GroupSemesterOverview {
        val visibleSubjects = subjects.filter { !it.archived }
        if (visibleSubjects.isEmpty()) {
            return GroupSemesterOverview(groupCode = userGroupCode.trim())
        }

        val subjectById = visibleSubjects.associateBy { it.id }
        val subjectNamesById = visibleSubjects.associate { it.id to it.name }

        val bestSummaryBySubject = summariesBySubjectId
            .filterKeys { it in subjectById }
            .mapValues { (_, list) ->
                list.maxWith(
                    compareBy<CanonicalGradeSummary> { if (it.studentScore != null) 1 else 0 }
                        .thenBy { if (it.gradeLabel.isNotBlank()) 1 else 0 }
                        .thenBy { it.updatedAtEpochMs },
                )
            }

        val bestRosterBySubject = rosters
            .filter { it.subjectId in subjectById }
            .groupBy { it.subjectId }
            .mapValues { (_, list) ->
                val best = list.maxWith(
                    compareBy<GroupRosterSnapshot> { it.rankedCount }
                        .thenBy { it.updatedAtEpochMs },
                )
                normalizeRosterDenseRanks(best)
            }

        val sortedSubjects = visibleSubjects.sortedWith(
            compareBy<Subject> { it.rules.lifecycleStatus == CourseLifecycleStatus.COMPLETED }
                .thenBy { it.name.lowercase() },
        )

        var aboveMedianCount = 0
        var withMedianCount = 0

        val personalResults = sortedSubjects.map { subj ->
            val summary = bestSummaryBySubject[subj.id]
            val roster = bestRosterBySubject[subj.id]
            val meInRoster = roster?.peers?.firstOrNull { it.isCurrentUser }

            val score = summary?.studentScore ?: meInRoster?.totalScore
            val maxScore = summary?.maxScore ?: roster?.maxScore
            val gradeLabel = summary?.gradeLabel?.takeIf { it.isNotBlank() }
                ?: meInRoster?.gradeLabel.orEmpty()
            val admissionStatus = summary?.admissionStatus?.takeIf { it.isNotBlank() }
                ?: meInRoster?.admissionStatus.orEmpty()
            val groupMedian = roster?.medianScore ?: summary?.groupMedian
            val groupMax = roster?.peers?.mapNotNull { it.totalScore }?.maxOrNull() ?: summary?.groupMax
            val deltaFromMedian = if (score != null && groupMedian != null) {
                round2(score - groupMedian)
            } else {
                summary?.deltaFromMedian
            }
            if (score != null && groupMedian != null) {
                withMedianCount++
                if (score >= groupMedian - 0.001) aboveMedianCount++
            }
            val rank = roster?.currentUserRank ?: summary?.studentRank
            val rankedCount = roster?.rankedCount ?: summary?.groupPeerCount ?: 0
            val percentile = summary?.studentPercentile ?: run {
                if (roster != null && score != null && roster.rankedCount > 0) {
                    val le = roster.peers.count { p -> p.totalScore != null && p.totalScore <= score + 0.001 }
                    (le.toFloat() / roster.rankedCount.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
            }

            SubjectPersonalResultRow(
                subjectId = subj.id,
                subjectName = subj.name,
                colorHex = subj.colorHex,
                isCompleted = subj.rules.lifecycleStatus == CourseLifecycleStatus.COMPLETED,
                finalResultLabel = subj.rules.finalResultLabel,
                score = score,
                maxScore = maxScore,
                gradeLabel = gradeLabel,
                admissionStatus = admissionStatus,
                groupMedian = groupMedian,
                deltaFromMedian = deltaFromMedian,
                groupMax = groupMax,
                rank = rank,
                rankedCount = rankedCount,
                percentile = percentile,
                roster = roster,
            )
        }

        val rankedRosters = sortedSubjects.mapNotNull { subj ->
            bestRosterBySubject[subj.id]?.takeIf { it.rankedCount >= 2 }
        }
        val totalGroupSubjects = rankedRosters.size
        val clusters = mutableListOf<PeerCluster>()

        for (roster in rankedRosters) {
            val subjectName = subjectNamesById[roster.subjectId] ?: roster.sourceTitle
            val scoresSorted = roster.peers.mapNotNull { it.totalScore }.sorted()
            val denom = scoresSorted.size.coerceAtLeast(1).toFloat()
            val me = roster.peers.firstOrNull { it.isCurrentUser }
            val myScore = me?.totalScore
            val myRank = me?.rank?.takeIf { it > 0 }

            for (peer in roster.peers) {
                val pScore = peer.totalScore ?: continue
                val existingCluster = clusters.firstOrNull { c ->
                    (peer.isCurrentUser && c.isCurrentUser) ||
                        (!peer.isCurrentUser && !c.isCurrentUser &&
                            FuzzyNameMatcher.matchScore(c.displayName, peer.displayName) >= 0.84)
                }
                val cluster = existingCluster ?: PeerCluster(
                    key = if (peer.isCurrentUser) "me" else "peer_${clusters.size}",
                    displayName = peer.displayName,
                    isCurrentUser = peer.isCurrentUser,
                ).also { clusters.add(it) }

                if (peer.displayName.length > cluster.displayName.length) {
                    cluster.displayName = peer.displayName
                }

                val leCount = scoresSorted.count { it <= pScore + 0.001 }
                val pct = (leCount.toFloat() / denom).coerceIn(0f, 1f)
                val deltaVsMe = if (myScore != null && !peer.isCurrentUser) {
                    round2(myScore - pScore)
                } else {
                    null
                }
                cluster.scoresBySubject[roster.subjectId] = PeerSubjectScore(
                    subjectId = roster.subjectId,
                    subjectName = subjectName,
                    score = pScore,
                    maxScore = roster.maxScore,
                    gradeLabel = peer.gradeLabel,
                    rank = peer.rank,
                    rankedCount = roster.rankedCount,
                    percentile = pct,
                    currentUserScore = myScore,
                    currentUserRank = myRank,
                    deltaVsCurrentUser = deltaVsMe,
                )
            }
        }

        val minCoverage = if (totalGroupSubjects >= 3) ceil(totalGroupSubjects / 2.0).toInt() else 1
        val preRanked = clusters.mapNotNull { c ->
            val scores = c.scoresBySubject.values.toList()
            if (scores.isEmpty()) return@mapNotNull null
            val avgPct = scores.mapNotNull { it.percentile }.average().toFloat()
            val ranks = scores.filter { it.rank > 0 }.map { it.rank }
            val avgRank = if (ranks.isNotEmpty()) ranks.average().toFloat() else null
            Triple(c, avgPct, avgRank)
        }.sortedWith(
            compareByDescending<Triple<PeerCluster, Float, Float?>> { (c, _, _) ->
                c.scoresBySubject.size >= minCoverage
            }
                .thenByDescending { (_, avgPct, _) -> avgPct }
                .thenBy { (_, _, avgRank) -> avgRank ?: Float.MAX_VALUE }
                .thenByDescending { (c, _, _) -> c.scoresBySubject.size }
                .thenBy { (c, _, _) -> c.displayName.lowercase() },
        )

        var currentRank = 0
        var rankedCount = 0
        var prevPct: Float? = null
        var prevCoverageGroup: Boolean? = null
        var anonCounter = 0

        val rankedPeers = preRanked.map { (cluster, avgPct, avgRank) ->
            rankedCount += 1
            val meetsCoverage = cluster.scoresBySubject.size >= minCoverage
            val prev = prevPct
            val rank = if (prev == null || prevCoverageGroup != meetsCoverage || abs(avgPct - prev) > 0.005f) {
                currentRank = rankedCount
                prevPct = avgPct
                prevCoverageGroup = meetsCoverage
                currentRank
            } else {
                currentRank
            }
            val anonLabel = if (cluster.isCurrentUser) "Вы" else "Студент #${++anonCounter}"
            val orderedScores = sortedSubjects.mapNotNull { cluster.scoresBySubject[it.id] }
            AggregatedGroupPeer(
                peerKey = cluster.key,
                overallRank = rank,
                displayName = cluster.displayName,
                anonymizedLabel = anonLabel,
                isCurrentUser = cluster.isCurrentUser,
                subjectsCoveredCount = orderedScores.size,
                totalGroupSubjectsCount = totalGroupSubjects,
                averagePercentile = avgPct,
                averageRank = avgRank,
                subjectScores = orderedScores,
            )
        }

        val currentUserPeer = rankedPeers.firstOrNull { it.isCurrentUser }
        val resolvedGroupCode = userGroupCode.trim().ifBlank {
            rankedRosters.map { it.groupCode.trim() }
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                .orEmpty()
        }

        return GroupSemesterOverview(
            groupCode = resolvedGroupCode,
            personalResults = personalResults,
            rankedPeers = rankedPeers,
            rostersBySubject = rankedRosters,
            subjectNamesById = subjectNamesById,
            currentUserOverallRank = currentUserPeer?.overallRank,
            totalRankedPeers = rankedPeers.size,
            currentUserAveragePercentile = currentUserPeer?.averagePercentile,
            subjectsAboveMedianCount = aboveMedianCount,
            subjectsWithMedianCount = withMedianCount,
            subjectsWithGroupDataCount = totalGroupSubjects,
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
