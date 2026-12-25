package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.VolatileCellFilter
import io.github.deedtm.omniterm.domain.model.CatalogColumnGroup
import io.github.deedtm.omniterm.domain.model.CatalogScalarColumn
import io.github.deedtm.omniterm.domain.model.CatalogTabKind
import io.github.deedtm.omniterm.domain.model.MappedTaskColumn
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSourceCatalog
import io.github.deedtm.omniterm.domain.model.SheetTabCatalog
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

/**
 * Deterministically builds a compact, noise-filtered [SheetSourceCatalog] across the primary tab
 * and all relevant secondary tabs of a spreadsheet.
 *
 * Every scalar candidate column gets a unique ID (C1, C2, ...) and every grouped task/problem
 * series gets a unique ID (G1, G2, ...) mapped directly to exact (tabName, columnIndex(es)).
 */
object SheetCatalogBuilder {

    private val studentIdRegex = Regex("""^\d{5,8}$""")
    private val spreadsheetIdRegex = Regex("""^[A-Za-z0-9_-]{28,}$""")

    private val highPriorityScalarKeywords = listOf(
        "итог", "total", "сумм", "балл", "оценк", "grade", "барьер", "допуск",
        "зачет", "зачёт", "ответ", "мидтерм", "mid", "экзам", "лаб", "практ",
        "контрольн", "бонус", "семестр", "рейтинг", "очки", "credit", "score", "avg",
    )

