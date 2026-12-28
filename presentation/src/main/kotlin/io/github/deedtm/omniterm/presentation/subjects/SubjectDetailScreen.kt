package io.github.deedtm.omniterm.presentation.subjects

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.designsystem.components.CellColorStatusBadge
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.designsystem.components.ExpressiveSegmentedTabs
import io.github.deedtm.omniterm.designsystem.components.GroupPercentileBar
import io.github.deedtm.omniterm.designsystem.components.ScoreHistoryChart
import io.github.deedtm.omniterm.designsystem.components.SectionHeader
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CourseImportance
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseScoringMode
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.CourseWidgetType
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.MetricPaceForecast
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.SyncStatus
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.presentation.components.formatEpochDayWithCountdown
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val DOW_SHORT = mapOf(
    1 to "Пн",
    2 to "Вт",
    3 to "Ср",
    4 to "Чт",
    5 to "Пт",
    6 to "Сб",
    7 to "Вс",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectDetailScreen(
    subjectId: String,
    onBack: () -> Unit,
    viewModel: SubjectDetailViewModel = koinViewModel(parameters = { parametersOf(subjectId) }),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    var showEditSubject by remember { mutableStateOf(false) }
    var showAddUrlDialog by remember { mutableStateOf(false) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showAddDeadlineDialog by remember { mutableStateOf(false) }
    var showMetricDialog by remember { mutableStateOf(false) }
    var showRefineDialog by remember { mutableStateOf(false) }
    var showTelegramBindDialog by remember { mutableStateOf(false) }
    var editingMetric by remember { mutableStateOf<SubjectMetric?>(null) }
    var deletingMetric by remember { mutableStateOf<SubjectMetric?>(null) }
    var deletingSource by remember { mutableStateOf<DataSource?>(null) }
    var mappingEditSource by remember { mutableStateOf<DataSource?>(null) }
    var selectedRosterSheet by remember { mutableStateOf<GroupRosterSnapshot?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val name = resolveDisplayName(context, uri) ?: "document"
            viewModel.attachLocalFile(uri.toString(), name)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.navigationBars,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        text = state.subject?.name ?: "Предмет",
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    if (state.subject != null) {
                        FilledTonalIconButton(
                            onClick = {
                                if (state.isBlueprintAiCompiled) {
                                    showRefineDialog = true
                                } else {
                                    viewModel.compileBlueprintWithAi("", null, null)
                                }
                            },
                            enabled = !state.isBusy && !state.isAiBusy,
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = "Настроить с ИИ")
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledTonalIconButton(onClick = { showEditSubject = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Изменить")
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val tabs = listOf("Обзор", "Источники")
            ExpressiveSegmentedTabs(
                tabs = tabs,
                selectedIndex = selectedTab.coerceIn(0, 1),
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            when (selectedTab) {
                0 -> OverviewTab(
                    state = state,
                    onCompileWithAi = { viewModel.compileBlueprintWithAi("", null, null) },
                    onEditMetric = { m ->
                        editingMetric = m
                        showMetricDialog = true
                    },
                    onAdjustMetric = viewModel::adjustMetricManual,
                    onDeleteMetric = { m -> deletingMetric = m },
                    onAddTask = { showAddDeadlineDialog = true },
                    onToggleTask = viewModel::toggleTask,
                    onDeleteTask = viewModel::deleteTask,
                    onOpenSourcesTab = { selectedTab = 1 },
                    onSetLifecycle = viewModel::setLifecycleStatus,
                    onSetManualTemperature = viewModel::setManualTemperature,
                    onOpenGroupRoster = { selectedRosterSheet = it },
                    onToggleMemoryPin = viewModel::toggleMemoryPinned,
                    onResolveMemory = viewModel::resolveMemory,
                    onDeleteMemory = viewModel::deleteMemory,
                    onDeleteMemories = viewModel::deleteMemories,
                    onDeleteAllMemories = viewModel::deleteAllMemories,
                    onDismissSheetTask = viewModel::dismissSheetTask,
                    onRestoreDismissedTasks = viewModel::restoreAllDismissedSheetTasks,
                    onClearGradeSummary = viewModel::clearGradeSummary,
                    onClearGradeAiNote = viewModel::clearGradeAiNote,
                    onClearCourseGradingSummary = viewModel::clearCourseGradingSummary,
                    onResetBlueprint = viewModel::resetCourseBlueprint,
                    onSaveRules = { imp, fmt, notes -> viewModel.saveRules(imp, fmt, notes, silent = true) },
                )

                else -> SourcesTab(
                    state = state,
                    onAddUrl = { showAddUrlDialog = true },
                    onAddNote = { showAddNoteDialog = true },
                    onPickLocalFile = {
                        filePicker.launch(
                            arrayOf(
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "text/plain",
                                "text/markdown",
                            ),
                        )
                    },
                    onSyncSource = viewModel::syncOneSource,
                    onSelectTab = viewModel::selectTabAndSync,
                    onEditMapping = { mappingEditSource = it },
                    onNormalizeWithAi = { srcId -> viewModel.normalizeMaterial(srcId, null, null) },
                    onClearMaterialSummary = viewModel::clearMaterialSummary,
                    onDeleteSource = { src -> deletingSource = src },
                    onOpenTelegramBindings = { showTelegramBindDialog = true },
                )
            }
        }
    }

    if (showEditSubject && state.subject != null) {
        EditSubjectDialog(
            subject = state.subject,
            onDismiss = { showEditSubject = false },
            onConfirm = { name, target, format, examDay, submissionDays, iconKey, filterByGroup, customMarker ->
                viewModel.renameAndEditSubject(
                    name = name,
                    targetGrade = target,
                    assessmentFormat = format,
                    examEpochDay = examDay,
                    submissionDays = submissionDays,
                    iconKey = iconKey,
                    filterByAcademicGroup = filterByGroup,
                    customCohortMarker = customMarker,
                )
                showEditSubject = false
            },
        )
    }

    if (showRefineDialog) {
        val currentSubj = state.subject
        if (currentSubj != null) {
            RefineBlueprintDialog(
                subjectName = currentSubj.name,
                currentSummary = state.effectiveBlueprint.gradingSummary,
                onDismiss = { showRefineDialog = false },
                onConfirm = { instruction ->
                    showRefineDialog = false
                    viewModel.compileBlueprintWithAi(instruction, null, null)
                },
            )
        }
    }

    if (showTelegramBindDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showTelegramBindDialog = false },
            title = { Text("Telegram-чаты для курса") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (state.allTelegramStreams.isEmpty()) {
                        Text(
                            text = "Список чатов из папки Telegram пока пуст. Выберите учебную папку в Настройках.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.allTelegramStreams.forEach { stream ->
                            val isBoundHere = state.telegramBindings[stream.streamKey] == subjectId
                            FilterChip(
                                selected = isBoundHere,
                                onClick = { viewModel.toggleTelegramStreamBinding(stream.streamKey) },
                                label = {
                                    Text(
                                        text = stream.displayTitle,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTelegramBindDialog = false }) {
                    Text("Готово", maxLines = 1, softWrap = false)
                }
            },
        )
    }

    if (showMetricDialog) {
        val sheetSources = state.sources.filter {
            it.type == SourceType.GOOGLE_SHEET_GRADES || it.type == SourceType.GOOGLE_SHEET_SYLLABUS
        }
        AddEditMetricDialog(
            existing = editingMetric,
            sheetSources = sheetSources,
            availableColumnsBySourceId = state.availableColumnsBySourceId,
            onDismiss = { showMetricDialog = false },
            onConfirm = { title, cur, adj, tgt, unit, barrier, maxRate, srcId, colHdr ->
                viewModel.saveMetric(
                    existingId = editingMetric?.id,
                    title = title,
                    currentNumeric = cur,
                    manualAdjustment = adj,
                    targetNumeric = tgt,
                    unit = unit,
                    isHardBarrier = barrier,
                    maxWeeklyRate = maxRate,
                    linkedSourceId = srcId,
                    linkedColumnHeader = colHdr,
                )
                showMetricDialog = false
            },
        )
    }

    if (showAddDeadlineDialog) {
        AddDeadlineDialog(
            onDismiss = { showAddDeadlineDialog = false },
            onConfirm = { title, kind, dueDay, penalty, maxWeeks ->
                viewModel.addManualTask(title, kind, dueDay, penalty, maxWeeks)
                showAddDeadlineDialog = false
            },
        )
    }

    if (showAddUrlDialog) {
        AddUrlSourceDialog(
            onDismiss = { showAddUrlDialog = false },
            onConfirm = { title, url, type ->
                viewModel.addRemoteSource(title, url, type)
                showAddUrlDialog = false
            },
        )
    }

    if (showAddNoteDialog) {
        AddPastedNoteDialog(
            onDismiss = { showAddNoteDialog = false },
            onConfirm = { title, body ->
                viewModel.addPastedNote(title, body)
                showAddNoteDialog = false
            },
        )
    }

    mappingEditSource?.let { src ->
        val existing = viewModel.decodeMapping(src) ?: SheetSchemaMapping()
        SchemaMappingEditorDialog(
            source = src,
            initialMapping = existing,
            availableColumns = state.availableColumnsBySourceId[src.id].orEmpty(),
            availableColumnOptions = state.availableColumnOptionsBySourceId[src.id].orEmpty(),
            pinnedCellsSummary = state.pinnedSummaryBySourceId[src.id].orEmpty(),
            onDismiss = { mappingEditSource = null },
            onSaveManual = { updated ->
                viewModel.saveManualSchemaMapping(src.id, updated)
                mappingEditSource = null
            },
            onTriggerAiInfer = {
                mappingEditSource = null
                viewModel.runAiSchemaInference(src.id, null, null)
            },
        )
    }

    selectedRosterSheet?.let { roster ->
        GroupPerformanceSheet(
            roster = roster,
            onDismiss = { selectedRosterSheet = null },
        )
    }

    deletingMetric?.let { m ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingMetric = null },
            title = { Text("Удалить метрику?") },
            text = { Text("Метрика «${m.title}» будет удалена.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteMetric(m.id)
                        deletingMetric = null
                    },
                ) { Text("Удалить", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { deletingMetric = null }) {
                    Text("Отмена", maxLines = 1, softWrap = false)
                }
            },
        )
    }

    deletingSource?.let { src ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingSource = null },
            title = { Text("Удалить источник?") },
            text = { Text("Источник «${src.title}» и его синхронизированные баллы будут удалены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSource(src.id)
                        deletingSource = null
                    },
                ) { Text("Удалить", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { deletingSource = null }) {
                    Text("Отмена", maxLines = 1, softWrap = false)
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewTab(
    state: SubjectDetailUiState,
    onCompileWithAi: () -> Unit,
    onEditMetric: (SubjectMetric) -> Unit,
    onAdjustMetric: (SubjectMetric, Double) -> Unit,
    onDeleteMetric: (SubjectMetric) -> Unit,
    onAddTask: () -> Unit,
    onToggleTask: (StudyChecklistItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onOpenSourcesTab: () -> Unit,
    onSetLifecycle: (CourseLifecycleStatus) -> Unit,
    onSetManualTemperature: (CourseTemperature?) -> Unit,
    onOpenGroupRoster: (GroupRosterSnapshot) -> Unit,
    onToggleMemoryPin: (SubjectMemoryEntry) -> Unit,
    onResolveMemory: (String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onDeleteMemories: (List<String>) -> Unit,
    onDeleteAllMemories: () -> Unit,
    onDismissSheetTask: (String) -> Unit,
    onRestoreDismissedTasks: () -> Unit,
    onClearGradeSummary: (String) -> Unit,
    onClearGradeAiNote: (String) -> Unit,
    onClearCourseGradingSummary: () -> Unit,
    onResetBlueprint: () -> Unit,
    onSaveRules: (CourseImportance, AssessmentFormat, String) -> Unit,
) {
    val todayEpochDay = remember { LocalDate.now().toEpochDay() }
    val blueprint = state.effectiveBlueprint
    val visibleWidgets = remember(blueprint) { blueprint.widgets.filter { it.visible } }
    var expandMemories by remember { mutableStateOf(false) }
    var expandRules by remember { mutableStateOf(false) }
    var memorySelectionMode by remember { mutableStateOf(false) }
    var selectedMemoryIds by remember { mutableStateOf(emptySet<String>()) }
    var confirmClearAllMemories by remember { mutableStateOf(false) }
    var confirmResetBlueprint by remember { mutableStateOf(false) }
    var confirmClearGradeSourceId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(expandMemories) {
        if (!expandMemories) {
            memorySelectionMode = false
            selectedMemoryIds = emptySet()
        }
    }
    LaunchedEffect(state.memories.isEmpty()) {
        if (state.memories.isEmpty()) {
            memorySelectionMode = false
            selectedMemoryIds = emptySet()
        }
    }

    val termEnd = state.termEndEpochDay
    val showSubmissionDays = state.subject?.isCompleted != true && (termEnd == null || todayEpochDay <= termEnd)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hdr_meta") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val formatBadge = state.subject?.displayTargetLabel ?: blueprint.assessmentFormat.labelRu
                val subDays = state.subject?.submissionDaysOfWeek.orEmpty()
                val examTag = state.subject?.examEpochDay?.let { formatEpochDayWithCountdown(it) }
                val metaLine = buildList {
                    add(formatBadge)
                    if (examTag != null) add("экз. $examTag")
                    if (subDays.isNotEmpty() && showSubmissionDays) {
                        add("сдача: ${subDays.mapNotNull { DOW_SHORT[it] }.joinToString(", ")}")
                    }
                }.joinToString(" · ")
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val currentLifecycle = state.subject?.rules?.lifecycleStatus ?: CourseLifecycleStatus.ACTIVE
                val currentTemp = state.subject?.rules?.manualTemperature
                var lifecycleMenuOpen by remember { mutableStateOf(false) }
                var tempMenuOpen by remember { mutableStateOf(false) }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box {
                        FilterChip(
                            selected = currentLifecycle != CourseLifecycleStatus.ACTIVE,
                            onClick = { lifecycleMenuOpen = true },
                            shape = CircleShape,
                            trailingIcon = { Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(currentLifecycle.labelRu, maxLines = 1, softWrap = false) },
                        )
                        DropdownMenu(
                            expanded = lifecycleMenuOpen,
                            onDismissRequest = { lifecycleMenuOpen = false },
                        ) {
                            CourseLifecycleStatus.entries.forEach { lc ->
                                DropdownMenuItem(
                                    text = { Text(lc.labelRu) },
                                    onClick = {
                                        lifecycleMenuOpen = false
                                        onSetLifecycle(lc)
                                    },
                                )
                            }
                        }
                    }

                    if (currentLifecycle != CourseLifecycleStatus.COMPLETED) {
                        Box {
                            FilterChip(
                                selected = currentTemp != null,
                                onClick = { tempMenuOpen = true },
                                shape = CircleShape,
                                trailingIcon = { Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(currentTemp?.labelRu ?: "Приоритет: Авто", maxLines = 1, softWrap = false) },
                            )
                            DropdownMenu(
                                expanded = tempMenuOpen,
                                onDismissRequest = { tempMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Авто (ИИ)") },
                                    onClick = {
                                        tempMenuOpen = false
                                        onSetManualTemperature(null)
                                    },
                                )
                                listOf(
                                    CourseTemperature.CALM,
                                    CourseTemperature.ATTENTION,
                                    CourseTemperature.BURNING,
                                ).forEach { temp ->
                                    DropdownMenuItem(
                                        text = { Text(temp.labelRu) },
                                        onClick = {
                                            tempMenuOpen = false
                                            onSetManualTemperature(temp)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.sources.isEmpty() && state.metrics.isEmpty() && state.checklist.isEmpty() &&
            state.subject?.examEpochDay == null && !state.isBlueprintAiCompiled
        ) {
            item {
                EmptyStateCard(
                    title = "Источников нет",
                    subtitle = "Подключите таблицы, файлы или заметки во вкладке «Источники».",
                    actionLabel = "К источникам",
                    onAction = onOpenSourcesTab,
                )
            }
        } else {
            visibleWidgets.forEach { widget ->
                when (widget.type) {
                    CourseWidgetType.STATUS -> {
                        val gradeSheets = state.grades.filter { it.syllabusRowsSummary.isEmpty() }
                        if (gradeSheets.isEmpty() || blueprint.scoringMode == CourseScoringMode.EXAM_ONLY) {
                            item(key = "w_status_exam") {
                                ExamOnlyStatusCard(
                                    subject = state.subject,
                                    blueprint = blueprint,
                                    materialsCount = state.materials.size,
                                    sourcesCount = state.sources.size,
                                    onClearGradingSummary = onClearCourseGradingSummary,
                                )
                            }
                        } else {
                            items(gradeSheets, key = { "w_status_${it.sourceId}" }) { grade ->
                                StatusGradeCard(
                                    grade = grade,
                                    blueprint = blueprint,
                                    history = state.gradeHistoryBySourceId[grade.sourceId].orEmpty(),
                                    groupRoster = state.groupRostersBySourceId[grade.sourceId],
                                    showPeerComparison = widget.showPeerComparison && blueprint.urgencyPolicy.trackPeerComparison,
                                    onOpenGroupRoster = onOpenGroupRoster,
                                    onClearAiNote = {
                                        if (grade.aiSummaryNote.isNotBlank()) {
                                            onClearGradeAiNote(grade.sourceId)
                                        } else {
                                            onClearCourseGradingSummary()
                                        }
                                    },
                                    onClearGradeSummary = { confirmClearGradeSourceId = grade.sourceId },
                                )
                            }
                        }
                    }

                    CourseWidgetType.PACE_BARRIERS -> {
                        if (state.metrics.isNotEmpty()) {
                            item(key = "w_pace_hdr") {
                                SectionHeader(title = widget.type.defaultTitleRu)
                            }
                            items(state.metrics, key = { "m_${it.id}" }) { m ->
                                MetricCard(
                                    metric = m,
                                    forecast = state.metricForecasts[m.id],
                                    onEdit = { onEditMetric(m) },
                                    onAdjust = { delta -> onAdjustMetric(m, delta) },
                                    onDelete = { onDeleteMetric(m) },
                                )
                            }
                        }
                    }

                    CourseWidgetType.OPEN_TASKS -> {
                        val dismissedTitles = state.subject?.rules?.dismissedSheetTaskTitles
                            .orEmpty()
                            .map { it.trim().lowercase() }
                            .toSet()
                        val laggingTasks = state.grades.flatMap { g ->
                            g.taskComparisons.filter {
                                it.isLaggingBehindGroup &&
                                    !it.isExpired &&
                                    it.retakePolicy != TaskRetakePolicy.CONTINUOUS_POOL &&
                                    it.taskTitle.trim().lowercase() !in dismissedTitles
                            }.map { g.sourceTitle to it }
                        }
                        if (laggingTasks.isNotEmpty()) {
                            item(key = "w_open_tasks") {
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "К сдаче (${laggingTasks.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                        )
                                        laggingTasks.take(8).forEach { (_, task) ->
                                            val pct = (task.groupCompletionRate * 100f).roundToInt()
                                            val mine = task.studentRawValue.ifBlank { "пусто" }
                                            val delayStr = task.inferredDelayWeeks?.let { " · нед. ${it + 1}" }.orEmpty()
                                            val hint = if (task.cellColorText.isNotBlank()) {
                                                "${task.cellColorText}$delayStr"
                                            } else {
                                                "сдали $pct% · у нас «$mine»$delayStr"
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "• ${task.taskTitle} ($hint)",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                IconButton(
                                                    onClick = { onDismissSheetTask(task.taskTitle) },
                                                    modifier = Modifier.size(48.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.VisibilityOff,
                                                        contentDescription = "Скрыть ${task.taskTitle}",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                        if (laggingTasks.size > 8) {
                                            Text(
                                                text = "+ ещё ${laggingTasks.size - 8}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    CourseWidgetType.UPCOMING_EVENTS -> Unit
                }
            }
        }

        // Unified tasks / deadlines section with + Добавить (always visible even for empty courses)
        item(key = "tasks_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Задачи и дедлайны (${state.checklist.count { it.status != TaskStatus.DONE }})",
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onAddTask) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Добавить", maxLines = 1, softWrap = false)
                }
            }
        }
        if (state.checklist.isNotEmpty()) {
            items(state.checklist, key = { "cl_${it.id}" }) { item ->
                val daysStr = item.dueEpochDay?.let { due ->
                    val diff = (due - todayEpochDay).toInt()
                    when {
                        diff < 0 -> "просрочено ${-diff} д."
                        diff == 0 -> "сегодня"
                        diff == 1 -> "завтра"
                        else -> "через $diff д."
                    }
                }.orEmpty()
                val penaltyStr = if (item.hasLatePenalty) " · штраф" else ""
                val isDone = item.status == TaskStatus.DONE

                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = isDone,
                            onCheckedChange = { onToggleTask(item) },
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOf(item.kind.labelRu, daysStr).filter { it.isNotBlank() }.joinToString(" · ") + penaltyStr,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (item.hasLatePenalty && !isDone) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                        IconButton(onClick = { onDeleteTask(item.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Убрать")
                        }
                    }
                }
            }
        }

        // Collapsed-by-default "Заметки и контекст (N)"
        if (state.memories.isNotEmpty()) {
            item(key = "memories_card") {
                val today = remember { DateTimeUtils.currentEpochDay() }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandMemories = !expandMemories }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Заметки и контекст (${state.memories.size})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Icon(
                                imageVector = if (expandMemories) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AnimatedVisibility(visible = expandMemories) {
                            val activeIds = state.memories.map { it.id }.toSet()
                            val liveSelected = selectedMemoryIds.intersect(activeIds)
                            val expiredIds = state.memories
                                .filter { it.decayTier(today) == io.github.deedtm.omniterm.domain.model.MemoryDecayTier.EXPIRED }
                                .map { it.id }
                            Column(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (!memorySelectionMode) {
                                        TextButton(onClick = { memorySelectionMode = true }) {
                                            Text("Выбрать", maxLines = 1, softWrap = false)
                                        }
                                        if (expiredIds.isNotEmpty()) {
                                            TextButton(onClick = { onDeleteMemories(expiredIds) }) {
                                                Text("Убрать устаревшие (${expiredIds.size})", maxLines = 1, softWrap = false)
                                            }
                                        }
                                        TextButton(onClick = { confirmClearAllMemories = true }) {
                                            Text("Очистить все", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                                        }
                                    } else {
                                        val allSelected = liveSelected.size == activeIds.size && activeIds.isNotEmpty()
                                        TextButton(
                                            onClick = {
                                                selectedMemoryIds = if (allSelected) emptySet() else activeIds
                                            },
                                        ) {
                                            Text(if (allSelected) "Снять все" else "Выбрать все", maxLines = 1, softWrap = false)
                                        }
                                        Button(
                                            onClick = {
                                                onDeleteMemories(liveSelected.toList())
                                                selectedMemoryIds = emptySet()
                                                memorySelectionMode = false
                                            },
                                            enabled = liveSelected.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError,
                                            ),
                                        ) {
                                            Text("Удалить (${liveSelected.size})", maxLines = 1, softWrap = false)
                                        }
                                        TextButton(
                                            onClick = {
                                                memorySelectionMode = false
                                                selectedMemoryIds = emptySet()
                                            },
                                        ) {
                                            Text("Готово", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                                state.memories.forEach { entry ->
                                    val tier = entry.decayTier(today)
                                    val isChecked = entry.id in liveSelected
                                    Surface(
                                        color = if (memorySelectionMode && isChecked) {
                                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (memorySelectionMode) {
                                                    Modifier.clickable {
                                                        selectedMemoryIds = if (isChecked) {
                                                            selectedMemoryIds - entry.id
                                                        } else {
                                                            selectedMemoryIds + entry.id
                                                        }
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = if (memorySelectionMode) 4.dp else 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (memorySelectionMode) {
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = { checked ->
                                                        selectedMemoryIds = if (checked) {
                                                            selectedMemoryIds + entry.id
                                                        } else {
                                                            selectedMemoryIds - entry.id
                                                        }
                                                    },
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    if (entry.pinned) {
                                                        Icon(
                                                            Icons.Rounded.PushPin,
                                                            contentDescription = "Закреплено",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(13.dp),
                                                        )
                                                    }
                                                    Text(
                                                        text = "${entry.category.labelRu} · ${tier.labelRu}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                    )
                                                }
                                                Text(
                                                    text = entry.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (entry.detail.isNotBlank()) {
                                                    Text(
                                                        text = entry.detail,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 3,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            if (!memorySelectionMode) {
                                                var memMenuOpen by remember(entry.id) { mutableStateOf(false) }
                                                Box {
                                                    IconButton(
                                                        onClick = { memMenuOpen = true },
                                                        modifier = Modifier.size(48.dp),
                                                    ) {
                                                        Icon(
                                                            Icons.Outlined.MoreVert,
                                                            contentDescription = "Действия с заметкой",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    DropdownMenu(
                                                        expanded = memMenuOpen,
                                                        onDismissRequest = { memMenuOpen = false },
                                                    ) {
                                                        DropdownMenuItem(
                                                            text = { Text(if (entry.pinned) "Открепить" else "Закрепить") },
                                                            leadingIcon = {
                                                                Icon(
                                                                    if (entry.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                                                    contentDescription = null,
                                                                )
                                                            },
                                                            onClick = {
                                                                memMenuOpen = false
                                                                onToggleMemoryPin(entry)
                                                            },
                                                        )
                                                        DropdownMenuItem(
                                                            text = { Text("Закрыть") },
                                                            leadingIcon = { Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null) },
                                                            onClick = {
                                                                memMenuOpen = false
                                                                onResolveMemory(entry.id)
                                                            },
                                                        )
                                                        DropdownMenuItem(
                                                            text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                                                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                            onClick = {
                                                                memMenuOpen = false
                                                                onDeleteMemory(entry.id)
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsed-by-default "Правила курса" (replaces 3rd tab)
        item(key = "rules_card") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandRules = !expandRules }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Правила курса",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Icon(
                            imageVector = if (expandRules) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(visible = expandRules) {
                        val dismissedCount = state.subject?.rules?.dismissedSheetTaskTitles?.size ?: 0
                        RulesTab(
                            subject = state.subject,
                            onSave = onSaveRules,
                            dismissedSheetTasksCount = dismissedCount,
                            onRestoreDismissedTasks = onRestoreDismissedTasks,
                            onResetBlueprint = if (state.subject?.rules?.blueprint != null) {
                                { confirmResetBlueprint = true }
                            } else {
                                null
                            },
                            embedded = true,
                        )
                    }
                }
            }
        }
    }

    if (confirmClearAllMemories) {
        AlertDialog(
            onDismissRequest = { confirmClearAllMemories = false },
            title = { Text("Очистить все заметки?") },
            text = { Text("Все заметки и контекст этого курса (${state.memories.size}) будут удалены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAllMemories = false
                        memorySelectionMode = false
                        selectedMemoryIds = emptySet()
                        onDeleteAllMemories()
                    },
                ) { Text("Удалить все", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAllMemories = false }) { Text("Отмена") }
            },
        )
    }

    if (confirmResetBlueprint) {
        AlertDialog(
            onDismissRequest = { confirmResetBlueprint = false },
            title = { Text("Сбросить ИИ-настройку курса?") },
            text = { Text("Описание оценивания, правила проверки и порог зачёта для этого курса будут очищены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmResetBlueprint = false
                        onResetBlueprint()
                    },
                ) { Text("Сбросить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetBlueprint = false }) { Text("Отмена") }
            },
        )
    }

    confirmClearGradeSourceId?.let { srcId ->
        AlertDialog(
            onDismissRequest = { confirmClearGradeSourceId = null },
            title = { Text("Очистить данные таблицы?") },
            text = { Text("Баллы и рейтинг группы, сохранённые из этой таблицы, будут удалены до следующей синхронизации.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearGradeSourceId = null
                        onClearGradeSummary(srcId)
                    },
                ) { Text("Очистить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearGradeSourceId = null }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun ExamOnlyStatusCard(
    subject: Subject?,
    blueprint: io.github.deedtm.omniterm.domain.model.CourseBlueprint,
    materialsCount: Int,
    sourcesCount: Int,
    onClearGradingSummary: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (blueprint.assessmentFormat == AssessmentFormat.PASS_FAIL) "Подготовка к зачёту" else "Подготовка к экзамену",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
            val examLine = subject?.examEpochDay?.let { "Дата: ${formatEpochDayWithCountdown(it)}" }
                ?: "Дата экзамена не указана"
            Text(
                text = examLine,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            if (sourcesCount > 0 || materialsCount > 0) {
                Text(
                    text = "Подключено источников: $sourcesCount${if (materialsCount > 0) " · материалов: $materialsCount" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (blueprint.gradingSummary.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = blueprint.gradingSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClearGradingSummary, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Убрать описание",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusGradeCard(
    grade: io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary,
    blueprint: io.github.deedtm.omniterm.domain.model.CourseBlueprint,
    history: List<GradeHistoryPoint>,
    groupRoster: GroupRosterSnapshot?,
    showPeerComparison: Boolean,
    onOpenGroupRoster: (GroupRosterSnapshot) -> Unit,
    onClearAiNote: () -> Unit,
    onClearGradeSummary: () -> Unit,
) {
    val isColorMode = blueprint.scoringMode == CourseScoringMode.COLOR || grade.usesColorBasedGrading
    var cardMenuOpen by remember(grade.sourceId) { mutableStateOf(false) }
    val hasNoteToClear = grade.aiSummaryNote.isNotBlank() || blueprint.gradingSummary.isNotBlank()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    grade.sourceTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (groupRoster != null && groupRoster.peers.isNotEmpty()) {
                    FilterChip(
                        selected = false,
                        onClick = { onOpenGroupRoster(groupRoster) },
                        shape = CircleShape,
                        leadingIcon = { Icon(Icons.Outlined.Group, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = {
                            val rankStr = groupRoster.currentUserRank?.let { "#$it/${groupRoster.rankedCount}" } ?: "${groupRoster.peers.size}"
                            Text("Группа $rankStr", maxLines = 1, softWrap = false)
                        },
                    )
                }
                Box {
                    IconButton(
                        onClick = { cardMenuOpen = true },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = "Действия с данными таблицы",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = cardMenuOpen,
                        onDismissRequest = { cardMenuOpen = false },
                    ) {
                        if (hasNoteToClear) {
                            DropdownMenuItem(
                                text = { Text("Убрать комментарий ИИ") },
                                leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                                onClick = {
                                    cardMenuOpen = false
                                    onClearAiNote()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Очистить баллы и данные таблицы", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                cardMenuOpen = false
                                onClearGradeSummary()
                            },
                        )
                    }
                }
            }

            if (grade.matchedStudentDisplay.isBlank()) {
                Text(
                    text = "Строка не найдена — проверьте ФИО или колонки",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                val gradeMeta = listOfNotNull(
                    grade.gradeLabel.takeIf { it.isNotBlank() },
                    grade.admissionStatus.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (gradeMeta.isNotBlank()) {
                    Text(gradeMeta, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (isColorMode && grade.overallColorText.isNotBlank()) {
                CellColorStatusBadge(
                    colorScore = grade.overallColorScore,
                    colorText = grade.overallColorText,
                )
            } else {
                val studentScoreVal = grade.studentScore
                val threshold = if (blueprint.assessmentFormat == AssessmentFormat.PASS_FAIL) {
                    blueprint.passThresholdScore
                } else {
                    blueprint.targetThresholdScore ?: grade.maxScore
                }
                if (studentScoreVal != null && threshold != null) {
                    val thresholdLabel = if (blueprint.assessmentFormat == AssessmentFormat.PASS_FAIL) {
                        if (studentScoreVal >= threshold - 1e-6) "зачёт набран" else "порог зачёта"
                    } else {
                        "цель/макс"
                    }
                    Text(
                        text = "Баллы: ${formatNum(studentScoreVal)} / ${formatNum(threshold)} ($thresholdLabel)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (showPeerComparison && (grade.studentScore != null || grade.groupPeerCount > 0)) {
                    val clickMod = if (groupRoster != null && groupRoster.peers.isNotEmpty()) {
                        Modifier.clickable { onOpenGroupRoster(groupRoster) }
                    } else {
                        Modifier
                    }
                    androidx.compose.foundation.layout.Box(modifier = clickMod) {
                        GroupPercentileBar(
                            studentPercentile = grade.studentPercentile,
                            studentScore = grade.studentScore,
                            groupMedian = grade.groupMedian,
                            groupMax = grade.groupMax,
                            groupCode = grade.matchedGroup,
                            peerCount = grade.groupPeerCount,
                        )
                    }
                }
            }

            if (history.size >= 2) {
                ScoreHistoryChart(points = history)
            }

            val noteText = grade.aiSummaryNote.ifBlank { blueprint.gradingSummary }
            if (noteText.isNotBlank()) {
                Text(
                    text = noteText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MetricCard(
    metric: SubjectMetric,
    forecast: MetricPaceForecast?,
    onEdit: () -> Unit,
    onAdjust: (Double) -> Unit,
    onDelete: () -> Unit,
) {
    val status = forecast?.status ?: PaceStatus.UNKNOWN
    val accentColor = when (status) {
        PaceStatus.CRITICAL -> MaterialTheme.colorScheme.error
        PaceStatus.ACCELERATE -> MaterialTheme.colorScheme.primary
        PaceStatus.CLEARED,
        PaceStatus.ON_TRACK,
        PaceStatus.UNKNOWN,
        -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onEdit,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = metric.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (status != PaceStatus.UNKNOWN) {
                        Text(
                            text = status.labelRu,
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                            maxLines = 1,
                        )
                    } else if (metric.isHardBarrier) {
                        Text(
                            text = "Барьер",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
                val eff = metric.effectiveNumeric?.let { formatNum(it) } ?: metric.currentText.ifBlank { "—" }
                val tgt = metric.targetNumeric?.let { " / ${formatNum(it)}" }.orEmpty()
                val adj = if (metric.manualAdjustment != 0.0) {
                    val sign = if (metric.manualAdjustment > 0) "+" else "-"
                    " ($sign${formatNum(abs(metric.manualAdjustment))} доп.)"
                } else {
                    ""
                }
                Text(
                    text = "$eff$tgt ${metric.unit}$adj",
                    style = MaterialTheme.typography.bodyMedium,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val paceParts = buildList {
                    if (metric.id.startsWith("bp_") || metric.linkedSourceId != null) {
                        add("из таблицы")
                    }
                    forecast?.observedPerWeek?.let { add("темп ~${formatNum(it)}/нед") }
                    forecast?.requiredPerWeek?.takeIf { it > 0.0 }?.let { add("нужно ${formatNum(it)}/нед") }
                }
                if (paceParts.isNotEmpty()) {
                    Text(
                        text = paceParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onAdjust(-1.0) }) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Уменьшить ${metric.title} на 1", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onAdjust(1.0) }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Увеличить ${metric.title} на 1", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить ${metric.title}", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SourcesTab(
    state: SubjectDetailUiState,
    onAddUrl: () -> Unit,
    onAddNote: () -> Unit,
    onPickLocalFile: () -> Unit,
    onSyncSource: (String) -> Unit,
    onSelectTab: (DataSource, String) -> Unit,
    onEditMapping: (DataSource) -> Unit,
    onNormalizeWithAi: (String) -> Unit,
    onClearMaterialSummary: (String) -> Unit,
    onDeleteSource: (DataSource) -> Unit,
    onOpenTelegramBindings: () -> Unit,
) {
    val materialsBySource = state.materials.associateBy { it.sourceId }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                val compactPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                Button(onClick = onAddUrl, shape = CircleShape, contentPadding = compactPadding, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Link, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ссылка", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onPickLocalFile, shape = CircleShape, contentPadding = compactPadding, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.FileOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Файл", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onAddNote, shape = CircleShape, contentPadding = compactPadding, modifier = Modifier.weight(1f)) {
                    Icon(Icons.AutoMirrored.Outlined.Notes, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Текст", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (state.allTelegramStreams.isNotEmpty()) {
            item(key = "tg_bindings") {
                Surface(
                    onClick = onOpenTelegramBindings,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Telegram-чаты курса",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = if (state.linkedTelegramStreams.isEmpty()) {
                                    "Автоопределение (нажмите, чтобы привязать)"
                                } else {
                                    state.linkedTelegramStreams.joinToString(", ") { it.displayTitle }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "Изменить",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        if (state.sources.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Источников нет",
                    subtitle = "Добавьте ссылку на таблицу или сайт, локальный документ или заметку.",
                )
            }
        } else {
            items(state.sources, key = { it.id }) { source ->
                val mat = materialsBySource[source.id]
                var tabMenuExpanded by remember { mutableStateOf(false) }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    source.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${source.type.labelRu} · ${syncStatusLabelRu(source.syncStatus)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (source.syncStatus == SyncStatus.ERROR) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onSyncSource(source.id) }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
                            }
                            IconButton(onClick = { onDeleteSource(source) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Удалить ${source.title}")
                            }
                        }

                        source.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (source.availableTabs.size > 1) {
                                Box {
                                    OutlinedButton(onClick = { tabMenuExpanded = true }) {
                                        Text(
                                            text = source.selectedTab ?: "Вкладка",
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = tabMenuExpanded,
                                        onDismissRequest = { tabMenuExpanded = false },
                                    ) {
                                        source.availableTabs.forEach { tab ->
                                            DropdownMenuItem(
                                                text = { Text(tab) },
                                                onClick = {
                                                    tabMenuExpanded = false
                                                    onSelectTab(source, tab)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            if (source.type == SourceType.GOOGLE_SHEET_GRADES || source.type == SourceType.GOOGLE_SHEET_SYLLABUS) {
                                TextButton(onClick = { onEditMapping(source) }) {
                                    Text("Колонки", maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        if (mat != null) {
                            if (mat.compactSummary.isNotBlank()) {
                                Text(
                                    text = mat.compactSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { onNormalizeWithAi(source.id) },
                                    enabled = !state.isBusy && !state.isAiBusy,
                                ) {
                                    Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("AI-сводка", maxLines = 1, softWrap = false)
                                }
                                if (mat.compactSummary.isNotBlank()) {
                                    TextButton(onClick = { onClearMaterialSummary(source.id) }) {
                                        Text("Очистить сводку", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RulesTab(
    subject: Subject?,
    onSave: (CourseImportance, AssessmentFormat, String) -> Unit,
    dismissedSheetTasksCount: Int = 0,
    onRestoreDismissedTasks: (() -> Unit)? = null,
    onResetBlueprint: (() -> Unit)? = null,
    embedded: Boolean = false,
) {
    if (subject == null) return

    var importance by remember(subject.id, subject.rules.importance) { mutableStateOf(subject.rules.importance) }
    var assessmentFormat by remember(subject.id, subject.effectiveAssessmentFormat) { mutableStateOf(subject.effectiveAssessmentFormat) }
    var freeform by remember(subject.id, subject.rules.freeformNotes) { mutableStateOf(subject.rules.freeformNotes) }

    LaunchedEffect(subject.id, importance, assessmentFormat, freeform) {
        val changed = importance != subject.rules.importance ||
            assessmentFormat != subject.effectiveAssessmentFormat ||
            freeform.trim() != subject.rules.freeformNotes.trim()
        if (changed) {
            kotlinx.coroutines.delay(450L)
            onSave(importance, assessmentFormat, freeform)
        }
    }

    val colModifier = if (embedded) {
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    } else {
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    }

    Column(
        modifier = colModifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Формат сдачи", style = MaterialTheme.typography.titleMedium)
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
        Text("Важность предмета", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CourseImportance.entries.forEach { imp ->
                FilterChip(
                    selected = importance == imp,
                    shape = CircleShape,
                    onClick = { importance = imp },
                    label = { Text(imp.labelRu, maxLines = 1, softWrap = false) },
                )
            }
        }
        OutlinedTextField(
            value = freeform,
            onValueChange = { freeform = it },
            label = { Text("Правила курса") },
            placeholder = { Text("Пороги допуска, устные баллы, штрафы, условия автомата...") },
            minLines = 5,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "Изменения сохраняются автоматически",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (dismissedSheetTasksCount > 0 && onRestoreDismissedTasks != null) {
            TextButton(onClick = onRestoreDismissedTasks) {
                Text(
                    text = "Показать скрытые пункты ($dismissedSheetTasksCount)",
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        if (onResetBlueprint != null) {
            TextButton(onClick = onResetBlueprint) {
                Text(
                    text = "Сбросить ИИ-настройку курса",
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun syncStatusLabelRu(status: SyncStatus): String = when (status) {
    SyncStatus.NEVER_SYNCED -> "Не обновлялся"
    SyncStatus.SYNCING -> "Обновляется..."
    SyncStatus.SYNCED -> "Обновлён"
    SyncStatus.NEEDS_SCHEMA_REVIEW -> "Нужна проверка колонок"
    SyncStatus.ERROR -> "Ошибка"
}

private fun formatNum(value: Double): String {
    return if (abs(value - value.toLong()) < 0.05) {
        value.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment
}
