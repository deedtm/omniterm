package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SheetKind {
    GRADE_TABLE,
    SYLLABUS_TABLE,
}

@Serializable
enum class TotalScoreMode {
    SINGLE_COLUMN,
    SUM_OF_COLUMNS,
    NONE,
}

@Serializable
enum class PinnedCellRole {
    TOTAL_SCORE,
    MAX_SCORE,
    GRADE,
    ADMISSION,
    EXTRA_METRIC,
}

@Serializable
data class SheetCellRef(
    val tabName: String? = null,
    val rowIndex: Int,
    val colIndex: Int,
    val a1Ref: String = "",
    val label: String = "",
    val role: PinnedCellRole = PinnedCellRole.TOTAL_SCORE,
    val isStudentRowRelative: Boolean = true,
)

@Serializable
data class TabColumnRef(
    val tabName: String? = null,
    val columnIndex: Int,
    val headerHint: String = "",
)

@Serializable
data class ExtractedSheetEvent(
    val title: String,
    val dueIsoDate: String? = null,
    val kind: TaskKind = TaskKind.OTHER,
    val notes: String = "",
)

@Serializable
data class MappedTaskColumn(
    val columnIndex: Int,
    val title: String,
    val category: String = "",
    val maxScore: Double? = null,
    val delayColumnIndex: Int? = null,
    val retakePolicy: TaskRetakePolicy = TaskRetakePolicy.UNKNOWN,
)

/**
 * Extract-once column adapter describing how to parse a heterogeneous Google Sheet
 * locally at zero LLM cost on subsequent syncs, including cross-tab score/grade bindings.
 */
@Serializable
data class SheetSchemaMapping(
    val sheetKind: SheetKind = SheetKind.GRADE_TABLE,
    val headerRowCount: Int = 1,
    val dataStartRow: Int = 1,
    val nameColumnIndex: Int = 0,
    val groupColumnIndex: Int? = null,
    val totalScoreColumnIndex: Int? = null,
    val totalScoreMode: TotalScoreMode = TotalScoreMode.SINGLE_COLUMN,
    val sumScoreColumnIndices: List<Int> = emptyList(),
    val crossTabScoreRefs: List<TabColumnRef> = emptyList(),
    val crossTabGradeRef: TabColumnRef? = null,
    val crossTabAdmissionRef: TabColumnRef? = null,
    val maxTotalScore: Double? = null,
    val gradeColumnIndex: Int? = null,
    val admissionColumnIndex: Int? = null,
    val commentColumnIndices: List<Int> = emptyList(),
    val taskColumns: List<MappedTaskColumn> = emptyList(),
    val useColorBasedEvaluation: Boolean = false,
    val defaultTaskRetakePolicy: TaskRetakePolicy = TaskRetakePolicy.UNKNOWN,
    val sheetNotes: String = "",
    val extractedEvents: List<ExtractedSheetEvent> = emptyList(),
    val headerFingerprint: String = "",
    val generatedBy: String = "HEURISTIC",
    val studentRowIndex: Int? = null,
    val pinnedScoreCell: SheetCellRef? = null,
    val pinnedSumScoreCells: List<SheetCellRef> = emptyList(),
    val pinnedMaxScoreCell: SheetCellRef? = null,
    val pinnedGradeCell: SheetCellRef? = null,
    val pinnedAdmissionCell: SheetCellRef? = null,
    val pinnedExtraCells: List<SheetCellRef> = emptyList(),
) {
    val hasPinnedCells: Boolean
        get() = pinnedScoreCell != null ||
            pinnedSumScoreCells.isNotEmpty() ||
            pinnedGradeCell != null ||
            pinnedAdmissionCell != null
}
