package io.github.deedtm.omniterm.core.text

import kotlin.math.ceil

/**
 * Estimates LLM token counts and USD costs for pre-flight user confirmation.
 */
object TokenEstimator {

    data class ModelPricing(
        val inputMissPerMillionUsd: Double,
        val inputCacheHitPerMillionUsd: Double,
        val outputPerMillionUsd: Double,
    )

    private val pricingByModelPrefix: List<Pair<String, ModelPricing>> = listOf(
        "aicore" to ModelPricing(0.0, 0.0, 0.0),
        "gemini-nano" to ModelPricing(0.0, 0.0, 0.0),
        "deepseek-flash" to ModelPricing(0.30, 0.006, 1.20),
        "deepseek-chat" to ModelPricing(0.30, 0.03, 1.20),
        "deepseek-v4" to ModelPricing(1.32, 0.044, 3.96),
        "deepseek-reasoner" to ModelPricing(1.32, 0.044, 3.96),
        "kimi" to ModelPricing(0.60, 0.15, 2.50),
        "moonshot" to ModelPricing(0.60, 0.15, 2.50),
    )

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var cyrillic = 0
        var other = 0
        for (ch in text) {
            if (ch in '\u0400'..'\u04FF') cyrillic++ else other++
        }
        // Cyrillic BPE averages ~2.0-2.3 chars/token; ASCII/JSON averages ~3.7 chars/token
        val est = (cyrillic / 2.1) + (other / 3.7)
        return ceil(est).toInt().coerceAtLeast(1)
    }

    fun pricingFor(modelId: String): ModelPricing {
        val normalized = modelId.trim().lowercase()
        return pricingByModelPrefix.firstOrNull { (prefix, _) ->
            normalized.startsWith(prefix) || normalized.contains(prefix)
        }?.second ?: ModelPricing(0.50, 0.10, 1.50)
    }

    fun estimateCostUsd(
        modelId: String,
        promptTokens: Int,
        cachedPromptTokens: Int = 0,
        completionTokens: Int,
    ): Double {
        val pricing = pricingFor(modelId)
        val uncachedInput = (promptTokens - cachedPromptTokens).coerceAtLeast(0)
        return (uncachedInput / 1_000_000.0) * pricing.inputMissPerMillionUsd +
            (cachedPromptTokens / 1_000_000.0) * pricing.inputCacheHitPerMillionUsd +
            (completionTokens / 1_000_000.0) * pricing.outputPerMillionUsd
    }
}
