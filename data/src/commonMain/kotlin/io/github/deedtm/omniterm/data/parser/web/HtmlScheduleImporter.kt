package io.github.deedtm.omniterm.data.parser.web

import io.github.deedtm.omniterm.domain.model.ImportedScheduleSubject
import com.fleeksoft.ksoup.Ksoup

/**
 * Extracts subjects, approximate weekly class hours, and weekdays from HTML university
 * schedule web pages (both classic <table> timetables and day-grouped HTML layouts),
 * and produces a clean compact text digest for AI fallback on arbitrary custom markup.
 */
object HtmlScheduleImporter {

    private val dayHeaderPatterns: List<Pair<Regex, Int>> = listOf(
        Regex("""(?<![А-Яа-яЁёA-Za-z])(понедельник|пн|monday|mon)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 1,
        Regex("""(?<![А-Яа-яЁёA-Za-z])(вторник|вт|tuesday|tue)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 2,
        Regex("""(?<![А-Яа-яЁёA-Za-z])(среда|среду|ср|wednesday|wed)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 3,
        Regex("""(?<![А-Яа-яЁёA-Za-z])(четверг|чт|thursday|thu)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 4,
        Regex("""(?<![А-Яа-яЁёA-Za-z])(пятница|пятницу|пт|friday|fri)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 5,
        Regex("""(?<![А-Яа-яЁёA-Za-z])(суббота|субботу|сб|saturday|sat)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 6,
        Regex("""(?<![А-Яа-яЁёA-Za-z])(воскресенье|вс|sunday|sun)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE) to 7,
    )

    private val timeSlotRegex = Regex("""\b\d{1,2}[:.]\d{2}\s*[-–—]\s*\d{1,2}[:.]\d{2}\b|\b\d{1,2}:\d{2}\b""")
    private val roomOrNoiseRegex = Regex(
        """^(ауд\.?|каб\.?|корп\.?|онлайн|zoom|дистант|четная|нечетная|чётная|нечётная|время|день|пара|неделя|предмет|дисциплина|преподаватель|аудитория|тип|вид занятия|группа|\d+\s*пара)$""",
        RegexOption.IGNORE_CASE,
    )
    private val classTypePrefixRegex = Regex(
        """^(лекция|лек\.?|практика|практ\.?|пр\.?|семинар|сем\.?|лаб\.?\s*р\.?|лабораторная(\s+работа)?|консультация|экзамен|зачет|зачёт)\s*[:.\-–]?\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val classTypeSuffixRegex = Regex(
        """\s*[\[(]?(лекция|лек\.?|практика|практ\.?|пр\.?|семинар|сем\.?|лаб\.?|лабораторная)[\])]?\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val practiceRegex = Regex("""(?<![А-Яа-яЁёA-Za-z])(практ[а-яё]*|пр\.?|лаб[а-яё]*|семинар[а-яё]*|сем\.?|дз)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE)

    fun extractSubjectsFromHtml(
        html: String,
        groupCode: String = "",
    ): List<ImportedScheduleSubject> {
        val doc = Ksoup.parse(html)
        doc.select("script, style, nav, footer, header, noscript").remove()

        val slotCounts = linkedMapOf<String, Int>()
        val practiceDays = linkedMapOf<String, MutableSet<Int>>()
        val allDays = linkedMapOf<String, MutableSet<Int>>()

        fun recordCandidate(rawName: String, dayIso: Int?, isPractice: Boolean) {
            val cleaned = cleanSubjectName(rawName) ?: return
            if (groupCode.isNotBlank() && cleaned.equals(groupCode.trim(), ignoreCase = true)) return
            slotCounts[cleaned] = (slotCounts[cleaned] ?: 0) + 1
            if (dayIso != null) {
                allDays.getOrPut(cleaned) { linkedSetOf() }.add(dayIso)
                if (isPractice) {
                    practiceDays.getOrPut(cleaned) { linkedSetOf() }.add(dayIso)
                }
            }
        }

        // Strategy 1: HTML <table> rows (handles both single-table timetables and per-day tables)
        var currentDay: Int? = null
        val elements = doc.body().select("h1, h2, h3, h4, caption, table tr")
        for (el in elements) {
            val tag = el.tagName().lowercase()
            if (tag != "tr") {
                val headingDay = detectDayIso(el.text())
                if (headingDay != null) currentDay = headingDay
                continue
            }
            val cells = el.select("th, td")
                .map { it.text().trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotBlank() }
            if (cells.isEmpty()) continue

            val firstDay = detectDayIso(cells.first())
            if (firstDay != null) {
                currentDay = firstDay
                if (cells.size == 1) continue
            }

            val rowLow = cells.joinToString(" ").lowercase()
            if (rowLow.contains("дисциплин") && (rowLow.contains("время") || rowLow.contains("аудитор"))) continue

            val hasTime = cells.any { timeSlotRegex.containsMatchIn(it) }
            if (!hasTime && currentDay == null) continue

            val isPracticeRow = practiceRegex.containsMatchIn(rowLow)
            val candidateCell = cells
                .filterNot { detectDayIso(it) != null && it.length <= 15 }
                .filterNot { timeSlotRegex.matches(it) }
                .filterNot { roomOrNoiseRegex.matches(it) }
                .filterNot { it.matches(Regex("""^[\d\s.,/-]+$""")) }
                .filterNot { it.length < 3 }
                .firstOrNull { !isLikelyRoomOrTeacherOnly(it) }

            if (candidateCell != null) {
                recordCandidate(candidateCell, currentDay, isPracticeRow)
            }
        }

        return slotCounts.entries.map { (name, slots) ->
            val hours = (slots * 1.5f).coerceIn(1.5f, 12f)
            val days = practiceDays[name]?.takeIf { it.isNotEmpty() } ?: allDays[name].orEmpty()
            ImportedScheduleSubject(
                name = name,
                weeklyClassHours = hours,
                classDaysOfWeek = days.sorted(),
            )
        }
    }

    /**
     * Produces a compact readable text representation of an HTML schedule page for AI extraction.
     */
    fun toCompactScheduleText(html: String, maxChars: Int = 6_500): String {
        val doc = Ksoup.parse(html)
        doc.select("script, style, nav, footer, noscript, svg").remove()
        val sb = StringBuilder()
        val title = doc.title().trim()
        if (title.isNotBlank()) sb.appendLine("Страница: $title")

        val tableRows = doc.select("table tr")
        if (tableRows.isNotEmpty()) {
            for (tr in tableRows) {
                val cells = tr.select("th, td")
                    .map { it.text().trim().replace(Regex("\\s+"), " ") }
                    .filter { it.isNotBlank() }
                if (cells.isEmpty()) continue
                val line = cells.joinToString(" | ")
                if (sb.length + line.length + 2 > maxChars) break
                sb.appendLine(line)
            }
        }

        if (sb.length < 300) {
            val blocks = doc.body().select("h1, h2, h3, h4, li, p, div")
                .map { it.ownText().trim().replace(Regex("\\s+"), " ") }
                .filter { it.length >= 3 }
                .distinct()
            for (b in blocks) {
                if (sb.length + b.length + 2 > maxChars) break
                sb.appendLine(b)
            }
        }

        return sb.toString().trim().take(maxChars)
    }

    private fun detectDayIso(text: String): Int? {
        val cleaned = text.trim()
        if (cleaned.length > 40) return null
        return dayHeaderPatterns.firstOrNull { (regex, _) -> regex.containsMatchIn(cleaned) }?.second
    }

    private fun cleanSubjectName(raw: String): String? {
        var s = raw
            .replace(timeSlotRegex, " ")
            .replace(classTypePrefixRegex, "")
            .replace(classTypeSuffixRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', '—', ',', '.', ':', ';')

        if (s.contains(" | ")) {
            val first = s.substringBefore(" | ").trim()
            if (first.length >= 4) s = first
        }
        if (s.length < 3 || s.length > 90) return null
        if (roomOrNoiseRegex.matches(s)) return null
        if (s.none { it.isLetter() }) return null
        return s
    }

    private fun isLikelyRoomOrTeacherOnly(cell: String): Boolean {
        val low = cell.lowercase()
        if (Regex("""^(ауд\.?|каб\.?|корп\.?|к\.|а\.)\s*\d+""").containsMatchIn(low)) return true
        if (Regex("""^\d{2,4}[а-яa-z]?$""").matches(low)) return true
        if (Regex("""^[А-ЯЁA-Z][а-яёa-z]+\s+[А-ЯЁA-Z]\.\s*[А-ЯЁA-Z]\.$""").matches(cell.trim())) return true
        return false
    }
}
