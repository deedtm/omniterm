package io.github.deedtm.omniterm.data.parser.document

import io.github.deedtm.omniterm.core.text.MojibakeRepairer
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.TaskKind

/**
 * Pure-JVM structural extractor turning repaired PDF/document text and optional PDF outlines
 * into CanonicalMaterialIndex + actionable checklist candidates (0 LLM tokens).
 */
object PdfTextStructureExtractor {

    private val numberedQuestionRegex = Regex("""^\s*(\d{1,3})[.)]\s+(.{6,})$""")
    private val homeworkPartRegex = Regex("""^\s*(?:Часть|Part|Задание|Задача|ДЗ|Homework)\s*№?\s*([0-9]+(?:\.[0-9]+)?)\b(.*)$""", RegexOption.IGNORE_CASE)
    private val sectionRangeRegex = Regex("""(коллоквиум|экзамен|зач[её]т|модуль)\s*\(\s*(\d+)\s*[-–]\s*(\d+)\s*\)""", RegexOption.IGNORE_CASE)
    private val tocLineRegex = Regex("""^(?:\d+(?:\.\d+)*\.?\s+|Глава\s+\d+|§\s*\d+).{3,}$""", RegexOption.IGNORE_CASE)

    data class ExtractedCandidateTask(
        val title: String,
        val kind: TaskKind,
    )

    data class ExtractedDocumentResult(
        val index: CanonicalMaterialIndex,
        val compactText: String,
        val candidateTasks: List<ExtractedCandidateTask>,
    )

    fun extract(
        sourceId: String,
        sourceTitle: String,
        pageCount: Int,
        outlineItems: List<String>,
        repairedFirstPagesText: String,
        repairedFullTextForShortDoc: String?,
    ): ExtractedDocumentResult {
        val isLargeBook = pageCount > 12

        if (isLargeBook) {
            val cleanedOutline = outlineItems
                .map { MojibakeRepairer.repairIfNeeded(it).trim() }
                .filter { it.length >= 3 }
                .distinct()
                .take(80)

            val tocCandidates = cleanedOutline.ifEmpty {
                extractTocLines(repairedFirstPagesText)
            }

            val compact = buildString {
                appendLine("Большой документ/учебник ($pageCount стр.). Извлечено только оглавление:")
                tocCandidates.take(40).forEach { appendLine("- $it") }
            }.trim()

            return ExtractedDocumentResult(
                index = CanonicalMaterialIndex(
                    sourceId = sourceId,
                    sourceTitle = sourceTitle,
                    docKind = "TEXTBOOK_TOC",
                    pageCount = pageCount,
                    topics = tocCandidates.take(30),
                    tocOutline = tocCandidates,
                    compactSummary = compact.take(1600),
                ),
                compactText = compact,
                candidateTasks = emptyList(),
            )
        }

        val fullText = MojibakeRepairer.repairIfNeeded(
            repairedFullTextForShortDoc ?: repairedFirstPagesText,
        )
        val lines = fullText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        val sectionTags = detectSectionTags(fullText)
        val candidateTasks = extractShortDocTasks(lines, sourceTitle, sectionTags)
        val topics = candidateTasks.map { it.title }.take(25).ifEmpty {
            lines.take(15)
        }

        val compact = buildString {
            appendLine("Документ ($pageCount стр.). Основные пункты:")
            if (sectionTags.isNotEmpty()) {
                appendLine("Разделы: ${sectionTags.joinToString { "${it.label} (${it.start}–${it.end})" }}")
            }
            (candidateTasks.map { it.title }.ifEmpty { lines }).take(30).forEach {
                appendLine("- ${it.take(140)}")
            }
        }.trim()

        return ExtractedDocumentResult(
            index = CanonicalMaterialIndex(
                sourceId = sourceId,
                sourceTitle = sourceTitle,
                docKind = inferShortDocKind(sourceTitle, fullText),
                pageCount = pageCount,
                topics = topics,
                rulesExtracted = sectionTags.map { "${it.label}: вопросы ${it.start}–${it.end}" },
                compactSummary = compact.take(2000),
            ),
            compactText = fullText.take(6000),
            candidateTasks = candidateTasks,
        )
    }

    private data class QuestionSectionRange(val label: String, val start: Int, val end: Int)

    private fun detectSectionTags(text: String): List<QuestionSectionRange> {
        return sectionRangeRegex.findAll(text).mapNotNull { m ->
            val label = m.groupValues[1].replaceFirstChar { it.uppercase() }
            val start = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            val end = m.groupValues[3].toIntOrNull() ?: return@mapNotNull null
            QuestionSectionRange(label, start, end)
        }.toList()
    }

    private fun extractShortDocTasks(
        lines: List<String>,
        sourceTitle: String,
        sections: List<QuestionSectionRange>,
    ): List<ExtractedCandidateTask> {
        val result = mutableListOf<ExtractedCandidateTask>()
        val isExamList = sourceTitle.lowercase().let {
            it.contains("вопрос") || it.contains("экзамен") || it.contains("коллок") || it.contains("билет")
        } || sections.isNotEmpty()

        for (line in lines) {
            val qMatch = numberedQuestionRegex.matchEntire(line)
            if (qMatch != null) {
                val num = qMatch.groupValues[1].toIntOrNull()
                val body = qMatch.groupValues[2].trim().take(180)
                val secPrefix = if (num != null) {
                    sections.firstOrNull { num in it.start..it.end }?.label?.let { "[$it] " }.orEmpty()
                } else {
                    ""
                }
                val kind = if (isExamList) TaskKind.EXAM_QUESTION else TaskKind.HOMEWORK
                result.add(
                    ExtractedCandidateTask(
                        title = "$secPrefix${qMatch.groupValues[1]}. $body",
                        kind = kind,
                    ),
                )
                continue
            }

            val hwMatch = homeworkPartRegex.matchEntire(line)
            if (hwMatch != null) {
                val tail = hwMatch.groupValues[2].trim()
                val title = if (tail.isNotBlank()) "${line.take(180)}" else "Задание ${hwMatch.groupValues[1]}"
                result.add(ExtractedCandidateTask(title = title, kind = TaskKind.HOMEWORK))
            }
        }
        return result.distinctBy { it.title }.take(120)
    }

    private fun extractTocLines(firstPagesText: String): List<String> {
        val repaired = MojibakeRepairer.repairIfNeeded(firstPagesText)
        return repaired.lines()
            .map { it.trim().replace(Regex("\\s{2,}"), " ") }
            .filter { line ->
                line.length in 5..140 &&
                    (tocLineRegex.matches(line) || line.contains("....") || line.contains(". . ."))
            }
            .distinct()
            .take(60)
    }

    private fun inferShortDocKind(title: String, text: String): String {
        val combined = "${title.lowercase()} ${text.take(400).lowercase()}"
        return when {
            combined.contains("вопрос") || combined.contains("экзамен") || combined.contains("коллоквиум") -> "EXAM_QUESTIONS"
            combined.contains("часть ") || combined.contains("дз") || combined.contains("hw") -> "HOMEWORK_SHEET"
            else -> "SHORT_NOTES"
        }
    }
}
