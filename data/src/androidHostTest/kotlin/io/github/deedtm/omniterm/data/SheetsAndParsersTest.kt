package io.github.deedtm.omniterm.data

import io.github.deedtm.omniterm.data.parser.sheets.CanonicalSheetApplier
import io.github.deedtm.omniterm.data.parser.sheets.GoogleSheetsUrlResolver
import io.github.deedtm.omniterm.data.parser.sheets.HeuristicSheetSchemaDetector
import io.github.deedtm.omniterm.data.parser.sheets.PureKotlinXlsxParser
import io.github.deedtm.omniterm.data.parser.sheets.Rfc4180CsvParser
import io.github.deedtm.omniterm.data.parser.sheets.ScheduleSubjectImporter
import io.github.deedtm.omniterm.data.parser.sheets.SheetCatalogBuilder
import io.github.deedtm.omniterm.data.parser.sheets.SheetEventsExtractor
import io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl
import io.github.deedtm.omniterm.domain.model.AutoTrackerSpec
import io.github.deedtm.omniterm.domain.model.CatalogTabKind
import io.github.deedtm.omniterm.domain.model.MappedTaskColumn
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.TabColumnRef
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import io.github.deedtm.omniterm.domain.model.TrackerExtractionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlinx.datetime.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SheetsAndParsersTest {

    @Test
    fun `url resolver handles standard and published sheet links`() {
        val std = GoogleSheetsUrlResolver.resolve(
            "https://docs.google.com/spreadsheets/d/FAKE_SHEET_123/edit?gid=954484308#gid=954484308",
        )
        assertNotNull(std)
        assertEquals(
            "https://docs.google.com/spreadsheets/d/FAKE_SHEET_123/export?format=csv&gid=954484308",
            std!!.csvUrl,
        )
        assertEquals(
            "https://docs.google.com/spreadsheets/d/FAKE_SHEET_123/export?format=xlsx",
            std.xlsxUrl,
        )

        val pub = GoogleSheetsUrlResolver.resolve(
            "https://docs.google.com/spreadsheets/d/e/2PACX-FAKE_PUB/pubhtml?gid=1890&single=true",
        )
        assertNotNull(pub)
        assertEquals(
            "https://docs.google.com/spreadsheets/d/e/2PACX-FAKE_PUB/pub?output=csv&gid=1890&single=true",
            pub!!.csvUrl,
        )
        assertNull(pub.xlsxUrl)
        assertTrue(pub.isPublishedLink)
    }

    @Test
    fun `rfc4180 csv parser preserves quoted commas escaped quotes and newlines`() {
        val csv = "\uFEFFФИО,Балл,Комментарий\n\"Иванов, Иван\",\"12,5\",\"4: первая строка\n\"\"цитата\"\"\""
        val parsed = Rfc4180CsvParser.parse(csv)
        assertEquals(2, parsed.size)
        assertEquals("ФИО", parsed[0][0])
        assertEquals("Иванов, Иван", parsed[1][0])
        assertEquals("12,5", parsed[1][1])
        assertTrue(parsed[1][2].contains("\"цитата\""))
    }

    @Test
    fun `pure kotlin xlsx parser reads multi-tab workbook and selects requested tab`() {
        val xlsxBytes = buildSyntheticXlsx()
        val firstTab = PureKotlinXlsxParser.parse(xlsxBytes)
        assertEquals(listOf("Итоги", "Практики"), firstTab.tabNames)
        assertEquals("Итоги", firstTab.selectedTab)
        assertEquals("Иванов Иван", firstTab.rows[1][0])
        assertEquals("84", firstTab.rows[1][1])

        val secondTab = PureKotlinXlsxParser.parse(xlsxBytes, preferredTabName = "Практики")
        assertEquals("Практики", secondTab.selectedTab)
        assertEquals("Лаб-1", secondTab.rows[0][1])
        assertEquals("Зачёт", secondTab.rows[1][1])
    }

    @Test
    fun `archetype 1 and 2 multi-header max-points group-only filtering and status markers`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "Итог", "Оценка", "Осн", "Бонус", "Проверочные работы", "", "Барьер"),
            listOf("", "", "", "", "", "", "Лаб1", "Лаб2", ""),
            listOf("", "", "", "", "68", "20", "10", "10", ""),
            listOf("Петров Пётр Петрович", "M901", "34", "недопуск", "34", "0", "0", "8", "недопуск"),
            listOf("Сидоров Алексей Олегович", "М901", "58", "C", "54", "4", "9", "9", "ок"),
            listOf("Новиков Дмитрий Игоревич", "M901", "62", "B", "58", "4", "10", "10", "ок"),
            // Other group has huge scores and must NOT pollute M901 peer stats!
            listOf("Чужой Студент ИзДругойГруппы", "M902", "99", "A", "95", "4", "10", "10", "ок"),
        )

        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Петров Петр Петрович", "M901")
        assertEquals(SheetKind.GRADE_TABLE, mapping.sheetKind)
        assertEquals(3, mapping.dataStartRow)
        assertEquals(0, mapping.nameColumnIndex)
        assertEquals(1, mapping.groupColumnIndex)

        val summary = CanonicalSheetApplier.apply(
            sourceId = "src1",
            sourceTitle = "МатАн Ведомость",
            rows = rows,
            mapping = mapping,
            userFullName = "Петров Петр Петрович",
            userGroupCode = "M901",
            previousScore = 30.0,
            nowEpochMs = 1_000L,
        )

        assertEquals(3, summary.groupPeerCount)
        assertEquals(34.0, summary.studentScore!!, 0.01)
        assertEquals(4.0, summary.scoreDeltaSinceLastSync!!, 0.01)
        assertEquals(58.0, summary.groupMedian!!, 0.01) // G902's 99 excluded!
        assertEquals("недопуск", summary.admissionStatus)
        val lab1 = summary.taskComparisons.first { it.taskTitle == "Лаб1" }
        assertTrue(lab1.isLaggingBehindGroup)
    }

    @Test
    fun `archetype 4 syllabus-only sheet without student rows`() {
        val rows = listOf(
            listOf("Контрольное мероприятие", "Макс балл", "Открытие", "Дедлайн"),
            listOf("Вычислительный тест по булевым функциям", "9", "10.10.2026", "12.10.2026"),
            listOf("Закрытый формат, без справочников"),
            listOf("90 минут, виртуалка на 48ч"),
        )
        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Петров Петр", "G901")
        assertEquals(SheetKind.SYLLABUS_TABLE, mapping.sheetKind)
        val summary = CanonicalSheetApplier.apply("s2", "Правила ДМ", rows, mapping, "Петров Петр", "G901", null, 1L)
        assertTrue(summary.syllabusRowsSummary.any { it.contains("Закрытый формат") })
    }

    @Test
    fun `archetype 5 and 6 multi-section group blocks comma decimals and grader comments`() {
        val rows = listOf(
            listOf("№", "Домашнее задание №1", "", "", "СУММА", "Комментарий"),
            listOf("М901 (вар 1)", "1", "2", "3", "СУММА", "Комментарий"),
            listOf("1", "Алексеев Игорь", "0,5", "0", "?", "5,5", "2: пропущен случай n=0"),
            listOf("2", "Борисов Артем", "1", "1", "1", "12,5", ""),
            listOf("3", "Волков Олег", "1", "1", "1", "11,0", ""),
            listOf("М902 (вар 2)", "1", "2", "3", "СУММА", "Комментарий"),
            listOf("1", "Другая Группа", "99", "99", "99", "99", ""),
        )
        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Алексеев Игорь", "M901")
        val summary = CanonicalSheetApplier.apply("s5", "Алгебра ДЗ", rows, mapping, "Алексеев Игорь", "M901", null, 1L)

        assertEquals("Алексеев Игорь", summary.matchedStudentDisplay)
        assertTrue(summary.graderComments.any { it.contains("n=0") })
        assertEquals(3, summary.groupPeerCount)
    }

    @Test
    fun `schedule subject importer extracts target group subjects and skips footer 2+2 rows`() {
        val rows = listOf(
            listOf("", "", "", "", "", "M900", "", "", "", "M901", "", "", ""),
            listOf("пн", "пн", "2", "9:50", "н", "История", "лек", "101", "Иванов", "МатАн", "лек", "2342", "Лектор А"),
            listOf("", "пн", "", "", "ч", "История", "лек", "101", "Иванов", "МатАн", "лек", "2342", "Лектор А"),
            listOf("вт", "вт", "4", "13:30", "н", "", "", "", "", "АиСД", "лаб", "2334", "Практик Б"),
            listOf("", "вт", "", "", "ч", "", "", "", "", "АиСД", "лаб", "2334", "Практик Б"),
            listOf("", "", "", "", "", "", "", "", "", "МатАн", "", "4+2", "4+4"),
            listOf("", "", "", "", "", "", "", "", "", "АиСД", "", "2+2", "2+2"),
        )
        val imported = ScheduleSubjectImporter.extractSubjectsForGroup(rows, "М901")
        assertEquals(listOf("МатАн", "АиСД"), imported.map { it.name })
        assertFalse(imported.any { it.name.contains("История") })
        assertEquals(1.5f, imported[0].weeklyClassHours, 0.01f)
        assertEquals(listOf(1), imported[0].classDaysOfWeek)
        assertEquals(listOf(2), imported[1].classDaysOfWeek)

        val rowsWithPractice = rows + listOf(
            listOf("чт", "чт", "3", "11:40", "н", "", "", "", "", "МатАн", "прак", "2300", "Практик А"),
        )
        val importedWithPrak = ScheduleSubjectImporter.extractSubjectsForGroup(rowsWithPractice, "М901")
        assertEquals(listOf(4), importedWithPrak[0].classDaysOfWeek)
    }

    @Test
    fun `header fingerprint ignores volatile update timestamps`() {
        val rowsT1 = listOf(
            listOf("Студент", "Группа", "Семестр", "Мидтерм"),
            listOf("Обновлено: 2026-30-11 13:38", "", "Очки", "Б"),
            listOf("Иванов Иван", "G901", "55", "120"),
        )
        val rowsT2 = listOf(
            listOf("Студент", "Группа", "Семестр", "Мидтерм"),
            listOf("Обновлено: 2026-30-11 21:05", "", "Очки", "Б"),
            listOf("Иванов Иван", "G901", "55", "120"),
        )
        assertEquals(
            HeuristicSheetSchemaDetector.computeHeaderFingerprint(rowsT1, 2),
            HeuristicSheetSchemaDetector.computeHeaderFingerprint(rowsT2, 2),
        )
    }

    @Test
    fun `xlsx parser extracts static rgb fills and conditional colorScale for color-graded sheets`() {
        val xlsxBytes = buildColorGradedXlsx()
        val parsed = PureKotlinXlsxParser.parse(xlsxBytes)
        assertEquals("course", parsed.selectedTab)
        // Row index 2 is Иванов Иван: Семестр(col 2) has static red #E53935, Мидтерм(col 3) has colorScale low -> red, ДЗ(col 4) has green #43A047
        assertEquals("#E53935", parsed.cellColors[2][2])
        assertEquals("#43A047", parsed.cellColors[2][4])
        assertNotNull(parsed.cellColors[2][3])

        val mapping = HeuristicSheetSchemaDetector.detect(parsed.rows, "Иванов Иван", "G901")
        // 1) Opt-out by default even when spreadsheet contains colored cells
        val defaultSummary = CanonicalSheetApplier.apply(
            sourceId = "color_src",
            sourceTitle = "Ведомость (цветовая)",
            rows = parsed.rows,
            mapping = mapping,
            userFullName = "Иванов Иван",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
            cellColors = parsed.cellColors,
        )
        assertFalse(defaultSummary.usesColorBasedGrading)
        assertNull(defaultSummary.overallColorScore)
        assertEquals("", defaultSummary.overallColorText)

        // 2) Explicit opt-in enables cell color grading
        val optInSummary = CanonicalSheetApplier.apply(
            sourceId = "color_src",
            sourceTitle = "Ведомость (цветовая)",
            rows = parsed.rows,
            mapping = mapping.copy(useColorBasedEvaluation = true),
            userFullName = "Иванов Иван",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
            cellColors = parsed.cellColors,
        )
        assertTrue(optInSummary.usesColorBasedGrading)
        assertNotNull(optInSummary.overallColorScore)
        assertTrue(optInSummary.overallColorScore!! < -0.5f)
        assertTrue(optInSummary.overallColorText.contains("Критично", ignoreCase = true) || optInSummary.overallColorText.contains("Риск", ignoreCase = true))
        val midtermTask = optInSummary.taskComparisons.first { it.taskTitle == "Мидтерм" }
        assertTrue(midtermTask.isLaggingBehindGroup)
        assertTrue(midtermTask.cellColorText.isNotBlank())
    }

    @Test
    fun `delay columns pair with hw tasks infer escalation and expire closed windows`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "HW-1", "D", "HW-2", "D", "HW-3", "D", "HW-4", "D", "Итог"),
            // Target student missed all 4 HWs while peers submitted
            listOf("Иванов Иван", "G901", "0", "", "0", "", "0", "", "0", "", "0"),
            listOf("Петров Петр", "G901", "10", "0", "10", "0", "10", "0", "10", "0", "40"),
            listOf("Сидоров Олег", "G901", "8", "2", "9", "2", "10", "1", "0", "", "27"),
            listOf("Козлов Дима", "G901", "9", "1", "8", "1", "9", "1", "8", "0", "34"),
        )
        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Иванов Иван", "G901")
        assertFalse(mapping.taskColumns.any { it.title.equals("D", ignoreCase = true) })
        assertEquals(4, mapping.taskColumns.size)
        assertTrue(mapping.taskColumns.all { it.delayColumnIndex != null })

        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_delay",
            sourceTitle = "Лабы",
            rows = rows,
            mapping = mapping,
            userFullName = "Иванов Иван",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
        )
        val byName = summary.taskComparisons.associateBy { it.taskTitle }
        // HW-1 hit D=2 in cohort and has moved past max window (HW-4 is at D=0, distance = 3 > 2) -> expired!
        assertTrue(byName["HW-1"]!!.isExpired)
        assertFalse(byName["HW-1"]!!.isLaggingBehindGroup)

        // HW-2 is at D=2 (last chance week!) -> active & lagging
        assertFalse(byName["HW-2"]!!.isExpired)
        assertEquals(2, byName["HW-2"]!!.inferredDelayWeeks)
        assertEquals(2, byName["HW-2"]!!.maxObservedDelayWeeks)
        assertTrue(byName["HW-2"]!!.isLaggingBehindGroup)

        // HW-3 is at D=1, HW-4 is at D=0 -> active & lagging with matching delay weeks
        assertFalse(byName["HW-3"]!!.isExpired)
        assertEquals(1, byName["HW-3"]!!.inferredDelayWeeks)
        assertTrue(byName["HW-3"]!!.isLaggingBehindGroup)

        assertFalse(byName["HW-4"]!!.isExpired)
        assertEquals(0, byName["HW-4"]!!.inferredDelayWeeks)
        assertTrue(byName["HW-4"]!!.isLaggingBehindGroup)
        assertTrue(summary.availableColumnHeaders.contains("Итог"))
    }

    @Test
    fun `xlsx parser extracts primary tab and non-peer secondary tabs in one pass`() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun add(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            add(
                "xl/workbook.xml",
                """
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="M9101" sheetId="1" r:id="rId1"/>
                    <sheet name="Правила" sheetId="2" r:id="rId2"/>
                    <sheet name="M9102" sheetId="3" r:id="rId3"/>
                  </sheets>
                </workbook>
                """.trimIndent(),
            )
            add(
                "xl/_rels/workbook.xml.rels",
                """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
                  <Relationship Id="rId3" Target="worksheets/sheet3.xml"/>
                </Relationships>
                """.trimIndent(),
            )
            add(
                "xl/sharedStrings.xml",
                """
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="6" uniqueCount="6">
                  <si><t>ФИО</t></si>
                  <si><t>Итог</t></si>
                  <si><t>Иванов Иван</t></si>
                  <si><t>Порог</t></si>
                  <si><t>60</t></si>
                  <si><t>Чужая группа</t></si>
                </sst>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet1.xml",
                """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
                    <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>85</v></c></row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet2.xml",
                """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="s"><v>3</v></c><c r="B1" t="s"><v>4</v></c></row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet3.xml",
                """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="s"><v>5</v></c></row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
        }

        val multi = PureKotlinXlsxParser.parseWithSecondaryTabs(
            xlsxBytes = baos.toByteArray(),
            preferredTabName = "M9101",
            maxSecondaryTabs = 8,
        ) { tab -> tab != "M9102" }

        assertEquals("M9101", multi.primary.selectedTab)
        assertEquals(listOf("M9101", "Правила", "M9102"), multi.primary.tabNames)
        assertEquals(setOf("Правила"), multi.secondaryTabs.keys)
        val rulesRows = multi.secondaryTabs["Правила"]!!.first
        assertEquals(listOf("Порог", "60"), rulesRows.first())
    }

    private fun buildColorGradedXlsx(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun add(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            add(
                "xl/workbook.xml",
                """
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="course" sheetId="1001" r:id="rId1"/>
                  </sheets>
                </workbook>
                """.trimIndent(),
            )
            add(
                "xl/_rels/workbook.xml.rels",
                """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                </Relationships>
                """.trimIndent(),
            )
            add(
                "xl/styles.xml",
                """
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <fills count="3">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFE53935"/></patternFill></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FF43A047"/></patternFill></fill>
                  </fills>
                  <cellXfs count="3">
                    <xf fillId="0"/>
                    <xf fillId="1"/>
                    <xf fillId="2"/>
                  </cellXfs>
                </styleSheet>
                """.trimIndent(),
            )
            add(
                "xl/sharedStrings.xml",
                """
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <si><t>Студент</t></si>
                  <si><t>Группа</t></si>
                  <si><t>Семестр</t></si>
                  <si><t>Мидтерм</t></si>
                  <si><t>ДЗ</t></si>
                  <si><t>Обновлено: 2026-30-11 13:38</t></si>
                  <si><t>Иванов Иван</t></si>
                  <si><t>G901</t></si>
                  <si><t>Петров Пётр</t></si>
                </sst>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet1.xml",
                """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c><c r="E1" t="s"><v>4</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>5</v></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="s"><v>6</v></c><c r="B3" t="s"><v>7</v></c><c r="C3" s="1"><v>41.2</v></c><c r="D3"><v>10</v></c><c r="E3" s="2"><v>99</v></c>
                    </row>
                    <row r="4">
                      <c r="A4" t="s"><v>8</v></c><c r="B4" t="s"><v>7</v></c><c r="C4" s="2"><v>88.0</v></c><c r="D4"><v>100</v></c><c r="E4" s="2"><v>95</v></c>
                    </row>
                  </sheetData>
                  <conditionalFormatting sqref="D3:D4">
                    <cfRule type="colorScale">
                      <colorScale>
                        <cfvo type="min"/><cfvo type="max"/>
                        <color rgb="FFE53935"/><color rgb="FF43A047"/>
                      </colorScale>
                    </cfRule>
                  </conditionalFormatting>
                </worksheet>
                """.trimIndent(),
            )
        }
        return baos.toByteArray()
    }

    private fun buildSyntheticXlsx(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun add(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            add(
                "xl/workbook.xml",
                """
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets>
                    <sheet name="Итоги" sheetId="1" r:id="rId1"/>
                    <sheet name="Практики" sheetId="2" r:id="rId2"/>
                  </sheets>
                </workbook>
                """.trimIndent(),
            )
            add(
                "xl/_rels/workbook.xml.rels",
                """
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Target="worksheets/sheet2.xml"/>
                </Relationships>
                """.trimIndent(),
            )
            add(
                "xl/sharedStrings.xml",
                """
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <si><t>ФИО</t></si>
                  <si><t>Балл</t></si>
                  <si><t>Иванов Иван</t></si>
                  <si><t>Лаб-1</t></si>
                  <si><t>Зачёт</t></si>
                </sst>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet1.xml",
                """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
                    <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>84</v></c></row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
            add(
                "xl/worksheets/sheet2.xml",
                """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>3</v></c></row>
                    <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2" t="s"><v>4</v></c></row>
                  </sheetData>
                </worksheet>
                """.trimIndent(),
            )
        }
        return baos.toByteArray()
    }

    @Test
    fun `broken global total falls back to sum of subtotal columns instead of first hw`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "Итог", "ДЗ 1", "", "ДЗ 2", "", "КР 1", ""),
            listOf("ФИО", "Группа", "Итог", "1.1", "Сумма", "2.1", "Сумма", "Зад.", "Баллы"),
            listOf("Смирнов Игорь", "G901", "#REF!", "9", "9", "11", "11", "14", "14"),
            listOf("Орлов Иван", "G901", "#REF!", "7", "7", "8", "8", "10", "10"),
        )
        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Смирнов Игорь", "G901")
        assertEquals(TotalScoreMode.SUM_OF_COLUMNS, mapping.totalScoreMode)
        assertNull(mapping.totalScoreColumnIndex)
        assertEquals(listOf(4, 6, 8), mapping.sumScoreColumnIndices)

        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_broken_total",
            sourceTitle = "Алгебра",
            rows = rows,
            mapping = mapping,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
        )
        assertEquals(34.0, summary.studentScore ?: -1.0, 0.01)
    }

    @Test
    fun `no delay column avoids fake delay and blocks student id teacher and retake columns`() {
        val rows = listOf(
            listOf("ФИО", "ID", "Преподаватель", "#", "*", "min", "max", "HW-1", "HW-2", "Зачет 0", "пересдача", "Итог"),
            listOf("Смирнов Игорь", "551234", "Петров", "1", "a", "5", "20", "0", "0", "0", "", "0"),
            listOf("Орлов Иван", "559876", "Петров", "2", "b", "5", "20", "10", "10", "1", "", "20"),
            listOf("Громов Олег", "554321", "Сидорова", "3", "c", "5", "20", "9", "8", "1", "", "17"),
        )
        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Смирнов Игорь", "G901")
        assertNull(mapping.gradeColumnIndex)
        val taskTitles = mapping.taskColumns.map { it.title }
        assertTrue(taskTitles.contains("HW-1"))
        assertTrue(taskTitles.contains("HW-2"))
        assertFalse(taskTitles.any { it.equals("ID", true) || it.contains("Преподаватель") || it == "#" || it == "*" || it == "min" || it == "max" || it == "Зачет 0" || it == "пересдача" })

        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_eng",
            sourceTitle = "Язык",
            rows = rows,
            mapping = mapping,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
        )
        assertFalse(summary.gradeLabel.matches(Regex("""^\d{5,8}$""")))
        assertTrue(summary.taskComparisons.all { it.inferredDelayWeeks == null })
    }

    @Test
    fun `wide color coded sheet keeps columns past 45 and flags uncolored lagging hw`() {
        val headers = listOf("ФИО", "Группа") + (1..60).map { "HW-$it" }
        val targetRow = listOf("Смирнов Игорь", "G901") + List(59) { "1" } + listOf("")
        val peer1 = listOf("Орлов Иван", "G901") + List(60) { "1" }
        val peer2 = listOf("Громов Олег", "G901") + List(60) { "1" }
        val rows = listOf(headers, targetRow, peer1, peer2)

        val colors = listOf(
            List(headers.size) { null },
            listOf<String?>(null, null) + List(59) { "#43A047" } + listOf(null),
            listOf<String?>(null, null) + List(60) { "#43A047" },
            listOf<String?>(null, null) + List(60) { "#43A047" },
        )
        val mapping = HeuristicSheetSchemaDetector.detect(rows, "Смирнов Игорь", "G901")
            .copy(useColorBasedEvaluation = true)
        assertTrue(mapping.taskColumns.size >= 60)

        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_prog_wide",
            sourceTitle = "Практикум",
            rows = rows,
            mapping = mapping,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
            cellColors = colors,
        )
        val lastTask = summary.taskComparisons.last()
        assertEquals("HW-60", lastTask.taskTitle)
        assertTrue(lastTask.isLaggingBehindGroup)
    }

    @Test
    fun `events extractor and tab filter extract dated works and skip other two-digit group tabs`() {
        val today = LocalDate(2026, 11, 30)
        val scheduleRows = listOf(
            listOf("Работа", "От", "До"),
            listOf("Лабораторная работа 2", "01.12", "08.12"),
            listOf("Контрольная работа 2", "10.12.2026", "14.12.2026"),
        )
        val events = SheetEventsExtractor.extract(
            rows = scheduleRows,
            sourceTitle = "Курс",
            tabName = "Расписание",
            today = today,
        )
        assertEquals(2, events.size)
        assertEquals(TaskKind.LAB, events[0].kind)
        assertEquals("2026-12-08", events[0].dueIsoDate)
        assertEquals(TaskKind.TEST, events[1].kind)
        assertEquals("2026-12-14", events[1].dueIsoDate)

        assertTrue(SourceRepositoryImpl.shouldIncludeSecondaryTab("41-49", "G948"))
        assertTrue(SourceRepositoryImpl.shouldIncludeSecondaryTab("Расписание", "G948"))
        assertFalse(SourceRepositoryImpl.shouldIncludeSecondaryTab("36-37", "G948"))
        assertFalse(SourceRepositoryImpl.shouldIncludeSecondaryTab("41-42 Form", "G948"))
        assertFalse(SourceRepositoryImpl.shouldIncludeSecondaryTab("47", "G948"))
    }

    @Test
    fun `one shot policy never asks to redo submitted hw and count auto tracker counts solved tasks`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "HW1-A", "HW1-B", "HW2", "Итог"),
            listOf("Смирнов Игорь", "G901", "9", "", "", "9"),
            listOf("Орлов Иван", "G901", "12", "5", "10", "27"),
            listOf("Громов Олег", "G901", "11", "4", "9", "24"),
        )
        val mappingOneShot = SheetSchemaMapping(
            nameColumnIndex = 0,
            groupColumnIndex = 1,
            totalScoreColumnIndex = 5,
            defaultTaskRetakePolicy = TaskRetakePolicy.ONE_SHOT,
            taskColumns = listOf(
                MappedTaskColumn(2, "HW1-A", category = "HW1", maxScore = 12.0, retakePolicy = TaskRetakePolicy.ONE_SHOT),
                MappedTaskColumn(3, "HW1-B", category = "HW1", maxScore = 5.0, retakePolicy = TaskRetakePolicy.ONE_SHOT),
                MappedTaskColumn(4, "HW2", category = "HW2", maxScore = 10.0, retakePolicy = TaskRetakePolicy.RETAKEABLE),
            ),
        )
        val oneShotSummary = CanonicalSheetApplier.apply(
            sourceId = "s_oneshot",
            sourceTitle = "Анализ",
            rows = rows,
            mapping = mappingOneShot,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
        )
        val byTitle = oneShotSummary.taskComparisons.associateBy { it.taskTitle }
        // Graded HW1-A (9/12) and empty subtask HW1-B inside closed HW1 must NOT prompt redo
        assertFalse(byTitle["HW1-A"]!!.isLaggingBehindGroup)
        assertFalse(byTitle["HW1-B"]!!.isLaggingBehindGroup)
        assertTrue(byTitle["HW1-B"]!!.isExpired)
        // Retakeable open HW2 stays lagging
        assertTrue(byTitle["HW2"]!!.isLaggingBehindGroup)

        // CONTINUOUS_POOL disables per-cell lagging and counts solved/colored columns for barrier pace
        val poolMapping = mappingOneShot.copy(
            defaultTaskRetakePolicy = TaskRetakePolicy.CONTINUOUS_POOL,
            taskColumns = listOf(
                MappedTaskColumn(2, "P1", retakePolicy = TaskRetakePolicy.CONTINUOUS_POOL),
                MappedTaskColumn(3, "P2", retakePolicy = TaskRetakePolicy.CONTINUOUS_POOL),
                MappedTaskColumn(4, "P3", retakePolicy = TaskRetakePolicy.CONTINUOUS_POOL),
            ),
        )
        val poolColors = listOf(
            listOf<String?>(null, null, null, null, null, null),
            listOf<String?>(null, null, null, "#43A047", null, null),
            listOf<String?>(null, null, null, null, null, null),
            listOf<String?>(null, null, null, null, null, null),
        )
        val poolSummary = CanonicalSheetApplier.apply(
            sourceId = "s_pool",
            sourceTitle = "Дискретная",
            rows = rows,
            mapping = poolMapping,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
            cellColors = poolColors,
        )
        assertTrue(poolSummary.taskComparisons.none { it.isLaggingBehindGroup })

        val counted = CanonicalSheetApplier.evaluateAutoTracker(
            spec = AutoTrackerSpec(
                id = "solved",
                title = "Задачи",
                unit = "задач",
                targetNumeric = 60.0,
                isHardBarrier = true,
                mode = TrackerExtractionMode.COUNT_COMPLETED_COLUMNS,
                columnIndices = listOf(2, 3, 4),
            ),
            primaryRows = rows,
            primaryColors = poolColors,
            primaryMapping = poolMapping,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
        )
        assertNotNull(counted)
        // Col 2 has text "9" (completed), col 3 has green fill "#43A047" (completed), col 4 is empty -> 2 solved
        assertEquals(2.0, counted!!.first ?: -1.0, 0.01)
    }

    @Test
    fun `sheet catalog builder filters noise across tabs and cross-tab applier computes combined cohort scores`() {
        val primaryRows = listOf(
            listOf("ФИО", "Группа", "ID", "Преподаватель", "Балл 1", "Оценка"),
            listOf("Смирнов Игорь", "G901", "551234", "Иванова", "30", "F - E"),
            listOf("Орлов Иван", "G901", "559876", "Иванова", "25", "FX"),
            listOf("Громов Олег", "G901", "554321", "Иванова", "20", "FX"),
        )
        val secondHalfRows = listOf(
            listOf("ФИО", "Группа", "Балл 2", "P1", "P2", "P3", "P4"),
            listOf("Смирнов Игорь", "G901", "15", "+", "+", "", "+"),
            listOf("Орлов Иван", "G901", "10", "+", "", "", ""),
            listOf("Громов Олег", "G901", "12", "+", "+", "+", ""),
        )
        val otherGroupRows = listOf(
            listOf("ФИО", "Группа", "Итог"),
            listOf("Чужой Студент", "G902", "88"),
            listOf("Другой Студент", "G902", "75"),
            listOf("Третий Студент", "G902", "60"),
        )
        val scheduleRows = listOf(
            listOf("Работа", "От", "До"),
            listOf("Лабораторная работа 3", "05.12", "12.12"),
        )
        val secondaryTabs = linkedMapOf(
            "Часть 2" to (secondHalfRows to emptyList<List<String?>>()),
            "Другая группа" to (otherGroupRows to emptyList()),
            "Программа" to (scheduleRows to emptyList()),
        )

        val catalog = SheetCatalogBuilder.build(
            sourceId = "src_multi",
            sourceTitle = "Ведомость",
            primaryTabName = "Часть 1",
            primaryRows = primaryRows,
            primaryColors = emptyList(),
            secondaryTabs = secondaryTabs,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            today = LocalDate(2026, 11, 30),
        )

        // Other-group roster tab must be omitted; primary + Часть 2 + Программа retained
        assertEquals(listOf("Часть 1", "Часть 2", "Программа"), catalog.tabs.map { it.tabName })
        val part1 = catalog.tabs[0]
        assertTrue(part1.scalars.none { it.header.contains("ID") || it.header.contains("Преподаватель") })
        val part2 = catalog.tabs[1]
        assertEquals(1, part2.groups.size)
        assertEquals(3, part2.groups[0].studentFilledCount)
        assertEquals(4, part2.groups[0].columnCount)
        val prog = catalog.tabs[2]
        assertEquals(CatalogTabKind.SYLLABUS_SCHEDULE, prog.kind)
        assertEquals(1, prog.extractedEvents.size)
        assertEquals("2026-12-12", prog.extractedEvents[0].dueIsoDate)

        // Verify cross-tab score summation (Часть 1 col 4 + Часть 2 col 2):
        // Смирнов = 30+15 = 45, Орлов = 25+10 = 35, Громов = 20+12 = 32 -> median = 35, percentile = 1.0
        val crossMapping = SheetSchemaMapping(
            nameColumnIndex = 0,
            groupColumnIndex = 1,
            totalScoreMode = TotalScoreMode.SUM_OF_COLUMNS,
            crossTabScoreRefs = listOf(
                TabColumnRef(tabName = null, columnIndex = 4, headerHint = "Балл 1"),
                TabColumnRef(tabName = "Часть 2", columnIndex = 2, headerHint = "Балл 2"),
            ),
        )
        val summary = CanonicalSheetApplier.apply(
            sourceId = "src_multi",
            sourceTitle = "Ведомость",
            rows = primaryRows,
            mapping = crossMapping,
            userFullName = "Смирнов Игорь",
            userGroupCode = "G901",
            previousScore = null,
            nowEpochMs = 1L,
            secondaryTabs = secondaryTabs,
        )
        assertEquals(45.0, summary.studentScore ?: -1.0, 0.01)
        assertEquals(35.0, summary.groupMedian ?: -1.0, 0.01)
        assertEquals(1.0f, summary.studentPercentile ?: -1f, 0.01f)
    }

    @Test
    fun `xml stream parser handles stray slashes CDATA entities and self-closing tags without hanging`() {
        val malformed = """<?xml version="1.0"?><root><t / a="1&amp;2">Hello &lt;world&gt; &#x41;<br/><![CDATA[<raw>&amp;]]></t><broken/"""
        val tags = mutableListOf<String>()
        val textBuf = StringBuilder()
        var attrVal: String? = null

        io.github.deedtm.omniterm.data.parser.XmlStreamParser.parse(
            malformed,
            object : io.github.deedtm.omniterm.data.parser.XmlStreamParser.Handler {
                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    tags.add("+$localName")
                    if (localName == "t") attrVal = attributes["a"]
                }

                override fun onCharacters(text: String) {
                    textBuf.append(text)
                }

                override fun onEndElement(localName: String, rawName: String) {
                    tags.add("-$localName")
                }
            },
        )

        assertEquals("1&2", attrVal)
        assertTrue(tags.contains("+br") && tags.contains("-br"))
        assertEquals("Hello <world> A<raw>&amp;", textBuf.toString())
    }
}
