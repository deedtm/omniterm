package io.github.deedtm.omniterm.presentation.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.ProviderType
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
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
                Text("Профиль и предметы", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "ФИО и группа нужны для поиска вас в ведомостях и сравнения с группой.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                OutlinedTextField(
                    value = state.scheduleUrl,
                    onValueChange = viewModel::updateScheduleUrl,
                    label = { Text("Ссылка на расписание (опц.)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.scheduleUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = viewModel::importFromSchedule,
                        enabled = !state.isImportingSchedule,
                    ) {
                        if (state.isImportingSchedule) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Импорт", maxLines = 1, softWrap = false)
                        }
                    }
                }
                state.importMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                if (state.importedSubjectNames.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.importedSubjectNames.forEach { name ->
                            FilterChip(
                                selected = true,
                                onClick = {},
                                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = viewModel::nextStep,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Далее", maxLines = 1, softWrap = false)
                }
            } else {
                Text("Выбор нейросети", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Аналитика и приоритеты считаются локально. Нейросеть нужна только для текстового плана.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val aiCoreUnavailable = state.aiCoreStatus is LlmAvailability.Unavailable
                if (!aiCoreUnavailable) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("AICore (офлайн)", style = MaterialTheme.typography.titleMedium)
                            val statusText = when (val s = state.aiCoreStatus) {
                                LlmAvailability.Available -> "Готово к работе"
                                LlmAvailability.NeedsDownload -> "Требуется загрузка модели"
                                LlmAvailability.Downloading -> "Загрузка..."
                                LlmAvailability.MissingApiKey -> ""
                                is LlmAvailability.Unavailable -> s.reason
                            }
                            Text(statusText, style = MaterialTheme.typography.bodyMedium)
                            if (state.aiCoreStatus is LlmAvailability.NeedsDownload && state.downloadProgressBytes == null) {
                                OutlinedButton(onClick = viewModel::downloadAiCore) {
                                    Text("Скачать", maxLines = 1, softWrap = false)
                                }
                            } else if (state.downloadProgressBytes != null) {
                                Text("${(state.downloadProgressBytes ?: 0L) / (1024 * 1024)} МБ")
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                val providers = buildList {
                    if (!aiCoreUnavailable) add(ProviderType.AICORE_LOCAL to "AICore")
                    add(ProviderType.DEEPSEEK to "DeepSeek")
                    add(ProviderType.CUSTOM_OPENAI to "Custom")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    providers.forEach { (p, shortLabel) ->
                        FilterChip(
                            selected = state.selectedProvider == p,
                            onClick = { viewModel.selectProvider(p) },
                            label = { Text(shortLabel, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                if (aiCoreUnavailable) {
                    Text(
                        text = "Локальный Pixel AICore недоступен на этом устройстве",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!state.selectedProvider.isLocal) {
                    OutlinedTextField(
                        value = state.cloudApiKey,
                        onValueChange = viewModel::updateCloudApiKey,
                        label = { Text("API-ключ") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = viewModel::previousStep, modifier = Modifier.weight(1f)) {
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
    }
}
