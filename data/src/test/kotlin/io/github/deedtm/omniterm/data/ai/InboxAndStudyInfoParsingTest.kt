package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.StudyInfoCategory
import io.github.deedtm.omniterm.domain.model.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class InboxAndStudyInfoParsingTest {

    @Test
    fun `parses ADD_INFO_NOTE for both general and subject-specific announcements`() {
        val subjects = listOf(
            Subject(id = "sub_math", name = "Высшая математика"),
            Subject(id = "sub_alg", name = "Алгоритмы"),
        )
        val rawJson = """
            {
              "summary": "Найдены объявление и ссылка на материалы",
              "actions": [
                {
                  "type": "ADD_INFO_NOTE",
                  "subjectId": null,
                  "title": "График консультаций кафедры",
                  "detail": "Консультации проходят по четвергам в 16:30, ауд. 214",
                  "infoCategory": "ORG_INFO",
                  "sourceLabel": "Общий чат"
                },
                {
                  "type": "ADD_INFO_NOTE",
                  "subjectId": "sub_alg",
                  "title": "Слайды и конспекты лекций",
                  "detail": "Все материалы лежат на https://example.org/lectures",
                  "infoCategory": "LINK",
                  "sourceLabel": "Форум / Топик: Алгоритмы"
                }
              ]
            }
        """.trimIndent()

        val (result, error) = JsonExtractor.parseInboxProposalsWithError(
            rawContent = rawJson,
            subjects = subjects,
            metricsBySubjectId = emptyMap(),
        )

        assertEquals(null, error)
        assertNotNull(result)
        assertEquals(2, result!!.proposals.size)

        val general = result.proposals[0]
        assertEquals(InboxActionType.ADD_INFO_NOTE, general.type)
        assertEquals("", general.subjectId)
        assertEquals("Общее", general.subjectName)
        assertEquals(StudyInfoCategory.ORG_INFO, general.infoCategory)
        assertEquals("Общий чат", general.sourceLabel)

        val linked = result.proposals[1]
        assertEquals(InboxActionType.ADD_INFO_NOTE, linked.type)
        assertEquals("sub_alg", linked.subjectId)
        assertEquals("Алгоритмы", linked.subjectName)
        assertEquals(StudyInfoCategory.LINK, linked.infoCategory)
        assertEquals("Форум / Топик: Алгоритмы", linked.sourceLabel)
    }
}
