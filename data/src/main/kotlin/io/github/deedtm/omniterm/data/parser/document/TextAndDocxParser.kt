package io.github.deedtm.omniterm.data.parser.document

import android.content.Context
import android.net.Uri
import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.text.MojibakeRepairer
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Pure-Kotlin DOCX / TXT / Markdown extractor using ZipInputStream + SAX (no heavy POI deps).
 */
class TextAndDocxParser(
    private val context: Context? = null,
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
        val resolver = context?.contentResolver ?: error("Context required for URI parsing")
        val bytes = resolver.openInputStream(Uri.parse(uriString))?.use { it.readBytes() }
            ?: error("Не удалось прочитать файл")
        val isDocx = sourceTitle.endsWith(".docx", ignoreCase = true) ||
            (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())
        return if (isDocx) {
            parseDocxBytes(sourceId, sourceTitle, bytes)
        } else {
            parsePlainText(sourceId, sourceTitle, String(bytes, Charsets.UTF_8))
        }
    }

    fun parseDocxBytes(
        sourceId: String,
        sourceTitle: String,
        docxBytes: ByteArray,
    ): ParsedTextDocument {
        val contentHash = ContentHasher.sha256Bytes(docxBytes)
        var docXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(docxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.trimStart('/') == "word/document.xml") {
                    docXml = zis.readBytes()
                    break
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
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
        val sax = SAXParserFactory.newInstance().newSAXParser()
        sax.parse(
            ByteArrayInputStream(xmlBytes),
            object : DefaultHandler() {
                private var inText = false

                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "t" -> inText = true
                        "tab" -> out.append('\t')
                        "br" -> out.append('\n')
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inText) out.appendRange(ch, start, start + length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    when (qName?.substringAfter(':') ?: localName) {
                        "t" -> inText = false
                        "p" -> out.append('\n')
                    }
                }
            },
        )
        return out.toString()
    }
}
