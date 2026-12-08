package io.github.deedtm.omniterm.core.text

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Analyzes spreadsheet cell background RGB colors (e.g. red-yellow-green gradient cells
 * in color-coded sheets) and produces an explicit numerical score in [-1, +1]
 * plus a deuteranomaly-safe textual description in Russian.
 */
object CellColorAnalyzer {

    enum class ColorHealthBand(val shortLabelRu: String) {
        CRITICAL_RED("Критично / провал"),
        WARNING_ORANGE("Просадка / риск"),
        MIXED_YELLOW("Погранично / средне"),
        GOOD_GREEN("Хорошо"),
        EXCELLENT_GREEN("Отлично"),
        INFO_BLUE("Инфо-ячейка"),
    }

    data class CellColorAssessment(
        val hexRgb: String,
        val healthScore: Float,
        val band: ColorHealthBand,
        val textDescriptionRu: String,
    )

    fun normalizeHex(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().removePrefix("#").uppercase()
        val rgb = when (hex.length) {
            6 -> hex
            8 -> hex.substring(2) // Drop OOXML AA alpha prefix
            else -> return null
        }
        if (!rgb.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return "#$rgb"
    }

    fun analyze(rawHex: String?): CellColorAssessment? {
        val norm = normalizeHex(rawHex) ?: return null
        val r = norm.substring(1, 3).toInt(16) / 255f
        val g = norm.substring(3, 5).toInt(16) / 255f
        val b = norm.substring(5, 7).toInt(16) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val lightness = (maxC + minC) / 2f
        val saturation = if (delta == 0f) 0f else delta / (1f - abs(2f * lightness - 1f))

        // Ignore white, near-white, near-black, and neutral gray table borders/headers
        if (lightness > 0.94f || lightness < 0.08f || saturation < 0.14f) {
            return null
        }

        val hue = computeHueDegrees(r, g, b, maxC, delta)

        // Blue / cyan / purple informational fills
        if (hue in 175f..285f) {
            return CellColorAssessment(
                hexRgb = norm,
                healthScore = 0f,
                band = ColorHealthBand.INFO_BLUE,
                textDescriptionRu = "Инфо (синяя/голубая ячейка)",
            )
        }

        // Map red (0 / 360) -> -1.0, orange (28) -> -0.5, yellow (58) -> 0.0,
        // yellow-green (85) -> +0.45, green (120..155) -> +1.0
        val signedHue = when {
            hue >= 330f -> -1.0f // crimson / pink-red
            hue <= 20f -> -1.0f + (hue / 20f) * 0.25f // -1.0 .. -0.75
            hue <= 56f -> -0.75f + ((hue - 20f) / 36f) * 0.75f // -0.75 .. 0.0
            hue <= 115f -> ((hue - 56f) / 59f) * 1.0f // 0.0 .. +1.0
            else -> 1.0f // teal-green 115..175
        }

        val intensity = (0.55f + 0.45f * saturation).coerceIn(0.45f, 1.0f)
        val healthScore = (signedHue * intensity).coerceIn(-1f, 1f)
        val pct = (healthScore * 100f).roundToInt()
        val signedPct = if (pct > 0) "+$pct%" else "$pct%"

        val (band, desc) = when {
            healthScore >= 0.60f -> ColorHealthBand.EXCELLENT_GREEN to "Отлично (насыщенно-зелёная, $signedPct)"
            healthScore >= 0.22f -> ColorHealthBand.GOOD_GREEN to "Хорошо (светло-зелёная, $signedPct)"
            healthScore > -0.22f -> ColorHealthBand.MIXED_YELLOW to "Погранично / средне (жёлтая, $signedPct)"
            healthScore > -0.60f -> ColorHealthBand.WARNING_ORANGE to "Просадка / риск (оранжево-красная, $signedPct)"
            else -> ColorHealthBand.CRITICAL_RED to "Критично / провал (красная, $signedPct)"
        }

        return CellColorAssessment(
            hexRgb = norm,
            healthScore = healthScore,
            band = band,
            textDescriptionRu = desc,
        )
    }

    fun interpolateHex(colorsHex: List<String>, fraction: Float): String? {
        if (colorsHex.size < 2) return colorsHex.firstOrNull()
        val f = fraction.coerceIn(0f, 1f)
        val scaled = f * (colorsHex.size - 1)
        val low = scaled.toInt().coerceIn(0, colorsHex.size - 2)
        val localF = scaled - low
        val c1 = normalizeHex(colorsHex[low]) ?: return null
        val c2 = normalizeHex(colorsHex[low + 1]) ?: return null

        val r1 = c1.substring(1, 3).toInt(16)
        val g1 = c1.substring(3, 5).toInt(16)
        val b1 = c1.substring(5, 7).toInt(16)
        val r2 = c2.substring(1, 3).toInt(16)
        val g2 = c2.substring(3, 5).toInt(16)
        val b2 = c2.substring(5, 7).toInt(16)

        val r = (r1 + (r2 - r1) * localF).roundToInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * localF).roundToInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * localF).roundToInt().coerceIn(0, 255)
        return NumberFormatter.formatHexRgb(r, g, b)
    }

    private fun computeHueDegrees(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        if (delta == 0f) return 0f
        var h = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        } * 60f
        if (h < 0f) h += 360f
        return h
    }
}
