package io.github.deedtm.omniterm.core.text

/**
 * Lightweight semantic version comparison utility for in-app update checks
 * (handles optional leading "v" and pre-release suffixes like "-beta1").
 */
object SemVerComparator {

    fun normalize(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V")
    }

    fun isNewer(candidate: String, current: String): Boolean {
        return compare(candidate, current) > 0
    }

    fun compare(a: String, b: String): Int {
        val (aNums, aPre) = parse(a)
        val (bNums, bPre) = parse(b)
        val maxLen = maxOf(aNums.size, bNums.size)
        for (i in 0 until maxLen) {
            val av = aNums.getOrElse(i) { 0 }
            val bv = bNums.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return when {
            aPre.isEmpty() && bPre.isEmpty() -> 0
            aPre.isEmpty() -> 1
            bPre.isEmpty() -> -1
            else -> aPre.compareTo(bPre, ignoreCase = true)
        }
    }

    private fun parse(raw: String): Pair<List<Int>, String> {
        val clean = normalize(raw).substringBefore('+')
        val core = clean.substringBefore('-')
        val pre = if (clean.contains('-')) clean.substringAfter('-') else ""
        val nums = core.split('.').mapNotNull { it.trim().toIntOrNull() }
        return nums to pre
    }
}
