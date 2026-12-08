package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.domain.model.OneOffSheetExtract
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric

/**
 * Builds the compact prompt that turns an unstructured student note or forwarded Telegram message
 * (plus any pre-extracted one-off Google Sheet summaries) into structured, confirmable actions.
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
    ): Pair<String, String> {
        val system = """
Ты — универсальный ИИ-ассистент и главный пульт управления в OmniTerm.
Студент прислал текст, голосовую команду, сообщение из Telegram, скриншот/фото (оценок, доски, расписания), файл (.ics/.html/.xlsx/.pdf) или ссылку (Google Таблица, HTML-страница расписания, сайт курса, Git-репозиторий).
Твоя задача — В ПЕРВУЮ ОЧЕРЕДЬ выполнить конкретные изменения в предметах и их настройках/источниках, и только ВО ВТОРУЮ ОЧЕРЕДЬ сохранять обычные заметки/вбросы.
Верни СТРОГО один валидный JSON без markdown:
{
  "summary": "1 короткая фраза что распознано и изменено",
  "actions": [
    {
      "type": "CREATE_SUBJECT|UPDATE_SUBJECT_SETTINGS|DELETE_SUBJECT|ATTACH_SOURCE|ATTACH_PERMANENT_SHEET|ADD_DEADLINE|COMPLETE_DEADLINE|ADJUST_METRIC|SET_TEMPERATURE|ADD_FACT|ADD_INFO_NOTE",
      "subjectId": "точный id предмета из списка или null если CREATE_SUBJECT / общая инфа / новый предмет из этого же пакета",
      "subjectName": "название предмета (обязательно для CREATE_SUBJECT и если привязываешь действие к новому предмету из этого же ответа)",
      "newSubjectName": "новое название (только если просят переименовать предмет в UPDATE_SUBJECT_SETTINGS)",
      "title": "короткий заголовок (до 70 символов)",
      "detail": "полная полезная суть / правила курса / балл / ссылки / аудитория / контекст",
      "assessmentFormat": "GRADED|PASS_FAIL (для CREATE_SUBJECT или UPDATE_SUBJECT_SETTINGS)",
      "targetGrade": "цель, например 5 или A или Зачёт (для CREATE_SUBJECT или UPDATE_SUBJECT_SETTINGS)",
      "examIsoDate": "YYYY-MM-DD или null (для CREATE_SUBJECT или UPDATE_SUBJECT_SETTINGS)",
      "submissionDaysOfWeek": [1, 3],
      "weeklyClassHours": 3.0,
      "gradingSystem": "система оценивания (опционально для UPDATE_SUBJECT_SETTINGS / CREATE_SUBJECT)",
      "passThreshold": "порог зачёта/автомата (опционально для UPDATE_SUBJECT_SETTINGS / CREATE_SUBJECT)",
      "checkingFormat": "формат проверки/сдачи (опционально для UPDATE_SUBJECT_SETTINGS / CREATE_SUBJECT)",
      "importance": "CRITICAL|NORMAL|ELECTIVE или null",
      "sourceType": "GOOGLE_SHEET_GRADES|GOOGLE_SHEET_SYLLABUS|WEB_PAGE|GIT_REPO (для ATTACH_SOURCE)",
      "factKind": "ORAL_UPDATE|ONE_OFF_RESULT|STATUS_NOTE",
      "infoCategory": "ANNOUNCEMENT|LINK|ORG_INFO|MATERIAL|OTHER",
      "sourceLabel": "из какого чата/топика/файла (если есть)",
      "dueIsoDate": "YYYY-MM-DD или null",
      "taskKind": "HOMEWORK|LAB|TEST|EXAM_QUESTION|OTHER",
      "hasLatePenalty": false,
      "metricId": "id счётчика если ADJUST_METRIC, иначе null",
      "metricDelta": 5.0,
      "temperature": "BURNING|ATTENTION|CALM или null",
      "sheetUrl": "точный URL если ATTACH_SOURCE или ATTACH_PERMANENT_SHEET, иначе null"
    }
  ]
}

Правила (строго по приоритету):
0. ПРИОРИТЕТ ДЕЙСТВИЙ: В ПЕРВУЮ ОЧЕРЕДЬ пытайся изменить реальную структуру/настройки предметов (CREATE_SUBJECT, UPDATE_SUBJECT_SETTINGS, ATTACH_SOURCE, DELETE_SUBJECT, ADD_DEADLINE, COMPLETE_DEADLINE, ADJUST_METRIC, SET_TEMPERATURE). ТОЛЬКО ВО ВТОРУЮ ОЧЕРЕДЬ (если это живой устный факт/статус/результат, который не выражается настройкой предмета, либо полезная справочная ссылка/новость) создавай ADD_FACT или ADD_INFO_NOTE. НЕ дублируй одно и то же изменение сразу и в UPDATE_SUBJECT_SETTINGS, и в ADD_FACT.
1. Используй ТОЛЬКО точные subjectId и metricId из списка ниже! Если в заголовке блока Telegram указано [ПРИВЯЗАН К ПРЕДМЕТУ: subjectId=...], используй именно этот subjectId (если сообщение явно не про другой предмет). Если указано [ПРИВЯЗАН К: Общее], используй ADD_INFO_NOTE с subjectId=null.
2. ПРИОРИТЕТ В TELEGRAM: Сообщения с пометкой [АДМИН/ПРЕПОД] — авторитетные (преподаватели, ассистенты, администраторы чатов). Извлекай факты, дедлайны, переносы и правила В ПЕРВУЮ ОЧЕРЕДЬ из них! Сообщения [студент] и строки «[контекст · ...]» в ветках reply нужны в основном чтобы понять, на какой вопрос ответил админ/преподаватель. НЕ принимай непроверенные догадки или вопросы студентов за официальные факты.
3. РАСПИСАНИЕ И НОВЫЕ ПРЕДМЕТЫ: Если студент прислал расписание (ссылка на сайт/HTML, Google-таблица, файл .ics/.html/.xlsx, скриншот или текст) или просит создать/импортировать курсы — создавай CREATE_SUBJECT для каждого нового предмета (указывай subjectName, assessmentFormat, targetGrade, examIsoDate, submissionDaysOfWeek 1=Пн..7=Вс, weeklyClassHours, а в detail — краткие правила). Если предмет уже есть в списке и нужно обновить его дни сдачи/экзамен/цель/правила — используй UPDATE_SUBJECT_SETTINGS (НЕ создавай дубликат!).
4. НАСТРОЙКА ПРЕДМЕТА: Если студент меняет правила, порог, цель, формат (зачёт/оценка), дату экзамена, дни практик, название или важность существующего курса — используй UPDATE_SUBJECT_SETTINGS. Если просит удалить/убрать курс — DELETE_SUBJECT.
5. ПОДКЛЮЧЕНИЕ ИСТОЧНИКОВ: Если студент просит прикрепить/добавить постоянную таблицу баллов, сайт курса или Git-репозиторий (в т.ч. к предмету, который создаётся этим же ответом — укажи точный subjectName!) — используй ATTACH_SOURCE (или ATTACH_PERMANENT_SHEET для Google-таблицы) с точным URL в sheetUrl и подходящим sourceType. Для разовой таблицы результатов одной КР/теста используй ADD_FACT с factKind="ONE_OFF_RESULT".
6. ЗАКРЫТИЕ РАБОТ: Если студент пишет, что сдал/сделал/закрыл работу (например «сдал ДЗ-4», «закрыл лабу 2», «написал КР»), создавай COMPLETE_DEADLINE с названием работы в title (и если назван балл/условие — дополнительно ADD_FACT, так как вброс студента имеет высший приоритет над устаревшей таблицей).
7. ДЕДЛАЙНЫ: Если упоминается дата будущей работы/сдачи/теста — вычисляй точную дату YYYY-MM-DD относительно «Сегодня» и создавай ADD_DEADLINE.
8. ИНФО И СЧЁТЧИКИ: Для справочной информации без дедлайна (ссылка, аудитория, консультации, слайды, оргвопросы) — ADD_INFO_NOTE с сохранением ссылок в detail. Для +/- к счётчику — ADJUST_METRIC с точным metricId. Для ручной оценки срочности («горит», «всё спокойно») — SET_TEMPERATURE.
9. Игнорируй остаточный флуд, шутки и пустые вопросы студентов без ответа преподавателя.
10. Внутри строк используй «ёлочки» вместо двойных кавычек.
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
                appendLine("- subjectId=${subj.id} | название=«${subj.name}» | формат=${subj.displayTargetLabel}$mStr")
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
