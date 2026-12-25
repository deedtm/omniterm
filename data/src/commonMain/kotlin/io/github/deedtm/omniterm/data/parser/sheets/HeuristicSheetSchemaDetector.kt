package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.VolatileCellFilter
import io.github.deedtm.omniterm.domain.model.MappedTaskColumn
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.TotalScoreMode

/**
 * Deterministic zero-token schema detector for heterogeneous university grade & syllabus sheets.
 */
object HeuristicSheetSchemaDetector {

    private val groupCodeRegex = Regex("""^[A-ZА-Я]{1,4}\d{3,5}[A-ZА-Я]?$""", RegexOption.IGNORE_CASE)
    private val cyrillicNameRegex = Regex("""^[А-ЯЁA-Z][а-яёa-z-]+\s+[А-ЯЁA-Z][а-яёa-z-]+(\s+[А-ЯЁA-Z][а-яёa-z-]+)?$""")
    private val studentIdValueRegex = Regex("""^\d{5,8}$""")
    private val formulaErrorRegex = Regex("""^#(REF|VALUE|NAME|N/A|DIV/0|ERROR|NUM|NULL)!?\??$|^Err:.*""", RegexOption.IGNORE_CASE)
    private val retakeColRegex = Regex("""^зач[её]т\s*[012]$""")
    private val gradeTokenRegex = Regex("""^([A-F][+-]?|FX|F\s*-\s*[A-F]|[2-5][+-]?)$""", RegexOption.IGNORE_CASE)
    private val alphaWordRegex = Regex("""^[A-Za-zА-Яа-яЁё.\s-]{3,}$""")
    private val wordIdHeaderRegex = Regex("""\bid\b""", RegexOption.IGNORE_CASE)

