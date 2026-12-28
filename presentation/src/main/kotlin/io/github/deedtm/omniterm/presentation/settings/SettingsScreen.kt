package io.github.deedtm.omniterm.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.designsystem.components.ExpressiveExpandableSectionCard
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.presentation.components.CalculationsReportDialog
import io.github.deedtm.omniterm.presentation.components.OmniDatePickerDialog
import io.github.deedtm.omniterm.presentation.components.formatEpochDayWithCountdown
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showStreamBindingsDialog by remember { mutableStateOf(false) }
    var expandProfile by remember { mutableStateOf(false) }
    var expandAi by remember { mutableStateOf(false) }
    var expandTelegram by remember { mutableStateOf(false) }
    var expandNotifications by remember { mutableStateOf(false) }
    var showAdvancedSection by remember { mutableStateOf(false) }

    var hasNotifPerm by remember {
        mutableStateOf(
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else {
                true
            },
        )
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted
        if (!granted) {
            scope.launch { snackbar.showSnackbar("Разрешите уведомления в настройках Android") }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                when (val res = viewModel.buildBackupJson()) {
                    is AppResult.Success -> {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(res.value.toByteArray()) }
                        snackbar.showSnackbar("JSON сохранён")
                    }
                    is AppResult.Failure -> snackbar.showSnackbar(res.error.message)
                }
            }
        }
    }

    val exportMdLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                when (val res = viewModel.buildBackupMarkdown()) {
                    is AppResult.Success -> {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(res.value.toByteArray()) }
                        snackbar.showSnackbar("Markdown сохранён")
                    }
                    is AppResult.Failure -> snackbar.showSnackbar(res.error.message)
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            if (text.isNotBlank()) viewModel.restoreFromJson(text)
        }
    }

    var fullName by remember(state.profile.fullName) { mutableStateOf(state.profile.fullName) }
    var groupCode by remember(state.profile.groupCode) { mutableStateOf(state.profile.groupCode) }
    var globalNotes by remember(state.profile.globalStudyNotes) { mutableStateOf(state.profile.globalStudyNotes) }
    var termEndEpochDay by remember(state.profile.termEndEpochDay) {
        mutableStateOf(state.profile.termEndEpochDay)
    }
    var showTermDatePicker by remember { mutableStateOf(false) }
    var anonymizeCloud by remember(state.profile.anonymizeCloudPrompts) { mutableStateOf(state.profile.anonymizeCloudPrompts) }

    val activeProvider = state.config.activeProvider
    var apiKeyInput by remember(activeProvider) { mutableStateOf("") }
    var customBaseUrl by remember(state.config.customBaseUrl) { mutableStateOf(state.config.customBaseUrl) }
    var modelInput by remember(activeProvider, state.config.selectedModelByProvider) {
        mutableStateOf(state.config.activeModel())
    }

    // Auto-save profile fields seamlessly (no manual Save button needed)
    LaunchedEffect(fullName, groupCode, termEndEpochDay, globalNotes, anonymizeCloud) {
        val trimmedName = fullName.trim()
        val trimmedGroup = groupCode.trim()
        val changed = trimmedName != state.profile.fullName ||
            trimmedGroup != state.profile.groupCode ||
            termEndEpochDay != state.profile.termEndEpochDay ||
            globalNotes != state.profile.globalStudyNotes ||
            anonymizeCloud != state.profile.anonymizeCloudPrompts
        if (changed) {
            kotlinx.coroutines.delay(450L)
            viewModel.saveProfile(
                state.profile.copy(
                    fullName = trimmedName,
                    groupCode = trimmedGroup,
                    termEndEpochDay = termEndEpochDay,
                    globalStudyNotes = globalNotes,
                    anonymizeCloudPrompts = anonymizeCloud,
                    onboardingCompleted = true,
                ),
                silent = true,
            )
        }
    }

    // Auto-save model & custom base URL
    LaunchedEffect(activeProvider, modelInput, customBaseUrl) {
        val trimmedModel = modelInput.trim()
        val trimmedUrl = customBaseUrl.trim()
        val currentModel = state.config.activeModel()
        val modelChanged = trimmedModel.isNotEmpty() && trimmedModel != currentModel
        val urlChanged = activeProvider == ProviderType.CUSTOM_OPENAI && trimmedUrl != state.config.customBaseUrl
        if (modelChanged || urlChanged) {
            kotlinx.coroutines.delay(450L)
            val updatedModels = state.config.selectedModelByProvider.toMutableMap()
            if (trimmedModel.isNotEmpty()) updatedModels[activeProvider] = trimmedModel
            viewModel.saveConfig(
                state.config.copy(
                    selectedModelByProvider = updatedModels,
                    customBaseUrl = if (activeProvider == ProviderType.CUSTOM_OPENAI) trimmedUrl else state.config.customBaseUrl,
                ),
            )
        }
    }

    // Auto-save API key once pasted/entered (debounced 700ms so partial typing doesn't flush early)
    LaunchedEffect(activeProvider, apiKeyInput) {
        val trimmed = apiKeyInput.trim()
        if (!activeProvider.isLocal && trimmed.length >= 10) {
            kotlinx.coroutines.delay(700L)
            viewModel.saveApiKey(activeProvider, trimmed, silent = false)
            apiKeyInput = ""
        }
    }

    LaunchedEffect(activeProvider, state.config.customBaseUrl, state.maskedKeys[activeProvider]) {
        if (!activeProvider.isLocal) {
            viewModel.refreshBalance(activeProvider)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Настройки", style = MaterialTheme.typography.headlineMedium) },
            )
        },
    ) { padding ->
        val profileSummary = listOfNotNull(
            state.profile.fullName.takeIf { it.isNotBlank() },
            state.profile.groupCode.takeIf { it.isNotBlank() },
            state.profile.termEndEpochDay?.let { formatEpochDayWithCountdown(it) },
        ).joinToString(" · ").ifBlank { "ФИО, группа и дата конца семестра" }

        val activeBalance = state.balanceByProvider[activeProvider] as? ProviderBalanceState.Available
        val aiSummary = "${activeProvider.displayName} · ${state.config.activeModel()}"
        val tgFolder = state.telegramConfig.selectedFolderTitle.takeIf { it.isNotBlank() }
        val tgSummary = when {
            tgFolder != null -> "Папка «$tgFolder» · ${state.telegramStatus.step.labelRu}"
            else -> state.telegramStatus.step.labelRu
        }
        val notifSummary = if (state.config.notificationsEnabled) {
            "Напоминания о тестах и дайджест включены"
        } else {
            "Выключены"
        }
        val lastErr = state.diagnosticLogs.firstOrNull { it.level == DiagnosticLevel.ERROR }
        val diagSummary = lastErr?.let { "Ошибка: ${it.message}" }
            ?: "Логи (${state.diagnosticLogs.size}), токены и бэкапы"

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "sec_profile") {
                ExpressiveExpandableSectionCard(
                    title = "Профиль",
                    subtitle = profileSummary,
                    icon = Icons.Outlined.Person,
                    iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    expanded = expandProfile,
                    onToggle = { expandProfile = !expandProfile },
                ) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("ФИО в таблицах") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = groupCode,
                        onValueChange = { groupCode = it },
                        label = { Text("Группа") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { showTermDatePicker = true },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = termEndEpochDay?.let { end ->
                                    if (java.time.LocalDate.now().toEpochDay() > end) {
                                        "Сессия (с ${io.github.deedtm.omniterm.core.time.DateTimeUtils.formatRuDate(end)})"
                                    } else {
                                        "Учёба до ${formatEpochDayWithCountdown(end)}"
                                    }
                                } ?: "Конец семестра (начало сессии)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (termEndEpochDay != null) {
                            IconButton(onClick = { termEndEpochDay = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Сбросить")
                            }
                        }
                    }
                    Text(
                        text = "После этой даты еженедельные окна сдачи скрываются",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = globalNotes,
                        onValueChange = { globalNotes = it },
                        label = { Text("Общие цели и заметки") },
                        minLines = 2,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Скрывать ФИО во внешних API", modifier = Modifier.weight(1f))
                        Switch(checked = anonymizeCloud, onCheckedChange = { anonymizeCloud = it })
                    }
                    Text(
                        text = "Все поля сохраняются автоматически",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "sec_ai") {
                ExpressiveExpandableSectionCard(
                    title = "ИИ и автоматизация",
                    subtitle = aiSummary,
                    badgeText = activeBalance?.formattedBalance,
                    icon = Icons.Outlined.AutoAwesome,
                    iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    expanded = expandAi,
                    onToggle = { expandAi = !expandAi },
                ) {
                    Text(
                        text = "Одна модель для всего: текст, фото, голос, таблицы и Telegram.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val aiCoreUnavailable = state.aiCoreStatus is LlmAvailability.Unavailable
                    val providerLabels = buildList {
                        if (!aiCoreUnavailable || activeProvider == ProviderType.AICORE_LOCAL) {
                            add(ProviderType.AICORE_LOCAL to "AICore")
                        }
                        add(ProviderType.DEEPSEEK to "DeepSeek")
                        add(ProviderType.CUSTOM_OPENAI to "Custom")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        providerLabels.forEach { (p, label) ->
                            FilterChip(
                                selected = activeProvider == p,
                                shape = CircleShape,
                                onClick = {
                                    viewModel.saveConfig(state.config.copy(activeProvider = p))
                                },
                                label = { Text(label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    if (aiCoreUnavailable && activeProvider != ProviderType.AICORE_LOCAL) {
                        Text(
                            text = "Локальный Pixel AICore недоступен на этом устройстве",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (activeProvider == ProviderType.AICORE_LOCAL) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Pixel AICore (Gemini Nano)", style = MaterialTheme.typography.titleSmall)
                                val statusText = when (val s = state.aiCoreStatus) {
                                    LlmAvailability.Available -> "Готово локально"
                                    LlmAvailability.NeedsDownload -> "Требуется загрузка модели"
                                    LlmAvailability.Downloading -> "Идёт загрузка..."
                                    LlmAvailability.MissingApiKey -> ""
                                    is LlmAvailability.Unavailable -> s.reason
                                }
                                Text(statusText, style = MaterialTheme.typography.bodySmall)
                                state.pingStatus?.let { ping ->
                                    Text(
                                        text = ping,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (ping.startsWith("Ошибка")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (state.aiCoreDownloadBytes != null) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text("${(state.aiCoreDownloadBytes ?: 0L) / (1024 * 1024)} МБ")
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = viewModel::runAiCorePing,
                                        enabled = !state.isPingingAiCore && !state.isAiBusy,
                                        shape = CircleShape,
                                    ) {
                                        if (state.isPingingAiCore) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Text("Тест", maxLines = 1, softWrap = false)
                                        }
                                    }
                                    OutlinedButton(onClick = viewModel::refreshAiCore, shape = CircleShape) {
                                        Text("Статус", maxLines = 1, softWrap = false)
                                    }
                                    if (state.aiCoreStatus is LlmAvailability.NeedsDownload && state.aiCoreDownloadBytes == null) {
                                        Button(onClick = viewModel::downloadAiCore, shape = CircleShape) {
                                            Text("Скачать", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        AccountBalanceCard(
                            balanceState = state.balanceByProvider[activeProvider] ?: ProviderBalanceState.Idle,
                            onRefresh = { viewModel.refreshBalance(activeProvider) },
                        )

                        if (activeProvider == ProviderType.CUSTOM_OPENAI) {
                            OutlinedTextField(
                                value = customBaseUrl,
                                onValueChange = { customBaseUrl = it },
                                label = { Text("Base URL (/v1)") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        val masked = state.maskedKeys[activeProvider].orEmpty()
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text(if (masked.isNotBlank()) "Ключ ($masked)" else "API-ключ (сохранится сам)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FilledTonalButton(
                            shape = CircleShape,
                            onClick = { viewModel.fetchModels(activeProvider) },
                            enabled = !state.isFetchingModels,
                        ) {
                            if (state.isFetchingModels) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Загрузить список моделей", maxLines = 1, softWrap = false)
                            }
                        }

                        val availableModels = (state.fetchedModels + activeProvider.defaultModels).distinct()
                        if (availableModels.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                availableModels.take(10).forEach { m ->
                                    FilterChip(
                                        selected = modelInput == m,
                                        shape = CircleShape,
                                        onClick = {
                                            modelInput = m
                                            val updated = state.config.selectedModelByProvider.toMutableMap()
                                            updated[activeProvider] = m
                                            viewModel.saveConfig(state.config.copy(selectedModelByProvider = updated))
                                        },
                                        label = { Text(m, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = modelInput,
                            onValueChange = { modelInput = it },
                            label = { Text("Модель (сохраняется автоматически)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Автоприменение обновлений ИИ")
                            Text(
                                text = "Вбросы и новости из ТГ применяются сразу",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.telegramConfig.autoApplyUpdates,
                            onCheckedChange = viewModel::setTelegramAutoApply,
                        )
                    }
                }
            }

            item(key = "sec_telegram") {
                ExpressiveExpandableSectionCard(
                    title = "Telegram-папка",
                    subtitle = tgSummary,
                    badgeText = tgFolder,
                    icon = Icons.Outlined.Forum,
                    iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    expanded = expandTelegram,
                    onToggle = { expandTelegram = !expandTelegram },
                ) {
                    TelegramIntegrationCard(
                        state = state,
                        onConnect = viewModel::connectTelegram,
                        onSubmitPhone = viewModel::submitTelegramPhone,
                        onRequestQr = viewModel::requestTelegramQrLogin,
                        onResendCode = viewModel::resendTelegramCode,
                        onSubmitCode = viewModel::submitTelegramCode,
                        onSubmitPassword = viewModel::submitTelegramPassword,
                        onSelectFolder = viewModel::selectTelegramFolder,
                        onUpdateLookbackDays = viewModel::updateTelegramLookbackDays,
                        onRefreshFolders = viewModel::refreshTelegramFolders,
                        onOpenStreamBindings = {
                            if (state.telegramStatus.streams.isEmpty() && state.telegramConfig.cachedStreams.isEmpty()) {
                                viewModel.refreshTelegramStreams()
                            }
                            showStreamBindingsDialog = true
                        },
                        onAutoBindStreams = viewModel::autoBindTelegramStreams,
                        onSyncNow = { viewModel.syncTelegramNow(resetWatermarks = false) },
                        onRescanLookback = { viewModel.syncTelegramNow(resetWatermarks = true) },
                        onDisconnect = viewModel::disconnectTelegram,
                        onNotify = viewModel::notifyMessage,
                    )
                }
            }

            item(key = "sec_notifications") {
                ExpressiveExpandableSectionCard(
                    title = "Уведомления",
                    subtitle = if (!hasNotifPerm) "Нет системного разрешения Android" else notifSummary,
                    badgeText = when {
                        !hasNotifPerm -> "Нет доступа"
                        state.config.notificationsEnabled -> "Вкл"
                        else -> "Выкл"
                    },
                    icon = Icons.Outlined.Notifications,
                    iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    expanded = expandNotifications,
                    onToggle = { expandNotifications = !expandNotifications },
                ) {
                    if (!hasNotifPerm && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    notificationPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Разрешить уведомления", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                                shape = CircleShape,
                            ) {
                                Text("Android", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Умные напоминания и дайджест", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "«Скоро тест — готовься!», «Сдал ДЗ? Сделай вброс!» и новости ТГ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.config.notificationsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                }
                                viewModel.saveConfig(state.config.copy(notificationsEnabled = enabled))
                            },
                        )
                    }
                    if (state.config.notificationsEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Напоминания о тестах и сдачах", modifier = Modifier.weight(1f))
                            Switch(
                                checked = state.config.deadlineRemindersEnabled,
                                onCheckedChange = {
                                    viewModel.saveConfig(state.config.copy(deadlineRemindersEnabled = it))
                                },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Тихий дайджест новостей из ТГ", modifier = Modifier.weight(1f))
                            Switch(
                                checked = state.config.telegramDigestNotificationsEnabled,
                                onCheckedChange = {
                                    viewModel.saveConfig(state.config.copy(telegramDigestNotificationsEnabled = it))
                                },
                            )
                        }
                    }
                }
            }

            item(key = "sec_diagnostics") {
                ExpressiveExpandableSectionCard(
                    title = "Диагностика и бэкапы",
                    subtitle = diagSummary,
                    icon = Icons.Outlined.Tune,
                    iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    expanded = showAdvancedSection,
                    onToggle = { showAdvancedSection = !showAdvancedSection },
                ) {
                    val totalPrompt = state.tokenUsage.sumOf { it.promptTokens }
                    val totalOut = state.tokenUsage.sumOf { it.completionTokens }
                    val totalUsd = state.tokenUsage.sumOf { it.estimatedCostUsd }
                    Text(
                        text = "Запросов ИИ: ${state.tokenUsage.size} · ${totalPrompt + totalOut} ток. · ${String.format(Locale.US, "$%.4f", totalUsd)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Фоновый синк таблиц и ТГ", modifier = Modifier.weight(1f))
                        Switch(
                            checked = state.config.autoBackgroundSheetSync,
                            onCheckedChange = {
                                viewModel.saveConfig(state.config.copy(autoBackgroundSheetSync = it))
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Только по Wi-Fi", modifier = Modifier.weight(1f))
                        Switch(
                            checked = state.config.syncOnlyOnWifi,
                            onCheckedChange = {
                                viewModel.saveConfig(state.config.copy(syncOnlyOnWifi = it))
                            },
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { showLogsDialog = true }, shape = CircleShape) {
                            Text("Логи", maxLines = 1, softWrap = false)
                        }
                        if (state.diagnosticLogs.isNotEmpty()) {
                            OutlinedButton(onClick = viewModel::clearLogs, shape = CircleShape) {
                                Text("Очистить логи", maxLines = 1, softWrap = false)
                            }
                        }
                        FilledTonalButton(onClick = { showReportDialog = true }, shape = CircleShape) {
                            Text("Отчёт", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = { exportJsonLauncher.launch("omniterm-backup.json") }, shape = CircleShape) {
                            Text("JSON", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = { exportMdLauncher.launch("omniterm-report.md") }, shape = CircleShape) {
                            Text("Markdown", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = { importJsonLauncher.launch(arrayOf("application/json")) }, shape = CircleShape) {
                            Text("Импорт", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            item(key = "sec_app_update") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "OmniTerm v${state.appVersionName.ifBlank { "0.5.0" }}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                val upd = state.latestUpdateInfo
                                val sub = when {
                                    upd == null -> "GitHub Releases · deedtm/omniterm"
                                    upd.isUpdateAvailable -> "Доступна версия v${upd.latestVersion}"
                                    else -> "Установлена последняя версия"
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (upd?.isUpdateAvailable == true) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            FilledTonalButton(
                                onClick = viewModel::checkForAppUpdate,
                                enabled = !state.isCheckingUpdate,
                                shape = CircleShape,
                            ) {
                                if (state.isCheckingUpdate) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Обновления", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        val upd = state.latestUpdateInfo
                        if (upd != null && upd.isUpdateAvailable) {
                            if (upd.releaseNotes.isNotBlank()) {
                                Text(
                                    text = upd.releaseNotes.take(260),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = {
                                    val targetUrl = upd.apkDownloadUrl ?: upd.releasePageUrl
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(targetUrl),
                                    )
                                    runCatching { context.startActivity(intent) }
                                },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val abiTag = upd.matchedAbi?.let { " ($it)" }.orEmpty()
                                Text("Скачать v${upd.latestVersion}$abiTag", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showReportDialog) {
        CalculationsReportDialog(
            buildReport = viewModel::buildCalculationsReport,
            onNotify = viewModel::notifyMessage,
            onDismiss = { showReportDialog = false },
        )
    }

    if (showTermDatePicker) {
        OmniDatePickerDialog(
            initialEpochDay = termEndEpochDay,
            title = "Конец семестра (начало сессии)",
            onDateSelected = {
                termEndEpochDay = it
                viewModel.saveProfile(
                    state.profile.copy(
                        fullName = fullName.trim(),
                        groupCode = groupCode.trim(),
                        termEndEpochDay = it,
                        globalStudyNotes = globalNotes.trim(),
                        anonymizeCloudPrompts = anonymizeCloud,
                    ),
                )
                showTermDatePicker = false
            },
            onClear = {
                termEndEpochDay = null
                viewModel.saveProfile(
                    state.profile.copy(
                        fullName = fullName.trim(),
                        groupCode = groupCode.trim(),
                        termEndEpochDay = null,
                        globalStudyNotes = globalNotes.trim(),
                        anonymizeCloudPrompts = anonymizeCloud,
                    ),
                )
                showTermDatePicker = false
            },
            onDismiss = { showTermDatePicker = false },
        )
    }

    if (showLogsDialog) {
        DiagnosticLogDialog(
            logs = state.diagnosticLogs,
            onClear = viewModel::clearLogs,
            onDismiss = { showLogsDialog = false },
        )
    }

    if (showStreamBindingsDialog) {
        val streams = state.telegramStatus.streams.ifEmpty { state.telegramConfig.cachedStreams }
        TelegramStreamBindingsDialog(
            streams = streams,
            subjects = state.subjects,
            bindings = state.telegramConfig.chatSubjectBindings,
            isBusy = state.isTelegramBusy,
            onRefreshStreams = viewModel::refreshTelegramStreams,
            onAutoBind = viewModel::autoBindTelegramStreams,
            onBind = viewModel::setTelegramStreamBinding,
            onDismiss = { showStreamBindingsDialog = false },
        )
    }
}

@Composable
private fun AccountBalanceCard(
    balanceState: ProviderBalanceState,
    onRefresh: () -> Unit,
) {
    val isLoading = balanceState is ProviderBalanceState.Loading
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Баланс аккаунта",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                when (balanceState) {
                    ProviderBalanceState.Idle,
                    ProviderBalanceState.Loading -> Text(
                        text = if (isLoading) "Обновление..." else "—",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    ProviderBalanceState.MissingKey -> Text(
                        text = "Укажите API-ключ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    is ProviderBalanceState.Available -> {
                        Text(
                            text = balanceState.formattedBalance,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (balanceState.isLowOrEmpty) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (balanceState.details.isNotBlank()) {
                            Text(
                                text = balanceState.details,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    is ProviderBalanceState.Unsupported -> Text(
                        text = balanceState.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    is ProviderBalanceState.Error -> Text(
                        text = balanceState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isLoading,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Обновить баланс",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramIntegrationCard(
    state: SettingsUiState,
    onConnect: (apiId: String, apiHash: String) -> Unit,
    onSubmitPhone: (String) -> Unit,
    onRequestQr: () -> Unit,
    onResendCode: () -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onSelectFolder: (folderId: Int?, folderTitle: String) -> Unit,
    onUpdateLookbackDays: (Int) -> Unit,
    onRefreshFolders: () -> Unit,
    onOpenStreamBindings: () -> Unit,
    onAutoBindStreams: () -> Unit,
    onSyncNow: () -> Unit,
    onRescanLookback: () -> Unit,
    onDisconnect: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val tgStatus = state.telegramStatus
    val tgCfg = state.telegramConfig
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val context = LocalContext.current
    var apiIdInput by remember(tgCfg.apiId) { mutableStateOf(if (tgCfg.apiId > 0) tgCfg.apiId.toString() else "") }
    var apiHashInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var folderNameInput by remember(tgCfg.selectedFolderTitle) { mutableStateOf(tgCfg.selectedFolderTitle) }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = tgStatus.step.labelRu,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (tgStatus.connectionLabel.isNotBlank()) {
                        Text(
                            text = "Сеть: ${tgStatus.connectionLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Только чтение: сообщения не отправляются и не помечаются прочитанными. Поддерживаются форумы с топиками.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.isTelegramBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }

            if (tgStatus.message.isNotBlank()) {
                Text(
                    text = tgStatus.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (tgStatus.step == io.github.deedtm.omniterm.domain.model.TelegramAuthStep.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }

            when (tgStatus.step) {
                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.DISCONNECTED,
                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.ERROR,
                -> {
                    Text(
                        text = "Получите API ID и API Hash в разделе API development tools на my.telegram.org.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = apiIdInput,
                        onValueChange = { apiIdInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("API ID (число)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = apiHashInput,
                        onValueChange = { apiHashInput = it },
                        label = { Text(if (state.hasTelegramApiHash) "API Hash (сохранён)" else "API Hash") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onConnect(apiIdInput, apiHashInput) },
                        enabled = !state.isTelegramBusy && apiIdInput.isNotBlank() && apiHashInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Подключить Telegram", maxLines = 1, softWrap = false)
                    }
                }

                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.INITIALIZING -> {
                    Text(
                        text = "Инициализация сессии TDLib...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.WAIT_PHONE -> {
                    Button(
                        onClick = onRequestQr,
                        enabled = !state.isTelegramBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Войти по QR-коду (быстрее, без SMS)", maxLines = 1, softWrap = false)
                    }
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        label = { Text("Или номер телефона (+7...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onSubmitPhone(phoneInput) },
                            enabled = !state.isTelegramBusy && phoneInput.isNotBlank(),
                        ) { Text("Отправить код", maxLines = 1, softWrap = false) }
                        TextButton(onClick = onDisconnect, enabled = !state.isTelegramBusy) {
                            Text("Сбросить", maxLines = 1, softWrap = false)
                        }
                    }
                }

                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.WAIT_QR -> {
                    if (tgStatus.qrLink.isNotBlank()) {
                        TelegramQrCodeBox(link = tgStatus.qrLink)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(
                                onClick = {
                                    runCatching { uriHandler.openUri(tgStatus.qrLink) }
                                        .onFailure { onNotify("Отсканируйте QR-код с другого устройства или скопируйте ссылку") }
                                },
                            ) { Text("Открыть в Telegram", maxLines = 1, softWrap = false) }
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Telegram QR", tgStatus.qrLink))
                                    onNotify("Ссылка tg://login скопирована")
                                },
                            ) { Text("Копировать ссылку", maxLines = 1, softWrap = false) }
                        }
                    }
                    TextButton(onClick = onDisconnect, enabled = !state.isTelegramBusy) {
                        Text("Сбросить", maxLines = 1, softWrap = false)
                    }
                }

                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.WAIT_CODE -> {
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Код из чата Telegram") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { onSubmitCode(codeInput) },
                            enabled = !state.isTelegramBusy && codeInput.isNotBlank(),
                        ) { Text("Подтвердить", maxLines = 1, softWrap = false) }
                        OutlinedButton(onClick = onResendCode, enabled = !state.isTelegramBusy) {
                            Text("Повторить код", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(onClick = onRequestQr, enabled = !state.isTelegramBusy) {
                            Text("Войти по QR", maxLines = 1, softWrap = false)
                        }
                        TextButton(onClick = onDisconnect, enabled = !state.isTelegramBusy) {
                            Text("Сбросить", maxLines = 1, softWrap = false)
                        }
                    }
                }

                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.WAIT_PASSWORD -> {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Облачный пароль (2FA)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSubmitPassword(passwordInput) },
                            enabled = !state.isTelegramBusy && passwordInput.isNotBlank(),
                        ) { Text("Войти", maxLines = 1, softWrap = false) }
                        OutlinedButton(onClick = onDisconnect, enabled = !state.isTelegramBusy) {
                            Text("Сбросить", maxLines = 1, softWrap = false)
                        }
                    }
                }

                io.github.deedtm.omniterm.domain.model.TelegramAuthStep.READY -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Учебная папка", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = onRefreshFolders, enabled = !state.isTelegramBusy) {
                            Text("Обновить папки", maxLines = 1, softWrap = false)
                        }
                    }

                    if (tgStatus.folders.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            tgStatus.folders.forEach { folder ->
                                val isSelected = tgCfg.selectedFolderId == folder.id ||
                                    (tgCfg.selectedFolderId == null && tgCfg.selectedFolderTitle.equals(folder.title, ignoreCase = true))
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        folderNameInput = folder.title
                                        onSelectFolder(folder.id, folder.title)
                                    },
                                    label = {
                                        Text(
                                            text = folder.title,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = folderNameInput,
                            onValueChange = { folderNameInput = it },
                            label = { Text("Или введите название папки") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = {
                                val matched = tgStatus.folders.firstOrNull {
                                    it.title.equals(folderNameInput.trim(), ignoreCase = true)
                                }
                                onSelectFolder(matched?.id, folderNameInput.trim())
                            },
                            enabled = folderNameInput.isNotBlank(),
                        ) {
                            Text("Ок", maxLines = 1, softWrap = false)
                        }
                    }

                    val streams = tgStatus.streams.ifEmpty { tgCfg.cachedStreams }
                    val boundCount = streams.count { tgCfg.chatSubjectBindings.containsKey(it.streamKey) }
                    val subjectsById = remember(state.subjects) { state.subjects.associateBy { it.id } }

                    if (tgCfg.selectedFolderId != null || tgCfg.selectedFolderTitle.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (streams.isEmpty()) {
                                        "Связь чатов с предметами"
                                    } else {
                                        "Связь чатов с предметами ($boundCount из ${streams.size})"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                if (boundCount > 0) {
                                    streams.filter { tgCfg.chatSubjectBindings.containsKey(it.streamKey) }
                                        .take(3)
                                        .forEach { st ->
                                            val targetId = tgCfg.chatSubjectBindings[st.streamKey]
                                            val targetName = when (targetId) {
                                                io.github.deedtm.omniterm.domain.model.TelegramConfig.GENERAL_BINDING -> "Общее (Инфо)"
                                                else -> subjectsById[targetId]?.name ?: "—"
                                            }
                                            Text(
                                                text = "• ${st.displayTitle} → $targetName",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onOpenStreamBindings,
                                        enabled = !state.isTelegramBusy,
                                    ) { Text("Настроить связи", maxLines = 1, softWrap = false) }
                                    TextButton(
                                        onClick = onAutoBindStreams,
                                        enabled = !state.isTelegramBusy,
                                    ) { Text("Авто-подбор", maxLines = 1, softWrap = false) }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Глубина:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(3, 7, 14).forEach { days ->
                            FilterChip(
                                selected = tgCfg.lookbackDays == days,
                                onClick = { onUpdateLookbackDays(days) },
                                label = { Text("$days дн.", maxLines = 1, softWrap = false) },
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSyncNow,
                            enabled = !state.isTelegramBusy && !state.isAiBusy &&
                                (tgCfg.selectedFolderId != null || tgCfg.selectedFolderTitle.isNotBlank()),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Собрать новости", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onRescanLookback,
                            enabled = !state.isTelegramBusy && !state.isAiBusy &&
                                (tgCfg.selectedFolderId != null || tgCfg.selectedFolderTitle.isNotBlank()),
                        ) {
                            Text("За ${tgCfg.lookbackDays} дн.", maxLines = 1, softWrap = false)
                        }
                    }

                    TextButton(
                        onClick = onDisconnect,
                        enabled = !state.isTelegramBusy,
                    ) {
                        Text("Отключить Telegram", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
}

@Composable
private fun TelegramQrCodeBox(link: String) {
    val matrix = remember(link) {
        runCatching {
            com.google.zxing.qrcode.QRCodeWriter().encode(
                link,
                com.google.zxing.BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 1),
            )
        }.getOrNull()
    }
    if (matrix != null) {
        Surface(
            color = androidx.compose.ui.graphics.Color.White,
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 1.dp,
        ) {
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .padding(12.dp)
                    .size(210.dp),
            ) {
                val cellW = size.width / matrix.width.toFloat()
                val cellH = size.height / matrix.height.toFloat()
                for (y in 0 until matrix.height) {
                    for (x in 0 until matrix.width) {
                        if (matrix.get(x, y)) {
                            drawRect(
                                color = androidx.compose.ui.graphics.Color.Black,
                                topLeft = androidx.compose.ui.geometry.Offset(x * cellW, y * cellH),
                                size = androidx.compose.ui.geometry.Size(cellW + 0.5f, cellH + 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramStreamBindingsDialog(
    streams: List<io.github.deedtm.omniterm.domain.model.TelegramChatStream>,
    subjects: List<io.github.deedtm.omniterm.domain.model.Subject>,
    bindings: Map<String, String>,
    isBusy: Boolean,
    onRefreshStreams: () -> Unit,
    onAutoBind: () -> Unit,
    onBind: (streamKey: String, subjectId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingStream by remember { mutableStateOf<io.github.deedtm.omniterm.domain.model.TelegramChatStream?>(null) }
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Связь чатов и предметов") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRefreshStreams, enabled = !isBusy) {
                        Text("Обновить чаты", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(onClick = onAutoBind, enabled = !isBusy && streams.isNotEmpty()) {
                        Text("Авто-подбор", maxLines = 1, softWrap = false)
                    }
                }
                if (streams.isEmpty()) {
                    Text(
                        text = if (isBusy) "Загружаю чаты и топики папки..." else "Нажмите «Обновить чаты», чтобы загрузить список из папки Telegram.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(width = 320.dp, height = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(streams.size, key = { streams[it].streamKey }) { idx ->
                            val st = streams[idx]
                            val currentTarget = bindings[st.streamKey]
                            val targetLabel = when (currentTarget) {
                                null -> "Авто (ИИ)"
                                io.github.deedtm.omniterm.domain.model.TelegramConfig.GENERAL_BINDING -> "Общее (Инфо)"
                                else -> subjectsById[currentTarget]?.name ?: "Авто (ИИ)"
                            }
                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = st.topicTitle ?: st.chatTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!st.topicTitle.isNullOrBlank()) {
                                            Text(
                                                text = "Форум: ${st.chatTitle}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    TextButton(onClick = { editingStream = st }) {
                                        Text(
                                            text = targetLabel,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Готово", maxLines = 1, softWrap = false) }
        },
    )

    editingStream?.let { stream ->
        val currentTarget = bindings[stream.streamKey]
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editingStream = null },
            title = { Text(stream.displayTitle, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = currentTarget == null,
                        onClick = {
                            onBind(stream.streamKey, null)
                            editingStream = null
                        },
                        label = { Text("Авто (ИИ)", maxLines = 1, softWrap = false) },
                    )
                    FilterChip(
                        selected = currentTarget == io.github.deedtm.omniterm.domain.model.TelegramConfig.GENERAL_BINDING,
                        onClick = {
                            onBind(stream.streamKey, io.github.deedtm.omniterm.domain.model.TelegramConfig.GENERAL_BINDING)
                            editingStream = null
                        },
                        label = { Text("Общее (Инфо)", maxLines = 1, softWrap = false) },
                    )
                    subjects.forEach { subj ->
                        FilterChip(
                            selected = currentTarget == subj.id,
                            onClick = {
                                onBind(stream.streamKey, subj.id)
                                editingStream = null
                            },
                            label = {
                                Text(
                                    text = subj.name,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingStream = null }) { Text("Закрыть", maxLines = 1, softWrap = false) }
            },
        )
    }
}
