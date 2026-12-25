package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

/**
 * Unified thematic category replacing fragmented SubjectFact / StudyInfoNote stores.
 */
@Serializable
enum class MemoryCategory(
    val labelRu: String,
    val defaultTtlDays: Int?,
    val feedsPlanner: Boolean,
) {
    RESULT_OVERRIDE(
        labelRu = "Результаты и поправки",
        defaultTtlDays = 14,
        feedsPlanner = true,
    ),
    LIVE_STATUS(
        labelRu = "Текущий статус",
        defaultTtlDays = 10,
        feedsPlanner = true,
    ),
    COURSE_RULE(
        labelRu = "Правила курса",
        defaultTtlDays = null,
        feedsPlanner = true,
    ),
    REFERENCE(
        labelRu = "Справка и ссылки",
        defaultTtlDays = null,
        feedsPlanner = false,
    ),
}

@Serializable
enum class MemoryStatus {
    ACTIVE,
    SUPERSEDED,
    EXPIRED,
    RESOLVED,
}

@Serializable
enum class MemoryDecayTier(val labelRu: String) {
    FRESH("свежо"),
    AGING("фон"),
    EXPIRED("устарело"),
}

/**
 * Self-consolidating, timestamped memory entry scoped to a subject (or null = general).
 */
@Serializable
data class SubjectMemoryEntry(
    val id: String,
    val subjectId: String? = null,
    val category: MemoryCategory = MemoryCategory.LIVE_STATUS,
    val topicKey: String = "",
    val title: String,
    val detail: String = "",
    val sourceLabel: String = "Вброс",
    val status: MemoryStatus = MemoryStatus.ACTIVE,
    val supersededById: String? = null,
    val observedAtEpochMs: Long = 0L,
    val validUntilEpochDay: Long? = null,
    val pinned: Boolean = false,
) {
    fun observedEpochDay(): Long =
        if (observedAtEpochMs > 0L) observedAtEpochMs / MILLIS_PER_DAY else 0L

    fun ageDays(todayEpochDay: Long): Int {
        val obs = observedEpochDay()
        if (obs <= 0L) return 0
        return (todayEpochDay - obs).coerceAtLeast(0L).toInt()
    }

    fun decayTier(
        todayEpochDay: Long,
        latestSheetUpdatedAtEpochMs: Long? = null,
    ): MemoryDecayTier {
        if (status != MemoryStatus.ACTIVE) return MemoryDecayTier.EXPIRED
        if (pinned) return MemoryDecayTier.FRESH
        if (validUntilEpochDay != null && validUntilEpochDay < todayEpochDay) {
            return MemoryDecayTier.EXPIRED
        }
        if (category == MemoryCategory.COURSE_RULE || category == MemoryCategory.REFERENCE) {
            return MemoryDecayTier.FRESH
        }
        val age = ageDays(todayEpochDay)
        val ttl = category.defaultTtlDays
        if (ttl != null && age > ttl) {
            return MemoryDecayTier.EXPIRED
        }
        if (category == MemoryCategory.RESULT_OVERRIDE &&
            latestSheetUpdatedAtEpochMs != null &&
            observedAtEpochMs > 0L &&
            latestSheetUpdatedAtEpochMs > observedAtEpochMs + SHEET_OVERRIDE_GRACE_MS
        ) {
            return MemoryDecayTier.AGING
        }
        return when {
            age <= 3 || (validUntilEpochDay != null && validUntilEpochDay >= todayEpochDay) -> MemoryDecayTier.FRESH
            else -> MemoryDecayTier.AGING
        }
    }

    companion object {
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val SHEET_OVERRIDE_GRACE_MS = 3_600_000L
    }
}
