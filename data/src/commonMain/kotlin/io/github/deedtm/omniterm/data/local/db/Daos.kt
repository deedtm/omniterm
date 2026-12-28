package io.github.deedtm.omniterm.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects WHERE (:includeArchived = 1 OR archived = 0) ORDER BY name ASC")
    fun observeSubjects(includeArchived: Boolean): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE id = :id")
    fun observeSubject(id: String): Flow<SubjectEntity?>

    @Query("SELECT * FROM subjects WHERE id = :id")
    suspend fun getById(id: String): SubjectEntity?

    @Query("SELECT * FROM subjects WHERE archived = 0 ORDER BY name ASC")
    suspend fun getActiveSubjects(): List<SubjectEntity>

    @Upsert
    suspend fun upsert(entity: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DataSourceDao {
    @Query("SELECT * FROM data_sources WHERE subjectId = :subjectId ORDER BY title ASC")
    fun observeBySubject(subjectId: String): Flow<List<DataSourceEntity>>

    @Query("SELECT * FROM data_sources ORDER BY title ASC")
    fun observeAll(): Flow<List<DataSourceEntity>>

    @Query("SELECT * FROM data_sources WHERE id = :id")
    suspend fun getById(id: String): DataSourceEntity?

    @Upsert
    suspend fun upsert(entity: DataSourceEntity)

    @Query("DELETE FROM data_sources WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface GradeSnapshotDao {
    @Query("SELECT * FROM grade_snapshots WHERE subjectId = :subjectId")
    fun observeBySubject(subjectId: String): Flow<List<GradeSnapshotEntity>>

    @Query("SELECT * FROM grade_snapshots")
    fun observeAll(): Flow<List<GradeSnapshotEntity>>

    @Query("SELECT * FROM grade_snapshots WHERE sourceId = :sourceId")
    suspend fun getBySourceId(sourceId: String): GradeSnapshotEntity?

    @Upsert
    suspend fun upsert(entity: GradeSnapshotEntity)

    @Query("DELETE FROM grade_snapshots WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)
}

@Dao
interface MaterialDigestDao {
    @Query("SELECT * FROM material_digests WHERE subjectId = :subjectId")
    fun observeBySubject(subjectId: String): Flow<List<MaterialDigestEntity>>

    @Query("SELECT * FROM material_digests")
    fun observeAll(): Flow<List<MaterialDigestEntity>>

    @Query("SELECT * FROM material_digests WHERE sourceId = :sourceId")
    suspend fun getBySourceId(sourceId: String): MaterialDigestEntity?

    @Upsert
    suspend fun upsert(entity: MaterialDigestEntity)

    @Query("DELETE FROM material_digests WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)
}

@Dao
interface ChecklistDao {
    @Query("SELECT * FROM checklist_items WHERE subjectId = :subjectId ORDER BY sortOrder ASC, title ASC")
    fun observeBySubject(subjectId: String): Flow<List<ChecklistItemEntity>>

    @Query("SELECT * FROM checklist_items ORDER BY sortOrder ASC, title ASC")
    fun observeAll(): Flow<List<ChecklistItemEntity>>

    @Upsert
    suspend fun upsertAll(items: List<ChecklistItemEntity>)

    @Query("UPDATE checklist_items SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("DELETE FROM checklist_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM checklist_items WHERE sourceId = :sourceId AND status = 'TODO'")
    suspend fun deletePendingBySource(sourceId: String)

    @Query("DELETE FROM checklist_items WHERE subjectId = :subjectId AND sourceId IS NOT NULL AND dueEpochDay IS NULL AND status = 'TODO'")
    suspend fun deleteUndatedAutoImportedBySubject(subjectId: String)

    @Query("SELECT * FROM checklist_items WHERE sourceId = :sourceId")
    suspend fun getBySourceId(sourceId: String): List<ChecklistItemEntity>

    @Query("SELECT * FROM checklist_items WHERE subjectId = :subjectId")
    suspend fun getBySubjectOnce(subjectId: String): List<ChecklistItemEntity>

    @Query("SELECT * FROM checklist_items")
    suspend fun getAllOnce(): List<ChecklistItemEntity>

    @Query("DELETE FROM checklist_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
interface AiStudyPlanDao {
    @Query("SELECT * FROM ai_study_plans ORDER BY generatedAtEpochMs DESC LIMIT 1")
    fun observeLatest(): Flow<AiStudyPlanEntity?>

    @Query("SELECT * FROM ai_study_plans ORDER BY generatedAtEpochMs DESC LIMIT 25")
    fun observeHistory(): Flow<List<AiStudyPlanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AiStudyPlanEntity)
}

@Dao
interface TokenUsageDao {
    @Query("SELECT * FROM token_usage ORDER BY timestampEpochMs DESC")
    fun observeAll(): Flow<List<TokenUsageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TokenUsageEntity)
}

@Dao
interface SubjectMetricDao {
    @Query("SELECT * FROM subject_metrics WHERE subjectId = :subjectId ORDER BY isHardBarrier DESC, title ASC")
    fun observeBySubject(subjectId: String): Flow<List<SubjectMetricEntity>>

    @Query("SELECT * FROM subject_metrics ORDER BY isHardBarrier DESC, title ASC")
    fun observeAll(): Flow<List<SubjectMetricEntity>>

    @Query("SELECT * FROM subject_metrics WHERE subjectId = :subjectId")
    suspend fun getBySubject(subjectId: String): List<SubjectMetricEntity>

    @Upsert
    suspend fun upsert(entity: SubjectMetricEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SubjectMetricEntity>)

    @Query("DELETE FROM subject_metrics WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MetricHistoryDao {
    @Query("SELECT * FROM metric_history WHERE metricId = :metricId ORDER BY epochDay ASC")
    fun observeByMetric(metricId: String): Flow<List<MetricHistoryEntity>>

    @Query("SELECT * FROM metric_history ORDER BY epochDay ASC")
    fun observeAll(): Flow<List<MetricHistoryEntity>>

    @Upsert
    suspend fun upsert(entity: MetricHistoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<MetricHistoryEntity>)
}

@Dao
interface DiagnosticLogDao {
    @Query("SELECT * FROM diagnostic_logs ORDER BY timestampEpochMs DESC LIMIT 200")
    fun observeLatest(): Flow<List<DiagnosticLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DiagnosticLogEntity)

    @Query(
        "DELETE FROM diagnostic_logs WHERE id NOT IN " +
            "(SELECT id FROM diagnostic_logs ORDER BY timestampEpochMs DESC LIMIT 200)",
    )
    suspend fun trimExcess()

    @Query("DELETE FROM diagnostic_logs")
    suspend fun clearAll()
}

@Dao
interface StudyInfoNoteDao {
    @Query("SELECT * FROM study_info_notes ORDER BY pinned DESC, createdAtEpochMs DESC")
    fun observeAll(): Flow<List<StudyInfoNoteEntity>>

    @Query("SELECT * FROM study_info_notes")
    suspend fun getAllOnce(): List<StudyInfoNoteEntity>

    @Upsert
    suspend fun upsert(entity: StudyInfoNoteEntity)

    @Upsert
    suspend fun upsertAll(entities: List<StudyInfoNoteEntity>)

    @Query("UPDATE study_info_notes SET pinned = :pinned WHERE id = :id")
    suspend fun updatePinned(id: String, pinned: Boolean)

    @Query("DELETE FROM study_info_notes WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SubjectMemoryDao {
    @Query("SELECT * FROM subject_memory ORDER BY pinned DESC, observedAtEpochMs DESC")
    fun observeAll(): Flow<List<SubjectMemoryEntity>>

    @Query("SELECT * FROM subject_memory WHERE subjectId = :subjectId ORDER BY pinned DESC, observedAtEpochMs DESC")
    fun observeBySubject(subjectId: String): Flow<List<SubjectMemoryEntity>>

    @Query("SELECT * FROM subject_memory WHERE subjectId IS NULL ORDER BY pinned DESC, observedAtEpochMs DESC")
    fun observeGeneral(): Flow<List<SubjectMemoryEntity>>

    @Query("SELECT * FROM subject_memory WHERE status = 'ACTIVE'")
    suspend fun getAllActive(): List<SubjectMemoryEntity>

    @Query("SELECT * FROM subject_memory")
    suspend fun getAllOnce(): List<SubjectMemoryEntity>

    @Upsert
    suspend fun upsert(entity: SubjectMemoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SubjectMemoryEntity>)

    @Query("UPDATE subject_memory SET status = :status, supersededById = :supersededById WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, supersededById: String? = null)

    @Query("UPDATE subject_memory SET pinned = :pinned WHERE id = :id")
    suspend fun updatePinned(id: String, pinned: Boolean)

    @Query("DELETE FROM subject_memory WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM subject_memory WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM subject_memory WHERE subjectId = :subjectId")
    suspend fun deleteBySubjectId(subjectId: String)

    @Query("DELETE FROM subject_memory WHERE subjectId IS NULL")
    suspend fun deleteGeneralAll()
}

@Dao
interface ChangeEventDao {
    @Query("SELECT * FROM change_events ORDER BY timestampEpochMs DESC LIMIT :limit")
    fun observeLatest(limit: Int): Flow<List<ChangeEventEntity>>

    @Query("SELECT COUNT(*) FROM change_events WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ChangeEventEntity>)

    @Query("UPDATE change_events SET isRead = 1 WHERE isRead = 0")
    suspend fun markAllRead()

    @Query(
        "DELETE FROM change_events WHERE id NOT IN " +
            "(SELECT id FROM change_events ORDER BY timestampEpochMs DESC LIMIT 200)",
    )
    suspend fun trimExcess()

    @Query("DELETE FROM change_events")
    suspend fun clearAll()
}

@Dao
interface GradeHistoryDao {
    @Query("SELECT * FROM grade_history WHERE subjectId = :subjectId ORDER BY epochDay ASC")
    fun observeBySubject(subjectId: String): Flow<List<GradeHistoryEntity>>

    @Query("SELECT * FROM grade_history ORDER BY epochDay ASC")
    fun observeAll(): Flow<List<GradeHistoryEntity>>

    @Query("SELECT COUNT(*) FROM grade_history WHERE sourceId = :sourceId")
    suspend fun countForSource(sourceId: String): Int

    @Upsert
    suspend fun upsert(entity: GradeHistoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<GradeHistoryEntity>)
}

@Dao
interface GroupRosterDao {
    @Query("SELECT * FROM group_rosters ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<GroupRosterEntity>>

    @Query("SELECT * FROM group_rosters WHERE subjectId = :subjectId ORDER BY updatedAtEpochMs DESC")
    fun observeBySubject(subjectId: String): Flow<List<GroupRosterEntity>>

    @Query("SELECT * FROM group_rosters WHERE sourceId = :sourceId")
    suspend fun getBySourceId(sourceId: String): GroupRosterEntity?

    @Upsert
    suspend fun upsert(entity: GroupRosterEntity)

    @Query("DELETE FROM group_rosters WHERE sourceId = :sourceId")
    suspend fun deleteBySourceId(sourceId: String)
}
