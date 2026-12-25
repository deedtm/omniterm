package io.github.deedtm.omniterm.data.repository

import io.github.deedtm.omniterm.data.local.db.ChecklistDao
import io.github.deedtm.omniterm.data.local.db.MetricHistoryDao
import io.github.deedtm.omniterm.data.local.db.MetricHistoryEntity
import io.github.deedtm.omniterm.data.local.db.StudyInfoNoteDao
import io.github.deedtm.omniterm.data.local.db.SubjectDao
import io.github.deedtm.omniterm.data.local.db.SubjectMetricDao
import io.github.deedtm.omniterm.data.local.db.toDomain
import io.github.deedtm.omniterm.data.local.db.toEntity
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.domain.engine.ChecklistDeduplicator
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.StudyInfoNote
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.StudyInfoRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import io.github.deedtm.omniterm.core.time.DateTimeUtils

class ProfileRepositoryImpl(
    private val preferencesStore: PreferencesStore,
) : ProfileRepository {
    override fun observeProfile(): Flow<StudentProfile> = preferencesStore.observeProfile()

    override suspend fun saveProfile(profile: StudentProfile) {
        preferencesStore.saveProfile(profile)
    }
}

class SubjectRepositoryImpl(
    private val subjectDao: SubjectDao,
    private val checklistDao: ChecklistDao,
    private val metricDao: SubjectMetricDao,
    private val metricHistoryDao: MetricHistoryDao,
    private val subjectMemoryDao: io.github.deedtm.omniterm.data.local.db.SubjectMemoryDao? = null,
) : SubjectRepository {
    override fun observeSubjects(includeArchived: Boolean): Flow<List<Subject>> {
        return subjectDao.observeSubjects(includeArchived).map { list -> list.map { it.toDomain() } }
    }

    override fun observeSubject(subjectId: String): Flow<Subject?> {
        return subjectDao.observeSubject(subjectId).map { it?.toDomain() }
    }

    override suspend fun upsertSubject(subject: Subject) {
        subjectDao.upsert(subject.toEntity())
    }

    override suspend fun deleteSubject(subjectId: String) {
        subjectMemoryDao?.deleteBySubjectId(subjectId)
        subjectDao.deleteById(subjectId)
    }

    private var checklistCleanedOnce = false

    private suspend fun healChecklistOnce() {
        if (checklistCleanedOnce) return
        checklistCleanedOnce = true
        runCatching {
            val subjectNames = subjectDao.getActiveSubjects().associate { it.id to it.name }
            val all = checklistDao.getAllOnce().map { it.toDomain() }
            val dedup = ChecklistDeduplicator.deduplicate(all, subjectNames)
            if (dedup.updatedWinners.isNotEmpty()) {
                checklistDao.upsertAll(dedup.updatedWinners.map { it.toEntity() })
            }
            if (dedup.removedIds.isNotEmpty()) {
                dedup.removedIds.chunked(100).forEach { chunk ->
                    checklistDao.deleteByIds(chunk)
                }
            }
        }
    }

    override fun observeChecklist(subjectId: String): Flow<List<StudyChecklistItem>> {
        return combine(
            checklistDao.observeBySubject(subjectId),
            subjectDao.observeSubject(subjectId),
        ) { list, subj ->
            val names = subj?.let { mapOf(it.id to it.name) }.orEmpty()
            ChecklistDeduplicator.deduplicate(list.map { it.toDomain() }, names).kept
        }.onStart { healChecklistOnce() }
    }

    override fun observeAllChecklist(): Flow<List<StudyChecklistItem>> {
        return combine(
            checklistDao.observeAll(),
            subjectDao.observeSubjects(includeArchived = true),
        ) { list, subjects ->
            val names = subjects.associate { it.id to it.name }
            ChecklistDeduplicator.deduplicate(list.map { it.toDomain() }, names).kept
        }.onStart { healChecklistOnce() }
    }

    override suspend fun upsertChecklistItems(items: List<StudyChecklistItem>) {
        if (items.isNotEmpty()) checklistDao.upsertAll(items.map { it.toEntity() })
    }

    override suspend fun toggleChecklistStatus(itemId: String, newStatus: TaskStatus) {
        checklistDao.updateStatus(itemId, newStatus.name)
    }

    override suspend fun deleteChecklistItem(itemId: String) {
        checklistDao.deleteById(itemId)
    }

    override fun observeMetrics(subjectId: String): Flow<List<SubjectMetric>> {
        return metricDao.observeBySubject(subjectId).map { list -> list.map { it.toDomain() } }
    }

    override fun observeAllMetrics(): Flow<List<SubjectMetric>> {
        return metricDao.observeAll().map { list -> list.map { it.toDomain() } }
    }

    override suspend fun upsertMetric(metric: SubjectMetric) {
        metricDao.upsert(metric.toEntity())
        recordHistory(listOf(metric))
    }

    override suspend fun upsertMetrics(metrics: List<SubjectMetric>) {
        if (metrics.isEmpty()) return
        metricDao.upsertAll(metrics.map { it.toEntity() })
        recordHistory(metrics)
    }

    override suspend fun deleteMetric(metricId: String) {
        metricDao.deleteById(metricId)
    }

    override fun observeMetricHistory(metricId: String): Flow<List<MetricHistoryPoint>> {
        return metricHistoryDao.observeByMetric(metricId).map { list -> list.map { it.toDomain() } }
    }

    override fun observeAllMetricHistory(): Flow<List<MetricHistoryPoint>> {
        return metricHistoryDao.observeAll().map { list -> list.map { it.toDomain() } }
    }

    private suspend fun recordHistory(metrics: List<SubjectMetric>) {
        val now = DateTimeUtils.currentEpochMillis()
        val epochDay = DateTimeUtils.currentEpochDay()
        val points = metrics.mapNotNull { m ->
            val eff = m.effectiveNumeric ?: return@mapNotNull null
            MetricHistoryEntity(
                metricId = m.id,
                epochDay = epochDay,
                effectiveNumeric = eff,
                recordedAtEpochMs = now,
            )
        }
        if (points.isNotEmpty()) {
            metricHistoryDao.upsertAll(points)
        }
    }
}

class StudyInfoRepositoryImpl(
    private val studyInfoNoteDao: StudyInfoNoteDao,
) : StudyInfoRepository {
    override fun observeAll(): Flow<List<StudyInfoNote>> =
        studyInfoNoteDao.observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun upsert(note: StudyInfoNote) {
        studyInfoNoteDao.upsert(note.toEntity())
    }

    override suspend fun togglePinned(noteId: String, pinned: Boolean) {
        studyInfoNoteDao.updatePinned(noteId, pinned)
    }

    override suspend fun delete(noteId: String) {
        studyInfoNoteDao.deleteById(noteId)
    }
}
