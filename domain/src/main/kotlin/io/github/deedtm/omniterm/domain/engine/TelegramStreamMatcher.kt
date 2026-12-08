package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramChatStream

/**
 * Deterministically matches Telegram chats & forum topics inside the study folder
 * to the student's subjects using normalized token overlap, substrings, and common
 * academic abbreviations, while always preserving explicit user overrides.
 */
object TelegramStreamMatcher {

    private val synonymGroups: List<List<String>> = listOf(
        listOf("матан", "матанализ", "математический анализ", "анализ", "calculus"),
        listOf("линал", "линейная алгебра", "алгебра", "алгем", "аналитическая геометрия", "linalg"),
        listOf("дискретка", "дискретная математика", "дискр", "дм", "discrete"),
        listOf("алгосы", "алгоритмы", "аисд", "структуры данных", "algorithms"),
        listOf("прога", "программирование", "введение в программирование", "java", "c++", "python", "programming"),
        listOf("англ", "английский", "english", "иностранный язык"),
        listOf("физика", "физ", "physics"),
        listOf("физра", "физкультура", "физическая культура", "спорт", "pe"),
        listOf("история", "ист", "history"),
        listOf("архитектура", "арх", "эвм", "асм", "assembly"),
        listOf("ос", "операционные системы", "linux", "os"),
        listOf("бд", "базы данных", "sql", "databases"),
        listOf("теорвер", "теория вероятностей", "матстат", "вероятность", "probability"),
        listOf("диффуры", "дифференциальные уравнения", "оду"),
        listOf("сети", "компьютерные сети", "networks"),
        listOf("философия", "фил", "philosophy"),
        listOf("экономика", "экон", "economics"),
        listOf("бжд", "безопасность жизнедеятельности"),
    )

    private val stopTokens = setOf(
        "чат", "флуд", "канал", "группа", "поток", "курс", "семестр", "весна", "осень",
        "общий", "общая", "общее", "вопросы", "обсуждение", "новости", "инфо", "2024", "2025", "2026", "2027",
    )

    fun autoBind(
        streams: List<TelegramChatStream>,
        subjects: List<Subject>,
        existingBindings: Map<String, String>,
    ): Map<String, String> {
        if (subjects.isEmpty()) return existingBindings
        val result = existingBindings.toMutableMap()
        for (stream in streams) {
            if (result.containsKey(stream.streamKey)) continue
            val matched = matchSingle(stream, subjects)
            if (matched != null) {
                result[stream.streamKey] = matched.id
            }
        }
        return result
    }

    fun matchSingle(stream: TelegramChatStream, subjects: List<Subject>): Subject? {
        if (subjects.isEmpty()) return null
        val primaryText = stream.topicTitle?.takeIf { it.isNotBlank() } ?: stream.chatTitle
        val combinedText = if (!stream.topicTitle.isNullOrBlank()) {
            "${stream.topicTitle} ${stream.chatTitle}"
        } else {
            stream.chatTitle
        }

        val primaryScore = bestMatch(primaryText, subjects)
        if (primaryScore != null && primaryScore.second >= 3) {
            return primaryScore.first
        }
        val combinedScore = bestMatch(combinedText, subjects)
        return combinedScore?.takeIf { it.second >= 3 }?.first
    }

    private fun bestMatch(rawLabel: String, subjects: List<Subject>): Pair<Subject, Int>? {
        val normLabel = normalize(rawLabel)
        if (normLabel.isBlank()) return null
        val labelTokens = tokenize(normLabel)

        var bestSubject: Subject? = null
        var bestScore = 0
        var tie = false

        for (subj in subjects) {
            val normSubj = normalize(subj.name)
            if (normSubj.isBlank()) continue
            val subjTokens = tokenize(normSubj)
            var score = 0

            if (normLabel == normSubj) {
                score += 10
            } else if (normSubj.length >= 4 && normLabel.contains(normSubj)) {
                score += 7
            } else if (normLabel.length >= 4 && normSubj.contains(normLabel)) {
                score += 6
            }

            for (lt in labelTokens) {
                for (st in subjTokens) {
                    if (lt == st) {
                        score += if (lt.length >= 4) 5 else 3
                    } else if (lt.length >= 4 && st.length >= 4 && commonPrefixLen(lt, st) >= 4) {
                        score += 4
                    }
                }
            }

            for (group in synonymGroups) {
                val labelHit = group.any { alias -> matchesAlias(normLabel, labelTokens, alias) }
                val subjHit = group.any { alias -> matchesAlias(normSubj, subjTokens, alias) }
                if (labelHit && subjHit) {
                    score += 6
                    break
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestSubject = subj
                tie = false
            } else if (score > 0 && score == bestScore) {
                tie = true
            }
        }

        if (bestSubject == null || bestScore <= 0 || tie) return null
        return bestSubject to bestScore
    }

    private fun matchesAlias(normText: String, tokens: Set<String>, alias: String): Boolean {
        val normAlias = normalize(alias)
        return if (' ' in normAlias) {
            normText.contains(normAlias)
        } else if (normAlias.length <= 3) {
            normAlias in tokens
        } else {
            tokens.any { it == normAlias || it.startsWith(normAlias) || (normAlias.startsWith(it) && it.length >= 4) }
        }
    }

    private fun normalize(raw: String): String {
        return raw.lowercase()
            .replace('ё', 'е')
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun tokenize(norm: String): Set<String> {
        return norm.split(' ')
            .filter { it.length >= 2 && it !in stopTokens }
            .toSet()
    }

    private fun commonPrefixLen(a: String, b: String): Int {
        val limit = minOf(a.length, b.length)
        var i = 0
        while (i < limit && a[i] == b[i]) i++
        return i
    }
}
