package io.github.deedtm.omniterm.core

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.core.text.CellColorAnalyzer
import io.github.deedtm.omniterm.core.text.ExamDateParser
import io.github.deedtm.omniterm.core.text.ExamSubjectCandidate
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.core.text.MojibakeRepairer
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.core.text.VolatileCellFilter
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreUtilitiesTest {

    @Test
    fun `fuzzy name matcher handles 3-word 2-word yo-ye and initials`() {
        val query = "Ковалёв Артем Андреевич"
        assertTrue(abs(1.0 - FuzzyNameMatcher.matchScore(query, "Ковалев Артем Андреевич")) < 0.001)
        assertTrue(FuzzyNameMatcher.matchScore(query, "Ковалёв Артем") >= 0.90)
        assertTrue(FuzzyNameMatcher.matchScore(query, "Артем Ковалев") >= 0.90)
        assertTrue(FuzzyNameMatcher.matchScore(query, "Ковалёв А.А.") >= 0.84)
        // Different patronymic must not match
        assertTrue(abs(0.0 - FuzzyNameMatcher.matchScore(query, "Ковалев Артем Викторович")) < 0.001)
        // Surname-only must not falsely match
        assertTrue(abs(0.0 - FuzzyNameMatcher.matchScore(query, "Ковалев")) < 0.001)
    }

    @Test
    fun `group matcher normalizes cyrillic and latin homoglyphs`() {
        assertTrue(FuzzyNameMatcher.groupsMatch("K901", "К901"))
        assertTrue(FuzzyNameMatcher.groupsMatch("M9101", "М9101"))
        assertTrue(FuzzyNameMatcher.groupsMatch("м-9101", "M9101"))
        assertFalse(FuzzyNameMatcher.groupsMatch("M9101", "M9102"))
    }

    @Test
    fun `mojibake repairer fixes cp1251 latex output without harming clean utf8`() {
        // "Линейная алгебра" encoded as Windows-1251 and misread as ISO-8859-1
        val garbled = "\u00CB\u00E8\u00ED\u00E5\u00E9\u00ED\u00E0\u00FF \u00E0\u00EB\u00E3\u00E5\u00E1\u00F0\u00E0"
        assertEquals("Линейная алгебра", MojibakeRepairer.repairIfNeeded(garbled))

        val clean = "Математический анализ: пределы и интегралы ∑ ∫"
        assertEquals(clean, MojibakeRepairer.repairIfNeeded(clean))
    }

    @Test
    fun `prompt anonymizer removes target student peers and group code`() {
        val headers = listOf("ФИО", "Группа", "Итог")
        val targetRow = listOf("Воробьёв Денис Олегович", "M9901", "52")
        val peers = listOf(
            listOf("Сидоров Пётр Ильич", "М9901", "61"),
            listOf("Кузнецова Анна Игоревна", "M9901", "48"),
        )
        val masked = PromptAnonymizer.anonymizeSampleRows(
            headers = headers,
            targetRow = targetRow,
            peerRows = peers,
            userFullName = "Воробьев Денис Олегович",
            userGroupCode = "M9901",
            candidateNameColumn = 0,
            candidateGroupColumn = 1,
        )
        val joined = masked.rows.flatten().joinToString(" ")
        assertFalse(joined.contains("Воробь", ignoreCase = true))
        assertFalse(joined.contains("Сидоров", ignoreCase = true))
        assertFalse(joined.contains("Кузнецова", ignoreCase = true))
        assertFalse(joined.contains("9901"))
        assertTrue(joined.contains(PromptAnonymizer.TARGET_STUDENT_TOKEN))
        assertTrue(joined.contains(PromptAnonymizer.TARGET_GROUP_TOKEN))
        assertTrue(joined.contains("PEER_1"))
        assertTrue(joined.contains("PEER_2"))
    }

    @Test
    fun `hasher and token estimator are deterministic`() {
        assertEquals(ContentHasher.sha256("abc"), ContentHasher.sha256("abc"))
        assertTrue(TokenEstimator.estimateTokens("Привет мир") > TokenEstimator.estimateTokens("Hi"))
        assertTrue(abs(0.0 - TokenEstimator.estimateCostUsd("gemini-nano", 1000, 0, 500)) < 0.0001)
        assertTrue(TokenEstimator.estimateCostUsd("deepseek-flash", 1_000_000, 500_000, 100_000) > 0.0)
    }

    @Test
    fun `volatile cell filter strips update timestamps while keeping meaningful labels`() {
        assertTrue(VolatileCellFilter.isVolatileMetadataCell("Обновлено: 2026-30-11 13:38"))
        assertTrue(VolatileCellFilter.isVolatileMetadataCell("Last updated: 2026-11-30"))
        assertTrue(VolatileCellFilter.isVolatileMetadataCell("2026-11-30 14:00"))
        assertFalse(VolatileCellFilter.isVolatileMetadataCell("Мидтерм"))
        assertFalse(VolatileCellFilter.isVolatileMetadataCell("57.9"))

        val stripped = VolatileCellFilter.stripVolatileCells(listOf("Студент", "Обновлено: 2026-30-11 13:38", "Семестр"))
        assertEquals(listOf("Студент", "", "Семестр"), stripped)
    }

    @Test
    fun `cell color analyzer classifies green yellow red blue and ignores neutral`() {
        assertNull(CellColorAnalyzer.analyze("#FFFFFF"))
        assertNull(CellColorAnalyzer.analyze("#E5E7EB"))

        val red = CellColorAnalyzer.analyze("FFE53935")
        assertNotNull(red)
        assertEquals(CellColorAnalyzer.ColorHealthBand.CRITICAL_RED, red.band)
        assertTrue(red.healthScore <= -0.60f)
        assertTrue(red.textDescriptionRu.contains("красн", ignoreCase = true))

        val green = CellColorAnalyzer.analyze("#38B000")
        assertNotNull(green)
        assertEquals(CellColorAnalyzer.ColorHealthBand.EXCELLENT_GREEN, green.band)
        assertTrue(green.healthScore >= 0.60f)
        assertTrue(green.textDescriptionRu.contains("зел", ignoreCase = true))

        val yellow = CellColorAnalyzer.analyze("#FFF176")
        assertNotNull(yellow)
        assertEquals(CellColorAnalyzer.ColorHealthBand.MIXED_YELLOW, yellow.band)

        val blue = CellColorAnalyzer.analyze("#42A5F5")
        assertNotNull(blue)
        assertEquals(CellColorAnalyzer.ColorHealthBand.INFO_BLUE, blue.band)
    }

    @Test
    fun `exam date parser handles rollovers Russian months ISO and batch lines`() {
        val ref = LocalDate(2026, 11, 30)

        assertEquals(LocalDate(2027, 1, 15), ExamDateParser.parseSingleDate("15.01", ref))
        assertEquals(LocalDate(2026, 12, 25), ExamDateParser.parseSingleDate("25.12", ref))
        assertEquals(LocalDate(2027, 1, 18), ExamDateParser.parseSingleDate("18 января", ref))
        assertEquals(LocalDate(2027, 2, 5), ExamDateParser.parseSingleDate("5 фев 2027 г.", ref))
        assertEquals(LocalDate(2027, 1, 22), ExamDateParser.parseSingleDate("2027-01-22", ref))
        assertNull(ExamDateParser.parseSingleDate("без даты", ref))

        val candidates = listOf(
            ExamSubjectCandidate(id = "s1", name = "Линейная алгебра"),
            ExamSubjectCandidate(id = "s2", name = "Дискретная математика"),
            ExamSubjectCandidate(id = "s3", name = "Программирование"),
        )
        val rawBatch = """
            Алгебра — 15.01
            Дискретка 20 января 2027
            Программирование: 25.01 (10:00)
            Неизвестный курс — 10.02
        """.trimIndent()

        val parsed = ExamDateParser.parseBatchLines(rawBatch, candidates, ref)
        assertEquals(4, parsed.size)
        assertEquals("s1", parsed[0].subjectId)
        assertEquals(LocalDate(2027, 1, 15), parsed[0].date)
        assertEquals("s2", parsed[1].subjectId)
        assertEquals(LocalDate(2027, 1, 20), parsed[1].date)
        assertEquals("s3", parsed[2].subjectId)
        assertEquals(LocalDate(2027, 1, 25), parsed[2].date)
        assertNull(parsed[3].subjectId)
    }

    @Test
    fun `number formatter and date time utils work identically in KMP commonTest`() {
        assertEquals("12.5", io.github.deedtm.omniterm.core.text.NumberFormatter.formatDecimal(12.54, 1))
        assertEquals("-0.05", io.github.deedtm.omniterm.core.text.NumberFormatter.formatDecimal(-0.05, 2))
        assertEquals("42", io.github.deedtm.omniterm.core.text.NumberFormatter.formatCompactDecimal(42.0, 2))
        assertEquals("42.5", io.github.deedtm.omniterm.core.text.NumberFormatter.formatCompactDecimal(42.50, 2))
        assertEquals("#1E1B4B", io.github.deedtm.omniterm.core.text.NumberFormatter.formatHexRgb(0x1E, 0x1B, 0x4B))

        val date = LocalDate(2026, 12, 8)
        val epochDay = date.toEpochDays()
        assertEquals("2026-12-08", io.github.deedtm.omniterm.core.time.DateTimeUtils.formatIsoDate(epochDay))
        assertEquals("08.12.2026", io.github.deedtm.omniterm.core.time.DateTimeUtils.formatRuDate(epochDay))
        assertEquals(2, io.github.deedtm.omniterm.core.time.DateTimeUtils.isoDayOfWeek(epochDay))
    }

    @Test
    fun `sheet coord utils converts letters indices and A1 refs accurately`() {
        assertEquals("A", SheetCoordUtils.indexToColLetters(0))
        assertEquals("Z", SheetCoordUtils.indexToColLetters(25))
        assertEquals("AA", SheetCoordUtils.indexToColLetters(26))
        assertEquals("AQ", SheetCoordUtils.indexToColLetters(42))
        assertEquals("DR", SheetCoordUtils.indexToColLetters(121))
        assertEquals("DS", SheetCoordUtils.indexToColLetters(122))
        assertEquals("", SheetCoordUtils.indexToColLetters(-1))

        assertEquals(0, SheetCoordUtils.colLettersToIndex("A"))
        assertEquals(42, SheetCoordUtils.colLettersToIndex("aq"))
        assertEquals(121, SheetCoordUtils.colLettersToIndex("DR"))
        assertEquals(122, SheetCoordUtils.colLettersToIndex("DS"))
        assertNull(SheetCoordUtils.colLettersToIndex(""))
        assertNull(SheetCoordUtils.colLettersToIndex("A1"))

        assertEquals("DR7", SheetCoordUtils.formatA1(6, 121))
        assertEquals(6 to 121, SheetCoordUtils.parseA1("DR7"))
        assertEquals(6 to 122, SheetCoordUtils.parseA1("\$DS\$7"))
        assertEquals(2 to 1, SheetCoordUtils.parseA1("b3"))
        assertNull(SheetCoordUtils.parseA1("DR0"))
        assertNull(SheetCoordUtils.parseA1("invalid"))
    }

    @Test
    fun `exam date parser rejects decimal scores and fractions without year`() {
        val ref = LocalDate(2026, 12, 26)

        // Student decimal scores / fractions must NEVER parse as May 1 or similar dates
        assertNull(ExamDateParser.parseSingleDate("1.5", ref))
        assertNull(ExamDateParser.parseSingleDate("1.0", ref))
        assertNull(ExamDateParser.parseSingleDate("0.5", ref))
        assertNull(ExamDateParser.parseSingleDate("2.5", ref))
        assertNull(ExamDateParser.parseSingleDate("10.5", ref))
        assertNull(ExamDateParser.parseSingleDate("1/5", ref))
        assertNull(ExamDateParser.parseSingleDate("3/5", ref))
        assertNull(ExamDateParser.parseSingleDate("Домашнее задание №5 · 1.0 · 1.5", ref))

        // Valid Russian dates and explicit-year dates must still parse cleanly
        assertEquals(LocalDate(2027, 1, 15), ExamDateParser.parseSingleDate("15.01", ref))
        assertEquals(LocalDate(2027, 5, 1), ExamDateParser.parseSingleDate("01.05", ref))
        assertEquals(LocalDate(2027, 5, 5), ExamDateParser.parseSingleDate("5.05", ref))
        assertEquals(LocalDate(2026, 12, 22), ExamDateParser.parseSingleDate("22.12", ref))
        assertEquals(LocalDate(2027, 5, 1), ExamDateParser.parseSingleDate("1.5.2027", ref))
        // Skips decimal score "1.5" and picks real date "22.12"
        assertEquals(LocalDate(2026, 12, 22), ExamDateParser.parseSingleDate("Балл 1.5, сдача 22.12", ref))
    }
}
