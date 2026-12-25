package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ChangeEventSource(val labelRu: String) {
    SHEET_SYNC("Таблицы"),
    TELEGRAM_AUTO("Telegram"),
    INBOX_APPLY("Вброс"),
    MANUAL("Вручную"),
}

@Serializable
enum class ChangeEventKind(val labelRu: String) {
    SCORE_CHANGED("Изменился балл"),
    GRADE_CHANGED("Изменилась оценка"),
    ADMISSION_CHANGED("Статус допуска"),
    TASK_LAGGING_NEW("Новое отставание"),
    DEADLINE_ADDED("Новый дедлайн"),
    DEADLINE_COMPLETED("Задача закрыта"),
    MEMORY_UPDATED("Обновлён контекст"),
    METRIC_CHANGED("Счётчик"),
    SUBJECT_CREATED("Новый курс"),
    SUBJECT_COMPLETED("Курс завершён"),
}

@Serializable
data class ChangeEvent(
    val id: String,
    val subjectId: String? = null,
    val subjectName: String = "",
    val sourceType: ChangeEventSource = ChangeEventSource.SHEET_SYNC,
    val eventKind: ChangeEventKind,
    val title: String,
    val detail: String = "",
    val deltaNumeric: Double? = null,
    val timestampEpochMs: Long = 0L,
    val isRead: Boolean = false,
)
