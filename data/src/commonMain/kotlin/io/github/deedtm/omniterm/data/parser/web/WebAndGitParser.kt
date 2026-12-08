package io.github.deedtm.omniterm.data.parser.web

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import com.fleeksoft.ksoup.Ksoup

/**
 * Parses course pages, MediaWiki sites, GitHub READMEs, and self-hosted Gitea repositories
 * into compact CanonicalMaterialIndex + candidate checklist tasks.
 */
class WebAndGitParser(
    private val httpClient: HttpClient,
) {
    data class ParsedWebSource(
        val contentHash: String,
        val index: CanonicalMaterialIndex,
        val compactText: String,
        val candidateTasks: List<Pair<String, TaskKind>>,
    )

    suspend fun fetchAndParse(
        sourceId: String,
        sourceTitle: String,
        rawUrl: String,
        isGitRepo: Boolean,
    ): ParsedWebSource {
        val url = rawUrl.trim()
        val githubRawCandidates = if (isGitRepo || url.contains("github.com/", ignoreCase = true)) {
            buildGitHubRawReadmeCandidates(url)
        } else {
            emptyList()
        }

        for (rawReadmeUrl in githubRawCandidates) {
            val md = runCatching { fetchTextWithHttpsFallback(rawReadmeUrl) }.getOrNull()
            if (!md.isNullOrBlank()) {
                return parseMarkdownRepo(sourceId, sourceTitle, md)
            }
        }

        val html = fetchTextWithHttpsFallback(url)
        return parseHtml(sourceId, sourceTitle, url, html, isGitRepo)
    }

    fun parseHtml(
        sourceId: String,
        sourceTitle: String,
        url: String,
        html: String,
        isGitRepo: Boolean,
    ): ParsedWebSource {
        val doc = Ksoup.parse(html, url)
        doc.select("script, style, nav, footer, .mw-editsection, #mw-navigation, #mw-panel").remove()

        val root = doc.selectFirst("#mw-content-text .mw-parser-output")
            ?: doc.selectFirst("#mw-content-text")
            ?: doc.selectFirst(".markdown-body, .markup, article, main")
            ?: doc.body()

        val pageTitle = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() } ?: sourceTitle
        val headings = root.select("h1, h2, h3, h4")
            .map { it.text().trim() }
            .filter { it.length >= 3 }
            .distinct()

        val listTasks = root.select("li")
            .map { it.text().trim().replace(Regex("\\s+"), " ") }
            .filter { it.length in 6..180 }

        val tableLines = root.select("table tr").mapNotNull { tr ->
            val cells = tr.select("th, td").map { it.text().trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotBlank() }
            if (cells.size >= 2) cells.take(6).joinToString(" | ") else null
        }

        val candidateTasks = mutableListOf<Pair<String, TaskKind>>()
        val hwRegex = Regex("""(дз|домашнее задание|лаб|hw|lab|task|тема)\s*[№#-]?\s*\d+""", RegexOption.IGNORE_CASE)

        headings.forEach { h ->
            if (hwRegex.containsMatchIn(h)) {
                candidateTasks.add(h.take(180) to TaskKind.HOMEWORK)
            }
        }
        tableLines.forEach { line ->
            if (hwRegex.containsMatchIn(line)) {
                candidateTasks.add(line.take(180) to TaskKind.HOMEWORK)
            }
        }
        listTasks.forEach { item ->
            if (hwRegex.containsMatchIn(item) || item.contains("дедлайн", ignoreCase = true)) {
                candidateTasks.add(item.take(180) to TaskKind.HOMEWORK)
            }
        }

        val bodyText = root.text().replace(Regex("\\s+"), " ").trim()
        val compact = buildString {
            appendLine("Страница: $pageTitle")
            if (headings.isNotEmpty()) {
                appendLine("Разделы: ${headings.take(16).joinToString(" | ")}")
            }
            if (tableLines.isNotEmpty()) {
                appendLine("Таблица курса:")
                tableLines.take(25).forEach { appendLine("- $it") }
            } else {
                appendLine(bodyText.take(2500))
            }
        }.trim()

        val docKind = when {
            isGitRepo || url.contains("/git/") -> "GIT_REPO"
            doc.selectFirst("#mw-content-text") != null -> "MEDIAWIKI"
            else -> "COURSE_WEB"
        }

        return ParsedWebSource(
            contentHash = ContentHasher.sha256(compact),
            index = CanonicalMaterialIndex(
                sourceId = sourceId,
                sourceTitle = sourceTitle,
                docKind = docKind,
                topics = headings.take(25).ifEmpty { tableLines.take(15) },
                compactSummary = compact.take(2000),
            ),
            compactText = compact.take(5000),
            candidateTasks = candidateTasks.distinctBy { it.first }.take(80),
        )
    }

    private fun parseMarkdownRepo(
        sourceId: String,
        sourceTitle: String,
        markdown: String,
    ): ParsedWebSource {
        val lines = markdown.lines().map { it.trim() }
        val headings = lines.filter { it.startsWith("#") }
            .map { it.trimStart('#', ' ').trim() }
            .filter { it.isNotBlank() }
        val hwRegex = Regex("""(дз|домашнее задание|hw|lab|task)\s*[№#-]?\s*\d+""", RegexOption.IGNORE_CASE)
        val tasks = headings.filter { hwRegex.containsMatchIn(it) }
            .map { it.take(180) to TaskKind.HOMEWORK }
            .distinctBy { it.first }
            .take(80)

        val compact = markdown.take(2500)
        return ParsedWebSource(
            contentHash = ContentHasher.sha256(markdown),
            index = CanonicalMaterialIndex(
                sourceId = sourceId,
                sourceTitle = sourceTitle,
                docKind = "GIT_README",
                topics = headings.take(25),
                compactSummary = compact.take(2000),
            ),
            compactText = markdown.take(5000),
            candidateTasks = tasks,
        )
    }

    private suspend fun fetchTextWithHttpsFallback(url: String): String {
        return try {
            doGet(url)
        } catch (firstEx: Exception) {
            if (url.startsWith("http://", ignoreCase = true)) {
                val httpsUrl = "https://" + url.removePrefix("http://")
                doGet(httpsUrl)
            } else {
                throw firstEx
            }
        }
    }

    private suspend fun doGet(url: String): String {
        val response = httpClient.get(url) {
            header("User-Agent", "OmniTerm/1.0 (Android Study Planner)")
        }
        if (!response.status.isSuccess()) {
            error("HTTP ${response.status.value} при загрузке $url")
        }
        return response.bodyAsText()
    }

    private fun buildGitHubRawReadmeCandidates(url: String): List<String> {
        val match = Regex("""github\.com/([^/]+)/([^/?#]+)""").find(url) ?: return emptyList()
        val owner = match.groupValues[1]
        val repo = match.groupValues[2].removeSuffix(".git")
        return listOf(
            "https://raw.githubusercontent.com/$owner/$repo/main/README.md",
            "https://raw.githubusercontent.com/$owner/$repo/master/README.md",
        )
    }
}
