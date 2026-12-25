package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.data.ai.JsonExtractor
import io.github.deedtm.omniterm.domain.model.StudentProfile
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 100% synthetic 123-column multi-row-header grade sheet regression tests
 * (cols A..DS: repeated per-HW "Сумма"/"Оценка" blocks, col DR=121 "Баллы", col DS=122 "Семестр").
 */
class WideSheetAndCellPinningTest {

    private val targetStudent = "Иванов Иван"
    private val peerNames = listOf(
        "Петров Пётр",
        "Сидоров Сергей",
        "Смирнова Анна",
        "Кузнецов Олег",
        "Соколова Мария",
        "Попов Дмитрий",
        "Лебедева Елена",
        "Новиков Артём",
    )

    private fun buildSynthetic123ColSheet(insertExtraRowBeforeTarget: Boolean = false): List<List<String>> {
        val totalCols = 123 // A (0) .. DS (122)
        val row0 = MutableList(totalCols) { "" }
        val row1 = MutableList(totalCols) { "" }

        row0[0] = "№"
        row0[1] = "ФИО"
        row1[1] = "TEST101"

        // Repeat HW/KR blocks across columns 2..119 with identical sub-headers ("1", "2", ..., "Сумма", "Оценка")
        val blockStarts = listOf(
            2 to "Домашнее задание №1",
            15 to "Домашнее задание №2",
            31 to "Домашнее задание №3", // col 42 = AQ is HW3 "Оценка"
            44 to "Домашнее задание №4",
            56 to "КР №1",
            69 to "Домашнее задание №5",
            88 to "КР №2",
        )
        for ((start, label) in blockStarts) {
            row0[start] = label
            for (offset in 0..8) {
                if (start + offset < 120) row1[start + offset] = "${offset + 1}"
            }
            if (start + 10 < 120) row1[start + 10] = "Сумма"
            if (start + 11 < 120) row1[start + 11] = "Оценка"
        }

        // Far-right course-level summary columns: DR (121) = Баллы, DS (122) = Семестр
        row0[121] = "Баллы"
        row0[122] = "Семестр"

        val studentList = buildList {
            if (insertExtraRowBeforeTarget) add("Абрамов Алексей" to (50.0 to 25.0))
            add(targetStudent to (81.0 to 40.5))
            peerNames.forEachIndexed { idx, name ->
                val pts = 60.0 + idx * 4.5
                add(name to (pts to pts / 2.0))
            }
        }

        val rows = mutableListOf<List<String>>()
        rows.add(row0)
        rows.add(row1)

        studentList.forEachIndexed { sIdx, (name, scorePair) ->
            val r = MutableList(totalCols) { "" }
            r[0] = (sIdx + 1).toString()
            r[1] = name
            // Put Russian decimal scores (1.0 / 1.5) under HW5 (cols 69..70) — previously misread as May 1!
            r[69] = "1.0"
            r[70] = "1.5"
            // Put intermediate HW3 "Оценка" at col 42 (AQ) = 0.85
            r[42] = if (name == targetStudent) "0,85" else "0,70"
            // Fill repeated HW subtotals
            for ((start, _) in blockStarts) {
                if (start + 10 < 120) r[start + 10] = "8,5"
                if (start + 11 < 120 && start != 31) r[start + 11] = "0,8"
            }
            // Real course totals at DR (121) and DS (122)
            r[121] = scorePair.first.toString().replace('.', ',')
            r[122] = scorePair.second.toString().replace('.', ',')
            rows.add(r)
        }
        return rows
    }

    @Test
    fun `wide 123-col heuristic selects rightmost DR and DS instead of HW3 grade`() {
        val rows = buildSynthetic123ColSheet()
        val mapping = HeuristicSheetSchemaDetector.detect(rows, targetStudent, "TEST101")

        assertEquals(1, mapping.nameColumnIndex)
        assertEquals(2, mapping.dataStartRow)
        assertEquals(121, mapping.totalScoreColumnIndex)
        assertEquals(122, mapping.gradeColumnIndex)
    }

