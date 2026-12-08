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
import java.security.SecureRandom
import java.util.Locale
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

    override fun readBytesFromUri(uriString: String): ByteArray? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            when (uri.scheme) {
                "file" -> uri.path?.let { File(it).takeIf { f -> f.exists() }?.readBytes() }
                else -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
        }.getOrNull()
    }

    override fun readTextFromUri(uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            when (uri.scheme) {
                "file" -> uri.path?.let { File(it).takeIf { f -> f.exists() }?.readText() }
                else -> context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }
        }.getOrNull()
    }

    override fun encodeImageAttachmentToBase64Jpeg(uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 1280) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
            bmp.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
    }
}
