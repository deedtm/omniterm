package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry

/**
 * Zero-token deterministic consolidation & superseding engine for [SubjectMemoryEntry].
 * Eliminates duplicate/contradictory "prepare for midterm" + "midterm done" piles
 * even when local models omit explicit `replacesMemoryIds`.
 */
object MemoryConsolidator {

    private val stopWords = setOf(
        "и", "в", "на", "по", "с", "к", "о", "от", "за", "из", "для", "не", "что", "как", "это",
        "уже", "еще", "ещё", "надо", "нужно", "сдал", "сдала", "сдать", "закрыл", "закрыла",
        "написал", "написала", "получил", "получила", "готовиться", "подготовка", "повторить",
        "the", "and", "for", "with", "from", "to", "of", "in", "on", "at", "done", "prep",
    )

    private val canonicalPrefixRules = listOf(
        Regex("""(?:дз|dz|hw|домашн\w*)\s*[-#№_]?\s*(\d+)""", RegexOption.IGNORE_CASE) to "hw",
        Regex("""(?:лаб|лр|lab)\w*\s*[-#№_]?\s*(\d+)""", RegexOption.IGNORE_CASE) to "lab",
        Regex("""(?:кр|к/р|kr|контрольн\w*|test|quiz)\s*[-#№_]?\s*(\d+)""", RegexOption.IGNORE_CASE) to "kr",
        Regex("""(?:пр|pr|практик\w*)\s*[-#№_]?\s*(\d+)""", RegexOption.IGNORE_CASE) to "pr",
        Regex("""(?:мидтерм|рубежк\w*|rk|рк|midterm)\s*[-#№_]?\s*(\d*)""", RegexOption.IGNORE_CASE) to "midterm",
        Regex("""(?:коллоквиум|коллок|colloq)\s*[-#№_]?\s*(\d*)""", RegexOption.IGNORE_CASE) to "colloq",
        Regex("""(?:проект|курсов\w*|project)\s*[-#№_]?\s*(\d*)""", RegexOption.IGNORE_CASE) to "project",
        Regex("""(?:защит\w*|defense)""", RegexOption.IGNORE_CASE) to "defense",
        Regex("""(?:экзамен|экз\b|exam)""", RegexOption.IGNORE_CASE) to "exam",
        Regex("""(?:зачёт|зачет|автомат|credit)""", RegexOption.IGNORE_CASE) to "credit",
    )

    fun canonicalizeTopicKey(rawTopicKey: String, title: String, category: MemoryCategory): String {
        val candidate = rawTopicKey.trim().lowercase()
        if (candidate.isNotEmpty()) {
            for ((regex, prefix) in canonicalPrefixRules) {
                val match = regex.find(candidate) ?: continue
                val number = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
                if (number != null) return "${prefix}_$number"
            }
            val cleaned = candidate
                .replace(Regex("[^a-zа-яё0-9_]+"), "_")
                .trim('_')
                .take(48)
            if (cleaned.isNotEmpty()) return cleaned
        }
        return normalizeTopicKey(title, category)
    }

    fun normalizeTopicKey(rawTitle: String, category: MemoryCategory): String {
        val text = rawTitle.trim().lowercase()
        if (text.isEmpty()) return "${category.name.lowercase()}_general"

        for ((regex, prefix) in canonicalPrefixRules) {
            val match = regex.find(text) ?: continue
            val number = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() }
            return if (number != null) "${prefix}_$number" else prefix
        }

