package io.github.deedtm.omniterm

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import io.github.deedtm.omniterm.data.worker.StudyNotificationHelper
import io.github.deedtm.omniterm.debug.DemoDataSeeder
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.presentation.OmniTermRootUi
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
import io.github.deedtm.omniterm.presentation.navigation.OmniTermRoute
import io.github.deedtm.omniterm.widget.WidgetSnapshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    private val sharedInboxHolder: SharedInboxHolder by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            cleanupExpiredSharedInboxCache()
        }
        handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            OmniTermRootUi()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            WidgetSnapshotStore.refreshFromDomain(applicationContext)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_SEED_DEMO, false)) {
            intent.removeExtra(EXTRA_DEBUG_SEED_DEMO)
            lifecycleScope.launch(Dispatchers.IO) {
                DemoDataSeeder.seedSyntheticData()
                WidgetSnapshotStore.refreshFromDomain(applicationContext)
            }
        }

        if (intent.getBooleanExtra(StudyNotificationHelper.EXTRA_OPEN_INBOX, false)) {
            sharedInboxHolder.publish(text = "", openEvenIfEmpty = true)
            intent.removeExtra(StudyNotificationHelper.EXTRA_OPEN_INBOX)
            return
        }

        if (intent.action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null && data.scheme == "omniterm") {
                handleDeepLink(data)
                intent.action = Intent.ACTION_MAIN
                intent.data = null
                return
            }
        }

        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val combinedText = listOf(subject, text).filter { it.isNotEmpty() }.joinToString("\n")
            val uris = extractStreamUris(intent).take(MAX_SHARED_ATTACHMENTS)
            val fallbackMime = intent.type
            intent.action = Intent.ACTION_MAIN

            if (combinedText.isNotEmpty() || uris.isNotEmpty()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val attachments = uris.mapNotNull { uri ->
                        copySharedUriToCacheAttachment(uri, fallbackMime)
                    }
                    if (combinedText.isNotEmpty() || attachments.isNotEmpty()) {
                        sharedInboxHolder.publish(text = combinedText, attachments = attachments)
                    }
                }
            }
        }
    }

    private fun handleDeepLink(uri: Uri) {
        when (uri.host?.lowercase()) {
            "inbox" -> sharedInboxHolder.publish(text = "", openEvenIfEmpty = true)
            "week" -> sharedInboxHolder.publishRoute(OmniTermRoute.Week.route)
            "subject" -> {
                val id = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
                val safeId = Uri.encode(id)
                sharedInboxHolder.publishRoute(OmniTermRoute.SubjectDetail.create(safeId))
            }
            "debug-seed" -> if (BuildConfig.DEBUG) {
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedSyntheticData()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
        }
    }

    private fun extractStreamUris(intent: Intent): List<Uri> {
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val single: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(single)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val multi: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                multi.orEmpty()
            }
            else -> emptyList()
        }
    }

    private fun copySharedUriToCacheAttachment(uri: Uri, fallbackMime: String?): InboxAttachment? {
        // Confused-deputy protection: accept ONLY external content:// URIs, never file:// or our own FileProvider
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        val ownAuthority = "${packageName}.fileprovider"
        if (uri.authority.equals(ownAuthority, ignoreCase = true)) return null

        val mime = contentResolver.getType(uri) ?: fallbackMime.orEmpty().ifBlank { "application/octet-stream" }
        val displayName = resolveDisplayName(uri) ?: when {
            mime.startsWith("image/") -> "screenshot.jpg"
            mime.startsWith("audio/") -> "voice.ogg"
            else -> "attachment"
        }
        val safeLeaf = displayName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9А-Яа-яЁё._-]"), "_")
            .trim('.')
            .take(80)
            .ifBlank { "shared.bin" }

        val dir = File(cacheDir, SHARED_INBOX_DIR).apply { mkdirs() }
        val currentTotalBytes = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        if (currentTotalBytes >= MAX_TOTAL_SHARED_CACHE_BYTES) {
            cleanupExpiredSharedInboxCache(forceOldest = true)
        }

        val dest = File(dir, "${UUID.randomUUID()}_$safeLeaf")
        val copied = runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                var total = 0L
                dest.outputStream().use { output ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_SHARED_FILE_BYTES) {
                            error("Shared file exceeds 15 MB limit")
                        }
                        output.write(buf, 0, n)
                    }
                }
                total > 0L
            } ?: false
        }.getOrDefault(false)

        return if (copied) {
            InboxAttachment(
                uriString = Uri.fromFile(dest).toString(),
                displayName = displayName,
                mimeType = mime,
            )
        } else {
            dest.delete()
            null
        }
    }

    private fun cleanupExpiredSharedInboxCache(forceOldest: Boolean = false) {
        runCatching {
            val dir = File(cacheDir, SHARED_INBOX_DIR)
            if (!dir.isDirectory) return
            val cutoff = System.currentTimeMillis() - SHARED_FILE_TTL_MS
            val files = dir.listFiles()?.filter { it.isFile }.orEmpty().sortedBy { it.lastModified() }
            files.forEach { file ->
                if (file.lastModified() < cutoff) file.delete()
            }
            if (forceOldest) {
                var remainingBytes = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                for (file in files) {
                    if (remainingBytes < MAX_TOTAL_SHARED_CACHE_BYTES / 2) break
                    if (file.exists()) {
                        remainingBytes -= file.length()
                        file.delete()
                    }
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        const val EXTRA_DEBUG_SEED_DEMO = "DEBUG_SEED_DEMO"
        private const val SHARED_INBOX_DIR = "shared_inbox"
        private const val MAX_SHARED_ATTACHMENTS = 4
        private const val MAX_SHARED_FILE_BYTES = 15L * 1024L * 1024L
        private const val MAX_TOTAL_SHARED_CACHE_BYTES = 48L * 1024L * 1024L
        private const val SHARED_FILE_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
