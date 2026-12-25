package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoreResilienceAndJsonRepairTest {

    @Test
    fun `repairs truncated aicore plan json ending with stray quote after tacticalAdvice`() {
        val broken = """
```json
{"executiveSummary":"В ближайшие 3-7 дней необходимо сосредоточиться на подготовке к защите по Python и выполнении заданий по ДМ.", "allocations":[{"subjectName":"python-course","temperature":"BURNING","priorityRank":1,"statusNote":"Защита через неделю."}, {"subjectName":"ДМ","temperature":"ATTENTION","priorityRank":2,"statusNote":"Выполнять задания."}],"prioritizedTasks":[{"subjectName":"python-course","taskTitle":"Просмотреть теорию", "dueHint":"до Ср (2 д.)","effort":"M","priority":"CRITICAL","rationale":"Подготовка к защите."}],"tacticalAdvice":["Не паниковать по поводу промежуточного FX."]"}"}
```
        """.trimIndent()

        val (plan, err) = JsonExtractor.parsePlanWithError(
            rawContent = broken,
            id = "p1",
            generatedAtEpochMs = 1_000L,
            providerId = "AICORE_LOCAL",
            modelId = "nano-v3",
            dossierHash = "h1",
            promptTokens = 900,
            cachedPromptTokens = 0,
            completionTokens = 877,
            estimatedCostUsd = 0.0,
        )

        assertNotNull("Expected repaired or salvaged plan, got error=$err", plan)
        assertTrue(plan!!.executiveSummary.contains("Python"))
        assertEquals(2, plan.allocations.size)
        assertEquals(1, plan.prioritizedTasks.size)
    }

    @Test
    fun `salvages partial plan cut mid-string inside prioritizedTasks`() {
        val truncated = """
            {"executiveSummary":"Спокойная неделя, один приоритет.","allocations":[{"subjectName":"Алгоритмы","temperature":"CALM","priorityRank":1,"statusNote":"Всё ровно."}],"prioritizedTasks":[{"subjectName":"ДМ","taskTitle":"Выполнить 5 задач по списку","dueHin
        """.trimIndent()

        val (plan, err) = JsonExtractor.parsePlanWithError(
            rawContent = truncated,
            id = "p2",
            generatedAtEpochMs = 2_000L,
            providerId = "AICORE_LOCAL",
            modelId = "nano-v3",
            dossierHash = "h2",
            promptTokens = 800,
            cachedPromptTokens = 0,
            completionTokens = 520,
            estimatedCostUsd = 0.0,
        )

        assertNotNull("Expected salvaged plan, got error=$err", plan)
        assertTrue(plan!!.executiveSummary.contains("Спокойная"))
        assertEquals(1, plan.allocations.size)
    }

    @Test
    fun `parses upsert_memory resolve_memory and mark_course_completed inbox actions`() {
        val raw = """
            {
              "summary": "Обновления по курсу",
              "actions": [
                {"type": "UPSERT_MEMORY", "subjectName": "Алгоритмы", "title": "КР-2 проверена", "detail": "9 из 10", "memoryCategory": "RESULT_OVERRIDE", "topicKey": "kr_2"},
                {"type": "RESOLVE_MEMORY", "subjectName": "Алгоритмы", "title": "Готовиться к КР-2", "topicKey": "kr_2"},
                {"type": "MARK_COURSE_COMPLETED", "subjectName": "Английский", "title": "Зачёт получен"}
              ]
            }
        """.trimIndent()

        val subjects = listOf(
            Subject(id = "s_alg", name = "Алгоритмы"),
            Subject(id = "s_eng", name = "Английский"),
        )
        val (parsed, err) = JsonExtractor.parseInboxProposalsWithError(
            rawContent = raw,
            subjects = subjects,
            metricsBySubjectId = emptyMap(),
        )
        assertNotNull("Expected parsed inbox result, got error=$err", parsed)
        val types = parsed!!.proposals.map { it.type }
        assertTrue(InboxActionType.UPSERT_MEMORY in types)
        assertTrue(InboxActionType.RESOLVE_MEMORY in types)
        assertTrue(InboxActionType.MARK_COURSE_COMPLETED in types)
        val upsert = parsed.proposals.first { it.type == InboxActionType.UPSERT_MEMORY }
        assertEquals("9 из 10", upsert.detail)
    }
}
