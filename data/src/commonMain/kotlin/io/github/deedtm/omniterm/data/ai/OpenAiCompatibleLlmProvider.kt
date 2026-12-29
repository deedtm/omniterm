package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Unified OpenAI-compatible client supporting DeepSeek, Kimi (Global / CN), and custom endpoints.
 */
class OpenAiCompatibleLlmProvider(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
    private val logger: DiagnosticLogger?,
    private val providerDisplayName: String,
    private val baseUrlProvider: () -> String,
    private val apiKeyProvider: suspend () -> String,
    private val fallbackModels: List<String>,
) : LlmProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
    }

    @Serializable
    private data class ChatMessage(
        val role: String,
        val content: JsonElement,
    )

    @Serializable
    private data class ResponseFormat(
        val type: String,
    )

    @Serializable
    private data class ChatRequest(
        val model: String,
        val messages: List<ChatMessage>,
        val temperature: Double? = null,
        @SerialName("max_tokens") val maxTokens: Int? = null,
        @SerialName("response_format") val responseFormat: ResponseFormat? = null,
        @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    )

    @Serializable
    private data class ChatChoiceMessage(
        val content: String? = null,
        @SerialName("reasoning_content") val reasoningContent: String? = null,
        val reasoning: String? = null,
    )

    @Serializable
    private data class ChatChoice(
        val message: ChatChoiceMessage? = null,
        @SerialName("finish_reason") val finishReason: String? = null,
    )

    @Serializable
    private data class PromptTokensDetails(
        @SerialName("cached_tokens") val cachedTokens: Int = 0,
    )

    @Serializable
    private data class UsageDto(
        @SerialName("prompt_tokens") val promptTokens: Int = 0,
        @SerialName("completion_tokens") val completionTokens: Int = 0,
        @SerialName("prompt_cache_hit_tokens") val deepseekCacheHitTokens: Int? = null,
        @SerialName("prompt_tokens_details") val promptTokensDetails: PromptTokensDetails? = null,
    )

    @Serializable
    private data class ChatResponse(
        val choices: List<ChatChoice> = emptyList(),
        val usage: UsageDto? = null,
        val model: String? = null,
    )

    @Serializable
    private data class ModelItem(val id: String)

    @Serializable
    private data class ModelsResponse(val data: List<ModelItem> = emptyList())

    @Serializable
    private data class DeepSeekBalanceInfo(
        val currency: String = "USD",
        @SerialName("total_balance") val totalBalance: String = "0",
        @SerialName("granted_balance") val grantedBalance: String = "0",
        @SerialName("topped_up_balance") val toppedUpBalance: String = "0",
    )

    @Serializable
    private data class DeepSeekBalanceResponse(
        @SerialName("is_available") val isAvailable: Boolean = true,
        @SerialName("balance_infos") val balanceInfos: List<DeepSeekBalanceInfo> = emptyList(),
    )

    @Serializable
    private data class MoonshotBalanceData(
        @SerialName("available_balance") val availableBalance: Double? = null,
        @SerialName("voucher_balance") val voucherBalance: Double? = null,
        @SerialName("cash_balance") val cashBalance: Double? = null,
    )

    @Serializable
    private data class MoonshotBalanceResponse(
        val code: Int = 0,
        val status: Boolean = true,
        val data: MoonshotBalanceData? = null,
    )

    @Serializable
    private data class OpenRouterCreditsData(
        @SerialName("total_credits") val totalCredits: Double? = null,
        @SerialName("total_usage") val totalUsage: Double? = null,
    )

    @Serializable
    private data class OpenRouterCreditsResponse(val data: OpenRouterCreditsData? = null)

    @Serializable
    private data class OpenRouterKeyData(
        val limit: Double? = null,
        @SerialName("limit_remaining") val limitRemaining: Double? = null,
        val usage: Double? = null,
    )

    @Serializable
    private data class OpenRouterKeyResponse(val data: OpenRouterKeyData? = null)

    override suspend fun checkAvailability(): LlmAvailability {
        val key = apiKeyProvider()
        return if (key.isBlank()) {
            LlmAvailability.MissingApiKey
        } else {
            LlmAvailability.Available
        }
    }

    override suspend fun fetchBalance(): ProviderBalanceState = withContext(dispatchers.io) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank()) {
            return@withContext ProviderBalanceState.MissingKey
        }
        val base = validatedBaseUrlOrNull()
            ?: return@withContext ProviderBalanceState.Unsupported("Недопустимый URL сервера")
        val host = runCatching { Url(base).host.lowercase() }.getOrDefault("")
        val now = io.github.deedtm.omniterm.core.time.DateTimeUtils.currentEpochMillis()
        try {
            when {
                hostMatchesDomain(host, "deepseek.com") -> fetchDeepSeekBalance(base, apiKey, now)
                hostMatchesDomain(host, "moonshot.ai") || hostMatchesDomain(host, "moonshot.cn") -> fetchMoonshotBalance(base, apiKey, now)
                hostMatchesDomain(host, "openrouter.ai") -> fetchOpenRouterBalance(base, apiKey, now)
                else -> ProviderBalanceState.Unsupported("Сервер не отдаёт баланс по API")
            }
        } catch (ex: Exception) {
            logger?.info("CloudBalance", "$providerDisplayName: не удалось получить баланс (${ex.message})")
            ProviderBalanceState.Error(io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось проверить баланс"))
        }
    }

    private suspend fun fetchDeepSeekBalance(baseUrl: String, apiKey: String, now: Long): ProviderBalanceState {
        val root = baseUrl.removeSuffix("/v1")
        val response = httpClient.get("$root/user/balance") {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
        }
        if (response.status.value in listOf(401, 403)) {
            return ProviderBalanceState.Error("Неверный API-ключ")
        }
        if (!response.status.isSuccess()) {
            return ProviderBalanceState.Error("HTTP ${response.status.value}")
        }
        val parsed = json.decodeFromString<DeepSeekBalanceResponse>(response.bodyAsText())
        val infos = parsed.balanceInfos
        val nonZero = infos.filter { (it.totalBalance.toDoubleOrNull() ?: 0.0) > 0.0 }.ifEmpty { infos }
        val formatted = if (nonZero.isEmpty()) {
            "0.00 USD"
        } else {
            nonZero.joinToString(" / ") { info ->
                formatCurrency(info.totalBalance.toDoubleOrNull() ?: 0.0, info.currency)
            }
        }
        val first = nonZero.firstOrNull()
        val granted = first?.grantedBalance?.toDoubleOrNull() ?: 0.0
        val toppedUp = first?.toppedUpBalance?.toDoubleOrNull() ?: 0.0
        val details = when {
            granted > 0.0 && toppedUp > 0.0 && first != null ->
                "основной ${formatCurrency(toppedUp, first.currency)} + грант ${formatCurrency(granted, first.currency)}"
            granted > 0.0 && first != null ->
                "грант ${formatCurrency(granted, first.currency)}"
            else -> if (parsed.isAvailable) "доступен" else "баланс исчерпан"
        }
        val anyPositive = infos.any { (it.totalBalance.toDoubleOrNull() ?: 0.0) > 0.0 }
        return ProviderBalanceState.Available(
            formattedBalance = formatted,
            details = details,
            isLowOrEmpty = !parsed.isAvailable || !anyPositive,
            checkedAtEpochMs = now,
        )
    }

    private suspend fun fetchMoonshotBalance(baseUrl: String, apiKey: String, now: Long): ProviderBalanceState {
        val response = httpClient.get("$baseUrl/users/me/balance") {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
        }
        if (response.status.value in listOf(401, 403)) {
            return ProviderBalanceState.Error("Неверный API-ключ")
        }
        if (!response.status.isSuccess()) {
            return ProviderBalanceState.Error("HTTP ${response.status.value}")
        }
        val parsed = json.decodeFromString<MoonshotBalanceResponse>(response.bodyAsText())
        val data = parsed.data
        if (!parsed.status || data == null || data.availableBalance == null) {
            return ProviderBalanceState.Error("Ответ ${parsed.code}")
        }
        val host = runCatching { Url(baseUrl).host.lowercase() }.getOrDefault("")
        val currency = if (hostMatchesDomain(host, "moonshot.cn")) "CNY" else "USD"
        val avail = data.availableBalance
        val voucher = data.voucherBalance ?: 0.0
        val cash = data.cashBalance ?: avail
        val details = if (voucher > 0.0) {
            "деньги ${formatCurrency(cash, currency)} + ваучер ${formatCurrency(voucher, currency)}"
        } else {
            ""
        }
        return ProviderBalanceState.Available(
            formattedBalance = formatCurrency(avail, currency),
            details = details,
            isLowOrEmpty = avail <= 0.0,
            checkedAtEpochMs = now,
        )
    }

    private suspend fun fetchOpenRouterBalance(baseUrl: String, apiKey: String, now: Long): ProviderBalanceState {
        val creditsResp = httpClient.get("$baseUrl/credits") {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
        }
        if (creditsResp.status.value == 401) {
            return ProviderBalanceState.Error("Неверный API-ключ")
        }
        if (creditsResp.status.isSuccess()) {
            val parsed = json.decodeFromString<OpenRouterCreditsResponse>(creditsResp.bodyAsText())
            val total = parsed.data?.totalCredits
            if (total != null) {
                val used = parsed.data.totalUsage ?: 0.0
                val rem = total - used
                return ProviderBalanceState.Available(
                    formattedBalance = formatCurrency(rem, "USD"),
                    details = "потрачено ${formatCurrency(used, "USD")} из ${formatCurrency(total, "USD")}",
                    isLowOrEmpty = rem <= 0.0,
                    checkedAtEpochMs = now,
                )
            }
        }

        val keyResp = httpClient.get("$baseUrl/key") {
            header(HttpHeaders.Authorization, "Bearer $apiKey")
        }
        if (keyResp.status.value in listOf(401, 403)) {
            return ProviderBalanceState.Error("Неверный API-ключ")
        }
        if (!keyResp.status.isSuccess()) {
            return ProviderBalanceState.Error("HTTP ${keyResp.status.value}")
        }
        val keyData = json.decodeFromString<OpenRouterKeyResponse>(keyResp.bodyAsText()).data
            ?: return ProviderBalanceState.Error("Пустой ответ")
        val remaining = keyData.limitRemaining
        val usage = keyData.usage
        return when {
            remaining != null -> ProviderBalanceState.Available(
                formattedBalance = formatCurrency(remaining, "USD"),
                details = usage?.let { "потрачено ${formatCurrency(it, "USD")}" }.orEmpty(),
                isLowOrEmpty = remaining <= 0.0,
                checkedAtEpochMs = now,
            )
            usage != null -> ProviderBalanceState.Available(
                formattedBalance = "потрачено ${formatCurrency(usage, "USD")}",
                details = "без лимита ключа",
                isLowOrEmpty = false,
                checkedAtEpochMs = now,
            )
            else -> ProviderBalanceState.Unsupported("Нет данных о балансе ключа")
        }
    }

    private fun formatCurrency(amount: Double, currency: String): String {
        val absVal = kotlin.math.abs(amount)
        val decimals = if (absVal > 0.0 && absVal < 0.01) 4 else 2
        val num = io.github.deedtm.omniterm.core.text.NumberFormatter.formatDecimal(absVal, decimals)
        val sign = if (amount < 0.0) "-" else ""
        return when (currency.uppercase()) {
            "USD" -> "${sign}$$num"
            "CNY", "RMB" -> "${sign}¥$num"
            else -> "${sign}$num $currency"
        }
    }

    override suspend fun listModels(): AppResult<List<String>> = withContext(dispatchers.io) {
        val apiKey = apiKeyProvider()
        if (apiKey.isBlank()) {
            return@withContext AppResult.Failure(AppError.AuthInvalid(providerDisplayName))
        }
        val baseUrl = validatedBaseUrlOrNull()
            ?: return@withContext AppResult.Failure(AppError.Parse("Недопустимый URL сервера (разрешён HTTPS или локальный loopback)"))
        try {
            val response = httpClient.get("$baseUrl/models") {
                header(HttpHeaders.Authorization, "Bearer $apiKey")
            }
            when (response.status.value) {
                401, 403 -> return@withContext AppResult.Failure(AppError.AuthInvalid(providerDisplayName))
                429 -> return@withContext AppResult.Failure(AppError.RateLimited())
            }
            if (!response.status.isSuccess()) {
                return@withContext AppResult.Failure(
                    AppError.Network("HTTP ${response.status.value} при загрузке моделей", response.status.value),
                )
            }
            val parsed = json.decodeFromString<ModelsResponse>(response.bodyAsText())
            val ids = parsed.data.map { it.id }.distinct().sorted()
            AppResult.Success(if (ids.isNotEmpty()) ids else fallbackModels)
        } catch (ex: Exception) {
            logger?.error("CloudModels", "$providerDisplayName: ошибка загрузки моделей (${ex.message})")
            AppResult.Failure(
                AppError.Network(io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось загрузить список моделей"), null),
            )
        }
    }

    private sealed interface AttemptOutcome {
        data class Success(val raw: LlmRawResponse) : AttemptOutcome
        data class EmptyContent(
            val finishReason: String?,
            val reasoningText: String,
            val completionTokens: Int,
            val promptTokens: Int,
            val cachedPromptTokens: Int,
            val modelUsed: String,
            val rawBody: String,
        ) : AttemptOutcome
        data class Error(val error: AppError) : AttemptOutcome
    }

    @Serializable
    private data class TranscriptionResponse(val text: String = "")

    override suspend fun completeJson(
        systemPrompt: String,
        userPrompt: String,
        modelId: String,
        maxOutputTokens: Int,
        imagesBase64Jpeg: List<String>,
        audioInputs: List<LlmAudioInput>,
    ): AppResult<LlmRawResponse> = withContext(dispatchers.io) {
        val apiKey = apiKeyProvider()
        if (apiKey.isBlank()) {
            return@withContext AppResult.Failure(AppError.AuthInvalid(providerDisplayName))
        }

        val resolvedModel = modelId.ifBlank { fallbackModels.firstOrNull().orEmpty() }
        if (resolvedModel.isBlank()) {
            return@withContext AppResult.Failure(AppError.Parse("Не указана модель для $providerDisplayName"))
        }

        val baseUrl = validatedBaseUrlOrNull()
            ?: return@withContext AppResult.Failure(AppError.Parse("Недопустимый URL сервера (разрешён HTTPS или локальный loopback)"))
        val url = "$baseUrl/chat/completions"

        fun buildUserContent(promptText: String, includeAudio: Boolean): JsonElement {
            val activeAudio = if (includeAudio) audioInputs.take(2) else emptyList()
            return if (imagesBase64Jpeg.isEmpty() && activeAudio.isEmpty()) {
                JsonPrimitive(promptText)
            } else {
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("text", promptText)
                        },
                    )
                    imagesBase64Jpeg.take(4).forEach { b64 ->
                        add(
                            buildJsonObject {
                                put("type", "image_url")
                                put(
                                    "image_url",
                                    buildJsonObject {
                                        put("url", "data:image/jpeg;base64,$b64")
                                    },
                                )
                            },
                        )
                    }
                    activeAudio.forEach { clip ->
                        add(
                            buildJsonObject {
                                put("type", "input_audio")
                                put(
                                    "input_audio",
                                    buildJsonObject {
                                        put("data", clip.base64Data)
                                        put("format", clip.format)
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }

        var messages = listOf(
            ChatMessage("system", JsonPrimitive(systemPrompt)),
            ChatMessage("user", buildUserContent(userPrompt, includeAudio = true)),
        )

        val isDeepSeek = baseUrl.contains("deepseek.com", ignoreCase = true) ||
            resolvedModel.startsWith("deepseek", ignoreCase = true)
        val isLegacyReasoner = resolvedModel.contains("reasoner", ignoreCase = true) ||
            resolvedModel.contains("-r1", ignoreCase = true) ||
            resolvedModel.startsWith("o1", ignoreCase = true) ||
            resolvedModel.startsWith("o3", ignoreCase = true)
        val isReasoningCapable = isDeepSeek ||
            isLegacyReasoner ||
            resolvedModel.contains("thinking", ignoreCase = true) ||
            resolvedModel.contains("kimi-k3", ignoreCase = true)

        val effectiveMaxTokens = if (isReasoningCapable) {
            maxOf(maxOutputTokens, 8192)
        } else {
            maxOf(maxOutputTokens, 4096)
        }

        var unsupportedReasoningEffort = isLegacyReasoner || !isDeepSeek
        var unsupportedTemperature = isLegacyReasoner
        var unsupportedResponseFormat = isLegacyReasoner

        var outcome = sendChatRequest(
            url = url,
            apiKey = apiKey,
            request = ChatRequest(
                model = resolvedModel,
                messages = messages,
                temperature = if (unsupportedTemperature) null else 0.2,
                maxTokens = effectiveMaxTokens,
                responseFormat = if (unsupportedResponseFormat) null else ResponseFormat("json_object"),
                reasoningEffort = if (unsupportedReasoningEffort) null else "low",
            ),
        )

        // Retry cleanly when endpoint rejects optional fields (`response_format`, `reasoning_effort`, `temperature`) with HTTP 400
        if (outcome is AttemptOutcome.Error &&
            (outcome.error as? AppError.Network)?.httpCode == 400
        ) {
            val errMsg = outcome.error.message
            val dropFmt = errMsg.contains("response_format", ignoreCase = true) ||
                errMsg.contains("json_object", ignoreCase = true)
            val dropEffort = errMsg.contains("reasoning_effort", ignoreCase = true) ||
                errMsg.contains("reasoning", ignoreCase = true)
            val dropTemp = errMsg.contains("temperature", ignoreCase = true)
            if (dropFmt || dropEffort || dropTemp) {
                if (dropFmt) unsupportedResponseFormat = true
                if (dropEffort) unsupportedReasoningEffort = true
                if (dropTemp) unsupportedTemperature = true
                outcome = sendChatRequest(
                    url = url,
                    apiKey = apiKey,
                    request = ChatRequest(
                        model = resolvedModel,
                        messages = messages,
                        temperature = if (unsupportedTemperature) null else 0.2,
                        maxTokens = effectiveMaxTokens,
                        responseFormat = if (unsupportedResponseFormat) null else ResponseFormat("json_object"),
                        reasoningEffort = if (unsupportedReasoningEffort) null else "low",
                    ),
                )
            }
        }

        // If chat model doesn't support `input_audio` directly, transcribe via the same provider's /audio/transcriptions
        // endpoint and feed the transcript straight into the exact same model.
        if (audioInputs.isNotEmpty() &&
            outcome is AttemptOutcome.Error &&
            (outcome.error as? AppError.Network)?.httpCode in listOf(400, 415, 422)
        ) {
            val transcripts = audioInputs.mapNotNull { clip ->
                transcribeAudioViaSameProvider(baseUrl, apiKey, clip)
            }
            if (transcripts.isNotEmpty()) {
                val combinedPrompt = buildString {
                    append(userPrompt)
                    append("\n\n=== Расшифровка голосового вброса ===\n")
                    append(transcripts.joinToString("\n"))
                }
                messages = listOf(
                    ChatMessage("system", JsonPrimitive(systemPrompt)),
                    ChatMessage("user", buildUserContent(combinedPrompt, includeAudio = false)),
                )
                outcome = sendChatRequest(
                    url = url,
                    apiKey = apiKey,
                    request = ChatRequest(
                        model = resolvedModel,
                        messages = messages,
                        temperature = if (unsupportedTemperature) null else 0.2,
                        maxTokens = effectiveMaxTokens,
                        responseFormat = if (unsupportedResponseFormat) null else ResponseFormat("json_object"),
                        reasoningEffort = if (unsupportedReasoningEffort) null else "low",
                    ),
                )
            } else {
                return@withContext AppResult.Failure(
                    AppError.Parse("Сервер $providerDisplayName ($resolvedModel) не принял аудиофайл. Используй системную голосовую диктовку в кнопке «Голос»."),
                )
            }
        }

        if (outcome is AttemptOutcome.Error &&
            (outcome.error as? AppError.Network)?.httpCode == 400 &&
            imagesBase64Jpeg.isNotEmpty()
        ) {
            val errMsg = outcome.error.message
            if (errMsg.contains("image", ignoreCase = true) ||
                errMsg.contains("vision", ignoreCase = true) ||
                errMsg.contains("multimodal", ignoreCase = true)
            ) {
                return@withContext AppResult.Failure(
                    AppError.Parse("Модель $resolvedModel в $providerDisplayName отклонила картинку (API не принимает image_url)."),
                )
            }
        }

        // DeepSeek V4 thinking models default to high effort and JSON-mode clears malformed output to spaces;
        // if HTTP 200 returns blank `content`, retry with disabled reasoning effort, no response_format, and larger max_tokens.
        if (outcome is AttemptOutcome.EmptyContent) {
            logger?.warn(
                "CloudLLM",
                "Пустой ответ от $providerDisplayName/$resolvedModel (finish=${outcome.finishReason ?: "?"}, out=${outcome.completionTokens}, reasonLen=${outcome.reasoningText.length}) — повтор",
                outcome.rawBody.take(900),
            )
            val retryOutcome = sendChatRequest(
                url = url,
                apiKey = apiKey,
                request = ChatRequest(
                    model = resolvedModel,
                    messages = messages,
                    temperature = if (unsupportedTemperature) null else 0.2,
                    maxTokens = maxOf(effectiveMaxTokens * 2, 16384),
                    responseFormat = null,
                    reasoningEffort = if (unsupportedReasoningEffort) null else "none",
                ),
            )
            outcome = when (retryOutcome) {
                is AttemptOutcome.Success -> retryOutcome
                is AttemptOutcome.EmptyContent -> {
                    val rescued = extractJsonFromReasoning(retryOutcome.reasoningText)
                        ?: extractJsonFromReasoning(outcome.reasoningText)
                    if (rescued != null) {
                        logger?.warn("CloudLLM", "JSON извлечён из reasoning_content ($providerDisplayName/$resolvedModel)")
                        AttemptOutcome.Success(
                            LlmRawResponse(
                                content = rescued,
                                promptTokens = retryOutcome.promptTokens,
                                cachedPromptTokens = retryOutcome.cachedPromptTokens,
                                completionTokens = retryOutcome.completionTokens,
                                modelUsed = retryOutcome.modelUsed,
                            ),
                        )
                    } else {
                        logger?.error(
                            "CloudLLM",
                            "Повтор также вернул пустой content от $providerDisplayName/$resolvedModel (finish=${retryOutcome.finishReason ?: "?"})",
                            retryOutcome.rawBody.take(1200),
                        )
                        AttemptOutcome.Error(
                            AppError.Parse(
                                "Пустой ответ от $providerDisplayName ($resolvedModel, finish=${retryOutcome.finishReason ?: "?"}) — детали в журнале",
                            ),
                        )
                    }
                }
                is AttemptOutcome.Error -> retryOutcome
            }
        }

        when (outcome) {
            is AttemptOutcome.Success -> AppResult.Success(outcome.raw)
            is AttemptOutcome.EmptyContent -> AppResult.Failure(
                AppError.Parse("Пустой ответ от $providerDisplayName ($resolvedModel)"),
            )
            is AttemptOutcome.Error -> AppResult.Failure(outcome.error)
        }
    }

    private suspend fun sendChatRequest(
        url: String,
        apiKey: String,
        request: ChatRequest,
    ): AttemptOutcome {
        return try {
            val response = httpClient.post(url) {
                header(HttpHeaders.Authorization, "Bearer $apiKey")
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(request))
            }
            val rawBody = response.bodyAsText()
            when (response.status.value) {
                401, 403 -> return AttemptOutcome.Error(AppError.AuthInvalid(providerDisplayName))
                429 -> {
                    val retryAfter = response.headers["Retry-After"]?.toIntOrNull()
                    return AttemptOutcome.Error(AppError.RateLimited(retryAfter))
                }
            }
            if (!response.status.isSuccess()) {
                val msg = "HTTP ${response.status.value}: ${rawBody.take(240)}"
                logger?.error("CloudLLM", "$providerDisplayName ошибка запроса", msg)
                return AttemptOutcome.Error(
                    AppError.Network(msg, response.status.value),
                )
            }
            val parsed = json.decodeFromString<ChatResponse>(rawBody)
            val firstChoice = parsed.choices.firstOrNull()
            val message = firstChoice?.message
            val content = message?.content?.trim().orEmpty()
            val reasoningText = (message?.reasoningContent ?: message?.reasoning).orEmpty().trim()
            val usage = parsed.usage
            val promptTok = usage?.promptTokens ?: 0
            val completionTok = usage?.completionTokens ?: 0
            val cached = usage?.deepseekCacheHitTokens ?: usage?.promptTokensDetails?.cachedTokens ?: 0
            val usedModel = parsed.model ?: request.model

            if (content.isEmpty()) {
                return AttemptOutcome.EmptyContent(
                    finishReason = firstChoice?.finishReason,
                    reasoningText = reasoningText,
                    completionTokens = completionTok,
                    promptTokens = promptTok,
                    cachedPromptTokens = cached,
                    modelUsed = usedModel,
                    rawBody = rawBody,
                )
            }

            logger?.info(
                "CloudLLM",
                "Ответ $providerDisplayName/$usedModel (in=$promptTok, out=$completionTok, cache=$cached)",
            )
            AttemptOutcome.Success(
                LlmRawResponse(
                    content = content,
                    promptTokens = promptTok,
                    cachedPromptTokens = cached,
                    completionTokens = completionTok,
                    modelUsed = usedModel,
                ),
            )
        } catch (ex: Exception) {
            logger?.error("CloudLLM", "Исключение $providerDisplayName: ${ex.message}", ex.stackTraceToString().take(800))
            AttemptOutcome.Error(
                AppError.Network(
                    io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Ошибка запроса к $providerDisplayName"),
                    null,
                ),
            )
        }
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private suspend fun transcribeAudioViaSameProvider(
        baseUrl: String,
        apiKey: String,
        clip: LlmAudioInput,
    ): String? {
        val rawBytes = runCatching {
            kotlin.io.encoding.Base64.decode(clip.base64Data.replace("\n", "").replace("\r", "").trim())
        }.getOrNull() ?: return null
        val mime = when (clip.format.lowercase()) {
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "ogg", "opus" -> "audio/ogg"
            "m4a" -> "audio/mp4"
            else -> "application/octet-stream"
        }
        val host = runCatching { Url(baseUrl).host.lowercase() }.getOrDefault("")
        val whisperModel = when {
            hostMatchesDomain(host, "groq.com") -> "whisper-large-v3-turbo"
            else -> "whisper-1"
        }
        return runCatching {
            val response = httpClient.submitFormWithBinaryData(
                url = "$baseUrl/audio/transcriptions",
                formData = formData {
                    append("model", whisperModel)
                    append("language", "ru")
                    append(
                        "file",
                        rawBytes,
                        Headers.build {
                            val safeFileName = clip.fileName
                                .substringAfterLast('/')
                                .substringAfterLast('\\')
                                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                .take(80)
                                .ifBlank { "audio.ogg" }
                            append(HttpHeaders.ContentType, mime)
                            append(HttpHeaders.ContentDisposition, "filename=\"$safeFileName\"")
                        },
                    )
                },
            ) {
                header(HttpHeaders.Authorization, "Bearer $apiKey")
            }
            if (!response.status.isSuccess()) return@runCatching null
            val parsed = json.decodeFromString<TranscriptionResponse>(response.bodyAsText())
            parsed.text.trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun extractJsonFromReasoning(reasoningText: String): String? {
        if (reasoningText.isBlank()) return null
        val firstBrace = reasoningText.indexOf('{')
        if (firstBrace < 0) return null
        val candidate = JsonExtractor.extractJsonObject(reasoningText.substring(firstBrace))
        return candidate.takeIf { it.startsWith("{") && it.endsWith("}") && it.length > 10 }
    }

    private fun hostMatchesDomain(host: String, domain: String): Boolean {
        val h = host.lowercase()
        val d = domain.lowercase()
        return h == d || h.endsWith(".$d")
    }

    private fun validatedBaseUrlOrNull(): String? {
        val raw = baseUrlProvider().trim().trimEnd('/')
        if (raw.isEmpty()) return null
        val parsed = runCatching { Url(raw) }.getOrNull() ?: return null
        val host = parsed.host.lowercase().trim('[', ']')
        if (host.isEmpty()) return null
        if (host.startsWith("169.254.") || host == "metadata.google.internal") return null
        val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
        val schemeOk = parsed.protocol == URLProtocol.HTTPS || (parsed.protocol == URLProtocol.HTTP && isLoopback)
        return if (schemeOk) raw else null
    }
}
