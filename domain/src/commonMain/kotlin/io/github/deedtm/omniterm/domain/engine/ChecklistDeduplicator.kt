package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.TaskStatus
import kotlin.math.abs

/**
 * Deterministic semantic deduplicator & bogus-item cleaner for [StudyChecklistItem].
 * Collapses near-duplicate event variants (e.g., 6 defense notices on the same date)
 * while preserving genuinely distinct numbered works (e.g., Lab 1 vs Lab 2, HW 4 vs HW 5)
 * and DONE completion states.
 */
object ChecklistDeduplicator {

    data class EventSignature(
        val category: String?,
        val workNumber: Int?,
        val meaningfulTokens: Set<String>,
        val normalizedCore: String,
    )

    data class DeduplicationResult(
        val kept: List<StudyChecklistItem>,
        val removedIds: List<String>,
        val updatedWinners: List<StudyChecklistItem>,
    )

    private const val L = "(?<![a-zа-яё0-9])"
    private const val R = "(?![a-zа-яё0-9])"

    private val bogusDecimalTaskRegex = Regex("""·\s*\d+[.,]\d+""")
    private val inlineDateRegex = Regex("""(?<!\d)\d{1,2}[./-]\d{1,2}(?:[./-]\d{2,4})?(?!\d)""")
    private val inlineIsoDateRegex = Regex("""(?<!\d)\d{4}-\d{2}-\d{2}(?!\d)""")
    private val ordinalThemeRegex = Regex("""(?<!\d)\d+\s*[-–]?\s*(?:й|я|го|ей|ом|ой|ю)$R""", RegexOption.IGNORE_CASE)
    private val punctuationRegex = Regex("""[^a-zа-яё0-9]+""")
    private val whitespaceRegex = Regex("""\s+""")

    private val stopWords = setOf(
        "по", "курсу", "курс", "для", "не", "на", "в", "во", "из", "от", "до", "за", "при",
        "после", "темы", "тема", "теме", "половина", "половины", "часть", "части",
        "осенний", "весенний", "зимний", "летний", "семестр", "семестра", "семестре",
        "сдача", "сдачи", "сдавать", "сдающих", "защищавшихся", "защитившихся",
        "дедлайн", "deadline", "due", "и", "или", "с", "со", "к", "о", "об", "у", "же",
        "the", "and", "for", "with", "from", "of", "in", "on", "at", "to", "course", "semester",
        "fall", "spring", "part", "after", "topic", "theme", "week", "неделя", "неделе",
        "первый", "второй", "третий", "четвертый", "четвёртый", "все", "всех", "работы", "работа",
    )

    private val wordOrdinalToNum = listOf(
        Regex("""${L}перв[а-яё]*$R""", RegexOption.IGNORE_CASE) to 1,
        Regex("""${L}втор[а-яё]*$R""", RegexOption.IGNORE_CASE) to 2,
        Regex("""${L}трет[а-яё]*$R""", RegexOption.IGNORE_CASE) to 3,
        Regex("""${L}четв[её]рт[а-яё]*$R""", RegexOption.IGNORE_CASE) to 4,
        Regex("""${L}пят[а-яё]*$R""", RegexOption.IGNORE_CASE) to 5,
    )

    // Order matters: "defense" MUST precede "hw" so "Защита ДЗ (после 7й темы)" groups with other defenses.
    private val categoryPatterns = listOf(
        "defense" to Regex("""${L}(?:защит[а-яё]*|defense)$R""", RegexOption.IGNORE_CASE),
        "retake" to Regex("""${L}(?:пересдач[а-яё]*|допс[а-яё]*|retake)$R""", RegexOption.IGNORE_CASE),
        "colloq" to Regex("""${L}(?:коллоквиум[а-яё]*|коллок[а-яё]*|colloq\w*)$R""", RegexOption.IGNORE_CASE),
        "kr" to Regex("""(?:к/р|${L}(?:контрольн[а-яё]*|кр|рубеж[а-яё]*|рк|мидтерм[а-яё]*|midterm|тест[а-яё]*|quiz)$R)""", RegexOption.IGNORE_CASE),
        "lab" to Regex("""${L}(?:лабораторн[а-яё]*|лаб[а-яё]*|лр|lab\w*)$R""", RegexOption.IGNORE_CASE),
        "hw" to Regex("""${L}(?:домашн[а-яё]*|дз|dz|hw|homework|assignment)$R""", RegexOption.IGNORE_CASE),
        "project" to Regex("""${L}(?:проект[а-яё]*|курсов[а-яё]*|project)$R""", RegexOption.IGNORE_CASE),
        "exam" to Regex("""${L}(?:экзамен[а-яё]*|экз|exam)$R""", RegexOption.IGNORE_CASE),
        "credit" to Regex("""${L}(?:зач[её]т[а-яё]*|credit)$R""", RegexOption.IGNORE_CASE),
    )

