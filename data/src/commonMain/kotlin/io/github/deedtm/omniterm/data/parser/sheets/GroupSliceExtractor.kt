package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.VolatileCellFilter

/**
 * Pure-Kotlin local slicer that extracts ONLY the anonymized block of the student's academic group
 * (headers + formula hints + target student marked as `>>> Я <<<` + anonymized classmates `Студент 1..N`).
 * Zero peer names ever leave the device; produces a stable `sliceHash` so unchanged sheets cost 0 LLM tokens.
 */
object GroupSliceExtractor {

    data class GroupSliceResult(
        val sliceText: String,
        val sliceHash: String,
        val matchedStudentDisplay: String,
        val matchedGroup: String,
        val peerCount: Int,
        val myRowSummary: String,
        val availableColumnHeaders: List<String>,
        val hasStudentRow: Boolean,
    )

    private val priorityHeaderKeywords = listOf(
        "итог", "total", "сумм", "оценк", "балл", "grade", "допуск", "зач",
        "дз", "hw", "кр", "к/р", "лаб", "lab", "тест", "экз", "мидтерм", "бонус",
        "семестр", "рейтинг", "очки", "s", "score",
    )

    fun extract(
        tabName: String,
        rows: List<List<String>>,
        cellColors: List<List<String?>> = emptyList(),
        sampleFormulasByCol: Map<Int, String> = emptyMap(),
        userFullName: String,
        userGroupCode: String,
        maxColumns: Int = 30,
        maxPeers: Int = 32,
    ): GroupSliceResult {
        if (rows.isEmpty()) {
            return GroupSliceResult("", "", "", userGroupCode, 0, "", emptyList(), false)
        }

        val heuristic = HeuristicSheetSchemaDetector.detect(rows, userFullName, userGroupCode)
        val headerRowCount = heuristic.headerRowCount.coerceIn(1, 5)
        val dataStart = heuristic.dataStartRow.coerceIn(1, rows.size)
        val nameCol = heuristic.nameColumnIndex
        val groupCol = heuristic.groupColumnIndex

        val headerRows = rows.take(headerRowCount)
        val maxCols = (headerRows + rows.drop(dataStart).take(20)).maxOfOrNull { it.size } ?: 0
        val stackedHeaders = HeuristicSheetSchemaDetector.buildStackedColumnHeaders(headerRows, maxCols)

        val indexedRows = rows.mapIndexed { idx, r -> idx to r }
        val groupIndexedRows = selectGroupRows(
            indexedRows = indexedRows,
            rawRows = rows,
            dataStart = dataStart,
            nameCol = nameCol,
            groupCol = groupCol,
            userFullName = userFullName,
            userGroupCode = userGroupCode,
        )

        val targetPair = findTargetRow(groupIndexedRows, nameCol, userFullName)
            ?: findTargetRow(indexedRows.drop(dataStart), nameCol, userFullName)
        val matchedName = targetPair?.second?.getOrNull(nameCol)?.trim().orEmpty()
        val matchedGroup = groupCol?.let { targetPair?.second?.getOrNull(it)?.trim() }
            ?.takeIf { it.isNotBlank() }
            ?: userGroupCode

        val peersWithoutTarget = groupIndexedRows.filter { it.first != targetPair?.first }
        val includedRows = buildList {
            if (targetPair != null) add(true to targetPair)
            peersWithoutTarget.take(maxPeers).forEach { add(false to it) }
        }

        if (includedRows.isEmpty()) {
            return GroupSliceResult("", "", matchedName, matchedGroup, 0, "", stackedHeaders.filter(String::isNotBlank), false)
        }

        val excludedMetaCols = setOfNotNull(nameCol, groupCol)
        val selectedCols = pickRepresentativeColumns(
            maxCols = maxCols,
            stackedHeaders = stackedHeaders,
            includedRows = includedRows.map { it.second.second },
            excludedCols = excludedMetaCols,
            sampleFormulasByCol = sampleFormulasByCol,
            maxColumns = maxColumns,
        )

        val sb = StringBuilder()
        sb.appendLine("=== Лист: $tabName (строк группы: ${includedRows.size}) ===")

        val formulaHints = selectedCols.mapNotNull { col ->
            val f = sampleFormulasByCol[col]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val hdr = stackedHeaders.getOrNull(col)?.takeIf { it.isNotBlank() } ?: indexToColLetters(col)
            "- $hdr (${indexToColLetters(col)}): =$f"
        }.take(10)
        if (formulaHints.isNotEmpty()) {
            sb.appendLine("Формулы:")
            formulaHints.forEach { sb.appendLine(it) }
        }

        val headerLine = buildString {
            append("Студент")
            selectedCols.forEach { col ->
                val rawHdr = stackedHeaders.getOrNull(col).orEmpty().ifBlank { "Col${col + 1}" }.take(28)
                val letter = indexToColLetters(col)
                append(" | ")
                append("$rawHdr[$letter]")
            }
        }
        sb.appendLine(headerLine)

        var myRowSummary = ""
        var peerIdx = 0
        for ((isMe, pair) in includedRows) {
            val (rowIdx, rowCells) = pair
            val rowColors = cellColors.getOrNull(rowIdx).orEmpty()
            val label = if (isMe) ">>> Я <<<" else "Студент ${++peerIdx}"
            val myParts = mutableListOf<String>()

            sb.append(label)
            selectedCols.forEach { col ->
                val raw = VolatileCellFilter.stripVolatileCells(listOf(rowCells.getOrNull(col).orEmpty())).firstOrNull().orEmpty().trim()
                val shortVal = formatCompactCell(raw)
                val colorTag = rowColors.getOrNull(col)?.let { hex ->
                    val assess = CellColorAnalyzer.analyze(hex)
                    when (assess?.band) {
                        CellColorAnalyzer.ColorHealthBand.GOOD_GREEN,
                        CellColorAnalyzer.ColorHealthBand.EXCELLENT_GREEN -> "[зел]"
                        CellColorAnalyzer.ColorHealthBand.MIXED_YELLOW -> "[желт]"
                        CellColorAnalyzer.ColorHealthBand.WARNING_ORANGE -> "[оранж]"
                        CellColorAnalyzer.ColorHealthBand.CRITICAL_RED -> "[красн]"
                        else -> null
                    }
                }.orEmpty()
                sb.append(" | ")
                sb.append(shortVal.ifBlank { "·" })
                if (colorTag.isNotEmpty()) sb.append(colorTag)
                if (isMe && shortVal.isNotBlank()) {
                    val hdr = stackedHeaders.getOrNull(col).orEmpty().ifBlank { indexToColLetters(col) }.take(24)
                    myParts.add("$hdr=$shortVal$colorTag")
                }
            }
            sb.appendLine()
            if (isMe) {
                myRowSummary = myParts.joinToString("; ").take(850)
            }
        }

        val finalSlice = sb.toString().trim()
        return GroupSliceResult(
            sliceText = finalSlice,
            sliceHash = ContentHasher.sha256(finalSlice),
            matchedStudentDisplay = matchedName,
            matchedGroup = matchedGroup,
            peerCount = includedRows.size,
            myRowSummary = myRowSummary,
            availableColumnHeaders = stackedHeaders.filter(String::isNotBlank).distinct(),
            hasStudentRow = targetPair != null,
        )
    }

