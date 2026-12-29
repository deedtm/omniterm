package io.github.deedtm.omniterm.presentation.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.designsystem.components.ExpressiveSegmentedTabs
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    val rawState by viewModel.state.collectAsStateWithLifecycle()
    val debugOverrides by io.github.deedtm.omniterm.presentation.debug.DebugUiPreviewBridge.overrides.collectAsStateWithLifecycle()
    val dbg = debugOverrides?.onboardingPreview
    val state = if (dbg == null) {
        rawState
    } else {
        rawState.copy(
            step = dbg.step,
            fullName = dbg.fullName ?: rawState.fullName,
            groupCode = dbg.groupCode ?: rawState.groupCode,
            scheduleUrl = dbg.scheduleUrl ?: rawState.scheduleUrl,
            isImportingSchedule = dbg.isImportingSchedule ?: rawState.isImportingSchedule,
            importMessage = dbg.importMessage ?: rawState.importMessage,
            importedSubjectNames = dbg.importedSubjectNames ?: rawState.importedSubjectNames,
            aiCoreStatus = dbg.aiCoreStatus ?: rawState.aiCoreStatus,
            downloadProgressBytes = dbg.downloadProgressBytes ?: rawState.downloadProgressBytes,
            selectedProvider = dbg.selectedProvider ?: rawState.selectedProvider,
        )
    }

    Scaffold(
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.step == 0) {
                        Button(
                            onClick = viewModel::nextStep,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Далее", maxLines = 1, softWrap = false)
                        }
                    } else {
                        OutlinedButton(
                            onClick = viewModel::previousStep,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Назад", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = { viewModel.finishOnboarding(onFinished) },
                            modifier = Modifier.weight(1.4f),
                        ) {
                            Text("Готово", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "OmniTerm · Шаг ${state.step + 1}/2",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = { viewModel.finishOnboarding(onFinished) }) {
                    Text("Пропустить", maxLines = 1, softWrap = false)
                }
            }

            LinearProgressIndicator(
                progress = { (state.step + 1) / 2f },
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.step == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Профиль и курсы", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "ФИО и группа нужны для поиска тебя в таблицах и сравнения с группой.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Профиль")
                    SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                        OutlinedTextField(
                            value = state.fullName,
                            onValueChange = { viewModel.updateIdentity(it, state.groupCode) },
                            label = { Text("ФИО") },
                            placeholder = { Text("Иванов Иван") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.groupCode,
                            onValueChange = { viewModel.updateIdentity(state.fullName, it) },
                            label = { Text("Группа") },
                            placeholder = { Text("АБ-101") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSectionLabel("Расписание (необяз.)")
                    SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 10.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.scheduleUrl,
                                onValueChange = viewModel::updateScheduleUrl,
                                label = { Text("Ссылка на расписание") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.scheduleUrl.isNotBlank()) {
                                FilledTonalButton(
                                    onClick = viewModel::importFromSchedule,
                                    enabled = !state.isImportingSchedule,
                                    shape = CircleShape,
                                ) {
                                    if (state.isImportingSchedule) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text("Импорт", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                        state.importMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        if (state.importedSubjectNames.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                state.importedSubjectNames.forEach { name ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = name,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Выбор нейросети", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "ИИ нужен для вбросов, Telegram и плана.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val aiCoreUnavailable = state.aiCoreStatus is LlmAvailability.Unavailable
                val providers = buildList {
                    if (!aiCoreUnavailable) add(ProviderType.AICORE_LOCAL to "AICore")
                    add(ProviderType.DEEPSEEK to "DeepSeek")
                    add(ProviderType.CUSTOM_OPENAI to "Свой API")
                }
                val selectedIdx = providers.indexOfFirst { it.first == state.selectedProvider }.coerceAtLeast(0)
                ExpressiveSegmentedTabs(
                    tabs = providers.map { it.second },
                    selectedIndex = selectedIdx,
                    onSelect = { idx -> viewModel.selectProvider(providers[idx].first) },
                )

                if (!aiCoreUnavailable && state.selectedProvider == ProviderType.AICORE_LOCAL) {
                    SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 10.dp) {
                        Text("AICore (офлайн)", style = MaterialTheme.typography.titleMedium)
                        val statusText = when (val s = state.aiCoreStatus) {
                            LlmAvailability.Available -> "Готово к работе"
                            LlmAvailability.NeedsDownload -> "Нужно скачать модель"
                            LlmAvailability.Downloading -> "Загрузка..."
                            LlmAvailability.MissingApiKey -> ""
                            is LlmAvailability.Unavailable -> s.reason
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val dlBytes = state.downloadProgressBytes
                        if (state.aiCoreStatus is LlmAvailability.NeedsDownload && dlBytes == null) {
                            FilledTonalButton(onClick = viewModel::downloadAiCore) {
                                Text("Скачать", maxLines = 1, softWrap = false)
                            }
                        } else if (dlBytes != null) {
                            Text(
                                text = "${dlBytes / (1024 * 1024)} МБ",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                if (!state.selectedProvider.isLocal) {
                    SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                        if (state.selectedProvider == ProviderType.CUSTOM_OPENAI) {
                            OutlinedTextField(
                                value = state.customBaseUrl,
                                onValueChange = viewModel::updateCustomBaseUrl,
                                label = { Text("Адрес API (Base URL)") },
                                placeholder = { Text("https://api.example.com/v1") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        OutlinedTextField(
                            value = state.cloudApiKey,
                            onValueChange = viewModel::updateCloudApiKey,
                            label = { Text("API-ключ") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
