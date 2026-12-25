package io.github.deedtm.omniterm.core.text

import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

data class ExamSubjectCandidate(
    val id: String,
    val name: String,
    val shortName: String = "",
)

data class BatchExamParseEntry(
    val rawLine: String,
    val subjectId: String?,
    val subjectName: String?,
    val date: LocalDate?,
    val examTitle: String = "Экзамен",
) {
    val epochDay: Long? get() = date?.toEpochDays()
}

/**
 * Pure-Kotlin parser for exam/deadline dates in numeric (`15.01`, `15.01.2027`, `2027-01-15`)
 * and Russian month-name (`15 января`, `18 янв 2027`) formats, plus batch line matching.
 */
object ExamDateParser {

    private val isoDateRegex = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
    private val dmyRegex = Regex("""\b(\d{1,2})([./-])(\d{1,2})(?:[./-](\d{2,4}))?\b""")
    private val ruMonthRegex = Regex(
        """\b(\d{1,2})\s+([а-яёa-z]{3,12})(?:\s+(\d{4}))?(?:\s*г\.?)?""",
        RegexOption.IGNORE_CASE,
    )
    private val timeRegex = Regex("""\b(?:в\s*)?\d{1,2}[:.]\d{2}\b""", RegexOption.IGNORE_CASE)
    private val parensTimeRegex = Regex("""\([^)]*\)""")

    private val russianMonths: List<Pair<String, Int>> = listOf(
        "янв" to 1,
        "фев" to 2,
        "мар" to 3,
        "апр" to 4,
        "май" to 5,
        "мая" to 5,
        "мае" to 5,
        "июн" to 6,
        "июл" to 7,
        "авг" to 8,
        "сен" to 9,
        "окт" to 10,
        "ноя" to 11,
        "дек" to 12,
        "jan" to 1,
        "feb" to 2,
        "mar" to 3,
        "apr" to 4,
        "may" to 5,
        "jun" to 6,
        "jul" to 7,
        "aug" to 8,
        "sep" to 9,
        "oct" to 10,
        "nov" to 11,
        "dec" to 12,
    )

    fun parseSingleDate(raw: String, referenceDate: LocalDate = DateTimeUtils.currentLocalDate()): LocalDate? {
        return findDateMatch(raw, referenceDate)?.first
    }

