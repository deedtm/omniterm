package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.domain.model.CatalogTabKind
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.SheetSourceCatalog
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Builds the catalog-grounded compile-once prompt for a single course.
 * Instead of dumping 120 raw CSV columns and asking the LLM to count 0-based indices,
 * it presents a noise-filtered catalog of verified scalar columns (C1..Cn) and task groups (G1..Gm)
 * across ALL relevant tabs (primary + secondary), and asks for a tiny (~250-token) JSON response
 * referencing only those catalog IDs.
 */
object CourseBlueprintPromptBuilder {

    data class MaterialSourceBundle(
        val sourceId: String,
        val title: String,
        val docKind: String,
        val compactText: String,
    )

    fun buildCompilePrompt(
        profile: StudentProfile,
        subject: Subject,
        catalogs: List<SheetSourceCatalog>,
        materials: List<MaterialSourceBundle>,
        existingBlueprint: CourseBlueprint?,
        userInstruction: String = "",
        anonymize: Boolean = true,
        compactMode: Boolean = false,
        todayIsoDate: String = "",
        memoryEntries: List<SubjectMemoryEntry> = emptyList(),
        todayEpochDay: Long = 0L,
    ): Pair<String, String> {
        val system = """
Ты — настройщик курса в приложении OmniTerm.
На входе: предварительно разобранный каталог таблиц курса (уже без мусора и ID) с короткими идентификаторами колонок (C1, C2...) и серий заданий (G1, G2...) по ВСЕМ релевантным вкладкам, а также материалы и заметки студента.

Верни СТРОГО один валидный JSON без markdown и пояснений:
{
  "assessmentFormat": "GRADED|PASS_FAIL",
  "scoringMode": "NUMERIC|COLOR|EXAM_ONLY",
  "passThreshold": null,
  "targetThreshold": null,
  "shortRule": "1 короткое предложение: как сдаётся курс",
  "taskPolicy": "ONE_SHOT|RETAKEABLE|CONTINUOUS_POOL",
  "trackPeerComparison": true,
  "trackOpenTasks": false,
  "ignoreMidSemesterFailGrade": true,
  "sheetBindings": [
    {
      "sourceId": "точный id источника из каталога",
      "scoreMode": "SINGLE|SUM|NONE",
      "scoreColumnIds": ["C1"],
      "gradeColumnId": "C2",
      "admissionColumnId": null,
      "activeTaskGroupIds": ["G1"],
      "maxScore": null
    }
  ],
  "trackers": [
    {
      "id": "короткий_id_латиницей",
      "title": "Название счётчика/барьера",
      "unit": "задач",
      "target": 140.0,
      "maxWeeklyRate": 20.0,
      "isBarrier": true,
      "deadlineIsoDate": null,
      "sourceId": "id источника",
      "bindingId": "G2",
      "extractMode": "VALUE|COUNT_FILLED|SUM|MANUAL"
    }
  ],
  "upcomingEvents": [
    {"title": "Лабораторная 2", "dueIsoDate": "2026-12-18", "kind": "LAB"}
  ]
}

Правила выбора (строго):
1. Используй ТОЛЬКО ID из каталога (C1, C2..., G1, G2...) — НИКОГДА не выдумывай индексы или ID!
2. Итоговый балл (sheetBindings):
   - Если итоговая колонка помечена [ОШИБКА ФОРМУЛЫ], НИКОГДА не выбирай её! Вместо этого ставь scoreMode="SUM" и укажи в scoreColumnIds валидные подытоги (например, суммы за каждое ДЗ или полусеместры — можно с разных вкладок!).
   - Если в книге есть вкладка итогов/зачёта с актуальной суммой — смело выбирай её C-идентификатор.
   - Если ведомость оценивается по цветам ячеек (сырые очки условны, есть цветовой профиль) — ставь scoringMode="COLOR", trackPeerComparison=false.
   - Если таблиц с оценками нет — ставь scoringMode="EXAM_ONLY", sheetBindings=[].
3. Политика заданий (taskPolicy и trackOpenTasks):
   - ONE_SHOT: разовые ДЗ/тесты, которые сдаются 1 раз и не перерешиваются. Ставь trackOpenTasks=false, если старые работы уже закрыты.
   - CONTINUOUS_POOL: пул из десятков задач под общий барьер/квоту. Ставь trackOpenTasks=false, activeTaskGroupIds=[], а для барьера создай запись в trackers (например, bindingId="G..." + extractMode="COUNT_FILLED" или bindingId="C..." + extractMode="VALUE").
   - RETAKEABLE: работы, которые реально можно досдать (особенно если у группы G* есть пометка [есть колонки задержки D]). Тогда ставь trackOpenTasks=true и укажи нужную серию в activeTaskGroupIds.
4. Трекеры (trackers): добавляй ТОЛЬКО если у курса реально есть барьер, квота задач или лимит скорости в неделю. Если барьеров нет — верни trackers=[].
5. События (upcomingEvents): добавляй ТОЛЬКО будущие работы с ТОЧНОЙ датой YYYY-MM-DD (контрольные, лабы, коллоквиумы). НЕ добавляй вопросы к экзамену, список лекций или задачи без даты!
6. Пожелания студента имеют наивысший приоритет. Внутри строк используй «ёлочки».
        """.trimIndent()

        val matLimit = if (compactMode) 400 else 1200
        val maxScalarsPerTab = if (compactMode) 12 else 22
        val maxGroupsPerTab = if (compactMode) 5 else 8

        val user = buildString {
            if (todayIsoDate.isNotBlank()) appendLine("Сегодня: $todayIsoDate")
            appendLine("Предмет: ${subject.name} | Текущий формат: ${subject.displayTargetLabel} | Важность: ${subject.rules.importance.labelRu}")
            subject.examEpochDay?.let { epoch ->
                appendLine("Дата экзамена/зачёта: ${DateTimeUtils.formatIsoDate(epoch)}")
            }
            if (subject.rules.freeformNotes.isNotBlank()) {
                appendLine("Заметки студента: ${maybeMask(subject.rules.freeformNotes, profile, anonymize)}")
            }
            if (subject.rules.passThreshold.isNotBlank()) {
                appendLine("Порог: ${maybeMask(subject.rules.passThreshold, profile, anonymize)}")
            }
            if (subject.rules.gradingSystem.isNotBlank()) {
                appendLine("Правила оценивания: ${maybeMask(subject.rules.gradingSystem, profile, anonymize)}")
            }
            val freshMemories = memoryEntries
                .filter { it.category.feedsPlanner }
                .filter { if (todayEpochDay > 0L) it.decayTier(todayEpochDay) != MemoryDecayTier.EXPIRED else true }
                .sortedByDescending { it.observedAtEpochMs }
                .take(if (compactMode) 3 else 8)
            if (freshMemories.isNotEmpty()) {
                appendLine()
                appendLine("=== АКТУАЛЬНЫЙ КОНТЕКСТ СТУДЕНТА (ПРОВЕРЯЙ ДАТЫ) ===")
                freshMemories.forEach { m ->
                    val tier = if (todayEpochDay > 0L) m.decayTier(todayEpochDay).labelRu else "свежо"
                    val body = listOfNotNull(m.title.takeIf { it.isNotBlank() }, m.detail.takeIf { it.isNotBlank() }).joinToString(" — ")
                    appendLine("- [$tier · ${m.category.labelRu}] ${maybeMask(body, profile, anonymize).take(220)}")
                }
            }
            if (userInstruction.isNotBlank()) {
                appendLine()
                appendLine("=== ПОЖЕЛАНИЕ СТУДЕНТА (ВЫСШИЙ ПРИОРИТЕТ) ===")
                appendLine(maybeMask(userInstruction, profile, anonymize))
            }
            if (existingBlueprint != null && existingBlueprint.generatedBy != "HEURISTIC") {
                appendLine()
                appendLine("Прошлая настройка: format=${existingBlueprint.assessmentFormat}, scoring=${existingBlueprint.scoringMode}, policy=${existingBlueprint.urgencyPolicy.defaultTaskPolicy}, summary=${existingBlueprint.gradingSummary}")
            }

            if (catalogs.isNotEmpty()) {
                appendLine()
                appendLine("=== КАТАЛОГ ТАБЛИЦ ===")
                catalogs.forEach { cat ->
                    appendLine("Источник sourceId=${cat.sourceId} | «${maybeMask(cat.sourceTitle, profile, anonymize)}» (осн. вкладка: «${maybeMask(cat.primaryTabName, profile, anonymize)}»)")
                    if (cat.tabs.isEmpty()) {
                        appendLine("  (релевантных вкладок со студентом или расписанием не найдено)")
                    }
                    cat.tabs.forEach { tab ->
                        val tag = if (tab.isPrimary) "ОСН." else "ДОП."
                        when (tab.kind) {
                            CatalogTabKind.GRADE_ROSTER -> {
                                val studentTag = if (tab.studentFound) "студент найден, гр. ${tab.groupPeerCount} чел." else "студент не найден"
                                appendLine("  [$tag ВКЛАДКА «${tab.tabName}» · $studentTag]")
                                tab.scalars.take(maxScalarsPerTab).forEach { col ->
                                    val parts = mutableListOf<String>()
                                    if (col.isFormulaError) {
                                        parts += "[ОШИБКА ФОРМУЛЫ]"
                                    } else {
                                        val mine = col.studentRaw.ifBlank { "пусто" }
                                        parts += "у нас=«$mine»"
                                    }
                                    col.groupMedian?.let { parts += "мед=${fmtNum(it)}" }
                                    col.maxScore?.let { parts += "макс=${fmtNum(it)}" }
                                    if (col.colorBand.isNotBlank()) parts += "цвет=${col.colorBand}"
                                    appendLine("    ${col.id} [${SheetCoordUtils.indexToColLetters(col.columnIndex)}]: «${maybeMask(col.header, profile, anonymize)}» | ${parts.joinToString(" | ")}")
                                }
                                tab.groups.take(maxGroupsPerTab).forEach { grp ->
                                    val parts = mutableListOf<String>()
                                    parts += "${grp.columnCount} кол."
                                    parts += "заполнено ${grp.studentFilledCount}/${grp.columnCount}"
                                    grp.groupMedianFilled?.let { parts += "мед=${fmtNum(it)}" }
                                    grp.studentNumericSum?.let { parts += "сумма=${fmtNum(it)}" }
                                    if (grp.hasDelayColumns) parts += "[есть колонки задержки D]"
                                    if (grp.colorSummary.isNotBlank()) parts += "цвет=${grp.colorSummary}"
                                    val samples = if (grp.sampleHeaders.isNotEmpty()) {
                                        " | примеры: ${grp.sampleHeaders.joinToString(", ")}"
                                    } else {
                                        ""
                                    }
                                    appendLine("    ${grp.id}: серия «${grp.title}» (${parts.joinToString(", ")})$samples")
                                }
                            }
                            CatalogTabKind.SYLLABUS_SCHEDULE -> {
                                appendLine("  [$tag ВКЛАДКА «${tab.tabName}» · программа/даты]")
                                if (tab.extractedEvents.isNotEmpty()) {
                                    tab.extractedEvents.take(10).forEach { ev ->
                                        appendLine("    Событие: ${ev.title} (${ev.dueIsoDate ?: "без даты"}, ${ev.kind.name})")
                                    }
                                }
                                if (tab.syllabusNotes.isNotEmpty()) {
                                    tab.syllabusNotes.take(if (compactMode) 4 else 8).forEach { line ->
                                        appendLine("    Строка: ${maybeMask(line, profile, anonymize).take(140)}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (materials.isNotEmpty()) {
                appendLine()
                appendLine("=== МАТЕРИАЛЫ И ЗАМЕТКИ ===")
                materials.take(if (compactMode) 2 else 5).forEach { mat ->
                    appendLine("(${mat.docKind}) ${mat.title}: ${maybeMask(mat.compactText, profile, anonymize).take(matLimit)}")
                }
            }
        }
        return system to user
    }

    private fun fmtNum(v: Double): String {
        return if (abs(v - v.toLong()) < 0.05) {
            v.roundToInt().toString()
        } else {
            NumberFormatter.formatDecimal(v, 1)
        }
    }

    private fun maybeMask(text: String, profile: StudentProfile, anonymize: Boolean): String {
        return if (anonymize) {
            PromptAnonymizer.anonymizeText(
                text = text,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
            )
        } else {
            text
        }
    }
}