    @Test
    fun `availableColumnOptions preserves true Excel column indices without distinct shift`() {
        val rows = buildSynthetic123ColSheet()
        val mapping = HeuristicSheetSchemaDetector.detect(rows, targetStudent, "TEST101")
        val summary = CanonicalSheetApplier.apply(
            sourceId = "s1",
            sourceTitle = "Анализ",
            rows = rows,
            mapping = mapping,
            userFullName = targetStudent,
            userGroupCode = "TEST101",
            previousScore = null,
            nowEpochMs = 1000L,
        )

        assertEquals(81.0, summary.studentScore!!, 0.01)
        assertEquals("40,5", summary.gradeLabel)

        val semesterOpt = summary.availableColumnOptions.firstOrNull { it.header.contains("Семестр") }
        assertNotNull("Expected Семестр column option", semesterOpt)
        assertEquals(122, semesterOpt!!.columnIndex)
        assertEquals("DS", semesterOpt.colLetter)
        assertEquals("40,5", semesterOpt.studentValuePreview)

        val pointsOpt = summary.availableColumnOptions.firstOrNull { it.header == "Баллы" }
        assertNotNull("Expected Баллы column option", pointsOpt)
        assertEquals(121, pointsOpt!!.columnIndex)
        assertEquals("DR", pointsOpt.colLetter)
        assertEquals("81,0", pointsOpt.studentValuePreview)
    }

    @Test
    fun `catalog builder keeps rightmost unique summary columns DR and DS`() {
        val rows = buildSynthetic123ColSheet()
        val catalog = SheetCatalogBuilder.build(
            sourceId = "s1",
            sourceTitle = "Анализ",
            primaryTabName = "Лист1",
            primaryRows = rows,
            primaryColors = emptyList(),
            secondaryTabs = emptyMap(),
            userFullName = targetStudent,
            userGroupCode = "TEST101",
            today = LocalDate(2026, 12, 26),
        )
        val scalars = catalog.tabs.first().scalars
        assertTrue("Catalog must contain DR (121)", scalars.any { it.columnIndex == 121 })
        assertTrue("Catalog must contain DS (122)", scalars.any { it.columnIndex == 122 })
    }

    @Test
    fun `cell pinning prompt includes DR and DS coordinates and leaks zero peer names`() {
        val rows = buildSynthetic123ColSheet()
        val profile = StudentProfile(fullName = targetStudent, groupCode = "TEST101")
        val (_, userPrompt) = SheetCellPinningPromptBuilder.build(
            sourceTitle = "Анализ",
            primaryTabName = "Лист1",
            primaryRows = rows,
            profile = profile,
            anonymize = true,
            compactMode = false,
        )

        assertTrue("Prompt must contain DR3", userPrompt.contains("DR3"))
        assertTrue("Prompt must contain DS3", userPrompt.contains("DS3"))
        peerNames.forEach { peer ->
            assertFalse("Peer name leaked into prompt: $peer", userPrompt.contains(peer.substringBefore(' ')))
        }
    }

