package io.github.deedtm.omniterm.data.parser.document

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.text.MojibakeRepairer
import io.github.deedtm.omniterm.data.platform.ParsedPdf
import io.github.deedtm.omniterm.data.platform.PdfDocumentReader
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Reads local PDFs selected via SAF or copied into app-private storage without loading
 * large textbooks (>12 pages) into full-text memory.
 */
class PdfDocumentParser(
    private val context: Context,
) : PdfDocumentReader {

    override fun parse(
        sourceId: String,
        sourceTitle: String,
        uriString: String,
    ): ParsedPdf {
        val uri = Uri.parse(uriString)
        val stream = when (uri.scheme) {
            "file" -> uri.path?.let { File(it).takeIf { f -> f.isFile && f.canRead() }?.inputStream() }
            else -> context.contentResolver.openInputStream(uri)
        } ?: error("Не удалось открыть PDF-файл")
        val rawBytes = stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_PDF_BYTES) {
                    error("PDF-файл превышает ограничение ${MAX_PDF_BYTES / (1024L * 1024L)} МБ")
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
        val contentHash = ContentHasher.sha256Bytes(rawBytes)

        PDDocument.load(rawBytes).use { doc ->
            val pages = doc.numberOfPages
            val outline = extractOutlineTitles(doc)

            val firstPagesStripper = PDFTextStripper().apply {
                startPage = 1
                endPage = pages.coerceAtMost(12)
            }
            val firstPagesText = MojibakeRepairer.repairIfNeeded(firstPagesStripper.getText(doc))

            val fullText = if (pages <= 12) firstPagesText else null
            val extracted = PdfTextStructureExtractor.extract(
                sourceId = sourceId,
                sourceTitle = sourceTitle,
                pageCount = pages,
                outlineItems = outline,
                repairedFirstPagesText = firstPagesText,
                repairedFullTextForShortDoc = fullText,
            )
            return ParsedPdf(contentHash = contentHash, extracted = extracted)
        }
    }

    private fun extractOutlineTitles(doc: PDDocument): List<String> {
        val root = doc.documentCatalog?.documentOutline ?: return emptyList()
        val titles = mutableListOf<String>()

        fun walk(item: PDOutlineItem?, depth: Int) {
            var current = item
            while (current != null && titles.size < 100) {
                val title = current.title?.trim()
                if (!title.isNullOrBlank()) {
                    val prefix = "  ".repeat(depth.coerceAtMost(2))
                    titles.add("$prefix$title")
                }
                walk(current.firstChild, depth + 1)
                current = current.nextSibling
            }
        }

        walk(root.firstChild, 0)
        return titles
    }

    companion object {
        private const val MAX_PDF_BYTES = 32L * 1024L * 1024L
    }
}
