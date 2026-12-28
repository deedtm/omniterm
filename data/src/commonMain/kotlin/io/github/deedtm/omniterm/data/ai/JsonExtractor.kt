package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.data.local.db.dataJson
import io.github.deedtm.omniterm.data.parser.sheets.HeuristicSheetSchemaDetector
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.AutoTrackerSpec
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseScoringMode
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.CourseUrgencyPolicy
import io.github.deedtm.omniterm.domain.model.CourseWidgetConfig
import io.github.deedtm.omniterm.domain.model.CourseWidgetType
import io.github.deedtm.omniterm.domain.model.ExtractedSheetEvent
import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.MappedTaskColumn
import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.OneOffSheetExtract
import io.github.deedtm.omniterm.domain.model.PlannedAction
import io.github.deedtm.omniterm.domain.model.PinnedCellRole
import io.github.deedtm.omniterm.domain.model.SheetCellRef
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SheetSourceCatalog
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectAllocation
import io.github.deedtm.omniterm.domain.model.SubjectFactKind
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TabColumnRef
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import io.github.deedtm.omniterm.domain.model.TrackerExtractionMode
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

data class ParsedSheetReview(
    val mapping: SheetSchemaMapping,
    val upcomingEvents: List<ExtractedSheetEvent> = emptyList(),
)

data class ParsedCourseBlueprint(
    val blueprint: CourseBlueprint,
    val sheetMappingsBySourceId: Map<String, SheetSchemaMapping> = emptyMap(),
)

data class ParsedAiSheetLaggingTask(
    val title: String,
    val studentValue: String,
    val groupCompletionRate: Float,
)

data class ParsedAiSheetEvaluation(
    val studentScore: Double?,
    val maxScore: Double?,
    val groupMedian: Double?,
    val groupMax: Double?,
    val studentPercentile: Float?,
    val peerScores: List<Double> = emptyList(),
    val gradeLabel: String,
    val admissionStatus: String,
    val laggingTasks: List<ParsedAiSheetLaggingTask>,
    val summaryNote: String,
)

/**
 * Extracts, repairs, and deserializes JSON objects from LLM responses
 * (handles markdown fences, unescaped internal quotes, stray control chars, and token truncation).
 */
object JsonExtractor {

    @Serializable
    private data class PlanDto(
        val executiveSummary: String = "",
        val allocations: List<SubjectAllocation> = emptyList(),
        val prioritizedTasks: List<PlannedAction> = emptyList(),
        val weakSpots: List<String> = emptyList(),
        val strongSpots: List<String> = emptyList(),
        val tacticalAdvice: List<String> = emptyList(),
    )

    @Serializable
    private data class SheetTaskColDto(
        val columnIndex: Int? = null,
        val title: String? = null,
        val category: String? = null,
        val maxScore: Double? = null,
        val delayColumnIndex: Int? = null,
        val retakePolicy: String? = null,
    )

    @Serializable
    private data class UpcomingEventDto(
        val title: String? = null,
        val dueIsoDate: String? = null,
        val kind: String? = null,
        val notes: String? = null,
    )

    @Serializable
    private data class SheetMappingDto(
        val sourceId: String? = null,
        val sheetKind: String? = null,
        val headerRowCount: Int? = null,
        val dataStartRow: Int? = null,
        val nameColumnIndex: Int? = null,
        val groupColumnIndex: Int? = null,
        val totalScoreColumnIndex: Int? = null,
        val totalScoreMode: String? = null,
        val sumScoreColumnIndices: List<Int>? = null,
        val maxTotalScore: Double? = null,
        val gradeColumnIndex: Int? = null,
        val admissionColumnIndex: Int? = null,
        val commentColumnIndices: List<Int>? = null,
        val taskColumns: List<SheetTaskColDto>? = null,
        val useColorBasedEvaluation: Boolean? = null,
        val defaultTaskRetakePolicy: String? = null,
        val upcomingEvents: List<UpcomingEventDto>? = null,
        val sheetNotes: String? = null,
    )

    @Serializable
    private data class SheetBindingV2Dto(
        val sourceId: String? = null,
        val scoreMode: String? = null,
        val scoreColumnIds: List<String>? = null,
        val gradeColumnId: String? = null,
        val admissionColumnId: String? = null,
        val activeTaskGroupIds: List<String>? = null,
        val maxScore: Double? = null,
    )

    @Serializable
    private data class TrackerV2Dto(
        val id: String? = null,
        val title: String? = null,
        val unit: String? = null,
        val target: Double? = null,
        val maxWeeklyRate: Double? = null,
        val isBarrier: Boolean? = null,
        val deadlineIsoDate: String? = null,
        val sourceId: String? = null,
        val bindingId: String? = null,
        val extractMode: String? = null,
    )

    @Serializable
    private data class CourseBlueprintV2Dto(
        val assessmentFormat: String? = null,
        val scoringMode: String? = null,
        val passThreshold: Double? = null,
        val targetThreshold: Double? = null,
        val shortRule: String? = null,
        val taskPolicy: String? = null,
        val trackPeerComparison: Boolean? = null,
        val trackOpenTasks: Boolean? = null,
        val ignoreMidSemesterFailGrade: Boolean? = null,
        val sheetBindings: List<SheetBindingV2Dto>? = null,
        val trackers: List<TrackerV2Dto>? = null,
        val upcomingEvents: List<UpcomingEventDto>? = null,
    )

    @Serializable
    data class MaterialNormDto(
        val topics: List<String> = emptyList(),
        val rulesExtracted: List<String> = emptyList(),
        val compactSummary: String = "",
    )

    @Serializable
    private data class InboxActionDto(
        val type: String? = null,
        val subjectId: String? = null,
        val subjectName: String? = null,
        val newSubjectName: String? = null,
        val title: String? = null,
        val detail: String? = null,
        val factKind: String? = null,
        val dueIsoDate: String? = null,
        val taskKind: String? = null,
        val hasLatePenalty: Boolean? = null,
        val metricId: String? = null,
        val metricDelta: Double? = null,
        val temperature: String? = null,
        val sheetUrl: String? = null,
        val url: String? = null,
        val sourceType: String? = null,
        val infoCategory: String? = null,
        val sourceLabel: String? = null,
        val assessmentFormat: String? = null,
        val targetGrade: String? = null,
        val examIsoDate: String? = null,
        val submissionDaysOfWeek: List<Int>? = null,
        val weeklyClassHours: Float? = null,
        val gradingSystem: String? = null,
        val passThreshold: String? = null,
        val checkingFormat: String? = null,
        val importance: String? = null,
        val iconKey: String? = null,
        val topicKey: String? = null,
        val memoryCategory: String? = null,
        val replacesMemoryIds: List<String>? = null,
        val validUntilIsoDate: String? = null,
        val finalResultLabel: String? = null,
        val lifecycleStatus: String? = null,
    )

    @Serializable
    private data class InboxParseDto(
        val summary: String? = null,
        val actions: List<InboxActionDto>? = null,
    )

    @Serializable
    private data class AiSheetLagTaskDto(
        val title: String? = null,
        val studentValue: String? = null,
        val groupCompletionRate: Double? = null,
    )

    @Serializable
    private data class AiSheetEvalDto(
        val studentScore: Double? = null,
        val maxScore: Double? = null,
        val groupMedian: Double? = null,
        val groupMax: Double? = null,
        val studentPercentile: Double? = null,
        val peerScores: List<Double>? = null,
        val gradeLabel: String? = null,
        val admissionStatus: String? = null,
        val laggingTasks: List<AiSheetLagTaskDto>? = null,
        val summaryNote: String? = null,
    )

    @Serializable
    private data class PinnedCellDto(
        val tab: String? = null,
        val a1: String? = null,
        val label: String? = null,
        val isFixed: Boolean? = null,
    )

    @Serializable
    private data class CellPinnedMappingDto(
        val sheetKind: String? = null,
        val studentRowExcel: Int? = null,
        val scoreCell: PinnedCellDto? = null,
        val sumScoreCells: List<PinnedCellDto>? = null,
        val maxScoreCell: PinnedCellDto? = null,
        val maxTotalScore: Double? = null,
        val gradeCell: PinnedCellDto? = null,
        val admissionCell: PinnedCellDto? = null,
        val extraCells: List<PinnedCellDto>? = null,
        val useColorBasedEvaluation: Boolean? = null,
        val sheetNotes: String? = null,
    )

