package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.domain.model.StudentProfile

/**
 * Constructs tiny extract-once prompts for inferring SheetSchemaMapping or normalizing
 * unstructured syllabus/course text into CanonicalMaterialIndex.
 */
object CanonicalSchemaPromptBuilder {

    fun buildSheetSchemaPrompt(
        profile: StudentProfile,
        headerRows: List<List<String>>,
        targetRow: List<String>?,
        peerRows: List<List<String>>,
        candidateNameCol: Int?,
        candidateGroupCol: Int?,
        anonymize: Boolean,
        compactMode: Boolean = false,
        targetColors: List<String> = emptyList(),
        secondaryTabsPreview: List<Pair<String, String>> = emptyList(),
        todayIsoDate: String = "",
    ): Pair<String, String> {
        val system = if (compactMode) {
            """
Определи индексы ключевых колонок таблицы (0-based) и верни СТРОГО один JSON-объект без markdown и без пояснений:
{
  "sheetKind": "GRADE_TABLE",
  "headerRowCount": 1,
  "dataStartRow": 1,
  "nameColumnIndex": 0,
  "groupColumnIndex": null,
  "totalScoreColumnIndex": null,
  "totalScoreMode": "SINGLE_COLUMN",
  "sumScoreColumnIndices": [],
  "maxTotalScore": null,
  "gradeColumnIndex": null,
  "admissionColumnIndex": null,
  "useColorBasedEvaluation": false,
  "sheetNotes": ""
}
sheetKind: "GRADE_TABLE" или "SYLLABUS_TABLE". Не принимай 5-7-значный ИСУ ID за оценку или балл. Внутри строк не используй символ ".
            """.trimIndent()
        } else {
            """
Ты — парсер структуры учебных ведомостей и силлабусов. Разбери всю таблицу (до 120 колонок и дополнительные листы) и верни СТРОГО валидный JSON без markdown:
{
  "sheetKind": "GRADE_TABLE|SYLLABUS_TABLE",
  "headerRowCount": 1,
  "dataStartRow": 1,
  "nameColumnIndex": 0,
  "groupColumnIndex": null,
  "totalScoreColumnIndex": null,
  "totalScoreMode": "SINGLE_COLUMN|SUM_OF_COLUMNS|NONE",
  "sumScoreColumnIndices": [],
  "maxTotalScore": null,
  "gradeColumnIndex": null,
  "admissionColumnIndex": null,
  "commentColumnIndices": [],
  "useColorBasedEvaluation": false,
  "taskColumns": [
    {"columnIndex": 5, "title": "HW1", "category": "Домашки", "maxScore": 1.0, "delayColumnIndex": null}
  ],
  "upcomingEvents": [
    {"title": "Контрольная 2", "dueIsoDate": "2026-12-10", "kind": "TEST", "notes": ""}
  ],
  "sheetNotes": ""
}
Правила:
1. Если есть рабочая итоговая колонка суммы — totalScoreMode="SINGLE_COLUMN" и totalScoreColumnIndex. Если итоговая колонка сломана (#REF!, #VALUE!) или итог складывается из нескольких колонок ДЗ/тем — totalScoreMode="SUM_OF_COLUMNS", totalScoreColumnIndex=null и перечисли все суммируемые индексы в sumScoreColumnIndices. Если числового итога нет — "NONE".
2. Никогда не бери ИСУ ID (5-7 цифр подряд) как gradeColumnIndex или totalScoreColumnIndex.
3. В taskColumns включай до 80 реальных заданий; пропускай технические колонки (#, *, -, =, преподаватель, день, дата, формулы).
4. Если статус оценивается цветами ячеек (зелёный/жёлтый/красный, баллы индивидуальны) — useColorBasedEvaluation=true.
5. Вытащи все датированные будущие работы/лабы/контрольные/дедлайны из заголовков и доп. листов в upcomingEvents (kind: HOMEWORK|LAB|TEST|EXAM_QUESTION|OTHER, dueIsoDate: YYYY-MM-DD).
6. Кратко запиши правила оценивания/пороги в sheetNotes. Внутри строк используй «ёлочки» вместо двойных кавычек.
            """.trimIndent()
        }

        val maxCols = if (compactMode) 28 else 120
        val clippedHeaders = headerRows.map { row -> row.take(maxCols) }
        val sample = if (anonymize) {
            PromptAnonymizer.anonymizeSampleRows(
                headers = clippedHeaders.firstOrNull().orEmpty(),
                targetRow = targetRow?.take(maxCols),
                peerRows = peerRows.take(2).map { it.take(maxCols) },
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
                candidateNameColumn = candidateNameCol,
                candidateGroupColumn = candidateGroupCol,
            )
        } else {
            PromptAnonymizer.AnonymizedSampleTable(
                headers = clippedHeaders.firstOrNull().orEmpty(),
                rows = listOfNotNull(targetRow?.take(maxCols)) + peerRows.take(2).map { it.take(maxCols) },
            )
        }

        val user = buildString {
            if (todayIsoDate.isNotBlank()) {
                appendLine("Сегодня: $todayIsoDate")
            }
            appendLine("Строки заголовка (0..${clippedHeaders.size - 1}):")
            clippedHeaders.forEachIndexed { rIdx, row ->
                val indexed = row.mapIndexedNotNull { cIdx, v ->
                    val compact = v.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
                    if (compact.isBlank()) null else "$cIdx:${compact.take(28)}"
                }
                appendLine("Row $rIdx: ${indexed.joinToString(" | ")}")
            }
            appendLine("Примеры строк (обезличенные):")
            sample.rows.forEachIndexed { rIdx, row ->
                val indexed = row.mapIndexedNotNull { cIdx, v ->
                    val compact = v.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
                    if (compact.isBlank()) null else "$cIdx:${compact.take(32)}"
                }
                appendLine("Sample $rIdx: ${indexed.joinToString(" | ")}")
            }
            if (!compactMode && targetColors.isNotEmpty()) {
                val colorEntries = targetColors.take(maxCols).mapIndexedNotNull { cIdx, hex ->
                    if (hex.isBlank()) null else "$cIdx:$hex"
                }
                if (colorEntries.isNotEmpty()) {
                    appendLine("Цвета ячеек целевого студента: ${colorEntries.joinToString(" | ")}")
                }
            }
            if (!compactMode && secondaryTabsPreview.isNotEmpty()) {
                appendLine("Дополнительные листы:")
                secondaryTabsPreview.take(4).forEach { (tabTitle, preview) ->
                    appendLine("[$tabTitle]: ${preview.take(450)}")
                }
            }
        }
        return system to user
    }

    fun buildMaterialNormalizationPrompt(
        sourceTitle: String,
        rawCompactText: String,
        compactMode: Boolean = false,
    ): Pair<String, String> {
        val system = """
Нормализуй учебный материал в единый канонический JSON строго без markdown (внутри строк не используй ", пиши «ёлочки»):
{
  "topics": ["тема 1", "тема 2"],
  "rulesExtracted": ["правило сдачи или дедлайна"],
  "compactSummary": "суть материала и ключевых требований в 2-4 предложениях"
}
        """.trimIndent()
        val limit = if (compactMode) 1800 else 3500
        val user = "Источник: $sourceTitle\n\nТекст:\n${rawCompactText.take(limit)}"
        return system to user
    }
}
