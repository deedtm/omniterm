package io.github.deedtm.omniterm.data.parser.document

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.text.MojibakeRepairer
import io.github.deedtm.omniterm.data.parser.XmlStreamParser
import io.github.deedtm.omniterm.data.platform.PlatformEnvironment
import io.github.deedtm.omniterm.data.platform.unzipMatchingEntries
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex

/**
 * Pure-Kotlin DOCX / TXT / Markdown extractor (KMP commonMain, no heavy POI deps).
 */
class TextAndDocxParser(
    private val platform: PlatformEnvironment? = null,
) {
    data class ParsedTextDocument(
        val contentHash: String,
        val extracted: PdfTextStructureExtractor.ExtractedDocumentResult,
    )

    fun parseUri(
        sourceId: String,
        sourceTitle: String,
        uriString: String,
    ): ParsedTextDocument {
        val env = platform ?: error("PlatformEnvironment required for URI parsing")
        val bytes = env.readBytesFromUri(uriString)
            ?: error("Не удалось прочитать файл")
        val isDocx = sourceTitle.endsWith(".docx", ignoreCase = true) ||
            (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())
        return if (isDocx) {
            parseDocxBytes(sourceId, sourceTitle, bytes)
        } else {
            parsePlainText(sourceId, sourceTitle, bytes.decodeToString())
        }
    }

    fun parseDocxBytes(
        sourceId: String,
        sourceTitle: String,
        docxBytes: ByteArray,
    ): ParsedTextDocument {
        val contentHash = ContentHasher.sha256Bytes(docxBytes)
        val entries = unzipMatchingEntries(
            zipBytes = docxBytes,
            maxTotalBytes = 16L * 1024L * 1024L,
            filter = { it == "word/document.xml" },
        )
        val docXml = entries["word/document.xml"]
        val rawText = docXml?.let(::extractDocxParagraphs).orEmpty()
        val extracted = PdfTextStructureExtractor.extract(
            sourceId = sourceId,
            sourceTitle = sourceTitle,
            pageCount = 1,
            outlineItems = emptyList(),
            repairedFirstPagesText = rawText,
            repairedFullTextForShortDoc = rawText,
        )
        return ParsedTextDocument(
            contentHash = contentHash,
            extracted = extracted.copy(
                index = extracted.index.copy(docKind = "DOCX"),
            ),
        )
    }

    fun parsePlainText(
        sourceId: String,
        sourceTitle: String,
        rawText: String,
    ): ParsedTextDocument {
        val repaired = MojibakeRepairer.repairIfNeeded(rawText)
        val contentHash = ContentHasher.sha256(repaired)
        val extracted = PdfTextStructureExtractor.extract(
            sourceId = sourceId,
            sourceTitle = sourceTitle,
            pageCount = 1,
            outlineItems = emptyList(),
            repairedFirstPagesText = repaired,
            repairedFullTextForShortDoc = repaired,
        )
        return ParsedTextDocument(
            contentHash = contentHash,
            extracted = extracted.copy(
                index = CanonicalMaterialIndex(
                    sourceId = sourceId,
                    sourceTitle = sourceTitle,
                    docKind = "TEXT_MARKDOWN",
                    pageCount = 1,
                    topics = extracted.index.topics,
                    rulesExtracted = extracted.index.rulesExtracted,
                    compactSummary = extracted.index.compactSummary,
                ),
            ),
        )
    }

    private fun extractDocxParagraphs(xmlBytes: ByteArray): String {
        val out = StringBuilder()
        XmlStreamParser.parse(
            xmlBytes,
            object : XmlStreamParser.Handler {
                private var inText = false

                override fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {
                    when (localName) {
                        "t" -> inText = true
                        "tab" -> out.append('\t')
                        "br" -> out.append('\n')
                    }
                }

                override fun onCharacters(text: String) {
                    if (inText) out.append(text)
                }

                override fun onEndElement(localName: String, rawName: String) {
                    when (localName) {
                        "t" -> inText = false
                        "p" -> out.append('\n')
                    }
                }
            },
        )
        return out.toString()
    }
}
