package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class StudyInfoCategory(val labelRu: String) {
    ANNOUNCEMENT("Объявление"),
    LINK("Ссылка"),
    ORG_INFO("Оргвопросы"),
    MATERIAL("Материал"),
    OTHER("Заметка"),
}

/**
 * General study information not tied to a concrete deadline (announcements, useful links,
 * office hours, room changes, exam format rules, chat links, materials).
 */
@Serializable
data class StudyInfoNote(
    val id: String,
    val subjectId: String? = null,
    val category: StudyInfoCategory = StudyInfoCategory.ANNOUNCEMENT,
    val title: String,
    val content: String = "",
    val sourceLabel: String = "",
    val pinned: Boolean = false,
    val createdAtEpochMs: Long = 0L,
)
