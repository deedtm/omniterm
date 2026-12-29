package io.github.deedtm.omniterm.presentation.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.designsystem.components.ExpressiveSegmentedTabs
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.presentation.components.OmniEditorSheet
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsNavRow
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsAiSubScreen(
    state: SettingsUiState,
    apiKeyInput: String,
    customBaseUrl: String,
    modelInput: String,
    initialOpenModelPicker: Boolean = false,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSelectProvider: (ProviderType) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onCommitApiKey: () -> Unit,
    onCustomBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onFetchModels: (ProviderType) -> Unit,
    onRefreshBalance: (ProviderType) -> Unit,
    onPingAiCore: () -> Unit,
    onRefreshAiCore: () -> Unit,
    onDownloadAiCore: () -> Unit,
    onToggleAutoApply: (Boolean) -> Unit,
) {
    val activeProvider = state.config.activeProvider
    val aiCoreUnavailable = state.aiCoreStatus is LlmAvailability.Unavailable
    val providers = buildList {
        if (!aiCoreUnavailable || activeProvider == ProviderType.AICORE_LOCAL) {
            add(ProviderType.AICORE_LOCAL to "AICore")
        }
        add(ProviderType.DEEPSEEK to "DeepSeek")
        add(ProviderType.CUSTOM_OPENAI to "Свой API")
    }
    val selectedIdx = providers.indexOfFirst { it.first == activeProvider }.coerceAtLeast(0)
    var showModelSheet by remember(initialOpenModelPicker) { mutableStateOf(initialOpenModelPicker) }

    val totalTokens = state.tokenUsage.sumOf { it.promptTokens + it.completionTokens }
    val totalUsd = state.tokenUsage.sumOf { it.estimatedCostUsd }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("ИИ и модель", style = MaterialTheme.typography.headlineSmall) },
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
            item(key = "provider_tabs") {
                ExpressiveSegmentedTabs(
                    tabs = providers.map { it.second },
                    selectedIndex = selectedIdx,
                    onSelect = { idx ->
                        providers.getOrNull(idx)?.first?.let(onSelectProvider)
                    },
                )
            }

            if (activeProvider == ProviderType.AICORE_LOCAL) {
                item(key = "aicore_card") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel("Локальная модель")
                        SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Pixel AICore (Gemini Nano)", style = MaterialTheme.typography.titleSmall)
                                IconButton(onClick = onRefreshAiCore, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Обновить статус", modifier = Modifier.size(20.dp))
                                }
                            }
                            val dlBytes = state.aiCoreDownloadBytes
                            when (val s = state.aiCoreStatus) {
                                LlmAvailability.Downloading -> {
                                    val sizePart = dlBytes?.let { " · ${it / (1024 * 1024)} МБ" }.orEmpty()
                                    Text(
                                        text = "Загрузка модели$sizePart",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                LlmAvailability.NeedsDownload -> {
                                    Text(
                                        text = "Нужно скачать модель на устройство.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (dlBytes != null) {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    } else {
                                        Button(
                                            onClick = onDownloadAiCore,
                                            shape = CircleShape,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text("Скачать модель", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                LlmAvailability.Available -> {
                                    Text(
                                        text = "Готово к работе офлайн",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    state.pingStatus?.let { ping ->
                                        Text(
                                            text = ping,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (ping.startsWith("Ошибка")) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = onPingAiCore,
                                        enabled = !state.isPingingAiCore && !state.isAiBusy,
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (state.isPingingAiCore) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Text("Проверить работу", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                is LlmAvailability.Unavailable -> {
                                    Text(
                                        text = s.reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LlmAvailability.MissingApiKey -> Unit
                            }
                        }
                    }
                }
            } else {
                val masked = state.maskedKeys[activeProvider].orEmpty()
                val balanceState = state.balanceByProvider[activeProvider] ?: ProviderBalanceState.Idle
                val showBalanceRow = masked.isNotBlank() &&
                    balanceState !is ProviderBalanceState.MissingKey &&
                    balanceState !is ProviderBalanceState.Unsupported &&
                    balanceState !is ProviderBalanceState.Idle

                item(key = "cloud_connection") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel("Подключение")
                        SettingsGroupCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (activeProvider == ProviderType.CUSTOM_OPENAI) {
                                    OutlinedTextField(
                                        value = customBaseUrl,
                                        onValueChange = onCustomBaseUrlChange,
                                        label = { Text("Base URL (/v1)") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                OutlinedTextField(
                                    value = apiKeyInput,
                                    onValueChange = onApiKeyChange,
                                    label = { Text("API-ключ") },
                                    supportingText = if (masked.isNotBlank()) {
                                        { Text("Сохранён: $masked · введи новый для замены") }
                                    } else {
                                        null
                                    },
                                    trailingIcon = if (apiKeyInput.trim().length >= 6) {
                                        {
                                            IconButton(onClick = onCommitApiKey) {
                                                Icon(Icons.Outlined.Check, contentDescription = "Сохранить ключ")
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            if (showBalanceRow) {
                                SettingsDivider()
                                InlineAccountBalanceRow(
                                    balanceState = balanceState,
                                    onRefresh = { onRefreshBalance(activeProvider) },
                                )
                            }
                        }
                    }
                }

                item(key = "cloud_model") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsSectionLabel("Модель")
                        SettingsGroupCard {
                            SettingsNavRow(
                                title = "Активная модель",
                                subtitle = modelInput.ifBlank { state.config.activeModel().ifBlank { "Не выбрана" } },
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onFetchModels(activeProvider) },
                                            enabled = !state.isFetchingModels,
                                        ) {
                                            if (state.isFetchingModels) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Outlined.Refresh, contentDescription = "Загрузить список моделей", modifier = Modifier.size(20.dp))
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                                onClick = { showModelSheet = true },
                            )
                        }
                    }
                }
            }

            item(key = "ai_behavior") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel(if (activeProvider.isLocal) "Автоматизация" else "Автоматизация и расход")
                    SettingsGroupCard {
                        SettingsSwitchRow(
                            title = "Автоприменение обновлений ИИ",
                            subtitle = "Вбросы и новости из Telegram применяются сразу",
                            checked = state.telegramConfig.autoApplyUpdates,
                            onCheckedChange = onToggleAutoApply,
                        )
                        if (!activeProvider.isLocal) {
                            SettingsDivider()
                            SettingsNavRow(
                                title = "Расход за всё время",
                                subtitle = "${state.tokenUsage.size} запр. · $totalTokens ток. · ${String.format(Locale.US, "$%.4f", totalUsd)}",
                                showChevron = false,
                            )
                        }
                    }
                    if (!activeProvider.isLocal) {
                        Text(
                            text = "Ключи хранятся локально и защищены системой.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (showModelSheet && !activeProvider.isLocal) {
        val availableModels = (state.fetchedModels + activeProvider.defaultModels).distinct()
        var manualModel by remember(modelInput) { mutableStateOf(modelInput) }
        OmniEditorSheet(
            title = "Выбор модели",
            subtitle = activeProvider.displayName,
            trailingHeaderAction = {
                IconButton(
                    onClick = { onFetchModels(activeProvider) },
                    enabled = !state.isFetchingModels,
                ) {
                    if (state.isFetchingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Обновить список")
                    }
                }
            },
            onDismiss = { showModelSheet = false },
            confirmLabel = "Применить",
            confirmEnabled = manualModel.isNotBlank(),
            onConfirm = {
                onModelChange(manualModel.trim())
                showModelSheet = false
            },
        ) {
            if (availableModels.isNotEmpty()) {
                SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    availableModels.forEachIndexed { idx, m ->
                        if (idx > 0) SettingsDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    manualModel = m
                                    onModelChange(m)
                                    showModelSheet = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(
                                selected = manualModel == m,
                                onClick = {
                                    manualModel = m
                                    onModelChange(m)
                                    showModelSheet = false
                                },
                            )
                            Text(
                                text = m,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = manualModel,
                onValueChange = { manualModel = it },
                label = { Text("Свой ID модели") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun InlineAccountBalanceRow(
    balanceState: ProviderBalanceState,
    onRefresh: () -> Unit,
) {
    val isLoading = balanceState is ProviderBalanceState.Loading
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Баланс аккаунта",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (balanceState) {
                ProviderBalanceState.Loading -> Text(
                    text = "Обновление...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                is ProviderBalanceState.Error -> Text(
                    text = balanceState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                else -> Unit
            }
        }
        IconButton(onClick = onRefresh, enabled = !isLoading) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.Refresh, contentDescription = "Обновить баланс", modifier = Modifier.size(20.dp))
            }
        }
    }
}
