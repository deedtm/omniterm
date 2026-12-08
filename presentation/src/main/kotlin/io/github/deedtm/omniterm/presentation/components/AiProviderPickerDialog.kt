package io.github.deedtm.omniterm.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiProviderPickerDialog(
    title: String,
    config: LlmProviderConfig,
    anonymizeCloudPrompts: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (provider: ProviderType, modelId: String) -> Unit,
) {
    var selectedProvider by remember(config.activeProvider) {
        mutableStateOf(config.activeProvider)
    }
    var selectedModel by remember(config.activeProvider, config.selectedModelByProvider) {
        mutableStateOf(
            config.selectedModelByProvider[config.activeProvider]?.takeIf { it.isNotBlank() }
                ?: config.activeProvider.defaultModels.firstOrNull().orEmpty(),
        )
    }

    val providers = listOf(
        ProviderType.AICORE_LOCAL to "AICore",
        ProviderType.DEEPSEEK to "DeepSeek",
        ProviderType.CUSTOM_OPENAI to "Custom",
    )
    val availableModels = remember(selectedProvider, config.selectedModelByProvider) {
        val configured = config.selectedModelByProvider[selectedProvider]?.takeIf { it.isNotBlank() }
        (listOfNotNull(configured) + selectedProvider.defaultModels).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Провайдер", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    providers.forEach { (p, label) ->
                        FilterChip(
                            selected = selectedProvider == p,
                            onClick = {
                                selectedProvider = p
                                selectedModel = config.selectedModelByProvider[p]?.takeIf { it.isNotBlank() }
                                    ?: p.defaultModels.firstOrNull().orEmpty()
                            },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                        )
                    }
                }

                if (availableModels.isNotEmpty()) {
                    Text("Модель", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        availableModels.forEach { model ->
                            FilterChip(
                                selected = selectedModel == model,
                                onClick = { selectedModel = model },
                                label = {
                                    Text(
                                        text = model,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }

                if (selectedProvider == ProviderType.CUSTOM_OPENAI || availableModels.isEmpty()) {
                    OutlinedTextField(
                        value = selectedModel,
                        onValueChange = { selectedModel = it },
                        label = { Text("Идентификатор модели") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.width(6.dp))
                    val privacyText = when {
                        selectedProvider.isLocal -> "Локально на устройстве (0 ₽)"
                        anonymizeCloudPrompts -> "Облачный API · ФИО скрыто"
                        else -> "Облачный API"
                    }
                    Text(
                        text = privacyText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedProvider, selectedModel.trim()) },
                enabled = selectedProvider.isLocal || selectedModel.isNotBlank(),
            ) {
                Text("Запустить", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", maxLines = 1, softWrap = false)
            }
        },
    )
}