    private val workNumberAfterKeyword = mapOf(
        "defense" to Regex("""${L}(?:защит[а-яё]*|defense)\s*(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d|\s*[-–]?\s*(?:й|я|го|ей|ом|ой))$R""", RegexOption.IGNORE_CASE),
        "retake" to Regex("""${L}(?:пересдач[а-яё]*|retake)\s*(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d)$R""", RegexOption.IGNORE_CASE),
        "colloq" to Regex("""${L}(?:коллоквиум[а-яё]*|коллок[а-яё]*|colloq\w*)\s*(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d)$R""", RegexOption.IGNORE_CASE),
        "kr" to Regex("""(?:к/р|${L}(?:контрольн[а-яё]*|кр|рубеж[а-яё]*|рк|мидтерм[а-яё]*|midterm|тест[а-яё]*|quiz)$R)\s*(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d)$R""", RegexOption.IGNORE_CASE),
        "lab" to Regex("""${L}(?:лабораторн[а-яё]*|лаб[а-яё]*|лр|lab\w*)\s*(?:работ[а-яё]*\s*)?(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d)$R""", RegexOption.IGNORE_CASE),
        "hw" to Regex("""${L}(?:домашн[а-яё]*\s*(?:задан[а-яё]*)?|дз|dz|hw|homework|assignment)\s*(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d)$R""", RegexOption.IGNORE_CASE),
        "project" to Regex("""${L}(?:проект[а-яё]*|курсов[а-яё]*|project)\s*(?:[#№-]|no\.?)?\s*(\d{1,2})(?![./-]\d)$R""", RegexOption.IGNORE_CASE),
    )

    fun isBogusDecimalSheetTask(item: StudyChecklistItem): Boolean {
        return item.sourceId != null && bogusDecimalTaskRegex.containsMatchIn(item.title)
    }

    fun extractEventSignature(title: String, subjectName: String = ""): EventSignature {
        val rawLower = title.trim().lowercase().replace('ё', 'е')
        val withoutDates = inlineIsoDateRegex.replace(inlineDateRegex.replace(rawLower, " "), " ")
        val withoutOrdinals = ordinalThemeRegex.replace(withoutDates, " ")

        val category = categoryPatterns.firstOrNull { (_, regex) -> regex.containsMatchIn(withoutDates) }?.first
        val workNumber = category?.let { cat ->
            val explicitNum = workNumberAfterKeyword[cat]?.find(withoutDates)?.groupValues?.getOrNull(1)?.toIntOrNull()
            explicitNum ?: if (cat in setOf("kr", "lab", "hw", "colloq", "retake", "project")) {
                wordOrdinalToNum.firstOrNull { (r, _) -> r.containsMatchIn(withoutDates) }?.second
            } else {
                null
            }
        }

        val subjectTokens = normalizeTokens(subjectName)
        val rawTokens = normalizeTokens(withoutOrdinals)
        val filtered = rawTokens.filter { tok ->
            tok.length >= 2 &&
                tok !in stopWords &&
                tok !in subjectTokens
        }.toSet()

        val normalizedCore = punctuationRegex.replace(withoutDates, " ")
            .replace(whitespaceRegex, " ")
            .trim()

        return EventSignature(
            category = category,
            workNumber = workNumber,
            meaningfulTokens = filtered,
            normalizedCore = normalizedCore,
        )
    }

    fun areDuplicates(
        a: StudyChecklistItem,
        b: StudyChecklistItem,
        subjectName: String = "",
    ): Boolean {
        if (a.subjectId != b.subjectId) return false
        val sigA = extractEventSignature(a.title, subjectName)
        val sigB = extractEventSignature(b.title, subjectName)

        // Never merge explicitly different numbered assignments (e.g., Lab 1 vs Lab 2, HW 4 vs HW 5)
        if (sigA.workNumber != null && sigB.workNumber != null && sigA.workNumber != sigB.workNumber) {
            return false
        }

        val dayA = a.dueEpochDay
        val dayB = b.dueEpochDay
        val sameOrCloseDay = when {
            dayA == null || dayB == null -> true
            else -> abs(dayA - dayB) <= 1L
        }
        val withinWeek = when {
            dayA == null || dayB == null -> true
            else -> abs(dayA - dayB) <= 7L
        }

        if (sigA.normalizedCore.isNotEmpty() && sigA.normalizedCore == sigB.normalizedCore && sameOrCloseDay) {
            return true
        }

        if (sigA.category != null && sigA.category == sigB.category && sigA.workNumber != null && sigA.workNumber == sigB.workNumber && withinWeek) {
            return true
        }

        if (dayA != null && dayA == dayB) {
            if (sigA.category != null && sigA.category == sigB.category) {
                return true
            }
            if (sigA.meaningfulTokens.isNotEmpty() && sigB.meaningfulTokens.isNotEmpty()) {
                val intersection = sigA.meaningfulTokens.count { it in sigB.meaningfulTokens }
                val union = (sigA.meaningfulTokens.size + sigB.meaningfulTokens.size - intersection).coerceAtLeast(1)
                if (intersection >= 1 && intersection.toFloat() / union.toFloat() >= 0.40f) {
                    return true
                }
            }
        }

        return false
    }

