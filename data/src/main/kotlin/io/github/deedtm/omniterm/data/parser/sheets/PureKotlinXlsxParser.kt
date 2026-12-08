package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Lightweight pure-Kotlin XLSX parser (ZipInputStream + SAX) extracting worksheet tab names,
 * text values, static RGB background fills (xl/styles.xml), and conditional colorScale gradients.
 */
object PureKotlinXlsxParser {

    data class XlsxWorkbookResult(
        val tabNames: List<String>,
        val selectedTab: String,
        val sheetIdsByName: Map<String, String> = emptyMap(),
        val rows: List<List<String>>,
        val cellColors: List<List<String?>> = emptyList(),
        val sampleFormulasByCol: Map<Int, String> = emptyMap(),
    )

    private data class ParsedWorksheet(
        val rows: List<List<String>>,
        val colors: List<List<String?>>,
        val sampleFormulasByCol: Map<Int, String>,
    )

    data class MultiTabResult(
        val primary: XlsxWorkbookResult,
        val secondaryTabs: Map<String, Pair<List<List<String>>, List<List<String?>>>> = emptyMap(),
    )

    private data class SheetMeta(
        val name: String,
        val sheetId: String,
        val rId: String,
        val targetPath: String,
    )

    private data class StylesIndex(
        val styleIdToHex: Map<Int, String>,
    )

    private data class ColorScaleRule(
        val sqref: String,
        val colorsHex: List<String>,
        val cfvoValues: List<Pair<String, Double?>>,
    )

    fun parse(
        xlsxBytes: ByteArray,
        preferredTabName: String? = null,
    ): XlsxWorkbookResult = parseWithSecondaryTabs(
        xlsxBytes = xlsxBytes,
        preferredTabName = preferredTabName,
        maxSecondaryTabs = 0,
    ).primary

    /**
     * Unzips and parses sharedStrings/styles once, returning the primary sheet plus
     * up to [maxSecondaryTabs] additional sheets whose names pass [shouldParseSecondaryTab].
     */
    fun parseWithSecondaryTabs(
        xlsxBytes: ByteArray,
        preferredTabName: String? = null,
        maxSecondaryTabs: Int = 8,
        shouldParseSecondaryTab: (String) -> Boolean = { true },
    ): MultiTabResult {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            var totalRead = 0L
            while (entry != null) {
                val name = entry.name.trimStart('/')
                if (!entry.isDirectory &&
                    (name == "xl/workbook.xml" ||
                        name == "xl/_rels/workbook.xml.rels" ||
                        name == "xl/sharedStrings.xml" ||
                        name == "xl/styles.xml" ||
                        name.startsWith("xl/worksheets/sheet"))
                ) {
                    val bytes = zis.readBytes()
                    totalRead += bytes.size
                    if (totalRead > 32L * 1024L * 1024L) {
                        error("XLSX workbook exceeds 32 MB safety limit")
                    }
                    entries[name] = bytes
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rels = entries["xl/_rels/workbook.xml.rels"]?.let(::parseWorkbookRels) ?: emptyMap()
        val sheets = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it, rels) } ?: emptyList()
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings) ?: emptyList()
        val styles = entries["xl/styles.xml"]?.let(::parseStyles) ?: StylesIndex(emptyMap())

        val chosen = sheets.firstOrNull {
            preferredTabName != null && it.name.equals(preferredTabName, ignoreCase = true)
        } ?: sheets.firstOrNull()
            ?: SheetMeta("Sheet1", "1", "rId1", "xl/worksheets/sheet1.xml")

        val sheetBytes = entries[chosen.targetPath]
            ?: entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/sheet") }?.value

        val primaryParsed = if (sheetBytes != null) {
            parseWorksheetRowsColorsAndFormulas(sheetBytes, sharedStrings, styles)
        } else {
            ParsedWorksheet(emptyList(), emptyList(), emptyMap())
        }
        val rows = primaryParsed.rows
        val colors = primaryParsed.colors
        val formulas = primaryParsed.sampleFormulasByCol

        val secondary = linkedMapOf<String, Pair<List<List<String>>, List<List<String?>>>>()
        if (maxSecondaryTabs > 0 && sheets.size > 1) {
            for (meta in sheets) {
                if (secondary.size >= maxSecondaryTabs) break
                if (meta.name.equals(chosen.name, ignoreCase = true)) continue
                if (!shouldParseSecondaryTab(meta.name)) continue
                val extraBytes = entries[meta.targetPath] ?: continue
                val parsedExtra = parseWorksheetRowsColorsAndFormulas(extraBytes, sharedStrings, styles)
                if (parsedExtra.rows.isNotEmpty()) {
                    secondary[meta.name] = parsedExtra.rows to parsedExtra.colors
                }
            }
        }

