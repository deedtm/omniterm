package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.ExamDateParser
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.ExtractedSheetEvent
import io.github.deedtm.omniterm.domain.model.TaskKind
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlin.math.roundToInt

/**
 * Extracts upcoming dated works/events (labs, tests, colloquiums, homeworks with deadlines)
 * directly from syllabus/schedule tabs or dated column headers of grade tables.
 */
object SheetEventsExtractor {

    private val workKeywords = listOf(
        "лаб", "контрольн", "к/р", "кр-", "кр ", "рк", "рубеж", "тест", "дз", "домаш",
        "коллокв", "защит", "экз", "зачет", "зачёт", "дедлайн", "deadline", "due",
        "сдач", "работ", "проект", "quiz", "test", "lab", "exam", "hw", "assignment",
    )

    private val metaDateNoiseKeywords = listOf(
        "обновл", "изменен", "измен", "updated", "change", "timestamp", "версия", "version",
        "сегодня", "today", "текущая дата",
    )

    private val pureYearRegex = Regex("""^\d{4}$""")
    private val studentIdRegex = Regex("""^\d{5,8}$""")
    private val plainShortNumRegex = Regex("""^[+-]?\d{1,4}([.,]\d{1,2})?$""")
    private val personRowHintRegex = Regex("""^[А-ЯЁA-Z][а-яёa-z-]+\s+[А-ЯЁA-Z][а-яёa-z-]+(\s+[А-ЯЁA-Z][а-яёa-z-]+)?$""")

    private val excelEpoch: LocalDate = LocalDate(1899, 12, 30)

    fun extract(
        rows: List<List<String>>,
        sourceTitle: String,
        tabName: String? = null,
        today: LocalDate = DateTimeUtils.currentLocalDate(),
        maxEvents: Int = 15,
        headerRowCount: Int? = null,
    ): List<ExtractedSheetEvent> {
        if (rows.isEmpty()) return emptyList()

        val minDate = today.minus(DatePeriod(days = 3))
        val maxDate = today.plus(DatePeriod(days = 180))
        val found = linkedMapOf<String, ExtractedSheetEvent>()

        // 1) Scan strictly header rows (NEVER student data rows containing decimal scores like 1.0 / 1.5)
        val headerLimit = if (headerRowCount != null) {
            headerRowCount.coerceIn(1, 5)
        } else {
            val firstStudentRow = rows.indices.take(6).firstOrNull { rIdx ->
                (0..3).any { col -> personRowHintRegex.matches(rows[rIdx].getOrNull(col)?.trim().orEmpty()) }
            }
            (firstStudentRow ?: rows.size.coerceAtMost(4)).coerceIn(0, 4)
        }
        val headerScanRows = rows.take(headerLimit)
        val maxHeaderCols = headerScanRows.maxOfOrNull { it.size } ?: 0
        for (col in 0 until maxHeaderCols) {
            val colStrings = headerScanRows.mapNotNull { r ->
                r.getOrNull(col)?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }
            }
            if (colStrings.isEmpty()) continue
            val descriptiveStrings = colStrings.filterNot { plainShortNumRegex.matches(it) }
            val joined = descriptiveStrings.joinToString(" · ")
            val lowJoined = joined.lowercase()
            if (metaDateNoiseKeywords.any { lowJoined.contains(it) }) continue
            if (workKeywords.none { lowJoined.contains(it) }) continue

            val parsedDates = colStrings.mapNotNull { parseFlexibleDate(it, today, allowExcelSerial = false) }
            val bestDate = parsedDates.filter { it in minDate..maxDate }.maxOrNull() ?: continue
            val cleanTitle = cleanEventTitle(joined, bestDate)
            if (cleanTitle.length >= 2) {
                val tabNote = tabName
                    ?.takeIf { it.isNotBlank() && !it.equals(sourceTitle, ignoreCase = true) }
                    ?.let { "Лист: $it" }
                    .orEmpty()
                addEvent(found, cleanTitle, bestDate, tabNote)
            }
        }

        // 2) Scan schedule/syllabus rows across all columns
        val headerInfo = detectRowSchema(rows, today)
        val tabLow = (tabName ?: sourceTitle).lowercase()
        val tabLooksSchedule = tabLow.contains("распис") || tabLow.contains("силлабус") ||
            tabLow.contains("план") || tabLow.contains("календ") || tabLow.contains("работ") ||
            tabLow.contains("дедлайн") || tabLow.contains("schedule") || tabLow.contains("syllabus") ||
            headerInfo.hasScheduleHeaders