    fun parseBatchLines(
        rawText: String,
        subjects: List<ExamSubjectCandidate>,
        referenceDate: LocalDate = DateTimeUtils.currentLocalDate(),
    ): List<BatchExamParseEntry> {
        return rawText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line -> parseLine(line, subjects, referenceDate) }
            .toList()
    }

    private fun parseLine(
        line: String,
        subjects: List<ExamSubjectCandidate>,
        referenceDate: LocalDate,
    ): BatchExamParseEntry {
        val dateMatch = findDateMatch(line, referenceDate)
        val parsedDate = dateMatch?.first

        var cleanQuery = if (dateMatch != null) {
            line.removeRange(dateMatch.second)
        } else {
            line
        }
        cleanQuery = timeRegex.replace(cleanQuery, " ")
        cleanQuery = parensTimeRegex.replace(cleanQuery, " ")

        val lowerLine = line.lowercase().replace('ё', 'е')
        val examTitle = when {
            lowerLine.contains("пересдач") -> "Пересдача"
            lowerLine.contains("дифзач") || lowerLine.contains("диф. зач") -> "Дифзачёт"
            lowerLine.contains("зачет") -> "Зачёт"
            lowerLine.contains("консульт") -> "Консультация"
            else -> "Экзамен"
        }

        cleanQuery = cleanQuery
            .replace(Regex("""\b(экзамен|зачет|зачёт|дифзачет|дифзачёт|пересдача|консультация|по)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""[—–\-:|,;]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val matched = matchSubject(cleanQuery, subjects)
        return BatchExamParseEntry(
            rawLine = line,
            subjectId = matched?.id,
            subjectName = matched?.name,
            date = parsedDate,
            examTitle = examTitle,
        )
    }

    private fun findDateMatch(raw: String, referenceDate: LocalDate): Pair<LocalDate, IntRange>? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        isoDateRegex.find(text)?.let { m ->
            val y = m.groupValues[1].toIntOrNull()
            val mon = m.groupValues[2].toIntOrNull()
            val d = m.groupValues[3].toIntOrNull()
            if (y != null && mon != null && d != null) {
                safeLocalDate(y, mon, d)?.let { return it to m.range }
            }
        }

        ruMonthRegex.find(text)?.let { m ->
            val d = m.groupValues[1].toIntOrNull()
            val monWord = m.groupValues[2].lowercase().replace('ё', 'е')
            val y = m.groupValues[3].toIntOrNull()
            val mon = russianMonths.firstOrNull { (prefix, _) -> monWord.startsWith(prefix) }?.second
            if (d != null && mon != null) {
                resolveYearAndDate(d, mon, y, referenceDate)?.let { return it to m.range }
            }
        }

        for (m in dmyRegex.findAll(text)) {
            val startIdx = m.range.first
            if (startIdx > 0) {
                val prev = text[startIdx - 1]
                // Skip fragments preceded by decimal/comma digits or negative sign (e.g. "-1.05", "1,05")
                if (prev == ',' || prev == '.' || prev == '-' || prev.isDigit()) continue
            }
            val d = m.groupValues[1].toIntOrNull() ?: continue
            val sep = m.groupValues[2]
            val monRaw = m.groupValues[3]
            val mon = monRaw.toIntOrNull() ?: continue
            val yStr = m.groupValues[4]
            val yRaw = yStr.toIntOrNull()
            // Reject decimal scores like "1.5", "1.0", "2.5", "10.5" and fractions like "1/5", "3/5"
            if (yRaw == null) {
                if (sep == "." && monRaw.length == 1) continue
                if (sep == "/" && monRaw.length == 1 && d <= 12) continue
            }
            val y = when {
                yRaw == null -> null
                yRaw < 100 -> 2000 + yRaw
                else -> yRaw
            }
            resolveYearAndDate(d, mon, y, referenceDate)?.let { return it to m.range }
        }

        return null
    }

    private fun resolveYearAndDate(
        day: Int,
        month: Int,
        explicitYear: Int?,
        referenceDate: LocalDate,
    ): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        if (explicitYear != null) {
            return safeLocalDate(explicitYear, month, day)
        }
        val thisYear = referenceDate.year
        val candidate = safeLocalDate(thisYear, month, day)
            ?: safeLocalDate(thisYear + 1, month, day)
            ?: return null
        return if (candidate < referenceDate.minus(DatePeriod(days = 7))) {
            safeLocalDate(thisYear + 1, month, day)
                ?: safeLocalDate(nextLeapYearAfter(thisYear), month, day)
        } else {
            candidate
        }
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    private fun nextLeapYearAfter(year: Int): Int {
        var y = year + 1
        while (!isLeapYear(y)) y++
        return y
    }

    private fun safeLocalDate(year: Int, month: Int, day: Int): LocalDate? {
        return runCatching { LocalDate(year, month, day) }.getOrNull()
    }

    private fun matchSubject(query: String, subjects: List<ExamSubjectCandidate>): ExamSubjectCandidate? {
        val normQuery = normalizeForSubjectMatch(query)
        if (normQuery.length < 2 || subjects.isEmpty()) return null

        val queryTokens = normQuery.split(' ').filter { it.length >= 2 }

        var bestCandidate: ExamSubjectCandidate? = null
        var bestScore = 0.0

        for (candidate in subjects) {
            val score = scoreSubject(normQuery, queryTokens, candidate)
            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidate
            }
        }
        return if (bestScore >= 0.55) bestCandidate else null
    }

    private fun scoreSubject(
        normQuery: String,
        queryTokens: List<String>,
        candidate: ExamSubjectCandidate,
    ): Double {
        val normName = normalizeForSubjectMatch(candidate.name)
        val normShort = normalizeForSubjectMatch(candidate.shortName)
        if (normQuery == normName || (normShort.isNotEmpty() && normQuery == normShort)) return 1.0
        if (normShort.length >= 2 && (normQuery.contains(normShort) || normShort.contains(normQuery))) return 0.94
        if (normName.length >= 3 && (normName.contains(normQuery) || normQuery.contains(normName))) return 0.90

        val nameTokens = (normName.split(' ') + normShort.split(' '))
            .map { it.trim() }
            .filter { it.length >= 2 }

        var matchedCount = 0
        for (qt in queryTokens) {
            val hit = nameTokens.any { nt ->
                nt == qt ||
                    (qt.length >= 4 && nt.startsWith(qt.take(4))) ||
                    (nt.length >= 4 && qt.startsWith(nt.take(4))) ||
                    bigramSimilarity(qt, nt) >= 0.60
            }
            if (hit) matchedCount++
        }
        val tokenCoverage = if (queryTokens.isNotEmpty()) {
            matchedCount.toDouble() / queryTokens.size.toDouble()
        } else {
            0.0
        }
        val overallDice = bigramSimilarity(normQuery, normName)
        return maxOf(tokenCoverage * 0.88, overallDice)
    }

    private fun normalizeForSubjectMatch(input: String): String {
        return input.trim()
            .lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun bigramSimilarity(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
        val aBigrams = (0 until a.length - 1).map { a.substring(it, it + 2) }.toSet()
        val bBigrams = (0 until b.length - 1).map { b.substring(it, it + 2) }.toSet()
        val intersection = aBigrams.intersect(bBigrams).size
        return (2.0 * intersection) / (aBigrams.size + bBigrams.size).toDouble()
    }
}
