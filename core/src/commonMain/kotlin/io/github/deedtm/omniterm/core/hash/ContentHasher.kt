package io.github.deedtm.omniterm.core.hash

internal expect fun sha256DigestPlatform(bytes: ByteArray): ByteArray

/**
 * SHA-256 hashing helpers used for source change detection and LLM prompt caching.
 */
object ContentHasher {
    fun sha256(input: String): String = sha256Bytes(input.encodeToByteArray())

    fun sha256Bytes(bytes: ByteArray): String {
        val digest = sha256DigestPlatform(bytes)
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val hex = (byte.toInt() and 0xFF).toString(16)
                if (hex.length == 1) append('0')
                append(hex)
            }
        }
    }
}
