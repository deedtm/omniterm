package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.AiCoreDownloadProgress
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import kotlinx.coroutines.flow.Flow

data class LlmRawResponse(
    val content: String,
    val promptTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val completionTokens: Int = 0,
    val modelUsed: String = "",
)

data class LlmAudioInput(
    val base64Data: String,
    val format: String,
    val fileName: String = "voice.wav",
)

interface LlmProvider {
    suspend fun checkAvailability(): LlmAvailability
    suspend fun listModels(): AppResult<List<String>>
    suspend fun fetchBalance(): ProviderBalanceState = ProviderBalanceState.Unsupported("Локальная модель")
    suspend fun completeJson(
        systemPrompt: String,
        userPrompt: String,
        modelId: String,
        maxOutputTokens: Int = 1800,
        imagesBase64Jpeg: List<String> = emptyList(),
        audioInputs: List<LlmAudioInput> = emptyList(),
    ): AppResult<LlmRawResponse>
}

interface LocalLlmProvider : LlmProvider {
    fun downloadModel(): Flow<AiCoreDownloadProgress>
    suspend fun runPingTest(): AppResult<String>
}
