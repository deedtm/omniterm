package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.first

class LlmRouter(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
    private val preferencesStore: PreferencesStore,
    private val logger: DiagnosticLogger,
    val aiCoreProvider: AiCoreLlmProvider,
) {
    fun providerFor(type: ProviderType, configSnapshot: LlmProviderConfig? = null): LlmProvider {
        return when (type) {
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
    }

    suspend fun selectNormalizationProvider(overrideProvider: ProviderType? = null): Pair<ProviderType, LlmProvider> {
        val config = preferencesStore.observeLlmConfig().first()
        val chosen = overrideProvider ?: config.activeProvider
        return chosen to providerFor(chosen, config)
    }
}
