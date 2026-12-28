package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.core.text.VolatileCellFilter
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.Subject
import kotlin.math.roundToInt

/**
 * Builds an anonymized Excel A1 coordinate grid prompt so the AI explicitly identifies
 * and pins exact cell coordinates (e.g. `DR7`, `DS7`, `DR2`) that subsequent syncs read
 * directly without heuristic column guessing.
 *
 * PRIVACY INVARIANT: Zero classmate names ever leave the device.
 */
object SheetCellPinningPromptBuilder {

    private val priorityHeaderKeywords = listOf(
        "итог", "total", "сумм", "оценк", "балл", "grade", "допуск", "зач",
        "семестр", "рейтинг", "очки", "score", "дз", "hw", "кр", "к/р", "лаб", "lab",
        "тест", "экз", "мидтерм", "бонус", "барьер", "порог", "макс", "max",
    )

    private val numberedSubTaskRegex = Regex("""^\d+(?:\.\d+)?[a-zа-я]?$""", RegexOption.IGNORE_CASE)
    private val studentIdRegex = Regex("""^\d{5,8}$""")

    fun build(
        sourceTitle: String,
        primaryTabName: String,
        primaryRows: List<List<String>>,
        primaryColors: List<List<String?>> = emptyList(),
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
        sampleFormulasByCol: Map<Int, String> = emptyMap(),
        profile: StudentProfile,
        subject: Subject? = null,
        anonymize: Boolean = true,
        compactMode: Boolean = false,
    ): Pair<String, String> {
        val system = """
Ты — эксперт по разбору учебных таблиц в OmniTerm.
Твоя задача: сначала определить, есть ли в таблице личные баллы/оценки/статусы студентов, и если да — вернуть ТОЧНЫЕ координаты ячеек (формат A1, например DR7, DS7, DR2). Приложение сохранит эти координаты и при каждом следующем обновлении будет читать данные СТРОГО из них.

Верни СТРОГО один валидный JSON без markdown и пояснений:
{
  "sheetKind": "GRADE_TABLE|SYLLABUS_TABLE",
  "studentRowExcel": 7,
  "scoreCell": null,
  "sumScoreCells": [],
  "maxScoreCell": null,
  "maxTotalScore": null,
  "gradeCell": null,
  "admissionCell": null,
  "extraCells": [],
  "useColorBasedEvaluation": false,
  "sheetNotes": "1 короткое пояснение, что находится в таблице и какие ячейки закреплены"
}

Правила (строго):
1. Сначала определи тип таблицы:
   - Если это программа курса, расписание, список тем, дедлайнов, вопросов к экзамену или справочный лист БЕЗ личных результатов студентов — верни "sheetKind": "SYLLABUS_TABLE", а "scoreCell", "maxScoreCell", "maxTotalScore", "gradeCell", "admissionCell" поставь null и "sumScoreCells": [].
   - Если это ведомость или трекер со студентами — верни "sheetKind": "GRADE_TABLE".
2. Даже в "GRADE_TABLE" числовые баллы НЕ обязательны! Если в таблице есть только оценки буквами/словами, статусы зачёта/допуска, посещаемость, галочки или цветовая разметка — ставь "scoreCell": null, "sumScoreCells": [], "maxScoreCell": null, "maxTotalScore": null. НИКОГДА не выдумывай и не притягивай колонку баллов.
3. Поле "sumScoreCells" используй ТОЛЬКО когда в таблице действительно ведутся числовые баллы в нескольких колонках, а итоговая колонка отсутствует или сломана. НИКОГДА не суммируй не-балловые колонки.
4. Копируй координаты "a1" ТОЧНО из списка ниже (например "DR7", "DS7"). НИКОГДА не выдумывай координаты!
5. Если в таблице есть итоговый балл — выбирай ИТОГОВЫЕ ячейки курса (обычно самые правые уникальные столбцы вроде «Баллы», «Итого», «Total», «Семестр»). НИКОГДА не выбирай ячейку промежуточного ДЗ или контрольной (например «ДЗ №3 > Оценка»).
6. Никогда не выбирай ячейку с ошибкой формулы (#REF!, #VALUE!, #N/A) или 5-8-значный ИСУ ID.
7. Если ячейка находится в строке студента в таблице — "isFixed": false (при сдвиге строк приложение отследит твою строку). Если это фиксированная ячейка максимума или сводки — "isFixed": true.
8. Если нужная ячейка стоит на дополнительном листе — укажи точное имя листа в "tab" (иначе null).
9. Внутри строк используй «ёлочки» вместо двойных кавычек.
        """.trimIndent()

        val maxColsPerTab = if (compactMode) 24 else 48
        val guaranteedRightCols = if (compactMode) 10 else 16

        val user = buildString {
            subject?.let {
                appendLine("Курс: ${it.name} | Формат: ${it.displayTargetLabel}")
                if (it.rules.gradingSystem.isNotBlank()) {
                    appendLine("Правила: ${maybeMask(it.rules.gradingSystem.take(220), profile, anonymize)}")
                }
            }
            appendLine("Источник: «${maybeMask(sourceTitle, profile, anonymize)}»")
            appendLine()

            appendTabSnapshot(
                tabName = primaryTabName.ifBlank { "Основной лист" },
                isPrimary = true,
                rows = primaryRows,
                colors = primaryColors,
                sampleFormulasByCol = sampleFormulasByCol,
                profile = profile,
                anonymize = anonymize,
                maxCols = maxColsPerTab,
                guaranteedRightCols = guaranteedRightCols,
            )

            secondaryTabs.entries.take(if (compactMode) 1 else 3).forEach { (tabName, pair) ->
                val (tabRows, tabColors) = pair
                if (tabRows.isEmpty()) return@forEach
                val tabHeuristic = HeuristicSheetSchemaDetector.detect(tabRows, profile.fullName, profile.groupCode)
                val tabTargetRow = findTargetRowIndex(tabRows, tabHeuristic.nameColumnIndex, profile.fullName)
                if (tabTargetRow == null && HeuristicSheetSchemaDetector.isStudentRoster(tabRows)) {
                    return@forEach
                }
                appendLine()
                appendTabSnapshot(
                    tabName = tabName,
                    isPrimary = false,
                    rows = tabRows,
                    colors = tabColors,
                    sampleFormulasByCol = emptyMap(),
                    profile = profile,
                    anonymize = anonymize,
                    maxCols = if (compactMode) 14 else 24,
                    guaranteedRightCols = 8,
                )
            }
        }
        return system to user
    }

