@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.uuid.ExperimentalUuidApi::class)

package io.github.deedtm.omniterm.data.platform

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.text.MojibakeRepairer
import io.github.deedtm.omniterm.data.local.db.AppDatabase
import io.github.deedtm.omniterm.data.local.security.SecretCipher
import io.github.deedtm.omniterm.data.parser.document.PdfTextStructureExtractor
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import okio.Path.Companion.toPath
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSLocale
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.preferredLanguages
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFOutline
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIDevice
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.darwin.OSStatus
import platform.posix.memcpy
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream
import kotlin.uuid.Uuid

internal actual class PlatformLock {
    private val nsLock = NSLock()
    actual fun <T> withLock(block: () -> T): T {
        nsLock.lock()
        return try {
            block()
        } finally {
            nsLock.unlock()
        }
    }
}

internal actual fun secureRandomBytes(count: Int): ByteArray {
    if (count <= 0) return ByteArray(0)
    val bytes = ByteArray(count)
    val status = bytes.usePinned { pinned ->
        SecRandomCopyBytes(kSecRandomDefault, count.convert(), pinned.addressOf(0))
    }
    check(status == errSecSuccess) { "SecRandomCopyBytes failed with OSStatus=$status" }
    return bytes
}

/**
 * Pure-Kotlin ZIP reader backed by Apple's system libz (platform.zlib) for reading
 * OOXML archives (.xlsx, .docx) on iOS without JVM java.util.zip.
 */
internal actual fun unzipMatchingEntries(
    zipBytes: ByteArray,
    maxTotalBytes: Long,
    filter: (String) -> Boolean,
): Map<String, ByteArray> {
    val zipSize = zipBytes.size.toLong()
    if (zipSize < 22L) return emptyMap()
    val entries = HashMap<String, ByteArray>()

    val minEocd = (zipBytes.size - 65557).coerceAtLeast(0)
    var eocdOffset = -1
    for (i in (zipBytes.size - 22) downTo minEocd) {
        if (zipBytes[i] == 0x50.toByte() &&
            zipBytes[i + 1] == 0x4B.toByte() &&
            zipBytes[i + 2] == 0x05.toByte() &&
            zipBytes[i + 3] == 0x06.toByte() &&
            i + 22 + readUInt16LE(zipBytes, i + 20) == zipBytes.size
        ) {
            eocdOffset = i
            break
        }
    }
    if (eocdOffset < 0) return emptyMap()

    val totalEntries = readUInt16LE(zipBytes, eocdOffset + 10)
    var cdPos: Long = readUInt32LE(zipBytes, eocdOffset + 16)
    if (cdPos < 0L || cdPos >= zipSize) return emptyMap()
    var totalRead = 0L

    for (entryIdx in 0 until totalEntries) {
        if (cdPos < 0L || cdPos + 46L > zipSize) break
        val cdIdx = cdPos.toInt()
        if (readUInt32LE(zipBytes, cdIdx) != 0x02014B50L) break

        val method = readUInt16LE(zipBytes, cdIdx + 10)
        val compressedSize: Long = readUInt32LE(zipBytes, cdIdx + 20)
        val uncompressedSize: Long = readUInt32LE(zipBytes, cdIdx + 24)
        val nameLen: Long = readUInt16LE(zipBytes, cdIdx + 28).toLong()
        val extraLen: Long = readUInt16LE(zipBytes, cdIdx + 30).toLong()
        val commentLen: Long = readUInt16LE(zipBytes, cdIdx + 32).toLong()
        val localHeaderOffset: Long = readUInt32LE(zipBytes, cdIdx + 42)

        val nameStart: Long = cdPos + 46L
        val nameEnd: Long = nameStart + nameLen
        if (nameEnd > zipSize) break
        val rawName = zipBytes.decodeToString(nameStart.toInt(), nameEnd.toInt()).trimStart('/')
        cdPos = nameEnd + extraLen + commentLen

        val isSafeName = rawName.isNotEmpty() &&
            !rawName.endsWith("/") &&
            !rawName.contains('\u0000') &&
            !rawName.contains('\\') &&
            rawName.split('/').none { it == ".." }
        if (!isSafeName || !filter(rawName) || entries.containsKey(rawName)) continue

        // Reject ZIP64 sentinels or out-of-range sizes
        if (compressedSize == 0xFFFFFFFFL || uncompressedSize == 0xFFFFFFFFL || localHeaderOffset == 0xFFFFFFFFL) continue
        if (localHeaderOffset < 0L || localHeaderOffset + 30L > zipSize) continue
        val lfhIdx = localHeaderOffset.toInt()
        if (readUInt32LE(zipBytes, lfhIdx) != 0x04034B50L) continue

        val localNameLen: Long = readUInt16LE(zipBytes, lfhIdx + 26).toLong()
        val localExtraLen: Long = readUInt16LE(zipBytes, lfhIdx + 28).toLong()
        val dataStart: Long = localHeaderOffset + 30L + localNameLen + localExtraLen
        val dataEnd: Long = dataStart + compressedSize
        if (dataStart < 0L || compressedSize < 0L || dataEnd < dataStart || dataEnd > zipSize) continue

        val remainingBudget = maxTotalBytes - totalRead
        if (remainingBudget <= 0L) {
            error("ZIP archive exceeds ${maxTotalBytes / (1024L * 1024L)} MB safety limit")
        }

        val inflated = when (method) {
            0 -> {
                if (compressedSize > remainingBudget) {
                    error("ZIP archive exceeds ${maxTotalBytes / (1024L * 1024L)} MB safety limit")
                }
                zipBytes.copyOfRange(dataStart.toInt(), dataEnd.toInt())
            }
            8 -> inflateRawDeflate(
                src = zipBytes,
                offset = dataStart.toInt(),
                length = compressedSize.toInt(),
                expectedSize = uncompressedSize.coerceIn(256L, 65536L).toInt(),
                maxRemainingBytes = remainingBudget,
            )
            else -> continue
        } ?: continue

        totalRead += inflated.size.toLong()
        if (totalRead > maxTotalBytes) {
            error("ZIP archive exceeds ${maxTotalBytes / (1024L * 1024L)} MB safety limit")
        }
        entries[rawName] = inflated
    }
    return entries
}