        for (rIdx in headerInfo.startRow until rows.size) {
            val row = rows[rIdx]
            if (row.all { it.isBlank() }) continue

            // Skip individual student gradebook rows (check cols 0..3 since col 0 is often row number 1, 2, 3...)
            val isStudentRow = (0..3).any { c ->
                personRowHintRegex.matches(row.getOrNull(c)?.trim().orEmpty())
            }
            if (!tabLooksSchedule && isStudentRow) continue

            val rowDates = mutableListOf<Pair<Int, LocalDate>>()
            row.forEachIndexed { colIdx, raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@forEachIndexed
                val allowExcelSerial = tabLooksSchedule ||
                    colIdx in headerInfo.dateColumns ||
                    colIdx == headerInfo.fromColumn ||
                    colIdx == headerInfo.toColumn
                val parsed = parseFlexibleDate(trimmed, today, allowExcelSerial = allowExcelSerial)
                if (parsed != null && parsed in minDate..maxDate) {
                    rowDates.add(colIdx to parsed)
                }
            }
            if (rowDates.isEmpty()) continue

            val rowTextLower = row.joinToString(" ") { it.lowercase() }
            if (metaDateNoiseKeywords.any { rowTextLower.contains(it) }) continue

            val fromDate = headerInfo.fromColumn?.let { col ->
                rowDates.firstOrNull { it.first == col }?.second
            }
            val toDate = headerInfo.toColumn?.let { col ->
                rowDates.firstOrNull { it.first == col }?.second
            }
            val dueDate = toDate ?: rowDates.maxOf { it.second }

            val dateColSet = rowDates.map { it.first }.toSet()
            val explicitTitle = headerInfo.titleColumns
                .mapNotNull { col -> row.getOrNull(col)?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() } }
                .joinToString(" · ")
                .trim()

            val fallbackParts = if (explicitTitle.isEmpty()) {
                row.mapIndexedNotNull { colIdx, raw ->
                    if (colIdx in dateColSet) return@mapIndexedNotNull null
                    val clean = raw.replace('\n', ' ').trim()
                    if (!isDescriptiveText(clean)) return@mapIndexedNotNull null
                    clean
                }.take(2)
            } else {
                emptyList()
            }

            val rawTitle = explicitTitle.ifEmpty { fallbackParts.joinToString(" · ") }
            val hasWorkSignal = tabLooksSchedule || workKeywords.any { rowTextLower.contains(it) }
            if (!hasWorkSignal || rawTitle.isBlank()) continue

            val finalTitle = cleanEventTitle(rawTitle, dueDate)
            if (finalTitle.length < 2) continue

