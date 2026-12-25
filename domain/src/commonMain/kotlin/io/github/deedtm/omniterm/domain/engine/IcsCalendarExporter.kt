package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.CalendarEventKind
import io.github.deedtm.omniterm.domain.model.CalendarScheduleItem
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/**
 * Pure-Kotlin RFC 5545 `.ics` calendar exporter supporting UTF-8 octet-aware
 * 75-byte line folding (safe for Cyrillic), CRLF line endings, escaping, and VALARM reminders.
 */
object IcsCalendarExporter {

    private const val MAX_OCTETS_PER_LINE = 75
    private const val CRLF = "\r\n"

    fun exportCalendar(
        events: List<CalendarScheduleItem>,
        calendarName: String = "OmniTerm — Дедлайны и экзамены",
    ): String {
        val sb = StringBuilder()
        appendFoldedLine(sb, "BEGIN:VCALENDAR")
        appendFoldedLine(sb, "VERSION:2.0")
        appendFoldedLine(sb, "PRODID:-//OmniTerm//Academic Calendar//RU")
        appendFoldedLine(sb, "CALSCALE:GREGORIAN")
        appendFoldedLine(sb, "METHOD:PUBLISH")
        appendFoldedLine(sb, "X-WR-CALNAME:${escapeText(calendarName)}")

        events
            .filter { it.kind != CalendarEventKind.SUBMISSION_WINDOW }
            .forEach { event -> appendEvent(sb, event) }

        appendFoldedLine(sb, "END:VCALENDAR")
        return sb.toString()
    }

    fun exportSingleEvent(event: CalendarScheduleItem): String =
        exportCalendar(listOf(event), calendarName = event.subjectName.ifBlank { "OmniTerm" })

    private fun appendEvent(sb: StringBuilder, event: CalendarScheduleItem) {
        val startDate = DateTimeUtils.localDateFromEpochDay(event.epochDay)
        val endDate = DateTimeUtils.localDateFromEpochDay(event.epochDay + 1L)
        val summary = if (event.title.startsWith(event.subjectName, ignoreCase = true)) {
            event.title
        } else {
            "${event.subjectName}: ${event.title}"
        }
        val safeUid = event.stableId.replace(Regex("[^A-Za-z0-9._-]"), "-")

        appendFoldedLine(sb, "BEGIN:VEVENT")
        appendFoldedLine(sb, "UID:omniterm-$safeUid@omniterm.local")
        appendFoldedLine(sb, "DTSTART;VALUE=DATE:${formatCompactDate(startDate)}")
        appendFoldedLine(sb, "DTEND;VALUE=DATE:${formatCompactDate(endDate)}")
        appendFoldedLine(sb, "SUMMARY:${escapeText(summary)}")
        val descParts = buildList {
            add(event.kind.labelRu)
            if (event.detail.isNotBlank()) add(event.detail)
        }
        appendFoldedLine(sb, "DESCRIPTION:${escapeText(descParts.joinToString("\n"))}")
        appendFoldedLine(sb, "CATEGORIES:${escapeText(event.kind.labelRu)}")

        // Reminder 1 day before
        appendAlarm(sb, "-P1D", "Завтра: $summary")
        // Extra 3-day heads-up for exams & penalty deadlines
        if (event.kind == CalendarEventKind.EXAM || event.hasLatePenalty) {
            appendAlarm(sb, "-P3D", "Через 3 дня: $summary")
        }
        appendFoldedLine(sb, "END:VEVENT")
    }

    private fun appendAlarm(sb: StringBuilder, trigger: String, description: String) {
        appendFoldedLine(sb, "BEGIN:VALARM")
        appendFoldedLine(sb, "ACTION:DISPLAY")
        appendFoldedLine(sb, "TRIGGER:$trigger")
        appendFoldedLine(sb, "DESCRIPTION:${escapeText(description)}")
        appendFoldedLine(sb, "END:VALARM")
    }

    private fun formatCompactDate(date: LocalDate): String =
        "${date.year.toString().padStart(4, '0')}${date.month.number.toString().padStart(2, '0')}${date.day.toString().padStart(2, '0')}"

    private fun escapeText(raw: String): String = buildString(raw.length + 8) {
        raw.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                ';' -> append("\\;")
                ',' -> append("\\,")
                '\r' -> Unit
                '\n' -> append("\\n")
                else -> append(ch)
            }
        }
    }

    /**
     * Folds a line at <= 75 UTF-8 octets without splitting multi-byte UTF-8 sequences (Cyrillic).
     */
    internal fun appendFoldedLine(sb: StringBuilder, line: String) {
        var currentBytes = 0
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            val isSurrogatePair = ch.isHighSurrogate() && i + 1 < line.length && line[i + 1].isLowSurrogate()
            val codePointStr = if (isSurrogatePair) line.substring(i, i + 2) else ch.toString()
            val charOctets = codePointStr.encodeToByteArray().size
            if (currentBytes > 0 && currentBytes + charOctets > MAX_OCTETS_PER_LINE) {
                sb.append(CRLF).append(' ')
                currentBytes = 1
            }
            sb.append(codePointStr)
            currentBytes += charOctets
            i += if (isSurrogatePair) 2 else 1
        }
        sb.append(CRLF)
    }
}
