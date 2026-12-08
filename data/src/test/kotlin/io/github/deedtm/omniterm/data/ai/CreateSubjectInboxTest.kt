package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.InboxActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CreateSubjectInboxTest {

    @Test
    fun `parses CREATE_SUBJECT proposals even when semester has no subjects yet`() {
        val rawJson = """
            {
              "summary": "Добавлены два предмета из расписания",
              "actions": [
                {
                  "type": "CREATE_SUBJECT",
                  "subjectName": "Математический анализ",
                  "title": "Математический анализ",
                  "detail": "Экзамен + 2 контрольные, допуск от 60 баллов",
                  "assessmentFormat": "GRADED",
                  "targetGrade": "5",
                  "examIsoDate": "2026-12-22",
                  "submissionDaysOfWeek": [2, 5, 2, 9]
                },
                {
                  "type": "CREATE_SUBJECT",
                  "subjectName": "Физическая культура",
                  "assessmentFormat": "PASS_FAIL",
                  "detail": "Зачёт по посещаемости",
                  "submissionDaysOfWeek": [4]
                }
              ]
            }
        """.trimIndent()

        val (result, err) = JsonExtractor.parseInboxProposalsWithError(
            rawContent = rawJson,
            subjects = emptyList(),
            metricsBySubjectId = emptyMap(),
        )

        assertNull(err)
        assertNotNull(result)
        assertEquals(2, result!!.proposals.size)

        val math = result.proposals[0]
        assertEquals(InboxActionType.CREATE_SUBJECT, math.type)
        assertEquals("Математический анализ", math.subjectName)
        assertEquals(AssessmentFormat.GRADED, math.assessmentFormat)
        assertEquals("5", math.targetGrade)
        assertEquals("2026-12-22", math.examIsoDate)
        assertEquals(listOf(2, 5), math.submissionDaysOfWeek)

        val pe = result.proposals[1]
        assertEquals(InboxActionType.CREATE_SUBJECT, pe.type)
        assertEquals("Физическая культура", pe.subjectName)
        assertEquals(AssessmentFormat.PASS_FAIL, pe.assessmentFormat)
        assertEquals(listOf(4), pe.submissionDaysOfWeek)
    }
}
