package io.github.deedtm.omniterm.data

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.data.ai.AiJobManager
import io.github.deedtm.omniterm.data.ai.JsonExtractor
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.db.DiagnosticLogDao
import io.github.deedtm.omniterm.data.local.db.DiagnosticLogEntity
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.data.parser.web.HtmlScheduleImporter
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CourseImportance
import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.Subject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V54FeaturesTest {

    @Test
    fun `legacy Kimi config JSON migrates safely to DeepSeek without losing other fields`() {
        val legacyJson = """
            {
              "activeProvider": "KIMI_GLOBAL",
              "selectedModelByProvider": {
                "AICORE_LOCAL": "gemini-nano",
                "DEEPSEEK": "deepseek-v4-pro",
                "KIMI_GLOBAL": "kimi-k3",
                "KIMI_CN": "kimi-k3",
                "CUSTOM_OPENAI": "my-custom-model"
              },
              "customBaseUrl": "https://example.org/v1",
              "syncIntervalHours": 6
            }
        """.trimIndent()

        val decoded = PreferencesStore.decodeLlmConfigSafely(legacyJson)
        assertEquals(ProviderType.DEEPSEEK, decoded.activeProvider)
        assertEquals("deepseek-v4-pro", decoded.selectedModelByProvider[ProviderType.DEEPSEEK])
        assertEquals("my-custom-model", decoded.selectedModelByProvider[ProviderType.CUSTOM_OPENAI])
        assertEquals("https://example.org/v1", decoded.customBaseUrl)
        assertEquals(6, decoded.syncIntervalHours)
    }

    @Test
    fun `HtmlScheduleImporter extracts subjects hours and practice days from HTML schedule page`() {
        val html = """
            <html>
              <head><title>Расписание группы G-101</title></head>
              <body>
                <h2>Понедельник</h2>
                <table>
                  <tr><th>Время</th><th>Дисциплина</th><th>Тип</th><th>Аудитория</th></tr>
                  <tr><td>09:00-10:30</td><td>Линейная алгебра</td><td>Лекция</td><td>ауд. 201</td></tr>
                  <tr><td>10:45-12:15</td><td>Линейная алгебра</td><td>Практика</td><td>ауд. 305</td></tr>
                </table>
                <h2>Среда</h2>
                <table>
                  <tr><td>13:00-14:30</td><td>Операционные системы</td><td>Лабораторная</td><td>ауд. 412</td></tr>
                  <tr><td>14:45-16:15</td><td>Философия</td><td>Семинар</td><td>ауд. 110</td></tr>
                </table>
              </body>
            </html>
        """.trimIndent()

        val subjects = HtmlScheduleImporter.extractSubjectsFromHtml(html, groupCode = "G-101")
        assertEquals(3, subjects.size)

        val linalg = subjects.first { it.name == "Линейная алгебра" }
        assertEquals(3.0f, linalg.weeklyClassHours, 0.01f)
        assertEquals(listOf(1), linalg.classDaysOfWeek)

        val os = subjects.first { it.name == "Операционные системы" }
        assertEquals(listOf(3), os.classDaysOfWeek)

        val compact = HtmlScheduleImporter.toCompactScheduleText(html)
        assertTrue(compact.contains("Линейная алгебра"))
        assertTrue(compact.contains("Операционные системы"))
    }

    @Test
    fun `universal inbox parser supports settings updates source attach delete and same-batch linking`() {
        val existing = Subject(id = "sub-1", name = "Математический анализ")
        val rawAiJson = """
            {
              "summary": "Обновлены настройки матана и создан новый курс Физика с таблицей",
              "actions": [
                {
                  "type": "UPDATE_SUBJECT_SETTINGS",
                  "subjectId": "sub-1",
                  "title": "Обновить матан",
                  "detail": "Зачёт от 60 баллов",
                  "assessmentFormat": "PASS_FAIL",
                  "examIsoDate": "2027-01-20",
                  "submissionDaysOfWeek": [2, 5],
                  "passThreshold": "60",
                  "importance": "CRITICAL"
                },
                {
                  "type": "CREATE_SUBJECT",
                  "subjectName": "Физика",
                  "assessmentFormat": "GRADED",
                  "targetGrade": "5",
                  "submissionDaysOfWeek": [4]
                },
                {
                  "type": "ATTACH_SOURCE",
                  "subjectName": "Физика",
                  "title": "Ведомость физики",
                  "sheetUrl": "https://docs.google.com/spreadsheets/d/demo-sheet-1/edit",
                  "sourceType": "GOOGLE_SHEET_GRADES"
                },
                {
                  "type": "DELETE_SUBJECT",
                  "subjectId": "sub-1",
                  "title": "Удалить курс"
                }
              ]
            }
        """.trimIndent()

        val (parsed, err) = JsonExtractor.parseInboxProposalsWithError(
            rawContent = rawAiJson,
            subjects = listOf(existing),
            metricsBySubjectId = emptyMap(),
        )
        assertNotNull("Parse error: $err", parsed)
        val proposals = parsed!!.proposals
        assertEquals(4, proposals.size)

        val update = proposals[0]
        assertEquals(InboxActionType.UPDATE_SUBJECT_SETTINGS, update.type)
        assertEquals(AssessmentFormat.PASS_FAIL, update.assessmentFormat)
        assertEquals("2027-01-20", update.examIsoDate)
        assertEquals(listOf(2, 5), update.submissionDaysOfWeek)
        assertEquals("60", update.passThreshold)
        assertEquals(CourseImportance.CRITICAL, update.importance)

        val create = proposals[1]
        assertEquals(InboxActionType.CREATE_SUBJECT, create.type)
        assertEquals("Физика", create.subjectName)

        val attach = proposals[2]
        assertEquals(InboxActionType.ATTACH_SOURCE, attach.type)
        assertEquals("Физика", attach.subjectName)
        assertEquals(SourceType.GOOGLE_SHEET_GRADES, attach.sourceType)
        assertEquals("https://docs.google.com/spreadsheets/d/demo-sheet-1/edit", attach.sheetUrl)

        val del = proposals[3]
        assertEquals(InboxActionType.DELETE_SUBJECT, del.type)
        assertEquals("sub-1", del.subjectId)
    }

    @Test
    fun `AiJobManager runWithKeepAlive fires start stop and completion notification callbacks`() = runTest {
        val events = mutableListOf<String>()
        val dispatchers = object : DispatcherProvider {
            override val io: CoroutineDispatcher = Dispatchers.Unconfined
            override val default: CoroutineDispatcher = Dispatchers.Unconfined
            override val main: CoroutineDispatcher = Dispatchers.Unconfined
        }
        val fakeDao = object : DiagnosticLogDao {
            override fun observeLatest(): Flow<List<DiagnosticLogEntity>> = flowOf(emptyList())
            override suspend fun insert(entity: DiagnosticLogEntity) = Unit
            override suspend fun trimExcess() = Unit
            override suspend fun clearAll() = Unit
        }
        val manager = AiJobManager(
            dispatchers = dispatchers,
            logger = DiagnosticLogger(fakeDao, dispatchers),
            onKeepAliveStart = { events.add("start:$it") },
            onKeepAliveUpdate = { events.add("update:$it") },
            onKeepAliveStop = { events.add("stop") },
            onBackgroundCompleted = { title, body -> events.add("done:$title|$body") },
        )

        val result = manager.runWithKeepAlive(
            label = "Синк",
            notifyTitle = "Готово",
            summarize = { "OK-$it" },
        ) {
            42
        }

        assertEquals(42, result)
        assertEquals(listOf("start:Синк", "stop", "done:Готово|OK-42"), events)
        assertFalse(events.any { it.startsWith("update:") })
    }

    @Test
    fun `SemVerComparator and GitHubUpdateChecker detect newer release and pick matching ABI APK`() {
        assertTrue(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("v0.6.0", "0.5.0"))
        assertTrue(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("0.10.0", "0.9.5"))
        assertTrue(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("v0.5.1-alpha", "0.5-alpha"))
        assertTrue(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("v0.6-beta", "0.5.1-alpha"))
        assertFalse(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("v0.5-alpha", "0.5-alpha"))
        assertFalse(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("v0.5.0", "0.5.0"))
        assertFalse(io.github.deedtm.omniterm.core.text.SemVerComparator.isNewer("0.4.9", "0.5.0"))

        val releaseJson = """
            {
              "tag_name": "v0.6.0",
              "name": "OmniTerm 0.6.0",
              "body": "Улучшения универсальности и багфиксы",
              "html_url": "https://github.com/deedtm/omniterm/releases/tag/v0.6.0",
              "assets": [
                {"name": "OmniTerm-0.6.0-armeabi-v7a.apk", "browser_download_url": "https://example.com/v7a.apk"},
                {"name": "OmniTerm-0.6.0-arm64-v8a.apk", "browser_download_url": "https://example.com/arm64.apk"},
                {"name": "OmniTerm-0.6.0-x86_64.apk", "browser_download_url": "https://example.com/x86_64.apk"}
              ]
            }
        """.trimIndent()

        val res = io.github.deedtm.omniterm.data.update.GitHubUpdateChecker.parseLatestRelease(
            rawJson = releaseJson,
            currentVersion = "0.5.0",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            fallbackReleasesUrl = "https://github.com/deedtm/omniterm/releases",
        )
        val info = (res as io.github.deedtm.omniterm.core.result.AppResult.Success).value
        assertTrue(info.isUpdateAvailable)
        assertEquals("0.6.0", info.latestVersion)
        assertEquals("arm64-v8a", info.matchedAbi)
        assertEquals("https://example.com/arm64.apk", info.apkDownloadUrl)
    }

    @Test
    fun `isLocalFileAccessError detects MediaDocumentsProvider Permission Denial and ignores unrelated errors`() {
        val safError = SecurityException(
            "Permission Denial: opening provider com.android.providers.media.MediaDocumentsProvider " +
                "from ProcessRecord{abc123} requires that you obtain access using ACTION_OPEN_DOCUMENT or related APIs",
        )
        assertTrue(io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl.isLocalFileAccessError(safError))
        assertTrue(
            io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl.isLocalFileAccessError(
                IllegalStateException("Не удалось открыть PDF-файл"),
            ),
        )
        assertTrue(
            io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl.isLocalFileAccessError(
                RuntimeException("wrapped", java.io.FileNotFoundException("missing")),
            ),
        )
        assertFalse(
            io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl.isLocalFileAccessError(
                IllegalArgumentException("Corrupt PDF header"),
            ),
        )

        val sanitized = io.github.deedtm.omniterm.data.platform.AndroidPlatformEnvironment
            .sanitizeAttachedFileName("../../dir/Algebra-Notes (1).pdf")
        assertEquals("Algebra-Notes__1_.pdf", sanitized)
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("/"))
    }
}
