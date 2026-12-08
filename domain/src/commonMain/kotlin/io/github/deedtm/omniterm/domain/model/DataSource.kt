package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SourceType(val labelRu: String) {
    GOOGLE_SHEET_GRADES("Таблица (баллы)"),
    GOOGLE_SHEET_SYLLABUS("Таблица (программа)"),
    WEB_PAGE("Сайт / Wiki"),
    GIT_REPO("Git-репозиторий"),
    LOCAL_PDF("PDF-документ"),
    LOCAL_DOCUMENT("Файл (DOCX/TXT)"),
    PASTED_NOTE("Текст / заметка"),
}

@Serializable
enum class SyncStatus {
    NEVER_SYNCED,
    SYNCING,
    SYNCED,
    NEEDS_SCHEMA_REVIEW,
    ERROR,
}

@Serializable
data class DataSource(
    val id: String,
    val subjectId: String,
    val title: String,
    val type: SourceType,
    val location: String,
    val selectedTab: String? = null,
    val availableTabs: List<String> = emptyList(),
    val contentHash: String? = null,
    val headerFingerprint: String? = null,
    val schemaMappingJson: String? = null,
    val lastSyncedEpochMs: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.NEVER_SYNCED,
    val lastError: String? = null,
)
