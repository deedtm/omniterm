package io.github.deedtm.omniterm.presentation.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.presentation.components.CalculationsReportDialog
import io.github.deedtm.omniterm.presentation.components.OmniDatePickerDialog
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsNavRow
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
import io.github.deedtm.omniterm.presentation.components.formatEpochDayRu
import io.github.deedtm.omniterm.presentation.debug.DebugUiPreviewBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private enum class SettingsSubPage {
    HUB,
    PROFILE,
    AI,
    TELEGRAM,
    TELEGRAM_BINDINGS,
    NOTIFICATIONS,
    DATA,
    LOGS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val rawState by viewModel.uiState.collectAsStateWithLifecycle()
    val debugOverrides by DebugUiPreviewBridge.overrides.collectAsStateWithLifecycle()
    val dbgSet = debugOverrides?.settingsPreview
    val state = if (dbgSet == null) {
        rawState
    } else {
        val effProvider = dbgSet.activeProvider ?: rawState.config.activeProvider
        val effConfig = rawState.config.copy(
            activeProvider = effProvider,
            notificationsEnabled = dbgSet.notificationsEnabled ?: rawState.config.notificationsEnabled,
        )
        val effTgConfig = rawState.telegramConfig.copy(
            selectedFolderId = dbgSet.telegramFolderId ?: rawState.telegramConfig.selectedFolderId,
            selectedFolderTitle = dbgSet.telegramFolderTitle ?: rawState.telegramConfig.selectedFolderTitle,
            chatSubjectBindings = dbgSet.telegramChatBindings ?: rawState.telegramConfig.chatSubjectBindings,
            cachedStreams = dbgSet.telegramCachedStreams ?: rawState.telegramConfig.cachedStreams,
        )
        val effBalances = if (dbgSet.balanceState != null) {
            rawState.balanceByProvider + (effProvider to dbgSet.balanceState)
        } else {
            rawState.balanceByProvider
        }
        val effMasked = when {
            dbgSet.forceMissingKey == true -> rawState.maskedKeys - effProvider
            dbgSet.maskedKey != null -> rawState.maskedKeys + (effProvider to dbgSet.maskedKey)
            else -> rawState.maskedKeys
        }
        rawState.copy(
            config = effConfig,
            aiCoreStatus = dbgSet.aiCoreStatus ?: rawState.aiCoreStatus,
            aiCoreDownloadBytes = dbgSet.aiCoreDownloadBytes ?: rawState.aiCoreDownloadBytes,
            pingStatus = dbgSet.pingStatus ?: rawState.pingStatus,
            balanceByProvider = effBalances,
            maskedKeys = effMasked,
            fetchedModels = dbgSet.fetchedModels ?: rawState.fetchedModels,
            telegramStatus = dbgSet.telegramStatus ?: rawState.telegramStatus,
            telegramConfig = effTgConfig,
            isTelegramBusy = dbgSet.isTelegramBusy ?: rawState.isTelegramBusy,
            latestUpdateInfo = dbgSet.latestUpdateInfo ?: rawState.latestUpdateInfo,
            diagnosticLogs = if (dbgSet.emptyDiagnosticLogs == true) emptyList() else rawState.diagnosticLogs,
        )
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val debugInitialPage = remember(dbgSet) {
        when {
            dbgSet?.openLogsDialog == true -> SettingsSubPage.LOGS
            dbgSet?.openTelegramBindingsDialog == true -> SettingsSubPage.TELEGRAM_BINDINGS
            dbgSet?.expandProfile == true -> SettingsSubPage.PROFILE
            dbgSet?.expandAi == true -> SettingsSubPage.AI
            dbgSet?.expandTelegram == true -> SettingsSubPage.TELEGRAM
            dbgSet?.expandNotifications == true -> SettingsSubPage.NOTIFICATIONS
            dbgSet?.expandDiagnostics == true -> SettingsSubPage.DATA
            else -> SettingsSubPage.HUB
        }
    }
    var currentPage by remember(debugInitialPage) { mutableStateOf(debugInitialPage) }
    var showReportDialog by remember(dbgSet?.openReportDialog) { mutableStateOf(dbgSet?.openReportDialog ?: false) }
    var showUpdateDialog by remember(dbgSet?.openUpdateDialog) { mutableStateOf(dbgSet?.openUpdateDialog ?: false) }
    var showTermDatePicker by remember { mutableStateOf(false) }

    var hasNotifPerm by remember(dbgSet?.hasNotificationPermission) {
        mutableStateOf(
            dbgSet?.hasNotificationPermission ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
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
            scope.launch { snackbar.showSnackbar("Разреши уведомления в настройках Android") }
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
    var termEndEpochDay by remember(state.profile.termEndEpochDay) { mutableStateOf(state.profile.termEndEpochDay) }
    var anonymizeCloud by remember(state.profile.anonymizeCloudPrompts) { mutableStateOf(state.profile.anonymizeCloudPrompts) }

    val activeProvider = state.config.activeProvider
    var apiKeyInput by remember(activeProvider) { mutableStateOf("") }
    var customBaseUrl by remember(state.config.customBaseUrl) { mutableStateOf(state.config.customBaseUrl) }
    var modelInput by remember(activeProvider, state.config.selectedModelByProvider) {
        mutableStateOf(state.config.activeModel())
    }

    fun persistProfile(termDay: Long? = termEndEpochDay, silent: Boolean = true) {
        viewModel.saveProfile(
            state.profile.copy(
                fullName = fullName.trim(),
                groupCode = groupCode.trim(),
                termEndEpochDay = termDay,
                globalStudyNotes = globalNotes,
                anonymizeCloudPrompts = anonymizeCloud,
                onboardingCompleted = true,
            ),
            silent = silent,
        )
    }

    // Seamless auto-save for profile edits
    LaunchedEffect(fullName, groupCode, termEndEpochDay, globalNotes, anonymizeCloud) {
        val changed = fullName.trim() != state.profile.fullName ||
            groupCode.trim() != state.profile.groupCode ||
            termEndEpochDay != state.profile.termEndEpochDay ||
            globalNotes != state.profile.globalStudyNotes ||
            anonymizeCloud != state.profile.anonymizeCloudPrompts
        if (changed) {
            delay(450L)
            persistProfile(silent = true)
        }
    }

    // Seamless auto-save for model & custom base URL
    LaunchedEffect(activeProvider, modelInput, customBaseUrl) {
        val trimmedModel = modelInput.trim()
        val trimmedUrl = customBaseUrl.trim()
        val modelChanged = trimmedModel.isNotEmpty() && trimmedModel != state.config.activeModel()
        val urlChanged = activeProvider == ProviderType.CUSTOM_OPENAI && trimmedUrl != state.config.customBaseUrl
        if (modelChanged || urlChanged) {
            delay(450L)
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

    LaunchedEffect(activeProvider, state.config.customBaseUrl, state.maskedKeys[activeProvider]) {
        if (!activeProvider.isLocal && !state.maskedKeys[activeProvider].isNullOrBlank()) {
            viewModel.refreshBalance(activeProvider)
        }
    }

    val navigateBack: () -> Unit = {
        currentPage = when (currentPage) {
            SettingsSubPage.TELEGRAM_BINDINGS -> SettingsSubPage.TELEGRAM
            SettingsSubPage.LOGS -> SettingsSubPage.DATA
            else -> SettingsSubPage.HUB
        }
    }
    BackHandler(enabled = currentPage != SettingsSubPage.HUB, onBack = navigateBack)

    when (currentPage) {
        SettingsSubPage.HUB -> {
            val profileSummary = listOfNotNull(
                state.profile.fullName.takeIf { it.isNotBlank() },
                state.profile.groupCode.takeIf { it.isNotBlank() },
                state.profile.termEndEpochDay?.let { "до ${formatEpochDayRu(it)}" },
            ).joinToString(" · ").ifBlank { "ФИО, группа и конец семестра" }

            val activeBalance = state.balanceByProvider[activeProvider] as? ProviderBalanceState.Available
            val aiSummary = "${activeProvider.displayName} · ${state.config.activeModel()}"
            val tgFolder = state.telegramConfig.selectedFolderTitle.takeIf { it.isNotBlank() }
            val tgSummary = if (tgFolder != null) {
                "Папка «$tgFolder» · ${state.telegramStatus.step.labelRu}"
            } else {
                state.telegramStatus.step.labelRu
            }
            val errCount = state.diagnosticLogs.count { it.level == DiagnosticLevel.ERROR }
            val diagSummary = when {
                errCount > 0 -> "Ошибок в журнале: $errCount"
                state.config.autoBackgroundSheetSync -> "Фоновый синк · логов: ${state.diagnosticLogs.size}"
                else -> "Бэкапы и журнал (${state.diagnosticLogs.size})"
            }
            val upd = state.latestUpdateInfo
            val curVer = state.appVersionName.ifBlank { "0.8.0-delta" }
            val updSummary = when {
                upd == null -> "v$curVer · проверить"
                upd.isUpdateAvailable -> "Доступно обновление (сейчас v$curVer)"
                else -> "v$curVer · актуальная"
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
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "hub_profile") {
                        SettingsGroupCard {
                            SettingsNavRow(
                                title = "Профиль и семестр",
                                subtitle = profileSummary,
                                icon = Icons.Outlined.Person,
                                iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                onClick = { currentPage = SettingsSubPage.PROFILE },
                            )
                        }
                    }

                    item(key = "hub_integrations") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Интеграции и ИИ")
                            SettingsGroupCard {
                                SettingsNavRow(
                                    title = "ИИ и модель",
                                    subtitle = aiSummary,
                                    badgeText = activeBalance?.formattedBalance,
                                    icon = Icons.Outlined.AutoAwesome,
                                    iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    onClick = { currentPage = SettingsSubPage.AI },
                                )
                                SettingsDivider(startIndent = 66.dp)
                                SettingsNavRow(
                                    title = "Telegram",
                                    subtitle = tgSummary,
                                    icon = Icons.Outlined.Forum,
                                    iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    onClick = { currentPage = SettingsSubPage.TELEGRAM },
                                )
                                SettingsDivider(startIndent = 66.dp)
                                SettingsNavRow(
                                    title = "Уведомления",
                                    subtitle = if (!hasNotifPerm) "Нужно разрешение системы" else "Дедлайны и тихий дайджест",
                                    badgeText = when {
                                        !hasNotifPerm -> "Нет доступа"
                                        state.config.notificationsEnabled -> "Вкл"
                                        else -> "Выкл"
                                    },
                                    badgeIsWarning = !hasNotifPerm,
                                    icon = Icons.Outlined.Notifications,
                                    iconContainerColor = if (!hasNotifPerm) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    iconContentColor = if (!hasNotifPerm) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    onClick = { currentPage = SettingsSubPage.NOTIFICATIONS },
                                )
                            }
                        }
                    }

                    item(key = "hub_system") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Данные и система")
                            SettingsGroupCard {
                                SettingsNavRow(
                                    title = "Данные и диагностика",
                                    subtitle = diagSummary,
                                    subtitleColor = if (errCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    icon = Icons.Outlined.Tune,
                                    iconContainerColor = if (errCount > 0) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    iconContentColor = if (errCount > 0) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    onClick = { currentPage = SettingsSubPage.DATA },
                                )
                                SettingsDivider(startIndent = 66.dp)
                                SettingsNavRow(
                                    title = "Обновления",
                                    subtitle = updSummary,
                                    badgeText = if (upd?.isUpdateAvailable == true) "v${upd.latestVersion}" else null,
                                    icon = Icons.Outlined.SystemUpdate,
                                    iconContainerColor = if (upd?.isUpdateAvailable == true) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    iconContentColor = if (upd?.isUpdateAvailable == true) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    trailing = if (state.isCheckingUpdate) {
                                        {
                                            CircularProgressIndicator(
                                                modifier = Modifier
                                                    .padding(end = 4.dp)
                                                    .size(18.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        if (upd?.isUpdateAvailable == true) {
                                            showUpdateDialog = true
                                        } else {
                                            viewModel.checkForAppUpdate()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        SettingsSubPage.PROFILE -> {
            SettingsProfileSubScreen(
                fullName = fullName,
                groupCode = groupCode,
                globalNotes = globalNotes,
                termEndEpochDay = termEndEpochDay,
                anonymizeCloud = anonymizeCloud,
                snackbar = snackbar,
                onBack = navigateBack,
                onFullNameChange = { fullName = it },
                onGroupCodeChange = { groupCode = it },
                onGlobalNotesChange = { globalNotes = it },
                onPickTermEnd = { showTermDatePicker = true },
                onClearTermEnd = {
                    termEndEpochDay = null
                    persistProfile(termDay = null, silent = false)
                },
                onAnonymizeChange = { anonymizeCloud = it },
            )
        }

        SettingsSubPage.AI -> {
            SettingsAiSubScreen(
                state = state,
                apiKeyInput = apiKeyInput,
                customBaseUrl = customBaseUrl,
                modelInput = modelInput,
                initialOpenModelPicker = dbgSet?.openModelPickerSheet == true,
                snackbar = snackbar,
                onBack = navigateBack,
                onSelectProvider = { p ->
                    viewModel.saveConfig(state.config.copy(activeProvider = p))
                },
                onApiKeyChange = { apiKeyInput = it },
                onCommitApiKey = {
                    val trimmed = apiKeyInput.trim()
                    if (trimmed.isNotEmpty()) {
                        viewModel.saveApiKey(activeProvider, trimmed, silent = false)
                        apiKeyInput = ""
                    }
                },
                onCustomBaseUrlChange = { customBaseUrl = it },
                onModelChange = { m ->
                    modelInput = m
                    val updated = state.config.selectedModelByProvider.toMutableMap()
                    updated[activeProvider] = m
                    viewModel.saveConfig(state.config.copy(selectedModelByProvider = updated))
                },
                onFetchModels = viewModel::fetchModels,
                onRefreshBalance = viewModel::refreshBalance,
                onPingAiCore = viewModel::runAiCorePing,
                onRefreshAiCore = viewModel::refreshAiCore,
                onDownloadAiCore = viewModel::downloadAiCore,
                onToggleAutoApply = viewModel::setTelegramAutoApply,
            )
        }

        SettingsSubPage.TELEGRAM -> {
            SettingsTelegramSubScreen(
                state = state,
                snackbar = snackbar,
                onBack = navigateBack,
                onConnect = viewModel::connectTelegram,
                onSubmitPhone = viewModel::submitTelegramPhone,
                onRequestQr = viewModel::requestTelegramQrLogin,
                onResendCode = viewModel::resendTelegramCode,
                onSubmitCode = viewModel::submitTelegramCode,
                onSubmitPassword = viewModel::submitTelegramPassword,
                onSelectFolder = viewModel::selectTelegramFolder,
                onUpdateLookbackDays = viewModel::updateTelegramLookbackDays,
                onRefreshFolders = viewModel::refreshTelegramFolders,
                onOpenBindings = {
                    if (state.telegramStatus.streams.isEmpty() && state.telegramConfig.cachedStreams.isEmpty()) {
                        viewModel.refreshTelegramStreams()
                    }
                    currentPage = SettingsSubPage.TELEGRAM_BINDINGS
                },
                onSyncNow = { viewModel.syncTelegramNow(resetWatermarks = false) },
                onRescanLookback = { viewModel.syncTelegramNow(resetWatermarks = true) },
                onDisconnect = viewModel::disconnectTelegram,
                onNotify = viewModel::notifyMessage,
            )
        }

        SettingsSubPage.TELEGRAM_BINDINGS -> {
            val streams = state.telegramStatus.streams.ifEmpty { state.telegramConfig.cachedStreams }
            SettingsTelegramBindingsSubScreen(
                streams = streams,
                subjects = state.subjects,
                bindings = state.telegramConfig.chatSubjectBindings,
                isBusy = state.isTelegramBusy,
                initialEditingStreamKey = dbgSet?.openTelegramStreamPickerKey,
                snackbar = snackbar,
                onBack = navigateBack,
                onRefreshStreams = viewModel::refreshTelegramStreams,
                onAutoBind = viewModel::autoBindTelegramStreams,
                onBind = viewModel::setTelegramStreamBinding,
            )
        }

        SettingsSubPage.NOTIFICATIONS -> {
            SettingsNotificationsSubScreen(
                hasNotifPerm = hasNotifPerm,
                notificationsEnabled = state.config.notificationsEnabled,
                deadlineRemindersEnabled = state.config.deadlineRemindersEnabled,
                telegramDigestEnabled = state.config.telegramDigestNotificationsEnabled,
                snackbar = snackbar,
                onBack = navigateBack,
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onToggleAll = { enabled ->
                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.saveConfig(state.config.copy(notificationsEnabled = enabled))
                },
                onToggleDeadlines = { enabled ->
                    viewModel.saveConfig(state.config.copy(deadlineRemindersEnabled = enabled))
                },
                onToggleDigest = { enabled ->
                    viewModel.saveConfig(state.config.copy(telegramDigestNotificationsEnabled = enabled))
                },
            )
        }

        SettingsSubPage.DATA -> {
            SettingsDataSubScreen(
                autoBackgroundSync = state.config.autoBackgroundSheetSync,
                syncOnlyOnWifi = state.config.syncOnlyOnWifi,
                logsCount = state.diagnosticLogs.size,
                errorCount = state.diagnosticLogs.count { it.level == DiagnosticLevel.ERROR },
                snackbar = snackbar,
                onBack = navigateBack,
                onToggleBackgroundSync = { enabled ->
                    viewModel.saveConfig(state.config.copy(autoBackgroundSheetSync = enabled))
                },
                onToggleWifiOnly = { enabled ->
                    viewModel.saveConfig(state.config.copy(syncOnlyOnWifi = enabled))
                },
                onOpenReport = { showReportDialog = true },
                onExportMarkdownBackup = { exportMdLauncher.launch("omniterm-courses.md") },
                onExportJsonBackup = { exportJsonLauncher.launch("omniterm-backup.json") },
                onImportJsonBackup = { importJsonLauncher.launch(arrayOf("application/json")) },
                onOpenLogs = { currentPage = SettingsSubPage.LOGS },
            )
        }

        SettingsSubPage.LOGS -> {
            SettingsLogsSubScreen(
                logs = state.diagnosticLogs,
                snackbar = snackbar,
                onBack = navigateBack,
                onClear = viewModel::clearLogs,
                onNotify = viewModel::notifyMessage,
            )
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
                persistProfile(termDay = it, silent = false)
                showTermDatePicker = false
            },
            onClear = {
                termEndEpochDay = null
                persistProfile(termDay = null, silent = false)
                showTermDatePicker = false
            },
            onDismiss = { showTermDatePicker = false },
        )
    }

    val updInfo = state.latestUpdateInfo
    if (showUpdateDialog && updInfo != null && updInfo.isUpdateAvailable) {
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Доступна v${updInfo.latestVersion}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Сейчас установлена v${updInfo.currentVersion}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (updInfo.releaseNotes.isNotBlank()) {
                        Text(
                            text = updInfo.releaseNotes.take(360),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUpdateDialog = false
                        val targetUrl = updInfo.apkDownloadUrl ?: updInfo.releasePageUrl
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                        }
                    },
                ) {
                    Text("Скачать", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateDialog = false }) {
                    Text("Закрыть", maxLines = 1, softWrap = false)
                }
            },
        )
    }
}
