package io.github.deedtm.omniterm

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.deedtm.omniterm.data.worker.StudyNotificationHelper
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.presentation.OmniTermRootUi
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val sharedInboxHolder: SharedInboxHolder by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(StudyNotificationHelper.EXTRA_OPEN_INBOX, false)) {
            sharedInboxHolder.publish(text = "", openEvenIfEmpty = true)
            intent.removeExtra(StudyNotificationHelper.EXTRA_OPEN_INBOX)
            return
        }
        if (intent.action != Intent.ACTION_SEND) return

        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val combinedText = listOf(subject, text).filter { it.isNotEmpty() }.joinToString("\n")

        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        val attachments = streamUri?.let { uri ->
            val mime = contentResolver.getType(uri) ?: intent.type.orEmpty().ifBlank { "application/octet-stream" }
            val name = resolveDisplayName(uri) ?: when {
                mime.startsWith("image/") -> "screenshot.jpg"
                mime.startsWith("audio/") -> "voice.ogg"
                else -> "attachment"
            }
            listOf(
                InboxAttachment(
                    uriString = uri.toString(),
                    displayName = name,
                    mimeType = mime,
                ),
            )
        }.orEmpty()

        if (combinedText.isNotEmpty() || attachments.isNotEmpty()) {
            sharedInboxHolder.publish(text = combinedText, attachments = attachments)
            intent.action = Intent.ACTION_MAIN
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