    fun build(
        sourceId: String,
        sourceTitle: String,
        primaryTabName: String,
        primaryRows: List<List<String>>,
        primaryColors: List<List<String?>>,
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>>,
        userFullName: String,
        userGroupCode: String,
        today: LocalDate = DateTimeUtils.currentLocalDate(),
    ): SheetSourceCatalog {
        var nextScalarId = 1
        var nextGroupId = 1
        val tabsOut = mutableListOf<SheetTabCatalog>()

        fun processTab(
            tabName: String,
            isPrimary: Boolean,
            rows: List<List<String>>,
            colors: List<List<String?>>,
        ) {
            if (rows.isEmpty()) return
            val mapping = HeuristicSheetSchemaDetector.detect(rows, userFullName, userGroupCode)
            val isRoster = mapping.sheetKind == SheetKind.GRADE_TABLE && HeuristicSheetSchemaDetector.isStudentRoster(rows)

            if (isRoster) {
                val samples = CanonicalSheetApplier.extractGroupSamples(
                    rows = rows,
                    mapping = mapping,
                    userFullName = userFullName,
                    userGroupCode = userGroupCode,
                    cellColors = colors,
                )
                val targetRow = samples.targetRow
                val studentFound = targetRow != null

                // Skip secondary roster tabs that belong to other cohorts and omit target student
                if (!isPrimary && !studentFound) return

                val headerRows = rows.take(mapping.headerRowCount.coerceIn(1, 6))
                val maxCols = (headerRows + rows.drop(mapping.dataStartRow).take(15)).maxOfOrNull { it.size } ?: 0
                val stackedHeaders = HeuristicSheetSchemaDetector.buildStackedColumnHeaders(headerRows, maxCols)
                val maxScoreByCol = HeuristicSheetSchemaDetector.detectMaxScoresRow(headerRows, maxCols)
                val leafHeaderCounts = stackedHeaders
                    .map { it.substringAfterLast(" > ").trim().lowercase() }
                    .filter { it.isNotBlank() }
                    .groupingBy { it }
                    .eachCount()

                val peerSummary = CanonicalSheetApplier.apply(
                    sourceId = "$sourceId#$tabName",
                    sourceTitle = tabName,
                    rows = rows,
                    mapping = mapping,
                    userFullName = userFullName,
                    userGroupCode = userGroupCode,
                    previousScore = null,
                    nowEpochMs = 0L,
                    cellColors = colors,
                )
                val groupRows = extractGroupRows(rows, mapping, userFullName, userGroupCode)

                // 1) Group consecutive / same-category task columns into CatalogColumnGroup (G*)
                val groupedTaskCols = buildTaskGroups(
                    tabName = tabName,
                    isPrimary = isPrimary,
                    taskColumns = mapping.taskColumns,
                    targetRow = targetRow,
                    targetColors = samples.targetColors,
                    groupRows = groupRows,
                    allColors = colors,
                    nextGroupId = { "G${nextGroupId++}" },
                )
                val columnsOwnedByLargeGroup = groupedTaskCols.groups
                    .flatMap { grp -> grp.columns.map { it.columnIndex } }
                    .toSet()

                // 2) Build scalar column candidates (C*) — summary/total/grade/barrier/subtotal + ungrouped tasks
                val reserved = setOfNotNull(mapping.nameColumnIndex, mapping.groupColumnIndex) +
                    mapping.commentColumnIndices.toSet() +
                    mapping.taskColumns.mapNotNull { it.delayColumnIndex }.toSet()

                val rawScalarCandidates = mutableListOf<Pair<Int, CatalogScalarColumn>>()
                for (c in 0 until maxCols.coerceAtMost(240)) {
                    if (c in reserved || c in columnsOwnedByLargeGroup) continue
                    val header = stackedHeaders.getOrNull(c)?.trim().orEmpty()
                    if (header.isBlank()) continue
                    if (HeuristicSheetSchemaDetector.isLikelyStudentIdColumn(rows, mapping.dataStartRow, c, header)) continue

                    val rawMine = targetRow?.getOrNull(c)?.trim().orEmpty()
                    if (studentIdRegex.matches(rawMine)) continue

                    val peerCells = groupRows.map { it.second.getOrNull(c)?.trim().orEmpty() }
                    val errorPeers = peerCells.count { HeuristicSheetSchemaDetector.isFormulaError(it) }
                    val isBrokenFormula = HeuristicSheetSchemaDetector.isFormulaError(rawMine) ||
                        (errorPeers >= 2 && peerCells.none { !HeuristicSheetSchemaDetector.isFormulaError(it) && parseNum(it) != null })

                    val numMine = if (isBrokenFormula) null else parseNum(rawMine)
                    val peerNums = peerCells.mapNotNull { cell ->
                        if (HeuristicSheetSchemaDetector.isFormulaError(cell) || studentIdRegex.matches(cell)) null else parseNum(cell)
                    }.sorted()
                    val median = medianOf(peerNums)

                    // Skip completely empty columns unless they carry a known summary header or formula error
                    val isKeyHeader = isHighPriorityHeader(header)
                    if (!isBrokenFormula && rawMine.isBlank() && peerCells.all { it.isBlank() } && !isKeyHeader) continue

                    // Skip constant non-numeric metadata columns (e.g., teacher surname repeated on every row)
                    if (!isBrokenFormula && numMine == null && peerNums.isEmpty() && !isKeyHeader) {
                        val distinctText = peerCells.filter { it.isNotBlank() }.distinct()
                        if (distinctText.size == 1 && distinctText.first().length >= 3) continue
                    }

                    val colorAssess = CellColorAnalyzer.analyze(samples.targetColors.getOrNull(c))
                    val colorText = colorAssess?.textDescriptionRu.orEmpty()

                    val priority = scoreScalarPriority(
                        header = header,
                        colIndex = c,
                        maxCols = maxCols,
                        leafHeaderCounts = leafHeaderCounts,
                        isMappingTotal = (c == mapping.totalScoreColumnIndex || c in mapping.sumScoreColumnIndices),
                        isMappingGrade = (c == mapping.gradeColumnIndex || c == mapping.admissionColumnIndex),
                        isBrokenFormula = isBrokenFormula,
                        hasValue = rawMine.isNotBlank(),
                        hasColor = colorText.isNotBlank(),
                    )
                    rawScalarCandidates.add(
                        priority to CatalogScalarColumn(
                            id = "",
                            tabName = tabName,
                            isPrimaryTab = isPrimary,
                            columnIndex = c,
                            header = header.take(64),
                            studentRaw = rawMine.take(36),
                            studentNumeric = numMine,
                            groupMedian = median,
                            maxScore = maxScoreByCol[c],
                            colorBand = colorText,
                            isFormulaError = isBrokenFormula,
                        ),
                    )
                }

                val selectedScalars = rawScalarCandidates
                    .sortedWith(compareByDescending<Pair<Int, CatalogScalarColumn>> { it.first }.thenBy { it.second.columnIndex })
                    .take(32)
                    .map { it.second }
                    .sortedBy { it.columnIndex }
                    .map { it.copy(id = "C${nextScalarId++}") }

                tabsOut.add(
                    SheetTabCatalog(
                        tabName = tabName,
                        isPrimary = isPrimary,
                        kind = CatalogTabKind.GRADE_ROSTER,
                        studentFound = studentFound,
                        groupPeerCount = peerSummary.groupPeerCount,
                        scalars = selectedScalars,
                        groups = groupedTaskCols.groups,
                    ),
                )
            } else {
                // Non-roster tab: keep ONLY if it has real dated events or meaningful syllabus rules (skip noise/queue/ID tabs)
                val events = SheetEventsExtractor.extract(
                    rows = rows,
                    sourceTitle = sourceTitle,
                    tabName = tabName,
                    today = today,
                )
                val notes = extractCleanSyllabusNotes(rows)
                if (events.isNotEmpty() || (isPrimary && notes.isNotEmpty()) || notes.size >= 3) {
                    tabsOut.add(
                        SheetTabCatalog(
                            tabName = tabName,
                            isPrimary = isPrimary,
                            kind = CatalogTabKind.SYLLABUS_SCHEDULE,
                            extractedEvents = events,
                            syllabusNotes = notes,
                        ),
                    )
                }
            }
        }

        processTab(
            tabName = primaryTabName.ifBlank { "Основной лист" },
            isPrimary = true,
            rows = primaryRows,
            colors = primaryColors,
        )
        secondaryTabs.forEach { (tabName, pair) ->
            processTab(
                tabName = tabName,
                isPrimary = false,
                rows = pair.first,
                colors = pair.second,
            )
        }

        return SheetSourceCatalog(
            sourceId = sourceId,
            sourceTitle = sourceTitle,
            primaryTabName = primaryTabName.ifBlank { "Основной лист" },
            tabs = tabsOut,
        )
    }