private fun readUInt16LE(buf: ByteArray, off: Int): Int =
    (buf[off].toInt() and 0xFF) or ((buf[off + 1].toInt() and 0xFF) shl 8)

private fun readUInt32LE(buf: ByteArray, off: Int): Long =
    (buf[off].toLong() and 0xFFL) or
        ((buf[off + 1].toLong() and 0xFFL) shl 8) or
        ((buf[off + 2].toLong() and 0xFFL) shl 16) or
        ((buf[off + 3].toLong() and 0xFFL) shl 24)

private fun inflateRawDeflate(
    src: ByteArray,
    offset: Int,
    length: Int,
    expectedSize: Int,
    maxRemainingBytes: Long,
): ByteArray? {
    if (length == 0) return ByteArray(0)
    if (offset < 0 || length < 0 || offset.toLong() + length.toLong() > src.size.toLong()) return null
    return memScoped {
        val stream = alloc<z_stream>()
        if (inflateInit2_(stream.ptr, -15, ZLIB_VERSION, sizeOf<z_stream>().toInt()) != Z_OK) {
            return@memScoped null
        }
        try {
            val outChunks = ArrayList<ByteArray>()
            var totalOut = 0L
            val chunkSize = expectedSize.coerceIn(4096, 65536)
            src.usePinned { srcPinned ->
                stream.next_in = srcPinned.addressOf(offset).reinterpret()
                stream.avail_in = length.convert()

                while (true) {
                    val outBuf = ByteArray(chunkSize)
                    val ret = outBuf.usePinned { outPinned ->
                        stream.next_out = outPinned.addressOf(0).reinterpret()
                        stream.avail_out = chunkSize.convert()
                        inflate(stream.ptr, Z_NO_FLUSH)
                    }
                    val produced = chunkSize - stream.avail_out.toInt()
                    if (produced > 0) {
                        totalOut += produced.toLong()
                        if (totalOut > maxRemainingBytes || totalOut > Int.MAX_VALUE.toLong()) {
                            error("ZIP entry exceeds safety limit")
                        }
                        outChunks.add(if (produced == chunkSize) outBuf else outBuf.copyOf(produced))
                    }
                    if (ret == Z_STREAM_END) break
                    if (ret != Z_OK) return@memScoped null
                    if (produced == 0 && stream.avail_in == 0u) return@memScoped null
                }
            }
            val result = ByteArray(totalOut.toInt())
            var cursor = 0
            for (chunk in outChunks) {
                chunk.copyInto(result, cursor)
                cursor += chunk.size
            }
            result
        } finally {
            inflateEnd(stream.ptr)
        }
    }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size <= 0) return ByteArray(0)
    val bytes = ByteArray(size)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), this.bytes, this.length)
    }
    return bytes
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.convert())
    }
}

