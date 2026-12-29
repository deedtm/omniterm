package io.github.deedtm.omniterm.data.util

/**
 * Converts a raw exception message into concise, human-friendly Russian text for UI display.
 * Keep raw exception details exclusively in the diagnostic logger.
 */
internal fun toFriendlyUserError(rawMessage: String?, fallback: String): String {
    val msg = rawMessage?.trim().orEmpty()
    if (msg.isEmpty()) return fallback
    val low = msg.lowercase()
    return when {
        "unknownhostexception" in low ||
            "unable to resolve host" in low ||
            "no address associated with hostname" in low ->
            "Нет связи с сервером — проверь интернет или адрес"
        "sockettimeoutexception" in low ||
            "timed out" in low ||
            "timeout" in low ->
            "Сервер не ответил вовремя — попробуй ещё раз"
        "connectexception" in low ||
            "connection refused" in low ||
            "failed to connect" in low ->
            "Не удалось подключиться к серверу"
        "sslhandshakeexception" in low ||
            "certpathvalidatorexception" in low ||
            "certificate" in low ->
            "Ошибка защищённого соединения (SSL)"
        "serializationexception" in low ||
            "unexpected json token" in low ||
            "illegal input" in low ->
            "Не удалось разобрать ответ сервера"
        "securityexception" in low ||
            "permission denial" in low ->
            "Нет доступа — прикрепи файл заново"
        // Preserve already localized concise Russian messages (HTTP 403/404, etc.)
        msg.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' } &&
            !msg.contains("Exception") &&
            !msg.contains("Error:") &&
            msg.length <= 220 ->
            msg
        else -> fallback
    }
}
