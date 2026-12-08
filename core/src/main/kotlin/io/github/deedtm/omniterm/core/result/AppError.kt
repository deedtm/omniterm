package io.github.deedtm.omniterm.core.result

/**
 * Typed domain and infrastructure error hierarchy propagated cleanly across layers.
 */
sealed interface AppError {
    val message: String

    data class Network(
        override val message: String,
        val httpCode: Int? = null,
    ) : AppError

    data class Parse(override val message: String) : AppError

    data class AiCoreUnavailable(val reason: String) : AppError {
        override val message: String = reason
    }

    data object AiCoreNeedsDownload : AppError {
        override val message: String = "Локальная модель Gemini Nano не скачана в AICore"
    }

    data class AiCoreBindingFailed(override val message: String) : AppError

    data class AuthInvalid(val providerName: String) : AppError {
        override val message: String = "Неверный или просроченный API-ключ для $providerName"
    }

    data class RateLimited(val retryAfterSec: Int? = null) : AppError {
        override val message: String = if (retryAfterSec != null) {
            "Превышен лимит запросов, повторите через $retryAfterSec сек."
        } else {
            "Превышен лимит запросов провайдера"
        }
    }

    data class TokenBudgetExceeded(val estimated: Int, val maxAllowed: Int) : AppError {
        override val message: String = "Оценка промпта ($estimated токенов) превышает лимит ($maxAllowed)"
    }

    data class Busy(
        val activeJobLabel: String,
        override val message: String = "ИИ сейчас занят: $activeJobLabel",
    ) : AppError

    data class Storage(override val message: String) : AppError

    data class Unknown(override val message: String) : AppError
}
