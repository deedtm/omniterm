package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.Subject

/**
 * Builds an AI prompt that evaluates an anonymized slice of the student's academic group
 * directly (no fragile column-guessing heuristics).
 */
object AiSheetEvaluationPromptBuilder {

    fun build(
        subject: Subject?,
        sourceTitle: String,
        groupSliceText: String,
        todayIsoDate: String,
    ): Pair<String, String> {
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
3. ПРИОРИТЕТ ВБРОСОВ: Если ниже передан блок «ВБРОСЫ СТУДЕНТА (ВЫСШИЙ ПРИОРИТЕТ)» и вброс противоречит таблице (например, студент уже сдал ДЗ/КР или ему добавили баллы, а таблица ещё не обновлена) — ВЕРЬ ВБРОСУ, НЕ добавляй эту работу в laggingTasks и учти поправку из вброса в studentScore / summaryNote.
4. Верни СТРОГО один валидный JSON без markdown и без пояснений:
{
  "studentScore": 32.5,
  "maxScore": 100.0,
  "groupMedian": 28.0,
  "groupMax": 45.0,
  "studentPercentile": 0.65,
  "gradeLabel": "",
  "admissionStatus": "",
  "laggingTasks": [
    {"title": "ДЗ 3", "studentValue": "0", "groupCompletionRate": 0.75}
  ],
  "summaryNote": "1 короткое понятное предложение на русском: как посчитан балл и как студент идёт относительно медианы группы"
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
                appendLine("Предмет: ${subject.name} (формат: ${subject.effectiveAssessmentFormat.labelRu}, цель: ${subject.displayTargetLabel})")
                if (subject.rules.freeformNotes.isNotBlank()) {
                    appendLine("Правила курса: ${subject.rules.freeformNotes.take(450)}")
                }
                val activeFacts = subject.rules.activeFacts.filter { !it.resolved }.take(8)
                if (activeFacts.isNotEmpty()) {
                    appendLine("=== ВБРОСЫ СТУДЕНТА (ВЫСШИЙ ПРИОРИТЕТ НАД ТАБЛИЦЕЙ) ===")
                    activeFacts.forEach { f ->
                        val body = listOfNotNull(f.title.takeIf { it.isNotBlank() }, f.summary.takeIf { it.isNotBlank() }).joinToString(" — ")
                        appendLine("- [${f.kind.labelRu}] ${body.take(240)}")
                    }
                }
            }
            appendLine("Источник: $sourceTitle")
            appendLine()
            append(groupSliceText)
        }
        return system to user
    }
}