    fun mergeGroup(items: List<StudyChecklistItem>): StudyChecklistItem {
        require(items.isNotEmpty())
        if (items.size == 1) return items.first()

        val winner = items.minWith(
            compareBy<StudyChecklistItem> { if (it.status == TaskStatus.DONE) 0 else 1 }
                .thenBy { if (it.sourceId == null) 0 else 1 }
                .thenBy { titleQualityPenalty(it.title) }
                .thenBy { it.sortOrder },
        )
        val mergedStatus = if (items.any { it.status == TaskStatus.DONE }) TaskStatus.DONE else winner.status
        val mergedPenalty = items.any { it.hasLatePenalty }
        val mergedMaxLate = items.mapNotNull { it.maxLateWeeks }.maxOrNull() ?: winner.maxLateWeeks
        val mergedDue = items.mapNotNull { it.dueEpochDay }.minOrNull() ?: winner.dueEpochDay

        return winner.copy(
            status = mergedStatus,
            hasLatePenalty = mergedPenalty,
            maxLateWeeks = mergedMaxLate,
            dueEpochDay = mergedDue,
        )
    }

    fun findMatchingExisting(
        candidate: StudyChecklistItem,
        existingForSubject: List<StudyChecklistItem>,
        subjectName: String = "",
    ): StudyChecklistItem? {
        return existingForSubject.firstOrNull { existing ->
            !isBogusDecimalSheetTask(existing) && areDuplicates(candidate, existing, subjectName)
        }
    }

    fun deduplicate(
        items: List<StudyChecklistItem>,
        subjectNamesById: Map<String, String> = emptyMap(),
    ): DeduplicationResult {
        if (items.isEmpty()) {
            return DeduplicationResult(emptyList(), emptyList(), emptyList())
        }

        val removedIds = mutableListOf<String>()
        val valid = mutableListOf<StudyChecklistItem>()
        for (item in items) {
            if (isBogusDecimalSheetTask(item)) {
                removedIds.add(item.id)
            } else {
                valid.add(item)
            }
        }

        val kept = mutableListOf<StudyChecklistItem>()
        val updatedWinners = mutableListOf<StudyChecklistItem>()

        valid.groupBy { it.subjectId }.forEach { (subjectId, groupItems) ->
            val subjectName = subjectNamesById[subjectId].orEmpty()
            val visited = BooleanArray(groupItems.size)
            for (i in groupItems.indices) {
                if (visited[i]) continue
                val cluster = mutableListOf<StudyChecklistItem>()
                val queue = ArrayDeque<Int>()
                visited[i] = true
                queue.add(i)
                while (queue.isNotEmpty()) {
                    val idx = queue.removeFirst()
                    val cur = groupItems[idx]
                    cluster.add(cur)
                    for (j in groupItems.indices) {
                        if (!visited[j] && areDuplicates(cur, groupItems[j], subjectName)) {
                            visited[j] = true
                            queue.add(j)
                        }
                    }
                }
                val merged = mergeGroup(cluster)
                kept.add(merged)
                val originalWinner = cluster.first { it.id == merged.id }
                if (merged != originalWinner) {
                    updatedWinners.add(merged)
                }
                cluster.forEach { member ->
                    if (member.id != merged.id) {
                        removedIds.add(member.id)
                    }
                }
            }
        }

        return DeduplicationResult(
            kept = kept,
            removedIds = removedIds,
            updatedWinners = updatedWinners,
        )
    }

    private fun normalizeTokens(text: String): Set<String> {
        val cleaned = punctuationRegex.replace(text.trim().lowercase().replace('ё', 'е'), " ")
            .replace(whitespaceRegex, " ")
            .trim()
        if (cleaned.isEmpty()) return emptySet()
        return cleaned.split(' ').filter { it.isNotEmpty() }.toSet()
    }

    private fun titleQualityPenalty(title: String): Int {
        val clean = title.trim()
        val low = clean.lowercase()
        var penalty = 0
        if (inlineDateRegex.containsMatchIn(clean)) penalty += 30
        if (low.contains("по курсу") || low.contains("для не защищ")) penalty += 20
        if (clean.length < 10) penalty += 15
        if (clean.length > 52) penalty += (clean.length - 52)
        if (clean.length in 12..44) penalty -= 10
        return penalty
    }
}
