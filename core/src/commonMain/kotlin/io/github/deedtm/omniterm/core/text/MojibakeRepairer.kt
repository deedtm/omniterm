package io.github.deedtm.omniterm.core.text

/**
 * Repairs Russian cp1251 mojibake produced by legacy LaTeX/pdfTeX PDFs lacking ToUnicode CMaps
 * (e.g. "Ëèíåéíàÿ àëãåáðà" -> "Линейная алгебра"), while leaving valid UTF-8 text untouched.
 */
object MojibakeRepairer {

    // Pure-Kotlin Windows-1251 decoding table for bytes 0x80..0xFF (128 entries)
    private val cp1251HighChars: CharArray = charArrayOf(
        // 0x80..0x8F
        '\u0402', '\u0403', '\u201A', '\u0453', '\u201E', '\u2026', '\u2020', '\u2021',
        '\u20AC', '\u2030', '\u0409', '\u2039', '\u040A', '\u040C', '\u040B', '\u040F',
        // 0x90..0x9F
        '\u0452', '\u2018', '\u2019', '\u201C', '\u201D', '\u2022', '\u2013', '\u2014',
        '\uFFFD', '\u2122', '\u0459', '\u203A', '\u045A', '\u045C', '\u045B', '\u045F',
        // 0xA0..0xAF
        '\u00A0', '\u040E', '\u045E', '\u0408', '\u00A4', '\u0490', '\u00A6', '\u00A7',
        '\u0401', '\u00A9', '\u0404', '\u00AB', '\u00AC', '\u00AD', '\u00AE', '\u0407',
        // 0xB0..0xBF
        '\u00B0', '\u00B1', '\u0406', '\u0456', '\u0491', '\u00B5', '\u00B6', '\u00B7',
        '\u0451', '\u2116', '\u0454', '\u00BB', '\u0458', '\u0405', '\u0455', '\u0457',
        // 0xC0..0xDF (А..Я)
        '\u0410', '\u0411', '\u0412', '\u0413', '\u0414', '\u0415', '\u0416', '\u0417',
        '\u0418', '\u0419', '\u041A', '\u041B', '\u041C', '\u041D', '\u041E', '\u041F',
        '\u0420', '\u0421', '\u0422', '\u0423', '\u0424', '\u0425', '\u0426', '\u0427',
        '\u0428', '\u0429', '\u042A', '\u042B', '\u042C', '\u042D', '\u042E', '\u042F',
        // 0xE0..0xFF (а..я)
        '\u0430', '\u0431', '\u0432', '\u0433', '\u0434', '\u0435', '\u0436', '\u0437',
        '\u0438', '\u0439', '\u043A', '\u043B', '\u043C', '\u043D', '\u043E', '\u043F',
        '\u0440', '\u0441', '\u0442', '\u0443', '\u0444', '\u0445', '\u0446', '\u0447',
        '\u0448', '\u0449', '\u044A', '\u044B', '\u044C', '\u044D', '\u044E', '\u044F',
    )

    private fun decodeCp1251(bytes: List<Byte>, out: StringBuilder) {
        for (b in bytes) {
            val unsigned = b.toInt() and 0xFF
            if (unsigned < 0x80) {
                out.append(unsigned.toChar())
            } else {
                out.append(cp1251HighChars[unsigned - 0x80])
            }
        }
    }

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
                decodeCp1251(byteBuffer, out)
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
