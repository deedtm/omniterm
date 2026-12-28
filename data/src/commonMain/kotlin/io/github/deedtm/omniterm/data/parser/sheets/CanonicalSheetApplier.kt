package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.domain.model.AutoTrackerSpec
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalTaskComparison
import io.github.deedtm.omniterm.domain.model.SheetCellRef
import io.github.deedtm.omniterm.domain.model.SheetColumnOption
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.TabColumnRef
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import io.github.deedtm.omniterm.domain.model.TrackerExtractionMode
import kotlin.math.roundToInt

/**
 * Applies a SheetSchemaMapping (heuristic, LLM-generated, or manually edited)
 * locally across all rows strictly filtered to the user's academic group (0 LLM tokens),
 * including optional RGB background color assessment and peer-cohort delay/expiry inference.
 */
object CanonicalSheetApplier {

    private val studentIdRegex = Regex("""^\d{5,8}$""")

    data class PeerSamples(
        val targetRow: List<String>?,
        val peerRows: List<List<String>>,
        val targetColors: List<String> = emptyList(),
    )

    private data class IndexedRow(
        val sheetRowIndex: Int,
        val cells: List<String>,
    )

    fun extractGroupSamples(
        rows: List<List<String>>,
        mapping: SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
        cellColors: List<List<String?>> = emptyList(),
        filterByAcademicGroup: Boolean = true,
        customCohortMarker: String = "",
    ): PeerSamples {
        if (mapping.sheetKind == SheetKind.SYLLABUS_TABLE || rows.isEmpty()) {
            return PeerSamples(null, rows.drop(1).take(2))
        }
        val indexed = rows.mapIndexed { idx, r -> IndexedRow(idx, r) }
        val groupRows = filterRowsForGroup(
            indexedRows = indexed,
            rawRows = rows,
            mapping = mapping,
            userFullName = userFullName,
            userGroupCode = userGroupCode,
            filterByAcademicGroup = filterByAcademicGroup,
            customCohortMarker = customCohortMarker,
        )
        val target = findTargetStudentRow(groupRows, mapping.nameColumnIndex, userFullName)
            ?: findTargetStudentRow(indexed.drop(mapping.dataStartRow), mapping.nameColumnIndex, userFullName)
        val peers = groupRows.filter { it !== target }.take(2).map { it.cells }
        val targetColors = target?.let { t ->
            cellColors.getOrNull(t.sheetRowIndex)?.map { it.orEmpty() }
        }.orEmpty()
        return PeerSamples(targetRow = target?.cells, peerRows = peers, targetColors = targetColors)
    }

    fun extractHeaderColumns(rows: List<List<String>>, headerRowCount: Int): List<Pair<Int, String>> {
        if (rows.isEmpty()) return emptyList()
        val headerRows = rows.take(headerRowCount.coerceIn(1, 6))
        val maxCols = headerRows.maxOfOrNull { it.size } ?: 0
        val out = mutableListOf<Pair<Int, String>>()
        for (c in 0 until maxCols) {
            val header = headerRows
                .mapNotNull { it.getOrNull(c)?.trim()?.takeIf(String::isNotBlank) }
                .joinToString(" / ")
            if (header.isNotBlank()) {
                out.add(c to header)
            }
        }
        return out
    }

    fun extractTargetRowValues(
        rows: List<List<String>>,
        mapping: SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
    ): Map<String, String> {
        if (rows.isEmpty()) return emptyMap()
        val samples = extractGroupSamples(rows, mapping, userFullName, userGroupCode)
        val targetRow = samples.targetRow ?: return emptyMap()
        val headers = extractHeaderColumns(rows, mapping.headerRowCount)
        val result = linkedMapOf<String, String>()
        for ((col, header) in headers) {
            result[header] = targetRow.getOrNull(col)?.trim().orEmpty()
        }
        return result
    }

