package io.github.deedtm.omniterm.presentation.plan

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.designsystem.components.SectionHeader
import io.github.deedtm.omniterm.designsystem.components.TemperaturePill
import io.github.deedtm.omniterm.designsystem.components.TokenCostChip
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.presentation.settings.DiagnosticLogDialog
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(
    viewModel: PlanViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showLogDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("План", fontWeight = FontWeight.Bold) },
                actions = {
                    Button(
                        onClick = { viewModel.openPreFlight() },
                        enabled = !state.isAiBusy,
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        if (state.isGenerating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Сборка...", maxLines = 1, softWrap = false)
                        } else if (state.isAiBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Занято...", maxLines = 1, softWrap = false)
                        } else {
                            Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Собрать", maxLines = 1, softWrap = false)
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.lastError?.let { err ->
                item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    "Ошибка генерации",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { showLogDialog = true }) {
                                    Text("Открыть лог", maxLines = 1, softWrap = false)
                                }
                                TextButton(onClick = viewModel::clearError) {
                                    Text("Скрыть", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            val plan = state.latestPlan
            if (plan == null) {
                item {
                    EmptyStateCard(
                        title = "AI-план ещё не собран",
                        subtitle = "Нажмите «Собрать» — перед платным вызовом покажем оценку цены.",
                        actionLabel = "Собрать",
                        onAction = { viewModel.openPreFlight() },
                    )
                }
            } else {
                item {
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Резюме", style = MaterialTheme.typography.titleMedium)
                            Text(plan.executiveSummary, style = MaterialTheme.typography.bodyMedium)
                            TokenCostChip(
                                providerLabel = plan.providerId,
                                modelId = plan.modelId,
                                promptTokens = plan.promptTokens,
                                cachedPromptTokens = plan.cachedPromptTokens,
                                completionTokens = plan.completionTokens,
                                estimatedCostUsd = plan.estimatedCostUsd,
                            )
                        }
                    }
                }

                if (plan.allocations.isNotEmpty()) {
                    item { SectionHeader("Приоритет предметов") }
                    items(plan.allocations) { alloc ->
                        val temp = alloc.resolvedTemperature() ?: CourseTemperature.CALM
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "#${alloc.priorityRank} ${alloc.subjectName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    TemperaturePill(temperature = temp)
                                }
                                if (alloc.statusNote.isNotBlank()) {
                                    Text(alloc.statusNote, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                if (plan.prioritizedTasks.isNotEmpty()) {
                    item { SectionHeader("Следующие шаги") }
                    items(plan.prioritizedTasks) { task ->
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "${task.subjectName} · ${task.priority}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        task.dueHint.ifBlank { task.effort },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                                Text(task.taskTitle, style = MaterialTheme.typography.titleMedium)
                                if (task.rationale.isNotBlank()) {
                                    Text(
                                        task.rationale,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (plan.weakSpots.isNotEmpty() || plan.strongSpots.isNotEmpty()) {
                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (plan.weakSpots.isNotEmpty()) {
                                    Text("Слабые места", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                                    plan.weakSpots.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                                }
                                if (plan.strongSpots.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("Сильные стороны", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                                    plan.strongSpots.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                    }
                }

                if (plan.tacticalAdvice.isNotEmpty()) {
                    item {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Тактика", style = MaterialTheme.typography.titleMedium)
                                plan.tacticalAdvice.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }

                if (state.history.size > 1) {
                    item { SectionHeader("История (${state.history.size})") }
                    items(state.history.drop(1), key = { it.id }) { old ->
                        val dateText = remember(old.generatedAtEpochMs) {
                            SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(old.generatedAtEpochMs))
                        }
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("$dateText · ${old.modelId}", style = MaterialTheme.typography.labelMedium)
                                Text(old.executiveSummary, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showPreFlight && state.preview != null) {
        val preview = state.preview!!
        var forceRegenerate by remember(preview.dossierHash) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = viewModel::dismissPreFlight,
            title = { Text("Запрос к ИИ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${preview.provider.displayName} · ${preview.modelId.ifBlank { "по умолчанию" }}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Shield, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (preview.isAnonymized) "ФИО скрыто (TARGET_STUDENT)" else "На устройстве",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val costLabel = if (preview.provider.isLocal || preview.estimatedCostUsd <= 0.0) {
                        "0 ₽"
                    } else {
                        String.format(Locale.US, "~$%.4f", preview.estimatedCostUsd)
                    }
                    Text("Вход: ~${preview.estimatedPromptTokens} ток. ($costLabel)")
                    if (preview.isCacheHit) {
                        Text(
                            "Данные не изменились — ответ совпадает с прошлым.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = forceRegenerate, onCheckedChange = { forceRegenerate = it })
                            Text("Повторить принудительно")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.generatePlan(forceRegenerate = forceRegenerate) },
                    enabled = !preview.isCacheHit || forceRegenerate,
                ) {
                    Text("Запустить", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPreFlight) {
                    Text("Отмена", maxLines = 1, softWrap = false)
                }
            },
        )
    }

    if (showLogDialog) {
        DiagnosticLogDialog(
            logs = state.diagnosticLogs,
            onClear = viewModel::clearLogs,
            onDismiss = { showLogDialog = false },
        )
    }
}
