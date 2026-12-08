package io.github.deedtm.omniterm.core.privacy

import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher

/**
 * Strips personally identifiable information (user name, group code, and peer names)
 * before sending any context to external LLM APIs.
 */
object PromptAnonymizer {

    const val TARGET_STUDENT_TOKEN = "TARGET_STUDENT"
    const val TARGET_GROUP_TOKEN = "TARGET_GROUP"

    data class AnonymizedSampleTable(
        val headers: List<String>,
        val rows: List<List<String>>,
    )

    fun anonymizeText(
        text: String,
        userFullName: String,
        userGroupCode: String,
        peerNames: List<String> = emptyList(),
    ): String {
        var result = text
        if (userGroupCode.isNotBlank()) {
            val normGroup = FuzzyNameMatcher.normalizeGroupCode(userGroupCode)
            val variants = linkedSetOf(
                userGroupCode.trim(),
                normGroup,
                userGroupCode.trim().replace('M', 'М').replace('m', 'м'),
                userGroupCode.trim().replace('М', 'M').replace('м', 'm'),
            ).filter { it.length >= 2 }
            for (v in variants) {
                result = result.replace(v, TARGET_GROUP_TOKEN, ignoreCase = true)
            }
        }

        if (userFullName.isNotBlank()) {
            val nameTokens = userFullName.trim().split(Regex("\\s+")).filter { it.length >= 2 }
            val variants = linkedSetOf<String>()
            variants.add(userFullName.trim())
            if (nameTokens.size >= 2) {
                variants.add("${nameTokens[0]} ${nameTokens[1]}")
                variants.add("${nameTokens[1]} ${nameTokens[0]}")
                variants.add("${nameTokens[0]} ${nameTokens[1].first()}.")
            }
            if (nameTokens.size >= 3) {
                variants.add("${nameTokens[0]} ${nameTokens[1].first()}.${nameTokens[2].first()}.")
            }
            for (v in variants.sortedByDescending { it.length }) {
                result = replaceWithYoInsensitive(result, v, TARGET_STUDENT_TOKEN)
            }
        }

        peerNames.forEachIndexed { index, peer ->
            val trimmed = peer.trim()
            if (trimmed.length >= 3 && FuzzyNameMatcher.matchScore(userFullName, trimmed) < 0.8) {
                result = replaceWithYoInsensitive(result, trimmed, "PEER_${index + 1}")
            }
        }

        return result
    }

    /**
     * Anonymizes sample table rows used for one-time SheetSchemaMapping LLM inference.
     */
    fun anonymizeSampleRows(
        headers: List<String>,
        targetRow: List<String>?,
        peerRows: List<List<String>>,
        userFullName: String,
        userGroupCode: String,
        candidateNameColumn: Int?,
        candidateGroupColumn: Int?,
    ): AnonymizedSampleTable {
        val maskedHeaders = headers.map { anonymizeText(it, userFullName, userGroupCode) }
        val maskedRows = mutableListOf<List<String>>()

        if (targetRow != null) {
            maskedRows.add(
                maskRow(
                    row = targetRow,
                    studentAlias = TARGET_STUDENT_TOKEN,
                    userFullName = userFullName,
                    userGroupCode = userGroupCode,
                    candidateNameColumn = candidateNameColumn,
                    candidateGroupColumn = candidateGroupColumn,
                ),
            )
        }

        peerRows.forEachIndexed { index, peerRow ->
            maskedRows.add(
                maskRow(
                    row = peerRow,
                    studentAlias = "PEER_${index + 1}",
                    userFullName = userFullName,
                    userGroupCode = userGroupCode,
                    candidateNameColumn = candidateNameColumn,
                    candidateGroupColumn = candidateGroupColumn,
                ),
            )
        }

        return AnonymizedSampleTable(headers = maskedHeaders, rows = maskedRows)
    }

    private fun maskRow(
        row: List<String>,
        studentAlias: String,
        userFullName: String,
        userGroupCode: String,
        candidateNameColumn: Int?,
        candidateGroupColumn: Int?,
    ): List<String> {
        return row.mapIndexed { idx, cell ->
            when {
                idx == candidateNameColumn && cell.isNotBlank() -> studentAlias
                idx == candidateGroupColumn && cell.isNotBlank() -> TARGET_GROUP_TOKEN
                else -> anonymizeText(cell, userFullName, userGroupCode)
            }
        }
    }

    private fun replaceWithYoInsensitive(source: String, target: String, replacement: String): String {
        if (target.isBlank()) return source
        // Build regex treating е/ё identically
        val pattern = buildString {
            for (ch in target) {
                when (ch.lowercaseChar()) {
                    'е', 'ё' -> append("[еёЕЁ]")
                    else -> append(Regex.escape(ch.toString()))
                }
            }
        }
        return Regex(pattern, RegexOption.IGNORE_CASE).replace(source, replacement)
    }
}
