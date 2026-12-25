package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupRosterAndPrivacyTest {

    @Test
    fun `extracts competition ranks histogram and keeps peer names out of cloud prompts and summaries`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "Итог", "Оценка"),
            listOf("Альфа Пример", "G101", "90", "A"),
            listOf("Бета Пример", "G101", "75", "B"),
            listOf("Демо Студент", "G101", "75", "B"),
            listOf("Гамма Пример", "G101", "60", "C"),
            listOf("Дельта Пример", "G101", "45", "D"),
        )
        val mapping = SheetSchemaMapping(
            sheetKind = SheetKind.GRADE_TABLE,
            dataStartRow = 1,
            nameColumnIndex = 0,
            groupColumnIndex = 1,
            totalScoreColumnIndex = 2,
            totalScoreMode = TotalScoreMode.SINGLE_COLUMN,
            gradeColumnIndex = 3,
        )

        val roster = GroupRosterExtractor.extract(
            sourceId = "src1",
            subjectId = "subj1",
            sourceTitle = "Ведомость G101",
            rows = rows,
            mapping = mapping,
            userFullName = "Демо Студент",
            userGroupCode = "G101",
            nowEpochMs = 1_000L,
        )

        assertNotNull(roster)
        val r = roster!!
        assertEquals(5, r.peers.size)
        assertEquals(listOf(1, 2, 2, 4, 5), r.peers.map { it.rank })
        assertEquals(2, r.currentUserRank)
        assertEquals(75.0, r.medianScore ?: -1.0, 0.01)
        assertEquals(69.0, r.meanScore ?: -1.0, 0.01)
        assertTrue(r.histogram.isNotEmpty())
        assertTrue(r.histogram.any { it.containsCurrentUser })

        val peerNames = listOf("Альфа Пример", "Бета Пример", "Гамма Пример", "Дельта Пример")
        val me = r.peers.first { it.isCurrentUser }
        assertEquals("Вы", me.anonymizedLabel)

        // Privacy invariant: CanonicalGradeSummary & cloud prompts NEVER contain peer names
        val summary = CanonicalGradeSummary(
            sourceId = "src1",
            sourceTitle = "Ведомость G101",
            matchedStudentDisplay = "Демо Студент",
            matchedGroup = "G101",
            studentScore = 75.0,
            maxScore = 100.0,
            groupPeerCount = r.peers.size,
            groupMedian = r.medianScore,
            studentRank = r.currentUserRank,
        )
        val summaryJson = dataJson.encodeToString(summary)
        peerNames.forEach { peer ->
            assertFalse("Peer name leaked into CanonicalGradeSummary: $peer", summaryJson.contains(peer))
        }

        val prompt = PromptBudgetBuilder().buildStrategicPrompt(
            profile = StudentProfile(fullName = "Демо Студент", groupCode = "G101", anonymizeCloudPrompts = true),
            subjects = listOf(
                CanonicalSubjectState(
                    subjectId = "subj1",
                    subjectName = "Алгоритмы",
                    targetGrade = "A",
                    gradeSummaries = listOf(summary),
                ),
            ),
            baselineScores = emptyList(),
            provider = ProviderType.DEEPSEEK,
            todayIsoDate = "2026-12-25",
            todayEpochDay = 20_400L,
        )
        peerNames.forEach { peer ->
            assertFalse("Peer name leaked into cloud LLM prompt: $peer", prompt.userPrompt.contains(peer))
        }
        assertFalse("Own name leaked into anonymized prompt", prompt.userPrompt.contains("Демо Студент"))
        assertFalse("Group code leaked into anonymized prompt", prompt.userPrompt.contains("G101"))
    }
}
