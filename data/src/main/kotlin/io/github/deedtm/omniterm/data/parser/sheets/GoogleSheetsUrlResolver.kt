package io.github.deedtm.omniterm.data.parser.sheets

/**
 * Resolves standard Google Sheets URLs (/edit, /view, usp=sharing, /pubhtml, /pub) into
 * direct CSV and multi-tab XLSX export URLs.
 */
object GoogleSheetsUrlResolver {

    data class ResolvedSheetUrls(
        val csvUrl: String,
        val xlsxUrl: String?,
        val requestedGid: String?,
        val isPublishedLink: Boolean,
    )

    private val publishedRegex = Regex("""/spreadsheets/d/e/([^/?#]+)""")
    private val standardRegex = Regex("""/spreadsheets/d/([^/?#]+)""")
    private val gidRegex = Regex("""[?&#]gid=(\d+)""")

    fun resolve(rawUrl: String): ResolvedSheetUrls? {
        val trimmed = rawUrl.trim()
        if (!trimmed.contains("docs.google.com/spreadsheets", ignoreCase = true)) {
            return null
        }

        val gid = gidRegex.findAll(trimmed).lastOrNull()?.groupValues?.getOrNull(1)
        val pubMatch = publishedRegex.find(trimmed)
        if (pubMatch != null) {
            val pubId = pubMatch.groupValues[1]
            val csvUrl = buildString {
                append("https://docs.google.com/spreadsheets/d/e/$pubId/pub?output=csv")
                if (gid != null) append("&gid=$gid&single=true")
            }
            // Note: published d/e/... links often reject output=xlsx with HTTP 400 when single=true or restricted,
            // so we probe xlsx without single=true only when no specific gid is forced, and fall back to CSV.
            val xlsxUrl = if (gid == null) {
                "https://docs.google.com/spreadsheets/d/e/$pubId/pub?output=xlsx"
            } else {
                null
            }
            return ResolvedSheetUrls(
                csvUrl = csvUrl,
                xlsxUrl = xlsxUrl,
                requestedGid = gid,
                isPublishedLink = true,
            )
        }

        val stdMatch = standardRegex.find(trimmed) ?: return null
        val sheetId = stdMatch.groupValues[1]
        val csvUrl = buildString {
            append("https://docs.google.com/spreadsheets/d/$sheetId/export?format=csv")
            if (gid != null) append("&gid=$gid")
        }
        val xlsxUrl = "https://docs.google.com/spreadsheets/d/$sheetId/export?format=xlsx"
        return ResolvedSheetUrls(
            csvUrl = csvUrl,
            xlsxUrl = xlsxUrl,
            requestedGid = gid,
            isPublishedLink = false,
        )
    }
}