    private data class GroupBuildResult(
        val groups: List<CatalogColumnGroup>,
    )

    private fun buildTaskGroups(
        tabName: String,
        isPrimary: Boolean,
        taskColumns: List<MappedTaskColumn>,
        targetRow: List<String>?,
        targetColors: List<String>,
        groupRows: List<Pair<Int, List<String>>>,
        allColors: List<List<String?>>,
        nextGroupId: () -> String,
    ): GroupBuildResult {
        if (taskColumns.isEmpty()) return GroupBuildResult(emptyList())

        // Partition task columns into logical groups:
        // 1) Consecutive columns sharing a non-blank category (e.g. "Домашнее задание №1", "Проверочные работы")
        // 2) Contiguous runs of uncategorized task columns (e.g. weekly HWs or 150 problem columns)
        val rawBuckets = mutableListOf<Pair<String, MutableList<MappedTaskColumn>>>()
        for (col in taskColumns) {
            val cat = col.category.trim()
            val last = rawBuckets.lastOrNull()
            val sameCategory = last != null && cat.isNotBlank() && last.first.equals(cat, ignoreCase = true)
            val contiguousUncategorized = last != null &&
                cat.isBlank() &&
                last.first.isBlank() &&
                (col.columnIndex - last.second.last().columnIndex) <= 3
            if (sameCategory || contiguousUncategorized) {
                last.second.add(col)
            } else {
                rawBuckets.add(cat to mutableListOf(col))
            }
        }

        val groups = mutableListOf<CatalogColumnGroup>()
        for ((cat, cols) in rawBuckets) {
            val hasDelay = cols.any { it.delayColumnIndex != null }
            val minGroupSize = if (cat.isNotBlank() || hasDelay) 2 else 4
            if (cols.size < minGroupSize) continue

            val title = cat.ifBlank {
                if (hasDelay) "Домашние задания" else "Задания ($tabName)"
            }.take(48)

            val studentFilled = cols.count { t ->
                val raw = targetRow?.getOrNull(t.columnIndex)?.trim().orEmpty()
                val cAssess = CellColorAnalyzer.analyze(targetColors.getOrNull(t.columnIndex))
                isDoneCell(raw) || (cAssess != null && cAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE && cAssess.healthScore >= 0.15f)
            }

            var sumVal = 0.0
            var numCount = 0
            cols.forEach { t ->
                val v = parseNum(targetRow?.getOrNull(t.columnIndex).orEmpty())
                if (v != null) {
                    sumVal += v
                    numCount++
                }
            }
            val numericSum = if (numCount > 0) ((sumVal * 100.0).roundToInt() / 100.0) else null

            val peerFilledCounts = groupRows.map { (rIdx, row) ->
                cols.count { t ->
                    val raw = row.getOrNull(t.columnIndex)?.trim().orEmpty()
                    val cAssess = CellColorAnalyzer.analyze(allColors.getOrNull(rIdx)?.getOrNull(t.columnIndex))
                    isDoneCell(raw) || (cAssess != null && cAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE && cAssess.healthScore >= 0.15f)
                }.toDouble()
            }.sorted()
            val medianFilled = medianOf(peerFilledCounts)

            val colorScores = cols.mapNotNull { t ->
                CellColorAnalyzer.analyze(targetColors.getOrNull(t.columnIndex))
                    ?.takeIf { it.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE }
                    ?.healthScore
            }
            val colorSummary = if (colorScores.size >= 2) {
                val avg = colorScores.average().toFloat()
                val pct = (avg * 100f).roundToInt()
                val signed = if (pct > 0) "+$pct%" else "$pct%"
                when {
                    avg >= 0.35f -> "зелёный профиль ($signed)"
                    avg > -0.20f -> "смешанный ($signed)"
                    else -> "красно-оранжевый ($signed)"
                }
            } else {
                ""
            }

            val samples = if (cols.size <= 5) {
                cols.map { it.title }
            } else {
                cols.take(3).map { it.title } + listOf("…") + cols.takeLast(2).map { it.title }
            }

            groups.add(
                CatalogColumnGroup(
                    id = nextGroupId(),
                    tabName = tabName,
                    isPrimaryTab = isPrimary,
                    title = title,
                    columnCount = cols.size,
                    studentFilledCount = studentFilled,
                    studentNumericSum = numericSum,
                    groupMedianFilled = medianFilled,
                    hasDelayColumns = hasDelay,
                    sampleHeaders = samples,
                    colorSummary = colorSummary,
                    columns = cols,
                ),
            )
        }

        return GroupBuildResult(groups = groups.take(10))
    }