        return MultiTabResult(
            primary = XlsxWorkbookResult(
                tabNames = sheets.map { it.name }.ifEmpty { listOf(chosen.name) },
                selectedTab = chosen.name,
                sheetIdsByName = sheets.associate { it.name to it.sheetId },
                rows = rows,
                cellColors = colors,
                sampleFormulasByCol = formulas,
            ),
            secondaryTabs = secondary,
        )
    }

    private fun parseWorkbookRels(bytes: ByteArray): Map<String, String> {
        val map = HashMap<String, String>()
        val sax = SAXParserFactory.newInstance().newSAXParser()
        sax.parse(
            ByteArrayInputStream(bytes),
            object : DefaultHandler() {
                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    val tag = qName?.substringAfter(':') ?: localName
                    if (tag == "Relationship" && attributes != null) {
                        val id = attributes.getValue("Id")
                        val target = attributes.getValue("Target")
                        if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                            val normalized = when {
                                target.startsWith("/") -> target.trimStart('/')
                                target.startsWith("xl/") -> target
                                else -> "xl/$target"
                            }
                            map[id] = normalized
                        }
                    }
                }
            },
        )
        return map
    }

    private fun parseWorkbookSheets(bytes: ByteArray, rels: Map<String, String>): List<SheetMeta> {
        val sheets = mutableListOf<SheetMeta>()
        val sax = SAXParserFactory.newInstance().newSAXParser()
        sax.parse(
            ByteArrayInputStream(bytes),
            object : DefaultHandler() {
                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    val tag = qName?.substringAfter(':') ?: localName
                    if (tag == "sheet" && attributes != null) {
                        val name = attributes.getValue("name") ?: return
                        val sheetId = attributes.getValue("sheetId") ?: (sheets.size + 1).toString()
                        val rId = attributes.getValue("r:id")
                            ?: attributes.getValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                            ?: "rId${sheets.size + 1}"
                        val path = rels[rId] ?: "xl/worksheets/sheet${sheets.size + 1}.xml"
                        sheets.add(SheetMeta(name = name, sheetId = sheetId, rId = rId, targetPath = path))
                    }
                }
            },
        )
        return sheets
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val sax = SAXParserFactory.newInstance().newSAXParser()
        sax.parse(
            ByteArrayInputStream(bytes),
            object : DefaultHandler() {
                private var inSi = false
                private var inText = false
                private val current = StringBuilder()

                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "si" -> {
                            inSi = true
                            current.setLength(0)
                        }
                        "t" -> if (inSi) inText = true
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inSi && inText) current.appendRange(ch, start, start + length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "t" -> inText = false
                        "si" -> {
                            result.add(current.toString())
                            inSi = false
                        }
                    }
                }
            },
        )
        return result
    }

    private fun parseStyles(bytes: ByteArray): StylesIndex {
        val fills = mutableListOf<String?>()
        val styleIdToHex = HashMap<Int, String>()
        val sax = SAXParserFactory.newInstance().newSAXParser()

        sax.parse(
            ByteArrayInputStream(bytes),
            object : DefaultHandler() {
                private var inFills = false
                private var inFill = false
                private var inCellXfs = false
                private var patternType: String? = null
                private var fgRgb: String? = null
                private var bgRgb: String? = null
                private var xfIndex = 0

                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "fills" -> inFills = true
                        "fill" -> if (inFills) {
                            inFill = true
                            patternType = null
                            fgRgb = null
                            bgRgb = null
                        }
                        "patternFill" -> if (inFill) {
                            patternType = attributes?.getValue("patternType")
                        }
                        "fgColor" -> if (inFill) {
                            fgRgb = attributes?.getValue("rgb")?.let(CellColorAnalyzer::normalizeHex)
                        }
                        "bgColor" -> if (inFill) {
                            bgRgb = attributes?.getValue("rgb")?.let(CellColorAnalyzer::normalizeHex)
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIndex = 0
                        }
                        "xf" -> if (inCellXfs && attributes != null) {
                            val fillId = attributes.getValue("fillId")?.toIntOrNull()
                            val hex = fillId?.let { fills.getOrNull(it) }
                            if (hex != null) {
                                styleIdToHex[xfIndex] = hex
                            }
                            xfIndex++
                        }
                    }
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "fill" -> if (inFill) {
                            val chosen = if (patternType == null || patternType == "none") {
                                null
                            } else {
                                (fgRgb ?: bgRgb)?.takeUnless { it == "#000000" || it == "#FFFFFF" }
                            }
                            fills.add(chosen)
                            inFill = false
                        }
                        "fills" -> inFills = false
                        "cellXfs" -> inCellXfs = false
                    }
                }
            },
        )
        return StylesIndex(styleIdToHex)
    }

    private fun parseWorksheetRowsColorsAndFormulas(
        bytes: ByteArray,
        sharedStrings: List<String>,
        styles: StylesIndex,
    ): ParsedWorksheet {
        val sparseValues = sortedMapOf<Int, MutableMap<Int, String>>()
        val sparseColors = sortedMapOf<Int, MutableMap<Int, String>>()
        val sampleFormulas = linkedMapOf<Int, String>()
        val colorScaleRules = mutableListOf<ColorScaleRule>()
        var maxCol = 0

        val sax = SAXParserFactory.newInstance().newSAXParser()
        sax.parse(
            ByteArrayInputStream(bytes),
            object : DefaultHandler() {
                private var currentRowIdx = 0
                private var currentColIdx = 0
                private var cellType: String? = null
                private var cellStyleId: Int? = null
                private var captureValue = false
                private var captureFormula = false
                private val valueBuf = StringBuilder()
                private val formulaBuf = StringBuilder()

                private var currentCfSqref: String? = null
                private var inColorScale = false
                private val cfColors = mutableListOf<String>()
                private val cfvos = mutableListOf<Pair<String, Double?>>()

                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "row" -> {
                            val rAttr = attributes?.getValue("r")?.toIntOrNull()
                            currentRowIdx = if (rAttr != null && rAttr > 0) rAttr - 1 else (sparseValues.lastKeyOrNull()?.plus(1) ?: 0)
                            sparseValues.getOrPut(currentRowIdx) { HashMap() }
                        }
                        "c" -> {
                            val ref = attributes?.getValue("r")
                            currentColIdx = if (!ref.isNullOrBlank()) columnRefToIndex(ref) else currentColIdx + 1
                            if (currentColIdx > maxCol) maxCol = currentColIdx
                            cellType = attributes?.getValue("t")
                            cellStyleId = attributes?.getValue("s")?.toIntOrNull()
                            valueBuf.setLength(0)
                            formulaBuf.setLength(0)

                            val staticHex = cellStyleId?.let { styles.styleIdToHex[it] }
                            if (staticHex != null) {
                                sparseColors.getOrPut(currentRowIdx) { HashMap() }[currentColIdx] = staticHex
                            }
                        }
                        "v", "t" -> {
                            captureValue = true
                            valueBuf.setLength(0)
                        }
                        "f" -> {
                            captureFormula = true
                            formulaBuf.setLength(0)
                        }
                        "conditionalFormatting" -> {
                            currentCfSqref = attributes?.getValue("sqref")
                        }
                        "colorScale" -> if (currentCfSqref != null) {
                            inColorScale = true
                            cfColors.clear()
                            cfvos.clear()
                        }
                        "cfvo" -> if (inColorScale && attributes != null) {
                            val type = attributes.getValue("type").orEmpty()
                            val v = attributes.getValue("val")?.replace(',', '.')?.toDoubleOrNull()
                            cfvos.add(type to v)
                        }
                        "color" -> if (inColorScale && attributes != null) {
                            attributes.getValue("rgb")?.let(CellColorAnalyzer::normalizeHex)?.let(cfColors::add)
                        }
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (captureValue) valueBuf.appendRange(ch, start, start + length)
                    if (captureFormula) formulaBuf.appendRange(ch, start, start + length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "v", "t" -> captureValue = false
                        "f" -> {
                            captureFormula = false
                            val f = formulaBuf.toString().trim()
                            if (f.isNotBlank() && currentColIdx !in sampleFormulas) {
                                sampleFormulas[currentColIdx] = f.take(180)
                            }
                        }
                        "c" -> {
                            val raw = valueBuf.toString()
                            val decoded = when (cellType) {
                                "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                else -> raw
                            }
                            if (decoded.isNotEmpty()) {
                                sparseValues.getOrPut(currentRowIdx) { HashMap() }[currentColIdx] = decoded
                            }
                            cellType = null
                            cellStyleId = null
                        }
                        "colorScale" -> if (inColorScale) {
                            val sqref = currentCfSqref
                            if (!sqref.isNullOrBlank() && cfColors.size >= 2) {
                                colorScaleRules.add(ColorScaleRule(sqref, cfColors.toList(), cfvos.toList()))
                            }
                            inColorScale = false
                        }
                        "conditionalFormatting" -> currentCfSqref = null
                    }
                }
            },
        )

        // Apply conditional colorScale rules for cells without static fills
        applyColorScaleRules(sparseValues, sparseColors, colorScaleRules)

        if (sparseValues.isEmpty()) return ParsedWorksheet(emptyList(), emptyList(), sampleFormulas)
        val lastRow = sparseValues.lastKey()
        val colCount = maxCol + 1

        val rowsOut = ArrayList<List<String>>(lastRow + 1)
        val colorsOut = ArrayList<List<String?>>(lastRow + 1)
        for (rIdx in 0..lastRow) {
            val rowMap = sparseValues[rIdx]
            val colMap = sparseColors[rIdx]
            val highestInRow = maxOf(
                (rowMap?.keys?.maxOrNull() ?: -1) + 1,
                (colMap?.keys?.maxOrNull() ?: -1) + 1,
            ).coerceIn(0, colCount)
            rowsOut.add(List(highestInRow) { cIdx -> rowMap?.get(cIdx).orEmpty() })
            colorsOut.add(List(highestInRow) { cIdx -> colMap?.get(cIdx) })
        }
        return ParsedWorksheet(rowsOut, colorsOut, sampleFormulas)
    }

    private fun applyColorScaleRules(
        sparseValues: Map<Int, Map<Int, String>>,
        sparseColors: MutableMap<Int, MutableMap<Int, String>>,
        rules: List<ColorScaleRule>,
    ) {
        if (rules.isEmpty()) return
        for (rule in rules) {
            val coords = mutableListOf<Triple<Int, Int, Double>>()
            val ranges = rule.sqref.split(' ').filter { it.isNotBlank() }
            for (range in ranges) {
                val bounds = parseSqrefRange(range) ?: continue
                for (r in bounds.r1..bounds.r2) {
                    val rowMap = sparseValues[r] ?: continue
                    for (c in bounds.c1..bounds.c2) {
                        val num = rowMap[c]?.replace(',', '.')?.toDoubleOrNull() ?: continue
                        coords.add(Triple(r, c, num))
                    }
                }
            }
            if (coords.isEmpty()) continue
            val minVal = rule.cfvoValues.firstOrNull { it.first == "num" }?.second ?: coords.minOf { it.third }
            val maxVal = rule.cfvoValues.lastOrNull { it.first == "num" }?.second ?: coords.maxOf { it.third }
            val span = (maxVal - minVal).takeIf { it > 0.0 } ?: continue

            for ((r, c, v) in coords) {
                val existing = sparseColors[r]?.get(c)
                if (existing != null) continue
                val frac = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
                val hex = CellColorAnalyzer.interpolateHex(rule.colorsHex, frac) ?: continue
                sparseColors.getOrPut(r) { HashMap() }[c] = hex
            }
        }
    }

    private data class CellRect(val r1: Int, val c1: Int, val r2: Int, val c2: Int)

    private fun parseSqrefRange(range: String): CellRect? {
        val parts = range.split(':')
        val start = parseCellCoord(parts[0]) ?: return null
        val end = if (parts.size > 1) parseCellCoord(parts[1]) ?: start else start
        return CellRect(
            r1 = minOf(start.first, end.first),
            c1 = minOf(start.second, end.second),
            r2 = maxOf(start.first, end.first),
            c2 = maxOf(start.second, end.second),
        )
    }

    private fun parseCellCoord(ref: String): Pair<Int, Int>? {
        val col = columnRefToIndex(ref)
        val digits = ref.dropWhile { it.isLetter() }.toIntOrNull() ?: return null
        if (digits <= 0) return null
        return (digits - 1) to col
    }

    private fun <K> java.util.SortedMap<K, *>.lastKeyOrNull(): K? =
        if (isEmpty()) null else lastKey()

    internal fun columnRefToIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }
}
