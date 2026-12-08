package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

/**
 * Pure-Kotlin iCalendar (.ics) schedule parser.
 * Converts VEVENT blocks from university / Google / Apple calendar exports into a compact
 * structured summary by weekday and date so the LLM can create subjects, class days, and exams.
 */
object IcsScheduleParser {

    data class ParsedIcsEvent(
        val summary: String,
        val isoDate: String?,
        val dayOfWeek: Int?,
        val timeText: String,
        val location: String,
        val isRecurring: Boolean,
    )

    private val basicDateRegex = Regex("""(\d{4})(\d{2})(\d{2})(?:T(\d{2})(\d{2}))?""")
    private val dowLabels = mapOf(
        1 to "Пн", 2 to "Вт", 3 to "Ср", 4 to "Чт", 5 to "Пт", 6 to "Сб", 7 to "Вс",
    )

    fun parseEvents(icsContent: String): List<ParsedIcsEvent> {
        val unfolded = icsContent
            .replace("\r\n ", "")
            .replace("\r\n\t", "")
            .replace("\n ", "")
            .replace("\n\t", "")

        val events = mutableListOf<ParsedIcsEvent>()
        var inEvent = false
        var summary = ""
        var dtStart = ""
        var location = ""
        var rrule = ""

        for (rawLine in unfolded.lines()) {
            val line = rawLine.trim()
            when {
                line.equals("BEGIN:VEVENT", ignoreCase = true) -> {
                    inEvent = true
                    summary = ""
                    dtStart = ""
                    location = ""
                    rrule = ""
                }
                line.equals("END:VEVENT", ignoreCase = true) -> {
                    if (inEvent && summary.isNotBlank()) {
                        val m = basicDateRegex.find(dtStart)
                        val date = m?.let {
                            runCatching {
                                LocalDate(
                                    it.groupValues[1].toInt(),
                                    it.groupValues[2].toInt(),
                                    it.groupValues[3].toInt(),
                                )
                            }.getOrNull()
                        }
                        val timeText = if (m != null && m.groupValues[4].isNotEmpty()) {
                            "${m.groupValues[4]}:${m.groupValues[5]}"
                        } else {
                            ""
                        }
                        events.add(
                            ParsedIcsEvent(
                                summary = unescapeIcs(summary),
                                isoDate = date?.let { DateTimeUtils.formatIsoDate(it) },
                                dayOfWeek = date?.dayOfWeek?.isoDayNumber,
                                timeText = timeText,
                                location = unescapeIcs(location),
                                isRecurring = rrule.isNotBlank(),
                            ),
                        )
                    }
                    inEvent = false
                }
                inEvent -> {
                    val colon = line.indexOf(':')
                    if (colon <= 0) continue
                    val keyPart = line.substring(0, colon).substringBefore(';').uppercase()
                    val valuePart = line.substring(colon + 1).trim()
                    when (keyPart) {
                        "SUMMARY" -> summary = valuePart
                        "DTSTART" -> dtStart = valuePart
                        "LOCATION" -> location = valuePart
                        "RRULE" -> rrule = valuePart
                    }
                }
            }
        }
        return events
    }

    fun toCompactScheduleText(icsContent: String, maxChars: Int = 4_000): String {
        val events = parseEvents(icsContent)
        if (events.isEmpty()) return ""

        val groupedBySubject = events.groupBy { it.summary.trim() }
        val sb = StringBuilder()
        sb.appendLine("Импортированное расписание (.ics, событий: ${events.size}, уникальных названий: ${groupedBySubject.size}):")
        for ((title, list) in groupedBySubject) {
            val dows = list.mapNotNull { it.dayOfWeek }.distinct().sorted().mapNotNull { dowLabels[it] }
            val times = list.map { it.timeText }.filter { it.isNotBlank() }.distinct().take(3)
            val locs = list.map { it.location }.filter { it.isNotBlank() }.distinct().take(2)
            val oneOffDate = if (list.size == 1 && !list.first().isRecurring) list.first().isoDate else null

            val meta = buildList {
                if (oneOffDate != null) add("дата $oneOffDate")
                if (dows.isNotEmpty()) add("дни: ${dows.joinToString(",")}")
                if (times.isNotEmpty()) add(times.joinToString("/"))
                if (locs.isNotEmpty()) add("ауд. ${locs.joinToString(", ")}")
            }.joinToString(" · ")

            val line = "- $title" + if (meta.isNotBlank()) " ($meta)" else ""
            if (sb.length + line.length + 2 > maxChars) break
            sb.appendLine(line)
        }
        return sb.toString().trim()
    }

    private fun unescapeIcs(raw: String): String {
        return raw.replace("\\n", " ")
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\\\", "\\")
            .trim()
    }
}
