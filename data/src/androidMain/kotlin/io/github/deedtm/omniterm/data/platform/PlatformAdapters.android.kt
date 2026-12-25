package io.github.deedtm.omniterm.data.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

internal actual class PlatformLock {
    private val monitor = Any()
    actual fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}

internal actual fun secureRandomBytes(count: Int): ByteArray =
    ByteArray(count).also { SecureRandom().nextBytes(it) }

internal actual fun unzipMatchingEntries(
    zipBytes: ByteArray,
    maxTotalBytes: Long,
    filter: (String) -> Boolean,
): Map<String, ByteArray> {
    val entries = HashMap<String, ByteArray>()
    val buf = ByteArray(8192)
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
        var entry = zis.nextEntry
        var totalRead = 0L
        while (entry != null) {
            val rawName = entry.name.trimStart('/')
            val isSafeName = rawName.isNotEmpty() &&
                !rawName.contains('\u0000') &&
                !rawName.contains('\\') &&
                rawName.split('/').none { it == ".." }
            if (!entry.isDirectory && isSafeName && filter(rawName) && !entries.containsKey(rawName)) {
                val out = ByteArrayOutputStream()
                while (true) {
                    val n = zis.read(buf)
                    if (n <= 0) break
                    totalRead += n
                    if (totalRead > maxTotalBytes) {
                        error("ZIP archive exceeds ${maxTotalBytes / (1024L * 1024L)} MB safety limit")
                    }
                    out.write(buf, 0, n)
                }
                entries[rawName] = out.toByteArray()
            }
            zis.closeEntry()
            entry = zis.nextEntry
        }
    }
    return entries
}

class AndroidPlatformEnvironment(
    private val context: Context,
) : PlatformEnvironment {

    override val currentAppVersion: String
        get() = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() } ?: "0.0.0"
        }.getOrDefault("0.0.0")

    override val platformPackageExtension: String = ".apk"

    override val supportedAbis: List<String>
        get() = Build.SUPPORTED_ABIS.toList()

    override val systemLanguageCode: String
        get() = Locale.getDefault().language.ifBlank { "ru" }

    override val deviceModel: String
        get() = Build.MODEL ?: "Android"

    override val systemVersion: String
        get() = "Android ${Build.VERSION.RELEASE ?: ""}".trim()

    override fun tdLibDatabaseDir(): String =
        File(context.filesDir, "tdlib_db").apply { mkdirs() }.absolutePath

    override fun tdLibFilesDir(): String =
        File(context.cacheDir, "tdlib_files").apply { mkdirs() }.absolutePath

    override fun clearTdLibDirectories() {
        runCatching {
            File(context.filesDir, "tdlib_db").deleteRecursively()
            File(context.cacheDir, "tdlib_files").deleteRecursively()
        }
    }

    override fun persistReadPermission(uriString: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    override fun persistLocalSourceCopy(uriString: String, displayName: String): String {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return uriString
        persistReadPermission(trimmed)

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return uriString
        val storageDir = File(context.filesDir, ATTACHED_SOURCES_DIR).apply { mkdirs() }
        val storageRootCanonical = runCatching { storageDir.canonicalPath }.getOrNull() ?: return uriString

        // Already copied into our private storage
        if (uri.scheme?.lowercase() == "file") {
            val existing = uri.path?.let { File(it) }
            val existingCanonical = existing?.let { runCatching { it.canonicalPath }.getOrNull() }
            if (existing != null &&
                existing.isFile &&
                existingCanonical != null &&
                existingCanonical.startsWith("$storageRootCanonical${File.separator}")
            ) {
                return Uri.fromFile(existing).toString()
            }
        }

        return runCatching {
            val safeName = sanitizeAttachedFileName(displayName)
            val destFile = File(storageDir, "${UUID.randomUUID()}_$safeName")
            val tempFile = File(storageDir, ".tmp_${UUID.randomUUID()}")
            val inputStream: InputStream = when (uri.scheme?.lowercase()) {
                "file" -> resolveAllowedLocalFile(uri)?.inputStream()
                else -> context.contentResolver.openInputStream(uri)
            } ?: return@runCatching uriString

            try {
                var totalCopied = 0L
                inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            totalCopied += read
                            if (totalCopied > MAX_LOCAL_FILE_BYTES) {
                                error("Local file exceeds ${MAX_LOCAL_FILE_BYTES / (1024L * 1024L)} MB limit")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (totalCopied == 0L) {
                    tempFile.delete()
                    return@runCatching uriString
                }
                if (!tempFile.renameTo(destFile)) {
                    tempFile.copyTo(destFile, overwrite = true)
                    tempFile.delete()
                }
                Uri.fromFile(destFile).toString()
            } catch (t: Throwable) {
                tempFile.delete()
                destFile.delete()
                throw t
            }
        }.getOrDefault(uriString)
    }

    override fun deleteLocalSourceCopyIfOwned(uriString: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        if (uri.scheme?.lowercase() != "file") return
        val path = uri.path ?: return
        runCatching {
            val storageDir = File(context.filesDir, ATTACHED_SOURCES_DIR)
            val rootCanonical = storageDir.canonicalPath
            val candidate = File(path)
            val candidateCanonical = candidate.canonicalPath
            if (candidateCanonical.startsWith("$rootCanonical${File.separator}") && candidate.isFile) {
                candidate.delete()
            }
        }
    }

    override fun readBytesFromUri(uriString: String): ByteArray? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            val stream = when (uri.scheme?.lowercase()) {
                "file" -> resolveAllowedLocalFile(uri)?.inputStream()
                else -> context.contentResolver.openInputStream(uri)
            } ?: return@runCatching null
            stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_LOCAL_FILE_BYTES) return@runCatching null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    private fun resolveAllowedLocalFile(uri: Uri): File? {
        val path = uri.path ?: return null
        return runCatching {
            val candidate = File(path)
            if (!candidate.isFile) return@runCatching null
            val canonical = candidate.canonicalPath
            val allowedRoots = listOf(
                File(context.filesDir, ATTACHED_SOURCES_DIR).canonicalPath,
                File(context.cacheDir, SHARED_INBOX_DIR).canonicalPath,
            )
            if (allowedRoots.any { canonical.startsWith("$it${File.separator}") }) candidate else null
        }.getOrNull()
    }

    companion object {
        private const val ATTACHED_SOURCES_DIR = "attached_sources"
        private const val SHARED_INBOX_DIR = "shared_inbox"
        private const val MAX_LOCAL_FILE_BYTES = 32L * 1024L * 1024L

        internal fun sanitizeAttachedFileName(rawName: String): String {
            val leaf = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
            val cleaned = leaf.replace(Regex("[^A-Za-z0-9А-Яа-яЁё._-]"), "_")
                .trim('.')
                .take(80)
            return cleaned.ifBlank { "document.bin" }
        }
    }

    override fun readTextFromUri(uriString: String): String? {
        val bytes = readBytesFromUri(uriString) ?: return null
        return bytes.decodeToString()
    }

    override fun encodeImageAttachmentToBase64Jpeg(uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        fun openStream(): InputStream? = when (uri.scheme?.lowercase()) {
            "file" -> resolveAllowedLocalFile(uri)?.inputStream()
            else -> context.contentResolver.openInputStream(uri)
        }
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream()?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 1280) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = openStream()?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
            bmp.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
