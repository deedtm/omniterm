package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.OneOffSheetExtract
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.core.time.DateTimeUtils

/**
 * Builds the prompt that turns an unstructured student note, share-sheet item, or Telegram message
 * into structured, consolidating actions (no duplicate/contradictory fact piles).
 */
object InboxPromptBuilder {

    fun build(
        profile: StudentProfile,
        subjects: List<Subject>,
        metricsBySubjectId: Map<String, List<SubjectMetric>>,
        rawText: String,
        oneOffSheets: List<OneOffSheetExtract>,
        todayIsoDate: String,
        anonymize: Boolean = true,
        memoryBySubjectId: Map<String?, List<SubjectMemoryEntry>> = emptyMap(),
        todayEpochDay: Long = 0L,
        upcomingDeadlinesBySubjectId: Map<String, List<StudyChecklistItem>> = emptyMap(),
    ): Pair<String, String> {
        val system = """
Ты — универсальный ИИ-ассистент OmniTerm.
Студент прислал текст, голос, пересланное сообщение из Telegram, скриншот, файл или ссылку.
Преобразуй суть в минимальный набор конкретных, непротиворечивых действий.
Верни СТРОГО один валидный JSON без markdown:
{
  "summary": "1 короткая фраза что распознано",
  "actions": [
    {
      "type": "CREATE_SUBJECT|UPDATE_SUBJECT_SETTINGS|MARK_COURSE_COMPLETED|DELETE_SUBJECT|ATTACH_SOURCE|UPSERT_MEMORY|RESOLVE_MEMORY|ADD_DEADLINE|COMPLETE_DEADLINE|ADJUST_METRIC|SET_TEMPERATURE",
      "subjectId": "точный id предмета или null",
      "subjectName": "название предмета",
      "newSubjectName": "только если переименовывают курс",
      "title": "короткий заголовок (до 70 символов)",
      "detail": "конкретная суть / баллы / ссылки / контекст",
      "assessmentFormat": "GRADED|PASS_FAIL",
      "targetGrade": "5 или A или Зачёт",
      "examIsoDate": "YYYY-MM-DD или null",
      "finalResultLabel": "например Зачёт или 5 или A (для MARK_COURSE_COMPLETED)",
      "lifecycleStatus": "ACTIVE|RELAXED|COMPLETED (для UPDATE_SUBJECT_SETTINGS)",
      "submissionDaysOfWeek": [1, 3],
      "weeklyClassHours": 3.0,
      "gradingSystem": "система оценивания",
      "passThreshold": "порог зачёта",
      "checkingFormat": "формат проверки",
      "importance": "CRITICAL|NORMAL|ELECTIVE или null",
      "sourceType": "GOOGLE_SHEET_GRADES|GOOGLE_SHEET_SYLLABUS|WEB_PAGE|GIT_REPO",
      "memoryCategory": "RESULT_OVERRIDE|LIVE_STATUS|COURSE_RULE|REFERENCE",
      "topicKey": "короткий стабильный ключ темы (например kr_2, hw_4, exam_format, syllabus_link)",
      "replacesMemoryIds": ["id старой заметки, если новая её заменяет или отменяет"],
      "validUntilIsoDate": "YYYY-MM-DD или null (когда временный статус/перенос устареет)",
      "sourceLabel": "из какого чата/файла",
      "dueIsoDate": "YYYY-MM-DD или null",
      "taskKind": "HOMEWORK|LAB|TEST|EXAM_QUESTION|OTHER",
      "hasLatePenalty": false,
      "metricId": "id счётчика или null",
      "metricDelta": 5.0,
      "temperature": "BURNING|ATTENTION|CALM или null",
      "sheetUrl": "точный URL если ATTACH_SOURCE"
    }
  ]
}

Правила (строго):
1. НЕ плоди дубликаты! Перед созданием заметки проверь список «ТЕКУЩИЕ ЗАМЕТКИ» у предмета:
   - Если новая инфа уточняет или заменяет существующую заметку с похожей темой — используй UPSERT_MEMORY с тем же topicKey и укажи старый id в replacesMemoryIds.
   - Если старое напоминание/статус больше неактуально (например КР прошла, работа проверена, вопрос закрыт) — обязательно добавь RESOLVE_MEMORY (id в replacesMemoryIds) и НЕ оставляй противоречий.
   - НЕ дублируй одно и то же изменение сразу в двух действиях (например UPDATE_SUBJECT_SETTINGS и UPSERT_MEMORY).
2. ЗАВЕРШЕНИЕ КУРСА: Если написано, что курс закрыт / получен зачёт или итоговая оценка / семестр по предмету закончился — используй MARK_COURSE_COMPLETED с finalResultLabel.
3. НЕ СОЗДАВАЙ ПРОШЛЫЕ И ДУБЛИРУЮЩИЕСЯ ДЕДЛАЙНЫ: ADD_DEADLINE только для будущих дат (>= «Сегодня»). Проверь список «ТЕКУЩИЕ ДЕДЛАЙНЫ» у предмета — если событие на эту дату/тему уже записано (даже другими словами), НЕ добавляй повторный ADD_DEADLINE! Если событие уже прошло — используй COMPLETE_DEADLINE или RESOLVE_MEMORY (и RESULT_OVERRIDE, если известен балл).
4. ПРИОРИТЕТ В TELEGRAM: Пометка [АДМИН/ПРЕПОД] авторитетна; догадки [студент] не считай официальным фактом.
5. ИСТОЧНИКИ И РАСПИСАНИЕ: Для постоянных ссылок (таблица, сайт курса, Git) — ATTACH_SOURCE. Для импорта новых курсов из расписания — CREATE_SUBJECT. Для разовой таблицы результатов одной КР — UPSERT_MEMORY с memoryCategory="RESULT_OVERRIDE".
6. Внутри строк используй «ёлочки» вместо двойных кавычек.
        """.trimIndent()

        val safeText = if (anonymize) {
            PromptAnonymizer.anonymizeText(rawText, profile.fullName, profile.groupCode)
        } else {
            rawText
        }

        val user = buildString {
            appendLine("Сегодня: $todayIsoDate")
            appendLine()
            appendLine("=== ПРЕДМЕТЫ СТУДЕНТА ===")
            subjects.forEach { subj ->
                val metrics = metricsBySubjectId[subj.id].orEmpty()
                val mStr = if (metrics.isNotEmpty()) {
                    " | счётчики: " + metrics.joinToString(", ") { "${it.id}=«${it.title}» (${it.unit})" }
                } else {
                    ""
                }
                val lcStr = if (subj.isCompleted) " [СДАН]" else ""
                appendLine("- subjectId=${subj.id} | название=«${subj.name}»$lcStr | формат=${subj.displayTargetLabel}$mStr")

                val deadlines = upcomingDeadlinesBySubjectId[subj.id].orEmpty()
                    .filter { it.dueEpochDay != null && it.dueEpochDay >= todayEpochDay - 3L }
                    .take(6)
                if (deadlines.isNotEmpty()) {
                    val dStr = deadlines.joinToString(", ") { d ->
                        val dt = d.dueEpochDay?.let { DateTimeUtils.formatIsoDate(it) } ?: "без даты"
                        "«${d.title.take(45)}» ($dt)"
                    }
                    appendLine("  ТЕКУЩИЕ ДЕДЛАЙНЫ: $dStr")
                }

                val memories = memoryBySubjectId[subj.id].orEmpty()
                    .filter { if (todayEpochDay > 0L) it.decayTier(todayEpochDay) != MemoryDecayTier.EXPIRED else true }
                    .take(6)
                if (memories.isNotEmpty()) {
                    appendLine("  ТЕКУЩИЕ ЗАМЕТКИ:")
                    memories.forEach { m ->
                        val tk = m.topicKey.ifBlank { "-" }
                        val safeTitle = if (anonymize) {
                            PromptAnonymizer.anonymizeText(m.title, profile.fullName, profile.groupCode)
                        } else {
                            m.title
                        }
                        appendLine("  * id=${m.id} | topic=$tk | ${m.category.name} | «${safeTitle.take(60)}»")
                    }
                }
            }
            val generalMemories = memoryBySubjectId[null].orEmpty()
                .filter { if (todayEpochDay > 0L) it.decayTier(todayEpochDay) != MemoryDecayTier.EXPIRED else true }
                .take(5)
            if (generalMemories.isNotEmpty()) {
                appendLine("- ОБЩИЕ ЗАМЕТКИ (subjectId=null):")
                generalMemories.forEach { m ->
                    val tk = m.topicKey.ifBlank { "-" }
                    val safeTitle = if (anonymize) {
                        PromptAnonymizer.anonymizeText(m.title, profile.fullName, profile.groupCode)
                    } else {
                        m.title
                    }
                    appendLine("  * id=${m.id} | topic=$tk | «${safeTitle.take(60)}»")
                }
            }
            appendLine()
            appendLine("=== СООБЩЕНИЕ / ВБРОС ===")
            appendLine(safeText.take(8000))

            if (oneOffSheets.isNotEmpty()) {
                appendLine()
                appendLine("=== ПРЕДВАРИТЕЛЬНО ИЗВЛЕЧЁННЫЕ ТАБЛИЦЫ ИЗ ССЫЛОК ===")
                oneOffSheets.forEachIndexed { idx, sheet ->
                    val safeSummary = if (anonymize) {
                        PromptAnonymizer.anonymizeText(sheet.compactSummary, profile.fullName, profile.groupCode)
                    } else {
                        sheet.compactSummary
                    }
                    appendLine("Таблица #${idx + 1}: лист=«${sheet.tabName}» | студент_найден=${sheet.studentFound} | $safeSummary")
                }
            }
        }

        return system to user
    }
}
