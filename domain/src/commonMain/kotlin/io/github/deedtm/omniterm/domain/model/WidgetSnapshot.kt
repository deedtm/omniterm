package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class WidgetDeadlineItem(
    val id: String,
    val subjectId: String,
    val subjectName: String,
    val subjectColorHex: Long,
    val title: String,
    val dueEpochDay: Long? = null,
    val hasLatePenalty: Boolean = false,
)

@Serializable
data class WidgetSubjectItem(
    val id: String,
    val name: String,
    val colorHex: Long,
    val temperature: String,
    val scoreText: String,
    val statusNote: String,
)

/**
 * Compact (<6 KB) cross-platform JSON snapshot read by Android Glance & iOS WidgetKit.
 */
@Serializable
data class WidgetSnapshot(
    val generatedAtEpochMs: Long = 0L,
    val generatedEpochDay: Long = 0L,
    val headlineTemp: String = "CALM",
    val headlineText: String = "Всё спокойно",
    val urgentCount: Int = 0,
    val soonCount: Int = 0,
    val calmCount: Int = 0,
    val unreadChangesCount: Int = 0,
    val weekLoadLevel: String = "LIGHT",
    val weekDeadlinesCount: Int = 0,
    val topDeadlines: List<WidgetDeadlineItem> = emptyList(),
    val topSubjects: List<WidgetSubjectItem> = emptyList(),
)
