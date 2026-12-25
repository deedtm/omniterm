package io.github.deedtm.omniterm.presentation.inbox

import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.TelegramSyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PendingInboxPayload(
    val text: String = "",
    val attachments: List<InboxAttachment> = emptyList(),
    val hintTitle: String? = null,
)

/**
 * Bridges Android ACTION_SEND share intents (text, screenshots, PDF/XLSX/ICS),
 * notification taps, semester setup triggers, and Telegram sync previews
 * directly into the global Compose Inbox dialog.
 */
class SharedInboxHolder {
    private val _pendingPayload = MutableStateFlow<PendingInboxPayload?>(null)
    val pendingPayload: StateFlow<PendingInboxPayload?> = _pendingPayload.asStateFlow()

    private val _pendingTelegramResult = MutableStateFlow<TelegramSyncResult?>(null)
    val pendingTelegramResult: StateFlow<TelegramSyncResult?> = _pendingTelegramResult.asStateFlow()

    private val _pendingNavigationRoute = MutableStateFlow<String?>(null)
    val pendingNavigationRoute: StateFlow<String?> = _pendingNavigationRoute.asStateFlow()

    fun publish(
        text: String,
        attachments: List<InboxAttachment> = emptyList(),
        openEvenIfEmpty: Boolean = false,
        hintTitle: String? = null,
    ) {
        val cleaned = text.trim()
        if (cleaned.isNotEmpty() || attachments.isNotEmpty() || openEvenIfEmpty) {
            _pendingPayload.value = PendingInboxPayload(
                text = cleaned,
                attachments = attachments,
                hintTitle = hintTitle,
            )
        }
    }

    fun consumePayload(): PendingInboxPayload? {
        val current = _pendingPayload.value
        _pendingPayload.value = null
        return current
    }

    fun publishRoute(route: String) {
        if (route.isNotBlank()) {
            _pendingNavigationRoute.value = route
        }
    }

    fun consumeRoute(): String? {
        val current = _pendingNavigationRoute.value
        _pendingNavigationRoute.value = null
        return current
    }

    fun publishTelegramResult(result: TelegramSyncResult) {
        _pendingTelegramResult.value = result
    }

    fun consumeTelegramResult(): TelegramSyncResult? {
        val current = _pendingTelegramResult.value
        _pendingTelegramResult.value = null
        return current
    }
}
