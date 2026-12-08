package io.github.deedtm.omniterm.core.text

import java.nio.charset.Charset

/**
 * Repairs Russian cp1251 mojibake produced by legacy LaTeX/pdfTeX PDFs lacking ToUnicode CMaps
 * (e.g. "Ëèíåéíàÿ àëãåáðà" -> "Линейная алгебра"), while leaving valid UTF-8 text untouched.
 */
object MojibakeRepairer {

    private val cp1251: Charset = Charset.forName("windows-1251")

    // Characters 0x80..0x9F in windows-1252 sometimes appear instead of raw U+0080..U+009F
    private val cp1252ToByte: Map<Char, Byte> = mapOf(
        '\u20AC' to 0x80.toByte(),
        '\u201A' to 0x82.toByte(),
        '\u0192' to 0x83.toByte(),
        '\u201E' to 0x84.toByte(),
        '\u2026' to 0x85.toByte(),
        '\u2020' to 0x86.toByte(),
        '\u2021' to 0x87.toByte(),
        '\u02C6' to 0x88.toByte(),
        '\u2030' to 0x89.toByte(),
        '\u0160' to 0x8A.toByte(),
        '\u2039' to 0x8B.toByte(),
        '\u0152' to 0x8C.toByte(),
        '\u017D' to 0x8E.toByte(),
        '\u2018' to 0x91.toByte(),
        '\u2019' to 0x92.toByte(),
        '\u201C' to 0x93.toByte(),
        '\u201D' to 0x94.toByte(),
        '\u2022' to 0x95.toByte(),
        '\u2013' to 0x96.toByte(),
        '\u2014' to 0x97.toByte(),
        '\u02DC' to 0x98.toByte(),
        '\u2122' to 0x99.toByte(),
        '\u0161' to 0x9A.toByte(),
        '\u203A' to 0x9B.toByte(),
        '\u0153' to 0x9C.toByte(),
        '\u017E' to 0x9E.toByte(),
        '\u0178' to 0x9F.toByte(),
    )

    fun repairIfNeeded(text: String): String {
        if (text.isEmpty()) return text

        var latin1SuppCount = 0
        var cyrillicCount = 0
        for (ch in text) {
            when {
                ch in '\u00C0'..'\u00FF' || ch == '\u00A8' || ch == '\u00B8' -> latin1SuppCount++
                ch in '\u0400'..'\u04FF' -> cyrillicCount++
            }
        }

        if (latin1SuppCount < 6 || latin1SuppCount <= cyrillicCount * 2) {
            return text
        }

        // Convert runs of single-byte-mappable characters while preserving high Unicode (math symbols, etc.)
        val out = StringBuilder(text.length)
        val byteBuffer = ArrayList<Byte>(64)

        fun flushBytes() {
            if (byteBuffer.isNotEmpty()) {
                val arr = ByteArray(byteBuffer.size) { byteBuffer[it] }
                out.append(String(arr, cp1251))
                byteBuffer.clear()
            }
        }

        for (ch in text) {
            val mappedByte = when {
                ch.code in 0x00..0xFF -> ch.code.toByte()
                cp1252ToByte.containsKey(ch) -> cp1252ToByte.getValue(ch)
                else -> null
            }
            if (mappedByte != null) {
                byteBuffer.add(mappedByte)
            } else {
                flushBytes()
                out.append(ch)
            }
        }
        flushBytes()

        val candidate = out.toString()
        val repairedCyrillic = candidate.count { it in '\u0400'..'\u04FF' }
        return if (repairedCyrillic > cyrillicCount + latin1SuppCount / 2) {
            candidate
        } else {
            text
        }
    }
}
