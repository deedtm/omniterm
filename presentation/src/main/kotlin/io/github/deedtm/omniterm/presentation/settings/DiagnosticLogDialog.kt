package io.github.deedtm.omniterm.presentation.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticLogDialog(
    logs: List<DiagnosticLogEntry>,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Журнал диагностики (${logs.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            if (logs.isEmpty()) {
                Text(
                    "Записей пока нет. Здесь отображаются ошибки и этапы работы AICore, API и синхронизации.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(logs, key = { it.id }) { entry ->
                        val ts = fmt.format(Date(entry.timestampEpochMs))
                        val color = when (entry.level) {
                            DiagnosticLevel.ERROR -> MaterialTheme.colorScheme.error
                            DiagnosticLevel.WARN -> MaterialTheme.colorScheme.tertiary
                            DiagnosticLevel.INFO -> MaterialTheme.colorScheme.primary
                        }
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            Text(
                                text = "$ts · ${entry.level.label} [${entry.tag}]",
                                style = MaterialTheme.typography.labelMedium,
                                color = color,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                            )
                            if (!entry.details.isNullOrBlank()) {
                                Text(
                                    text = entry.details!!,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (logs.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            val dumped = logs.joinToString("\n\n") { entry ->
                                val ts = fmt.format(Date(entry.timestampEpochMs))
                                buildString {
                                    append("[$ts] ${entry.level.label}/${entry.tag}: ${entry.message}")
                                    if (!entry.details.isNullOrBlank()) {
                                        append("\n${entry.details}")
                                    }
                                }
                            }
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("OmniTerm Logs", dumped))
                        },
                    ) { Text("Копировать", maxLines = 1, softWrap = false) }
                    TextButton(onClick = onClear) {
                        Text("Очистить", maxLines = 1, softWrap = false)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Закрыть", maxLines = 1, softWrap = false)
                }
            }
        },
    )
}