    private fun extractCleanSyllabusNotes(rows: List<List<String>>): List<String> {
        val ruleHints = listOf(
            "балл", "оценк", "зачет", "зачёт", "порог", "барьер", "экзам", "коллокв",
            "лаб", "тест", "контрольн", "дз", "дедлайн", "штраф", "автомат", "допуск",
        )
        val out = mutableListOf<String>()
        for (rawRow in rows.take(40)) {
            val cleaned = VolatileCellFilter.stripVolatileCells(rawRow)
                .map { it.replace('\n', ' ').replace(Regex("\\s+"), " ").trim() }
                .filter { cell ->
                    cell.isNotEmpty() &&
                        cell != "<" &&
                        !HeuristicSheetSchemaDetector.isFormulaError(cell) &&
                        !spreadsheetIdRegex.matches(cell)
                }
            if (cleaned.isEmpty()) continue
            val joined = cleaned.take(5).joinToString(" | ")
            if (joined.length < 6) continue
            val low = joined.lowercase()
            if (ruleHints.any { low.contains(it) }) {
                out.add(joined.take(160))
                if (out.size >= 10) break
            }
        }
        return out.distinct()
    }

    private fun extractGroupRows(
        rows: List<List<String>>,
        mapping: io.github.deedtm.omniterm.domain.model.SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
    ): List<Pair<Int, List<String>>> {
        val data = rows.mapIndexed { idx, r -> idx to r }.drop(mapping.dataStartRow)
        val groupCol = mapping.groupColumnIndex
        if (groupCol != null && userGroupCode.isNotBlank()) {
            val matched = data.filter { (_, r) ->
                FuzzyNameMatcher.groupsMatch(r.getOrNull(groupCol).orEmpty(), userGroupCode)
            }
            if (matched.isNotEmpty()) return matched
        }
        return data.filter { (_, r) ->
            val nm = r.getOrNull(mapping.nameColumnIndex)?.trim().orEmpty()
            nm.isNotBlank() && !nm.lowercase().startsWith("итого")
        }.take(60)
    }

    private fun isHighPriorityHeader(header: String): Boolean {
        val low = header.lowercase()
        return highPriorityScalarKeywords.any { low.contains(it) }
    }

    private fun scoreScalarPriority(
        header: String,
        colIndex: Int,
        maxCols: Int,
        leafHeaderCounts: Map<String, Int>,
        isMappingTotal: Boolean,
        isMappingGrade: Boolean,
        isBrokenFormula: Boolean,
        hasValue: Boolean,
        hasColor: Boolean,
    ): Int {
        var s = 0
        val leaf = header.substringAfterLast(" > ").trim().lowercase()
        val isUniqueLeaf = leaf.isNotBlank() && (leafHeaderCounts[leaf] ?: 0) == 1
        if (isMappingTotal) s += 55
        if (isMappingGrade) s += 50
        if (isHighPriorityHeader(header)) {
            s += 30
            if (isUniqueLeaf) s += 35
        }
        if (isBrokenFormula && isHighPriorityHeader(header)) s += 20
        if (hasValue) s += 10
        if (hasColor) s += 8
        // Rightmost zone typically holds course-level totals (e.g. DR/DS)
        if (colIndex >= (maxCols - 15).coerceAtLeast(0)) s += 15
        return s
    }

    private fun parseNum(raw: String): Double? {
        val t = raw.trim()
        if (t.isEmpty() || HeuristicSheetSchemaDetector.isFormulaError(t) || studentIdRegex.matches(t)) return null
        return HeuristicSheetSchemaDetector.parseLocaleDouble(t)
    }

    private fun isDoneCell(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty() || t == "?" || t == "-" || t == "—" || t == "0" || t.equals("нет", true)) return false
        val num = parseNum(t)
        if (num != null) return num > 0.0
        return t.startsWith("+") || t.equals("да", true) || t.equals("ok", true) ||
            t.equals("зачет", true) || t.equals("зачёт", true)
    }

    private fun medianOf(sorted: List<Double>): Double? {
        if (sorted.isEmpty()) return null
        val mid = sorted.size / 2
        val raw = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
        return (raw * 100.0).roundToInt() / 100.0
    }
}
