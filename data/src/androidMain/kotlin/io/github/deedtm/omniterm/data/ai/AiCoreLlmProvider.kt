package io.github.deedtm.omniterm.data.ai

import android.util.Base64
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * On-device Gemini Nano integration backed by Google Pixel AICore via ML Kit GenAI Prompt API.
 */
class AiCoreLlmProvider(
    private val dispatchers: DispatcherProvider,
    private val logger: DiagnosticLogger,
    private val isAppInForeground: () -> Boolean = { true },
) : LocalLlmProvider {

    private val inferenceMutex = Mutex()
    @Volatile
    private var busyCooldownUntilMs: Long = 0L

    @Volatile
    private var cachedClient: GenerativeModel? = null

    private fun getClient(): GenerativeModel {
        cachedClient?.let { return it }
        return synchronized(this) {
            cachedClient ?: Generation.getClient().also { cachedClient = it }
        }
    }

    override suspend fun checkAvailability(): LlmAvailability = withContext(dispatchers.io) {
        try {
            val status = getClient().checkStatus()
            when (status) {
                FeatureStatus.AVAILABLE -> LlmAvailability.Available
                FeatureStatus.DOWNLOADABLE -> {
                    logger.info("AICore", "Статус checkStatus: DOWNLOADABLE (модель нужно скачать)")
                    LlmAvailability.NeedsDownload
                }
                FeatureStatus.DOWNLOADING -> {
                    logger.info("AICore", "Статус checkStatus: DOWNLOADING")
                    LlmAvailability.Downloading
                }
                FeatureStatus.UNAVAILABLE -> {
                    val msg = "AICore не поддерживается или отключён на устройстве (FeatureStatus.UNAVAILABLE)"
                    logger.warn("AICore", msg)
                    LlmAvailability.Unavailable(msg)
                }
                else -> {
                    val msg = "Неизвестный статус AICore ($status)"
                    logger.warn("AICore", msg)
                    LlmAvailability.Unavailable(msg)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val msg = mapDiagnostics(t)
            logger.error("AICore", "Ошибка checkStatus: $msg", formatExceptionDetails(t))
            LlmAvailability.Unavailable(msg)
        }
    }

    override fun downloadModel(): Flow<AiCoreDownloadProgress> = flow {
        logger.info("AICore", "Запуск загрузки модели AICore...")
        getClient().download().collect { status ->
            when (status) {
                is DownloadStatus.DownloadStarted -> {
                    logger.info("AICore", "Загрузка модели началась (${status.bytesToDownload} байт)")
                    emit(AiCoreDownloadProgress.Started)
                }
                is DownloadStatus.DownloadProgress ->
                    emit(AiCoreDownloadProgress.Progress(status.totalBytesDownloaded))
                is DownloadStatus.DownloadCompleted -> {
                    logger.info("AICore", "Загрузка модели AICore завершена")
                    emit(AiCoreDownloadProgress.Completed)
                }
                is DownloadStatus.DownloadFailed -> {
                    val msg = mapDiagnostics(status.e)
                    logger.error("AICore", "Сбой загрузки модели: $msg", formatExceptionDetails(status.e))
                    emit(AiCoreDownloadProgress.Failed(msg))
                }
            }
        }
    }.catch { t ->
        if (t is CancellationException) throw t
        val msg = mapDiagnostics(t)
        logger.error("AICore", "Исключение потока загрузки AICore: $msg", formatExceptionDetails(t))
        emit(AiCoreDownloadProgress.Failed(msg))
    }.flowOn(dispatchers.io)

    override suspend fun runPingTest(): AppResult<String> = withContext(dispatchers.io) {
        inferenceMutex.withLock {
            if (!isAppInForeground()) {
                val msg = "Локальный AICore работает только пока приложение открыто на экране."
                logger.warn("AICore", "Пропуск пинг-теста в фоне (foreground=false)")
                return@withLock AppResult.Failure(AppError.AiCoreUnavailable(msg))
            }
            val nowCheck = System.currentTimeMillis()
            if (nowCheck < busyCooldownUntilMs) {
                val leftSec = ((busyCooldownUntilMs - nowCheck) / 1000L).coerceAtLeast(1L)
                val msg = "AICore недавно был занят — пауза ещё ${leftSec} сек."
                logger.warn("AICore", msg)
                return@withLock AppResult.Failure(AppError.AiCoreUnavailable(msg))
            }
            val startMs = System.currentTimeMillis()
            try {
                val client = getClient()
                val status = client.checkStatus()
                if (status != FeatureStatus.AVAILABLE) {
                    val msg = when (status) {
                        FeatureStatus.DOWNLOADABLE -> "Модель не скачана (DOWNLOADABLE) — нажмите «Скачать»"
                        FeatureStatus.DOWNLOADING -> "Модель ещё скачивается (DOWNLOADING)"
                        FeatureStatus.UNAVAILABLE -> "AICore недоступен (UNAVAILABLE)"
                        else -> "AICore не готов (статус=$status)"
                    }
                    logger.warn("AICore", "Пинг-тест отклонён: $msg")
                    return@withLock AppResult.Failure(AppError.AiCoreUnavailable(msg))
                }

                val baseModel = runCatching { client.getBaseModelName() }.getOrDefault("gemini-nano")
                val tokenLimit = runCatching { client.getTokenLimit() }.getOrElse { 1024 }
                val pingReq = GenerateContentRequest.Builder(TextPart("Ответь одним словом: OK")).apply {
                    temperature = 0.0f
                    maxOutputTokens = 32
                }.build()

                val response = client.generateContent(pingReq)
                val reply = response.candidates.firstOrNull()?.text?.trim().orEmpty()
                val elapsed = System.currentTimeMillis() - startMs
                val summary = "AICore готов • $baseModel • лимит $tokenLimit ток. • ответ «${reply.take(32)}» (${elapsed} мс)"
                logger.info("AICore", "Пинг-тест успешен: $summary")
                AppResult.Success(summary)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (t is GenAiException && t.errorCode == GenAiException.ErrorCode.BUSY) {
                    busyCooldownUntilMs = System.currentTimeMillis() + BUSY_COOLDOWN_MS
                }
                val msg = mapDiagnostics(t)
                logger.error("AICore", "Ошибка пинг-теста: $msg", formatExceptionDetails(t))
                AppResult.Failure(AppError.AiCoreUnavailable(msg))
            }
        }
    }

    override suspend fun listModels(): AppResult<List<String>> = withContext(dispatchers.io) {
        try {
            val baseModel = runCatching { getClient().getBaseModelName() }.getOrNull()
            AppResult.Success(listOfNotNull(baseModel?.takeIf { it.isNotBlank() }, "gemini-nano").distinct())
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            AppResult.Success(listOf("gemini-nano"))
        }
    }

    override suspend fun completeJson(
        systemPrompt: String,
        userPrompt: String,
        modelId: String,
        maxOutputTokens: Int,
        imagesBase64Jpeg: List<String>,
        audioInputs: List<LlmAudioInput>,
    ): AppResult<LlmRawResponse> = withContext(dispatchers.io) {
        if (audioInputs.isNotEmpty()) {
            return@withContext AppResult.Failure(
                AppError.Parse("Локальный AICore принимает текст и фото. Для голосового ввода нажми «Голос» с системной диктовкой."),
            )
        }
        val decodedImages: List<ByteArray> = imagesBase64Jpeg.take(2).mapNotNull { b64 ->
            runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
        }
        inferenceMutex.withLock {
            if (!isAppInForeground()) {
                val msg = "Локальный AICore работает только пока приложение открыто на экране."
                logger.warn("AICore", "Пропуск запроса в фоне (foreground=false)")
                return@withLock AppResult.Failure(AppError.AiCoreUnavailable(msg))
            }
            val nowCheck = System.currentTimeMillis()
            if (nowCheck < busyCooldownUntilMs) {
                val leftSec = ((busyCooldownUntilMs - nowCheck) / 1000L).coerceAtLeast(1L)
                val msg = "AICore недавно был занят — пауза ещё ${leftSec} сек."
                logger.warn("AICore", msg)
                return@withLock AppResult.Failure(AppError.AiCoreUnavailable(msg))
            }
            val startMs = System.currentTimeMillis()
            try {
                val client = getClient()
                val status = client.checkStatus()
                if (status != FeatureStatus.AVAILABLE) {
                    val msg = when (status) {
                        FeatureStatus.DOWNLOADABLE -> "Модель AICore ещё не скачана (Настройки → Скачать)"
                        FeatureStatus.DOWNLOADING -> "Модель AICore ещё скачивается"
                        else -> "AICore недоступен (статус=$status)"
                    }
                    logger.warn("AICore", "Запрос прерван: $msg")
                    return@withLock AppResult.Failure(AppError.AiCoreUnavailable(msg))
                }

                val tokenLimit = try {
                    client.getTokenLimit()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    1024
                }
                val safeOutTokens = maxOutputTokens.coerceIn(192, minOf(1200, (tokenLimit * 40 / 100).coerceAtLeast(256)))
                val safeInputBudget = (tokenLimit - safeOutTokens - 32).coerceAtLeast(300)

                var trimmedUserPrompt = userPrompt
                var combinedPrompt = "$systemPrompt\n\n$trimmedUserPrompt"
                var request = buildRequest(combinedPrompt, safeOutTokens, decodedImages)

                var actualPromptTokens = try {
                    client.countTokens(request).totalTokens
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                var trimRound = 0
                while (actualPromptTokens != null && actualPromptTokens > safeInputBudget && trimRound < 4 && trimmedUserPrompt.length > 200) {
                    trimRound++
                    val ratio = (safeInputBudget.toFloat() / actualPromptTokens.toFloat()).coerceIn(0.45f, 0.9f)
                    val targetLen = (trimmedUserPrompt.length * ratio * 0.90f).toInt().coerceAtLeast(180)
                    val cut = trimmedUserPrompt.lastIndexOf('\n', targetLen).takeIf { it >= 120 } ?: targetLen
                    trimmedUserPrompt = trimmedUserPrompt.take(cut)
                    combinedPrompt = "$systemPrompt\n\n$trimmedUserPrompt"
                    request = buildRequest(combinedPrompt, safeOutTokens, decodedImages)
                    actualPromptTokens = try {
                        client.countTokens(request).totalTokens
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                }

                logger.info(
                    "AICore",
                    "Отправка запроса в Gemini Nano (limit=$tokenLimit, inTokens=${actualPromptTokens ?: "?"}, imgs=${decodedImages.size}, maxOut=$safeOutTokens)",
                )

                val response = try {
                    client.generateContent(request)
                } catch (busyEx: GenAiException) {
                    val delayDuration = busyEx.retryDelay
                    val isHardBusyReject = busyEx.aiCoreErrorType == 2 &&
                        (delayDuration == null || delayDuration.isZero)
                    if (busyEx.errorCode == GenAiException.ErrorCode.BUSY && !isHardBusyReject && isAppInForeground()) {
                        val waitMs = (delayDuration?.toMillis() ?: 1_800L).coerceIn(1_800L, 8_000L)
                        logger.warn("AICore", "AICore BUSY (9) — однократный повтор через ${waitMs} мс")
                        delay(waitMs)
                        if (!isAppInForeground()) throw busyEx
                        client.generateContent(request)
                    } else {
                        throw busyEx
                    }
                }
                val text = response.candidates.firstOrNull()?.text
                if (text.isNullOrBlank()) {
                    logger.warn("AICore", "AICore вернул пустой ответ (candidates=${response.candidates.size})")
                    return@withLock AppResult.Failure(AppError.Parse("AICore вернул пустой ответ"))
                }

                val promptTok = actualPromptTokens ?: TokenEstimator.estimateTokens(combinedPrompt)
                val completionTok = TokenEstimator.estimateTokens(text)
                val elapsed = System.currentTimeMillis() - startMs
                logger.info("AICore", "Ответ получен за ${elapsed} мс (~$completionTok ток.)")

                AppResult.Success(
                    LlmRawResponse(
                        content = text,
                        promptTokens = promptTok,
                        cachedPromptTokens = 0,
                        completionTokens = completionTok,
                        modelUsed = runCatching { client.getBaseModelName() }.getOrNull().orEmpty().ifBlank { modelId },
                    ),
                )
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (t is GenAiException && t.errorCode == GenAiException.ErrorCode.BUSY) {
                    busyCooldownUntilMs = System.currentTimeMillis() + BUSY_COOLDOWN_MS
                }
                val msg = mapDiagnostics(t)
                logger.error("AICore", "Сбой generateContent: $msg", formatExceptionDetails(t))
                AppResult.Failure(AppError.AiCoreUnavailable(msg))
            }
        }
    }

    private fun buildRequest(
        promptText: String,
        outTokens: Int,
        jpegImages: List<ByteArray> = emptyList(),
    ): GenerateContentRequest {
        val builder = if (jpegImages.isEmpty()) {
            GenerateContentRequest.Builder(TextPart(promptText))
        } else {
            val content = Content.Builder().apply {
                jpegImages.forEach { addPart(ImagePart(it)) }
                text(promptText)
            }.build()
            GenerateContentRequest.Builder(content)
        }
        return builder.apply {
            temperature = 0.1f
            maxOutputTokens = outTokens
        }.build()
    }

    private fun mapDiagnostics(t: Throwable): String {
        if (t is GenAiException) {
            val codeName = errorCodeName(t.errorCode)
            val coreTag = "[${codeName}, aiCore=${t.aiCoreErrorCode}/${t.aiCoreErrorType}]"
            return when (t.errorCode) {
                GenAiException.ErrorCode.NOT_AVAILABLE ->
                    "AICore недоступен на устройстве $coreTag"
                GenAiException.ErrorCode.NOT_SUPPORTED ->
                    "Gemini Nano не поддерживается или не активирован $coreTag"
                GenAiException.ErrorCode.BUSY ->
                    "AICore занят другой задачей — повторите позже $coreTag"
                GenAiException.ErrorCode.REQUEST_TOO_LARGE ->
                    "Промпт превысил окно локальной модели $coreTag"
                GenAiException.ErrorCode.REQUEST_TOO_SMALL ->
                    "Слишком короткий запрос к модели $coreTag"
                GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ->
                    "Превышена дневная квота батареи AICore для приложения $coreTag"
                GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED ->
                    "AICore запрещает запуск в фоне $coreTag"
                GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE ->
                    "Недостаточно свободного места для модели $coreTag"
                GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE ->
                    "Требуется обновление системы или Android AICore $coreTag"
                GenAiException.ErrorCode.AICORE_INCOMPATIBLE ->
                    "Версия Android AICore несовместима $coreTag"
                GenAiException.ErrorCode.CANCELLED ->
                    "Запрос к AICore отменён $coreTag"
                GenAiException.ErrorCode.RESPONSE_GENERATION_ERROR,
                GenAiException.ErrorCode.RESPONSE_PROCESSING_ERROR,
                GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR,
                -> "Ошибка обработки AICore $coreTag"
                else -> "Ошибка AICore: ${t.message ?: codeName} $coreTag"
            }
        }
        val raw = t.message.orEmpty()
        return when {
            t is NoSuchMethodError || raw.contains("NoSuchMethodError", ignoreCase = true) ->
                "Несовместимость библиотек AICore (${t.javaClass.simpleName}: ${raw.take(120)})"
            raw.contains("601") || raw.contains("BINDING", ignoreCase = true) ->
                "Нет подключения к сервису Android AICore (код 601). Проверьте обновления AICore и статус системы"
            raw.isBlank() -> t.javaClass.simpleName
            else -> "${t.javaClass.simpleName}: $raw"
        }
    }

    private fun errorCodeName(code: Int): String = when (code) {
        GenAiException.ErrorCode.UNKNOWN -> "UNKNOWN"
        GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR -> "REQUEST_PROCESSING_ERROR"
        GenAiException.ErrorCode.CANCELLED -> "CANCELLED"
        GenAiException.ErrorCode.NOT_AVAILABLE -> "NOT_AVAILABLE"
        GenAiException.ErrorCode.BUSY -> "BUSY"
        GenAiException.ErrorCode.RESPONSE_PROCESSING_ERROR -> "RESPONSE_PROCESSING_ERROR"
        GenAiException.ErrorCode.REQUEST_TOO_LARGE -> "REQUEST_TOO_LARGE"
        GenAiException.ErrorCode.REQUEST_TOO_SMALL -> "REQUEST_TOO_SMALL"
        GenAiException.ErrorCode.RESPONSE_GENERATION_ERROR -> "RESPONSE_GENERATION_ERROR"
        GenAiException.ErrorCode.NOT_SUPPORTED -> "NOT_SUPPORTED"
        GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "BATTERY_QUOTA_EXCEEDED"
        GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> "BACKGROUND_USE_BLOCKED"
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> "NOT_ENOUGH_DISK_SPACE"
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE -> "NEEDS_SYSTEM_UPDATE"
        GenAiException.ErrorCode.AICORE_INCOMPATIBLE -> "AICORE_INCOMPATIBLE"
        GenAiException.ErrorCode.INVALID_INPUT_IMAGE -> "INVALID_INPUT_IMAGE"
        GenAiException.ErrorCode.CACHE_PROCESSING_ERROR -> "CACHE_PROCESSING_ERROR"
        GenAiException.ErrorCode.STRUCTURED_OUTPUT_REQUEST_ERROR -> "STRUCTURED_OUTPUT_REQUEST_ERROR"
        GenAiException.ErrorCode.STRUCTURED_OUTPUT_RESPONSE_ERROR -> "STRUCTURED_OUTPUT_RESPONSE_ERROR"
        GenAiException.ErrorCode.STRUCTURED_OUTPUT_MAX_TOKENS_ERROR -> "STRUCTURED_OUTPUT_MAX_TOKENS_ERROR"
        else -> "CODE_$code"
    }

    private fun formatExceptionDetails(t: Throwable): String = buildString {
        appendLine("${t.javaClass.name}: ${t.message}")
        if (t is GenAiException) {
            appendLine("errorCode=${t.errorCode} (${errorCodeName(t.errorCode)}), aiCoreErrorCode=${t.aiCoreErrorCode}, aiCoreErrorType=${t.aiCoreErrorType}, retryDelay=${t.retryDelay}")
        }
        append(t.stackTraceToString().take(1200))
    }

    companion object {
        private const val BUSY_COOLDOWN_MS = 25_000L
    }
}
