package io.github.deedtm.omniterm.presentation.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.result.AppResult
import java.time.LocalDate

/**
 * Interactive preview & export dialog containing all computed OmniTerm analytics
 * (scores, pace forecasts, parsed sheets, delays, deadlines, and AI plan) in Markdown.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalculationsReportDialog(
    buildReport: suspend (anonymize: Boolean, includeAiPrompt: Boolean) -> AppResult<String>,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var anonymize by remember { mutableStateOf(true) }
    var includeAiPrompt by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var reportText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(anonymize, includeAiPrompt) {
        isLoading = true
        errorMessage = null
        when (val res = buildReport(anonymize, includeAiPrompt)) {
            is AppResult.Success -> reportText = res.value
            is AppResult.Failure -> errorMessage = res.error.message
        }
        isLoading = false
    }

    val createMdLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null && reportText.isNotEmpty()) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(reportText.toByteArray(Charsets.UTF_8))
                }
            }.isSuccess
            onNotify(if (saved) "Отчёт расчётов сохранён" else "Не удалось сохранить файл")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выгрузка расчётов") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Скрыть ФИО и группу",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = anonymize, onCheckedChange = { anonymize = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Добавить промпт ИИ",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = includeAiPrompt, onCheckedChange = { includeAiPrompt = it })
                }

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                    errorMessage != null -> {
                        Text(
                            text = errorMessage!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    else -> {
                        val sizeKb = maxOf(1, reportText.toByteArray(Charsets.UTF_8).size / 1024)
                        Text(
                            text = "Markdown · ${reportText.length} симв. (~$sizeKb КБ)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            SelectionContainer {
                                Text(
                                    text = reportText,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 280.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(10.dp),
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Button(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    if (cm != null) {
                                        cm.setPrimaryClip(ClipData.newPlainText("OmniTerm расчёты", reportText))
                                        onNotify("Отчёт скопирован в буфер обмена")
                                    } else {
                                        onNotify("Буфер обмена недоступен")
                                    }
                                },
                                enabled = reportText.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("Копировать", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = {
                                    val ok = runCatching {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "OmniTerm — расчёты")
                                            putExtra(Intent.EXTRA_TEXT, reportText)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Поделиться расчётами"))
                                    }.isSuccess
                                    if (!ok) {
                                        onNotify("Не найдено приложение для отправки")
                                    }
                                },
                                enabled = reportText.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("Поделиться", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = {
                                    createMdLauncher.launch("omniterm-calculations-${LocalDate.now()}.md")
                                },
                                enabled = reportText.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("Файл .md", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", maxLines = 1, softWrap = false)
            }
        },
    )
}
