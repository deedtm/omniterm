package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class InboxActionType(val labelRu: String) {
    CREATE_SUBJECT("Новый предмет"),
    UPDATE_SUBJECT_SETTINGS("Настройка предмета"),
    MARK_COURSE_COMPLETED("Завершить курс"),
    DELETE_SUBJECT("Удалить предмет"),
    ATTACH_SOURCE("Подключить источник"),
    UPSERT_MEMORY("Обновить контекст"),
    RESOLVE_MEMORY("Закрыть заметку"),
    ADD_FACT("Факт / результат"),
    ADD_DEADLINE("Дедлайн"),
    COMPLETE_DEADLINE("Закрыть задачу"),
    ADD_INFO_NOTE("Заметка / ссылка"),
    ADJUST_METRIC("Корректировка счётчика"),
    SET_TEMPERATURE("Статус курса"),
    ATTACH_PERMANENT_SHEET("Подключить таблицу"),
}

@Serializable
data class InboxAttachment(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
) {
    val isImage: Boolean
        get() = mimeType.startsWith("image/", ignoreCase = true) ||
            displayName.lowercase().let {
                it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".webp")
            }

    val isAudio: Boolean
        get() = mimeType.startsWith("audio/", ignoreCase = true) ||
            displayName.lowercase().let {
                it.endsWith(".wav") || it.endsWith(".mp3") || it.endsWith(".m4a") ||
                    it.endsWith(".ogg") || it.endsWith(".opus") || it.endsWith(".aac") || it.endsWith(".webm")
            }
}

@Serializable
data class OneOffSheetExtract(
    val url: String,
    val tabName: String = "",
    val studentFound: Boolean = false,
    val scoreText: String = "",
    val gradeLabel: String = "",
    val groupMedianText: String = "",
    val percentileText: String = "",
    val compactSummary: String = "",
)

@Serializable
data class InboxProposal(
    val id: String,
    val type: InboxActionType,
    val subjectId: String,
    val subjectName: String,
    val title: String,
    val detail: String = "",
    val factKind: SubjectFactKind = SubjectFactKind.ORAL_UPDATE,
    val dueIsoDate: String? = null,
    val taskKind: TaskKind = TaskKind.OTHER,
    val hasLatePenalty: Boolean = false,
    val metricId: String? = null,
    val metricDelta: Double? = null,
    val temperature: CourseTemperature? = null,
    val sheetUrl: String? = null,
    val infoCategory: StudyInfoCategory = StudyInfoCategory.ANNOUNCEMENT,
    val sourceLabel: String = "",
    val assessmentFormat: AssessmentFormat? = null,
    val targetGrade: String? = null,
    val examIsoDate: String? = null,
    val submissionDaysOfWeek: List<Int> = emptyList(),
    val newSubjectName: String? = null,
    val gradingSystem: String? = null,
    val passThreshold: String? = null,
    val checkingFormat: String? = null,
    val weeklyClassHours: Float? = null,
    val sourceType: SourceType? = null,
    val importance: CourseImportance? = null,
    val iconKey: String? = null,
    val topicKey: String? = null,
    val memoryCategory: MemoryCategory? = null,
    val replacesMemoryIds: List<String> = emptyList(),
    val validUntilIsoDate: String? = null,
    val finalResultLabel: String? = null,
    val lifecycleStatus: CourseLifecycleStatus? = null,
    val selected: Boolean = true,
)

@Serializable
data class InboxParseResult(
    val summary: String = "",
    val proposals: List<InboxProposal> = emptyList(),
    val oneOffSheets: List<OneOffSheetExtract> = emptyList(),
)