    fun extractJsonObject(raw: String): String {
        val stripped = stripFences(raw)
        val start = stripped.indexOf('{')
        if (start == -1) return stripped

        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until stripped.length) {
            val ch = stripped[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                if (!inString || isLikelyClosingQuote(stripped, i)) {
                    inString = !inString
                }
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return stripped.substring(start, i + 1)
                    }
                }
            }
        }
        return stripped.substring(start)
    }

    private enum class FrameState {
        OBJ_KEY_OR_END,
        OBJ_COLON,
        OBJ_VALUE,
        OBJ_COMMA_OR_END,
        ARR_VAL_OR_END,
        ARR_COMMA_OR_END,
    }

    /**
     * Repairs common on-device LLM JSON failures using an explicit per-frame state machine:
     * 1) Markdown fences & surrounding prose
     * 2) Unescaped ASCII double quotes inside Russian/prose string values (e.g. `"в "темпе""`)
     * 3) Stray quotes right after closing `]` or `}` (e.g. `...FX."]"}"}` from Gemini Nano)
     * 4) Raw unescaped newlines/tabs or stray backslashes inside strings
     * 5) Output truncated mid-string / mid-key / mid-array at token limit
     * 6) Trailing commas and mismatched closers
     */
    fun repairJson(raw: String): String {
        val extracted = extractJsonObject(raw)
        if (!extracted.startsWith('{')) return extracted

        val sb = StringBuilder(extracted.length + 32)
        val stack = ArrayList<FrameState>()
        var lastKeyStartInSb = -1
        var inString = false
        var escaped = false
        var currentStringIsKey = false

        fun top(): FrameState? = stack.lastOrNull()
        fun setTop(state: FrameState) {
            if (stack.isNotEmpty()) stack[stack.lastIndex] = state
        }
        fun markParentValueComplete() {
            when (top()) {
                FrameState.OBJ_VALUE -> setTop(FrameState.OBJ_COMMA_OR_END)
                FrameState.ARR_VAL_OR_END -> setTop(FrameState.ARR_COMMA_OR_END)
                else -> Unit
            }
        }

        var i = 0
        while (i < extracted.length) {
            val ch = extracted[i]
            if (inString) {
                if (escaped) {
                    sb.append(ch)
                    escaped = false
                    i++
                    continue
                }
                if (ch == '\\') {
                    val next = extracted.getOrNull(i + 1)
                    if (next != null && next in "\"\\/bfnrtu") {
                        sb.append('\\')
                        escaped = true
                    } else {
                        sb.append("\\\\")
                    }
                    i++
                    continue
                }
                when (ch) {
                    '\r' -> Unit
                    '\n' -> sb.append("\\n")
                    '\t' -> sb.append("\\t")
                    '"' -> {
                        if (isLikelyClosingQuote(extracted, i)) {
                            sb.append('"')
                            inString = false
                            if (currentStringIsKey) {
                                setTop(FrameState.OBJ_COLON)
                            } else {
                                markParentValueComplete()
                            }
                            currentStringIsKey = false
                        } else {
                            sb.append("\\\"")
                        }
                    }
                    else -> sb.append(if (ch.code < 0x20) ' ' else ch)
                }
                i++
                continue
            }

            // Outside string
            when {
                ch.isWhitespace() -> sb.append(ch)
                ch == '"' -> {
                    when (top()) {
                        FrameState.OBJ_KEY_OR_END -> {
                            currentStringIsKey = true
                            lastKeyStartInSb = sb.length
                            sb.append('"')
                            inString = true
                        }
                        FrameState.OBJ_VALUE, FrameState.ARR_VAL_OR_END -> {
                            currentStringIsKey = false
                            sb.append('"')
                            inString = true
                        }
                        FrameState.OBJ_COMMA_OR_END, FrameState.ARR_COMMA_OR_END -> {
                            val next = peekNonWhitespace(extracted, i + 1)
                            if (next == '}' || next == ']' || next == '"' || next == null) {
                                // Stray quote emitted right after `]` / `}` / value (e.g. `...FX."]"}"}`) — drop it!
                            } else {
                                // Missing comma before next key or array element
                                sb.append(',')
                                if (top() == FrameState.OBJ_COMMA_OR_END) {
                                    currentStringIsKey = true
                                    lastKeyStartInSb = sb.length
                                    setTop(FrameState.OBJ_KEY_OR_END)
                                } else {
                                    currentStringIsKey = false
                                    setTop(FrameState.ARR_VAL_OR_END)
                                }
                                sb.append('"')
                                inString = true
                            }
                        }
                        FrameState.OBJ_COLON -> {
                            val next = peekNonWhitespace(extracted, i + 1)
                            if (next == '}' || next == ']' || next == null) {
                                // drop stray quote
                            } else {
                                sb.append(':')
                                currentStringIsKey = false
                                sb.append('"')
                                inString = true
                                setTop(FrameState.OBJ_VALUE)
                            }
                        }
                        null -> break
                    }
                }
                ch == '{' -> {
                    if (top() == null && sb.isNotEmpty()) break
                    if (top() == FrameState.OBJ_COLON) {
                        setTop(FrameState.OBJ_VALUE)
                        sb.append(':')
                    }
                    stack.add(FrameState.OBJ_KEY_OR_END)
                    lastKeyStartInSb = -1
                    sb.append('{')
                }
                ch == '[' -> {
                    if (top() == FrameState.OBJ_COLON) {
                        setTop(FrameState.OBJ_VALUE)
                        sb.append(':')
                    }
                    stack.add(FrameState.ARR_VAL_OR_END)
                    lastKeyStartInSb = -1
                    sb.append('[')
                }
                ch == ':' -> {
                    if (top() == FrameState.OBJ_COLON) {
                        setTop(FrameState.OBJ_VALUE)
                        sb.append(':')
                    }
                }
                ch == ',' -> {
                    val nextChar = peekNonWhitespace(extracted, i + 1)
                    if (nextChar == '}' || nextChar == ']') {
                        // Drop trailing comma
                    } else {
                        when (top()) {
                            FrameState.OBJ_COMMA_OR_END -> {
                                sb.append(',')
                                setTop(FrameState.OBJ_KEY_OR_END)
                                lastKeyStartInSb = -1
                            }
                            FrameState.ARR_COMMA_OR_END -> {
                                sb.append(',')
                                setTop(FrameState.ARR_VAL_OR_END)
                            }
                            else -> Unit
                        }
                    }
                }
                ch == '}' -> {
                    val topState = top()
                    if (topState == FrameState.OBJ_KEY_OR_END ||
                        topState == FrameState.OBJ_COMMA_OR_END ||
                        topState == FrameState.OBJ_COLON
                    ) {
                        if (topState == FrameState.OBJ_COLON && lastKeyStartInSb >= 0) {
                            sb.setLength(lastKeyStartInSb)
                            trimTrailingCommaOrSpace(sb)
                        }
                        stack.removeAt(stack.lastIndex)
                        lastKeyStartInSb = -1
                        sb.append('}')
                        markParentValueComplete()
                        if (stack.isEmpty()) break
                    }
                }
                ch == ']' -> {
                    val topState = top()
                    if (topState == FrameState.ARR_VAL_OR_END || topState == FrameState.ARR_COMMA_OR_END) {
                        stack.removeAt(stack.lastIndex)
                        lastKeyStartInSb = -1
                        sb.append(']')
                        markParentValueComplete()
                    }
                }
                else -> {
                    if (top() == FrameState.OBJ_VALUE || top() == FrameState.ARR_VAL_OR_END) {
                        sb.append(ch)
                        val nextCh = extracted.getOrNull(i + 1)
                        if (nextCh == null || nextCh == ',' || nextCh == '}' || nextCh == ']' || nextCh.isWhitespace()) {
                            markParentValueComplete()
                        }
                    }
                }
            }
            i++
        }

        if (inString) {
            if (currentStringIsKey && lastKeyStartInSb >= 0) {
                sb.setLength(lastKeyStartInSb)
            } else {
                if (sb.endsWith("\\")) sb.setLength(sb.length - 1)
                sb.append('"')
                markParentValueComplete()
            }
        } else if (top() == FrameState.OBJ_COLON && lastKeyStartInSb >= 0) {
            sb.setLength(lastKeyStartInSb)
        }

        val charStack = stack.map { frame ->
            when (frame) {
                FrameState.OBJ_KEY_OR_END,
                FrameState.OBJ_COLON,
                FrameState.OBJ_VALUE,
                FrameState.OBJ_COMMA_OR_END,
                -> '{'
                FrameState.ARR_VAL_OR_END,
                FrameState.ARR_COMMA_OR_END,
                -> '['
            }
        }
        trimDanglingJsonTail(sb, charStack)

        for (idx in charStack.lastIndex downTo 0) {
            sb.append(if (charStack[idx] == '{') '}' else ']')
        }

        return sb.toString()
    }

    private fun trimTrailingCommaOrSpace(sb: StringBuilder) {
        while (sb.isNotEmpty() && (sb.last().isWhitespace() || sb.last() == ',')) {
            sb.setLength(sb.length - 1)
        }
    }

    private fun trimDanglingJsonTail(sb: StringBuilder, stack: List<Char>) {
        var changed = true
        while (changed && sb.isNotEmpty()) {
            changed = false
            while (sb.isNotEmpty() && sb.last().isWhitespace()) {
                sb.setLength(sb.length - 1)
                changed = true
            }
            if (sb.isEmpty()) break

            val last = sb.last()
            if (last == ',' || last == ':') {
                if (last == ':' && stack.lastOrNull() == '{') {
                    // Remove `"incompleteKey":` back to preceding `,` or `{` at this object depth
                    sb.setLength(sb.length - 1)
                    val cutIdx = findMemberSeparatorBeforeColon(sb, targetDepth = stack.size)
                    if (cutIdx >= 0) {
                        sb.setLength(cutIdx + 1)
                        if (sb.endsWith(",")) sb.setLength(sb.length - 1)
                    }
                } else {
                    sb.setLength(sb.length - 1)
                }
                changed = true
                continue
            }

            // Truncated bare keyword/number right after ':', '[', or ','
            val s = sb.toString()
            val match = Regex("""([:\[,]\s*)([A-Za-z_]+|-|\d+\.)$""").find(s)
            if (match != null) {
                val lit = match.groupValues[2]
                if (lit != "true" && lit != "false" && lit != "null") {
                    sb.setLength(match.range.first + match.groupValues[1].length)
                    changed = true
                }
            }
        }
    }

    private fun findMemberSeparatorBeforeColon(sb: CharSequence, targetDepth: Int): Int {
        var inStr = false
        var esc = false
        var lastTopLevelSep = -1
        var depth = 0
        for (i in 0 until sb.length) {
            val ch = sb[i]
            if (esc) {
                esc = false
                continue
            }
            if (ch == '\\' && inStr) {
                esc = true
                continue
            }
            if (ch == '"') {
                inStr = !inStr
                continue
            }
            if (!inStr) {
                when (ch) {
                    '{' -> {
                        depth++
                        if (depth == targetDepth) lastTopLevelSep = i
                    }
                    '[' -> depth++
                    '}', ']' -> depth--
                    ',' -> if (depth == targetDepth) lastTopLevelSep = i
                }
            }
        }
        return lastTopLevelSep
    }

    private fun stripFences(raw: String): String {
        val trimmed = raw.trim()
        val firstFence = Regex("""^```(?:json)?\s*""", RegexOption.IGNORE_CASE)
        val noHead = firstFence.replaceFirst(trimmed, "")
        return noHead.removeSuffix("```").trim()
    }

    private fun peekNonWhitespace(text: String, fromIndex: Int): Char? {
        for (i in fromIndex until text.length) {
            if (!text[i].isWhitespace()) return text[i]
        }
        return null
    }

    private fun nextNonWhitespaceIndex(text: String, fromIndex: Int): Int {
        for (i in fromIndex until text.length) {
            if (!text[i].isWhitespace()) return i
        }
        return text.length
    }

    private fun isLikelyClosingQuote(text: String, quoteIndex: Int): Boolean {
        val nextIdx = nextNonWhitespaceIndex(text, quoteIndex + 1)
        if (nextIdx >= text.length) return true
        return when (text[nextIdx]) {
            ':', '}', ']' -> true
            ',' -> {
                val afterCommaIdx = nextNonWhitespaceIndex(text, nextIdx + 1)
                if (afterCommaIdx >= text.length) return true
                val c = text[afterCommaIdx]
                if (c == '"' || c == '{' || c == '[' || c == '}' || c == ']' || c == '-' || c.isDigit()) {
                    true
                } else {
                    val rest = text.substring(afterCommaIdx)
                    rest.startsWith("true") || rest.startsWith("false") || rest.startsWith("null")
                }
            }
            else -> false
        }
    }

    fun parsePlan(
        rawContent: String,
        id: String,
        generatedAtEpochMs: Long,
        providerId: String,
        modelId: String,
        dossierHash: String,
        promptTokens: Int,
        cachedPromptTokens: Int,
        completionTokens: Int,
        estimatedCostUsd: Double,
    ): AiStudyPlan? = parsePlanWithError(
        rawContent = rawContent,
        id = id,
        generatedAtEpochMs = generatedAtEpochMs,
        providerId = providerId,
        modelId = modelId,
        dossierHash = dossierHash,
        promptTokens = promptTokens,
        cachedPromptTokens = cachedPromptTokens,
        completionTokens = completionTokens,
        estimatedCostUsd = estimatedCostUsd,
    ).first

    fun parsePlanWithError(
        rawContent: String,
        id: String,
        generatedAtEpochMs: Long,
        providerId: String,
        modelId: String,
        dossierHash: String,
        promptTokens: Int,
        cachedPromptTokens: Int,
        completionTokens: Int,
        estimatedCostUsd: Double,
    ): Pair<AiStudyPlan?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<PlanDto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            val salvaged = salvagePlanDto(rawContent)
            if (salvaged != null) {
                salvaged
            } else {
                return null to "${ex::class.simpleName}: ${ex.message}"
            }
        }
        if (dto.executiveSummary.isBlank() && dto.allocations.isEmpty() && dto.prioritizedTasks.isEmpty()) {
            return null to "План пуст (нет executiveSummary, allocations и prioritizedTasks)"
        }
        val cleanAllocs = dto.allocations.filter { it.subjectName.isNotBlank() }
        val cleanTasks = dto.prioritizedTasks.filter { it.taskTitle.isNotBlank() }

        val normalizedAllocations = if (cleanAllocs.isNotEmpty()) {
            val sumShare = cleanAllocs.sumOf { it.sharePercent.coerceAtLeast(0) }
            if (sumShare > 0) {
                cleanAllocs
            } else {
                val sumHours = cleanAllocs.sumOf { it.weeklyHours.coerceAtLeast(0f).toDouble() }
                if (sumHours > 0.0) {
                    cleanAllocs.map { alloc ->
                        alloc.copy(sharePercent = ((alloc.weeklyHours.coerceAtLeast(0f) / sumHours) * 100.0).roundToInt())
                    }
                } else {
                    val activeCount = cleanAllocs.count { !it.temperature.equals(CourseTemperature.CALM.name, ignoreCase = true) }
                    if (activeCount == 0) {
                        cleanAllocs.map { it.copy(sharePercent = 0) }
                    } else {
                        val equal = (100 / activeCount).coerceAtLeast(1)
                        cleanAllocs.map { alloc ->
                            if (alloc.temperature.equals(CourseTemperature.CALM.name, ignoreCase = true)) alloc.copy(sharePercent = 0)
                            else alloc.copy(sharePercent = equal)
                        }
                    }
                }
            }
        } else {
            emptyList()
        }

        return AiStudyPlan(
            id = id,
            generatedAtEpochMs = generatedAtEpochMs,
            providerId = providerId,
            modelId = modelId,
            dossierHash = dossierHash,
            executiveSummary = dto.executiveSummary.ifBlank { "План сформирован." },
            allocations = normalizedAllocations,
            prioritizedTasks = cleanTasks,
            weakSpots = dto.weakSpots.filter { it.isNotBlank() },
            strongSpots = dto.strongSpots.filter { it.isNotBlank() },
            tacticalAdvice = dto.tacticalAdvice.filter { it.isNotBlank() },
            promptTokens = promptTokens,
            cachedPromptTokens = cachedPromptTokens,
            completionTokens = completionTokens,
            estimatedCostUsd = estimatedCostUsd,
        ) to null
    }

    fun parseSheetMapping(
        rawContent: String,
        headerFingerprint: String,
        generatedBy: String,
    ): SheetSchemaMapping? = parseSheetMappingWithError(
        rawContent = rawContent,
        headerFingerprint = headerFingerprint,
        generatedBy = generatedBy,
    ).first

    fun parseSheetMappingWithError(
        rawContent: String,
        headerFingerprint: String,
        generatedBy: String,
    ): Pair<SheetSchemaMapping?, String?> {
        val (review, err) = parseSheetReviewWithError(rawContent, headerFingerprint, generatedBy)
        return review?.mapping to err
    }

    fun parseSheetReviewWithError(
        rawContent: String,
        headerFingerprint: String,
        generatedBy: String,
    ): Pair<ParsedSheetReview?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<SheetMappingDto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            return null to "${ex::class.simpleName}: ${ex.message}"
        }

        val mapping = dtoToSheetSchemaMapping(
            dto = dto,
            headerFingerprint = headerFingerprint,
            generatedBy = generatedBy,
            fallbackDefaultPolicy = TaskRetakePolicy.UNKNOWN,
        )
        val events = dto.upcomingEvents.orEmpty().mapNotNull(::toExtractedEvent)
        val enrichedMapping = mapping.copy(extractedEvents = events)

        return ParsedSheetReview(
            mapping = enrichedMapping,
            upcomingEvents = events,
        ) to null
    }

    fun parseCourseBlueprintWithError(
        rawContent: String,
        generatedBy: String,
        generatedAtEpochMs: Long,
        catalogsBySourceId: Map<String, SheetSourceCatalog> = emptyMap(),
        baselinesBySourceId: Map<String, SheetSchemaMapping> = emptyMap(),
    ): Pair<ParsedCourseBlueprint?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<CourseBlueprintV2Dto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            return null to "${ex::class.simpleName}: ${ex.message}"
        }

        val format = parseAssessmentFormat(dto.assessmentFormat)
        val hasGradeSheets = catalogsBySourceId.values.any { cat ->
            cat.tabs.any { it.kind == io.github.deedtm.omniterm.domain.model.CatalogTabKind.GRADE_ROSTER }
        }
        val scoringMode = parseScoringMode(dto.scoringMode, hasGradeSheets)
        val defaultTaskPolicy = parseRetakePolicy(dto.taskPolicy)
        val trackColor = scoringMode == CourseScoringMode.COLOR
        val trackOpenTasks = when (defaultTaskPolicy) {
            TaskRetakePolicy.CONTINUOUS_POOL -> false
            else -> dto.trackOpenTasks ?: (defaultTaskPolicy == TaskRetakePolicy.RETAKEABLE)
        }
        val policy = CourseUrgencyPolicy(
            defaultTaskPolicy = defaultTaskPolicy,
            trackPeerComparison = if (trackColor || scoringMode == CourseScoringMode.EXAM_ONLY) {
                false
            } else {
                dto.trackPeerComparison ?: true
            },
            trackColorHealth = trackColor,
            trackLaggingTasks = trackOpenTasks,
            ignoreMidSemesterFailGrades = dto.ignoreMidSemesterFailGrade ?: true,
        )

        // Strictly resolve every catalog ID (C* / G*) against deterministic SheetSourceCatalog
        val sheetMappings = linkedMapOf<String, SheetSchemaMapping>()
        val singleCatalog = catalogsBySourceId.values.singleOrNull()

        dto.sheetBindings.orEmpty().forEachIndexed { idx, bDto ->
            val sid = bDto.sourceId?.trim()?.takeIf { it in catalogsBySourceId }
                ?: catalogsBySourceId.keys.elementAtOrNull(idx)
                ?: return@forEachIndexed
            val catalog = catalogsBySourceId[sid] ?: return@forEachIndexed
            val baseline = baselinesBySourceId[sid] ?: SheetSchemaMapping()

            val resolvedScoreScalars = bDto.scoreColumnIds.orEmpty()
                .mapNotNull { catalog.findScalar(it.trim()) }
                .filter { !it.isFormulaError }

            val allScoreOnPrimary = resolvedScoreScalars.isNotEmpty() && resolvedScoreScalars.all { it.isPrimaryTab }
            val crossTabRefs = if (resolvedScoreScalars.isNotEmpty() && !allScoreOnPrimary) {
                resolvedScoreScalars.map { sc ->
                    TabColumnRef(
                        tabName = if (sc.isPrimaryTab) null else sc.tabName,
                        columnIndex = sc.columnIndex,
                        headerHint = sc.header,
                    )
                }
            } else {
                emptyList()
            }

            val requestedMode = bDto.scoreMode.orEmpty().trim().uppercase()
            val totalMode: TotalScoreMode
            val singleCol: Int?
            val sumCols: List<Int>
            when {
                requestedMode == "NONE" -> {
                    totalMode = TotalScoreMode.NONE
                    singleCol = null
                    sumCols = emptyList()
                }
                resolvedScoreScalars.size >= 2 || requestedMode == "SUM" -> {
                    totalMode = TotalScoreMode.SUM_OF_COLUMNS
                    singleCol = null
                    sumCols = if (allScoreOnPrimary) {
                        resolvedScoreScalars.map { it.columnIndex }.distinct()
                    } else {
                        baseline.sumScoreColumnIndices
                    }
                }
                resolvedScoreScalars.size == 1 -> {
                    totalMode = TotalScoreMode.SINGLE_COLUMN
                    singleCol = if (allScoreOnPrimary) resolvedScoreScalars.first().columnIndex else null
                    sumCols = emptyList()
                }
                scoringMode == CourseScoringMode.EXAM_ONLY || scoringMode == CourseScoringMode.COLOR -> {
                    totalMode = TotalScoreMode.NONE
                    singleCol = null
                    sumCols = emptyList()
                }
                else -> {
                    totalMode = baseline.totalScoreMode
                    singleCol = baseline.totalScoreColumnIndex
                    sumCols = baseline.sumScoreColumnIndices
                }
            }

            val resolvedGrade = bDto.gradeColumnId?.trim()?.let { catalog.findScalar(it) }?.takeIf { !it.isFormulaError }
            val allowHeuristicMeta = totalMode != TotalScoreMode.NONE &&
                scoringMode != CourseScoringMode.EXAM_ONLY &&
                scoringMode != CourseScoringMode.COLOR
            val gradeColPrimary = when {
                resolvedGrade?.isPrimaryTab == true -> resolvedGrade.columnIndex
                allowHeuristicMeta -> baseline.gradeColumnIndex
                else -> null
            }
            val crossTabGrade = resolvedGrade?.takeIf { !it.isPrimaryTab }?.let {
                TabColumnRef(tabName = it.tabName, columnIndex = it.columnIndex, headerHint = it.header)
            }

            val resolvedAdm = bDto.admissionColumnId?.trim()?.let { catalog.findScalar(it) }?.takeIf { !it.isFormulaError }
            val admColPrimary = when {
                resolvedAdm?.isPrimaryTab == true -> resolvedAdm.columnIndex
                allowHeuristicMeta -> baseline.admissionColumnIndex
                else -> null
            }
            val crossTabAdm = resolvedAdm?.takeIf { !it.isPrimaryTab }?.let {
                TabColumnRef(tabName = it.tabName, columnIndex = it.columnIndex, headerHint = it.header)
            }

            val resolvedGroups = bDto.activeTaskGroupIds.orEmpty()
                .mapNotNull { catalog.findGroup(it.trim()) }
            val mappedTasks = if (resolvedGroups.isNotEmpty()) {
                resolvedGroups.filter { it.isPrimaryTab }.flatMap { grp ->
                    grp.columns.map { col ->
                        col.copy(
                            retakePolicy = defaultTaskPolicy.takeIf { it != TaskRetakePolicy.UNKNOWN } ?: col.retakePolicy,
                        )
                    }
                }.distinctBy { it.columnIndex }
            } else {
                baseline.taskColumns.map { col ->
                    col.copy(
                        retakePolicy = defaultTaskPolicy.takeIf { it != TaskRetakePolicy.UNKNOWN } ?: col.retakePolicy,
                    )
                }
            }

            val pinnedScore = if (totalMode == TotalScoreMode.SINGLE_COLUMN && singleCol != null) {
                baseline.studentRowIndex?.let { rIdx ->
                    SheetCellRef(
                        tabName = null,
                        rowIndex = rIdx,
                        colIndex = singleCol,
                        a1Ref = SheetCoordUtils.formatA1(rIdx, singleCol),
                        label = resolvedScoreScalars.firstOrNull()?.header.orEmpty(),
                        role = PinnedCellRole.TOTAL_SCORE,
                        isStudentRowRelative = true,
                    )
                }
            } else {
                null
            }
            val pinnedGrade = if (gradeColPrimary != null) {
                baseline.studentRowIndex?.let { rIdx ->
                    SheetCellRef(
                        tabName = null,
                        rowIndex = rIdx,
                        colIndex = gradeColPrimary,
                        a1Ref = SheetCoordUtils.formatA1(rIdx, gradeColPrimary),
                        label = resolvedGrade?.header.orEmpty(),
                        role = PinnedCellRole.GRADE,
                        isStudentRowRelative = true,
                    )
                }
            } else {
                null
            }
            val pinnedAdmission = if (admColPrimary != null) {
                baseline.studentRowIndex?.let { rIdx ->
                    SheetCellRef(
                        tabName = null,
                        rowIndex = rIdx,
                        colIndex = admColPrimary,
                        a1Ref = SheetCoordUtils.formatA1(rIdx, admColPrimary),
                        label = resolvedAdm?.header.orEmpty(),
                        role = PinnedCellRole.ADMISSION,
                        isStudentRowRelative = true,
                    )
                }
            } else {
                null
            }

            sheetMappings[sid] = baseline.copy(
                totalScoreMode = totalMode,
                totalScoreColumnIndex = singleCol,
                sumScoreColumnIndices = sumCols,
                crossTabScoreRefs = crossTabRefs,
                crossTabGradeRef = crossTabGrade,
                crossTabAdmissionRef = crossTabAdm,
                maxTotalScore = bDto.maxScore ?: baseline.maxTotalScore,
                gradeColumnIndex = gradeColPrimary,
                admissionColumnIndex = admColPrimary,
                taskColumns = mappedTasks,
                useColorBasedEvaluation = trackColor,
                defaultTaskRetakePolicy = defaultTaskPolicy,
                generatedBy = generatedBy,
                pinnedScoreCell = pinnedScore,
                pinnedGradeCell = pinnedGrade,
                pinnedAdmissionCell = pinnedAdmission,
            )
        }

        // Resolve trackers strictly against catalog IDs (supports both primary and secondary tabs!)
        val trackers = dto.trackers.orEmpty().mapIndexedNotNull { idx, tr ->
            val title = tr.title?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val safeId = tr.id?.trim()?.replace(Regex("[^A-Za-z0-9_-]"), "")
                ?.takeIf { it.isNotEmpty() } ?: "tr_$idx"
            val bindingId = tr.bindingId?.trim().orEmpty()
            val cat = tr.sourceId?.trim()?.let { catalogsBySourceId[it] }
                ?: catalogsBySourceId.values.firstOrNull { c ->
                    bindingId.isNotEmpty() && (c.findScalar(bindingId) != null || c.findGroup(bindingId) != null)
                }
                ?: singleCatalog

            val scalar = if (bindingId.isNotEmpty()) cat?.findScalar(bindingId) else null
            val group = if (bindingId.isNotEmpty()) cat?.findGroup(bindingId) else null
            val requestedMode = parseTrackerMode(tr.extractMode)

            val (resolvedMode, tabName, colIdx, colIndices, headerHint) = when {
                group != null -> {
                    val m = when (requestedMode) {
                        TrackerExtractionMode.SUM_COLUMNS -> TrackerExtractionMode.SUM_COLUMNS
                        else -> TrackerExtractionMode.COUNT_COMPLETED_COLUMNS
                    }
                    TrackerResolution(
                        mode = m,
                        tabName = if (group.isPrimaryTab) null else group.tabName,
                        colIndex = null,
                        colIndices = group.columns.map { it.columnIndex }.distinct(),
                        headerHint = group.title,
                    )
                }
                scalar != null -> TrackerResolution(
                    mode = TrackerExtractionMode.COLUMN_VALUE,
                    tabName = if (scalar.isPrimaryTab) null else scalar.tabName,
                    colIndex = scalar.columnIndex,
                    colIndices = emptyList(),
                    headerHint = scalar.header,
                )
                else -> TrackerResolution(
                    mode = TrackerExtractionMode.MANUAL_ONLY,
                    tabName = null,
                    colIndex = null,
                    colIndices = emptyList(),
                    headerHint = null,
                )
            }

            AutoTrackerSpec(
                id = safeId,
                title = title.take(64),
                unit = tr.unit?.trim()?.takeIf { it.isNotEmpty() } ?: "баллов",
                targetNumeric = tr.target,
                isHardBarrier = tr.isBarrier ?: false,
                maxWeeklyRate = tr.maxWeeklyRate?.takeIf { it > 0.0 },
                deadlineIsoDate = tr.deadlineIsoDate?.trim()?.takeIf { Regex("""\d{4}-\d{2}-\d{2}""").matches(it) },
                sourceId = cat?.sourceId,
                mode = resolvedMode,
                columnIndex = colIdx,
                columnHeaderHint = headerHint,
                columnIndices = colIndices,
                tabName = tabName,
            )
        }

        // Only accept strictly dated upcoming events from LLM (never undated lecture/question lists!)
        val events = dto.upcomingEvents.orEmpty()
            .mapNotNull(::toExtractedEvent)
            .filter { !it.dueIsoDate.isNullOrBlank() }

        val widgets = listOf(
            CourseWidgetConfig(
                type = CourseWidgetType.STATUS,
                visible = true,
                showPeerComparison = policy.trackPeerComparison && scoringMode == CourseScoringMode.NUMERIC,
            ),
            CourseWidgetConfig(
                type = CourseWidgetType.PACE_BARRIERS,
                visible = trackers.isNotEmpty(),
            ),
            CourseWidgetConfig(
                type = CourseWidgetType.OPEN_TASKS,
                visible = policy.trackLaggingTasks,
            ),
            CourseWidgetConfig(
                type = CourseWidgetType.UPCOMING_EVENTS,
                visible = events.isNotEmpty(),
            ),
        )

        val blueprint = CourseBlueprint(
            version = 2,
            generatedAtEpochMs = generatedAtEpochMs,
            generatedBy = generatedBy,
            assessmentFormat = format,
            scoringMode = scoringMode,
            passThresholdScore = dto.passThreshold,
            targetThresholdScore = dto.targetThreshold,
            gradingSummary = dto.shortRule?.trim().orEmpty().take(240),
            urgencyPolicy = policy,
            widgets = widgets,
            autoTrackers = trackers,
            upcomingEvents = events,
        )

        return ParsedCourseBlueprint(
            blueprint = blueprint,
            sheetMappingsBySourceId = sheetMappings,
        ) to null
    }

    private data class TrackerResolution(
        val mode: TrackerExtractionMode,
        val tabName: String?,
        val colIndex: Int?,
        val colIndices: List<Int>,
        val headerHint: String?,
    )

    private fun dtoToSheetSchemaMapping(
        dto: SheetMappingDto,
        headerFingerprint: String,
        generatedBy: String,
        fallbackDefaultPolicy: TaskRetakePolicy,
    ): SheetSchemaMapping {
        val kind = if (dto.sheetKind.orEmpty().contains("SYLLABUS", ignoreCase = true)) {
            SheetKind.SYLLABUS_TABLE
        } else {
            SheetKind.GRADE_TABLE
        }
        val mappedTasks = dto.taskColumns.orEmpty().mapNotNull { t ->
            val colIdx = t.columnIndex ?: return@mapNotNull null
            val title = t.title?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            MappedTaskColumn(
                columnIndex = colIdx.coerceAtLeast(0),
                title = title,
                category = t.category?.trim().orEmpty(),
                maxScore = t.maxScore,
                delayColumnIndex = t.delayColumnIndex?.takeIf { it >= 0 },
                retakePolicy = parseRetakePolicy(t.retakePolicy),
            )
        }
        val sumCols = dto.sumScoreColumnIndices.orEmpty().filter { it >= 0 }.distinct()
        val rawTotalCol = dto.totalScoreColumnIndex?.takeIf { it >= 0 }
        val scoreMode = when {
            dto.totalScoreMode.orEmpty().contains("SUM", ignoreCase = true) -> TotalScoreMode.SUM_OF_COLUMNS
            dto.totalScoreMode.orEmpty().equals("NONE", ignoreCase = true) -> TotalScoreMode.NONE
            rawTotalCol == null && sumCols.isNotEmpty() -> TotalScoreMode.SUM_OF_COLUMNS
            else -> TotalScoreMode.SINGLE_COLUMN
        }
        val effectiveTotalCol = if (scoreMode == TotalScoreMode.SINGLE_COLUMN) rawTotalCol else null
        val sheetDefaultPolicy = parseRetakePolicy(dto.defaultTaskRetakePolicy)
            .takeIf { it != TaskRetakePolicy.UNKNOWN } ?: fallbackDefaultPolicy

        return SheetSchemaMapping(
            sheetKind = kind,
            headerRowCount = (dto.headerRowCount ?: 1).coerceIn(1, 6),
            dataStartRow = (dto.dataStartRow ?: 1).coerceAtLeast(0),
            nameColumnIndex = (dto.nameColumnIndex ?: 0).coerceAtLeast(0),
            groupColumnIndex = dto.groupColumnIndex?.takeIf { it >= 0 },
            totalScoreColumnIndex = effectiveTotalCol,
            totalScoreMode = scoreMode,
            sumScoreColumnIndices = sumCols,
            maxTotalScore = dto.maxTotalScore,
            gradeColumnIndex = dto.gradeColumnIndex?.takeIf { it >= 0 },
            admissionColumnIndex = dto.admissionColumnIndex?.takeIf { it >= 0 },
            commentColumnIndices = dto.commentColumnIndices.orEmpty().filter { it >= 0 },
            taskColumns = mappedTasks,
            useColorBasedEvaluation = dto.useColorBasedEvaluation ?: false,
            defaultTaskRetakePolicy = sheetDefaultPolicy,
            sheetNotes = dto.sheetNotes?.trim().orEmpty().take(400),
            headerFingerprint = headerFingerprint,
            generatedBy = generatedBy,
        )
    }

    private fun toExtractedEvent(ev: UpcomingEventDto): ExtractedSheetEvent? {
        val title = ev.title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return ExtractedSheetEvent(
            title = title.take(90),
            dueIsoDate = ev.dueIsoDate?.trim()?.takeIf { Regex("""\d{4}-\d{2}-\d{2}""").matches(it) },
            kind = parseEventKind(ev.kind, title),
            notes = ev.notes?.trim().orEmpty().take(120),
        )
    }

    private fun parseAssessmentFormat(raw: String?): AssessmentFormat {
        val norm = raw.orEmpty().trim().uppercase()
        return if (norm.contains("PASS") || norm.contains("ЗАЧ")) AssessmentFormat.PASS_FAIL else AssessmentFormat.GRADED
    }

    private fun parseRetakePolicy(raw: String?): TaskRetakePolicy {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("ONE") || norm.contains("РАЗОВ") -> TaskRetakePolicy.ONE_SHOT
            norm.contains("POOL") || norm.contains("CONTINUOUS") || norm.contains("НАБОР") -> TaskRetakePolicy.CONTINUOUS_POOL
            norm.contains("RETAK") || norm.contains("ДОСД") -> TaskRetakePolicy.RETAKEABLE
            else -> TaskRetakePolicy.UNKNOWN
        }
    }

    private fun parseScoringMode(raw: String?, hasGradeSheets: Boolean): CourseScoringMode {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("COLOR") || norm.contains("ЦВЕТ") -> CourseScoringMode.COLOR
            norm.contains("EXAM") || norm.contains("ЭКЗАМ") -> CourseScoringMode.EXAM_ONLY
            norm.contains("NUM") || norm.contains("БАЛЛ") -> if (hasGradeSheets) CourseScoringMode.NUMERIC else CourseScoringMode.EXAM_ONLY
            else -> if (hasGradeSheets) CourseScoringMode.NUMERIC else CourseScoringMode.EXAM_ONLY
        }
    }

    private fun parseTrackerMode(raw: String?): TrackerExtractionMode {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("COUNT") -> TrackerExtractionMode.COUNT_COMPLETED_COLUMNS
            norm.contains("SUM") -> TrackerExtractionMode.SUM_COLUMNS
            norm.contains("MANUAL") -> TrackerExtractionMode.MANUAL_ONLY
            else -> TrackerExtractionMode.COLUMN_VALUE
        }
    }

    private fun parseEventKind(rawKind: String?, title: String): TaskKind {
        val k = rawKind.orEmpty().trim().uppercase()
        when (k) {
            "HOMEWORK", "HW" -> return TaskKind.HOMEWORK
            "LAB" -> return TaskKind.LAB
            "TEST", "QUIZ" -> return TaskKind.TEST
            "EXAM", "EXAM_QUESTION" -> return TaskKind.EXAM_QUESTION
            "READING" -> return TaskKind.READING
            "OTHER" -> return TaskKind.OTHER
        }
        val low = title.lowercase()
        return when {
            low.contains("лаб") || low.contains("lab") -> TaskKind.LAB
            low.contains("контрольн") || low.contains("к/р") || low.contains("рк") ||
                low.contains("рубеж") || low.contains("тест") || low.contains("quiz") || low.contains("test") -> TaskKind.TEST
            low.contains("экз") || low.contains("зачет") || low.contains("зачёт") ||
                low.contains("коллокв") || low.contains("exam") -> TaskKind.EXAM_QUESTION
            low.contains("дз") || low.contains("домаш") || low.contains("hw") -> TaskKind.HOMEWORK
            else -> TaskKind.OTHER
        }
    }

    fun parseCellPinnedMappingWithError(
        rawContent: String,
        baseline: SheetSchemaMapping,
        primaryRows: List<List<String>>,
        secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
        userFullName: String = "",
        primaryTabName: String? = null,
    ): Pair<SheetSchemaMapping?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<CellPinnedMappingDto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            return null to "${ex::class.simpleName}: ${ex.message}"
        }

        val studentIdRegex = Regex("""^\d{5,8}$""")

        fun resolveTabRows(tabName: String?): Pair<String?, List<List<String>>> {
            val clean = tabName?.trim()?.takeIf { it.isNotEmpty() }
            if (clean == null || (primaryTabName != null && clean.equals(primaryTabName, ignoreCase = true))) {
                return null to primaryRows
            }
            val matched = secondaryTabs.entries.firstOrNull { (tName, _) ->
                tName.equals(clean, ignoreCase = true) || tName.contains(clean, ignoreCase = true)
            }
            return if (matched != null) {
                matched.key to matched.value.first
            } else {
                null to emptyList()
            }
        }

        val kind = if (dto.sheetKind.orEmpty().contains("SYLLABUS", ignoreCase = true)) {
            SheetKind.SYLLABUS_TABLE
        } else {
            SheetKind.GRADE_TABLE
        }

        if (kind == SheetKind.SYLLABUS_TABLE) {
            val syllabusMapping = baseline.copy(
                sheetKind = SheetKind.SYLLABUS_TABLE,
                totalScoreMode = TotalScoreMode.NONE,
                totalScoreColumnIndex = null,
                sumScoreColumnIndices = emptyList(),
                crossTabScoreRefs = emptyList(),
                gradeColumnIndex = null,
                crossTabGradeRef = null,
                admissionColumnIndex = null,
                crossTabAdmissionRef = null,
                maxTotalScore = null,
                useColorBasedEvaluation = false,
                taskColumns = emptyList(),
                sheetNotes = dto.sheetNotes?.trim().orEmpty().take(400).ifBlank { baseline.sheetNotes },
                pinnedScoreCell = null,
                pinnedSumScoreCells = emptyList(),
                pinnedMaxScoreCell = null,
                pinnedGradeCell = null,
                pinnedAdmissionCell = null,
                pinnedExtraCells = emptyList(),
                generatedBy = "AI_CELL_PINNED",
            )
            return syllabusMapping to null
        }

        val nonNumericPlaceholders = setOf("-", "–", "—", "?", "н/я", "н.я.", "abs", "нет", "n/a", "х")
        fun isNumericScoreColumnOrCell(tabRows: List<List<String>>, rowIdx: Int, colIdx: Int, dataStartRow: Int): Boolean {
            val cellValue = tabRows.getOrNull(rowIdx)?.getOrNull(colIdx)?.trim().orEmpty()
            if (cellValue.isNotEmpty() && HeuristicSheetSchemaDetector.parseLocaleDouble(cellValue) != null) {
                return true
            }
            val start = dataStartRow.coerceIn(0, tabRows.size)
            val peerVals = (start until tabRows.size).mapNotNull { r ->
                tabRows[r].getOrNull(colIdx)?.trim()?.takeIf {
                    it.isNotEmpty() &&
                        !HeuristicSheetSchemaDetector.isFormulaError(it) &&
                        !studentIdRegex.matches(it)
                }
            }
            val numericCount = peerVals.count { HeuristicSheetSchemaDetector.parseLocaleDouble(it) != null }
            val hasPeerNumeric = numericCount > 0 && numericCount * 2 >= peerVals.size.coerceAtLeast(1)
            return when {
                cellValue.isEmpty() -> hasPeerNumeric
                cellValue.lowercase() in nonNumericPlaceholders -> hasPeerNumeric
                else -> false
            }
        }

        fun resolvePinned(cellDto: PinnedCellDto?, role: PinnedCellRole, rejectIdsAndErrors: Boolean): SheetCellRef? {
            val rawA1 = cellDto?.a1?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val (rowIdx, colIdx) = SheetCoordUtils.parseA1(rawA1) ?: return null
            val (resolvedTab, tabRows) = resolveTabRows(cellDto.tab)
            if (tabRows.isEmpty() || rowIdx !in tabRows.indices) return null
            val cellValue = tabRows[rowIdx].getOrNull(colIdx)?.trim().orEmpty()
            if (rejectIdsAndErrors && (HeuristicSheetSchemaDetector.isFormulaError(cellValue) || studentIdRegex.matches(cellValue))) {
                return null
            }
            val tabDataStart = if (resolvedTab == null) {
                baseline.dataStartRow
            } else {
                HeuristicSheetSchemaDetector.detect(tabRows, userFullName, "").dataStartRow
            }
            if (role == PinnedCellRole.TOTAL_SCORE && !isNumericScoreColumnOrCell(tabRows, rowIdx, colIdx, tabDataStart)) {
                return null
            }
            val normalizedA1 = SheetCoordUtils.formatA1(rowIdx, colIdx)
            val isFixed = cellDto.isFixed ?: (role == PinnedCellRole.MAX_SCORE)
            return SheetCellRef(
                tabName = resolvedTab,
                rowIndex = rowIdx,
                colIndex = colIdx,
                a1Ref = normalizedA1,
                label = cellDto.label?.trim().orEmpty().take(48),
                role = role,
                isStudentRowRelative = !isFixed,
            )
        }

        val detectedStudentRow = dto.studentRowExcel?.let { it - 1 }
            ?.takeIf { it in primaryRows.indices }
            ?: run {
                if (userFullName.isBlank()) null
                else {
                    val colsToTry = (listOf(baseline.nameColumnIndex) + (0..3)).distinct().filter { it >= 0 }
                    primaryRows.indices.maxByOrNull { rIdx ->
                        colsToTry.maxOfOrNull { c ->
                            FuzzyNameMatcher.matchScore(userFullName, primaryRows[rIdx].getOrNull(c).orEmpty())
                        } ?: 0.0
                    }?.takeIf { rIdx ->
                        colsToTry.any { c ->
                            FuzzyNameMatcher.matchScore(userFullName, primaryRows[rIdx].getOrNull(c).orEmpty()) >= 0.82
                        }
                    }
                }
            }

        val pinnedScore = resolvePinned(dto.scoreCell, PinnedCellRole.TOTAL_SCORE, rejectIdsAndErrors = true)
        val pinnedSums = dto.sumScoreCells.orEmpty()
            .mapNotNull { resolvePinned(it, PinnedCellRole.TOTAL_SCORE, rejectIdsAndErrors = true) }
            .distinctBy { "${it.tabName.orEmpty()}|${it.rowIndex}|${it.colIndex}" }
        val pinnedMax = resolvePinned(dto.maxScoreCell, PinnedCellRole.MAX_SCORE, rejectIdsAndErrors = true)
        val pinnedGrade = resolvePinned(dto.gradeCell, PinnedCellRole.GRADE, rejectIdsAndErrors = true)
        val pinnedAdmission = resolvePinned(dto.admissionCell, PinnedCellRole.ADMISSION, rejectIdsAndErrors = true)
        val pinnedExtras = dto.extraCells.orEmpty()
            .mapNotNull { resolvePinned(it, PinnedCellRole.EXTRA_METRIC, rejectIdsAndErrors = true) }
            .take(6)

        val hasAnyNonScoreSignal = dto.useColorBasedEvaluation == true || pinnedExtras.isNotEmpty()
        if (pinnedScore == null && pinnedSums.isEmpty() && pinnedGrade == null && pinnedAdmission == null && !hasAnyNonScoreSignal) {
            return null to "ИИ не вернул ни одной валидной координаты ячейки"
        }

        val totalMode: TotalScoreMode
        val singleTotalCol: Int?
        val sumCols: List<Int>
        val crossTabScores: List<TabColumnRef>
        when {
            pinnedScore != null -> {
                totalMode = TotalScoreMode.SINGLE_COLUMN
                if (pinnedScore.tabName == null) {
                    singleTotalCol = pinnedScore.colIndex
                    sumCols = emptyList()
                    crossTabScores = emptyList()
                } else {
                    singleTotalCol = null
                    sumCols = emptyList()
                    crossTabScores = listOf(TabColumnRef(pinnedScore.tabName, pinnedScore.colIndex, pinnedScore.label))
                }
            }
            pinnedSums.isNotEmpty() -> {
                totalMode = TotalScoreMode.SUM_OF_COLUMNS
                singleTotalCol = null
                if (pinnedSums.all { it.tabName == null }) {
                    sumCols = pinnedSums.map { it.colIndex }.distinct()
                    crossTabScores = emptyList()
                } else {
                    sumCols = emptyList()
                    crossTabScores = pinnedSums.map { TabColumnRef(it.tabName, it.colIndex, it.label) }
                }
            }
            else -> {
                totalMode = TotalScoreMode.NONE
                singleTotalCol = null
                sumCols = emptyList()
                crossTabScores = emptyList()
            }
        }

        val resolvedMaxFromCell = pinnedMax?.let { ref ->
            val (_, tabRows) = resolveTabRows(ref.tabName)
            tabRows.getOrNull(ref.rowIndex)?.getOrNull(ref.colIndex)?.let { HeuristicSheetSchemaDetector.parseLocaleDouble(it) }
                ?.takeIf { it > 0.0 }
        }
        val resolvedMaxTotalScore = if (totalMode == TotalScoreMode.NONE) {
            null
        } else {
            dto.maxTotalScore?.takeIf { it > 0.0 } ?: resolvedMaxFromCell ?: baseline.maxTotalScore
        }

        val mapping = baseline.copy(
            sheetKind = kind,
            totalScoreMode = totalMode,
            totalScoreColumnIndex = singleTotalCol,
            sumScoreColumnIndices = sumCols,
            crossTabScoreRefs = crossTabScores,
            gradeColumnIndex = pinnedGrade?.takeIf { it.tabName == null }?.colIndex,
            crossTabGradeRef = pinnedGrade?.takeIf { it.tabName != null }?.let {
                TabColumnRef(it.tabName, it.colIndex, it.label)
            },
            admissionColumnIndex = pinnedAdmission?.takeIf { it.tabName == null }?.colIndex,
            crossTabAdmissionRef = pinnedAdmission?.takeIf { it.tabName != null }?.let {
                TabColumnRef(it.tabName, it.colIndex, it.label)
            },
            maxTotalScore = resolvedMaxTotalScore,
            useColorBasedEvaluation = dto.useColorBasedEvaluation ?: baseline.useColorBasedEvaluation,
            sheetNotes = dto.sheetNotes?.trim().orEmpty().take(400).ifBlank { baseline.sheetNotes },
            studentRowIndex = detectedStudentRow ?: pinnedScore?.rowIndex ?: pinnedGrade?.rowIndex ?: pinnedAdmission?.rowIndex,
            pinnedScoreCell = pinnedScore,
            pinnedSumScoreCells = pinnedSums,
            pinnedMaxScoreCell = if (totalMode == TotalScoreMode.NONE) null else pinnedMax,
            pinnedGradeCell = pinnedGrade,
            pinnedAdmissionCell = pinnedAdmission,
            pinnedExtraCells = pinnedExtras,
            generatedBy = "AI_CELL_PINNED",
        )
        return mapping to null
    }

    fun parseAiSheetEvaluationWithError(rawContent: String): Pair<ParsedAiSheetEvaluation?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<AiSheetEvalDto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            return null to "${ex::class.simpleName}: ${ex.message}"
        }
        val pct = dto.studentPercentile?.let { raw ->
            val normalized = if (raw > 1.0 && raw <= 100.0) raw / 100.0 else raw
            normalized.toFloat().coerceIn(0f, 1f)
        }
        val tasks = dto.laggingTasks.orEmpty().mapNotNull { t ->
            val title = t.title?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val rateRaw = t.groupCompletionRate ?: 0.5
            val rate = (if (rateRaw > 1.0 && rateRaw <= 100.0) rateRaw / 100.0 else rateRaw).toFloat().coerceIn(0f, 1f)
            ParsedAiSheetLaggingTask(
                title = title.take(70),
                studentValue = t.studentValue?.trim().orEmpty().take(24),
                groupCompletionRate = rate,
            )
        }.take(6)
        return ParsedAiSheetEvaluation(
            studentScore = dto.studentScore,
            maxScore = dto.maxScore?.takeIf { it > 0.0 },
            groupMedian = dto.groupMedian,
            groupMax = dto.groupMax?.takeIf { it >= 0.0 },
            studentPercentile = pct,
            peerScores = dto.peerScores.orEmpty().filter { it.isFinite() },
            gradeLabel = dto.gradeLabel?.trim().orEmpty().take(32),
            admissionStatus = dto.admissionStatus?.trim().orEmpty().take(48),
            laggingTasks = tasks,
            summaryNote = dto.summaryNote?.trim().orEmpty().take(260),
        ) to null
    }

    private fun salvagePlanDto(rawContent: String): PlanDto? {
        val summaryMatch = Regex(""""executiveSummary"\s*:\s*"([^"]{8,400})"""").find(rawContent)
        val exec = summaryMatch?.groupValues?.get(1)?.trim().orEmpty()
        val repaired = repairJson(rawContent)
        val depthOneCommas = mutableListOf<Int>()
        var inStr = false
        var esc = false
        var depth = 0
        for (i in repaired.indices) {
            val ch = repaired[i]
            if (esc) { esc = false; continue }
            if (ch == '\\' && inStr) { esc = true; continue }
            if (ch == '"') { inStr = !inStr; continue }
            if (!inStr) {
                when (ch) {
                    '{', '[' -> depth++
                    '}', ']' -> depth--
                    ',' -> if (depth == 1) depthOneCommas.add(i)
                }
            }
        }
        for (commaIdx in depthOneCommas.asReversed().take(8)) {
            val candidate = repairJson(repaired.substring(0, commaIdx))
            val parsed = runCatching { dataJson.decodeFromString<PlanDto>(candidate) }.getOrNull()
            if (parsed != null && (parsed.executiveSummary.isNotBlank() || parsed.allocations.isNotEmpty())) {
                return parsed
            }
        }
        return if (exec.isNotBlank()) PlanDto(executiveSummary = exec) else null
    }

    fun parseMaterialNorm(rawContent: String): MaterialNormDto? = parseMaterialNormWithError(rawContent).first

    fun parseMaterialNormWithError(rawContent: String): Pair<MaterialNormDto?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<MaterialNormDto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            return null to "${ex::class.simpleName}: ${ex.message}"
        }
        return dto to null
    }

    fun parseInboxProposalsWithError(
        rawContent: String,
        subjects: List<Subject>,
        metricsBySubjectId: Map<String, List<SubjectMetric>>,
        oneOffSheets: List<OneOffSheetExtract> = emptyList(),
    ): Pair<InboxParseResult?, String?> {
        val jsonStr = repairJson(rawContent)
        val decoded = runCatching { dataJson.decodeFromString<InboxParseDto>(jsonStr) }
        val dto = decoded.getOrElse { ex ->
            return null to "${ex::class.simpleName}: ${ex.message}"
        }
        val subjectsById = subjects.associateBy { it.id }
        val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")
        val batchCreatedNames = dto.actions.orEmpty()
            .filter { parseInboxActionType(it.type) == InboxActionType.CREATE_SUBJECT }
            .mapNotNull { (it.subjectName ?: it.title)?.trim()?.takeIf(String::isNotEmpty)?.lowercase() }
            .toSet()

        val proposals = dto.actions.orEmpty().mapIndexedNotNull { idx, a ->
            val actionType = parseInboxActionType(a.type) ?: return@mapIndexedNotNull null
            val rawNameWanted = a.subjectName?.trim()?.takeIf { it.isNotEmpty() && !it.equals("общее", ignoreCase = true) }
            val matchedSubject = a.subjectId?.trim()?.let { subjectsById[it] }
                ?: rawNameWanted?.let { wanted ->
                    subjects.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
                        ?: subjects.firstOrNull {
                            it.name.contains(wanted, ignoreCase = true) || wanted.contains(it.name, ignoreCase = true)
                        }
                }
                ?: if (actionType != InboxActionType.ADD_INFO_NOTE &&
                    actionType != InboxActionType.UPSERT_MEMORY &&
                    actionType != InboxActionType.RESOLVE_MEMORY &&
                    actionType != InboxActionType.CREATE_SUBJECT &&
                    (rawNameWanted == null || rawNameWanted.lowercase() !in batchCreatedNames)
                ) {
                    subjects.singleOrNull()
                } else {
                    null
                }

            val refersToBatchCreated = matchedSubject == null &&
                rawNameWanted != null &&
                rawNameWanted.lowercase() in batchCreatedNames

            if (matchedSubject == null &&
                !refersToBatchCreated &&
                actionType != InboxActionType.ADD_INFO_NOTE &&
                actionType != InboxActionType.UPSERT_MEMORY &&
                actionType != InboxActionType.RESOLVE_MEMORY &&
                actionType != InboxActionType.CREATE_SUBJECT
            ) {
                return@mapIndexedNotNull null
            }

            val resolvedUrl = (a.sheetUrl ?: a.url)?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
            val title = a.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: rawNameWanted?.takeIf {
                    actionType == InboxActionType.CREATE_SUBJECT ||
                        actionType == InboxActionType.UPDATE_SUBJECT_SETTINGS ||
                        actionType == InboxActionType.DELETE_SUBJECT
                }
                ?: when (actionType) {
                    InboxActionType.SET_TEMPERATURE -> "Статус: ${CourseTemperature.parseOrNull(a.temperature)?.labelRu ?: "обновлён"}"
                    InboxActionType.UPDATE_SUBJECT_SETTINGS -> "Обновить настройки: ${matchedSubject?.name ?: "предмет"}"
                    InboxActionType.MARK_COURSE_COMPLETED -> "Завершить курс: ${matchedSubject?.name ?: "предмет"}"
                    InboxActionType.DELETE_SUBJECT -> "Удалить: ${matchedSubject?.name ?: "предмет"}"
                    InboxActionType.RESOLVE_MEMORY -> "Закрыть устаревшую заметку"
                    InboxActionType.ATTACH_SOURCE,
                    InboxActionType.ATTACH_PERMANENT_SHEET,
                    -> "Источник курса"
                    else -> return@mapIndexedNotNull null
                }

            val factKind = when (a.factKind.orEmpty().trim().uppercase()) {
                "ONE_OFF_RESULT", "RESULT", "TABLE" -> SubjectFactKind.ONE_OFF_RESULT
                "STATUS_NOTE", "STATUS" -> SubjectFactKind.STATUS_NOTE
                else -> SubjectFactKind.ORAL_UPDATE
            }

            val infoCategory = parseStudyInfoCategory(a.infoCategory, title, a.detail.orEmpty())
            val dueIso = a.dueIsoDate?.trim()?.takeIf { isoDateRegex.matches(it) }
            val subjMetrics = matchedSubject?.let { metricsBySubjectId[it.id] }.orEmpty()
            val resolvedMetricId = a.metricId?.trim()?.takeIf { id -> subjMetrics.any { it.id == id } }
                ?: if (actionType == InboxActionType.ADJUST_METRIC) subjMetrics.singleOrNull()?.id else null
            val resolvedTemp = CourseTemperature.parseOrNull(a.temperature)

            if (actionType == InboxActionType.SET_TEMPERATURE && resolvedTemp == null) {
                return@mapIndexedNotNull null
            }
            if ((actionType == InboxActionType.ATTACH_PERMANENT_SHEET || actionType == InboxActionType.ATTACH_SOURCE) &&
                resolvedUrl.isNullOrBlank()
            ) {
                return@mapIndexedNotNull null
            }

            val resolvedSubjectId = matchedSubject?.id.orEmpty()
            val resolvedSubjectName = when {
                actionType == InboxActionType.CREATE_SUBJECT -> rawNameWanted ?: title
                matchedSubject != null -> matchedSubject.name
                refersToBatchCreated -> rawNameWanted
                else -> "Общее"
            }
            val parsedFormat = when (a.assessmentFormat.orEmpty().trim().uppercase()) {
                "PASS_FAIL", "PASS", "ЗАЧЕТ", "ЗАЧЁТ" -> AssessmentFormat.PASS_FAIL
                "GRADED", "EXAM", "ОЦЕНКА" -> AssessmentFormat.GRADED
                else -> null
            }
            val parsedExamIso = a.examIsoDate?.trim()?.takeIf { isoDateRegex.matches(it) }
            val parsedSubDays = a.submissionDaysOfWeek.orEmpty().filter { it in 1..7 }.distinct().sorted()
            val parsedImportance = when (a.importance.orEmpty().trim().uppercase()) {
                "CRITICAL", "HIGH", "ВАЖН", "КРИТ" -> io.github.deedtm.omniterm.domain.model.CourseImportance.CRITICAL
                "ELECTIVE", "LOW", "ПОБОЧ" -> io.github.deedtm.omniterm.domain.model.CourseImportance.ELECTIVE
                "NORMAL", "ОБЫЧ" -> io.github.deedtm.omniterm.domain.model.CourseImportance.NORMAL
                else -> null
            }
            val parsedSourceType = parseSourceType(a.sourceType, resolvedUrl)

            InboxProposal(
                id = "prop_${idx}_${resolvedSubjectId.ifBlank { "gen" }.take(6)}",
                type = actionType,
                subjectId = resolvedSubjectId,
                subjectName = resolvedSubjectName,
                title = title.take(90),
                detail = a.detail?.trim().orEmpty().take(600),
                factKind = factKind,
                dueIsoDate = dueIso,
                taskKind = parseEventKind(a.taskKind, title),
                hasLatePenalty = a.hasLatePenalty ?: false,
                metricId = resolvedMetricId,
                metricDelta = a.metricDelta,
                temperature = resolvedTemp,
                sheetUrl = resolvedUrl,
                infoCategory = infoCategory,
                sourceLabel = a.sourceLabel?.trim().orEmpty().take(80),
                assessmentFormat = parsedFormat,
                targetGrade = a.targetGrade?.trim()?.takeIf { it.isNotEmpty() },
                examIsoDate = parsedExamIso,
                submissionDaysOfWeek = parsedSubDays,
                newSubjectName = a.newSubjectName?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
                gradingSystem = a.gradingSystem?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                passThreshold = a.passThreshold?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
                checkingFormat = a.checkingFormat?.trim()?.takeIf { it.isNotEmpty() }?.take(200),
                weeklyClassHours = a.weeklyClassHours?.takeIf { it > 0f && it <= 40f },
                sourceType = parsedSourceType,
                importance = parsedImportance,
                iconKey = a.iconKey?.trim()?.takeIf { it.isNotEmpty() }?.take(32),
                topicKey = a.topicKey?.trim()?.takeIf { it.isNotEmpty() }?.take(48),
                memoryCategory = parseMemoryCategory(a.memoryCategory, factKind, infoCategory),
                replacesMemoryIds = a.replacesMemoryIds.orEmpty().map { it.trim() }.filter { it.isNotEmpty() },
                validUntilIsoDate = a.validUntilIsoDate?.trim()?.takeIf { isoDateRegex.matches(it) },
                finalResultLabel = a.finalResultLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(32),
                lifecycleStatus = parseLifecycleStatus(a.lifecycleStatus),
                selected = true,
            )
        }

        return InboxParseResult(
            summary = dto.summary?.trim().orEmpty().take(200),
            proposals = proposals,
            oneOffSheets = oneOffSheets,
        ) to null
    }

    private fun parseInboxActionType(raw: String?): InboxActionType? {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("MARK_COURSE_COMPLETED") || norm.contains("COURSE_COMPLETE") ||
                norm.contains("COMPLETE_COURSE") || norm.contains("FINISH_COURSE") ->
                InboxActionType.MARK_COURSE_COMPLETED
            norm.contains("RESOLVE_MEMORY") || norm.contains("CLOSE_MEMORY") ||
                norm.contains("ARCHIVE_MEMORY") || norm.contains("DELETE_MEMORY") ->
                InboxActionType.RESOLVE_MEMORY
            norm.contains("UPSERT_MEMORY") || norm.contains("UPDATE_MEMORY") || norm.contains("MEMORY") ->
                InboxActionType.UPSERT_MEMORY
            norm.contains("CREATE_SUBJECT") || norm.contains("ADD_SUBJECT") -> InboxActionType.CREATE_SUBJECT
            norm.contains("UPDATE_SUBJECT") || norm.contains("EDIT_SUBJECT") || norm.contains("SETTINGS") || norm.contains("RENAME_SUBJECT") ->
                InboxActionType.UPDATE_SUBJECT_SETTINGS
            norm.contains("DELETE_SUBJECT") || norm.contains("REMOVE_SUBJECT") -> InboxActionType.DELETE_SUBJECT
            norm.contains("ATTACH_SOURCE") || norm.contains("ADD_SOURCE") -> InboxActionType.ATTACH_SOURCE
            norm.contains("COMPLETE") || norm.contains("CLOSE") || norm.contains("DONE") -> InboxActionType.COMPLETE_DEADLINE
            norm.contains("INFO") -> InboxActionType.ADD_INFO_NOTE
            norm.contains("DEADLINE") || norm.contains("EVENT") -> InboxActionType.ADD_DEADLINE
            norm.contains("METRIC") || norm.contains("ADJUST") -> InboxActionType.ADJUST_METRIC
            norm.contains("TEMP") -> InboxActionType.SET_TEMPERATURE
            norm.contains("ATTACH") || norm.contains("SHEET") -> InboxActionType.ATTACH_PERMANENT_SHEET
            norm.contains("FACT") || norm.contains("NOTE") || norm.contains("RESULT") -> InboxActionType.ADD_FACT
            else -> null
        }
    }

    private fun parseMemoryCategory(
        raw: String?,
        factKind: SubjectFactKind,
        infoCategory: io.github.deedtm.omniterm.domain.model.StudyInfoCategory,
    ): MemoryCategory? {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("RESULT") || norm.contains("OVERRIDE") -> MemoryCategory.RESULT_OVERRIDE
            norm.contains("RULE") -> MemoryCategory.COURSE_RULE
            norm.contains("REF") || norm.contains("LINK") || norm.contains("MAT") -> MemoryCategory.REFERENCE
            norm.contains("STATUS") || norm.contains("LIVE") -> MemoryCategory.LIVE_STATUS
            factKind == SubjectFactKind.ONE_OFF_RESULT -> MemoryCategory.RESULT_OVERRIDE
            infoCategory == io.github.deedtm.omniterm.domain.model.StudyInfoCategory.LINK ||
                infoCategory == io.github.deedtm.omniterm.domain.model.StudyInfoCategory.MATERIAL ->
                MemoryCategory.REFERENCE
            else -> MemoryCategory.LIVE_STATUS
        }
    }

    private fun parseLifecycleStatus(raw: String?): CourseLifecycleStatus? {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("COMPLET") || norm.contains("DONE") || norm.contains("СДАН") -> CourseLifecycleStatus.COMPLETED
            norm.contains("RELAX") || norm.contains("CHILL") || norm.contains("СПОК") -> CourseLifecycleStatus.RELAXED
            norm.contains("ACTIVE") || norm.contains("ИД") -> CourseLifecycleStatus.ACTIVE
            else -> null
        }
    }

    private fun parseSourceType(raw: String?, url: String?): io.github.deedtm.omniterm.domain.model.SourceType? {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("SYLLABUS") -> io.github.deedtm.omniterm.domain.model.SourceType.GOOGLE_SHEET_SYLLABUS
            norm.contains("SHEET") || norm.contains("GRADE") -> io.github.deedtm.omniterm.domain.model.SourceType.GOOGLE_SHEET_GRADES
            norm.contains("GIT") -> io.github.deedtm.omniterm.domain.model.SourceType.GIT_REPO
            norm.contains("WEB") || norm.contains("SITE") || norm.contains("HTML") -> io.github.deedtm.omniterm.domain.model.SourceType.WEB_PAGE
            url != null -> {
                val low = url.lowercase()
                when {
                    low.contains("docs.google.com/spreadsheets") -> io.github.deedtm.omniterm.domain.model.SourceType.GOOGLE_SHEET_GRADES
                    low.contains("github.com") || low.contains("gitlab") || low.contains("/git/") -> io.github.deedtm.omniterm.domain.model.SourceType.GIT_REPO
                    else -> io.github.deedtm.omniterm.domain.model.SourceType.WEB_PAGE
                }
            }
            else -> null
        }
    }

    private fun parseStudyInfoCategory(
        raw: String?,
        title: String,
        detail: String,
    ): io.github.deedtm.omniterm.domain.model.StudyInfoCategory {
        val norm = raw.orEmpty().trim().uppercase()
        return when {
            norm.contains("LINK") || norm.contains("URL") -> io.github.deedtm.omniterm.domain.model.StudyInfoCategory.LINK
            norm.contains("ORG") || norm.contains("ROOM") || norm.contains("OFFICE") -> io.github.deedtm.omniterm.domain.model.StudyInfoCategory.ORG_INFO
            norm.contains("MATERIAL") || norm.contains("SLIDE") || norm.contains("BOOK") -> io.github.deedtm.omniterm.domain.model.StudyInfoCategory.MATERIAL
            norm.contains("ANNOUNCE") -> io.github.deedtm.omniterm.domain.model.StudyInfoCategory.ANNOUNCEMENT
            norm.contains("OTHER") -> io.github.deedtm.omniterm.domain.model.StudyInfoCategory.OTHER
            detail.contains("http://", ignoreCase = true) || detail.contains("https://", ignoreCase = true) ->
                io.github.deedtm.omniterm.domain.model.StudyInfoCategory.LINK
            title.lowercase().let { it.contains("аудитор") || it.contains("консультац") || it.contains("перенос") } ->
                io.github.deedtm.omniterm.domain.model.StudyInfoCategory.ORG_INFO
            else -> io.github.deedtm.omniterm.domain.model.StudyInfoCategory.ANNOUNCEMENT
        }
    }
}
