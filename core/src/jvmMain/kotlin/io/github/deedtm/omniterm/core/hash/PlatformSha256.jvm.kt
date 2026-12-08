package io.github.deedtm.omniterm.core.hash

import java.security.MessageDigest

internal actual fun sha256DigestPlatform(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)