    fun apply(
        sourceId: String,
        sourceTitle: String,
        rows: List<List<String>>,
        mapping: SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
        previousScore: Double?,
        nowEpochMs: Long,
        cellColors: List<List<String?>> = emptyList(),
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
        filterByAcademicGroup: Boolean = true,
        customCohortMarker: String = "",
    ): CanonicalGradeSummary {
        if (mapping.sheetKind == SheetKind.SYLLABUS_TABLE) {
            val summaryLines = if (HeuristicSheetSchemaDetector.isStudentRoster(rows)) {
                emptyList()
            } else {
                rows
                    .mapNotNull { row ->
                        val nonEmpty = row.map { it.trim() }.filter { it.isNotBlank() }
                        if (nonEmpty.isEmpty()) null else nonEmpty.take(5).joinToString(" | ")
                    }
                    .filterNot { looksLikePersonalNameOrHandle(it) }
                    .distinct()
                    .take(25)
            }

            return CanonicalGradeSummary(
                sourceId = sourceId,
                sourceTitle = sourceTitle,
                matchedStudentDisplay = "",
                matchedGroup = if (filterByAcademicGroup) userGroupCode else customCohortMarker.trim(),
                syllabusRowsSummary = summaryLines,
                updatedAtEpochMs = nowEpochMs,
            )
        }

        val indexedAll = rows.mapIndexed { idx, r -> IndexedRow(idx, r) }
        val groupRows = filterRowsForGroup(
            indexedRows = indexedAll,
            rawRows = rows,
            mapping = mapping,
            userFullName = userFullName,
            userGroupCode = userGroupCode,
            filterByAcademicGroup = filterByAcademicGroup,
            customCohortMarker = customCohortMarker,
        )
        val cohortRows = indexedAll.drop(mapping.dataStartRow).filter { row ->
            val nm = row.cells.getOrNull(mapping.nameColumnIndex)?.trim().orEmpty()
            nm.isNotBlank() && !nm.lowercase().startsWith("итого") && !nm.lowercase().startsWith("средн")
        }.ifEmpty { groupRows }

        val targetIndexed = findTargetStudentRow(groupRows, mapping.nameColumnIndex, userFullName)
            ?: findTargetStudentRow(indexedAll.drop(mapping.dataStartRow), mapping.nameColumnIndex, userFullName)
            ?: mapping.studentRowIndex?.takeIf { rIdx ->
                rIdx in rows.indices && (
                    userFullName.isBlank() ||
                        FuzzyNameMatcher.matchScore(userFullName, rows[rIdx].getOrNull(mapping.nameColumnIndex).orEmpty()) >= 0.72
                    )
            }?.let { rIdx ->
                IndexedRow(rIdx, rows[rIdx])
            }
        val targetRow = targetIndexed?.cells
        val isPinnedOrManual = mapping.generatedBy == "MANUAL" || mapping.generatedBy == "AI_CELL_PINNED"
        val targetColors = if (mapping.useColorBasedEvaluation) {
            targetIndexed?.let { cellColors.getOrNull(it.sheetRowIndex) }.orEmpty()
        } else {
            emptyList()
        }

        val matchedName = targetRow?.getOrNull(mapping.nameColumnIndex)?.trim().orEmpty()
        val matchedGroup = when {
            !filterByAcademicGroup -> customCohortMarker.trim()
            else -> mapping.groupColumnIndex
                ?.let { targetRow?.getOrNull(it)?.trim() }
                ?.takeIf { it.isNotBlank() }
                ?: userGroupCode
        }

        val totalCol = mapping.totalScoreColumnIndex
        val totalColLooksLikeId = totalCol != null && isColumnStudentIdValues(groupRows, totalCol)
        val totalColErrorCount = if (totalCol == null) 0 else groupRows.count { r ->
            HeuristicSheetSchemaDetector.isFormulaError(r.cells.getOrNull(totalCol).orEmpty())
        }
        val validPeerSingleVals = if (totalCol == null || totalColLooksLikeId) {
            emptyList()
        } else {
            groupRows.mapNotNull { r -> parseValidScoreCell(r.cells.getOrNull(totalCol)) }
        }
        val validPeerSingleCount = validPeerSingleVals.size
        val totalColIsConstant = validPeerSingleCount >= 3 && validPeerSingleVals.distinct().size <= 1
        val targetTotalIsFormulaError = totalCol != null &&
            HeuristicSheetSchemaDetector.isFormulaError(targetRow?.getOrNull(totalCol).orEmpty())
        val validSingleTotalCol = if (
            totalCol == null ||
            totalColLooksLikeId ||
            (!isPinnedOrManual && totalColIsConstant) ||
            targetTotalIsFormulaError ||
            (totalColErrorCount > 0 && validPeerSingleCount * 2 <= groupRows.size.coerceAtLeast(1))
        ) {
            null
        } else {
            totalCol
        }

        // Pre-index any secondary tabs referenced by crossTab refs or pinned cell refs
        val neededTabNames = buildSet {
            mapping.crossTabScoreRefs.mapNotNullTo(this) { it.tabName?.takeIf(String::isNotBlank) }
            mapping.crossTabGradeRef?.tabName?.takeIf(String::isNotBlank)?.let { add(it) }
            mapping.crossTabAdmissionRef?.tabName?.takeIf(String::isNotBlank)?.let { add(it) }
            mapping.pinnedScoreCell?.tabName?.takeIf(String::isNotBlank)?.let { add(it) }
            mapping.pinnedSumScoreCells.mapNotNullTo(this) { it.tabName?.takeIf(String::isNotBlank) }
            mapping.pinnedMaxScoreCell?.tabName?.takeIf(String::isNotBlank)?.let { add(it) }
            mapping.pinnedGradeCell?.tabName?.takeIf(String::isNotBlank)?.let { add(it) }
            mapping.pinnedAdmissionCell?.tabName?.takeIf(String::isNotBlank)?.let { add(it) }
        }
        val secondaryTabRaw = linkedMapOf<String, List<List<String>>>()
        val secondaryTabIndex = linkedMapOf<String, Pair<SheetSchemaMapping, List<IndexedRow>>>()
        neededTabNames.forEach { wanted ->
            val matchedRows = secondaryTabs.entries.firstOrNull { (tName, _) ->
                tName.equals(wanted, ignoreCase = true) || tName.contains(wanted, ignoreCase = true)
            }?.value?.first
            if (!matchedRows.isNullOrEmpty()) {
                secondaryTabRaw[wanted] = matchedRows
                val tabMap = HeuristicSheetSchemaDetector.detect(matchedRows, userFullName, userGroupCode)
                val tabIndexed = matchedRows.mapIndexed { idx, r -> IndexedRow(idx, r) }.drop(tabMap.dataStartRow)
                secondaryTabIndex[wanted] = tabMap to tabIndexed
            }
        }

        fun readPinnedCell(ref: SheetCellRef, currentPrimaryStudentRow: Int?, studentName: String): String? {
            val wantedTab = ref.tabName?.takeIf(String::isNotBlank)
            return if (wantedTab == null) {
                val resolvedRow = if (ref.isStudentRowRelative) currentPrimaryStudentRow ?: ref.rowIndex else ref.rowIndex
                rows.getOrNull(resolvedRow)?.getOrNull(ref.colIndex)?.trim()
            } else {
                val tabRows = secondaryTabRaw[wantedTab] ?: return null
                val resolvedRow = if (ref.isStudentRowRelative) {
                    val (tabMap, indexedTab) = secondaryTabIndex[wantedTab] ?: return null
                    val matched = if (studentName.isNotBlank()) findTargetStudentRow(indexedTab, tabMap.nameColumnIndex, studentName) else null
                    matched?.sheetRowIndex ?: ref.rowIndex
                } else {
                    ref.rowIndex
                }
                tabRows.getOrNull(resolvedRow)?.getOrNull(ref.colIndex)?.trim()
            }
        }

        fun lookupTabCell(ref: TabColumnRef, primaryStudentRow: List<String>?, studentName: String): String? {
            val wantedTab = ref.tabName?.takeIf(String::isNotBlank)
            if (wantedTab == null) {
                return primaryStudentRow?.getOrNull(ref.columnIndex)?.trim()
            }
            val (tabMap, tabRows) = secondaryTabIndex[wantedTab] ?: return null
            val matched = if (studentName.isNotBlank()) {
                findTargetStudentRow(tabRows, tabMap.nameColumnIndex, studentName)
            } else {
                null
            }
            return matched?.cells?.getOrNull(ref.columnIndex)?.trim()
        }

        fun computeRowTotal(row: List<String>?, rowIdx: Int? = null): Double? {
            if (row == null) return null
            val sName = row.getOrNull(mapping.nameColumnIndex)?.trim().orEmpty()
            val pinnedScore = mapping.pinnedScoreCell
            if (pinnedScore != null) {
                return parseValidScoreCell(readPinnedCell(pinnedScore, rowIdx, sName))
            }
            if (mapping.pinnedSumScoreCells.isNotEmpty()) {
                var sum = 0.0
                var count = 0
                for (ref in mapping.pinnedSumScoreCells) {
                    val v = parseValidScoreCell(readPinnedCell(ref, rowIdx, sName))
                    if (v != null) {
                        sum += v
                        count++
                    }
                }
                return if (count > 0) (sum * 100.0).roundToInt() / 100.0 else null
            }
            if (mapping.crossTabScoreRefs.isNotEmpty() && mapping.totalScoreMode != TotalScoreMode.NONE) {
                var sum = 0.0
                var count = 0
                for (ref in mapping.crossTabScoreRefs) {
                    val v = parseValidScoreCell(lookupTabCell(ref, row, sName))
                    if (v != null) {
                        sum += v
                        count++
                    }
                }
                if (count > 0) return (sum * 100.0).roundToInt() / 100.0
            }
            return when (mapping.totalScoreMode) {
                TotalScoreMode.NONE -> null
                TotalScoreMode.SUM_OF_COLUMNS -> {
                    sumColumns(row, mapping.sumScoreColumnIndices) ?: if (isPinnedOrManual) null else inferRowSum(row, mapping)
                }
                TotalScoreMode.SINGLE_COLUMN -> {
                    if (validSingleTotalCol != null) {
                        parseValidScoreCell(row.getOrNull(validSingleTotalCol))
                    } else if (isPinnedOrManual) {
                        null
                    } else {
                        sumColumns(row, mapping.sumScoreColumnIndices) ?: inferRowSum(row, mapping)
                    }
                }
            }
        }

        val studentScore = computeRowTotal(targetRow, targetIndexed?.sheetRowIndex)

        val peerTotals = groupRows.mapNotNull { row -> computeRowTotal(row.cells, row.sheetRowIndex) }.sorted()

        val resolvedMaxScore = mapping.pinnedMaxScoreCell
            ?.let { parseValidScoreCell(readPinnedCell(it, targetIndexed?.sheetRowIndex, matchedName)) }
            ?.takeIf { it > 0.0 }
            ?: mapping.maxTotalScore

        val groupMedian = percentile(peerTotals, 0.50)
        val groupP25 = percentile(peerTotals, 0.25)
        val groupP75 = percentile(peerTotals, 0.75)
        val groupMax = peerTotals.maxOrNull()
        val studentPercentile = if (studentScore != null && peerTotals.isNotEmpty()) {
            val leCount = peerTotals.count { it <= studentScore }
            (leCount.toFloat() / peerTotals.size.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
        val deltaFromMedian = if (studentScore != null && groupMedian != null) {
            ((studentScore - groupMedian) * 100.0).roundToInt() / 100.0
        } else {
            null
        }
        val scoreDeltaSinceLast = if (studentScore != null && previousScore != null) {
            ((studentScore - previousScore) * 100.0).roundToInt() / 100.0
        } else {
            null
        }

        val rawGradeLabel = mapping.pinnedGradeCell?.let { readPinnedCell(it, targetIndexed?.sheetRowIndex, matchedName) }
            ?.takeIf { it.isNotBlank() }
            ?: mapping.crossTabGradeRef?.let { lookupTabCell(it, targetRow, matchedName) }
                ?.takeIf { it.isNotBlank() }
            ?: mapping.gradeColumnIndex?.let { targetRow?.getOrNull(it)?.trim() }.orEmpty()
        val gradeLabel = if (studentIdRegex.matches(rawGradeLabel) || HeuristicSheetSchemaDetector.isFormulaError(rawGradeLabel)) {
            ""
        } else {
            rawGradeLabel
        }
        val rawAdmission = mapping.pinnedAdmissionCell?.let { readPinnedCell(it, targetIndexed?.sheetRowIndex, matchedName) }
            ?.takeIf { it.isNotBlank() }
            ?: mapping.crossTabAdmissionRef?.let { lookupTabCell(it, targetRow, matchedName) }
                ?.takeIf { it.isNotBlank() }
            ?: mapping.admissionColumnIndex?.let { targetRow?.getOrNull(it)?.trim() }.orEmpty()
        val admissionStatus = if (HeuristicSheetSchemaDetector.isFormulaError(rawAdmission)) "" else rawAdmission
        val comments = mapping.commentColumnIndices
            .mapNotNull { c -> targetRow?.getOrNull(c)?.trim()?.takeIf { it.isNotBlank() } }
            .distinct()

        val totalAssessment = listOfNotNull(validSingleTotalCol, mapping.gradeColumnIndex, mapping.admissionColumnIndex)
            .firstNotNullOfOrNull { col -> CellColorAnalyzer.analyze(targetColors.getOrNull(col)) }

        val taskColorAssessments = mapping.taskColumns.map { task ->
            CellColorAnalyzer.analyze(targetColors.getOrNull(task.columnIndex))
        }
        val gradingTaskColors = taskColorAssessments.filterNotNull().filter {
            it.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE
        }

        val usesColorBasedGrading = mapping.useColorBasedEvaluation

        val resolvedOverall = totalAssessment ?: if (gradingTaskColors.isNotEmpty()) {
            val avgScore = gradingTaskColors.map { it.healthScore }.average().toFloat()
            val pct = (avgScore * 100f).roundToInt()
            val signed = if (pct > 0) "+$pct%" else "$pct%"
            val desc = when {
                avgScore >= 0.60f -> "Отлично (в основном зелёные ячейки, $signed)"
                avgScore >= 0.22f -> "Хорошо (преобладают зелёные ячейки, $signed)"
                avgScore > -0.22f -> "Смешанно (жёлто-переменный профиль, $signed)"
                avgScore > -0.60f -> "Просадка (много оранжево-красных ячеек, $signed)"
                else -> "Критично (много красных ячеек, $signed)"
            }
            CellColorAnalyzer.CellColorAssessment(
                hexRgb = gradingTaskColors.first().hexRgb,
                healthScore = avgScore,
                band = gradingTaskColors.first().band,
                textDescriptionRu = desc,
            )
        } else {
            null
        }

        // Precompute peer completion rates & cohort max delay per task column
        val completionRates = FloatArray(mapping.taskColumns.size)
        val peerMaxDelays = arrayOfNulls<Int>(mapping.taskColumns.size)
        val peerRawByTask = arrayOfNulls<List<String>>(mapping.taskColumns.size)

        mapping.taskColumns.forEachIndexed { idx, task ->
            val peerVals = groupRows.map { it.cells.getOrNull(task.columnIndex)?.trim().orEmpty() }
            peerRawByTask[idx] = peerVals
            val completedCount = if (usesColorBasedGrading) {
                groupRows.count { row ->
                    val txt = row.cells.getOrNull(task.columnIndex)?.trim().orEmpty()
                    val peerColor = CellColorAnalyzer.analyze(
                        cellColors.getOrNull(row.sheetRowIndex)?.getOrNull(task.columnIndex),
                    )
                    val completedByColor = peerColor != null &&
                        peerColor.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE &&
                        peerColor.healthScore > -0.15f
                    isCompletedCell(txt) || completedByColor
                }
            } else {
                peerVals.count { isCompletedCell(it) }
            }
            completionRates[idx] = if (groupRows.isNotEmpty()) {
                completedCount.toFloat() / groupRows.size.toFloat()
            } else {
                0f
            }
            val delayCol = task.delayColumnIndex
            if (delayCol != null) {
                peerMaxDelays[idx] = cohortRows.mapNotNull { row ->
                    row.cells.getOrNull(delayCol)?.let(::parseDelayInt)
                }.maxOrNull()
            }
        }

        val nonNullDelays = peerMaxDelays.filterNotNull()
        val repeatedMaxDelay = nonNullDelays.filter { it >= 1 }
            .groupingBy { it }
            .eachCount()
            .filterValues { it >= 2 }
            .keys
            .maxOrNull()
        val sheetMaxDelay = repeatedMaxDelay ?: nonNullDelays.maxOrNull()?.takeIf { it >= 2 }
        val latestActiveDelayIdx = peerMaxDelays.indices.lastOrNull { peerMaxDelays[it] != null }

        fun isTaskDoneByStudent(idx: Int): Boolean {
            val col = mapping.taskColumns[idx].columnIndex
            val raw = targetRow?.getOrNull(col)?.trim().orEmpty()
            val cAssess = taskColorAssessments[idx]
            return isCompletedCell(raw) ||
                (usesColorBasedGrading &&
                    cAssess != null &&
                    cAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE &&
                    cAssess.healthScore > -0.22f)
        }

        val completedCategories = mapping.taskColumns.indices
            .filter { isTaskDoneByStudent(it) }
            .mapNotNull { mapping.taskColumns[it].category.trim().takeIf(String::isNotEmpty) }
            .toSet()
        val lastCompletedByStudentIdx = mapping.taskColumns.indices.lastOrNull { isTaskDoneByStudent(it) } ?: -1

        val taskComparisons = mapping.taskColumns.mapIndexed { idx, task ->
            val rawMine = targetRow?.getOrNull(task.columnIndex)?.trim().orEmpty()
            val numMine = parseValidScoreCell(rawMine)
            val peerRawValues = peerRawByTask[idx].orEmpty()
            val completionRate = completionRates[idx]
            val peerNums = peerRawValues.mapNotNull(::parseValidScoreCell).sorted()
            val taskMedian = percentile(peerNums, 0.50)
            val colorAssess = taskColorAssessments[idx]
            val effectivePolicy = task.retakePolicy.takeIf { it != TaskRetakePolicy.UNKNOWN }
                ?: mapping.defaultTaskRetakePolicy

            val peerMax = peerMaxDelays[idx]
            val inferredDelay: Int?
            val maxDelayForTask: Int?
            var isExpired: Boolean

            if (task.delayColumnIndex != null) {
                inferredDelay = peerMax
                maxDelayForTask = sheetMaxDelay
                val exceededWaveGap = sheetMaxDelay != null &&
                    peerMax != null &&
                    peerMax >= sheetMaxDelay &&
                    latestActiveDelayIdx != null &&
                    (latestActiveDelayIdx - idx) > sheetMaxDelay
                val supersededByLaterCap = sheetMaxDelay != null &&
                    peerMax != null &&
                    peerMax >= sheetMaxDelay &&
                    ((idx + 1 until mapping.taskColumns.size).any { j ->
                        (peerMaxDelays[j] ?: -1) >= sheetMaxDelay &&
                            ((j + 1) until mapping.taskColumns.size).any { k ->
                                completionRates[k] >= 0.05f || peerMaxDelays[k] != null
                            }
                    })
                isExpired = exceededWaveGap || supersededByLaterCap
            } else {
                // Only report a weekly penalty/delay when the sheet actually has a delay column
                inferredDelay = null
                maxDelayForTask = null
                isExpired = false
            }

            val completedByTextOrColor = isCompletedCell(rawMine) ||
                (colorAssess != null &&
                    colorAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE &&
                    colorAssess.healthScore > -0.22f)
            val laterWaveStarted = (idx + 1 until mapping.taskColumns.size).any { j -> completionRates[j] >= 0.30f }
            val hasCompletedSiblingInCategory = task.category.isNotBlank() && task.category.trim() in completedCategories

            val isLagging = when (effectivePolicy) {
                TaskRetakePolicy.CONTINUOUS_POOL -> {
                    isExpired = false
                    false
                }
                TaskRetakePolicy.ONE_SHOT -> {
                    if (isCompletedCell(rawMine) || (usesColorBasedGrading && numMine != null && numMine > 0.0)) {
                        // Already submitted / graded for a one-shot task (even below maxScore) -> never prompt to redo
                        isExpired = false
                        false
                    } else {
                        val closedOneShot = laterWaveStarted ||
                            lastCompletedByStudentIdx > idx ||
                            hasCompletedSiblingInCategory ||
                            (rawMine == "0" && completionRate >= 0.30f)
                        if (closedOneShot) {
                            isExpired = true
                            false
                        } else if (isExpired) {
                            false
                        } else if (usesColorBasedGrading) {
                            if (colorAssess != null && colorAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE) {
                                colorAssess.healthScore <= -0.22f
                            } else {
                                targetRow != null && completionRate >= 0.35f
                            }
                        } else {
                            targetRow != null && completionRate >= 0.45f
                        }
                    }
                }
                TaskRetakePolicy.RETAKEABLE,
                TaskRetakePolicy.UNKNOWN -> {
                    if (effectivePolicy == TaskRetakePolicy.UNKNOWN &&
                        task.delayColumnIndex == null &&
                        !completedByTextOrColor &&
                        hasCompletedSiblingInCategory &&
                        task.category.any(Char::isDigit) &&
                        laterWaveStarted
                    ) {
                        isExpired = true
                        false
                    } else if (isExpired) {
                        false
                    } else if (task.delayColumnIndex != null && targetRow != null && !completedByTextOrColor) {
                        // Active weekly HW with a real delay column: catch even early-week missing HWs (>=15% or peer delay recorded)
                        peerMax != null || completionRate >= 0.15f
                    } else if (usesColorBasedGrading) {
                        if (colorAssess != null && colorAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE) {
                            colorAssess.healthScore <= -0.22f
                        } else {
                            targetRow != null && completionRate >= 0.35f && !completedByTextOrColor
                        }
                    } else {
                        targetRow != null && completionRate >= 0.45f && !isCompletedCell(rawMine)
                    }
                }
            }

            CanonicalTaskComparison(
                taskTitle = task.title,
                category = task.category,
                studentRawValue = rawMine,
                studentNumericScore = numMine,
                maxScore = task.maxScore,
                groupCompletionRate = completionRate,
                groupMedianScore = taskMedian,
                isLaggingBehindGroup = isLagging,
                inferredDelayWeeks = inferredDelay,
                maxObservedDelayWeeks = maxDelayForTask,
                isExpired = isExpired,
                cellColorHex = colorAssess?.hexRgb,
                cellColorScore = colorAssess?.healthScore,
                cellColorText = colorAssess?.textDescriptionRu.orEmpty(),
                retakePolicy = effectivePolicy,
            )
        }

        val headerRowsForOptions = rows.take(mapping.headerRowCount.coerceIn(1, 6))
        val maxColsForOptions = (headerRowsForOptions + rows.drop(mapping.dataStartRow).take(10))
            .maxOfOrNull { it.size } ?: 0
        val stackedForOptions = HeuristicSheetSchemaDetector.buildStackedColumnHeaders(headerRowsForOptions, maxColsForOptions)
        val headerPairs = extractHeaderColumns(rows, mapping.headerRowCount)
        val rawHeaderByCol = headerPairs.toMap()
        val availableColumnOptions = (0 until maxColsForOptions).mapNotNull { col ->
            val stacked = stackedForOptions.getOrNull(col)?.trim().orEmpty()
            val fallbackRaw = rawHeaderByCol[col]?.trim().orEmpty()
            val label = stacked.ifBlank { fallbackRaw }.ifBlank { "" }
            val myVal = targetRow?.getOrNull(col)?.trim().orEmpty()
            if (label.isBlank() && myVal.isBlank()) return@mapNotNull null
            SheetColumnOption(
                columnIndex = col,
                colLetter = SheetCoordUtils.indexToColLetters(col),
                header = label.ifBlank { "Колонка ${SheetCoordUtils.indexToColLetters(col)}" }.take(64),
                studentValuePreview = if (studentIdRegex.matches(myVal)) "" else myVal.take(24),
            )
        }
        val availableColumns = headerPairs
            .map { it.second }
            .distinct()

        val pinnedCellsSummary = buildList {
            fun formatPin(roleLabel: String, ref: SheetCellRef): String {
                val effectiveRow = if (ref.isStudentRowRelative && ref.tabName == null) {
                    targetIndexed?.sheetRowIndex ?: ref.rowIndex
                } else {
                    ref.rowIndex
                }
                val a1 = SheetCoordUtils.formatA1(effectiveRow, ref.colIndex).ifBlank { ref.a1Ref }
                val tabPrefix = ref.tabName?.let { "$it!" }.orEmpty()
                return "$roleLabel: $tabPrefix$a1"
            }
            mapping.pinnedScoreCell?.let { add(formatPin("Балл", it)) }
            if (mapping.pinnedScoreCell == null && mapping.pinnedSumScoreCells.isNotEmpty()) {
                add("Сумма: " + mapping.pinnedSumScoreCells.take(3).joinToString("+") { it.a1Ref.ifBlank { SheetCoordUtils.formatA1(it.rowIndex, it.colIndex) } })
            }
            mapping.pinnedGradeCell?.let { add(formatPin("Оценка", it)) }
            mapping.pinnedAdmissionCell?.let { add(formatPin("Допуск", it)) }
        }.joinToString(" · ")

        // Build lossless anonymized raw digest of the student's row with per-column group medians.
        // On wide sheets (>25 cols), prioritize summary/named/subtotal/formula-error columns so all
        // assignment totals and broken cells are always visible to the AI instead of getting truncated
        // by sub-problem columns (1.0, 2.0, 3a, 3b...).
        val rawStudentRowDigest = if (targetRow != null) {
            val excludedCols = setOfNotNull(mapping.nameColumnIndex, mapping.groupColumnIndex)
            val priorityKeywords = listOf("итог", "total", "сумм", "оценк", "балл", "дз", "hw", "кр", "к/р", "лаб", "lab", "тест", "экз", "допуск", "зач", "s")
            val entries = headerPairs
                .filter { (col, _) -> col !in excludedCols }
                .mapNotNull { (col, hdr) ->
                    val cellVal = targetRow.getOrNull(col)?.trim().orEmpty()
                    val peerNums = groupRows.mapNotNull { parseValidScoreCell(it.cells.getOrNull(col)) }.sorted()
                    val colMed = if (peerNums.size >= 3) percentile(peerNums, 0.50) else null
                    if (cellVal.isBlank() && colMed == null) return@mapNotNull null
                    val lowHdr = hdr.lowercase()
                    val isPriority = HeuristicSheetSchemaDetector.isFormulaError(cellVal) ||
                        priorityKeywords.any { lowHdr.contains(it) } ||
                        col == validSingleTotalCol ||
                        col in mapping.sumScoreColumnIndices
                    val shortHdr = hdr.take(28)
                    val shownVal = cellVal.ifBlank { "—" }
                    val formatted = if (colMed != null) {
                        val medFmt = if (colMed == colMed.toLong().toDouble()) colMed.toLong().toString() else colMed.toString()
                        "$shortHdr=$shownVal(мед $medFmt)"
                    } else {
                        "$shortHdr=$shownVal"
                    }
                    isPriority to formatted
                }
            val ordered = if (entries.size > 24) {
                val prio = entries.filter { it.first }.map { it.second }
                val rest = entries.filterNot { it.first }.map { it.second }
                (prio + rest).take(28)
            } else {
                entries.map { it.second }.take(28)
            }
            ordered.joinToString("; ").take(950)
        } else {
            ""
        }

        return CanonicalGradeSummary(
            sourceId = sourceId,
            sourceTitle = sourceTitle,
            matchedStudentDisplay = matchedName,
            matchedGroup = matchedGroup,
            studentScore = studentScore,
            maxScore = resolvedMaxScore,
            gradeLabel = gradeLabel,
            admissionStatus = admissionStatus,
            groupPeerCount = groupRows.size,
            groupMedian = groupMedian,
            groupP25 = groupP25,
            groupP75 = groupP75,
            groupMax = groupMax,
            studentPercentile = studentPercentile,
            deltaFromMedian = deltaFromMedian,
            scoreDeltaSinceLastSync = scoreDeltaSinceLast,
            graderComments = comments,
            taskComparisons = taskComparisons,
            availableColumnHeaders = availableColumns,
            availableColumnOptions = availableColumnOptions,
            pinnedCellsSummary = pinnedCellsSummary,
            rawStudentRowDigest = rawStudentRowDigest,
            overallColorHex = resolvedOverall?.hexRgb,
            overallColorScore = resolvedOverall?.healthScore,
            overallColorText = resolvedOverall?.textDescriptionRu.orEmpty(),
            usesColorBasedGrading = usesColorBasedGrading,
            updatedAtEpochMs = nowEpochMs,
        )
    }

    fun evaluateAutoTracker(
        spec: AutoTrackerSpec,
        primaryRows: List<List<String>>,
        primaryColors: List<List<String?>>,
        primaryMapping: SheetSchemaMapping,
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
        userFullName: String,
        userGroupCode: String,
    ): Pair<Double?, String>? {
        if (spec.mode == TrackerExtractionMode.MANUAL_ONLY) return null

        val chosenTab = spec.tabName?.takeIf { it.isNotBlank() }?.let { wanted ->
            secondaryTabs.entries.firstOrNull { (tabName, _) ->
                tabName.equals(wanted, ignoreCase = true) || tabName.contains(wanted, ignoreCase = true)
            }?.value
        }

        val rows = chosenTab?.first ?: primaryRows
        val colors = chosenTab?.second ?: primaryColors
        if (rows.isEmpty()) return null

        val mapping = if (chosenTab != null) {
            HeuristicSheetSchemaDetector.detect(rows, userFullName, userGroupCode)
        } else {
            primaryMapping
        }

        val indexedAll = rows.mapIndexed { idx, r -> IndexedRow(idx, r) }
        val groupRows = filterRowsForGroup(indexedAll, rows, mapping, userFullName, userGroupCode)
        val targetIndexed = findTargetStudentRow(groupRows, mapping.nameColumnIndex, userFullName)
            ?: findTargetStudentRow(indexedAll.drop(mapping.dataStartRow), mapping.nameColumnIndex, userFullName)
            ?: return null
        val targetRow = targetIndexed.cells
        val targetColors = colors.getOrNull(targetIndexed.sheetRowIndex).orEmpty()

        return when (spec.mode) {
            TrackerExtractionMode.MANUAL_ONLY -> null
            TrackerExtractionMode.COLUMN_VALUE -> {
                val hint = spec.columnHeaderHint?.trim().orEmpty()
                val headers = extractHeaderColumns(rows, mapping.headerRowCount)
                val resolvedCol: Int = (
                    spec.columnIndex?.takeIf { it in targetRow.indices }
                        ?: when {
                            hint.equals("__TOTAL__", ignoreCase = true) -> mapping.totalScoreColumnIndex
                            hint.isNotEmpty() -> {
                                headers.firstOrNull { (_, h) -> h.equals(hint, ignoreCase = true) }?.first
                                    ?: headers.firstOrNull { (_, h) -> h.contains(hint, ignoreCase = true) }?.first
                            }
                            else -> null
                        }
                    ) ?: return null
                val raw = targetRow.getOrNull(resolvedCol)?.trim().orEmpty()
                val num = parseValidScoreCell(raw)
                if (num == null && raw.isBlank()) null else (num to raw)
            }
            TrackerExtractionMode.COUNT_COMPLETED_COLUMNS -> {
                val cols = spec.columnIndices.takeIf { it.isNotEmpty() }
                    ?: mapping.taskColumns.map { it.columnIndex }
                if (cols.isEmpty()) return null
                val doneCount = cols.distinct().count { col ->
                    val raw = targetRow.getOrNull(col)?.trim().orEmpty()
                    val colorAssess = CellColorAnalyzer.analyze(targetColors.getOrNull(col))
                    val doneByColor = colorAssess != null &&
                        colorAssess.band != CellColorAnalyzer.ColorHealthBand.INFO_BLUE &&
                        colorAssess.healthScore >= 0.15f
                    isCompletedCell(raw) || doneByColor
                }
                doneCount.toDouble() to doneCount.toString()
            }
            TrackerExtractionMode.SUM_COLUMNS -> {
                val cols = spec.columnIndices.takeIf { it.isNotEmpty() }
                    ?: mapping.sumScoreColumnIndices
                val sum = sumColumns(targetRow, cols) ?: return null
                sum to sum.toString()
            }
        }
    }

    private fun parseDelayInt(raw: String): Int? {
        val d = HeuristicSheetSchemaDetector.parseLocaleDouble(raw) ?: return null
        val rounded = d.roundToInt()
        if (kotlin.math.abs(d - rounded) > 0.01) return null
        return rounded.takeIf { it in 0..10 }
    }

    private val identityHeaderKeywords = listOf(
        "фамил", "имя", "отчеств", "фио", "fio", "student", "full name",
        "email", "e-mail", "почт", "mail", "telegram", "телеграм", "tg", "тг",
        "github", "gitlab", "логин", "login", "username", "ник", "contact", "контакт",
        "телефон", "phone", "isu", "ису", "stud id",
    )
    private val personNameRegex = Regex("""^[А-ЯЁA-Z][а-яёa-z-]+(?:\s+[А-ЯЁA-Z][а-яёa-z-]+){1,2}$""")
    private val handleOrEmailRegex = Regex("""^@[\w.]{3,}$|[\w.+-]+@[\w-]+\.[\w.-]+""")
    private val genericSectionKeywordRegex = Regex("""(?<![a-zа-яё0-9])(поток|stream|группа|group|подгруппа|track|трек|семинар)(?![a-zа-яё0-9])""", RegexOption.IGNORE_CASE)

    internal fun isIdentityOrContactHeader(headerLower: String): Boolean =
        headerLower.isNotBlank() && identityHeaderKeywords.any { headerLower.contains(it) }

    internal fun looksLikePersonalNameOrHandle(raw: String): Boolean {
        val c = raw.trim()
        if (c.isEmpty()) return false
        return personNameRegex.matches(c) || handleOrEmailRegex.containsMatchIn(c)
    }

    internal fun matchesCohortMarker(cell: String, marker: String): Boolean {
        val c = cell.trim()
        val m = marker.trim()
        if (c.isEmpty() || m.isEmpty()) return false
        if (c.equals(m, ignoreCase = true)) return true
        if (m.length <= 3) {
            val escaped = Regex.escape(m)
            if (Regex("""(?<![a-zа-яё0-9])$escaped(?![a-zа-яё0-9])""", RegexOption.IGNORE_CASE).containsMatchIn(c)) {
                return true
            }
        } else if (c.contains(m, ignoreCase = true)) {
            return true
        }
        return FuzzyNameMatcher.groupsMatch(c, m)
    }

    internal fun selectCohortRowsByIndices(
        rawRows: List<List<String>>,
        dataStart: Int,
        nameCol: Int,
        groupCol: Int?,
        userFullName: String,
        userGroupCode: String,
        filterByAcademicGroup: Boolean,
        customCohortMarker: String,
    ): List<Int> {
        val safeDataStart = dataStart.coerceAtLeast(0)
        val dataIndices = (safeDataStart until rawRows.size).toList()
        if (dataIndices.isEmpty()) return emptyList()

        val validStudentIndices = dataIndices.filter { idx ->
            val nm = rawRows[idx].getOrNull(nameCol)?.trim().orEmpty()
            nm.isNotBlank() &&
                !nm.lowercase().startsWith("итого") &&
                !nm.lowercase().startsWith("средн") &&
                !nm.lowercase().startsWith("макс")
        }

        if (!filterByAcademicGroup) {
            val marker = customCohortMarker.trim()
            if (marker.isEmpty()) {
                return validStudentIndices
            }
            if (groupCol != null) {
                val matched = validStudentIndices.filter { idx ->
                    matchesCohortMarker(rawRows[idx].getOrNull(groupCol).orEmpty(), marker)
                }
                if (matched.isNotEmpty()) return matched
            }
            val anyColMatched = validStudentIndices.filter { idx ->
                val row = rawRows[idx]
                row.indices.any { col ->
                    if (col == nameCol) return@any false
                    val cell = row[col].trim()
                    if (cell.isEmpty() || HeuristicSheetSchemaDetector.parseLocaleDouble(cell) != null) {
                        return@any false
                    }
                    matchesCohortMarker(cell, marker)
                }
            }
            if (anyColMatched.isNotEmpty()) return anyColMatched

            val markerSections = rawRows.mapIndexedNotNull { idx, row ->
                val hit = (0..2).any { col -> matchesCohortMarker(row.getOrNull(col).orEmpty(), marker) }
                val looksLikeStudent = (0..2).any { col ->
                    val c = row.getOrNull(col)?.trim().orEmpty()
                    c.matches(Regex("""^[А-ЯЁA-Z][а-яёa-z-]+\s+[А-ЯЁA-Z][а-яёa-z-]+.*$""")) &&
                        !matchesCohortMarker(c, marker)
                }
                if (hit && !looksLikeStudent) idx else null
            }
            if (markerSections.isNotEmpty()) {
                val sectionBoundaryRegex = Regex("""^[A-ZА-Я]{1,3}\d{3,5}\b""", RegexOption.IGNORE_CASE)
                val allSectionLike = rawRows.mapIndexedNotNull { idx, row ->
                    val hasMarker = idx in markerSections
                    val hasOnlyLabel = row.count { it.isNotBlank() } in 1..2 &&
                        row.none { HeuristicSheetSchemaDetector.parseLocaleDouble(it.trim()) != null }
                    val hasGroupOrSectionHdr = (0..2).any { col ->
                        val c = row.getOrNull(col)?.trim().orEmpty()
                        sectionBoundaryRegex.find(c) != null || genericSectionKeywordRegex.containsMatchIn(c)
                    }
                    if (hasMarker || (hasGroupOrSectionHdr && hasOnlyLabel)) idx else null
                }.sorted()
                val collected = mutableListOf<Int>()
                for (startSec in markerSections) {
                    val nextSec = allSectionLike.firstOrNull { it > startSec } ?: rawRows.size
                    val loopStart = (startSec + 1).coerceAtLeast(safeDataStart)
                    for (rIdx in loopStart until nextSec) {
                        val nm = rawRows[rIdx].getOrNull(nameCol)?.trim().orEmpty()
                        if (nm.isNotBlank() &&
                            !nm.lowercase().startsWith("итого") &&
                            !nm.lowercase().startsWith("средн") &&
                            !nm.lowercase().startsWith("макс")
                        ) {
                            collected.add(rIdx)
                        }
                    }
                }
                if (collected.isNotEmpty()) return collected.distinct()
            }
            // Do NOT silently fall back to the entire sheet under a mistyped/unmatched custom marker.
            return emptyList()
        }

        if (groupCol != null && userGroupCode.isNotBlank()) {
            val matching = validStudentIndices.filter { idx ->
                val cell = rawRows[idx].getOrNull(groupCol)?.trim().orEmpty()
                FuzzyNameMatcher.groupsMatch(cell, userGroupCode)
            }
            if (matching.isNotEmpty()) return matching
        }

        val sectionRegex = Regex("""^[A-ZА-Я]{1,3}\d{3,5}\b""", RegexOption.IGNORE_CASE)
        val sectionHeaders = rawRows.mapIndexedNotNull { idx, row ->
            val groupMatch = (0..2).firstNotNullOfOrNull { col ->
                val cell = row.getOrNull(col)?.trim().orEmpty()
                sectionRegex.find(cell)?.value
            }
            val looksLikeStudentRow = (0..2).any { col ->
                val c = row.getOrNull(col)?.trim().orEmpty()
                c.matches(Regex("""^[А-ЯЁA-Z][а-яёa-z-]+\s+[А-ЯЁA-Z][а-яёa-z-]+.*$""")) &&
                    sectionRegex.find(c) == null
            }
            if (groupMatch != null && !looksLikeStudentRow) {
                idx to groupMatch
            } else {
                null
            }
        }
        if (sectionHeaders.size >= 2) {
            val targetSectionIdx = if (userGroupCode.isNotBlank()) {
                sectionHeaders.indexOfFirst { (_, code) -> FuzzyNameMatcher.groupsMatch(code, userGroupCode) }
            } else {
                -1
            }
            val resolvedSectionIdx = if (targetSectionIdx >= 0) {
                targetSectionIdx
            } else if (userFullName.isNotBlank()) {
                val userRowIdx = rawRows.indexOfFirst { r ->
                    FuzzyNameMatcher.matchScore(userFullName, r.getOrNull(nameCol).orEmpty()) >= 0.82
                }
                sectionHeaders.indexOfLast { (rowIdx, _) -> rowIdx < userRowIdx }
            } else {
                0
            }
            if (resolvedSectionIdx >= 0) {
                val startRow = sectionHeaders[resolvedSectionIdx].first + 1
                val endRow = sectionHeaders.getOrNull(resolvedSectionIdx + 1)?.first ?: rawRows.size
                val sectionIndices = sectionHeaders.map { it.first }.toSet()
                return (startRow.coerceAtMost(rawRows.size) until endRow.coerceAtMost(rawRows.size)).filter { idx ->
                    idx !in sectionIndices && rawRows[idx].getOrNull(nameCol)?.isNotBlank() == true
                }
            }
        }

        return validStudentIndices
    }

    private fun filterRowsForGroup(
        indexedRows: List<IndexedRow>,
        rawRows: List<List<String>>,
        mapping: SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
        filterByAcademicGroup: Boolean = true,
        customCohortMarker: String = "",
    ): List<IndexedRow> {
        val selectedIndices = selectCohortRowsByIndices(
            rawRows = rawRows,
            dataStart = mapping.dataStartRow,
            nameCol = mapping.nameColumnIndex,
            groupCol = mapping.groupColumnIndex,
            userFullName = userFullName,
            userGroupCode = userGroupCode,
            filterByAcademicGroup = filterByAcademicGroup,
            customCohortMarker = customCohortMarker,
        )
        return selectedIndices.mapNotNull { idx -> indexedRows.getOrNull(idx) }
    }

    private fun findTargetStudentRow(
        rows: List<IndexedRow>,
        nameCol: Int,
        userFullName: String,
    ): IndexedRow? {
        if (userFullName.isBlank()) return null
        return rows.maxByOrNull { row ->
            FuzzyNameMatcher.matchScore(userFullName, row.cells.getOrNull(nameCol).orEmpty())
        }?.takeIf { row ->
            FuzzyNameMatcher.matchScore(userFullName, row.cells.getOrNull(nameCol).orEmpty()) >= 0.82
        }
    }

    private fun sumColumns(row: List<String>?, columnIndices: List<Int>): Double? {
        if (row == null || columnIndices.isEmpty()) return null
        var sum = 0.0
        var count = 0
        for (col in columnIndices) {
            val v = parseValidScoreCell(row.getOrNull(col))
            if (v != null) {
                sum += v
                count++
            }
        }
        return if (count > 0) ((sum * 100.0).roundToInt() / 100.0) else null
    }

    private fun parseValidScoreCell(raw: String?): Double? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || HeuristicSheetSchemaDetector.isFormulaError(trimmed)) return null
        if (studentIdRegex.matches(trimmed)) return null
        return HeuristicSheetSchemaDetector.parseLocaleDouble(trimmed)
    }

