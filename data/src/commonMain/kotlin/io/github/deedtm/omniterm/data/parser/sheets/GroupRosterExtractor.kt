package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.domain.model.GroupPeerEntry
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.ScoreHistogramBucket
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Extracts strictly LOCAL-ONLY classmate standings & score distribution histogram
 * from a Google Sheet for the user's academic group.
 *
 * PRIVACY INVARIANT: Output [GroupRosterSnapshot] is stored ONLY in Room `group_rosters`
 * and is never included in CanonicalSubjectState, cloud LLM prompts, or JSON backups.
 */
object GroupRosterExtractor {

    private val studentIdRegex = Regex("""^\d{5,8}$""")

    fun extract(
        sourceId: String,
        subjectId: String,
        sourceTitle: String,
        rows: List<List<String>>,
        mapping: SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
        nowEpochMs: Long,
        cellColors: List<List<String?>> = emptyList(),
    ): GroupRosterSnapshot? {
        if (mapping.sheetKind == SheetKind.SYLLABUS_TABLE || rows.size < 2) return null

        val dataRows = rows.mapIndexed { idx, cells -> idx to cells }.drop(mapping.dataStartRow)
        if (dataRows.isEmpty()) return null

        val groupRows = selectGroupRows(
            allRows = rows,
            dataRows = dataRows,
            mapping = mapping,
            userFullName = userFullName,
            userGroupCode = userGroupCode,
        ).filter { (_, cells) ->
            val name = cells.getOrNull(mapping.nameColumnIndex)?.trim().orEmpty()
            name.isNotBlank() &&
                !name.lowercase().startsWith("итого") &&
                !name.lowercase().startsWith("средн") &&
                !name.lowercase().startsWith("макс")
        }
        if (groupRows.isEmpty()) return null

        val targetSheetIdx = findTargetRowIndex(groupRows, mapping.nameColumnIndex, userFullName)
        val matchedGroup = targetSheetIdx
            ?.let { targetIdx ->
                val targetCells = groupRows.firstOrNull { it.first == targetIdx }?.second
                mapping.groupColumnIndex?.let { gCol -> targetCells?.getOrNull(gCol)?.trim() }
            }
            ?.takeIf { it.isNotBlank() }
            ?: userGroupCode

        val isPinnedOrManual = mapping.generatedBy == "MANUAL" || mapping.generatedBy == "AI_CELL_PINNED"
        val totalCol = mapping.pinnedScoreCell?.takeIf { it.tabName.isNullOrBlank() }?.colIndex
            ?: mapping.totalScoreColumnIndex
        val gradeCol = mapping.pinnedGradeCell?.takeIf { it.tabName.isNullOrBlank() }?.colIndex
            ?: mapping.gradeColumnIndex
        val admCol = mapping.pinnedAdmissionCell?.takeIf { it.tabName.isNullOrBlank() }?.colIndex
            ?: mapping.admissionColumnIndex
        val validSingleTotalCol = totalCol?.takeIf { col ->
            val sample = groupRows.mapNotNull { (_, c) -> parseValidScore(c.getOrNull(col)) }
            sample.isNotEmpty() && (isPinnedOrManual || sample.distinct().size > 1) && !isStudentIdColumn(groupRows.map { it.second }, col)
        }

        val totalTasksCount = mapping.taskColumns.size
        val rawEntries = groupRows.map { (sheetIdx, cells) ->
            val name = cells.getOrNull(mapping.nameColumnIndex)?.trim().orEmpty()
            val isMe = sheetIdx == targetSheetIdx
            val pinnedScore = mapping.pinnedScoreCell
            val totalScore = when (mapping.totalScoreMode) {
                TotalScoreMode.NONE -> if (pinnedScore != null && pinnedScore.tabName.isNullOrBlank()) {
                    parseValidScore(cells.getOrNull(pinnedScore.colIndex))
                } else {
                    null
                }
                TotalScoreMode.SUM_OF_COLUMNS -> {
                    val cols = mapping.pinnedSumScoreCells
                        .filter { it.tabName.isNullOrBlank() }
                        .map { it.colIndex }
                        .ifEmpty { mapping.sumScoreColumnIndices }
                    sumColumns(cells, cols) ?: if (isPinnedOrManual) null else inferTaskSum(cells, mapping)
                }
                TotalScoreMode.SINGLE_COLUMN -> if (validSingleTotalCol != null) {
                    parseValidScore(cells.getOrNull(validSingleTotalCol))
                } else if (isPinnedOrManual) {
                    null
                } else {
                    sumColumns(cells, mapping.sumScoreColumnIndices) ?: inferTaskSum(cells, mapping)
                }
            }
            val gradeRaw = gradeCol?.let { cells.getOrNull(it)?.trim() }.orEmpty()
            val gradeLabel = if (studentIdRegex.matches(gradeRaw) || HeuristicSheetSchemaDetector.isFormulaError(gradeRaw)) "" else gradeRaw
            val admRaw = admCol?.let { cells.getOrNull(it)?.trim() }.orEmpty()
            val admissionStatus = if (HeuristicSheetSchemaDetector.isFormulaError(admRaw)) "" else admRaw
            val doneTasks = mapping.taskColumns.count { t -> isCompletedCell(cells.getOrNull(t.columnIndex).orEmpty()) }
            val colorHex = validSingleTotalCol?.let { col ->
                CellColorAnalyzer.analyze(cellColors.getOrNull(sheetIdx)?.getOrNull(col))?.hexRgb
            }

            Triple(
                isMe,
                totalScore,
                GroupPeerEntry(
                    rank = 0,
                    displayName = name,
                    anonymizedLabel = "",
                    isCurrentUser = isMe,
                    totalScore = totalScore,
                    gradeLabel = gradeLabel,
                    admissionStatus = admissionStatus,
                    completedTasksCount = doneTasks,
                    totalTasksCount = totalTasksCount,
                    overallColorHex = colorHex,
                ),
            )
        }

        val sorted = rawEntries.sortedWith(
            compareByDescending<Triple<Boolean, Double?, GroupPeerEntry>> { it.second != null }
                .thenByDescending { it.second ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { it.third.completedTasksCount }
                .thenBy { it.third.displayName.lowercase() },
        )

        var currentRank = 0
        var prevScore: Double? = null
        var anonCounter = 0
        val peers = sorted.mapIndexed { idx, (_, score, entry) ->
            val rank = if (score != null) {
                val prev = prevScore
                if (prev == null || kotlin.math.abs(score - prev) > 0.001) {
                    currentRank = idx + 1
                }
                prevScore = score
                currentRank
            } else {
                0
            }
            val anonLabel = if (entry.isCurrentUser) "Вы" else "Студент #${++anonCounter}"
            entry.copy(rank = rank, anonymizedLabel = anonLabel)
        }

        val scores = peers.mapNotNull { it.totalScore }.sorted()
        val meanScore = if (scores.isNotEmpty()) ((scores.average() * 100.0).roundToInt() / 100.0) else null
        val medianScore = percentile(scores, 0.50)
        val p25 = percentile(scores, 0.25)
        val p75 = percentile(scores, 0.75)
        val observedMax = scores.maxOrNull()
        val effectiveMax = mapping.maxTotalScore?.takeIf { it > 0.0 && (observedMax == null || it >= observedMax) }
            ?: observedMax
        val currentUserScore = peers.firstOrNull { it.isCurrentUser }?.totalScore
        val currentUserRank = peers.firstOrNull { it.isCurrentUser && it.rank > 0 }?.rank
        val histogram = buildHistogram(scores, effectiveMax, currentUserScore)

        return GroupRosterSnapshot(
            sourceId = sourceId,
            subjectId = subjectId,
            sourceTitle = sourceTitle,
            groupCode = matchedGroup,
            maxScore = effectiveMax,
            meanScore = meanScore,
            medianScore = medianScore,
            p25 = p25,
            p75 = p75,
            currentUserRank = currentUserRank,
            rankedCount = scores.size,
            peers = peers,
            histogram = histogram,
            updatedAtEpochMs = nowEpochMs,
        )
    }

    private fun buildHistogram(
        sortedScores: List<Double>,
        maxScore: Double?,
        currentUserScore: Double?,
    ): List<ScoreHistogramBucket> {
        if (sortedScores.isEmpty()) return emptyList()
        val minVal = sortedScores.first()
        val rawMax = maxScore ?: sortedScores.last()
        val span = (rawMax - minVal).coerceAtLeast(1.0)
        val bucketCount = when {
            sortedScores.size <= 6 -> 4
            sortedScores.size <= 14 -> 5
            else -> 6
        }
        val start = if (minVal >= 0.0 && minVal < rawMax * 0.25) 0.0 else floor(minVal)
        val step = ceil(((rawMax - start).coerceAtLeast(span)) / bucketCount.toDouble()).coerceAtLeast(1.0)

        return (0 until bucketCount).map { idx ->
            val lo = start + idx * step
            val hi = lo + step
            val isLast = idx == bucketCount - 1
            val count = sortedScores.count { s ->
                if (isLast) s >= lo && s <= hi + 0.001 else s >= lo && s < hi
            }
            val containsUser = currentUserScore != null &&
                if (isLast) currentUserScore >= lo && currentUserScore <= hi + 0.001
                else currentUserScore >= lo && currentUserScore < hi
            val label = "${lo.roundToInt()}–${hi.roundToInt()}"
            ScoreHistogramBucket(
                rangeLabel = label,
                minInclusive = lo,
                maxExclusive = hi,
                count = count,
                containsCurrentUser = containsUser,
            )
        }
    }

    private fun selectGroupRows(
        allRows: List<List<String>>,
        dataRows: List<Pair<Int, List<String>>>,
        mapping: SheetSchemaMapping,
        userFullName: String,
        userGroupCode: String,
    ): List<Pair<Int, List<String>>> {
        val groupCol = mapping.groupColumnIndex
        if (groupCol != null && userGroupCode.isNotBlank()) {
            val matching = dataRows.filter { (_, cells) ->
                FuzzyNameMatcher.groupsMatch(cells.getOrNull(groupCol)?.trim().orEmpty(), userGroupCode)
            }
            if (matching.isNotEmpty()) return matching
        }

        val sectionRegex = Regex("""^[A-ZА-Я]{1,3}\d{3,5}\b""", RegexOption.IGNORE_CASE)
        val sectionHeaders = allRows.mapIndexedNotNull { idx, row ->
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
                val userRowIdx = allRows.indexOfFirst { r ->
                    FuzzyNameMatcher.matchScore(userFullName, r.getOrNull(mapping.nameColumnIndex).orEmpty()) >= 0.82
                }
                sectionHeaders.indexOfLast { (rowIdx, _) -> rowIdx < userRowIdx }
            } else {
                0
            }
            if (resolvedIdx >= 0) {
                val startRow = sectionHeaders[resolvedIdx].first + 1
                val endRow = sectionHeaders.getOrNull(resolvedIdx + 1)?.first ?: allRows.size
                val sectionIndices = sectionHeaders.map { it.first }.toSet()
                return allRows.mapIndexed { i, r -> i to r }
                    .subList(startRow.coerceAtMost(allRows.size), endRow.coerceAtMost(allRows.size))
                    .filter { (i, r) -> i !in sectionIndices && r.getOrNull(mapping.nameColumnIndex)?.isNotBlank() == true }
            }
        }
        return dataRows
    }