    private fun StringBuilder.appendTabSnapshot(
        tabName: String,
        isPrimary: Boolean,
        rows: List<List<String>>,
        colors: List<List<String?>>,
        sampleFormulasByCol: Map<Int, String>,
        profile: StudentProfile,
        anonymize: Boolean,
        maxCols: Int,
        guaranteedRightCols: Int,
    ) {
        if (rows.isEmpty()) return
        val heuristic = HeuristicSheetSchemaDetector.detect(rows, profile.fullName, profile.groupCode)
        val headerRowCount = heuristic.headerRowCount.coerceIn(1, 5)
        val dataStartRow = heuristic.dataStartRow.coerceIn(1, rows.size)
        val maxColsInSheet = (rows.take(headerRowCount) + rows.drop(dataStartRow).take(20))
            .maxOfOrNull { it.size } ?: 0
        val stackedHeaders = HeuristicSheetSchemaDetector.buildStackedColumnHeaders(rows.take(headerRowCount), maxColsInSheet)
        val leafCounts = stackedHeaders
            .map { it.substringAfterLast(" > ").trim().lowercase() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()

        val studentRowIdx = findTargetRowIndex(rows, heuristic.nameColumnIndex, profile.fullName)
        val tag = if (isPrimary) "ОСН. ЛИСТ" else "ДОП. ЛИСТ"
        appendLine("=== $tag: «$tabName» (строк: ${rows.size}, колонок: $maxColsInSheet, шапка: 1..$headerRowCount, данные со строки: ${dataStartRow + 1}) ===")
        if (studentRowIdx != null) {
            appendLine("Строка студента (>>> Я <<<): Excel Row ${studentRowIdx + 1} (индекс $studentRowIdx)")
        } else {
            appendLine("Строка студента не найдена по ФИО (покажите ключевые колонки/ячейки).")
        }

        val extraPiiCols = (0 until maxColsInSheet).filter { col ->
            val hdrLow = stackedHeaders.getOrNull(col).orEmpty().lowercase()
            CanonicalSheetApplier.isIdentityOrContactHeader(hdrLow)
        }
        val excluded = setOfNotNull(heuristic.nameColumnIndex, heuristic.groupColumnIndex) + extraPiiCols
        val selectedCols = pickCoordinateColumns(
            maxColsInSheet = maxColsInSheet,
            rows = rows,
            dataStartRow = dataStartRow,
            stackedHeaders = stackedHeaders,
            leafCounts = leafCounts,
            excludedCols = excluded,
            sampleFormulasByCol = sampleFormulasByCol,
            maxCols = maxCols,
            guaranteedRightCols = guaranteedRightCols,
        )

        val peerRows = rows.mapIndexedNotNull { idx, r ->
            if (idx < dataStartRow || idx == studentRowIdx) null
            else r.takeIf { it.getOrNull(heuristic.nameColumnIndex)?.isNotBlank() == true }
        }

        appendLine("Колонки и точные координаты A1:")
        for (col in selectedCols) {
            val letter = SheetCoordUtils.indexToColLetters(col)
            val rawHdr = stackedHeaders.getOrNull(col)?.takeIf { it.isNotBlank() }
                ?: rows.take(headerRowCount).mapNotNull { it.getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }.joinToString(" > ")
            val hdr = maybeMask(rawHdr.ifBlank { "Колонка $letter" }.take(56), profile, anonymize)
            val isUnique = (leafCounts[rawHdr.substringAfterLast(" > ").trim().lowercase()] ?: 0) == 1

            val parts = mutableListOf<String>()
            if (isUnique && isPriorityHeader(rawHdr)) parts += "[ИТОГ/УНИК]"

            if (studentRowIdx != null) {
                val a1 = SheetCoordUtils.formatA1(studentRowIdx, col)
                val myRaw = cleanCell(rows.getOrNull(studentRowIdx)?.getOrNull(col).orEmpty())
                val shown = if (studentIdRegex.matches(myRaw)) "[ID]" else myRaw.ifBlank { "пусто" }
                parts += "$a1=«$shown»"
                val color = CellColorAnalyzer.analyze(colors.getOrNull(studentRowIdx)?.getOrNull(col))
                if (color != null && color.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE) {
                    parts += "цвет=${color.band.name}"
                }
            }

            // Show header numeric max candidate with exact A1 coordinate if present
            val headerMax = rows.take(headerRowCount).mapIndexedNotNull { rIdx, r ->
                val v = cleanCell(r.getOrNull(col).orEmpty())
                val num = HeuristicSheetSchemaDetector.parseLocaleDouble(v)
                if (num != null && num > 0.0 && num <= 1000.0) {
                    "${SheetCoordUtils.formatA1(rIdx, col)}=$v"
                } else {
                    null
                }
            }.lastOrNull()
            if (headerMax != null) parts += "шапка_число:$headerMax"

            // Anonymized peer statistics (0 peer names!)
            val peerNums = peerRows.mapNotNull { r ->
                val cell = r.getOrNull(col)?.trim().orEmpty()
                if (cell.isEmpty() || HeuristicSheetSchemaDetector.isFormulaError(cell) || studentIdRegex.matches(cell)) null
                else HeuristicSheetSchemaDetector.parseLocaleDouble(cell)
            }.sorted()
            if (peerNums.isNotEmpty()) {
                val med = peerNums[peerNums.size / 2]
                parts += "мед=${fmtNum(med)}, диап=${fmtNum(peerNums.first())}..${fmtNum(peerNums.last())}"
            } else {
                val samplePeers = peerRows.take(2).mapIndexedNotNull { i, r ->
                    val cell = cleanCell(r.getOrNull(col).orEmpty())
                    when {
                        cell.isBlank() -> null
                        studentIdRegex.matches(cell) -> "Студ#${i + 1}:[ID]"
                        CanonicalSheetApplier.looksLikePersonalNameOrHandle(cell) -> "Студ#${i + 1}:[скрыто]"
                        else -> "Студ#${i + 1}:«${cell.take(18)}»"
                    }
                }
                if (samplePeers.isNotEmpty()) parts += samplePeers.joinToString(",")
            }

            sampleFormulasByCol[col]?.takeIf { it.isNotBlank() }?.let { f ->
                parts += "форм:=${f.take(36)}"
            }

            appendLine("- $letter («$hdr»): ${parts.joinToString(" | ")}")
        }
    }

    private fun pickCoordinateColumns(
        maxColsInSheet: Int,
        rows: List<List<String>>,
        dataStartRow: Int,
        stackedHeaders: List<String>,
        leafCounts: Map<String, Int>,
        excludedCols: Set<Int>,
        sampleFormulasByCol: Map<Int, String>,
        maxCols: Int,
        guaranteedRightCols: Int,
    ): List<Int> {
        val nonEmptyCols = (0 until maxColsInSheet.coerceAtMost(260)).filter { col ->
            if (col in excludedCols) return@filter false
            val hasData = rows.drop(dataStartRow).take(25).any { it.getOrNull(col)?.isNotBlank() == true }
            val hasHdr = stackedHeaders.getOrNull(col)?.isNotBlank() == true
            hasData || hasHdr || col in sampleFormulasByCol
        }
        if (nonEmptyCols.size <= maxCols) return nonEmptyCols

        val rightmost = nonEmptyCols.takeLast(guaranteedRightCols).toSet()
        val scored = nonEmptyCols.map { col ->
            val hdr = stackedHeaders.getOrNull(col).orEmpty()
            val leaf = hdr.substringAfterLast(" > ").trim().lowercase()
            val isUnique = leaf.isNotBlank() && (leafCounts[leaf] ?: 0) == 1
            val isSubTask = numberedSubTaskRegex.matches(leaf)
            val hasError = rows.drop(dataStartRow).take(15).any {
                HeuristicSheetSchemaDetector.isFormulaError(it.getOrNull(col).orEmpty())
            }
            val score = when {
                col in rightmost -> 200
                isUnique && isPriorityHeader(hdr) -> 160
                hasError -> 120
                isPriorityHeader(hdr) && !isSubTask -> 95
                col in sampleFormulasByCol && !isSubTask -> 75
                !isSubTask && hdr.isNotBlank() -> 40
                else -> 10
            }
            col to score
        }

        return scored
            .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenByDescending { it.first })
            .take(maxCols)
            .map { it.first }
            .sorted()
    }

