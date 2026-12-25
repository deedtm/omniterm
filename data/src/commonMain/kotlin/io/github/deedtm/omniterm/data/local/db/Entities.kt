package io.github.deedtm.omniterm.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: Long,
    val targetGrade: String,
    val examEpochDay: Long?,
    val weeklyClassHours: Float,
    @ColumnInfo(defaultValue = "[]")
    val submissionDaysJson: String = "[]",
    val rulesJson: String,
    val archived: Boolean,
)

@Entity(
    tableName = "data_sources",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId")],
)
data class DataSourceEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val title: String,
    val type: String,
    val location: String,
    val selectedTab: String?,
    val availableTabsJson: String,
    val contentHash: String?,
    val headerFingerprint: String?,
    val schemaMappingJson: String?,
    val lastSyncedEpochMs: Long?,
    val syncStatus: String,
    val lastError: String?,
)

@Entity(
    tableName = "grade_snapshots",
    foreignKeys = [
        ForeignKey(
            entity = DataSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId")],
)
data class GradeSnapshotEntity(
    @PrimaryKey val sourceId: String,
    val subjectId: String,
    val summaryJson: String,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "material_digests",
    foreignKeys = [
        ForeignKey(
            entity = DataSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId")],
)
data class MaterialDigestEntity(
    @PrimaryKey val sourceId: String,
    val subjectId: String,
    val materialIndexJson: String,
    val compactTextCache: String,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "checklist_items",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId"), Index("sourceId")],
)
data class ChecklistItemEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val sourceId: String?,
    val title: String,
    val kind: String,
    val dueEpochDay: Long?,
    @ColumnInfo(defaultValue = "0")
    val hasLatePenalty: Boolean = false,
    val maxLateWeeks: Int? = null,
    val status: String,
    val sortOrder: Int,
)

@Entity(
    tableName = "subject_metrics",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId")],
)
data class SubjectMetricEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val title: String,
    val currentNumeric: Double?,
    val manualAdjustment: Double,
    val targetNumeric: Double?,
    val maxNumeric: Double?,
    val currentText: String,
    val unit: String,
    val isHardBarrier: Boolean,
    val deadlineEpochDay: Long? = null,
    val maxWeeklyRate: Double? = null,
    val linkedSourceId: String?,
    val linkedColumnHeader: String?,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "metric_history",
    primaryKeys = ["metricId", "epochDay"],
    foreignKeys = [
        ForeignKey(
            entity = SubjectMetricEntity::class,
            parentColumns = ["id"],
            childColumns = ["metricId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("metricId")],
)
data class MetricHistoryEntity(
    val metricId: String,
    val epochDay: Long,
    val effectiveNumeric: Double,
    val recordedAtEpochMs: Long,
)

@Entity(tableName = "diagnostic_logs")
data class DiagnosticLogEntity(
    @PrimaryKey val id: String,
    val timestampEpochMs: Long,
    val level: String,
    val tag: String,
    val message: String,
    val details: String?,
)

@Entity(tableName = "ai_study_plans")
data class AiStudyPlanEntity(
    @PrimaryKey val id: String,
    val generatedAtEpochMs: Long,
    val providerId: String,
    val modelId: String,
    val dossierHash: String,
    val planJson: String,
)

@Entity(tableName = "token_usage")
data class TokenUsageEntity(
    @PrimaryKey val id: String,
    val timestampEpochMs: Long,
    val providerId: String,
    val modelId: String,
    val operation: String,
    val promptTokens: Int,
    val cachedPromptTokens: Int,
    val completionTokens: Int,
    val estimatedCostUsd: Double,
)

@Entity(
    tableName = "study_info_notes",
    indices = [Index("subjectId")],
)
data class StudyInfoNoteEntity(
    @PrimaryKey val id: String,
    val subjectId: String?,
    val category: String,
    val title: String,
    val content: String,
    val sourceLabel: String,
    val pinned: Boolean,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "subject_memory",
    indices = [Index("subjectId"), Index("topicKey")],
)
data class SubjectMemoryEntity(
    @PrimaryKey val id: String,
    val subjectId: String?,
    val category: String,
    val topicKey: String,
    val title: String,
    val detail: String,
    val sourceLabel: String,
    val status: String,
    val supersededById: String?,
    val observedAtEpochMs: Long,
    val validUntilEpochDay: Long?,
    val pinned: Boolean,
)

@Entity(
    tableName = "change_events",
    indices = [Index("subjectId"), Index("timestampEpochMs")],
)
data class ChangeEventEntity(
    @PrimaryKey val id: String,
    val subjectId: String?,
    val subjectName: String,
    val sourceType: String,
    val eventKind: String,
    val title: String,
    val detail: String,
    val deltaNumeric: Double?,
    val timestampEpochMs: Long,
    val isRead: Boolean,
)

@Entity(
    tableName = "grade_history",
    primaryKeys = ["sourceId", "epochDay"],
    foreignKeys = [
        ForeignKey(
            entity = DataSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sourceId"), Index("subjectId")],
)
data class GradeHistoryEntity(
    val sourceId: String,
    val subjectId: String,
    val epochDay: Long,
    val studentScore: Double?,
    val maxScore: Double?,
    val groupMedian: Double?,
    val groupP25: Double?,
    val groupP75: Double?,
    val studentPercentile: Float?,
    val gradeLabel: String,
    val recordedAtEpochMs: Long,
)

@Entity(
    tableName = "group_rosters",
    foreignKeys = [
        ForeignKey(
            entity = DataSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId")],
)
data class GroupRosterEntity(
    @PrimaryKey val sourceId: String,
    val subjectId: String,
    val rosterJson: String,
    val updatedAtEpochMs: Long,
)