    private fun isColumnStudentIdValues(rows: List<IndexedRow>, col: Int): Boolean {
        val sample = rows.take(15).mapNotNull { it.cells.getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
        if (sample.size < 2) return false
        return sample.count { studentIdRegex.matches(it) } * 2 >= sample.size
    }

    private fun inferRowSum(row: List<String>?, mapping: SheetSchemaMapping): Double? {
        if (row == null || mapping.taskColumns.isEmpty()) return null
        var sum = 0.0
        var count = 0
        for (task in mapping.taskColumns) {
            val v = parseValidScoreCell(row.getOrNull(task.columnIndex))
            if (v != null) {
                sum += v
                count++
            }
        }
        return if (count > 0) ((sum * 100.0).roundToInt() / 100.0) else null
    }

    private fun isCompletedCell(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "?" || trimmed == "-" || trimmed.equals("нет", true) || trimmed == "0") {
            return false
        }
        val num = HeuristicSheetSchemaDetector.parseLocaleDouble(trimmed)
        if (num != null) return num > 0.0
        return trimmed.startsWith("+") ||
            trimmed.equals("да", true) ||
            trimmed.equals("ok", true) ||
            trimmed.equals("зачет", true) ||
            trimmed.equals("зачёт", true)
    }

    private fun percentile(sortedValues: List<Double>, q: Double): Double? {
        if (sortedValues.isEmpty()) return null
        if (sortedValues.size == 1) return sortedValues.first()
        val pos = q * (sortedValues.size - 1)
        val low = pos.toInt()
        val high = (low + 1).coerceAtMost(sortedValues.lastIndex)
        val frac = pos - low
        val raw = sortedValues[low] + frac * (sortedValues[high] - sortedValues[low])
        return (raw * 100.0).roundToInt() / 100.0
    }
}
