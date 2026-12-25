package io.github.deedtm.omniterm.data.local.db

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

@Database(
    entities = [
        SubjectEntity::class,
        DataSourceEntity::class,
        GradeSnapshotEntity::class,
        MaterialDigestEntity::class,
        ChecklistItemEntity::class,
        SubjectMetricEntity::class,
        MetricHistoryEntity::class,
        AiStudyPlanEntity::class,
        TokenUsageEntity::class,
        DiagnosticLogEntity::class,
        StudyInfoNoteEntity::class,
        SubjectMemoryEntity::class,
        ChangeEventEntity::class,
        GradeHistoryEntity::class,
        GroupRosterEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun dataSourceDao(): DataSourceDao
    abstract fun gradeSnapshotDao(): GradeSnapshotDao
    abstract fun materialDigestDao(): MaterialDigestDao
    abstract fun checklistDao(): ChecklistDao
    abstract fun subjectMetricDao(): SubjectMetricDao
    abstract fun metricHistoryDao(): MetricHistoryDao
    abstract fun aiStudyPlanDao(): AiStudyPlanDao
    abstract fun tokenUsageDao(): TokenUsageDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao
    abstract fun studyInfoNoteDao(): StudyInfoNoteDao
    abstract fun subjectMemoryDao(): SubjectMemoryDao
    abstract fun changeEventDao(): ChangeEventDao
    abstract fun gradeHistoryDao(): GradeHistoryDao
    abstract fun groupRosterDao(): GroupRosterDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE checklist_items ADD COLUMN hasLatePenalty INTEGER NOT NULL DEFAULT 0",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_metrics` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `currentNumeric` REAL,
                        `manualAdjustment` REAL NOT NULL,
                        `targetNumeric` REAL,
                        `maxNumeric` REAL,
                        `currentText` TEXT NOT NULL,
                        `unit` TEXT NOT NULL,
                        `isHardBarrier` INTEGER NOT NULL,
                        `linkedSourceId` TEXT,
                        `linkedColumnHeader` TEXT,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_subject_metrics_subjectId` ON `subject_metrics` (`subjectId`)",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `diagnostic_logs` (
                        `id` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `level` TEXT NOT NULL,
                        `tag` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `details` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE subjects ADD COLUMN submissionDaysJson TEXT NOT NULL DEFAULT '[]'",
                )
                connection.execSQL(
                    "ALTER TABLE checklist_items ADD COLUMN maxLateWeeks INTEGER",
                )
                connection.execSQL(
                    "ALTER TABLE subject_metrics ADD COLUMN deadlineEpochDay INTEGER",
                )
                connection.execSQL(
                    "ALTER TABLE subject_metrics ADD COLUMN maxWeeklyRate REAL",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `metric_history` (
                        `metricId` TEXT NOT NULL,
                        `epochDay` INTEGER NOT NULL,
                        `effectiveNumeric` REAL NOT NULL,
                        `recordedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`metricId`, `epochDay`),
                        FOREIGN KEY(`metricId`) REFERENCES `subject_metrics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_metric_history_metricId` ON `metric_history` (`metricId`)",
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `study_info_notes` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `pinned` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_study_info_notes_subjectId` ON `study_info_notes` (`subjectId`)",
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_memory` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `category` TEXT NOT NULL,
                        `topicKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `sourceLabel` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `supersededById` TEXT,
                        `observedAtEpochMs` INTEGER NOT NULL,
                        `validUntilEpochDay` INTEGER,
                        `pinned` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_subject_memory_subjectId` ON `subject_memory` (`subjectId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_subject_memory_topicKey` ON `subject_memory` (`topicKey`)",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `change_events` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `subjectName` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `eventKind` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `deltaNumeric` REAL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_change_events_subjectId` ON `change_events` (`subjectId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_change_events_timestampEpochMs` ON `change_events` (`timestampEpochMs`)",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `grade_history` (
                        `sourceId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `epochDay` INTEGER NOT NULL,
                        `studentScore` REAL,
                        `maxScore` REAL,
                        `groupMedian` REAL,
                        `groupP25` REAL,
                        `groupP75` REAL,
                        `studentPercentile` REAL,
                        `gradeLabel` TEXT NOT NULL,
                        `recordedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`sourceId`, `epochDay`),
                        FOREIGN KEY(`sourceId`) REFERENCES `data_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_grade_history_sourceId` ON `grade_history` (`sourceId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_grade_history_subjectId` ON `grade_history` (`subjectId`)",
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_rosters` (
                        `sourceId` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `rosterJson` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`sourceId`),
                        FOREIGN KEY(`sourceId`) REFERENCES `data_sources`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_group_rosters_subjectId` ON `group_rosters` (`subjectId`)",
                )
                // Backfill legacy study_info_notes into unified subject_memory (idempotent)
                connection.execSQL(
                    """
                    INSERT OR IGNORE INTO `subject_memory` (
                        `id`, `subjectId`, `category`, `topicKey`, `title`, `detail`,
                        `sourceLabel`, `status`, `supersededById`, `observedAtEpochMs`,
                        `validUntilEpochDay`, `pinned`
                    )
                    SELECT
                        `id`, `subjectId`,
                        CASE WHEN `category` = 'LINK' OR `category` = 'MATERIAL' THEN 'REFERENCE' ELSE 'LIVE_STATUS' END,
                        LOWER(TRIM(SUBSTR(`title`, 1, 32))),
                        `title`, `content`, `sourceLabel`, 'ACTIVE', NULL,
                        `createdAtEpochMs`, NULL, `pinned`
                    FROM `study_info_notes`
                    """.trimIndent(),
                )
            }
        }
    }
}
