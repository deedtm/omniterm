package io.github.deedtm.omniterm.domain

import io.github.deedtm.omniterm.domain.engine.MemoryConsolidator
import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MemoryConsolidationAndDecayTest {

    private val dayMs = 86_400_000L

    @Test
    fun `new result supersedes older live status with same structured topic key`() {
        val oldEntry = SubjectMemoryEntry(
            id = "m_old",
            subjectId = "alg",
            category = MemoryCategory.LIVE_STATUS,
            topicKey = MemoryConsolidator.normalizeTopicKey("Готовиться к КР-2", MemoryCategory.LIVE_STATUS),
            title = "Готовиться к КР-2",
            observedAtEpochMs = 20_000L * dayMs,
        )
        val newEntry = SubjectMemoryEntry(
            id = "m_new",
            subjectId = "alg",
            category = MemoryCategory.RESULT_OVERRIDE,
            topicKey = MemoryConsolidator.normalizeTopicKey("КР-2 закончилась, 9/10", MemoryCategory.RESULT_OVERRIDE),
            title = "КР-2 закончилась, 9/10",
            observedAtEpochMs = 20_002L * dayMs,
        )

        val superseded = MemoryConsolidator.findSupersededIds(newEntry, listOf(oldEntry))
        assertEquals(listOf("m_old"), superseded)
    }

    @Test
    fun `decay tiers transition from fresh to aging to expired`() {
        val today = 20_020L
        val fresh = SubjectMemoryEntry(
            id = "1",
            category = MemoryCategory.LIVE_STATUS,
            title = "Сдача завтра",
            observedAtEpochMs = (today - 1L) * dayMs,
        )
        val aging = SubjectMemoryEntry(
            id = "2",
            category = MemoryCategory.LIVE_STATUS,
            title = "Перенос пары",
            observedAtEpochMs = (today - 6L) * dayMs,
        )
        val expired = SubjectMemoryEntry(
            id = "3",
            category = MemoryCategory.LIVE_STATUS,
            title = "Старая заметка",
            observedAtEpochMs = (today - 18L) * dayMs,
        )
        val pinned = SubjectMemoryEntry(
            id = "4",
            category = MemoryCategory.LIVE_STATUS,
            title = "Важное правило",
            observedAtEpochMs = (today - 30L) * dayMs,
            pinned = true,
        )

        assertEquals(MemoryDecayTier.FRESH, fresh.decayTier(today))
        assertEquals(MemoryDecayTier.AGING, aging.decayTier(today))
        assertEquals(MemoryDecayTier.EXPIRED, expired.decayTier(today))
        assertEquals(MemoryDecayTier.FRESH, pinned.decayTier(today))
    }

    @Test
    fun `newer sheet sync with improved score auto resolves older result override`() {
        val oldOverride = SubjectMemoryEntry(
            id = "ov1",
            subjectId = "alg",
            category = MemoryCategory.RESULT_OVERRIDE,
            title = "КР-1 проверена",
            status = MemoryStatus.ACTIVE,
            observedAtEpochMs = 20_000L * dayMs,
        )
        val resolved = MemoryConsolidator.findAutoResolvedScoreOverrides(
            activeEntries = listOf(oldOverride),
            sheetUpdatedAtEpochMs = 20_001L * dayMs,
            scoreImproved = true,
        )
        assertTrue(resolved.contains("ov1"))

        val notResolved = MemoryConsolidator.findAutoResolvedScoreOverrides(
            activeEntries = listOf(oldOverride),
            sheetUpdatedAtEpochMs = 20_001L * dayMs,
            scoreImproved = false,
        )
        assertTrue(notResolved.isEmpty())
    }
}
