package io.github.deedtm.omniterm.presentation.subjects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import io.github.deedtm.omniterm.designsystem.components.SubjectIconCatalog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.text.SheetCoordUtils
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CourseWidgetConfig
import io.github.deedtm.omniterm.domain.model.CourseWidgetType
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
import io.github.deedtm.omniterm.presentation.components.OmniDatePickerDialog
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

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(if (subject == null) "Новый предмет" else "Изменить предмет") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Иконка курса", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val autoIcon = remember(name, subject?.rules?.freeformNotes) {
                        SubjectIconCatalog.resolveFromText("$name ${subject?.rules?.freeformNotes.orEmpty()}")
                    }
                    FilterChip(
                        selected = selectedIconKey == null,
                        onClick = { selectedIconKey = null },
                        shape = CircleShape,
                        leadingIcon = { Icon(autoIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Авто", maxLines = 1, softWrap = false) },
                    )
                    SubjectIconCatalog.options.forEach { opt ->
                        FilterChip(
                            selected = selectedIconKey == opt.key,
                            onClick = { selectedIconKey = opt.key },
                            shape = CircleShape,
                            leadingIcon = { Icon(opt.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(opt.labelRu, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Text("Формат сдачи", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssessmentFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = assessmentFormat == fmt,
                            shape = CircleShape,
                            onClick = { assessmentFormat = fmt },
                            label = { Text(fmt.labelRu, maxLines = 1, softWrap = false) },
                        )
                    }
                }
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
                Text("Дата экзамена", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = { showExamDatePicker = true },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = examEpochDay?.let { formatEpochDayWithCountdown(it) }
                                ?: "Выбрать дату",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (examEpochDay != null) {
                        IconButton(onClick = { examEpochDay = null }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Сбросить")
                        }
                    }
                }
                Text("Дни сдачи / практик", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    WEEKDAY_OPTIONS.forEach { (isoDay, label) ->
                        FilterChip(
                            selected = isoDay in selectedDays,
                            shape = CircleShape,
                            onClick = {
                                selectedDays = if (isoDay in selectedDays) selectedDays - isoDay else selectedDays + isoDay
                            },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { filterByAcademicGroup = !filterByAcademicGroup },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Учитывать учебную группу", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = when {
                                filterByAcademicGroup -> "В рейтинге и медиане — только ваша группа"
                                customCohortMarker.isNotBlank() -> "Фильтр по «${customCohortMarker.trim()}»"
                                else -> "Считаются все люди в таблице"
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
                        label = { Text("Отличительный признак", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("Поток, препод. или трек") },
                        supportingText = { Text("Необязательно · пусто = все студенты") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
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
            ) { Text("Сохранить", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1, softWrap = false) }
        },
    )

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
        title = { Text("Добавить ссылку") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    urlTypes.forEach { (t, shortLabel) ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(shortLabel, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название") },
                    singleLine = true,
                )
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
                    singleLine = true,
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
        title = { Text("Текст с закрытого портала") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Скопируйте сюда условия, баллы или требования со страницы, куда нет прямого доступа.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Заголовок") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Текст") },
                    minLines = 4,
                    maxLines = 8,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (body.isNotBlank()) onConfirm(title.trim(), body.trim())
                },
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый дедлайн") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Что нужно сдать") },
                    singleLine = true,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    deadlineKinds.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(k.labelRu, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = { showDueDatePicker = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = dueEpochDay?.let { "Срок: ${formatEpochDayWithCountdown(it)}" }
                                ?: "Выбрать срок (опц.)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (dueEpochDay != null) {
                        IconButton(onClick = { dueEpochDay = null }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Сбросить")
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { hasPenalty = !hasPenalty },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = hasPenalty, onCheckedChange = { hasPenalty = it })
                    Text("Штраф за просрочку", style = MaterialTheme.typography.bodyMedium)
                }
                if (hasPenalty) {
                    OutlinedTextField(
                        value = maxLateStr,
                        onValueChange = { maxLateStr = it.filter(Char::isDigit) },
                        label = { Text("Окно просрочки, нед. (опц.)") },
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        title,
                        kind,
                        dueEpochDay,
                        hasPenalty,
                        if (hasPenalty) maxLateStr.toIntOrNull() else null,
                    )
                },
                enabled = title.isNotBlank(),
            ) {
                Text("Добавить", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1, softWrap = false) }
        },
    )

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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Новая метрика" else "Метрика") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название (напр. Задачи)") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentStr,
                        onValueChange = { currentStr = it },
                        label = { Text("Текущее") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = targetStr,
                        onValueChange = { targetStr = it },
                        label = { Text("Порог / цель") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = adjustmentStr,
                        onValueChange = { adjustmentStr = it },
                        label = { Text("Устные / доп.") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxRateStr,
                        onValueChange = { maxRateStr = it },
                        label = { Text("Макс/нед") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Ед.") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { isBarrier = !isBarrier },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = isBarrier, onCheckedChange = { isBarrier = it })
                    Text("Обязательный барьер (недопуск)", style = MaterialTheme.typography.bodyMedium)
                }
                if (sheetSources.isNotEmpty()) {
                    Text("Автоподтяжка из таблицы:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = linkedSourceId == null,
                            onClick = { linkedSourceId = null },
                            label = { Text("Вручную", maxLines = 1, softWrap = false) },
                        )
                        sheetSources.forEach { src ->
                            FilterChip(
                                selected = linkedSourceId == src.id,
                                onClick = { linkedSourceId = src.id },
                                label = {
                                    Text(
                                        src.title,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                    if (linkedSourceId != null) {
                        val detectedCols = availableColumnsBySourceId[linkedSourceId].orEmpty()
                        if (detectedCols.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(
                                    selected = linkedColHeader.isBlank() || linkedColHeader == "__TOTAL__",
                                    onClick = { linkedColHeader = "__TOTAL__" },
                                    label = { Text("Итог", maxLines = 1, softWrap = false) },
                                )
                                detectedCols.take(16).forEach { col ->
                                    FilterChip(
                                        selected = linkedColHeader.equals(col, ignoreCase = true),
                                        onClick = { linkedColHeader = col },
                                        label = {
                                            Text(
                                                col,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = linkedColHeader,
                                onValueChange = { linkedColHeader = it },
                                label = { Text("Колонка (пусто = Итог)") },
                                singleLine = true,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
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
            ) { Text("Сохранить", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена", maxLines = 1, softWrap = false) }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Колонки: ${source.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (effectivePinnedSummary.isNotBlank()) {
                    androidx.compose.material3.Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (originLabel.isNotBlank()) {
                                "Закреплённые ячейки ($originLabel): $effectivePinnedSummary"
                            } else {
                                "Закреплённые ячейки: $effectivePinnedSummary"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                Text(
                    if (resolvedOptions.isNotEmpty()) {
                        "Выберите заголовки колонок (с настоящей буквой и вашим значением)."
                    } else {
                        "Индексы колонок с нуля (0=A, 1=B, 2=C)."
                    },
                    style = MaterialTheme.typography.labelMedium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { useColorEval = !useColorEval },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = useColorEval, onCheckedChange = { useColorEval = it })
                    Text("Оценка по цвету ячеек", style = MaterialTheme.typography.bodyMedium)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == SheetKind.GRADE_TABLE,
                        onClick = { kind = SheetKind.GRADE_TABLE },
                        label = { Text("Баллы", maxLines = 1, softWrap = false) },
                    )
                    FilterChip(
                        selected = kind == SheetKind.SYLLABUS_TABLE,
                        onClick = { kind = SheetKind.SYLLABUS_TABLE },
                        label = { Text("Программа", maxLines = 1, softWrap = false) },
                    )
                }
                if (resolvedOptions.isNotEmpty()) {
                    ColumnDropdownField(
                        label = "ФИО",
                        selectedIndex = nameCol.toIntOrNull(),
                        columns = resolvedOptions,
                        allowNone = false,
                        onSelect = { nameCol = it?.toString().orEmpty() },
                    )
                    ColumnDropdownField(
                        label = "Группа",
                        selectedIndex = groupCol.toIntOrNull(),
                        columns = resolvedOptions,
                        allowNone = true,
                        onSelect = { groupCol = it?.toString().orEmpty() },
                    )
                    ColumnDropdownField(
                        label = "Итоговый балл",
                        selectedIndex = totalCol.toIntOrNull(),
                        columns = resolvedOptions,
                        allowNone = true,
                        onSelect = { chosen ->
                            totalCol = chosen?.toString().orEmpty()
                            scoreCellA1 = ""
                        },
                    )
                    ColumnDropdownField(
                        label = "Оценка",
                        selectedIndex = gradeCol.toIntOrNull(),
                        columns = resolvedOptions,
                        allowNone = true,
                        onSelect = { chosen ->
                            gradeCol = chosen?.toString().orEmpty()
                            gradeCellA1 = ""
                        },
                    )
                    ColumnDropdownField(
                        label = "Допуск",
                        selectedIndex = admissionCol.toIntOrNull(),
                        columns = resolvedOptions,
                        allowNone = true,
                        onSelect = { admissionCol = it?.toString().orEmpty() },
                    )
                    TextButton(onClick = { showAdvanced = !showAdvanced }) {
                        Text(if (showAdvanced) "Скрыть дополнительно" else "Дополнительно")
                    }
                    if (showAdvanced) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = scoreCellA1,
                                onValueChange = { scoreCellA1 = it.trim().uppercase() },
                                label = { Text("Ячейка балла (DR7)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = gradeCellA1,
                                onValueChange = { gradeCellA1 = it.trim().uppercase() },
                                label = { Text("Ячейка оценки (DS7)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = dataStartRow,
                            onValueChange = { dataStartRow = it.filter(Char::isDigit) },
                            label = { Text("1-я строка данных") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = commentCols,
                            onValueChange = { commentCols = it },
                            label = { Text("Комментарии (индексы: 0,1...)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = scoreCellA1,
                            onValueChange = { scoreCellA1 = it.trim().uppercase() },
                            label = { Text("Ячейка балла (DR7)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = gradeCellA1,
                            onValueChange = { gradeCellA1 = it.trim().uppercase() },
                            label = { Text("Ячейка оценки (DS7)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dataStartRow,
                            onValueChange = { dataStartRow = it.filter(Char::isDigit) },
                            label = { Text("1-я строка") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = nameCol,
                            onValueChange = { nameCol = it.filter(Char::isDigit) },
                            label = { Text("ФИО") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = groupCol,
                            onValueChange = { groupCol = it.filter(Char::isDigit) },
                            label = { Text("Группа") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = totalCol,
                            onValueChange = { totalCol = it.filter(Char::isDigit) },
                            label = { Text("Итог") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = gradeCol,
                            onValueChange = { gradeCol = it.filter(Char::isDigit) },
                            label = { Text("Оценка") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = admissionCol,
                            onValueChange = { admissionCol = it.filter(Char::isDigit) },
                            label = { Text("Допуск") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = commentCols,
                        onValueChange = { commentCols = it },
                        label = { Text("Комментарии (индексы: 0,1...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(onClick = onTriggerAiInfer) {
                    Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Авторазбор ИИ", maxLines = 1, softWrap = false)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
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
            ) { Text("Применить", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть", maxLines = 1, softWrap = false) }
        },
    )
}

@Composable
private fun ColumnDropdownField(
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
            "${selectedOption.colLetter} · ${selectedOption.header}$preview"
        }
        selectedIndex != null -> "${SheetCoordUtils.indexToColLetters(selectedIndex)} · Колонка $selectedIndex"
        else -> "Не выбрано"
    }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "$label: $display",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
        androidx.compose.material3.DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            if (allowNone) {
                androidx.compose.material3.DropdownMenuItem(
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
                androidx.compose.material3.DropdownMenuItem(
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
        title = {
            Text(
                text = "Уточнить для ИИ",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentSummary.isNotBlank()) {
                    Text(
                        text = currentSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    label = { Text("Что учесть или изменить") },
                    placeholder = { Text("Например: зачёт от 60 б., ДЗ разовые, убери блок темпа") },
                    minLines = 3,
                    maxLines = 5,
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
fun CustomizeWidgetsDialog(
    widgets: List<CourseWidgetConfig>,
    onDismiss: () -> Unit,
    onSave: (List<CourseWidgetConfig>) -> Unit,
) {
    var editableWidgets by remember(widgets) { mutableStateOf(widgets) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Виджеты курса") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                editableWidgets.forEachIndexed { idx, w ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = editableWidgets.toMutableList()
                                next[idx] = w.copy(visible = !w.visible)
                                editableWidgets = next
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = w.visible,
                            onCheckedChange = { checked ->
                                val next = editableWidgets.toMutableList()
                                next[idx] = w.copy(visible = checked)
                                editableWidgets = next
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = w.type.defaultTitleRu,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (w.type == CourseWidgetType.STATUS) {
                                Text(
                                    text = if (w.showPeerComparison) "Со сравнением с группой" else "Без медианы группы",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(editableWidgets) }) {
                Text("Сохранить", maxLines = 1, softWrap = false)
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
                    text = "Вставьте ссылку на сайт расписания (HTML) или Google Таблицу — либо выберите файл (.html, .ics, .xlsx, .csv).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = scheduleUrl,
                    onValueChange = { scheduleUrl = it },
                    label = { Text("Ссылка на расписание (HTML или Google Sheet)") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = groupCode,
                    onValueChange = { groupCode = it },
                    label = { Text(if (isGoogleSheet) "Код группы (обязательно)" else "Код группы (опционально для HTML)") },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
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
                    Text("Выбрать файл (.html / .ics / .xlsx / скрин)", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