/**
 * Hardware-protected iOS Keychain implementation of [SecretCipher].
 * Stores each secret in Apple Keychain under a unique account key and returns the opaque reference
 * (`kc:<uuid>`) for DataStore so plain API keys never touch disk outside Keychain.
 */
class IosKeychainCipher(
    private val serviceName: String = "io.github.deedtm.omniterm.secrets",
) : SecretCipher {

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val account = "secret_${Uuid.random()}"
        val rawBytes = plainText.encodeToByteArray()
        val data = rawBytes.toNSData()
        rawBytes.fill(0)

        deleteItem(account)
        val query = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            5,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: error("Failed to allocate Keychain CFDictionary")
        val cfService = CFBridgingRetain(serviceName)
        val cfAccount = CFBridgingRetain(account)
        val cfData = CFBridgingRetain(data)
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, cfService)
            CFDictionaryAddValue(query, kSecAttrAccount, cfAccount)
            CFDictionaryAddValue(query, kSecValueData, cfData)
            CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            val status: OSStatus = SecItemAdd(query, null)
            check(status == errSecSuccess) { "Keychain SecItemAdd failed with OSStatus=$status" }
        } finally {
            if (cfService != null) CFRelease(cfService)
            if (cfAccount != null) CFRelease(cfAccount)
            if (cfData != null) CFRelease(cfData)
            CFRelease(query)
        }
        return "$PREFIX$account"
    }

    override fun decrypt(cipherText: String): String {
        if (cipherText.isBlank() || !cipherText.startsWith(PREFIX)) return ""
        val account = cipherText.removePrefix(PREFIX)
        if (account.isBlank()) return ""
        return memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault,
                5,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            ) ?: error("Failed to allocate Keychain CFDictionary")
            val cfService = CFBridgingRetain(serviceName)
            val cfAccount = CFBridgingRetain(account)
            val resultRef = alloc<CFTypeRefVar>()
            try {
                CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionaryAddValue(query, kSecAttrService, cfService)
                CFDictionaryAddValue(query, kSecAttrAccount, cfAccount)
                CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
                val status = SecItemCopyMatching(query, resultRef.ptr)
                if (status == errSecItemNotFound) return@memScoped ""
                check(status == errSecSuccess) { "Keychain SecItemCopyMatching failed with OSStatus=$status" }
                val nsData = CFBridgingRelease(resultRef.value) as? NSData
                    ?: return@memScoped ""
                val bytes = nsData.toByteArray()
                val decoded = bytes.decodeToString()
                bytes.fill(0)
                decoded
            } finally {
                if (cfService != null) CFRelease(cfService)
                if (cfAccount != null) CFRelease(cfAccount)
                CFRelease(query)
            }
        }
    }

    override fun delete(cipherText: String) {
        if (cipherText.isBlank() || !cipherText.startsWith(PREFIX)) return
        val account = cipherText.removePrefix(PREFIX)
        if (account.isNotBlank()) {
            deleteItem(account)
        }
    }

    private fun deleteItem(account: String) {
        val query = CFDictionaryCreateMutable(
            kCFAllocatorDefault,
            3,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: return
        val cfService = CFBridgingRetain(serviceName)
        val cfAccount = CFBridgingRetain(account)
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, cfService)
            CFDictionaryAddValue(query, kSecAttrAccount, cfAccount)
            SecItemDelete(query)
        } finally {
            if (cfService != null) CFRelease(cfService)
            if (cfAccount != null) CFRelease(cfAccount)
            CFRelease(query)
        }
    }

    companion object {
        private const val PREFIX = "kc:"
    }
}

private fun excludePathFromBackup(path: String) {
    runCatching {
        val url = NSURL.fileURLWithPath(path)
        url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    }
}

class IosPlatformEnvironment : PlatformEnvironment {

    private val fileManager = NSFileManager.defaultManager

    private fun documentsPath(): String {
        val url = fileManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        return url?.path ?: error("Unable to resolve iOS NSDocumentDirectory")
    }

