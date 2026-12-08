package io.github.deedtm.omniterm.data.parser.sheets

import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrokenTotalSheetRegressionTest {

    @Test
    fun `broken total formula and HW1 баллы header compute true summed score and group median`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "ДЗ 1 баллы", "ДЗ 2 баллы", "ДЗ 3 баллы", "КР 1", "Итого"),
            listOf("Иванов Иван", "G101", "4", "8", "6", "12", "#REF!"),
            listOf("Петров Пётр", "G101", "10", "10", "10", "20", "#REF!"),
            listOf("Сидоров Сергей", "G101", "8", "8", "8", "16", "#REF!"),
            listOf("Кузнецов Кирилл", "G101", "6", "6", "6", "12", "#REF!"),
            listOf("Смирнов Алексей", "G101", "9", "9", "9", "18", "#REF!"),
        )

        val mapping = HeuristicSheetSchemaDetector.detect(
            rows = rows,
            userFullName = "Иванов Иван",
            userGroupCode = "G101",
        )
        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_flat",
            sourceTitle = "CourseA",
            rows = rows,
            mapping = mapping,
            userFullName = "Иванов Иван",
            userGroupCode = "G101",
            previousScore = null,
            nowEpochMs = 1_000L,
        )

        assertNotNull(summary.studentScore)
        assertEquals(30.0, summary.studentScore!!, 0.01)
        assertNotNull(summary.groupMedian)
        assertEquals(40.0, summary.groupMedian!!, 0.01)
        assertTrue(summary.rawStudentRowDigest.contains("ДЗ 1"))
        assertTrue(summary.rawStudentRowDigest.contains("#REF!"))
        assertTrue(summary.rawStudentRowDigest.contains("мед"))
    }

    @Test
    fun `multi-block sheet with repeated Сумма and Оценка plus broken Баллы and constant Семестр sums Сумма columns`() {
        val rows = listOf(
            listOf("", "", "Домашнее задание №1", "", "", "Домашнее задание №2", "", "", "1.0", "", "", "КР №1", "", "", "Баллы", "Семестр"),
            listOf("№", "G202", "1.0", "Сумма", "Оценка", "1.0", "Сумма", "Оценка", "1.0", "Сумма", "Оценка", "1.0", "Сумма", "Оценка", "", ""),
            listOf("1", "Иванов Иван", "1", "9", "0.9", "1", "7", "0.67", "1", "8", "0.8", "10", "36", "0.9", "#REF!", "5.0"),
            listOf("2", "Петров Пётр", "1", "8", "0.8", "1", "0", "0", "0", "0", "0", "10", "20", "0.5", "#REF!", "5.0"),
            listOf("3", "Сидоров Сергей", "1", "10", "1.0", "1", "10", "1.0", "1", "10", "1.0", "10", "40", "1.0", "#REF!", "5.0"),
        )

        val mapping = HeuristicSheetSchemaDetector.detect(
            rows = rows,
            userFullName = "Иванов Иван",
            userGroupCode = "G202",
        )
        assertEquals(TotalScoreMode.SUM_OF_COLUMNS, mapping.totalScoreMode)
        assertEquals(listOf(3, 6, 9, 12), mapping.sumScoreColumnIndices)
        assertEquals(null, mapping.gradeColumnIndex)

        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_multi",
            sourceTitle = "Analysis",
            rows = rows,
            mapping = mapping,
            userFullName = "Иванов Иван",
            userGroupCode = "G202",
            previousScore = null,
            nowEpochMs = 2_000L,
        )

        // Student sum = 9 + 7 + 8 + 36 = 60.0 (NOT 0.9 and NOT 5.0!)
        assertNotNull(summary.studentScore)
        assertEquals(60.0, summary.studentScore!!, 0.01)
        // Peer sums: [28, 60, 70] -> median = 60.0
        assertNotNull(summary.groupMedian)
        assertEquals(60.0, summary.groupMedian!!, 0.01)
        assertEquals("", summary.gradeLabel)
    }

    @Test
    fun `sheet with Total and larger claimed-tasks S column keeps exact Total score and median`() {
        val rows = listOf(
            listOf("ФИО", "Total", "S", "HW1", "HW2", "HW3", "HW4"),
            listOf("Иванов Иван", "26", "86", "1", "0", "1", "1"),
            listOf("Петров Пётр", "32", "141", "1", "1", "1", "1"),
            listOf("Сидоров Сергей", "12", "56", "1", "0", "0", "1"),
            listOf("Кузнецов Кирилл", "28", "125", "1", "1", "0", "1"),
            listOf("Смирнов Алексей", "32", "90", "1", "1", "1", "0"),
        )

        val mapping = HeuristicSheetSchemaDetector.detect(
            rows = rows,
            userFullName = "Иванов Иван",
            userGroupCode = "",
        )
        assertEquals(TotalScoreMode.SINGLE_COLUMN, mapping.totalScoreMode)
        assertEquals(1, mapping.totalScoreColumnIndex)

        val summary = CanonicalSheetApplier.apply(
            sourceId = "s_dm",
            sourceTitle = "Results",
            rows = rows,
            mapping = mapping,
            userFullName = "Иванов Иван",
            userGroupCode = "",
            previousScore = null,
            nowEpochMs = 3_000L,
        )

        // Must be exact Total (26.0), NEVER S (86) or sum of S+HWs!
        assertNotNull(summary.studentScore)
        assertEquals(26.0, summary.studentScore!!, 0.01)
        // Peer Totals sorted: [12, 26, 28, 32, 32] -> median = 28.0
        assertNotNull(summary.groupMedian)
        assertEquals(28.0, summary.groupMedian!!, 0.01)
    }

    @Test
    fun `GroupSliceExtractor anonymizes classmates preserves formulas and marks target student`() {
        val rows = listOf(
            listOf("ФИО", "Группа", "ДЗ 1", "КР 1", "Баллы"),
            listOf("Иванов Иван", "G101", "9", "36", "#REF!"),
            listOf("Петров Пётр", "G101", "8", "20", "#REF!"),
            listOf("Сидоров Сергей", "G202", "10", "40", "#REF!"),
        )
        val slice = GroupSliceExtractor.extract(
            tabName = "Ведомость",
            rows = rows,
            sampleFormulasByCol = mapOf(4 to "(0.9*#REF!+2*D2)/10"),
            userFullName = "Иванов Иван",
            userGroupCode = "G101",
        )

        assertTrue(slice.hasStudentRow)
        assertEquals(2, slice.peerCount) // Only G101 peers (excludes G202!)
        assertTrue(slice.sliceText.contains(">>> Я <<<"))
        assertTrue(slice.sliceText.contains("Студент 1"))
        assertTrue(slice.sliceText.contains("Формулы:"))
        assertTrue(slice.sliceText.contains("#REF!"))
        // Zero real student names leaked in sliceText!
        assertTrue(!slice.sliceText.contains("Иванов"))
        assertTrue(!slice.sliceText.contains("Петров"))
        assertTrue(!slice.sliceText.contains("Сидоров"))

        val (eval, err) = io.github.deedtm.omniterm.data.ai.JsonExtractor.parseAiSheetEvaluationWithError(
            """{"studentScore":45.0,"maxScore":60.0,"groupMedian":36.5,"groupMax":45.0,"studentPercentile":1.0,"gradeLabel":"","admissionStatus":"","laggingTasks":[],"summaryNote":"Сумма по ДЗ 1 и КР 1: 45/60"}""",
        )
        assertEquals(null, err)
        assertNotNull(eval)
        assertEquals(45.0, eval!!.studentScore!!, 0.01)
        assertEquals(36.5, eval.groupMedian!!, 0.01)
        assertEquals(1.0f, eval.studentPercentile!!, 0.01f)
    }
}
