package io.github.deedtm.omniterm.core.text

/**
 * Strips volatile timestamp/update-metadata cells and lines (e.g. "Обновлено: 2026-30-11 13:38")
 * before computing structural fingerprints or canonical change hashes, preventing spurious
 * LLM re-normalization when no real grades or rules changed.
 */
object VolatileCellFilter {

    private val updatedPrefixRegex = Regex(
        """^(?:обновлено|updated|last\s+updated|дата\s+обновления|актуально\s+на)\s*:?.*$""",
        RegexOption.IGNORE_CASE,
    )

    private val standaloneTimestampRegex = Regex(
        """^\d{2,4}[-./]\d{2}[-./]\d{2,4}(?:[T\s]+\d{2}:\d{2}(?::\d{2})?(?:Z|[+-]\d{2}:?\d{2})?)?$""",
    )

    fun isVolatileMetadataCell(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return updatedPrefixRegex.matches(trimmed) || standaloneTimestampRegex.matches(trimmed)
    }

    fun stripVolatileCells(row: List<String>): List<String> {
        return row.map { cell -> if (isVolatileMetadataCell(cell)) "" else cell }
    }

    fun stripVolatileLines(text: String): String {
        if (text.isBlank()) return text
        return text.lines()
            .filterNot { isVolatileMetadataCell(it) }
            .joinToString("\n")
    }
}