    private fun cachesPath(): String {
        val url = fileManager.URLForDirectory(
            directory = NSCachesDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        return url?.path ?: error("Unable to resolve iOS NSCachesDirectory")
    }

    override val currentAppVersion: String
        get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
            ?.takeIf { it.isNotBlank() }
            ?: "0.7.0"

    override val platformPackageExtension: String = ".ipa"

    override val supportedAbis: List<String> = listOf("arm64", "ios")

    override val systemLanguageCode: String
        get() {
            val preferred = (NSLocale.preferredLanguages.firstOrNull() as? String)?.substringBefore('-')
            return preferred?.takeIf { it.isNotBlank() } ?: "ru"
        }

    override val deviceModel: String
        get() = UIDevice.currentDevice.model.ifBlank { "iPhone" }

    override val systemVersion: String
        get() = "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}".trim()

    override fun tdLibDatabaseDir(): String {
        val path = "${documentsPath()}/tdlib_db"
        fileManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
        excludePathFromBackup(path)
        return path
    }

    override fun tdLibFilesDir(): String {
        val path = "${cachesPath()}/tdlib_files"
        fileManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
        excludePathFromBackup(path)
        return path
    }

    override fun clearTdLibDirectories() {
        runCatching {
            fileManager.removeItemAtPath("${documentsPath()}/tdlib_db", error = null)
            fileManager.removeItemAtPath("${cachesPath()}/tdlib_files", error = null)
        }
    }

    override fun persistReadPermission(uriString: String) {
        // SwiftUI copies imported documents into app sandbox Documents/Imports/ before passing file:// URL
    }

    override fun deleteLocalSourceCopyIfOwned(uriString: String) {
        val url = resolveAllowedSandboxFileUrl(uriString) ?: return
        val path = url.path ?: return
        val importsPrefix = canonicalDirPrefix("${documentsPath()}/Imports")
        if (path.startsWith(importsPrefix)) {
            runCatching { fileManager.removeItemAtPath(path, error = null) }
        }
    }

    override fun readBytesFromUri(uriString: String): ByteArray? {
        val url = resolveAllowedSandboxFileUrl(uriString) ?: return null
        val path = url.path ?: return null
        val attrs = fileManager.attributesOfItemAtPath(path, error = null) ?: return null
        val fileType = attrs[NSFileType] as? String ?: return null
        if (fileType != NSFileTypeRegular) return null
        val fileSize = (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: return null
        if (fileSize <= 0L || fileSize > MAX_LOCAL_FILE_BYTES) return null

        val accessed = url.startAccessingSecurityScopedResource()
        return try {
            NSData.dataWithContentsOfURL(url)?.toByteArray()
        } finally {
            if (accessed) url.stopAccessingSecurityScopedResource()
        }
    }

    override fun readTextFromUri(uriString: String): String? =
        readBytesFromUri(uriString)?.decodeToString()

    override fun encodeImageAttachmentToBase64Jpeg(uriString: String): String? {
        val bytes = readBytesFromUri(uriString) ?: return null
        val nsData = bytes.toNSData()
        val image = UIImage.imageWithData(nsData) ?: return null
        val resized = resizeIfNeeded(image, maxDimension = 1280.0)
        val jpegData = UIImageJPEGRepresentation(resized, 0.78) ?: return null
        return jpegData.base64EncodedStringWithOptions(0u)
    }

    private fun resolveAllowedSandboxFileUrl(uriString: String): NSURL? {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return null
        val rawUrl = when {
            trimmed.startsWith("file://", ignoreCase = true) ->
                NSURL.URLWithString(trimmed) ?: NSURL.fileURLWithPath(trimmed.drop("file://".length))
            trimmed.startsWith("/") -> NSURL.fileURLWithPath(trimmed)
            else -> return null
        }
        val resolvedUrl = rawUrl.URLByResolvingSymlinksInPath ?: return null
        val path = resolvedUrl.path ?: return null
        val allowedRoots = listOf(
            canonicalDirPrefix("${documentsPath()}/Imports"),
            canonicalDirPrefix(NSTemporaryDirectory()),
        )
        val tdlibPrefix = canonicalDirPrefix("${cachesPath()}/tdlib_files")
        if (path.startsWith(tdlibPrefix)) return null
        return if (allowedRoots.any { path.startsWith(it) }) resolvedUrl else null
    }

    private fun canonicalDirPrefix(dirPath: String): String {
        val url = NSURL.fileURLWithPath(dirPath)
        val canonical = url.URLByResolvingSymlinksInPath?.path ?: dirPath
        return canonical.trimEnd('/') + "/"
    }

    private fun resizeIfNeeded(image: UIImage, maxDimension: Double): UIImage {
        val width = image.size.useContents { width }
        val height = image.size.useContents { height }
        val maxSide = maxOf(width, height)
        if (maxSide <= maxDimension || maxSide <= 0.0) return image
        val scale = maxDimension / maxSide
        val newW = width * scale
        val newH = height * scale
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(newW, newH), false, 1.0)
        return try {
            image.drawInRect(CGRectMake(0.0, 0.0, newW, newH))
            UIGraphicsGetImageFromCurrentImageContext() ?: image
        } finally {
            UIGraphicsEndImageContext()
        }
    }

    companion object {
        private const val MAX_LOCAL_FILE_BYTES = 32L * 1024L * 1024L
    }
}

/**
 * Native Apple PDFKit implementation of [PdfDocumentReader] for iOS.
 */
class IosPdfDocumentReader(
    private val env: PlatformEnvironment,
) : PdfDocumentReader {

    override fun parse(
        sourceId: String,
        sourceTitle: String,
        uriString: String,
    ): ParsedPdf {
        val rawBytes = env.readBytesFromUri(uriString) ?: error("Не удалось открыть PDF-файл")
        val contentHash = ContentHasher.sha256Bytes(rawBytes)
        val pdfDoc = runCatching { PDFDocument(data = rawBytes.toNSData()) }.getOrNull()
            ?: error("Не удалось прочитать PDF-документ")
        val pages = pdfDoc.pageCount.toInt()
        val outline = extractOutlineTitles(pdfDoc)

        val sb = StringBuilder()
        val limit = pages.coerceAtMost(12)
        for (idx in 0 until limit) {
            val pageText = pdfDoc.pageAtIndex(idx.convert())?.string.orEmpty()
            if (pageText.isNotBlank()) {
                sb.appendLine(pageText)
            }
        }
        val firstPagesText = MojibakeRepairer.repairIfNeeded(sb.toString())
        val fullText = if (pages <= 12) firstPagesText else null
        val extracted = PdfTextStructureExtractor.extract(
            sourceId = sourceId,
            sourceTitle = sourceTitle,
            pageCount = pages,
            outlineItems = outline,
            repairedFirstPagesText = firstPagesText,
            repairedFullTextForShortDoc = fullText,
        )
        return ParsedPdf(contentHash = contentHash, extracted = extracted)
    }

    private fun extractOutlineTitles(doc: PDFDocument): List<String> {
        val root = doc.outlineRoot ?: return emptyList()
        val titles = mutableListOf<String>()

        fun walk(node: PDFOutline, depth: Int) {
            val count = node.numberOfChildren.toInt()
            for (i in 0 until count) {
                if (titles.size >= 100) return
                val child = node.childAtIndex(i.convert()) ?: continue
                val label = child.label?.trim()
                if (!label.isNullOrBlank()) {
                    val prefix = "  ".repeat(depth.coerceAtMost(2))
                    titles.add("$prefix$label")
                }
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return titles
    }
}

object IosDataFactories {

    private fun privateStorageDir(): String {
        val fm = NSFileManager.defaultManager
        val docs = fm.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )?.path ?: error("Unable to resolve iOS NSDocumentDirectory")
        val dir = "$docs/OmniTermData"
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        excludePathFromBackup(dir)
        return dir
    }

    private val sharedDataStore: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.createWithPath(
            produceFile = { "${privateStorageDir()}/omniterm_prefs.preferences_pb".toPath() },
        )
    }

    fun createDataStore(): DataStore<Preferences> = sharedDataStore

    fun createDatabase(dispatchers: DispatcherProvider): AppDatabase {
        val dbPath = "${privateStorageDir()}/omniterm.db"
        return Room.databaseBuilder<AppDatabase>(name = dbPath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(dispatchers.io)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
            )
            .build()
    }

    fun createHttpClient(): HttpClient = HttpClient(Darwin) {
        install(HttpTimeout) {
            connectTimeoutMillis = 20_000
            requestTimeoutMillis = 120_000
            socketTimeoutMillis = 120_000
        }
        engine {
            configureRequest {
                setAllowsCellularAccess(true)
            }
        }
    }
}