    fun detect(
        rows: List<List<String>>,
        userFullName: String,
        userGroupCode: String,
    ): SheetSchemaMapping {
        if (rows.isEmpty()) {
            return SheetSchemaMapping(sheetKind = SheetKind.SYLLABUS_TABLE)
        }

        val scanLimit = rows.size.coerceAtMost(25)
        var detectedNameCol = findNameColumn(rows, scanLimit, userFullName)
        var dataStartRow = findDataStartRow(rows, detectedNameCol, userFullName)

        if (detectedNameCol == null || dataStartRow == null) {
            // Secondary scan across rows for group code / student names
            val fallback = findByStudentPattern(rows)
            if (fallback != null) {
                detectedNameCol = fallback.first
                dataStartRow = fallback.second
            }
        }

        val headerFingerprint = computeHeaderFingerprint(rows, dataStartRow ?: rows.size.coerceAtMost(5))

        if (detectedNameCol == null || dataStartRow == null) {
            return SheetSchemaMapping(
                sheetKind = SheetKind.SYLLABUS_TABLE,
                headerRowCount = rows.size.coerceAtMost(1),
                dataStartRow = 1.coerceAtMost(rows.size),
                headerFingerprint = headerFingerprint,
                generatedBy = "HEURISTIC",
            )
        }

        val headerRowCount = dataStartRow.coerceIn(1, 6)
        val headerRows = rows.take(headerRowCount)
        val maxCols = (headerRows + rows.drop(dataStartRow).take(15)).maxOfOrNull { it.size } ?: 0
        val stackedHeaders = buildStackedColumnHeaders(headerRows, maxCols)
        val maxScoreByCol = detectMaxScoresRow(headerRows, maxCols)

        val leafHeaderCounts = stackedHeaders
            .map { it.substringAfterLast(" > ").trim().lowercase() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()

        val groupCol = findGroupColumn(rows, dataStartRow, maxCols, stackedHeaders, userGroupCode, detectedNameCol)
        val totalDetection = detectTotalColumns(
            rows = rows,
            dataStartRow = dataStartRow,
            headers = stackedHeaders,
            leafHeaderCounts = leafHeaderCounts,
            exclude = setOfNotNull(detectedNameCol, groupCol),
        )
        val totalCol = totalDetection.singleColumnIndex
        val sumCols = totalDetection.sumColumnIndices
        val reservedTotals = listOfNotNull(totalCol) + sumCols

        val gradeCol = findColumnByKeywords(
            stackedHeaders,
            listOf("оценка", "grade", "итоговая"),
            exclude = (setOfNotNull(detectedNameCol, groupCol) + reservedTotals),
            preferRightmost = true,
        ) { col ->
            val leaf = stackedHeaders[col].substringAfterLast(" > ").trim().lowercase()
            (leafHeaderCounts[leaf] ?: 0) < 2 &&
                !isLikelyStudentIdColumn(rows, dataStartRow, col, stackedHeaders[col]) &&
                !hasLikelyIdValues(rows, dataStartRow, col)
        } ?: findColumnByKeywords(
            stackedHeaders,
            listOf("семестр", "итог"),
            exclude = (setOfNotNull(detectedNameCol, groupCol) + reservedTotals),
            preferRightmost = true,
        ) { col ->
            val leaf = stackedHeaders[col].substringAfterLast(" > ").trim().lowercase()
            (leafHeaderCounts[leaf] ?: 0) < 2 &&
                isValidScoreColumn(rows, dataStartRow, col, stackedHeaders[col], rejectConstant = true)
        }
        val admissionCol = findColumnByKeywords(
            stackedHeaders,
            listOf("допуск", "недопуск", "барьер", "зачет", "зачёт", "задолж"),
            exclude = (setOfNotNull(detectedNameCol, groupCol, gradeCol) + reservedTotals),
        ) { col ->
            !isLikelyStudentIdColumn(rows, dataStartRow, col, stackedHeaders[col]) &&
                !retakeColRegex.matches(stackedHeaders[col].split(" > ").last().trim().lowercase())
        }
        val commentCols = detectCommentColumns(
            rows,
            dataStartRow,
            maxCols,
            stackedHeaders,
            setOfNotNull(detectedNameCol, groupCol, gradeCol, admissionCol) + reservedTotals,
        )

        val reserved = setOfNotNull(detectedNameCol, groupCol, gradeCol, admissionCol) + reservedTotals + commentCols
        val taskColumns = mutableListOf<MappedTaskColumn>()
        var pendingDelayCol: Pair<String, Int>? = null
        for (c in 0 until maxCols) {
            if (c in reserved) continue
            val headerLabel = stackedHeaders.getOrNull(c).orEmpty()
            if (headerLabel.isBlank()) continue
            if (isMetaColumn(headerLabel, rows, dataStartRow, c)) continue

            val parts = headerLabel.split(" > ")
            val category = if (parts.size > 1) parts.dropLast(1).joinToString(" > ") else ""
            val title = parts.lastOrNull()?.take(48).orEmpty()
            if (title.isBlank()) continue

            if (isDelaySubColumn(title, rows, dataStartRow, c)) {
                val prevIdx = taskColumns.lastIndex
                val prev = taskColumns.getOrNull(prevIdx)
                if (prev != null &&
                    prev.delayColumnIndex == null &&
                    (c - prev.columnIndex <= 2) &&
                    (category.isBlank() || prev.category == category || category.contains(prev.title, ignoreCase = true))
                ) {
                    taskColumns[prevIdx] = prev.copy(delayColumnIndex = c)
                } else {
                    pendingDelayCol = category to c
                }
                continue
            }

            val attachedPendingDelay = pendingDelayCol?.let { (pendingCat, delayIdx) ->
                if ((c - delayIdx <= 2) && (pendingCat == category || pendingCat.contains(title, ignoreCase = true))) {
                    pendingDelayCol = null
                    delayIdx
                } else {
                    null
                }
            }

            taskColumns.add(
                MappedTaskColumn(
                    columnIndex = c,
                    title = title,
                    category = category.take(40),
                    maxScore = maxScoreByCol[c],
                    delayColumnIndex = attachedPendingDelay,
                ),
            )
            if (taskColumns.size >= 160) break
        }

        val maxTotal = when (totalDetection.mode) {
            TotalScoreMode.SINGLE_COLUMN -> totalCol?.let { maxScoreByCol[it] }
            TotalScoreMode.SUM_OF_COLUMNS -> {
                val partMaxes = sumCols.mapNotNull { maxScoreByCol[it] }
                if (partMaxes.size == sumCols.size && partMaxes.isNotEmpty()) partMaxes.sum() else null
            }
            TotalScoreMode.NONE -> null
        }

        return SheetSchemaMapping(
            sheetKind = SheetKind.GRADE_TABLE,
            headerRowCount = headerRowCount,
            dataStartRow = dataStartRow,
            nameColumnIndex = detectedNameCol,
            groupColumnIndex = groupCol,
            totalScoreColumnIndex = totalCol,
            totalScoreMode = totalDetection.mode,
            sumScoreColumnIndices = sumCols,
            maxTotalScore = maxTotal,
            gradeColumnIndex = gradeCol,
            admissionColumnIndex = admissionCol,
            commentColumnIndices = commentCols,
            taskColumns = taskColumns,
            headerFingerprint = headerFingerprint,
            generatedBy = "HEURISTIC",
        )
    }

    fun computeHeaderFingerprint(rows: List<List<String>>, headerRowsCount: Int): String {
        val sample = rows.take(headerRowsCount.coerceIn(1, 6))
            .map(VolatileCellFilter::stripVolatileCells)
            .joinToString("\n") { row -> row.take(60).joinToString("|") { it.trim() } }
        return ContentHasher.sha256(sample)
    }

    private fun findNameColumn(rows: List<List<String>>, limit: Int, userFullName: String): Int? {
        for (r in 0 until limit) {
            val row = rows[r]
            for (c in 0 until row.size.coerceAtMost(4)) {
                val cell = row[c].trim()
                val low = cell.lowercase()
                if (low == "фио" || low == "студент" || low.startsWith("фамилия")) {
                    return c
                }
                if (userFullName.isNotBlank() && FuzzyNameMatcher.matchScore(userFullName, cell) >= 0.82) {
                    return c
                }
            }
        }
        return null
    }

    private fun findDataStartRow(rows: List<List<String>>, nameCol: Int?, userFullName: String): Int? {
        if (nameCol == null) return null
        for (r in rows.indices.take(25)) {
            val cell = rows[r].getOrNull(nameCol)?.trim().orEmpty()
            if (cell.isBlank()) continue
            if (userFullName.isNotBlank() && FuzzyNameMatcher.matchScore(userFullName, cell) >= 0.82) {
                // Walk upward to find first student row right below header
                var firstData = r
                while (firstData > 1) {
                    val prev = rows[firstData - 1].getOrNull(nameCol)?.trim().orEmpty()
                    if (cyrillicNameRegex.matches(prev)) {
                        firstData--
                    } else {
                        break
                    }
                }
                return firstData
            }
            if (cyrillicNameRegex.matches(cell) && !cell.lowercase().contains("итого")) {
                return r
            }
        }
        return null
    }

    internal fun isStudentRoster(rows: List<List<String>>): Boolean = findByStudentPattern(rows) != null

    private fun findByStudentPattern(rows: List<List<String>>): Pair<Int, Int>? {
        val countsByCol = IntArray(4)
        val firstRowByCol = IntArray(4) { -1 }
        for (r in rows.indices.take(30)) {
            val row = rows[r]
            for (c in 0 until row.size.coerceAtMost(4)) {
                val cell = row[c].trim()
                if (cyrillicNameRegex.matches(cell)) {
                    countsByCol[c]++
                    if (firstRowByCol[c] == -1) firstRowByCol[c] = r
                }
            }
        }
        val bestCol = countsByCol.indices.maxByOrNull { countsByCol[it] } ?: return null
        return if (countsByCol[bestCol] >= 3) bestCol to firstRowByCol[bestCol] else null
    }

    private fun findGroupColumn(
        rows: List<List<String>>,
        dataStartRow: Int,
        maxCols: Int,
        headers: List<String>,
        userGroupCode: String,
        nameCol: Int,
    ): Int? {
        findColumnByKeywords(headers, listOf("группа", "group"), exclude = setOf(nameCol))?.let { return it }

        for (c in 0 until maxCols.coerceAtMost(5)) {
            if (c == nameCol) continue
            var hits = 0
            for (r in dataStartRow until (dataStartRow + 10).coerceAtMost(rows.size)) {
                val cell = rows[r].getOrNull(c)?.trim().orEmpty()
                if ((userGroupCode.isNotBlank() && FuzzyNameMatcher.groupsMatch(cell, userGroupCode)) ||
                    groupCodeRegex.matches(cell.replace("М", "M"))
                ) {
                    hits++
                }
            }
            if (hits >= 2) return c
        }
        return null
    }

    internal fun buildStackedColumnHeaders(headerRows: List<List<String>>, maxCols: Int): List<String> {
        if (headerRows.isEmpty()) return emptyList()
        // Carry forward non-empty parent headers horizontally for merged-header CSV rows,
        // skipping multiline grading legends / oversized instructions and Excel serial dates.
        val expandedRows = headerRows.mapIndexed { rowIdx, row ->
            var lastParent = ""
            List(maxCols) { colIdx ->
                val rawOriginal = row.getOrNull(colIdx)?.trim().orEmpty()
                val collapsed = rawOriginal.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
                val isInstructionBlob = rawOriginal.length > 80 || rawOriginal.count { it == '\n' } >= 2
                val numVal = parseLocaleDouble(collapsed)
                val isExcelSerialDate = numVal != null && numVal in 40000.0..55000.0
                if (collapsed.isNotBlank() && !isInstructionBlob && !isExcelSerialDate) {
                    if (rowIdx < headerRows.size - 1 &&
                        collapsed != "<" &&
                        collapsed.length <= 48 &&
                        numVal == null
                    ) {
                        lastParent = collapsed
                    }
                    collapsed
                } else if (rowIdx == 0 && lastParent.isNotBlank()) {
                    lastParent
                } else {
                    ""
                }
            }
        }

        return List(maxCols) { colIdx ->
            val segments = mutableListOf<String>()
            for (r in expandedRows.indices) {
                val v = expandedRows[r][colIdx]
                if (v.isBlank() || v == "<" || parseLocaleDouble(v) != null) continue
                if (segments.lastOrNull() != v) segments.add(v.take(56))
            }
            segments.joinToString(" > ")
        }
    }

    internal fun detectMaxScoresRow(headerRows: List<List<String>>, maxCols: Int): Map<Int, Double> {
        val result = HashMap<Int, Double>()
        for (row in headerRows.reversed()) {
            var numericCells = 0
            val candidates = HashMap<Int, Double>()
            for (c in 0 until row.size.coerceAtMost(maxCols)) {
                val parsed = parseLocaleDouble(row[c])
                if (parsed != null && parsed > 0.0) {
                    numericCells++
                    candidates[c] = parsed
                }
            }
            if (numericCells >= 3) {
                result.putAll(candidates)
                break
            }
        }
        return result
    }

    private data class TotalColumnDetection(
        val mode: TotalScoreMode,
        val singleColumnIndex: Int?,
        val sumColumnIndices: List<Int>,
    )

    private fun detectTotalColumns(
        rows: List<List<String>>,
        dataStartRow: Int,
        headers: List<String>,
        leafHeaderCounts: Map<String, Int>,
        exclude: Set<Int>,
    ): TotalColumnDetection {
        val strongGlobalPriority = listOf(
            "итоговый балл",
            "общий балл",
            "сумма баллов",
            "итого за",
            "итог за",
            "total score",
            "grand total",
            "основные баллы",
            "итог",
            "итого",
            "total",
            "всего",
            "баллы",
            "семестровый",
            "семестр",
            "рейтинг",
            "сумма",
            "балл",
            "очки",
        )
        val unitPrefixHints = listOf("дз", "hw", "лаб", "lab", "тема", "блок", "модул", "недел", "задач", "раздел", "к/р", "кр", "тест", "практик", "quiz", "task")
        val numberedUnitRegex = Regex("""(?:дз|hw|лаб\w*|lab|к/?р|тест\w*|задач\w*|практ\w*|недел\w*|модул\w*|№)\s*[-–#.]?\s*\d+""", RegexOption.IGNORE_CASE)

        fun hasUnitPrefix(fullHeader: String): Boolean {
            val low = fullHeader.lowercase()
            if (numberedUnitRegex.containsMatchIn(low)) return true
            if (!fullHeader.contains(" > ")) {
                return unitPrefixHints.any { low.contains(it) }
            }
            val prefix = fullHeader.substringBeforeLast(" > ").lowercase()
            return unitPrefixHints.any { prefix.contains(it) }
        }

        fun isDisqualifiedTotalHeader(fullHeader: String): Boolean {
            val low = fullHeader.lowercase()
            val leaf = low.substringAfterLast(" > ").trim()
            return leaf == "min" || leaf == "max" || leaf == "мин" || leaf == "макс" ||
                low.contains("максим") || low.contains("минимум") ||
                low.contains("порог") || low.contains("штраф") || low.contains("вес")
        }

        val globalMatches = mutableListOf<Int>()
        for (kw in strongGlobalPriority) {
            // Iterate rightmost-first: university sheets put course-level totals on the far right (e.g. DR/DS).
            for (c in headers.indices.reversed()) {
                if (c in exclude) continue
                val h = headers[c]
                if (h.isBlank() || isDisqualifiedTotalHeader(h)) continue
                val leaf = h.substringAfterLast(" > ").trim().lowercase()
                // A leaf header repeated >= 2 times across the sheet (e.g. per-HW "Сумма") is a subtotal, never a single global total.
                if ((leafHeaderCounts[leaf] ?: 0) >= 2) continue
                val fullLow = h.lowercase()
                val matchesKw = leaf.contains(kw) || fullLow.contains(kw)
                if (matchesKw && !hasUnitPrefix(h) && c !in globalMatches) {
                    globalMatches.add(c)
                }
            }
        }

        val validGlobalCol = globalMatches.firstOrNull { col ->
            isValidScoreColumn(rows, dataStartRow, col, headers[col], rejectConstant = true)
        }
        if (validGlobalCol != null) {
            return TotalColumnDetection(
                mode = TotalScoreMode.SINGLE_COLUMN,
                singleColumnIndex = validGlobalCol,
                sumColumnIndices = emptyList(),
            )
        }

        // Global total either doesn't exist or its formula cells are broken (#REF! / #VALUE!).
        // Collect per-assignment subtotal columns that EITHER share an identically repeated subtotal
        // leaf name (e.g. 9x "Сумма" across HW/KR blocks) OR have a hierarchical parent header (" > ")
        // ending in a subtotal keyword (e.g. "ДЗ 1 > Сумма", "КР 1 > Баллы").
        val subtotalKeywords = listOf("сумма", "баллы", "балл", "итого", "итог", "total", "score", "очки")
        val validSubtotals = headers.indices.filter { c ->
            if (c in exclude) return@filter false
            val h = headers[c]
            if (h.isBlank() || isDisqualifiedTotalHeader(h)) return@filter false
            val leaf = h.substringAfterLast(" > ").trim().lowercase()
            val isRepeatedOrHierarchical = (leafHeaderCounts[leaf] ?: 0) >= 2 || h.contains(" > ")
            isRepeatedOrHierarchical &&
                subtotalKeywords.any { leaf == it || leaf.contains(it) } &&
                isValidScoreColumn(rows, dataStartRow, c, h, rejectConstant = false)
        }
        if (validSubtotals.size >= 2) {
            return TotalColumnDetection(
                mode = TotalScoreMode.SUM_OF_COLUMNS,
                singleColumnIndex = null,
                sumColumnIndices = validSubtotals,
            )
        }

        return TotalColumnDetection(
            mode = TotalScoreMode.SINGLE_COLUMN,
            singleColumnIndex = null,
            sumColumnIndices = emptyList(),
        )
    }

    private fun findColumnByKeywords(
        headers: List<String>,
        keywords: List<String>,
        exclude: Set<Int>,
        preferRightmost: Boolean = false,
        predicate: (Int) -> Boolean = { true },
    ): Int? {
        val order = if (preferRightmost) headers.indices.reversed() else headers.indices
        for (kw in keywords) {
            val match = order.firstOrNull { c ->
                c !in exclude && headers[c].lowercase().contains(kw) && predicate(c)
            }
            if (match != null) return match
        }
        return null
    }

    private fun detectCommentColumns(
        rows: List<List<String>>,
        dataStartRow: Int,
        maxCols: Int,
        headers: List<String>,
        exclude: Set<Int>,
    ): List<Int> {
        val cols = mutableListOf<Int>()
        for (c in 0 until maxCols) {
            if (c in exclude) continue
            val h = headers.getOrNull(c)?.lowercase().orEmpty()
            if (h.contains("коммент") || h.contains("примечан") || h.contains("замечан") || h.contains("comment")) {
                cols.add(c)
                continue
            }
            var longTextCount = 0
            for (r in dataStartRow until (dataStartRow + 15).coerceAtMost(rows.size)) {
                val v = rows[r].getOrNull(c)?.trim().orEmpty()
                if (v.length >= 18 && v.contains(' ') && parseLocaleDouble(v) == null) {
                    longTextCount++
                }
            }
            if (longTextCount >= 2) cols.add(c)
        }
        return cols
    }

    private fun isMetaColumn(header: String, rows: List<List<String>>, dataStartRow: Int, col: Int): Boolean {
        val low = header.lowercase()
        val leaf = low.substringAfterLast(" > ").trim()
        val technicalLeafTokens = setOf(
            "№", "#", "*", "-", "=", "+", "/", "|", "<", ">", "url", "id", "isu", "ису",
            "п", "у", "б", "a", "b", "n", "min", "max", "мин", "макс", "порог", "вес", "коэф", "коэфф",
        )
        if (leaf in technicalLeafTokens ||
            (leaf.length == 1 && !leaf[0].isLetterOrDigit()) ||
            retakeColRegex.matches(leaf)
        ) {
            return true
        }
        val metaSubstrings = listOf(
            "препод", "teacher", "lecturer", "instructor", "ментор", "куратор", "ассистент",
            "день недели", "аудитор", "telegram", "телеграм", "гитхаб", "github", "почта", "email",
            "пересдач", "допса", "зачетк", "запись на экзамен",
        )
        if (metaSubstrings.any { low.contains(it) }) return true
        // Skip sub-columns under retake/exam-attempt groups (e.g. "Зачет 0 > Б", "Пересдача 2 > #")
        val parentParts = low.split(" > ").dropLast(1)
        if (parentParts.any { p -> retakeColRegex.matches(p.trim()) || p.contains("пересдач") }) {
            return true
        }
        if (isLikelyStudentIdColumn(rows, dataStartRow, col, header)) return true

        val firstFew = (dataStartRow until (dataStartRow + 5).coerceAtMost(rows.size))
            .mapNotNull { rows[it].getOrNull(col)?.trim()?.toIntOrNull() }
        // Index column like 1, 2, 3, 4, 5
        if (col == 0 && firstFew == listOf(1, 2, 3, 4, 5).take(firstFew.size) && firstFew.size >= 3) {
            return true
        }

        val sample = (dataStartRow until (dataStartRow + 15).coerceAtMost(rows.size))
            .mapNotNull { rows[it].getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
        if (sample.isEmpty()) return false

        val errorCount = sample.count { isFormulaError(it) }
        val numCount = sample.count { !isFormulaError(it) && parseLocaleDouble(it) != null }
        if (errorCount >= 2 && numCount == 0) return true

        // Filter non-score categorical metadata columns (e.g. teacher surname, weekday)
        val taskKeywords = listOf("дз", "hw", "лаб", "lab", "тест", "test", "кр", "к/р", "контрольн", "задач")
        if (sample.size >= 3 && numCount == 0 && taskKeywords.none { low.contains(it) }) {
            val statusTokens = setOf("+", "-", "?", "да", "нет", "ok", "ок", "зачет", "зачёт", "незачет", "незачёт", "плюс", "минус")
            val nonStatusWords = sample.count { cell ->
                val lc = cell.lowercase()
                lc !in statusTokens &&
                    !cell.startsWith("+") &&
                    !gradeTokenRegex.matches(cell) &&
                    alphaWordRegex.matches(cell)
            }
            if (nonStatusWords * 5 >= sample.size * 3) return true
        }
        return false
    }

    internal fun isFormulaError(raw: String): Boolean = formulaErrorRegex.matches(raw.trim())

    internal fun isLikelyStudentIdColumn(
        rows: List<List<String>>,
        dataStartRow: Int,
        col: Int,
        header: String,
    ): Boolean {
        val low = header.lowercase()
        val hasIdHeader = low.contains("ису") || low.contains("isu") || low.contains("табель") ||
            low.contains("зачетк") || wordIdHeaderRegex.containsMatchIn(low)
        if (hasIdHeader) return true
        return hasLikelyIdValues(rows, dataStartRow, col)
    }

    private fun hasLikelyIdValues(rows: List<List<String>>, dataStartRow: Int, col: Int): Boolean {
        val sample = (dataStartRow until (dataStartRow + 15).coerceAtMost(rows.size))
            .mapNotNull { rows[it].getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
        if (sample.size < 2) return false
        val idCount = sample.count { studentIdValueRegex.matches(it) }
        return idCount * 2 >= sample.size
    }

    private fun isValidScoreColumn(
        rows: List<List<String>>,
        dataStartRow: Int,
        col: Int,
        header: String,
        rejectConstant: Boolean = false,
    ): Boolean {
        if (isLikelyStudentIdColumn(rows, dataStartRow, col, header)) return false
        val sample = (dataStartRow until (dataStartRow + 15).coerceAtMost(rows.size))
            .mapNotNull { rows[it].getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
        if (sample.isEmpty()) return false
        val errorCount = sample.count { isFormulaError(it) }
        val parsedNums = sample.mapNotNull { cell ->
            if (isFormulaError(cell)) null else parseLocaleDouble(cell)
        }
        val numCount = parsedNums.size
        if (errorCount >= 2 || (errorCount > 0 && numCount == 0)) return false
        if (rejectConstant && numCount >= 3 && parsedNums.distinct().size <= 1) return false
        return numCount > 0
    }

    private fun isDelaySubColumn(
        leafHeader: String,
        rows: List<List<String>>,
        dataStartRow: Int,
        col: Int,
    ): Boolean {
        val low = leafHeader.trim().lowercase()
        val isDelayHeader = low == "d" ||
            low == "delay" ||
            low == "late" ||
            low == "нед" ||
            low == "нед." ||
            low.contains("просроч") ||
            low.contains("задерж") ||
            low.contains("опоздан") ||
            low.contains("штраф")
        if (!isDelayHeader) return false

        val sample = (dataStartRow until (dataStartRow + 15).coerceAtMost(rows.size))
            .mapNotNull { rows[it].getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
        if (sample.isEmpty()) {
            return low == "d" || low == "delay" || low.contains("просроч") || low.contains("задерж")
        }
        val badTextCount = sample.count { cell ->
            val num = parseLocaleDouble(cell)
            cell != "-" && cell != "—" && (num == null || num < 0.0 || num > 15.0)
        }
        return badTextCount <= 1
    }

    internal fun parseLocaleDouble(raw: String): Double? {
        val cleaned = raw.trim()
            .replace("\u00A0", "")
            .replace(" ", "")
            .replace(',', '.')
            .removeSuffix("%")
        return cleaned.toDoubleOrNull()
    }
}
