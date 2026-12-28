package io.github.deedtm.omniterm.domain.repository

import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.MemoryStatus
import io.github.deedtm.omniterm.domain.model.StudyInfoNote
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.domain.model.TelegramFolderItem
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import io.github.deedtm.omniterm.domain.model.TelegramSyncResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface StudyInfoRepository {
    fun observeAll(): Flow<List<StudyInfoNote>>
    suspend fun upsert(note: StudyInfoNote)
    suspend fun togglePinned(noteId: String, pinned: Boolean)
    suspend fun delete(noteId: String)
}

interface SubjectMemoryRepository {
    fun observeAll(): Flow<List<SubjectMemoryEntry>>
    fun observeBySubject(subjectId: String): Flow<List<SubjectMemoryEntry>>
    fun observeGeneral(): Flow<List<SubjectMemoryEntry>>
    suspend fun upsert(entry: SubjectMemoryEntry)
    suspend fun updateStatus(memoryId: String, status: MemoryStatus, supersededById: String? = null)
    suspend fun togglePinned(memoryId: String, pinned: Boolean)
    suspend fun delete(memoryId: String)
    suspend fun deleteMany(memoryIds: List<String>)
    suspend fun deleteAllForSubject(subjectId: String?)
}

interface AnalyticsRepository {
    fun observeChangeEvents(limit: Int = 100): Flow<List<ChangeEvent>>
    fun observeUnreadChangesCount(): Flow<Int>
    suspend fun markAllChangesRead()
    suspend fun clearChangeEvents()
    fun observeGradeHistory(subjectId: String): Flow<List<GradeHistoryPoint>>
    fun observeAllGradeHistory(): Flow<List<GradeHistoryPoint>>
    fun observeGroupRosters(subjectId: String): Flow<List<GroupRosterSnapshot>>
    fun observeAllGroupRosters(): Flow<List<GroupRosterSnapshot>>
}

interface TelegramRepository {
    val status: StateFlow<TelegramStatus>
    fun observeConfig(): Flow<TelegramConfig>
    suspend fun hasApiHash(): Boolean
    suspend fun saveCredentialsAndStart(apiId: Int, apiHash: String): AppResult<Unit>
    suspend fun connectIfConfigured(): AppResult<Unit>
    suspend fun submitPhone(phone: String): AppResult<Unit>
    suspend fun requestQrLogin(): AppResult<Unit>
    suspend fun resendCode(): AppResult<Unit>
    suspend fun submitCode(code: String): AppResult<Unit>
    suspend fun submitPassword(password: String): AppResult<Unit>
    suspend fun selectFolder(folderId: Int?, folderTitle: String)
    suspend fun updateLookbackDays(days: Int)
    suspend fun setAutoApplyUpdates(enabled: Boolean)
    suspend fun setStreamBinding(streamKey: String, subjectId: String?)
    suspend fun autoBindStreams(subjects: List<Subject>): AppResult<Int>
    suspend fun loadFolderStreams(): AppResult<List<TelegramChatStream>>
    suspend fun refreshFolders(): AppResult<List<TelegramFolderItem>>
    suspend fun logoutAndDisconnect(): AppResult<Unit>
    suspend fun syncSelectedFolder(resetWatermarks: Boolean = false): AppResult<TelegramSyncResult>
    suspend fun commitWatermarks(watermarks: Map<String, Long>)
}