            val notes = buildString {
                if (!tabName.isNullOrBlank() && !tabName.equals(sourceTitle, ignoreCase = true)) {
                    append("Лист: ")
                    append(tabName)
                }
                if (fromDate != null && fromDate != dueDate) {
                    if (isNotEmpty()) append(" · ")
                    append("от ")
                    append("${fromDate.day.toString().padStart(2, '0')}.${fromDate.month.number.toString().padStart(2, '0')}")
                }
            }
            addEvent(found, finalTitle, dueDate, notes)
            if (found.size >= maxEvents) break
        }

        return found.values
            .sortedBy { it.dueIsoDate ?: "9999-12-31" }
            .take(maxEvents)
    }

    private fun addEvent(
        target: MutableMap<String, ExtractedSheetEvent>,
        title: String,
        date: LocalDate,
        formattedNotes: String,
    ) {
        val key = "${title.lowercase().replace(Regex("\\s+"), " ")}|$date"
        if (target.containsKey(key)) return
        target[key] = ExtractedSheetEvent(
            title = title.take(90),
            dueIsoDate = date.toString(),
            kind = classifyKind(title),
            notes = formattedNotes.take(120),
        )
    }

    private data class ScheduleRowSchema(
        val startRow: Int,
        val hasScheduleHeaders: Boolean,
        val fromColumn: Int?,
        val toColumn: Int?,
        val dateColumns: Set<Int>,
        val titleColumns: List<Int>,
    )

    private fun detectRowSchema(rows: List<List<String>>, today: LocalDate): ScheduleRowSchema {
        var fromCol: Int? = null
        var toCol: Int? = null
        val dateCols = linkedSetOf<Int>()
        val titleCols = linkedSetOf<Int>()
        var headerRowsUsed = 0

        val explicitTitleHeaders = setOf(
            "работа", "работы", "тема", "название", "задание", "задания",
            "событие", "мероприятие", "вид работы", "тип работы", "тип",
            "формат", "вид", "контроль", "контрольн.", "описание",
            "task", "title", "topic", "work", "type", "event",
        )

        for (rIdx in 0 until rows.size.coerceAtMost(4)) {
            val row = rows[rIdx]
            // Never mistake a data row (which contains dates) for a column header row
            val rowHasDate = row.any { cell ->
                cell.isNotBlank() && parseFlexibleDate(cell, today, allowExcelSerial = false) != null
            }
            if (rowHasDate) break

            var rowMatchedHeader = false
            row.forEachIndexed { cIdx, cell ->
                val low = cell.replace('\n', ' ').trim().lowercase()
                if (low.isEmpty() || low.length > 32) return@forEachIndexed
                when {
                    low == "от" || low == "from" || low.startsWith("начал") || low.startsWith("выдач") -> {
                        fromCol = fromCol ?: cIdx
                        dateCols.add(cIdx)
                        rowMatchedHeader = true
                    }
                    low == "до" || low == "to" || low == "due" || low.startsWith("дедлайн") ||
                        low.startsWith("сдач") || low.startsWith("deadline") || low.startsWith("оконч") -> {
                        toCol = toCol ?: cIdx
                        dateCols.add(cIdx)
                        rowMatchedHeader = true
                    }
                    low == "дата" || low == "date" || low == "срок" || low == "даты" -> {
                        dateCols.add(cIdx)
                        rowMatchedHeader = true
                    }
                    low in explicitTitleHeaders || low.startsWith("назван") -> {
                        titleCols.add(cIdx)
                        rowMatchedHeader = true
                    }
                }
            }
            if (rowMatchedHeader) {
                headerRowsUsed = rIdx + 1
            }
        }

        val hasHeaders = fromCol != null || toCol != null || (dateCols.isNotEmpty() && titleCols.isNotEmpty())
        return ScheduleRowSchema(
            startRow = if (hasHeaders) headerRowsUsed else 0,
            hasScheduleHeaders = hasHeaders,
            fromColumn = fromCol,
            toColumn = toCol,
            dateColumns = dateCols,
            titleColumns = titleCols.toList(),
        )
    }

    private fun parseFlexibleDate(raw: String, today: LocalDate, allowExcelSerial: Boolean): LocalDate? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || pureYearRegex.matches(trimmed)) return null
        ExamDateParser.parseSingleDate(trimmed, today)?.let { return it }

        if (allowExcelSerial) {
            val num = trimmed.replace(',', '.').toDoubleOrNull()
            if (num != null && num in 44000.0..49000.0) {
                val wholeDays = num.roundToInt().toLong()
                if (kotlin.math.abs(num - wholeDays) < 0.01) {
                    return excelEpoch.plus(DatePeriod(days = wholeDays.toInt()))
                }
            }
        }
        return null
    }

    private fun isDescriptiveText(clean: String): Boolean {
        if (clean.length < 2) return false
        if (studentIdRegex.matches(clean) || plainShortNumRegex.matches(clean)) return false
        val symbols = setOf("+", "-", "?", "*", "=", "да", "нет", "ok", "ок")
        if (clean.lowercase() in symbols) return false
        return clean.any { it.isLetter() }
    }

    private fun cleanEventTitle(raw: String, date: LocalDate): String {
        val ddMm = "${date.day.toString().padStart(2, '0')}.${date.month.number.toString().padStart(2, '0')}"
        return raw
            .replace("($ddMm)", "", ignoreCase = true)
            .replace(ddMm, "", ignoreCase = true)
            .replace(Regex("""\s*[·|]\s*$"""), "")
            .replace(Regex("""^\s*[·|]\s*"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(90)
    }

    private fun classifyKind(title: String): TaskKind {
        val low = title.lowercase()
        return when {
            low.contains("лаб") || low.contains("lab") -> TaskKind.LAB
            low.contains("контрольн") || low.contains("к/р") || low.contains("рк") ||
                low.contains("рубеж") || low.contains("тест") || low.contains("quiz") || low.contains("test") -> TaskKind.TEST
            low.contains("экз") || low.contains("зачет") || low.contains("зачёт") ||
                low.contains("коллокв") || low.contains("защит") || low.contains("exam") -> TaskKind.EXAM_QUESTION
            low.contains("дз") || low.contains("домаш") || low.contains("hw") -> TaskKind.HOMEWORK
            else -> TaskKind.OTHER
        }
    }
}
