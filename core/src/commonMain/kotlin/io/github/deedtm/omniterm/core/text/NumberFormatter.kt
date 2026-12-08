package io.github.deedtm.omniterm.core.text

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Locale-independent pure-Kotlin number & hex formatters for KMP commonMain.
 */
object NumberFormatter {

    fun formatDecimal(value: Double, decimals: Int = 1): String {
        if (value.isNaN() || value.isInfinite()) return value.toString()
        if (decimals <= 0) return value.roundToLong().toString()
        val factor = 10.0.pow(decimals)
        val scaled = (value * factor).roundToLong()
        val negative = scaled < 0L
        val absScaled = abs(scaled)
        val divisor = factor.toLong()
        val whole = absScaled / divisor
        val frac = (absScaled % divisor).toString().padStart(decimals, '0')
        val prefix = if (negative && (whole != 0L || absScaled != 0L)) "-" else ""
        return "$prefix$whole.$frac"
    }

    fun formatCompactDecimal(value: Double, maxDecimals: Int = 2): String {
        val longVal = value.toLong()
        if (value == longVal.toDouble() && maxDecimals <= 2) return longVal.toString()
        return formatDecimal(value, maxDecimals).trimEnd('0').trimEnd('.')
    }

    fun formatHexRgb(r: Int, g: Int, b: Int): String {
        fun byteHex(v: Int): String = v.coerceIn(0, 255).toString(16).uppercase().padStart(2, '0')
        return "#${byteHex(r)}${byteHex(g)}${byteHex(b)}"
    }
}
