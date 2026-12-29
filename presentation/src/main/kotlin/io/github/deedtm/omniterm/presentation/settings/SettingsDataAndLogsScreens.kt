package io.github.deedtm.omniterm.presentation.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsNavRow
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsDataSubScreen(
    autoBackgroundSync: Boolean,
    syncOnlyOnWifi: Boolean,
    logsCount: Int,
    errorCount: Int,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onToggleBackgroundSync: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onOpenReport: () -> Unit,
    onExportMarkdownBackup: () -> Unit,
    onExportJsonBackup: () -> Unit,
    onImportJsonBackup: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Данные и диагностика", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "grp_bg_sync") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Фоновая синхронизация")
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = "Фоновый синк таблиц и Telegram",
                            subtitle = "Периодически проверяет оценки и учебные чаты",
                            checked = autoBackgroundSync,
                            onCheckedChange = onToggleBackgroundSync,
                        )
                        SettingsDivider()
                        SettingsSwitchRow(
                            title = "Только по Wi-Fi",
                            checked = syncOnlyOnWifi,
                            enabled = autoBackgroundSync,
                            onCheckedChange = onToggleWifiOnly,
                        )
                    }
                }
            }

            item(key = "grp_backup") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Экспорт и резервные копии")
                    SettingsGroupCard {
                        SettingsNavRow(
                            title = "Отчёт расчётов",
                            subtitle = "Баллы, темп и дедлайны · превью и .md",
                            icon = Icons.Outlined.Analytics,
                            iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = onOpenReport,
                        )
                        SettingsDivider(startIndent = 66.dp)
                        SettingsNavRow(
                            title = "Конспект курсов (.md)",
                            subtitle = "Выгрузить курсы и заметки в Markdown",
                            icon = Icons.Outlined.Description,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = onExportMarkdownBackup,
                        )
                        SettingsDivider(startIndent = 66.dp)
                        SettingsNavRow(
                            title = "Сохранить копию (JSON)",
                            subtitle = "Полный бэкап курсов, источников и правил",
                            icon = Icons.Outlined.Upload,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = onExportJsonBackup,
                        )
                        SettingsDivider(startIndent = 66.dp)
                        SettingsNavRow(
                            title = "Восстановить из копии",
                            subtitle = "Импортировать ранее сохранённый JSON",
                            icon = Icons.Outlined.Download,
                            iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = onImportJsonBackup,
                        )
                    }
                }
            }

            item(key = "grp_logs") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Диагностика")
                    SettingsGroupCard {
                        SettingsNavRow(
                            title = "Журнал диагностики",
                            subtitle = if (errorCount > 0) "Ошибок: $errorCount · всего $logsCount" else "Записей: $logsCount",
                            subtitleColor = if (errorCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            icon = Icons.Outlined.BugReport,
                            iconContainerColor = if (errorCount > 0) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            iconContentColor = if (errorCount > 0) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            badgeText = if (errorCount > 0) errorCount.toString() else logsCount.takeIf { it > 0 }?.toString(),
                            badgeIsWarning = errorCount > 0,
                            onClick = onOpenLogs,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsLogsSubScreen(
    logs: List<DiagnosticLogEntry>,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onClear: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Журнал (${logs.size})", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (logs.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                val text = logs.joinToString("\n\n") { e ->
                                    val ts = fmt.format(Date(e.timestampEpochMs))
                                    buildString {
                                        append("[$ts] ${e.level}/${e.tag}: ${e.message}")
                                        if (!e.details.isNullOrBlank()) append("\n${e.details}")
                                    }
                                }
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("OmniTerm Logs", text))
                                onNotify("Журнал скопирован")
                            },
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Копировать")
                        }
                        IconButton(onClick = onClear) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Очистить")
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Записей пока нет",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Здесь появятся события синхронизации и ошибки.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(logs, key = { it.id }) { entry ->
                    var expanded by remember(entry.id) { mutableStateOf(false) }
                    val isErr = entry.level == DiagnosticLevel.ERROR
                    val isWarn = entry.level == DiagnosticLevel.WARN
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !entry.details.isNullOrBlank()) { expanded = !expanded },
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = when {
                                        isErr -> MaterialTheme.colorScheme.errorContainer
                                        isWarn -> MaterialTheme.colorScheme.secondaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = when {
                                        isErr -> MaterialTheme.colorScheme.onErrorContainer
                                        isWarn -> MaterialTheme.colorScheme.onSecondaryContainer
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        text = "${entry.level.name} · ${entry.tag}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                                Text(
                                    text = fmt.format(Date(entry.timestampEpochMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                            val detailsText = entry.details
                            if (expanded && !detailsText.isNullOrBlank()) {
                                Text(
                                    text = detailsText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
