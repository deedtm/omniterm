package io.github.deedtm.omniterm.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.text.ExamDateParser
import io.github.deedtm.omniterm.core.text.ExamSubjectCandidate
import io.github.deedtm.omniterm.domain.model.Subject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val ruDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

fun epochDayToUtcMillis(epochDay: Long): Long =
    LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun utcMillisToEpochDay(utcMillis: Long): Long =
    Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()

fun formatEpochDayRu(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(ruDateFormatter)

fun formatEpochDayWithCountdown(epochDay: Long): String {
    val dateStr = formatEpochDayRu(epochDay)
    val delta = epochDay - LocalDate.now().toEpochDay()
    val suffix = when {
        delta == 0L -> "сегодня"
        delta > 0L -> "через ${delta} дн."
        else -> "${-delta} дн. назад"
    }
    return "$dateStr ($suffix)"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OmniDatePickerDialog(
    initialEpochDay: Long?,
    onDateSelected: (Long) -> Unit,
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
    title: String? = null,
) {
    val defaultDay = initialEpochDay ?: LocalDate.now().plusDays(14).toEpochDay()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = epochDayToUtcMillis(defaultDay),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        onDateSelected(utcMillisToEpochDay(millis))
                    } else {
                        onDismiss()
                    }
                },
            ) {
                Text("Выбрать", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onClear != null && initialEpochDay != null) {
                    TextButton(onClick = onClear) {
                        Text("Сбросить", maxLines = 1, softWrap = false)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Отмена", maxLines = 1, softWrap = false)
                }
            }
        },
    ) {
        DatePicker(
            state = pickerState,
            title = title?.let { label ->
                {
                    androidx.compose.material3.Text(
                        text = label,
                        modifier = androidx.compose.ui.Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                    )
                }
            },
        )
    }
}

/**
 * Allows assigning exam dates for all subjects in one place via interactive calendar list
 * OR by pasting free-form date lines parsed with [ExamDateParser].
 */
@Composable
fun BatchExamDatesDialog(
    subjects: List<Subject>,
    onDismiss: () -> Unit,
    onApply: (Map<String, Long?>) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val draftDates = remember(subjects) {
        mutableStateMapOf<String, Long?>().apply {
            subjects.forEach { put(it.id, it.examEpochDay) }
        }
    }
    var pickingForSubjectId by remember { mutableStateOf<String?>(null) }
    var rawText by remember { mutableStateOf("") }

    val candidates = remember(subjects) {
        subjects.map { ExamSubjectCandidate(id = it.id, name = it.name) }
    }
    val parsedLines = remember(rawText, candidates) {
        if (rawText.isBlank()) emptyList() else ExamDateParser.parseBatchLines(rawText, candidates)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Даты экзаменов") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(min = 280.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Список", maxLines = 1, softWrap = false) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Текстом", maxLines = 1, softWrap = false) },
                    )
                }

                if (selectedTab == 0) {
                    if (subjects.isEmpty()) {
                        Text(
                            text = "Сначала добавьте хотя бы один предмет.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(subjects, key = { it.id }) { subject ->
                                val examDay = draftDates[subject.id]
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = subject.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = examDay?.let(::formatEpochDayWithCountdown) ?: "Не задана",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (examDay != null) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { pickingForSubjectId = subject.id },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Event,
                                                contentDescription = null,
                                                modifier = Modifier.padding(end = 4.dp),
                                            )
                                            Text("Дата", maxLines = 1, softWrap = false)
                                        }
                                        if (examDay != null) {
                                            IconButton(onClick = { draftDates[subject.id] = null }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Close,
                                                    contentDescription = "Сбросить",
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "По одной строке: «Предмет — ДД.ММ» или «Предмет 18 января».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        label = { Text("Список экзаменов") },
                        placeholder = {
                            Text("Алгебра — 15.01\nДискретная математика 20 января\nПрограммирование: 25.01.2027")
                        },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (parsedLines.isNotEmpty()) {
                        HorizontalDivider()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 150.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(parsedLines) { entry ->
                                val ok = entry.subjectId != null && entry.date != null
                                val lineText = if (ok) {
                                    "${entry.subjectName} → ${formatEpochDayRu(entry.epochDay!!)}"
                                } else if (entry.date == null) {
                                    "Не распознана дата: ${entry.rawLine}"
                                } else {
                                    "Не найден предмет: ${entry.rawLine}"
                                }
                                Text(
                                    text = lineText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val result = if (selectedTab == 0) {
                        draftDates.toMap()
                    } else {
                        buildMap {
                            parsedLines.forEach { entry ->
                                val sid = entry.subjectId
                                val epochDay = entry.epochDay
                                if (sid != null && epochDay != null) {
                                    put(sid, epochDay)
                                }
                            }
                        }
                    }
                    onApply(result)
                },
                enabled = selectedTab == 0 || parsedLines.any { it.subjectId != null && it.date != null },
            ) {
                Text("Применить", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", maxLines = 1, softWrap = false)
            }
        },
    )

    val pickId = pickingForSubjectId
    if (pickId != null) {
        OmniDatePickerDialog(
            initialEpochDay = draftDates[pickId],
            onDateSelected = { epochDay ->
                draftDates[pickId] = epochDay
                pickingForSubjectId = null
            },
            onClear = {
                draftDates[pickId] = null
                pickingForSubjectId = null
            },
            onDismiss = { pickingForSubjectId = null },
        )
    }
}
