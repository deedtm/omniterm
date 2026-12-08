package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class TaskKind(val labelRu: String) {
    HOMEWORK("ДЗ"),
    LAB("Лаба"),
    EXAM_QUESTION("Экзамен"),
    TEST("Контрольная"),
    READING("Чтение"),
    OTHER("Другое"),
}

@Serializable
enum class TaskStatus {
    TODO,
    IN_PROGRESS,
    DONE,
    SKIPPED,
}

@Serializable
data class StudyChecklistItem(
    val id: String,
    val subjectId: String,
    val sourceId: String? = null,
    val title: String,
    val kind: TaskKind = TaskKind.OTHER,
    val dueEpochDay: Long? = null,
    val hasLatePenalty: Boolean = false,
    val maxLateWeeks: Int? = null,
    val status: TaskStatus = TaskStatus.TODO,
    val sortOrder: Int = 0,
)
