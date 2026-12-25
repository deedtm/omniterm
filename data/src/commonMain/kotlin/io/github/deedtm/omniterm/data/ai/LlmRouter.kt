package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.first

class LlmRouter(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
    private val preferencesStore: PreferencesStore,
    private val logger: DiagnosticLogger,
    val aiCoreProvider: LocalLlmProvider,
) {
    fun providerFor(type: ProviderType, configSnapshot: LlmProviderConfig? = null): LlmProvider {
        val raw = when (type) {
            ProviderType.AICORE_LOCAL -> aiCoreProvider
            ProviderType.DEEPSEEK -> OpenAiCompatibleLlmProvider(
                httpClient = httpClient,
                dispatchers = dispatchers,
                logger = logger,
                providerDisplayName = type.displayName,
                baseUrlProvider = { type.defaultBaseUrl },
                apiKeyProvider = { preferencesStore.getApiKey(type) },
                fallbackModels = type.defaultModels,
            )
            ProviderType.CUSTOM_OPENAI -> OpenAiCompatibleLlmProvider(
                httpClient = httpClient,
                dispatchers = dispatchers,
                logger = logger,
                providerDisplayName = type.displayName,
                baseUrlProvider = {
                    configSnapshot?.customBaseUrl?.takeIf { it.isNotBlank() } ?: type.defaultBaseUrl
                },
                apiKeyProvider = { preferencesStore.getApiKey(type) },
                fallbackModels = emptyList(),
            )
        }
        return if (!type.isLocal) {
            AnonymizingCloudLlmProvider(raw, preferencesStore)
        } else {
            raw
        }
    }

    suspend fun selectNormalizationProvider(overrideProvider: ProviderType? = null): Pair<ProviderType, LlmProvider> {
        val config = preferencesStore.observeLlmConfig().first()
        val chosen = overrideProvider ?: config.activeProvider
        return chosen to providerFor(chosen, config)
    }
}

/**
 * Defense-in-depth wrapper guaranteeing user full name & group code are anonymized
 * before any prompt leaves the device to a cloud LLM endpoint.
 */
private class AnonymizingCloudLlmProvider(
    private val delegate: LlmProvider,
    private val preferencesStore: PreferencesStore,
) : LlmProvider {
    override suspend fun checkAvailability(): LlmAvailability = delegate.checkAvailability()
    override suspend fun listModels(): AppResult<List<String>> = delegate.listModels()
    override suspend fun fetchBalance(): ProviderBalanceState = delegate.fetchBalance()

    override suspend fun completeJson(
        systemPrompt: String,
        userPrompt: String,
        modelId: String,
        maxOutputTokens: Int,
        imagesBase64Jpeg: List<String>,
        audioInputs: List<LlmAudioInput>,
    ): AppResult<LlmRawResponse> {
        val profile = preferencesStore.observeProfile().first()
        val safeSys = if (profile.anonymizeCloudPrompts) {
            PromptAnonymizer.anonymizeText(systemPrompt, profile.fullName, profile.groupCode)
        } else {
            systemPrompt
        }
        val safeUser = if (profile.anonymizeCloudPrompts) {
            PromptAnonymizer.anonymizeText(userPrompt, profile.fullName, profile.groupCode)
        } else {
            userPrompt
        }
        return delegate.completeJson(
            systemPrompt = safeSys,
            userPrompt = safeUser,
            modelId = modelId,
            maxOutputTokens = maxOutputTokens,
            imagesBase64Jpeg = imagesBase64Jpeg,
            audioInputs = audioInputs,
        )
    }
}