    private fun findTargetRowIndex(
        rows: List<Pair<Int, List<String>>>,
        nameCol: Int,
        userFullName: String,
    ): Int? {
        if (userFullName.isBlank()) return null
        return rows.maxByOrNull { (_, cells) ->
            FuzzyNameMatcher.matchScore(userFullName, cells.getOrNull(nameCol).orEmpty())
        }?.takeIf { (_, cells) ->
            FuzzyNameMatcher.matchScore(userFullName, cells.getOrNull(nameCol).orEmpty()) >= 0.82
        }?.first
    }

    private fun sumColumns(row: List<String>, indices: List<Int>): Double? {
        if (indices.isEmpty()) return null
        var sum = 0.0
        var count = 0
        for (col in indices) {
            val v = parseValidScore(row.getOrNull(col))
            if (v != null) {
                sum += v
                count++
            }
        }
        return if (count > 0) ((sum * 100.0).roundToInt() / 100.0) else null
    }

    private fun inferTaskSum(row: List<String>, mapping: SheetSchemaMapping): Double? {
        if (mapping.taskColumns.isEmpty()) return null
        var sum = 0.0
        var count = 0
        for (t in mapping.taskColumns) {
            val v = parseValidScore(row.getOrNull(t.columnIndex))
            if (v != null) {
                sum += v
                count++
            }
        }
        return if (count > 0) ((sum * 100.0).roundToInt() / 100.0) else null
    }

    private fun parseValidScore(raw: String?): Double? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || HeuristicSheetSchemaDetector.isFormulaError(trimmed)) return null
        if (studentIdRegex.matches(trimmed)) return null
        return HeuristicSheetSchemaDetector.parseLocaleDouble(trimmed)
    }

    private fun isStudentIdColumn(rows: List<List<String>>, col: Int): Boolean {
        val sample = rows.take(15).mapNotNull { it.getOrNull(col)?.trim()?.takeIf(String::isNotBlank) }
        if (sample.size < 2) return false
        return sample.count { studentIdRegex.matches(it) } * 2 >= sample.size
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
