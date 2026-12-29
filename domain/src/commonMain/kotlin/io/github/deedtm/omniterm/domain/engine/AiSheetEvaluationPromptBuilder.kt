package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry

/**
 * Builds an AI prompt that evaluates an anonymized slice of the student's academic group
 * directly (no fragile column-guessing heuristics), respecting memory recency and privacy masking.
 */
object AiSheetEvaluationPromptBuilder {

    fun build(
        subject: Subject?,
        sourceTitle: String,
        groupSliceText: String,
        todayIsoDate: String,
        profile: StudentProfile = StudentProfile(),
        anonymize: Boolean = true,
        memoryEntries: List<SubjectMemoryEntry> = emptyList(),
        todayEpochDay: Long = 0L,
    ): Pair<String, String> {
        fun mask(text: String): String = if (anonymize) {
            PromptAnonymizer.anonymizeText(
                text = text,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
            )
        } else {
            text
        }
        val system = """
Ты — точный аналитик учебных ведомостей OmniTerm.
Тебе дан обезличенный кусок таблицы ТОЛЬКО учебной группы студента: строка студента помечена как >>> Я <<<, одногруппники — как Студент 1, Студент 2 и т.д. (чужих имён нет).

Твоя задача:
1. Понять РЕАЛЬНУЮ структуру таблицы (названия столбцов, формулы, весы, правила курса) — НЕ путать итоговый балл курса с:
   - оценкой/баллом за одно отдельное ДЗ,
   - константным номером семестра (например 5.0 у всех),
   - количеством заявленных/решённых задач (например колонка S рядом с Total),
   - номером студенческого ID.
2. Если итоговая колонка сломана (#REF!, #VALUE!, пуста), но видна её формула или отдельные работы (ДЗ, КР, Сумма/Оценка по блокам) — честно посчитай реальный итоговый балл по формуле (восстановив очевидный #REF! из структуры таблицы) или по сумме реальных работ, И сделай ТОЧНО ТАКОЙ ЖЕ расчёт для всех одногруппников в куске, чтобы получить честную медиану и перцентиль!
3. АКТУАЛЬНЫЙ КОНТЕКСТ: Если ниже передан блок «АКТУАЛЬНЫЙ КОНТЕКСТ СТУДЕНТА» и свежая запись противоречит таблице (например, студент уже сдал ДЗ/КР или ему добавили баллы, а таблица ещё не обновлена) — учти поправку, НЕ добавляй эту работу в laggingTasks и отметь это в summaryNote. Старые записи игнорируй в пользу более свежей таблицы.
4. Верни СТРОГО один валидный JSON без markdown и без пояснений:
{
  "studentScore": 32.5,
  "maxScore": 100.0,
  "groupMedian": 28.0,
  "groupMax": 45.0,
  "studentPercentile": 0.65,
  "peerScores": [32.5, 28.0],
  "gradeLabel": "",
  "admissionStatus": "",
  "laggingTasks": [
    {"title": "ДЗ 3", "studentValue": "0", "groupCompletionRate": 0.75}
  ],
  "summaryNote": "пустая строка \"\", если всё обычно. Пиши 1 короткую фразу ТОЛЬКО при неочевидном нюансе (починена формула, учтён свежий вброс, особое правило). НЕ повторяй балл и медиану словами."
}

Правила полей:
- studentScore, maxScore, groupMedian, groupMax: числа или null (если таблица вообще не про баллы, например чистое расписание).
- studentPercentile: число от 0.0 до 1.0 (доля одногруппников с баллом <= балла >>> Я <<<).
- gradeLabel / admissionStatus: только если есть реальная курсовая оценка/допуск (НЕ оценка за одно ДЗ!), иначе "".
- laggingTasks: максимум 6 незакрытых работ, которые сдала заметная часть группы (>= 30%), а у >>> Я <<< пусто или 0.
- Внутри строк используй «ёлочки» вместо двойных кавычек.
        """.trimIndent()

        val user = buildString {
            appendLine("Дата: $todayIsoDate")
            if (subject != null) {
                appendLine("Курс: ${subject.name} (формат: ${subject.effectiveAssessmentFormat.labelRu}, цель: ${subject.displayTargetLabel})")
                if (subject.rules.freeformNotes.isNotBlank()) {
                    appendLine("Правила курса: ${mask(subject.rules.freeformNotes).take(450)}")
                }
                val freshMemories = memoryEntries
                    .filter { it.category.feedsPlanner }
                    .filter {
                        if (todayEpochDay > 0L) it.decayTier(todayEpochDay) != MemoryDecayTier.EXPIRED
                        else true
                    }
                    .take(8)
                if (freshMemories.isNotEmpty()) {
                    appendLine("=== АКТУАЛЬНЫЙ КОНТЕКСТ СТУДЕНТА (ПРОВЕРЯЙ ДАТЫ) ===")
                    freshMemories.forEach { m ->
                        val body = listOfNotNull(m.title.takeIf { it.isNotBlank() }, m.detail.takeIf { it.isNotBlank() }).joinToString(" — ")
                        appendLine("- [${m.category.labelRu}] ${mask(body).take(220)}")
                    }
                }
            }
            appendLine("Источник: ${mask(sourceTitle)}")
            appendLine()
            append(groupSliceText)
        }
        return system to user
    }
}
