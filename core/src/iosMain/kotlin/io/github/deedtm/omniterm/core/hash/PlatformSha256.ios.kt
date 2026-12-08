@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.deedtm.omniterm.core.hash

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH

internal actual fun sha256DigestPlatform(bytes: ByteArray): ByteArray {
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    if (bytes.isEmpty()) {
        digest.usePinned { outPinned ->
            CC_SHA256(null, 0u, outPinned.addressOf(0).reinterpret())
        }
    } else {
        bytes.usePinned { inPinned ->
            digest.usePinned { outPinned ->
                CC_SHA256(inPinned.addressOf(0), bytes.size.toUInt(), outPinned.addressOf(0).reinterpret())
            }
        }
    }
    return digest
}
