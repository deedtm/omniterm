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
    ],
    version = 4,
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
    }
}
