package io.github.deedtm.omniterm.domain.model

/**
 * Deterministic, noise-filtered structural catalog of a spreadsheet workbook (primary + relevant secondary tabs).
 * Gives the AI compiler compact, verifiable IDs (C1..Cn for scalar columns, G1..Gm for task/problem groups)
 * so the LLM never guesses raw 0-based column indices or misses secondary tabs.
 */
enum class CatalogTabKind {
    GRADE_ROSTER,
    SYLLABUS_SCHEDULE,
}

data class CatalogScalarColumn(
    val id: String,
    val tabName: String,
    val isPrimaryTab: Boolean,
    val columnIndex: Int,
    val header: String,
    val studentRaw: String,
    val studentNumeric: Double? = null,
    val groupMedian: Double? = null,
    val maxScore: Double? = null,
    val colorBand: String = "",
    val isFormulaError: Boolean = false,
)

data class CatalogColumnGroup(
    val id: String,
    val tabName: String,
    val isPrimaryTab: Boolean,
    val title: String,
    val columnCount: Int,
    val studentFilledCount: Int,
    val studentNumericSum: Double? = null,
    val groupMedianFilled: Double? = null,
    val hasDelayColumns: Boolean = false,
    val sampleHeaders: List<String> = emptyList(),
    val colorSummary: String = "",
    val columns: List<MappedTaskColumn> = emptyList(),
)

data class SheetTabCatalog(
    val tabName: String,
    val isPrimary: Boolean,
    val kind: CatalogTabKind,
    val studentFound: Boolean = false,
    val groupPeerCount: Int = 0,
    val scalars: List<CatalogScalarColumn> = emptyList(),
    val groups: List<CatalogColumnGroup> = emptyList(),
    val extractedEvents: List<ExtractedSheetEvent> = emptyList(),
    val syllabusNotes: List<String> = emptyList(),
)

data class SheetSourceCatalog(
    val sourceId: String,
    val sourceTitle: String,
    val primaryTabName: String,
    val tabs: List<SheetTabCatalog> = emptyList(),
) {
    fun findScalar(id: String): CatalogScalarColumn? =
        tabs.asSequence().flatMap { it.scalars.asSequence() }.firstOrNull { it.id.equals(id, ignoreCase = true) }

    fun findGroup(id: String): CatalogColumnGroup? =
        tabs.asSequence().flatMap { it.groups.asSequence() }.firstOrNull { it.id.equals(id, ignoreCase = true) }
}