    private fun pickRepresentativeColumns(
        maxCols: Int,
        stackedHeaders: List<String>,
        includedRows: List<List<String>>,
        excludedCols: Set<Int>,
        sampleFormulasByCol: Map<Int, String>,
        maxColumns: Int,
    ): List<Int> {
        val candidateCols = (0 until maxCols.coerceAtMost(240)).filter { col ->
            if (col in excludedCols) return@filter false
            val hasAnyValue = includedRows.any { it.getOrNull(col)?.isNotBlank() == true }
            val hasFormula = col in sampleFormulasByCol
            hasAnyValue || hasFormula
        }
        if (candidateCols.size <= maxColumns) return candidateCols

        val scored = candidateCols.map { col ->
            val hdr = stackedHeaders.getOrNull(col).orEmpty().trim()
            val low = hdr.lowercase()
            val leaf = low.substringAfterLast(" > ").trim()
            val hasError = includedRows.any { HeuristicSheetSchemaDetector.isFormulaError(it.getOrNull(col).orEmpty()) }
            val hasFormula = col in sampleFormulasByCol
            val matchesPrio = priorityHeaderKeywords.any { kw -> leaf == kw || leaf.contains(kw) || low.contains(kw) }
            val isJustNumberedSubTask = leaf.matches(Regex("""^\d+(?:\.\d+)?[a-zа-я]?$"""))
            val priority = when {
                hasError -> 100
                matchesPrio && !isJustNumberedSubTask -> 80
                hasFormula && !isJustNumberedSubTask -> 60
                !isJustNumberedSubTask && hdr.isNotBlank() -> 40
                else -> 10
            }
            Triple(col, priority, hasError)
        }
        return scored
            .sortedWith(compareByDescending<Triple<Int, Int, Boolean>> { it.second }.thenBy { it.first })
            .take(maxColumns)
            .map { it.first }
            .sorted()
    }

