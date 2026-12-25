package io.github.deedtm.omniterm.core.text

/**
 * Pure-Kotlin Excel/Google Sheets column-letter and A1 cell coordinate converter.
 * All rowIndex and colIndex values in this utility are 0-based.
 */
object SheetCoordUtils {

    private val a1Regex = Regex("""^\$?([A-Za-z]{1,3})\$?(\d{1,6})$""")

    fun indexToColLetters(index: Int): String {
        if (index < 0) return ""
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    fun colLettersToIndex(letters: String): Int? {
        val clean = letters.trim().uppercase()
        if (clean.isEmpty() || clean.length > 3 || clean.any { it !in 'A'..'Z' }) return null
        var acc = 0
        for (ch in clean) {
            acc = acc * 26 + (ch - 'A' + 1)
        }
        return acc - 1
    }

    fun formatA1(rowIndex: Int, colIndex: Int): String {
        if (rowIndex < 0 || colIndex < 0) return ""
        val colLetters = indexToColLetters(colIndex)
        return if (colLetters.isEmpty()) "" else "$colLetters${rowIndex + 1}"
    }

    /**
     * Parses an Excel A1 reference such as "DR7", "$DS$7", or "b3" into 0-based (rowIndex, colIndex).
     */
    fun parseA1(raw: String): Pair<Int, Int>? {
        val match = a1Regex.matchEntire(raw.trim()) ?: return null
        val colIdx = colLettersToIndex(match.groupValues[1]) ?: return null
        val excelRow = match.groupValues[2].toIntOrNull() ?: return null
        if (excelRow <= 0) return null
        return (excelRow - 1) to colIdx
    }
}
