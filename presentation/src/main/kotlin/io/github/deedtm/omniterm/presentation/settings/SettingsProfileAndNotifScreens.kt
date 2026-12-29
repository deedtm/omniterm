package io.github.deedtm.omniterm.presentation.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.presentation.components.DateSelectorRow
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
import io.github.deedtm.omniterm.presentation.components.formatEpochDayWithCountdown
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsProfileSubScreen(
    fullName: String,
    groupCode: String,
    globalNotes: String,
    termEndEpochDay: Long?,
    anonymizeCloud: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onFullNameChange: (String) -> Unit,
    onGroupCodeChange: (String) -> Unit,
    onGlobalNotesChange: (String) -> Unit,
    onPickTermEnd: () -> Unit,
    onClearTermEnd: () -> Unit,
    onAnonymizeChange: (Boolean) -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Профиль", style = MaterialTheme.typography.headlineSmall) },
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "grp_student") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Студент")
                    SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = onFullNameChange,
                            label = { Text("ФИО в таблицах") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = groupCode,
                            onValueChange = onGroupCodeChange,
                            label = { Text("Группа") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item(key = "grp_term") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Семестр и цели")
                    SettingsGroupCard {
                        val termValueText = termEndEpochDay?.let { end ->
                            if (LocalDate.now().toEpochDay() > end) {
                                "Сессия (с ${DateTimeUtils.formatRuDate(end)})"
                            } else {
                                formatEpochDayWithCountdown(end)
                            }
                        }
                        DateSelectorRow(
                            label = "Конец семестра",
                            valueText = termValueText,
                            placeholder = "Не задан",
                            onPick = onPickTermEnd,
                            onClear = if (termEndEpochDay != null) onClearTermEnd else null,
                        )
                        SettingsDivider()
                        OutlinedTextField(
                            value = globalNotes,
                            onValueChange = onGlobalNotesChange,
                            label = { Text("Общие цели и заметки") },
                            minLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                    Text(
                        text = "После конца семестра еженедельные окна сдачи скрываются.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }

            item(key = "grp_privacy") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Приватность")
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = "Скрывать ФИО во внешних API",
                            subtitle = "В облачных запросах ИИ и отчётах",
                            checked = anonymizeCloud,
                            onCheckedChange = onAnonymizeChange,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsNotificationsSubScreen(
    hasNotifPerm: Boolean,
    notificationsEnabled: Boolean,
    deadlineRemindersEnabled: Boolean,
    telegramDigestEnabled: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onToggleDeadlines: (Boolean) -> Unit,
    onToggleDigest: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Уведомления", style = MaterialTheme.typography.headlineSmall) },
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
            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item(key = "perm_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(22.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Уведомления отключены в системе", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Разреши доступ, чтобы получать напоминания о сдачах.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            Button(
                                onClick = onRequestPermission,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Разрешить уведомления", maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                            ) {
                                Text("Открыть системные настройки", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            item(key = "grp_master") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Общее")
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = "Уведомления OmniTerm",
                            subtitle = "Напоминания и сводки Telegram",
                            checked = if (hasNotifPerm) notificationsEnabled else false,
                            enabled = hasNotifPerm,
                            onCheckedChange = onToggleAll,
                        )
                    }
                }
            }

            if (hasNotifPerm && notificationsEnabled) {
                item(key = "grp_categories") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel("Категории")
                        SettingsGroupCard {
                            SettingsSwitchRow(
                                title = "Напоминания о тестах и сдачах",
                                subtitle = "Дедлайны, лабораторные и экзамены",
                                checked = deadlineRemindersEnabled,
                                onCheckedChange = onToggleDeadlines,
                            )
                            SettingsDivider()
                            SettingsSwitchRow(
                                title = "Тихий дайджест новостей из Telegram",
                                subtitle = "Сводка сообщений из учебной папки",
                                checked = telegramDigestEnabled,
                                onCheckedChange = onToggleDigest,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}