    private fun selectGroupRows(
        indexedRows: List<Pair<Int, List<String>>>,
        rawRows: List<List<String>>,
        dataStart: Int,
        nameCol: Int,
        groupCol: Int?,
        userFullName: String,
        userGroupCode: String,
    ): List<Pair<Int, List<String>>> {
        val dataRows = indexedRows.drop(dataStart)
        if (dataRows.isEmpty()) return emptyList()

        if (groupCol != null && userGroupCode.isNotBlank()) {
            val matched = dataRows.filter { (_, r) ->
                FuzzyNameMatcher.groupsMatch(r.getOrNull(groupCol)?.trim().orEmpty(), userGroupCode)
            }
            if (matched.isNotEmpty()) return matched
        }

        val sectionRegex = Regex("""^[A-ZА-Я]{1,3}\d{3,5}\b""", RegexOption.IGNORE_CASE)
        val sectionHeaders = rawRows.mapIndexedNotNull { idx, row ->
            val grp = (0..2).firstNotNullOfOrNull { col ->
                sectionRegex.find(row.getOrNull(col)?.trim().orEmpty())?.value
            }
            val looksLikeName = (0..2).any { col ->
                val c = row.getOrNull(col)?.trim().orEmpty()
                c.matches(Regex("""^[А-ЯЁA-Z][а-яёa-z-]+\s+[А-ЯЁA-Z][а-яёa-z-]+.*$""")) &&
                    sectionRegex.find(c) == null
            }
            if (grp != null && !looksLikeName) idx to grp else null
        }
        if (sectionHeaders.size >= 2) {
            val targetIdx = if (userGroupCode.isNotBlank()) {
                sectionHeaders.indexOfFirst { (_, code) -> FuzzyNameMatcher.groupsMatch(code, userGroupCode) }
            } else {
                -1
            }
            val resolvedIdx = if (targetIdx >= 0) {
                targetIdx
            } else if (userFullName.isNotBlank()) {
                val userRowIdx = rawRows.indexOfFirst { r ->
                    FuzzyNameMatcher.matchScore(userFullName, r.getOrNull(nameCol).orEmpty()) >= 0.82
                }
                sectionHeaders.indexOfLast { (rowIdx, _) -> rowIdx < userRowIdx }
            } else {
                0
            }
            if (resolvedIdx >= 0) {
                val startRow = sectionHeaders[resolvedIdx].first + 1
                val endRow = sectionHeaders.getOrNull(resolvedIdx + 1)?.first ?: rawRows.size
                val sectionIndices = sectionHeaders.map { it.first }.toSet()
                return indexedRows.subList(
                    startRow.coerceAtMost(indexedRows.size),
                    endRow.coerceAtMost(indexedRows.size),
                ).filter { (idx, r) ->
                    idx !in sectionIndices && r.getOrNull(nameCol)?.isNotBlank() == true
                }
            }
        }

        return dataRows.filter { (_, r) ->
            val nm = r.getOrNull(nameCol)?.trim().orEmpty()
            nm.isNotBlank() &&
                !nm.lowercase().startsWith("итого") &&
                !nm.lowercase().startsWith("средн") &&
                !nm.lowercase().startsWith("макс")
        }
    }

    private fun findTargetRow(
        rows: List<Pair<Int, List<String>>>,
        nameCol: Int,
        userFullName: String,
    ): Pair<Int, List<String>>? {
        if (userFullName.isBlank()) return null
        return rows.maxByOrNull { (_, r) ->
            FuzzyNameMatcher.matchScore(userFullName, r.getOrNull(nameCol).orEmpty())
        }?.takeIf { (_, r) ->
            FuzzyNameMatcher.matchScore(userFullName, r.getOrNull(nameCol).orEmpty()) >= 0.82
        }
    }

    private fun formatCompactCell(raw: String): String {
        if (raw.isBlank()) return ""
        val num = raw.replace(',', '.').toDoubleOrNull()
        if (num != null && !raw.startsWith("#")) {
            val rounded = kotlin.math.round(num * 100.0) / 100.0
            return if (rounded == rounded.toLong().toDouble()) {
                rounded.toLong().toString()
            } else {
                rounded.toString()
            }
        }
        return raw.replace('\n', ' ').replace('|', '/').take(24)
    }

    internal fun indexToColLetters(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }
}