        val tokens = tokenize(text).sorted().take(3)
        return if (tokens.isEmpty()) {
            "${category.name.lowercase()}_note"
        } else {
            tokens.joinToString("_").take(48)
        }
    }

    fun findSupersededIds(
        incoming: SubjectMemoryEntry,
        existingActive: List<SubjectMemoryEntry>,
        explicitReplacesIds: List<String> = emptyList(),
    ): List<String> {
        val candidates = existingActive.filter {
            it.id != incoming.id &&
                it.status == MemoryStatus.ACTIVE &&
                it.subjectId == incoming.subjectId
        }
        if (candidates.isEmpty()) return emptyList()

        val result = linkedSetOf<String>()
        val explicitSet = explicitReplacesIds.toSet()
        candidates.filter { it.id in explicitSet }.forEach { result.add(it.id) }

        val incomingKey = incoming.topicKey.ifBlank { normalizeTopicKey(incoming.title, incoming.category) }
        val incomingTokens = tokenize(incoming.title)
        val isStructuredTaskKey = canonicalPrefixRules.any { (_, prefix) ->
            incomingKey == prefix || incomingKey.startsWith("${prefix}_")
        }

        candidates.forEach { existing ->
            if (existing.id in result) return@forEach
            if (existing.pinned) return@forEach
            val existingKey = existing.topicKey.ifBlank { normalizeTopicKey(existing.title, existing.category) }

            val sameTopic = incomingKey.isNotBlank() && incomingKey == existingKey &&
                (incoming.category != MemoryCategory.REFERENCE || existing.category == MemoryCategory.REFERENCE)
            if (sameTopic && (isStructuredTaskKey || incoming.category == existing.category)) {
                result.add(existing.id)
                return@forEach
            }

            if (incoming.category == MemoryCategory.RESULT_OVERRIDE &&
                existing.category == MemoryCategory.LIVE_STATUS &&
                jaccard(incomingTokens, tokenize(existing.title)) >= 0.45f
            ) {
                result.add(existing.id)
                return@forEach
            }

            if (incoming.category == existing.category &&
                jaccard(incomingTokens, tokenize(existing.title)) >= 0.55f
            ) {
                result.add(existing.id)
            }
        }
        return result.toList()
    }

    fun findMatchingEntriesForCompletedTask(
        taskTitle: String,
        activeEntries: List<SubjectMemoryEntry>,
    ): List<String> {
        val taskKey = normalizeTopicKey(taskTitle, MemoryCategory.LIVE_STATUS)
        val taskTokens = tokenize(taskTitle)
        val isStructured = canonicalPrefixRules.any { (_, prefix) ->
            taskKey == prefix || taskKey.startsWith("${prefix}_")
        }

        return activeEntries.filter { entry ->
            if (entry.status != MemoryStatus.ACTIVE || entry.pinned) return@filter false
            if (entry.category != MemoryCategory.LIVE_STATUS && entry.category != MemoryCategory.RESULT_OVERRIDE) {
                return@filter false
            }
            val entryKey = entry.topicKey.ifBlank { normalizeTopicKey(entry.title, entry.category) }
            if (isStructured && entryKey == taskKey) return@filter true
            jaccard(taskTokens, tokenize(entry.title)) >= 0.50f
        }.map { it.id }
    }

    fun findAutoResolvedScoreOverrides(
        activeEntries: List<SubjectMemoryEntry>,
        sheetUpdatedAtEpochMs: Long,
        scoreImproved: Boolean,
    ): List<String> {
        if (!scoreImproved) return emptyList()
        return activeEntries.filter { entry ->
            entry.status == MemoryStatus.ACTIVE &&
                !entry.pinned &&
                entry.category == MemoryCategory.RESULT_OVERRIDE &&
                entry.observedAtEpochMs > 0L &&
                sheetUpdatedAtEpochMs > entry.observedAtEpochMs + 3_600_000L
        }.map { it.id }
    }

    private fun tokenize(text: String): Set<String> {
        return text.lowercase()
            .replace(Regex("[^a-zа-яё0-9]+"), " ")
            .split(' ')
            .map { it.trim() }
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.count { it in b }
        if (intersection == 0) return 0f
        val union = (a.size + b.size - intersection).coerceAtLeast(1)
        return intersection.toFloat() / union.toFloat()
    }
}
