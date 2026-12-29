package io.github.deedtm.omniterm.presentation.subjects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.deedtm.omniterm.designsystem.components.ExpressiveSegmentedTabs
import io.github.deedtm.omniterm.designsystem.components.SubjectIconCatalog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.PinnedCellRole
import io.github.deedtm.omniterm.domain.model.SheetCellRef
import io.github.deedtm.omniterm.domain.model.SheetColumnOption
import io.github.deedtm.omniterm.domain.model.SheetKind
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.presentation.components.DateSelectorRow
import io.github.deedtm.omniterm.presentation.components.OmniDatePickerDialog
import io.github.deedtm.omniterm.presentation.components.OmniEditorSheet
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
import io.github.deedtm.omniterm.presentation.components.formatEpochDayRu
import io.github.deedtm.omniterm.presentation.components.formatEpochDayWithCountdown

private val WEEKDAY_OPTIONS = listOf(
    1 to "Пн",
    2 to "Вт",
    3 to "Ср",
    4 to "Чт",
    5 to "Пт",
    6 to "Сб",
    7 to "Вс",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditSubjectDialog(
    subject: Subject?,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        targetGrade: String,
        assessmentFormat: AssessmentFormat,
        examEpochDay: Long?,
        submissionDays: List<Int>,
        iconKey: String?,
        filterByAcademicGroup: Boolean,
        customCohortMarker: String,
    ) -> Unit,
) {
    var name by remember(subject?.id) { mutableStateOf(subject?.name.orEmpty()) }
    var assessmentFormat by remember(subject?.id) {
        mutableStateOf(subject?.effectiveAssessmentFormat ?: AssessmentFormat.GRADED)
    }
    var target by remember(subject?.id) {
        val raw = subject?.targetGrade ?: "A"
        mutableStateOf(if (raw.contains("зач", ignoreCase = true)) "A" else raw)
    }
    var examEpochDay by remember(subject?.id) { mutableStateOf(subject?.examEpochDay) }
    var showExamDatePicker by remember(subject?.id) { mutableStateOf(false) }
    var selectedDays by remember(subject?.id) { mutableStateOf(subject?.submissionDaysOfWeek.orEmpty().toSet()) }
    var selectedIconKey by remember(subject?.id) { mutableStateOf(subject?.rules?.iconKey) }
    var filterByAcademicGroup by remember(subject?.id) { mutableStateOf(subject?.rules?.filterByAcademicGroup ?: true) }
    var customCohortMarker by remember(subject?.id) { mutableStateOf(subject?.rules?.customCohortMarker.orEmpty()) }
    var iconPickerExpanded by remember(subject?.id) { mutableStateOf(false) }

    OmniEditorSheet(
        title = if (subject == null) "Новый курс" else "Изменить курс",
        confirmLabel = "Сохранить",
        confirmEnabled = name.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            if (name.isNotBlank()) {
                val finalTarget = if (assessmentFormat == AssessmentFormat.PASS_FAIL) {
                    "Зачёт"
                } else {
                    target.trim().ifBlank { "A" }
                }
                onConfirm(
                    name.trim(),
                    finalTarget,
                    assessmentFormat,
                    examEpochDay,
                    selectedDays.sorted(),
                    selectedIconKey,
                    filterByAcademicGroup,
                    customCohortMarker.trim(),
                )
            }
        },
    ) {
        val autoIcon = remember(name, subject?.rules?.freeformNotes) {
            SubjectIconCatalog.resolveFromText("$name ${subject?.rules?.freeformNotes.orEmpty()}")
        }
        val activeOpt = remember(selectedIconKey) {
            SubjectIconCatalog.options.firstOrNull { it.key == selectedIconKey }
        }

        SettingsGroupCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentPadding = 14.dp,
            verticalSpacing = 10.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = { iconPickerExpanded = !iconPickerExpanded },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = activeOpt?.icon ?: autoIcon,
                            contentDescription = "Иконка курса",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название курса") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            if (iconPickerExpanded) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedIconKey == null,
                        onClick = {
                            selectedIconKey = null
                            iconPickerExpanded = false
                        },
                        shape = CircleShape,
                        leadingIcon = { Icon(autoIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Авто", maxLines = 1, softWrap = false) },
                    )
                    SubjectIconCatalog.options.forEach { opt ->
                        FilterChip(
                            selected = selectedIconKey == opt.key,
                            onClick = {
                                selectedIconKey = opt.key
                                iconPickerExpanded = false
                            },
                            shape = CircleShape,
                            leadingIcon = { Icon(opt.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(opt.labelRu, maxLines = 1, softWrap = false) },
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsSectionLabel("Сдача и график")
            SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val formats = AssessmentFormat.entries
                    ExpressiveSegmentedTabs(
                        tabs = formats.map { it.labelRu },
                        selectedIndex = formats.indexOf(assessmentFormat).coerceAtLeast(0),
                        onSelect = { idx -> assessmentFormat = formats[idx] },
                    )
                    if (assessmentFormat == AssessmentFormat.GRADED) {
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it },
                            label = { Text("Целевая оценка (A / 5 / B)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                SettingsDivider()
                DateSelectorRow(
                    label = if (assessmentFormat == AssessmentFormat.PASS_FAIL) "Дата зачёта" else "Дата экзамена",
                    valueText = examEpochDay?.let(::formatEpochDayRu),
                    onPick = { showExamDatePicker = true },
                    onClear = { examEpochDay = null },
                )
                SettingsDivider()
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Дни сдачи / практик",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WEEKDAY_OPTIONS.forEach { (isoDay, label) ->
                            val selected = isoDay in selectedDays
                            Surface(
                                onClick = {
                                    selectedDays = if (selected) selectedDays - isoDay else selectedDays + isoDay
                                },
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsSectionLabel("Группа и рейтинг")
            SettingsGroupCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentPadding = 14.dp,
                verticalSpacing = 10.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { filterByAcademicGroup = !filterByAcademicGroup },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Учитывать учебную группу", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = when {
                                filterByAcademicGroup -> "Рейтинг по твоей группе"
                                customCohortMarker.isNotBlank() -> "Фильтр: «${customCohortMarker.trim()}»"
                                else -> "Считаются все в таблице"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = filterByAcademicGroup,
                        onCheckedChange = { filterByAcademicGroup = it },
                    )
                }
                if (!filterByAcademicGroup) {
                    OutlinedTextField(
                        value = customCohortMarker,
                        onValueChange = { customCohortMarker = it },
                        label = { Text("Подгруппа или поток", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("Поток, препод или трек") },
                        supportingText = { Text("Пусто = все") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showExamDatePicker) {
        OmniDatePickerDialog(
            initialEpochDay = examEpochDay,
            onDateSelected = {
                examEpochDay = it
                showExamDatePicker = false
            },
            onClear = {
                examEpochDay = null
                showExamDatePicker = false
            },
            onDismiss = { showExamDatePicker = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddUrlSourceDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, SourceType) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(SourceType.GOOGLE_SHEET_GRADES) }

    val urlTypes = listOf(
        SourceType.GOOGLE_SHEET_GRADES to "Таблица баллов",
        SourceType.GOOGLE_SHEET_SYLLABUS to "Программа",
        SourceType.WEB_PAGE to "Сайт",
        SourceType.GIT_REPO to "Git",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Добавить ссылку") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        val low = it.lowercase()
                        when {
                            low.contains("/git/") || low.contains("github.com") || low.contains("gitlab") ->
                                selectedType = SourceType.GIT_REPO
                            low.contains("docs.google.com/spreadsheets") && selectedType != SourceType.GOOGLE_SHEET_SYLLABUS ->
                                selectedType = SourceType.GOOGLE_SHEET_GRADES
                            low.startsWith("http") && !low.contains("docs.google.com/spreadsheets") ->
                                selectedType = SourceType.WEB_PAGE
                        }
                    },
                    label = { Text("URL") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    urlTypes.forEach { (t, shortLabel) ->
                        FilterChip(
                            selected = selectedType == t,
                            shape = CircleShape,
                            onClick = { selectedType = t },
                            label = { Text(shortLabel, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название (необяз.)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, url, selectedType) },
                enabled = url.isNotBlank(),
            ) {
                Text("Добавить", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1, softWrap = false) }
        },
    )
}

@Composable
fun AddPastedNoteDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, text: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Заметка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Заголовок (необяз.)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Текст") },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (body.isNotBlank()) onConfirm(title.trim(), body.trim())
                },
                enabled = body.isNotBlank(),
            ) { Text("Сохранить", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1, softWrap = false) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddDeadlineDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, kind: TaskKind, dueEpochDay: Long?, hasLatePenalty: Boolean, maxLateWeeks: Int?) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(TaskKind.HOMEWORK) }
    var dueEpochDay by remember { mutableStateOf<Long?>(null) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var hasPenalty by remember { mutableStateOf(false) }
    var maxLateStr by remember { mutableStateOf("") }

    val deadlineKinds = listOf(
        TaskKind.HOMEWORK,
        TaskKind.LAB,
        TaskKind.TEST,
        TaskKind.EXAM_QUESTION,
        TaskKind.OTHER,
    )

    OmniEditorSheet(
        title = "Новый дедлайн",
        confirmLabel = "Добавить",
        confirmEnabled = title.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            onConfirm(
                title.trim(),
                kind,
                dueEpochDay,
                hasPenalty,
                if (hasPenalty) maxLateStr.toIntOrNull() else null,
            )
        },
    ) {
        SettingsGroupCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentPadding = 14.dp,
            verticalSpacing = 10.dp,
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Что нужно сдать") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                deadlineKinds.forEach { k ->
                    FilterChip(
                        selected = kind == k,
                        shape = CircleShape,
                        onClick = { kind = k },
                        label = { Text(k.labelRu, maxLines = 1, softWrap = false) },
                    )
                }
            }
        }

        SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            DateSelectorRow(
                label = "Срок сдачи (необяз.)",
                valueText = dueEpochDay?.let(::formatEpochDayWithCountdown),
                onPick = { showDueDatePicker = true },
                onClear = { dueEpochDay = null },
            )
            SettingsDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { hasPenalty = !hasPenalty },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Штраф за просрочку",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = hasPenalty, onCheckedChange = { hasPenalty = it })
                }
                if (hasPenalty) {
                    OutlinedTextField(
                        value = maxLateStr,
                        onValueChange = { maxLateStr = it.filter(Char::isDigit) },
                        label = { Text("Окно просрочки, нед. (необяз.)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showDueDatePicker) {
        OmniDatePickerDialog(
            initialEpochDay = dueEpochDay,
            onDateSelected = {
                dueEpochDay = it
                showDueDatePicker = false
            },
            onClear = {
                dueEpochDay = null
                showDueDatePicker = false
            },
            onDismiss = { showDueDatePicker = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditMetricDialog(
    existing: SubjectMetric?,
    sheetSources: List<DataSource>,
    availableColumnsBySourceId: Map<String, List<String>>,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        currentNumeric: Double?,
        manualAdjustment: Double,
        targetNumeric: Double?,
        unit: String,
        isHardBarrier: Boolean,
        maxWeeklyRate: Double?,
        linkedSourceId: String?,
        linkedColumnHeader: String?,
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var currentStr by remember(existing?.id) { mutableStateOf(existing?.currentNumeric?.toString().orEmpty()) }
    var adjustmentStr by remember(existing?.id) {
        mutableStateOf(
            if (existing != null && existing.manualAdjustment != 0.0) existing.manualAdjustment.toString() else "0",
        )
    }
    var targetStr by remember(existing?.id) { mutableStateOf(existing?.targetNumeric?.toString().orEmpty()) }
    var maxRateStr by remember(existing?.id) { mutableStateOf(existing?.maxWeeklyRate?.toString().orEmpty()) }
    var unit by remember(existing?.id) { mutableStateOf(existing?.unit ?: "б.") }
    var isBarrier by remember(existing?.id) { mutableStateOf(existing?.isHardBarrier ?: false) }
    var linkedSourceId by remember(existing?.id) { mutableStateOf(existing?.linkedSourceId) }
    var linkedColHeader by remember(existing?.id) { mutableStateOf(existing?.linkedColumnHeader.orEmpty()) }
    var confirmDelete by remember(existing?.id) { mutableStateOf(false) }

    var showAdvanced by remember(existing?.id) {
        mutableStateOf(existing != null && (existing.manualAdjustment != 0.0 || existing.maxWeeklyRate != null))
    }

    OmniEditorSheet(
        title = if (existing == null) "Новая метрика" else "Метрика",
        trailingHeaderAction = if (existing != null && onDelete != null) {
            {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Удалить",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        } else {
            null
        },
        confirmLabel = "Сохранить",
        confirmEnabled = title.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            if (title.isNotBlank()) {
                onConfirm(
                    title.trim(),
                    currentStr.replace(',', '.').toDoubleOrNull(),
                    adjustmentStr.replace(',', '.').toDoubleOrNull() ?: 0.0,
                    targetStr.replace(',', '.').toDoubleOrNull(),
                    unit.trim().ifBlank { "б." },
                    isBarrier,
                    maxRateStr.replace(',', '.').toDoubleOrNull(),
                    linkedSourceId,
                    linkedColHeader.trim().ifBlank { null },
                )
            }
        },
    ) {
        SettingsGroupCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentPadding = 14.dp,
            verticalSpacing = 10.dp,
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Название (напр. Задачи)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = currentStr,
                    onValueChange = { currentStr = it },
                    label = { Text("Текущее") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = targetStr,
                    onValueChange = { targetStr = it },
                    label = { Text("Порог / цель") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Ед.") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(0.65f),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isBarrier = !isBarrier },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Обязательно для допуска",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = isBarrier, onCheckedChange = { isBarrier = it })
            }
        }

        if (sheetSources.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsSectionLabel("Источник данных")
                SettingsGroupCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentPadding = 14.dp,
                    verticalSpacing = 10.dp,
                ) {
                    val srcOptions = listOf(null to "Вручную") + sheetSources.map { it.id to it.title }
                    SimpleDropdownField(
                        label = "Источник",
                        selectedLabel = srcOptions.firstOrNull { it.first == linkedSourceId }?.second ?: "Вручную",
                        options = srcOptions.map { it.second },
                        onSelectIndex = { idx ->
                            val pickedId = srcOptions[idx].first
                            if (pickedId != linkedSourceId) {
                                linkedSourceId = pickedId
                                linkedColHeader = ""
                            }
                        },
                    )
                    if (linkedSourceId != null) {
                        val detectedCols = availableColumnsBySourceId[linkedSourceId].orEmpty()
                        if (detectedCols.isNotEmpty()) {
                            val colOpts = listOf("__TOTAL__" to "Авто (итог)") + detectedCols.map { it to it }
                            val selectedLabel = when {
                                linkedColHeader.isBlank() || linkedColHeader == "__TOTAL__" -> "Авто (итог)"
                                else -> linkedColHeader
                            }
                            SimpleDropdownField(
                                label = "Колонка",
                                selectedLabel = selectedLabel,
                                options = colOpts.map { it.second },
                                onSelectIndex = { idx -> linkedColHeader = colOpts[idx].first },
                            )
                        } else {
                            OutlinedTextField(
                                value = linkedColHeader,
                                onValueChange = { linkedColHeader = it },
                                label = { Text("Колонка (пусто = Итог)") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Поправка и темп",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    imageVector = if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showAdvanced) {
                SettingsDivider()
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = adjustmentStr,
                        onValueChange = { adjustmentStr = it },
                        label = { Text("Поправка (±)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxRateStr,
                        onValueChange = { maxRateStr = it },
                        label = { Text("Макс/нед") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (confirmDelete && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить метрику?") },
            text = { Text("Метрика «${existing.title}» будет удалена.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) { Text("Удалить", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Отмена", maxLines = 1, softWrap = false) }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SchemaMappingEditorDialog(
    source: DataSource,
    initialMapping: SheetSchemaMapping,
    availableColumns: List<String> = emptyList(),
    availableColumnOptions: List<SheetColumnOption> = emptyList(),
    pinnedCellsSummary: String = "",
    onDismiss: () -> Unit,
    onSaveManual: (SheetSchemaMapping) -> Unit,
    onTriggerAiInfer: () -> Unit,
) {
    val resolvedOptions = remember(availableColumnOptions, availableColumns) {
        if (availableColumnOptions.isNotEmpty()) {
            availableColumnOptions
        } else {
            availableColumns.mapIndexed { idx, hdr ->
                SheetColumnOption(
                    columnIndex = idx,
                    colLetter = SheetCoordUtils.indexToColLetters(idx),
                    header = hdr,
                )
            }
        }
    }
    var kind by remember { mutableStateOf(initialMapping.sheetKind) }
    var dataStartRow by remember { mutableStateOf(initialMapping.dataStartRow.toString()) }
    var nameCol by remember { mutableStateOf(initialMapping.nameColumnIndex.toString()) }
    var groupCol by remember { mutableStateOf(initialMapping.groupColumnIndex?.toString().orEmpty()) }
    var totalCol by remember { mutableStateOf(initialMapping.totalScoreColumnIndex?.toString().orEmpty()) }
    var gradeCol by remember { mutableStateOf(initialMapping.gradeColumnIndex?.toString().orEmpty()) }
    var admissionCol by remember { mutableStateOf(initialMapping.admissionColumnIndex?.toString().orEmpty()) }
    var scoreCellA1 by remember { mutableStateOf(initialMapping.pinnedScoreCell?.a1Ref.orEmpty()) }
    var gradeCellA1 by remember { mutableStateOf(initialMapping.pinnedGradeCell?.a1Ref.orEmpty()) }
    var commentCols by remember { mutableStateOf(initialMapping.commentColumnIndices.joinToString(",")) }
    var useColorEval by remember { mutableStateOf(initialMapping.useColorBasedEvaluation) }
    var showAdvanced by remember { mutableStateOf(resolvedOptions.isEmpty()) }
    val originLabel = when (initialMapping.generatedBy) {
        "AI_CELL_PINNED" -> "ИИ"
        "MANUAL" -> "вручную"
        else -> ""
    }
    val effectivePinnedSummary = pinnedCellsSummary.ifBlank {
        buildList {
            initialMapping.pinnedScoreCell?.a1Ref?.takeIf { it.isNotBlank() }?.let { add("Балл: $it") }
            initialMapping.pinnedGradeCell?.a1Ref?.takeIf { it.isNotBlank() }?.let { add("Оценка: $it") }
            initialMapping.pinnedAdmissionCell?.a1Ref?.takeIf { it.isNotBlank() }?.let { add("Допуск: $it") }
        }.joinToString(" · ")
    }

    OmniEditorSheet(
        title = "Колонки таблицы",
        subtitle = source.title,
        confirmLabel = "Применить",
        cancelLabel = "Закрыть",
        onDismiss = onDismiss,
        onConfirm = {
            val parsedComments = commentCols.split(',').mapNotNull { it.trim().toIntOrNull() }
            val parsedScoreA1 = scoreCellA1.takeIf { it.isNotBlank() }?.let { SheetCoordUtils.parseA1(it) }
            val parsedGradeA1 = gradeCellA1.takeIf { it.isNotBlank() }?.let { SheetCoordUtils.parseA1(it) }
            val manualScorePin = parsedScoreA1?.let { (r, c) ->
                SheetCellRef(
                    tabName = null,
                    rowIndex = r,
                    colIndex = c,
                    a1Ref = SheetCoordUtils.formatA1(r, c),
                    label = "Балл",
                    role = PinnedCellRole.TOTAL_SCORE,
                    isStudentRowRelative = initialMapping.studentRowIndex == r,
                )
            }
            val manualGradePin = parsedGradeA1?.let { (r, c) ->
                SheetCellRef(
                    tabName = null,
                    rowIndex = r,
                    colIndex = c,
                    a1Ref = SheetCoordUtils.formatA1(r, c),
                    label = "Оценка",
                    role = PinnedCellRole.GRADE,
                    isStudentRowRelative = initialMapping.studentRowIndex == r,
                )
            }
            val effectiveTotalCol = parsedScoreA1?.second ?: totalCol.toIntOrNull()
            val effectiveGradeCol = parsedGradeA1?.second ?: gradeCol.toIntOrNull()
            onSaveManual(
                initialMapping.copy(
                    sheetKind = kind,
                    dataStartRow = dataStartRow.toIntOrNull() ?: initialMapping.dataStartRow,
                    nameColumnIndex = nameCol.toIntOrNull() ?: initialMapping.nameColumnIndex,
                    groupColumnIndex = groupCol.toIntOrNull(),
                    totalScoreColumnIndex = effectiveTotalCol,
                    gradeColumnIndex = effectiveGradeCol,
                    admissionColumnIndex = admissionCol.toIntOrNull(),
                    pinnedScoreCell = manualScorePin,
                    pinnedGradeCell = manualGradePin,
                    commentColumnIndices = parsedComments,
                    useColorBasedEvaluation = useColorEval,
                ),
            )
        },
    ) {
        FilledTonalButton(
            onClick = onTriggerAiInfer,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Авторазбор ИИ", maxLines = 1, softWrap = false)
        }

        if (effectivePinnedSummary.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (originLabel.isNotBlank()) {
                        "Закреплено ($originLabel): $effectivePinnedSummary"
                    } else {
                        "Закреплено: $effectivePinnedSummary"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        ExpressiveSegmentedTabs(
            tabs = listOf("Баллы", "Программа"),
            selectedIndex = if (kind == SheetKind.GRADE_TABLE) 0 else 1,
            onSelect = { idx -> kind = if (idx == 0) SheetKind.GRADE_TABLE else SheetKind.SYLLABUS_TABLE },
        )

        if (resolvedOptions.isNotEmpty()) {
            SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                ColumnDropdownRow(
                    label = "ФИО",
                    selectedIndex = nameCol.toIntOrNull(),
                    columns = resolvedOptions,
                    allowNone = false,
                    onSelect = { nameCol = it?.toString().orEmpty() },
                )
                SettingsDivider()
                ColumnDropdownRow(
                    label = "Группа",
                    selectedIndex = groupCol.toIntOrNull(),
                    columns = resolvedOptions,
                    allowNone = true,
                    onSelect = { groupCol = it?.toString().orEmpty() },
                )
                SettingsDivider()
                ColumnDropdownRow(
                    label = "Итоговый балл",
                    selectedIndex = totalCol.toIntOrNull(),
                    columns = resolvedOptions,
                    allowNone = true,
                    onSelect = { chosen ->
                        totalCol = chosen?.toString().orEmpty()
                        scoreCellA1 = ""
                    },
                )
                SettingsDivider()
                ColumnDropdownRow(
                    label = "Оценка",
                    selectedIndex = gradeCol.toIntOrNull(),
                    columns = resolvedOptions,
                    allowNone = true,
                    onSelect = { chosen ->
                        gradeCol = chosen?.toString().orEmpty()
                        gradeCellA1 = ""
                    },
                )
                SettingsDivider()
                ColumnDropdownRow(
                    label = "Допуск",
                    selectedIndex = admissionCol.toIntOrNull(),
                    columns = resolvedOptions,
                    allowNone = true,
                    onSelect = { admissionCol = it?.toString().orEmpty() },
                )
            }
        } else {
            SettingsGroupCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentPadding = 14.dp,
                verticalSpacing = 8.dp,
            ) {
                Text(
                    text = "Номера колонок с нуля (0=A, 1=B).",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameCol,
                        onValueChange = { nameCol = it.filter(Char::isDigit) },
                        label = { Text("ФИО") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = groupCol,
                        onValueChange = { groupCol = it.filter(Char::isDigit) },
                        label = { Text("Группа") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalCol,
                        onValueChange = { totalCol = it.filter(Char::isDigit) },
                        label = { Text("Итоговый балл") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = gradeCol,
                        onValueChange = { gradeCol = it.filter(Char::isDigit) },
                        label = { Text("Оценка") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = admissionCol,
                    onValueChange = { admissionCol = it.filter(Char::isDigit) },
                    label = { Text("Допуск") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Дополнительно",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    imageVector = if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showAdvanced) {
                SettingsDivider()
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { useColorEval = !useColorEval },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Оценка по цвету ячеек",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = useColorEval, onCheckedChange = { useColorEval = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = scoreCellA1,
                            onValueChange = { scoreCellA1 = it.trim().uppercase() },
                            label = { Text("Ячейка балла") },
                            placeholder = { Text("E4") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = gradeCellA1,
                            onValueChange = { gradeCellA1 = it.trim().uppercase() },
                            label = { Text("Ячейка оценки") },
                            placeholder = { Text("F4") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dataStartRow,
                            onValueChange = { dataStartRow = it.filter(Char::isDigit) },
                            label = { Text("1-я строка (с 0)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = commentCols,
                            onValueChange = { commentCols = it },
                            label = { Text("Коммент. (с 0)") },
                            placeholder = { Text("5, 6") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleDropdownField(
    label: String,
    selectedLabel: String,
    options: List<String>,
    onSelectIndex: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 300.dp),
        ) {
            options.forEachIndexed { idx, opt ->
                DropdownMenuItem(
                    text = { Text(opt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        expanded = false
                        onSelectIndex(idx)
                    },
                )
            }
        }
    }
}

@Composable
private fun ColumnDropdownRow(
    label: String,
    selectedIndex: Int?,
    columns: List<SheetColumnOption>,
    allowNone: Boolean,
    onSelect: (Int?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedOption = selectedIndex?.let { idx -> columns.firstOrNull { it.columnIndex == idx } }
    val display = when {
        selectedOption != null -> {
            val preview = selectedOption.studentValuePreview.takeIf { it.isNotBlank() }?.let { " = $it" }.orEmpty()
            "${selectedOption.colLetter} · ${selectedOption.header.ifBlank { "Колонка ${selectedOption.columnIndex}" }}$preview"
        }
        selectedIndex != null -> "${SheetCoordUtils.indexToColLetters(selectedIndex)} · Колонка $selectedIndex"
        else -> "Не выбрано"
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = display,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selectedIndex != null) FontWeight.Medium else FontWeight.Normal,
                    color = if (selectedIndex != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            if (allowNone) {
                DropdownMenuItem(
                    text = { Text("Не выбрано") },
                    onClick = {
                        expanded = false
                        onSelect(null)
                    },
                )
            }
            columns.forEach { col ->
                val preview = col.studentValuePreview.takeIf { it.isNotBlank() }?.let { " = $it" }.orEmpty()
                val title = col.header.ifBlank { "Колонка ${col.columnIndex}" }
                DropdownMenuItem(
                    text = { Text("${col.colLetter} · $title$preview", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        expanded = false
                        onSelect(col.columnIndex)
                    },
                )
            }
        }
    }
}

@Composable
fun RefineBlueprintDialog(
    subjectName: String,
    currentSummary: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var instruction by remember(subjectName) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = "Уточнить для ИИ",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentSummary.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Сейчас: $currentSummary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    label = { Text("Что учесть или изменить") },
                    placeholder = { Text("Например: зачёт от 60 б., ДЗ разовые, убери блок темпа") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(instruction.trim()) },
            ) {
                Text("Пересобрать", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", maxLines = 1, softWrap = false)
            }
        },
    )
}

@Composable
fun ImportScheduleDialog(
    initialGroupCode: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onImportUrl: (url: String, groupCode: String) -> Unit,
    onPickLocalFile: (io.github.deedtm.omniterm.domain.model.InboxAttachment) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var scheduleUrl by remember { mutableStateOf("") }
    var groupCode by remember(initialGroupCode) { mutableStateOf(initialGroupCode) }
    val isGoogleSheet = scheduleUrl.contains("docs.google.com/spreadsheets", ignoreCase = true)

    val filePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                .orEmpty().ifBlank { "text/html" }
            val name = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: "schedule"
            onPickLocalFile(
                io.github.deedtm.omniterm.domain.model.InboxAttachment(
                    uriString = uri.toString(),
                    displayName = name,
                    mimeType = mime,
                ),
            )
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        title = { Text("Импорт расписания") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Вставь ссылку на расписание или выбери файл.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = scheduleUrl,
                    onValueChange = { scheduleUrl = it },
                    label = { Text("Ссылка") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = groupCode,
                    onValueChange = { groupCode = it },
                    label = { Text(if (isGoogleSheet) "Код группы" else "Код группы (необяз.)") },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = "или",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                FilledTonalButton(
                    onClick = {
                        filePicker.launch(
                            arrayOf(
                                "text/html",
                                "text/calendar",
                                "text/csv",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/pdf",
                                "image/*",
                            ),
                        )
                    },
                    enabled = !isBusy,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Выбрать файл", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImportUrl(scheduleUrl.trim(), groupCode.trim()) },
                enabled = !isBusy && scheduleUrl.isNotBlank() && (!isGoogleSheet || groupCode.isNotBlank()),
            ) {
                Text("Импортировать", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Отмена", maxLines = 1, softWrap = false)
            }
        },
    )
}
