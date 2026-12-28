package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.GroupOverviewAggregator
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.GroupPeerEntry
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.Subject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GroupOverviewAggregatorTest {

    @Test
    fun `aggregates personal results across subjects and ranks peers fairly with fuzzy matching`() {
        val subjA = Subject(id = "a", name = "Анализ", targetGrade = "5", colorHex = 0xFF4F46E5L)
        val subjB = Subject(id = "b", name = "Алгебра", targetGrade = "5", colorHex = 0xFF0EA5E9L)
        val subjC = Subject(id = "c", name = "Дискретка", targetGrade = "5", colorHex = 0xFF10B981L)
        val subjDone = Subject(
            id = "d",
            name = "История",
            targetGrade = "Зачёт",
            colorHex = 0xFFF59E0BL,
        ).let { s ->
            s.copy(rules = s.rules.copy(lifecycleStatus = CourseLifecycleStatus.COMPLETED, finalResultLabel = "Зачёт"))
        }

        val rosterA = GroupRosterSnapshot(
            sourceId = "srcA",
            subjectId = "a",
            sourceTitle = "Анализ",
            groupCode = "TEST101",
            maxScore = 100.0,
            medianScore = 70.0,
            currentUserRank = 2,
            rankedCount = 4,
            peers = listOf(
                GroupPeerEntry(1, "Ковалёв Артем", "Студент #1", false, totalScore = 90.0),
                GroupPeerEntry(2, "Иванов Иван", "Вы", true, totalScore = 80.0),
                GroupPeerEntry(3, "Петров Пётр", "Студент #2", false, totalScore = 70.0),
                GroupPeerEntry(4, "Сидоров Сергей", "Студент #3", false, totalScore = 50.0),
            ),
        )
        val rosterB = GroupRosterSnapshot(
            sourceId = "srcB",
            subjectId = "b",
            sourceTitle = "Алгебра",
            groupCode = "TEST101",
            maxScore = 50.0,
            medianScore = 30.0,
            currentUserRank = 1,
            rankedCount = 3,
            peers = listOf(
                GroupPeerEntry(1, "Иванов Иван", "Вы", true, totalScore = 45.0),
                // Same classmate as rosterA with full patronymic and ye/yo difference
                GroupPeerEntry(2, "Ковалев Артем Андреевич", "Студент #1", false, totalScore = 35.0),
                GroupPeerEntry(3, "Петров Пётр", "Студент #2", false, totalScore = 25.0),
            ),
        )
        val rosterC = GroupRosterSnapshot(
            sourceId = "srcC",
            subjectId = "c",
            sourceTitle = "Дискретка",
            groupCode = "TEST101",
            maxScore = 30.0,
            medianScore = 15.0,
            currentUserRank = 2,
            rankedCount = 4,
            peers = listOf(
                // Outlier appearing in only 1 of 3 subjects with top score -> ranked behind full-coverage peers
                GroupPeerEntry(1, "Гость Алексей", "Студент #1", false, totalScore = 30.0),
                GroupPeerEntry(2, "Иванов Иван", "Вы", true, totalScore = 24.0),
                GroupPeerEntry(3, "Ковалёв Артем", "Студент #2", false, totalScore = 18.0),
                GroupPeerEntry(4, "Петров Пётр", "Студент #3", false, totalScore = 10.0),
            ),
        )

        val summaries = mapOf(
            "a" to listOf(CanonicalGradeSummary("srcA", "Анализ", "Иванов Иван", "TEST101", studentScore = 80.0, maxScore = 100.0)),
            "b" to listOf(CanonicalGradeSummary("srcB", "Алгебра", "Иванов Иван", "TEST101", studentScore = 45.0, maxScore = 50.0)),
            "c" to listOf(CanonicalGradeSummary("srcC", "Дискретка", "Иванов Иван", "TEST101", studentScore = 24.0, maxScore = 30.0)),
        )

        val overview = GroupOverviewAggregator.aggregateMapped(
            subjects = listOf(subjA, subjB, subjC, subjDone),
            summariesBySubjectId = summaries,
            rosters = listOf(rosterA, rosterB, rosterC),
            userGroupCode = "TEST101",
        )

        // All 4 subjects appear in personalResults
        assertEquals(4, overview.personalResults.size)
        assertEquals(3, overview.subjectsWithMedianCount)
        assertEquals(3, overview.subjectsAboveMedianCount)
        assertEquals(3, overview.subjectsWithGroupDataCount)

        // Completed non-sheet subject appears at the end with final label
        val historyRow = overview.personalResults.last()
        assertEquals("История", historyRow.subjectName)
        assertTrue(historyRow.isCompleted)
        assertEquals("Зачёт", historyRow.finalResultLabel)

        // Fuzzy matching merged Ковалёв Артем and Ковалев Артем Андреевич into ONE peer across all 3 subjects
        val artem = overview.rankedPeers.firstOrNull { it.displayName.contains("Ковал", ignoreCase = true) }
        assertNotNull(artem)
        assertEquals(3, artem.subjectsCoveredCount)
        // Head-to-head delta in Анализ: me (80) - artem (90) = -10.0; in Алгебра: me (45) - artem (35) = +10.0
        val artemA = artem.subjectScores.first { it.subjectId == "a" }
        assertEquals(-10.0, artemA.deltaVsCurrentUser!!, 0.01)
        val artemB = artem.subjectScores.first { it.subjectId == "b" }
        assertEquals(10.0, artemB.deltaVsCurrentUser!!, 0.01)

        // User is ranked #1 overall (ahead of Ковалёв and sparse 1-subject outlier Гость Алексей)
        assertEquals(1, overview.currentUserOverallRank)
        val guest = overview.rankedPeers.first { it.displayName.contains("Гость") }
        assertTrue(guest.overallRank > overview.currentUserOverallRank!!)
        assertEquals("Вы", overview.rankedPeers.first { it.isCurrentUser }.anonymizedLabel)
    }

    @Test
    fun `competition ranking assigns 1 1 3 for both per-subject cached rosters and cross-subject ties`() {
        val subjA = Subject(id = "a", name = "Анализ", targetGrade = "5", colorHex = 0xFF4F46E5L)
        // Cached roster with legacy dense ranks (1, 1, 2, 3) -> must normalize to (1, 1, 3, 4)
        val cachedRoster = GroupRosterSnapshot(
            sourceId = "srcA",
            subjectId = "a",
            sourceTitle = "Анализ",
            groupCode = "TEST101",
            maxScore = 100.0,
            medianScore = 80.0,
            currentUserRank = 2,
            rankedCount = 4,
            peers = listOf(
                GroupPeerEntry(1, "Альфа", "Студент #1", false, totalScore = 90.0),
                GroupPeerEntry(1, "Бета", "Студент #2", false, totalScore = 90.0),
                GroupPeerEntry(2, "Иванов Иван", "Вы", true, totalScore = 70.0),
                GroupPeerEntry(3, "Гамма", "Студент #3", false, totalScore = 50.0),
            ),
        )

        val normalized = GroupOverviewAggregator.normalizeRosterDenseRanks(cachedRoster)
        assertEquals(listOf(1, 1, 3, 4), normalized.peers.map { it.rank })
        assertEquals(3, normalized.currentUserRank)

        val overview = GroupOverviewAggregator.aggregateMapped(
            subjects = listOf(subjA),
            summariesBySubjectId = emptyMap(),
            rosters = listOf(cachedRoster),
            userGroupCode = "TEST101",
        )
        assertEquals(listOf(1, 1, 3, 4), overview.rankedPeers.map { it.overallRank })
        assertEquals(3, overview.currentUserOverallRank)
    }
}
