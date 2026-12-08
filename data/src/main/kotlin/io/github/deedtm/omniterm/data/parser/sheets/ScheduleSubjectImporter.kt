package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.domain.model.ImportedScheduleSubject

/**
 * Extracts unique subjects, approximate weekly class hours, and class days of week for a target
 * group from a published timetable Google Sheet. Used strictly for one-tap subject import.
 */
object ScheduleSubjectImporter {

    private val dayTokenToIso = mapOf(
        "пн" to 1,
        "вт" to 2,
        "ср" to 3,
        "чт" to 4,
        "пт" to 5,
        "сб" to 6,
        "вс" to 7,
    )
    private val hoursSummaryRegex = Regex("""^\d+\s*\+\s*\d+$""")
    private val practiceKeywords = listOf("пр", "лаб", "сем", "прак", "л.р", "дз")

    fun extractSubjectsForGroup(
        rows: List<List<String>>,
        groupCode: String,
    ): List<ImportedScheduleSubject> {
        if (rows.isEmpty() || groupCode.isBlank()) return emptyList()

        var groupStartCol: Int? = null
        var headerRowIdx = 0
        for (r in rows.indices.take(5)) {
            val row = rows[r]
            for (c in row.indices) {
                if (FuzzyNameMatcher.groupsMatch(row[c], groupCode)) {
                    groupStartCol = c
                    headerRowIdx = r
                    break
                }
            }
            if (groupStartCol != null) break
        }
        if (groupStartCol == null) return emptyList()

        val slotCounts = linkedMapOf<String, Int>()
        val practiceDaysBySubject = linkedMapOf<String, MutableSet<Int>>()
        val allDaysBySubject = linkedMapOf<String, MutableSet<Int>>()
        var currentDay = ""

        for (r in (headerRowIdx + 1) until rows.size) {
            val row = rows[r]
            val col0 = row.getOrNull(0)?.trim()?.lowercase().orEmpty()
            val col1 = row.getOrNull(1)?.trim()?.lowercase().orEmpty()
            val col2 = row.getOrNull(2)?.trim().orEmpty()
            val col3 = row.getOrNull(3)?.trim().orEmpty()
            val col4 = row.getOrNull(4)?.trim()?.lowercase().orEmpty()

            if (col0 in dayTokenToIso) currentDay = col0
            if (col1 in dayTokenToIso) currentDay = col1

            val isTimetableRow = currentDay.isNotEmpty() &&
                (col4 == "н" || col4 == "ч" || col2.isNotBlank() || col3.isNotBlank())

            val subjectCell = row.getOrNull(groupStartCol)?.trim().orEmpty()
            val typeCell = row.getOrNull(groupStartCol + 1)?.trim().orEmpty()
            val roomOrSummaryCell = row.getOrNull(groupStartCol + 2)?.trim().orEmpty()

            if (subjectCell.isBlank()) continue
            if (FuzzyNameMatcher.groupsMatch(subjectCell, groupCode)) continue
            val metaAllBlank = col0.isBlank() && col1.isBlank() && col2.isBlank() && col3.isBlank() && col4.isBlank()
            if (metaAllBlank && hoursSummaryRegex.matches(roomOrSummaryCell)) continue
            if (!isTimetableRow && typeCell.isBlank()) continue

            slotCounts[subjectCell] = (slotCounts[subjectCell] ?: 0) + 1
            val dayIso = dayTokenToIso[currentDay]
            if (dayIso != null) {
                allDaysBySubject.getOrPut(subjectCell) { linkedSetOf() }.add(dayIso)
                val typeLow = typeCell.lowercase()
                if (practiceKeywords.any { typeLow.contains(it) }) {
                    practiceDaysBySubject.getOrPut(subjectCell) { linkedSetOf() }.add(dayIso)
                }
            }
        }

        return slotCounts.entries.map { (name, halfWeekSlots) ->
            val weeklyHours = ((halfWeekSlots * 1.5f) / 2f).coerceAtLeast(1.5f)
            val chosenDays = practiceDaysBySubject[name]?.takeIf { it.isNotEmpty() }
                ?: allDaysBySubject[name].orEmpty()
            ImportedScheduleSubject(
                name = name,
                weeklyClassHours = weeklyHours,
                classDaysOfWeek = chosenDays.sorted(),
            )
        }
    }
}