    private fun findTargetRowIndex(
        rows: List<List<String>>,
        nameCol: Int,
        userFullName: String,
    ): Int? {
        if (userFullName.isBlank()) return null
        val colsToTry = (listOf(nameCol) + (0..3)).distinct().filter { it >= 0 }
        var bestIdx: Int? = null
        var bestScore = 0.0
        for (rIdx in rows.indices) {
            val row = rows[rIdx]
            for (c in colsToTry) {
                val cell = row.getOrNull(c)?.trim().orEmpty()
                if (cell.isEmpty()) continue
                val sc = FuzzyNameMatcher.matchScore(userFullName, cell)
                if (sc > bestScore) {
                    bestScore = sc
                    bestIdx = rIdx
                }
            }
        }
        return if (bestScore >= 0.82) bestIdx else null
    }

    private fun isPriorityHeader(header: String): Boolean {
        val low = header.lowercase()
        return priorityHeaderKeywords.any { low.contains(it) }
    }

    private fun cleanCell(raw: String): String {
        val stripped = VolatileCellFilter.stripVolatileCells(listOf(raw)).firstOrNull().orEmpty()
        return stripped.replace('\n', ' ').replace('|', '/').replace(Regex("\\s+"), " ").trim().take(28)
    }

    private fun fmtNum(v: Double): String {
        return if (kotlin.math.abs(v - v.toLong()) < 0.01) {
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
