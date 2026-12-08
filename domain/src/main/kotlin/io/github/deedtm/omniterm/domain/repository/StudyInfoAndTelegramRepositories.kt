package io.github.deedtm.omniterm.domain.repository

import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.StudyInfoNote
import io.github.deedtm.omniterm.domain.model.Subject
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
