package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.data.parser.XmlStreamParser
import io.github.deedtm.omniterm.data.platform.unzipMatchingEntries

/**
 * Lightweight pure-Kotlin XLSX parser (KMP commonMain) extracting worksheet tab names,
 * text values, static RGB background fills (xl/styles.xml), and conditional colorScale gradients.
 */
object PureKotlinXlsxParser {

    private const val MAX_SAFE_ROWS = 50_000
    private const val MAX_SAFE_COLS = 2_000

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
        val entries = unzipMatchingEntries(
            zipBytes = xlsxBytes,
            maxTotalBytes = 32L * 1024L * 1024L,
            filter = { name ->
                name == "xl/workbook.xml" ||
                    name == "xl/_rels/workbook.xml.rels" ||
                    name == "xl/sharedStrings.xml" ||
                    name == "xl/styles.xml" ||
                    (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && !name.contains(".."))
            },
        )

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
        XmlStreamParser.parse(
            bytes,
            object : XmlStreamParser.Handler {
                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    if (localName == "Relationship") {
                        val id = attributes["Id"]
                        val target = attributes["Target"]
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
        XmlStreamParser.parse(
            bytes,
            object : XmlStreamParser.Handler {
                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    if (localName == "sheet") {
                        val name = attributes["name"] ?: return
                        val sheetId = attributes["sheetId"] ?: (sheets.size + 1).toString()
                        val rId = attributes["r:id"]
                            ?: attributes.entries.firstOrNull { it.key.endsWith(":id") }?.value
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
        XmlStreamParser.parse(
            bytes,
            object : XmlStreamParser.Handler {
                private var inSi = false
                private var inText = false
                private var inPhonetic = false
                private val current = StringBuilder()

                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    when (localName) {
                        "si" -> {
                            inSi = true
                            inPhonetic = false
                            current.clear()
                        }
                        "rPh" -> if (inSi) inPhonetic = true
                        "t" -> if (inSi && !inPhonetic) inText = true
                    }
                }

                override fun onCharacters(text: String) {
                    if (inSi && inText) current.append(text)
                }

                override fun onEndElement(localName: String, rawName: String) {
                    when (localName) {
                        "t" -> inText = false
                        "rPh" -> inPhonetic = false
                        "si" -> {
                            result.add(current.toString())
                            inSi = false
                            inPhonetic = false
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

        XmlStreamParser.parse(
            bytes,
            object : XmlStreamParser.Handler {
                private var inFills = false
                private var inFill = false
                private var inCellXfs = false
                private var patternType: String? = null
                private var fgRgb: String? = null
                private var bgRgb: String? = null
                private var xfIndex = 0

                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    when (localName) {
                        "fills" -> inFills = true
                        "fill" -> if (inFills) {
                            inFill = true
                            patternType = null
                            fgRgb = null
                            bgRgb = null
                        }
                        "patternFill" -> if (inFill) {
                            patternType = attributes["patternType"]
                        }
                        "fgColor" -> if (inFill) {
                            fgRgb = attributes["rgb"]?.let(CellColorAnalyzer::normalizeHex)
                        }
                        "bgColor" -> if (inFill) {
                            bgRgb = attributes["rgb"]?.let(CellColorAnalyzer::normalizeHex)
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIndex = 0
                        }
                        "xf" -> if (inCellXfs) {
                            val fillId = attributes["fillId"]?.toIntOrNull()
                            val hex = fillId?.let { fills.getOrNull(it) }
                            if (hex != null) {
                                styleIdToHex[xfIndex] = hex
                            }
                            xfIndex++
                        }
                    }
                }

                override fun onEndElement(localName: String, rawName: String) {
                    when (localName) {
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
        val sparseValues = HashMap<Int, MutableMap<Int, String>>()
        val sparseColors = HashMap<Int, MutableMap<Int, String>>()
        val sampleFormulas = linkedMapOf<Int, String>()
        val colorScaleRules = mutableListOf<ColorScaleRule>()
        var maxRow = -1
        var maxCol = 0

        XmlStreamParser.parse(
            bytes,
            object : XmlStreamParser.Handler {
                private var currentRowIdx = 0
                private var currentColIdx = -1
                private var cellType: String? = null
                private var cellStyleId: Int? = null
                private var captureValue = false
                private var captureFormula = false
                private var inPhonetic = false
                private val valueBuf = StringBuilder()
                private val formulaBuf = StringBuilder()

                private var currentCfSqref: String? = null
                private var inColorScale = false
                private val cfColors = mutableListOf<String>()
                private val cfvos = mutableListOf<Pair<String, Double?>>()

                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    when (localName) {
                        "row" -> {
                            val rAttr = attributes["r"]?.toIntOrNull()
                            val rawIdx = if (rAttr != null && rAttr > 0) rAttr - 1 else (maxRow + 1)
                            currentRowIdx = rawIdx.coerceIn(0, MAX_SAFE_ROWS - 1)
                            currentColIdx = -1
                            if (currentRowIdx > maxRow) maxRow = currentRowIdx
                            sparseValues.getOrPut(currentRowIdx) { HashMap() }
                        }
                        "c" -> {
                            val ref = attributes["r"]
                            val rawCol = if (!ref.isNullOrBlank()) columnRefToIndex(ref) else currentColIdx + 1
                            currentColIdx = rawCol.coerceIn(0, MAX_SAFE_COLS - 1)
                            if (currentColIdx > maxCol) maxCol = currentColIdx
                            cellType = attributes["t"]
                            cellStyleId = attributes["s"]?.toIntOrNull()
                            inPhonetic = false
                            valueBuf.clear()
                            formulaBuf.clear()

                            val staticHex = cellStyleId?.let { styles.styleIdToHex[it] }
                            if (staticHex != null) {
                                sparseColors.getOrPut(currentRowIdx) { HashMap() }[currentColIdx] = staticHex
                            }
                        }
                        "rPh" -> inPhonetic = true
                        "v" -> {
                            captureValue = true
                            valueBuf.clear()
                        }
                        "t" -> if (!inPhonetic) {
                            captureValue = true
                        }
                        "f" -> {
                            captureFormula = true
                            formulaBuf.clear()
                        }
                        "conditionalFormatting" -> {
                            currentCfSqref = attributes["sqref"]
                        }
                        "colorScale" -> if (currentCfSqref != null) {
                            inColorScale = true
                            cfColors.clear()
                            cfvos.clear()
                        }
                        "cfvo" -> if (inColorScale) {
                            val type = attributes["type"].orEmpty()
                            val v = attributes["val"]?.replace(',', '.')?.toDoubleOrNull()
                            cfvos.add(type to v)
                        }
                        "color" -> if (inColorScale) {
                            attributes["rgb"]?.let(CellColorAnalyzer::normalizeHex)?.let(cfColors::add)
                        }
                    }
                }

                override fun onCharacters(text: String) {
                    if (captureValue) valueBuf.append(text)
                    if (captureFormula) formulaBuf.append(text)
                }

                override fun onEndElement(localName: String, rawName: String) {
                    when (localName) {
                        "v", "t" -> captureValue = false
                        "rPh" -> inPhonetic = false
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
        applyColorScaleRules(sparseValues, sparseColors, colorScaleRules, maxRow, maxCol)

        if (sparseValues.isEmpty() || maxRow < 0) return ParsedWorksheet(emptyList(), emptyList(), sampleFormulas)
        val lastRow = maxRow.coerceAtMost(MAX_SAFE_ROWS - 1)
        val colCount = (maxCol + 1).coerceAtMost(MAX_SAFE_COLS)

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
        maxRow: Int,
        maxCol: Int,
    ) {
        if (rules.isEmpty() || maxRow < 0) return
        for (rule in rules) {
            val coords = mutableListOf<Triple<Int, Int, Double>>()
            val ranges = rule.sqref.split(' ').filter { it.isNotBlank() }
            for (range in ranges) {
                val bounds = parseSqrefRange(range) ?: continue
                val rStart = bounds.r1.coerceAtLeast(0)
                val rEnd = bounds.r2.coerceAtMost(maxRow)
                val cStart = bounds.c1.coerceAtLeast(0)
                val cEnd = bounds.c2.coerceAtMost(maxCol)
                if (rStart > rEnd || cStart > cEnd) continue
                for (r in rStart..rEnd) {
                    val rowMap = sparseValues[r] ?: continue
                    for (c in cStart..cEnd) {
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