    @Test
    fun `ai cell pinned mapping reads exact cells and survives row insertion above user`() {
        val rows = buildSynthetic123ColSheet()
        val baseline = HeuristicSheetSchemaDetector.detect(rows, targetStudent, "TEST101")
            .copy(totalScoreColumnIndex = null, gradeColumnIndex = null)

        val aiJson = """
            {
              "sheetKind": "GRADE_TABLE",
              "studentRowExcel": 3,
              "scoreCell": {"tab": null, "a1": "DR3", "label": "Баллы", "isFixed": false},
              "sumScoreCells": [],
              "maxTotalScore": 100.0,
              "gradeCell": {"tab": null, "a1": "DS3", "label": "Семестр", "isFixed": false},
              "admissionCell": null,
              "sheetNotes": "Итоговые баллы в DR3, семестр в DS3"
            }
        """.trimIndent()

        val (pinned, err) = JsonExtractor.parseCellPinnedMappingWithError(
            rawContent = aiJson,
            baseline = baseline,
            primaryRows = rows,
            userFullName = targetStudent,
        )
        assertNull(err)
        assertNotNull(pinned)
        assertEquals("AI_CELL_PINNED", pinned!!.generatedBy)
        assertEquals("DR3", pinned.pinnedScoreCell?.a1Ref)
        assertEquals("DS3", pinned.pinnedGradeCell?.a1Ref)

        val summary = CanonicalSheetApplier.apply("s1", "Анализ", rows, pinned, targetStudent, "TEST101", null, 1L)
        assertEquals(81.0, summary.studentScore!!, 0.01)
        assertEquals(100.0, summary.maxScore!!, 0.01)
        assertEquals("40,5", summary.gradeLabel)
        assertTrue(summary.pinnedCellsSummary.contains("DR3"))
        assertTrue(summary.pinnedCellsSummary.contains("DS3"))

        // Insert a student row above the user: row-relative pinned binding tracks shifted row automatically
        val shiftedRows = buildSynthetic123ColSheet(insertExtraRowBeforeTarget = true)
        val shiftedSummary = CanonicalSheetApplier.apply("s1", "Анализ", shiftedRows, pinned, targetStudent, "TEST101", null, 2L)
        assertEquals(81.0, shiftedSummary.studentScore!!, 0.01)
        assertEquals("40,5", shiftedSummary.gradeLabel)
        assertTrue(shiftedSummary.pinnedCellsSummary.contains("DR4"))

        // Fixed coordinate (isFixed = true) stays locked strictly to DR3 even after row shift
        val fixedAiJson = """
            {
              "sheetKind": "GRADE_TABLE",
              "scoreCell": {"tab": null, "a1": "DR3", "label": "Фиксированный итог", "isFixed": true}
            }
        """.trimIndent()
        val (fixedPinned, fixedErr) = JsonExtractor.parseCellPinnedMappingWithError(fixedAiJson, baseline, rows, userFullName = targetStudent)
        assertNull(fixedErr)
        val fixedShiftedSummary = CanonicalSheetApplier.apply("s1", "Анализ", shiftedRows, fixedPinned!!, targetStudent, "TEST101", null, 3L)
        // Row 2 (index 2) is now the inserted student with 50.0
        assertEquals(50.0, fixedShiftedSummary.studentScore!!, 0.01)

        // Group roster uses the pinned DR column accurately
        val roster = GroupRosterExtractor.extract("s1", "subj1", "Анализ", rows, pinned, targetStudent, "TEST101", 1L)
        assertNotNull(roster)
        assertEquals(9, roster!!.peers.size)
        val me = roster.peers.first { it.isCurrentUser }
        assertEquals(81.0, me.totalScore!!, 0.01)
    }

    @Test
    fun `sheet events extractor ignores decimal scores in student rows on wide sheet`() {
        val rows = buildSynthetic123ColSheet()
        val events = SheetEventsExtractor.extract(
            rows = rows,
            sourceTitle = "Анализ",
            tabName = "Лист1",
            today = LocalDate(2026, 12, 26),
            headerRowCount = 2,
        )
        assertTrue("Expected 0 bogus events from decimal student scores, got: $events", events.isEmpty())

        // Even when headerRowCount is omitted, auto-detection must stop before student rows
        val eventsAuto = SheetEventsExtractor.extract(
            rows = rows,
            sourceTitle = "Анализ",
            tabName = "Лист1",
            today = LocalDate(2026, 12, 26),
        )
        assertTrue("Expected 0 bogus events with auto header detection, got: $eventsAuto", eventsAuto.isEmpty())
    }
}
