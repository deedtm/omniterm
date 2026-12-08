package io.github.deedtm.omniterm.data

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.ai.JsonExtractor
import io.github.deedtm.omniterm.data.ai.OpenAiCompatibleLlmProvider
import io.github.deedtm.omniterm.data.parser.document.PdfTextStructureExtractor
import io.github.deedtm.omniterm.data.parser.document.TextAndDocxParser
import io.github.deedtm.omniterm.data.parser.web.WebAndGitParser
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CatalogColumnGroup
import io.github.deedtm.omniterm.domain.model.CatalogScalarColumn
import io.github.deedtm.omniterm.domain.model.CatalogTabKind
import io.github.deedtm.omniterm.domain.model.CourseScoringMode
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.CourseWidgetType
import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.MappedTaskColumn
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SheetSourceCatalog
import io.github.deedtm.omniterm.domain.model.SheetTabCatalog
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectFactKind
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import io.github.deedtm.omniterm.domain.model.TrackerExtractionMode
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocsWebAndLlmTest {

    private val testDispatchers = object : DispatcherProvider {
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
    }

    @Test
    fun `pdf extractor extracts numbered exam questions repairs mojibake and keeps large books toc-only`() {
        val rawText = """
            Вопросы к экзамену
            коллоквиум (1-2) экзамен (3-4)
            1. Понятие множества и операции над множествами.
            2. Предел последовательности и теорема Вейерштрасса.
            3. Непрерывность функции на отрезке.
            4. Производная и формула Тейлора.
        """.trimIndent()
        val garbled = rawText.toByteArray(charset("windows-1251")).toString(Charsets.ISO_8859_1)

        val shortRes = PdfTextStructureExtractor.extract(
            sourceId = "p1",
            sourceTitle = "Вопросы матан 1 семестр",
            pageCount = 2,
            outlineItems = emptyList(),
            repairedFirstPagesText = garbled,
            repairedFullTextForShortDoc = garbled,
        )
        assertEquals("EXAM_QUESTIONS", shortRes.index.docKind)
        assertEquals(4, shortRes.candidateTasks.size)
        assertTrue(shortRes.candidateTasks[0].title.startsWith("[Коллоквиум] 1."))
        assertTrue(shortRes.candidateTasks[2].title.startsWith("[Экзамен] 3."))
        assertEquals(TaskKind.EXAM_QUESTION, shortRes.candidateTasks[0].kind)

        val bigBook = PdfTextStructureExtractor.extract(
            sourceId = "p2",
            sourceTitle = "Большой учебник",
            pageCount = 753,
            outlineItems = listOf("Глава 1. Введение", "Глава 2. Пределы"),
            repairedFirstPagesText = "Длинный сырой текст не должен попасть в сводку",
            repairedFullTextForShortDoc = null,
        )
        assertEquals("TEXTBOOK_TOC", bigBook.index.docKind)
        assertEquals(listOf("Глава 1. Введение", "Глава 2. Пределы"), bigBook.index.tocOutline)
        assertTrue(bigBook.candidateTasks.isEmpty())
    }

    @Test
    fun `text and docx parser handles in-memory docx paragraphs`() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(
                """
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body>
                    <w:p><w:r><w:t>Домашнее задание 1</w:t></w:r></w:p>
                    <w:p><w:r><w:t>1. Доказать ассоциативность композиции.</w:t></w:r></w:p>
                  </w:body>
                </w:document>
                """.trimIndent().toByteArray(Charsets.UTF_8),
            )
            zos.closeEntry()
        }
        val parsed = TextAndDocxParser().parseDocxBytes("d1", "hw1.docx", baos.toByteArray())
        assertEquals("DOCX", parsed.extracted.index.docKind)
        assertTrue(parsed.extracted.candidateTasks.any { it.title.contains("ассоциативность") })
    }

    @Test
    fun `web parser handles mediawiki and gitea html layouts`() {
        val parser = WebAndGitParser(HttpClient(MockEngine { respond("") }))
        val wikiHtml = """
            <html><body>
              <h1 id="firstHeading">Список заданий по курсу</h1>
              <div id="mw-content-text"><div class="mw-parser-output">
                <h2>ДЗ 1. Булевы функции</h2>
                <ul><li>Задача 1. Построить СДНФ (дедлайн 10.12)</li></ul>
              </div></div>
            </body></html>
        """.trimIndent()
        val wikiRes = parser.parseHtml("w1", "Wiki", "https://example.edu/wiki", wikiHtml, isGitRepo = false)
        assertEquals("MEDIAWIKI", wikiRes.index.docKind)
        assertTrue(wikiRes.candidateTasks.any { it.first.contains("ДЗ 1") })

        val giteaHtml = """
            <html><body>
              <h1>course-intro</h1>
              <div class="markdown-body">
                <h3>Домашнее задание 3. Реверс</h3>
                <p>Запустите тесты локально.</p>
              </div>
            </body></html>
        """.trimIndent()
        val gitRes = parser.parseHtml("g1", "Git", "https://example.edu/git/org/repo", giteaHtml, isGitRepo = true)
        assertEquals("GIT_REPO", gitRes.index.docKind)
        assertTrue(gitRes.candidateTasks.any { it.first.contains("Домашнее задание 3") })
    }

    @Test
    fun `openai compatible provider handles deepseek cache hits fenced json and http errors`() = runTest {
        var attempt = 0
        val mockEngine = MockEngine { request ->
            attempt++
            when (request.url.encodedPath) {
                "/v1/models" -> respond(
                    content = """{"data":[{"id":"deepseek-flash"},{"id":"deepseek-v4-pro"}]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                "/v1/chat/completions" -> {
                    respond(
                        content = """
                            {
                              "id": "cmp_1",
                              "model": "deepseek-flash",
                              "choices": [{
                                "message": {
                                  "content": "```json\n{\"executiveSummary\":\"Фокус на алгебру\",\"allocations\":[{\"subjectName\":\"Алгебра\",\"weeklyHours\":8.0,\"priorityRank\":1}],\"prioritizedTasks\":[],\"weakSpots\":[],\"strongSpots\":[],\"tacticalAdvice\":[]}\n```"
                                }
                              }],
                              "usage": {
                                "prompt_tokens": 1200,
                                "completion_tokens": 180,
                                "prompt_cache_hit_tokens": 900
                              }
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                else -> respond("Not found", HttpStatusCode.NotFound)
            }
        }

        val provider = OpenAiCompatibleLlmProvider(
            httpClient = HttpClient(mockEngine),
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "DeepSeek",
            baseUrlProvider = { "https://api.deepseek.com/v1" },
            apiKeyProvider = { "sk-test-secret" },
            fallbackModels = listOf("deepseek-flash"),
        )

        val modelsRes = provider.listModels()
        assertTrue(modelsRes is AppResult.Success)
        assertEquals(listOf("deepseek-flash", "deepseek-v4-pro"), modelsRes.getOrNull())

        val chatRes = provider.completeJson("sys", "usr", "deepseek-flash")
        assertTrue(chatRes is AppResult.Success)
        val raw = chatRes.getOrNull()!!
        assertEquals(1200, raw.promptTokens)
        assertEquals(900, raw.cachedPromptTokens)

        val parsedLegacyPlan = JsonExtractor.parsePlan(
            rawContent = raw.content,
            id = "p1",
            generatedAtEpochMs = 100L,
            providerId = "DEEPSEEK",
            modelId = raw.modelUsed,
            dossierHash = "abc",
            promptTokens = raw.promptTokens,
            cachedPromptTokens = raw.cachedPromptTokens,
            completionTokens = raw.completionTokens,
            estimatedCostUsd = 0.001,
        )
        assertNotNull(parsedLegacyPlan)
        assertEquals("Фокус на алгебру", parsedLegacyPlan!!.executiveSummary)
        assertEquals(100, parsedLegacyPlan.allocations.first().sharePercent)

        val v2Json = """
            {"executiveSummary":"План v2","allocations":[{"subjectName":"Алгебра","sharePercent":60,"priorityRank":1},{"subjectName":"История","sharePercent":40,"priorityRank":2}],"prioritizedTasks":[{"subjectName":"Алгебра","taskTitle":"ЛР-1","effort":"S","priority":"HIGH","rationale":"барьер"}],"weakSpots":[],"strongSpots":[],"tacticalAdvice":[]}
        """.trimIndent()
        val parsedV2 = JsonExtractor.parsePlan(v2Json, "p2", 200L, "DEEPSEEK", "deepseek-flash", "def", 10, 0, 10, 0.0)
        assertNotNull(parsedV2)
        assertEquals(60, parsedV2!!.allocations[0].sharePercent)
        assertEquals("S", parsedV2.prioritizedTasks[0].effort)
    }

    @Test
    fun `openai provider maps 401 and 429 cleanly`() = runTest {
        val authFailEngine = MockEngine {
            respond("Unauthorized", HttpStatusCode.Unauthorized)
        }
        val provider = OpenAiCompatibleLlmProvider(
            httpClient = HttpClient(authFailEngine),
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "Kimi",
            baseUrlProvider = { "https://api.moonshot.ai/v1" },
            apiKeyProvider = { "bad-key" },
            fallbackModels = listOf("kimi-k3"),
        )
        val res = provider.completeJson("s", "u", "kimi-k3")
        assertTrue(res is AppResult.Failure && res.error is AppError.AuthInvalid)
    }

    @Test
    fun `json extractor repairs internal quotes truncation mid-key mid-string and parses compact schema`() {
        // 1. Unescaped internal ASCII quotes inside Russian string + raw newline
        val brokenQuotes = """
            ```json
            {
              "executiveSummary": "Ситуация по курсу в "темпе" и под контролем",
              "allocations": [
                {"subjectName": "Алгебра", "sharePercent": 100, "statusNote": "Все "ок", но есть дз"}
              ],
              "prioritizedTasks": [
                {"subjectName": "Алгебра", "taskTitle": "Дорешать лист 3", "priority": "HIGH"}
              ]
            }
            ```
        """.trimIndent()
        val (planQuotes, errQuotes) = JsonExtractor.parsePlanWithError(
            rawContent = brokenQuotes,
            id = "p1",
            generatedAtEpochMs = 1L,
            providerId = "AICORE_LOCAL",
            modelId = "nano-v3",
            dossierHash = "h",
            promptTokens = 100,
            cachedPromptTokens = 0,
            completionTokens = 80,
            estimatedCostUsd = 0.0,
        )
        assertNotNull(errQuotes, planQuotes)
        assertTrue(planQuotes!!.executiveSummary.contains("темпе"))
        assertEquals(1, planQuotes.allocations.size)

        // 2. Truncated mid-key (`,"st`), after closed key without colon (`,"statusNote"`), after colon (`,"k":`), and mid-string
        val truncatedCases = listOf(
            """{"executiveSummary":"Краткий итог","allocations":[{"subjectName":"ДМ","sharePercent":60},{"subjectName":"Прога","sharePercent":40,"st""",
            """{"executiveSummary":"Краткий итог","allocations":[{"subjectName":"ДМ","sharePercent":60,"statusNote"""",
            """{"executiveSummary":"Краткий итог","allocations":[{"subjectName":"ДМ","sharePercent":60,"statusNote":""",
            """{"executiveSummary":"Краткий итог","allocations":[{"subjectName":"ДМ","sharePercent":60,"statusNote":"В темпе, но есть """,
        )
        truncatedCases.forEach { raw ->
            val (plan, err) = JsonExtractor.parsePlanWithError(
                rawContent = raw,
                id = "p-trunc",
                generatedAtEpochMs = 1L,
                providerId = "AICORE_LOCAL",
                modelId = "nano-v3",
                dossierHash = "h",
                promptTokens = 100,
                cachedPromptTokens = 0,
                completionTokens = 900,
                estimatedCostUsd = 0.0,
            )
            assertNotNull("Failed on truncated JSON: $raw (err=$err)", plan)
            assertEquals("Краткий итог", plan!!.executiveSummary)
            assertTrue(plan.allocations.isNotEmpty())
        }

        // 3. Lenient compact 9-field SheetSchemaMapping without taskColumns
        val compactMappingRaw = """{"sheetKind":"GRADE_TABLE","headerRowCount":2,"dataStartRow":2,"nameColumnIndex":1,"groupColumnIndex":2,"totalScoreColumnIndex":8,"maxTotalScore":100.0}"""
        val (mapping, mapErr) = JsonExtractor.parseSheetMappingWithError(
            rawContent = compactMappingRaw,
            headerFingerprint = "fp",
            generatedBy = "AICORE_LOCAL",
        )
        assertNotNull(mapErr, mapping)
        assertEquals(2, mapping!!.headerRowCount)
        assertEquals(1, mapping.nameColumnIndex)
        assertEquals(8, mapping.totalScoreColumnIndex)
        assertTrue(mapping.taskColumns.isEmpty())
    }

    @Test
    fun `deepseek thinking empty content or json-mode whitespace retries cleanly and succeeds`() = runTest {
        var callCount = 0
        val retryBodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            callCount++
            retryBodies += (request.body as io.ktor.http.content.TextContent).text
            when (callCount) {
                1 -> respond(
                    content = """
                        {
                          "model": "deepseek-flash",
                          "choices": [{
                            "finish_reason": "length",
                            "message": {
                              "content": "",
                              "reasoning_content": "Internal thinking tokens exhausted max_tokens..."
                            }
                          }],
                          "usage": {"prompt_tokens": 900, "completion_tokens": 1600}
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> respond(
                    content = """
                        {
                          "model": "deepseek-flash",
                          "choices": [{
                            "finish_reason": "stop",
                            "message": {
                              "content": "{\"executiveSummary\":\"Повтор успешен\",\"allocations\":[{\"subjectName\":\"Алгебра\",\"sharePercent\":100}],\"prioritizedTasks\":[]}"
                            }
                          }],
                          "usage": {"prompt_tokens": 900, "completion_tokens": 120}
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val provider = OpenAiCompatibleLlmProvider(
            httpClient = HttpClient(engine),
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "DeepSeek API",
            baseUrlProvider = { "https://api.deepseek.com/v1" },
            apiKeyProvider = { "sk-test" },
            fallbackModels = listOf("deepseek-flash"),
        )

        val res = provider.completeJson("sys JSON", "usr JSON", "deepseek-flash", maxOutputTokens = 1600)
        assertTrue("Expected retry success, got $res", res is AppResult.Success)
        assertEquals(2, callCount)
        assertTrue(retryBodies[0].contains("\"response_format\":{\"type\":\"json_object\"}"))
        assertTrue(retryBodies[0].contains("\"reasoning_effort\":\"low\""))
        assertTrue(retryBodies[1].contains("\"reasoning_effort\":\"none\""))
        assertTrue(!retryBodies[1].contains("\"response_format\""))

        // Case 2: whitespace content from DeepSeek JSON-mode failure + HTTP 400 on reasoning_effort
        var step = 0
        val engine400AndSpaces = MockEngine {
            step++
            when (step) {
                1 -> respond(
                    content = """{"error":{"message":"Unknown parameter: reasoning_effort"}}""",
                    status = HttpStatusCode.BadRequest,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                2 -> respond(
                    content = """{"model":"custom-model","choices":[{"finish_reason":"stop","message":{"content":"     "}}]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> respond(
                    content = """{"model":"custom-model","choices":[{"finish_reason":"stop","message":{"content":"{\"ok\":true}"}}]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val customDeepSeek = OpenAiCompatibleLlmProvider(
            httpClient = HttpClient(engine400AndSpaces),
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "Custom",
            baseUrlProvider = { "https://api.deepseek.com/v1" },
            apiKeyProvider = { "sk-test" },
            fallbackModels = listOf("deepseek-flash"),
        )
        val res2 = customDeepSeek.completeJson("sys JSON", "usr JSON", "deepseek-flash")
        assertTrue(res2 is AppResult.Success)
        assertEquals("{\"ok\":true}", res2.getOrNull()?.content)
        assertEquals(3, step)
    }

    @Test
    fun `full sheet review json parses sumScoreColumnIndices color evaluation and upcoming events`() {
        val raw = """
            ```json
            {
              "sheetKind": "GRADE_TABLE",
              "headerRowCount": 2,
              "dataStartRow": 2,
              "nameColumnIndex": 0,
              "totalScoreColumnIndex": null,
              "totalScoreMode": "SUM_OF_COLUMNS",
              "sumScoreColumnIndices": [4, 9, 14],
              "useColorBasedEvaluation": true,
              "taskColumns": [{"columnIndex": 55, "title": "HW-15", "category": "Домашки"}],
              "upcomingEvents": [
                {"title": "Контрольная 2", "dueIsoDate": "2026-12-10", "kind": "TEST", "notes": "Лист: Расписание"},
                {"title": "Лабораторная 3", "dueIsoDate": "2026-12-18", "kind": "LAB"}
              ],
              "sheetNotes": "Автомат от 80 баллов"
            }
            ```
        """.trimIndent()
        val (review, err) = JsonExtractor.parseSheetReviewWithError(
            rawContent = raw,
            headerFingerprint = "fp2",
            generatedBy = "DEEPSEEK",
        )
        assertNotNull("Expected valid review parse, got err=$err", review)
        val mapping = review!!.mapping
        assertEquals(TotalScoreMode.SUM_OF_COLUMNS, mapping.totalScoreMode)
        assertEquals(listOf(4, 9, 14), mapping.sumScoreColumnIndices)
        assertTrue(mapping.useColorBasedEvaluation)
        assertEquals("Автомат от 80 баллов", mapping.sheetNotes)
        assertEquals(2, review.upcomingEvents.size)
        assertEquals(TaskKind.TEST, review.upcomingEvents[0].kind)
        assertEquals("2026-12-18", review.upcomingEvents[1].dueIsoDate)
        assertEquals(TaskKind.LAB, review.upcomingEvents[1].kind)
        assertEquals(2, mapping.extractedEvents.size)
    }

    @Test
    fun `course blueprint v2 resolves catalog ids across primary and secondary tabs and drops undated events`() {
        val catalog = SheetSourceCatalog(
            sourceId = "src_sheet_1",
            sourceTitle = "Ведомость курса",
            primaryTabName = "Результаты",
            tabs = listOf(
                SheetTabCatalog(
                    tabName = "Результаты",
                    isPrimary = true,
                    kind = CatalogTabKind.GRADE_ROSTER,
                    studentFound = true,
                    groupPeerCount = 22,
                    scalars = listOf(
                        CatalogScalarColumn("C1", "Результаты", true, 2, "Итог", "42", 42.0, 40.0),
                        CatalogScalarColumn("C2", "Результаты", true, 3, "Оценка", "F - E"),
                        CatalogScalarColumn("C3", "Результаты", true, 4, "Сломанный итог", "#REF!", isFormulaError = true),
                    ),
                ),
                SheetTabCatalog(
                    tabName = "Ответы",
                    isPrimary = false,
                    kind = CatalogTabKind.GRADE_ROSTER,
                    studentFound = true,
                    groupPeerCount = 22,
                    scalars = listOf(
                        CatalogScalarColumn("C4", "Ответы", false, 5, "Итог2", "18", 18.0, 15.0),
                    ),
                    groups = listOf(
                        CatalogColumnGroup(
                            id = "G1",
                            tabName = "Ответы",
                            isPrimaryTab = false,
                            title = "Задачи",
                            columnCount = 3,
                            studentFilledCount = 2,
                            columns = listOf(
                                MappedTaskColumn(6, "1.1"),
                                MappedTaskColumn(7, "1.2"),
                                MappedTaskColumn(8, "1.3"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val baseline = SheetSchemaMapping(nameColumnIndex = 0, groupColumnIndex = 1, headerFingerprint = "fp_s1")

        val raw = """
            ```json
            {
              "assessmentFormat": "PASS_FAIL",
              "scoringMode": "NUMERIC",
              "passThreshold": 60.0,
              "shortRule": "Зачёт от 60 баллов и барьер 140 задач на вкладке «Ответы».",
              "taskPolicy": "CONTINUOUS_POOL",
              "trackPeerComparison": true,
              "trackOpenTasks": true,
              "ignoreMidSemesterFailGrade": true,
              "sheetBindings": [
                {
                  "sourceId": "src_sheet_1",
                  "scoreMode": "SUM",
                  "scoreColumnIds": ["C1", "C3", "C4", "C99"],
                  "gradeColumnId": "C2",
                  "activeTaskGroupIds": []
                }
              ],
              "trackers": [
                {
                  "id": "barrier_tasks",
                  "title": "Задачи на барьер",
                  "unit": "задач",
                  "target": 140.0,
                  "maxWeeklyRate": 20.0,
                  "isBarrier": true,
                  "sourceId": "src_sheet_1",
                  "bindingId": "G1",
                  "extractMode": "COUNT_FILLED"
                }
              ],
              "upcomingEvents": [
                {"title": "Рубежный тест", "dueIsoDate": "2026-12-15", "kind": "TEST"},
                {"title": "Вопрос к экзамену без даты", "dueIsoDate": null, "kind": "EXAM"}
              ]
            }
            ```
        """.trimIndent()
        val (parsed, err) = JsonExtractor.parseCourseBlueprintWithError(
            rawContent = raw,
            generatedBy = "DEEPSEEK",
            generatedAtEpochMs = 1000L,
            catalogsBySourceId = mapOf("src_sheet_1" to catalog),
            baselinesBySourceId = mapOf("src_sheet_1" to baseline),
        )
        assertNotNull("Expected valid CourseBlueprint v2, got err=$err", parsed)
        val bp = parsed!!.blueprint
        assertEquals(2, bp.version)
        assertEquals(AssessmentFormat.PASS_FAIL, bp.assessmentFormat)
        assertEquals(CourseScoringMode.NUMERIC, bp.scoringMode)
        assertEquals(60.0, bp.passThresholdScore ?: 0.0, 0.01)
        assertEquals(TaskRetakePolicy.CONTINUOUS_POOL, bp.urgencyPolicy.defaultTaskPolicy)
        // CONTINUOUS_POOL forces trackLaggingTasks = false even if LLM suggested true
        assertTrue(!bp.urgencyPolicy.trackLaggingTasks)
        val visibleWidgets = bp.widgets.filter { it.visible }.map { it.type }
        assertEquals(
            listOf(CourseWidgetType.STATUS, CourseWidgetType.PACE_BARRIERS, CourseWidgetType.UPCOMING_EVENTS),
            visibleWidgets,
        )
        // Tracker strictly resolved to secondary tab "Ответы" + columns [6, 7, 8]
        assertEquals(1, bp.autoTrackers.size)
        assertEquals("Ответы", bp.autoTrackers[0].tabName)
        assertEquals(TrackerExtractionMode.COUNT_COMPLETED_COLUMNS, bp.autoTrackers[0].mode)
        assertEquals(listOf(6, 7, 8), bp.autoTrackers[0].columnIndices)
        // Undated exam question filtered out; only dated test kept
        assertEquals(1, bp.upcomingEvents.size)
        assertEquals(TaskKind.TEST, bp.upcomingEvents[0].kind)
        // Cross-tab score refs ignore broken formula C3 and hallucinated C99, keeping valid C1 (primary) + C4 (Ответы)
        val sheetMap = parsed.sheetMappingsBySourceId["src_sheet_1"]!!
        assertEquals(TotalScoreMode.SUM_OF_COLUMNS, sheetMap.totalScoreMode)
        assertEquals(2, sheetMap.crossTabScoreRefs.size)
        assertEquals(null, sheetMap.crossTabScoreRefs[0].tabName)
        assertEquals(2, sheetMap.crossTabScoreRefs[0].columnIndex)
        assertEquals("Ответы", sheetMap.crossTabScoreRefs[1].tabName)
        assertEquals(5, sheetMap.crossTabScoreRefs[1].columnIndex)
        assertEquals("fp_s1", sheetMap.headerFingerprint)
    }

    @Test
    fun `inbox json parser resolves one-off sheet fact deadline metric adjustment and temperature`() {
        val subjects = listOf(
            Subject(id = "sub_alg", name = "Алгебра"),
            Subject(id = "sub_dm", name = "Дискретная математика"),
        )
        val metrics = mapOf(
            "sub_dm" to listOf(
                SubjectMetric(id = "m_bar", subjectId = "sub_dm", title = "Задачи", unit = "задач", targetNumeric = 140.0),
            ),
        )
        val raw = """
            {
              "summary": "Разобрано 4 обновления",
              "actions": [
                {"type": "ADD_FACT", "subjectId": "sub_alg", "title": "КР-2", "detail": "балл=8/10, мед=6.5", "factKind": "ONE_OFF_RESULT"},
                {"type": "ADD_DEADLINE", "subjectId": "sub_dm", "title": "Лабораторная 3", "dueIsoDate": "2026-12-18", "taskKind": "LAB", "hasLatePenalty": true},
                {"type": "ADJUST_METRIC", "subjectId": "sub_dm", "title": "Устные задачи", "metricId": "m_bar", "metricDelta": 5.0},
                {"type": "SET_TEMPERATURE", "subjectId": "sub_alg", "title": "Статус", "temperature": "BURNING"}
              ]
            }
        """.trimIndent()
        val (res, err) = JsonExtractor.parseInboxProposalsWithError(raw, subjects, metrics)
        assertNotNull("Expected valid InboxParseResult, got err=$err", res)
        assertEquals(4, res!!.proposals.size)
        assertEquals(InboxActionType.ADD_FACT, res.proposals[0].type)
        assertEquals(SubjectFactKind.ONE_OFF_RESULT, res.proposals[0].factKind)
        assertEquals(InboxActionType.ADD_DEADLINE, res.proposals[1].type)
        assertEquals("2026-12-18", res.proposals[1].dueIsoDate)
        assertEquals(InboxActionType.ADJUST_METRIC, res.proposals[2].type)
        assertEquals("m_bar", res.proposals[2].metricId)
        assertEquals(5.0, res.proposals[2].metricDelta ?: 0.0, 0.01)
        assertEquals(InboxActionType.SET_TEMPERATURE, res.proposals[3].type)
        assertEquals(CourseTemperature.BURNING, res.proposals[3].temperature)
    }

    @Test
    fun `cloud balance fetch supports deepseek kimi openrouter and handles errors cleanly`() = runTest {
        val seenUrls = mutableListOf<String>()
        val engine = MockEngine { request ->
            val url = request.url.toString()
            seenUrls += url
            when {
                url == "https://api.deepseek.com/user/balance" -> respond(
                    content = """
                        {
                          "is_available": true,
                          "balance_infos": [
                            {"currency":"USD","total_balance":"12.40","granted_balance":"2.40","topped_up_balance":"10.00"}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                url == "https://api.moonshot.ai/v1/users/me/balance" -> respond(
                    content = """{"code":0,"status":true,"data":{"available_balance":49.50,"voucher_balance":40.0,"cash_balance":9.5}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                url == "https://api.moonshot.cn/v1/users/me/balance" -> respond(
                    content = """{"code":0,"status":true,"data":{"available_balance":18.25,"voucher_balance":0.0,"cash_balance":18.25}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                url == "https://openrouter.ai/api/v1/credits" -> respond(
                    content = """{"error":{"code":403,"message":"Only management keys"}}""",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                url == "https://openrouter.ai/api/v1/key" -> respond(
                    content = """{"data":{"limit":20.0,"limit_remaining":14.75,"usage":5.25}}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                url.contains("unauthorized") -> respond(
                    content = """{"error":"bad key"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                else -> respond(
                    content = "{}",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val http = HttpClient(engine)

        val deepseek = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "DeepSeek API",
            baseUrlProvider = { "https://api.deepseek.com/v1" },
            apiKeyProvider = { "sk-ds" },
            fallbackModels = emptyList(),
        )
        val dsRes = deepseek.fetchBalance() as ProviderBalanceState.Available
        assertEquals("$12.40", dsRes.formattedBalance)
        assertTrue(dsRes.details.contains("грант"))
        assertTrue(!dsRes.isLowOrEmpty)
        assertTrue("https://api.deepseek.com/user/balance" in seenUrls)

        val kimiGlobal = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "Kimi GL",
            baseUrlProvider = { "https://api.moonshot.ai/v1" },
            apiKeyProvider = { "sk-km" },
            fallbackModels = emptyList(),
        )
        val kmGlRes = kimiGlobal.fetchBalance() as ProviderBalanceState.Available
        assertEquals("$49.50", kmGlRes.formattedBalance)
        assertTrue(kmGlRes.details.contains("ваучер"))

        val kimiCn = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "Kimi CN",
            baseUrlProvider = { "https://api.moonshot.cn/v1" },
            apiKeyProvider = { "sk-kmcn" },
            fallbackModels = emptyList(),
        )
        val kmCnRes = kimiCn.fetchBalance() as ProviderBalanceState.Available
        assertEquals("¥18.25", kmCnRes.formattedBalance)

        val openRouter = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "OpenRouter",
            baseUrlProvider = { "https://openrouter.ai/api/v1" },
            apiKeyProvider = { "sk-or" },
            fallbackModels = emptyList(),
        )
        val orRes = openRouter.fetchBalance() as ProviderBalanceState.Available
        assertEquals("$14.75", orRes.formattedBalance)
        assertTrue(orRes.details.contains("$5.25"))

        val genericOpenAi = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "Custom",
            baseUrlProvider = { "https://api.openai.com/v1" },
            apiKeyProvider = { "sk-oai" },
            fallbackModels = emptyList(),
        )
        assertTrue(genericOpenAi.fetchBalance() is ProviderBalanceState.Unsupported)

        val blankKey = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "DeepSeek API",
            baseUrlProvider = { "https://api.deepseek.com/v1" },
            apiKeyProvider = { "" },
            fallbackModels = emptyList(),
        )
        assertEquals(ProviderBalanceState.MissingKey, blankKey.fetchBalance())

        val badKey = OpenAiCompatibleLlmProvider(
            httpClient = http,
            dispatchers = testDispatchers,
            logger = null,
            providerDisplayName = "DeepSeek API",
            baseUrlProvider = { "https://api.deepseek.com/unauthorized/v1" },
            apiKeyProvider = { "bad" },
            fallbackModels = emptyList(),
        )
        assertTrue(badKey.fetchBalance() is ProviderBalanceState.Error)
    }
}
