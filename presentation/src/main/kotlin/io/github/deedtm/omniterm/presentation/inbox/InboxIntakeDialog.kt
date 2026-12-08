package io.github.deedtm.omniterm.presentation.inbox

import android.Manifest
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.ProviderType
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InboxIntakeDialog(
    initialText: String,
    initialAttachments: List<InboxAttachment> = emptyList(),
    hintTitle: String? = null,
    startVoiceOnOpen: Boolean = false,
    autoApply: Boolean,
    isParsing: Boolean,
    parseError: String?,
    parseResult: InboxParseResult?,
    onParseWithAi: (rawText: String, attachments: List<InboxAttachment>, provider: ProviderType?, modelId: String?) -> Unit,
    onApplyProposals: (proposals: List<InboxProposal>, refreshAiPriorities: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var rawText by remember(initialText) { mutableStateOf(initialText) }
    var attachments by remember(initialAttachments) { mutableStateOf(initialAttachments) }
    var visibleProposals by remember(parseResult) { mutableStateOf(parseResult?.proposals.orEmpty()) }
    var voiceStatusHint by remember { mutableStateOf<String?>(null) }
    var livePartialSpeech by remember { mutableStateOf("") }
    var isDictatingSpeech by remember { mutableStateOf(false) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    val voiceRecorder = remember { VoiceInboxRecorder(context) }
    val speechDictator = remember(context) {
        ContinuousVoiceDictator(
            context = context,
            onPartialText = { livePartialSpeech = it },
            onCommittedSegment = { segment ->
                rawText = if (rawText.isBlank()) segment else "$rawText $segment"
            },
            onStopped = { err ->
                isDictatingSpeech = false
                livePartialSpeech = ""
                if (!err.isNullOrBlank()) voiceStatusHint = err
            },
        )
    }
    val isVoiceActive = isDictatingSpeech || isRecordingAudio

    DisposableEffect(Unit) {
        onDispose {
            speechDictator.stop()
            voiceRecorder.cancel()
        }
    }

    LaunchedEffect(isVoiceActive) {
        if (isVoiceActive) {
            recordingSeconds = 0
            while (isVoiceActive) {
                delay(1_000L)
                recordingSeconds++
            }
        }
    }

    fun startVoiceWithPermissionGranted() {
        voiceStatusHint = null
        if (speechDictator.isAvailable() && speechDictator.start()) {
            isDictatingSpeech = true
        } else {
            val started = voiceRecorder.start()
            if (started.isSuccess) {
                isRecordingAudio = true
            } else {
                voiceStatusHint = started.exceptionOrNull()?.message ?: "Не удалось включить микрофон"
            }
        }
    }

    fun stopActiveVoice() {
        if (isDictatingSpeech) {
            isDictatingSpeech = false
            speechDictator.stop()
            livePartialSpeech = ""
            return
        }
        if (isRecordingAudio) {
            isRecordingAudio = false
            val file = voiceRecorder.stopAndSaveWav()
            if (file != null) {
                val clip = InboxAttachment(
                    uriString = Uri.fromFile(file).toString(),
                    displayName = "Голосовое (${recordingSeconds.coerceAtLeast(1)}с).wav",
                    mimeType = "audio/wav",
                )
                attachments = (attachments + clip).distinctBy { it.uriString }.take(4)
                voiceStatusHint = "Голосовое прикреплено — отправь ИИ"
            } else {
                voiceStatusHint = "Запись слишком короткая"
            }
        }
    }

    val recordPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceWithPermissionGranted()
        } else {
            voiceStatusHint = "Разрешите микрофон для голосового вброса"
        }
    }

    fun triggerVoiceCapture() {
        if (isVoiceActive) {
            stopActiveVoice()
            return
        }
        if (voiceRecorder.hasRecordPermission()) {
            startVoiceWithPermissionGranted()
        } else {
            recordPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(startVoiceOnOpen) {
        if (startVoiceOnOpen && parseResult == null) {
            triggerVoiceCapture()
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val added = uris.map { uri ->
                val mime = context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
                val name = resolveUriDisplayName(context, uri)
                    ?: when {
                        mime.startsWith("image/") -> "image.jpg"
                        mime.startsWith("audio/") -> "voice.ogg"
                        else -> "file"
                    }
                InboxAttachment(uriString = uri.toString(), displayName = name, mimeType = mime)
            }
            attachments = (attachments + added).distinctBy { it.uriString }.take(4)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isParsing && !isVoiceActive) onDismiss() },
        shape = RoundedCornerShape(30.dp),
        title = {
            Text(
                text = when {
                    parseResult != null -> "Обновления от ИИ"
                    !hintTitle.isNullOrBlank() -> hintTitle
                    else -> "Вброс"
                },
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (parseResult == null) {
                    Text(
                        text = if (autoApply) {
                            "Надиктуй голосом, скинь ссылку (расписание/сайт/таблицу), скрин или файл (.ics/.html/.xlsx/PDF/аудио) — ИИ сам настроит предметы, подключит источники и обновит план."
                        } else {
                            "Надиктуй голосом, скинь ссылку, фото или файл — ИИ предложит изменения предметов и обновления."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        label = { Text("Команда, ссылка, голос или новость") },
                        placeholder = { Text("Например: импортируй расписание https://...; по матану экзамен 20 июня, цель 5; сдал ДЗ-4...") },
                        minLines = 3,
                        maxLines = 7,
                        enabled = !isParsing,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isVoiceActive) {
                            val secText = String.format(Locale.US, "%02d:%02d", recordingSeconds / 60, recordingSeconds % 60)
                            Button(
                                onClick = { stopActiveVoice() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Стоп · $secText", maxLines = 1, softWrap = false)
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { triggerVoiceCapture() },
                                enabled = !isParsing,
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Голос", maxLines = 1, softWrap = false)
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                filePicker.launch(
                                    arrayOf(
                                        "image/*",
                                        "audio/*",
                                        "application/pdf",
                                        "text/calendar",
                                        "text/html",
                                        "text/csv",
                                        "text/plain",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    ),
                                )
                            },
                            enabled = !isParsing && !isVoiceActive && attachments.size < 4,
                            shape = CircleShape,
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (attachments.isEmpty()) "Фото / файл" else "Файл (${attachments.size}/4)",
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    if (isDictatingSpeech) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (livePartialSpeech.isNotBlank()) {
                                    "Слушаю: $livePartialSpeech"
                                } else {
                                    "Слушаю... можно делать паузы, нажми «Стоп», когда закончишь."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    if (!voiceStatusHint.isNullOrBlank()) {
                        Text(
                            text = voiceStatusHint!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    if (attachments.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            attachments.forEach { att ->
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        if (!isParsing) attachments = attachments.filterNot { it.uriString == att.uriString }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when {
                                                att.isImage -> Icons.Outlined.Image
                                                att.isAudio -> Icons.Outlined.Mic
                                                else -> Icons.Outlined.AttachFile
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(Icons.Outlined.Close, contentDescription = "Убрать", modifier = Modifier.size(14.dp))
                                    },
                                    label = {
                                        Text(
                                            text = att.displayName,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    if (!parseError.isNullOrBlank()) {
                        Text(
                            text = parseError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (isParsing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = if (autoApply) "Разбираю и применяю..." else "Читаю вложения и разбираю...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } else {
                    if (parseResult.summary.isNotBlank()) {
                        Text(
                            text = parseResult.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (parseResult.oneOffSheets.isNotEmpty()) {
                        parseResult.oneOffSheets.forEach { sheet ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Таблица: ${sheet.tabName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = sheet.compactSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (visibleProposals.isEmpty()) {
                        Text(
                            text = "Конкретных обновлений не найдено.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        visibleProposals.forEachIndexed { idx, prop ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "${prop.subjectName} · ${prop.type.labelRu}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = prop.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val extra = buildList {
                                            if (prop.type == InboxActionType.ADD_INFO_NOTE) {
                                                add(prop.infoCategory.labelRu)
                                                if (prop.sourceLabel.isNotBlank()) add(prop.sourceLabel)
                                            }
                                            if (prop.detail.isNotBlank()) add(prop.detail)
                                            prop.dueIsoDate?.let { add("срок: $it") }
                                            prop.examIsoDate?.let { add("экз: $it") }
                                            prop.temperature?.let { add("статус: ${it.labelRu}") }
                                            prop.metricDelta?.let { d -> add("Δ ${if (d >= 0) "+" else ""}$d") }
                                        }.joinToString(" · ")
                                        if (extra.isNotBlank()) {
                                            Text(
                                                text = extra,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            visibleProposals = visibleProposals.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Убрать",
                                            modifier = Modifier.size(16.dp),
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
            if (parseResult == null) {
                val effectiveText = listOf(rawText.trim(), livePartialSpeech.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                Button(
                    onClick = {
                        if (isVoiceActive) stopActiveVoice()
                        onParseWithAi(effectiveText, attachments, null, null)
                    },
                    enabled = !isParsing && !isRecordingAudio && (effectiveText.isNotBlank() || attachments.isNotEmpty()),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (autoApply) "Отправить ИИ" else "Разобрать ИИ", maxLines = 1, softWrap = false)
                }
            } else {
                Button(
                    onClick = { onApplyProposals(visibleProposals, true) },
                    enabled = visibleProposals.isNotEmpty(),
                    shape = CircleShape,
                ) {
                    Text("Применить всё", maxLines = 1, softWrap = false)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isParsing) {
                Text("Закрыть", maxLines = 1, softWrap = false)
            }
        },
    )
}

private fun resolveUriDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}
