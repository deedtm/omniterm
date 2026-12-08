package io.github.deedtm.omniterm.core.text

/**
 * Matches student full names across heterogeneous spreadsheets (3-word, 2-word, initials,
 * reversed first/last names, ё/е differences) and normalizes university group codes across
 * Latin/Cyrillic lookalike characters (e.g. "M9101" vs "М9101").
 */
object FuzzyNameMatcher {

    private val whitespaceRegex = Regex("\\s+")
    private val cleanPunctuationRegex = Regex("[^\\p{L}\\p{Nd}\\s]")

    private val cyrillicToLatinHomoglyphs = mapOf(
        'А' to 'A', 'В' to 'B', 'Е' to 'E', 'К' to 'K', 'М' to 'M',
        'Н' to 'H', 'О' to 'O', 'Р' to 'P', 'С' to 'C', 'Т' to 'T',
        'У' to 'Y', 'Х' to 'X',
    )

    fun normalizeName(input: String): String {
        val noYo = input.trim().lowercase().replace('ё', 'е')
        val stripped = cleanPunctuationRegex.replace(noYo, " ")
        return whitespaceRegex.replace(stripped, " ").trim()
    }

    fun normalizeGroupCode(groupCode: String): String {
        return buildString {
            for (ch in groupCode.trim().uppercase()) {
                if (ch.isWhitespace() || ch == '-' || ch == '_') continue
                append(cyrillicToLatinHomoglyphs[ch] ?: ch)
            }
        }
    }

    fun groupsMatch(first: String, second: String): Boolean {
        val a = normalizeGroupCode(first)
        val b = normalizeGroupCode(second)
        return a.isNotEmpty() && a == b
    }

    /**
     * Returns similarity score in [0.0, 1.0]. Values >= 0.82 indicate a confident match.
     */
    fun matchScore(queryFullName: String, candidateCell: String): Double {
        val queryTokens = tokenizeNormalized(queryFullName)
        val candTokens = tokenizeNormalized(candidateCell)
        if (queryTokens.isEmpty() || candTokens.isEmpty()) return 0.0

        if (queryTokens == candTokens) return 1.0

        val qSet = queryTokens.toSet()
        val cSet = candTokens.toSet()

        // Same words in different order (e.g. "Иван Иванов" vs "Иванов Иван")
        if (qSet == cSet && qSet.size >= 2) return 0.96

        // 3-word query vs 2-word candidate ("Иванов Иван Иванович" vs "Иванов Иван") or vice versa
        if (queryTokens.size >= 2 && candTokens.size >= 2) {
            if (candTokens.size == 2 && qSet.containsAll(cSet)) {
                return 0.92
            }
            if (queryTokens.size == 2 && cSet.containsAll(qSet)) {
                return 0.92
            }
            // Reject conflicting 3rd word (same surname + first name, different patronymic)
            if (queryTokens.size >= 3 && candTokens.size >= 3) {
                val overlap = qSet.intersect(cSet).size
                if (overlap < 3) {
                    // Unless initials match below
                    if (!matchesWithInitials(queryTokens, candTokens)) return 0.0
                }
            }
        }

        if (matchesWithInitials(queryTokens, candTokens) || matchesWithInitials(candTokens, queryTokens)) {
            return 0.85
        }

        // Handle glued initials like "И.О." tokenized into "и о" or "ио"
        if (matchesGluedInitials(queryTokens, candidateCell)) {
            return 0.84
        }

        return 0.0
    }

    private fun tokenizeNormalized(text: String): List<String> {
        val norm = normalizeName(text)
        if (norm.isEmpty()) return emptyList()
        return norm.split(' ').filter { it.isNotBlank() }
    }

    private fun matchesWithInitials(fullTokens: List<String>, maybeInitialTokens: List<String>): Boolean {
        if (fullTokens.size < 2 || maybeInitialTokens.size < 2) return false
        val fullLast = fullTokens[0]
        val candLast = maybeInitialTokens[0]
        if (fullLast != candLast) return false

        val fullRest = fullTokens.drop(1)
        val candRest = maybeInitialTokens.drop(1)
        if (candRest.any { it.length == 1 }) {
            // Every single-letter initial must match the corresponding token start in order
            for (i in candRest.indices) {
                if (i >= fullRest.size) return false
                val c = candRest[i]
                val f = fullRest[i]
                if (c.length == 1) {
                    if (!f.startsWith(c)) return false
                } else if (c != f) {
                    return false
                }
            }
            return true
        }
        return false
    }

    private fun matchesGluedInitials(fullTokens: List<String>, rawCandidate: String): Boolean {
        if (fullTokens.size < 2) return false
        val cleaned = rawCandidate.trim().lowercase().replace('ё', 'е')
        val parts = cleaned.split(whitespaceRegex).filter { it.isNotBlank() }
        if (parts.size != 2) return false
        val last = cleanPunctuationRegex.replace(parts[0], "")
        val initials = cleanPunctuationRegex.replace(parts[1], "")
        if (last != fullTokens[0]) return false
        if (initials.length == 2 && fullTokens.size >= 3) {
            return fullTokens[1].startsWith(initials[0]) && fullTokens[2].startsWith(initials[1])
        }
        return false
    }
}
