package io.github.deedtm.omniterm.domain.model

import kotlinx.serialization.Serializable

enum class TelegramAuthStep(val labelRu: String) {
    DISCONNECTED("Не подключено"),
    INITIALIZING("Запуск клиента..."),
    WAIT_PHONE("Вход по номеру или QR"),
    WAIT_QR("Отсканируйте QR в Telegram"),
    WAIT_CODE("Введите код из Telegram"),
    WAIT_PASSWORD("Введите облачный пароль (2FA)"),
    READY("Подключено (только чтение)"),
    ERROR("Ошибка подключения"),
}

data class TelegramFolderItem(
    val id: Int,
    val title: String,
)

@Serializable
data class TelegramChatStream(
    val streamKey: String,
    val chatId: Long,
    val chatTitle: String,
    val topicId: Int? = null,
    val topicTitle: String? = null,
) {
    val displayTitle: String
        get() = if (!topicTitle.isNullOrBlank()) "$chatTitle / $topicTitle" else chatTitle
}

data class TelegramStatus(
    val step: TelegramAuthStep = TelegramAuthStep.DISCONNECTED,
    val message: String = "",
    val connectionLabel: String = "",
    val qrLink: String = "",
    val folders: List<TelegramFolderItem> = emptyList(),
    val streams: List<TelegramChatStream> = emptyList(),
)

@Serializable
data class TelegramConfig(
    val apiId: Int = 0,
    val selectedFolderId: Int? = null,
    val selectedFolderTitle: String = "",
    val lookbackDays: Int = 7,
    val lastSyncedEpochMs: Long? = null,
    val autoApplyUpdates: Boolean = true,
    val chatSubjectBindings: Map<String, String> = emptyMap(),
    val cachedStreams: List<TelegramChatStream> = emptyList(),
) {
    companion object {
        const val GENERAL_BINDING = "__GENERAL__"
    }
}

data class TelegramReplyContext(
    val messageId: Long,
    val epochSec: Int,
    val text: String,
    val isFromAdmin: Boolean = false,
    val authorRole: String = "",
)

data class TelegramRawMessage(
    val chatId: Long,
    val chatTitle: String,
    val topicId: Int? = null,
    val topicTitle: String? = null,
    val messageId: Long,
    val epochSec: Int,
    val text: String,
    val isPinned: Boolean = false,
    val isFromAdmin: Boolean = false,
    val authorRole: String = "",
    val replyChain: List<TelegramReplyContext> = emptyList(),
) {
    val streamKey: String
        get() = "$chatId:${topicId ?: 0}"
}

data class TelegramSyncDigest(
    val folderTitle: String,
    val chatsScanned: Int,
    val topicsScanned: Int,
    val rawMessagesScanned: Int,
    val keptMessagesCount: Int,
    val formattedDigest: String,
    val watermarkUpdates: Map<String, Long>,
)

data class TelegramSyncResult(
    val folderTitle: String,
    val chatsScanned: Int,
    val topicsScanned: Int,
    val rawMessagesScanned: Int,
    val keptMessagesCount: Int,
    val parseResult: InboxParseResult?,
    val watermarkUpdates: Map<String, Long>,
    val autoAppliedCount: Int = 0,
)
