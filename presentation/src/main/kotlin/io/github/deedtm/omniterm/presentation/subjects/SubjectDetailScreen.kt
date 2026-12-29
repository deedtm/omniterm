package io.github.deedtm.omniterm.presentation.subjects

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.github.deedtm.omniterm.presentation.components.OmniEditorSheet
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsNavRow
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel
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
    val rawState by viewModel.uiState.collectAsStateWithLifecycle()
    val debugOverrides by io.github.deedtm.omniterm.presentation.debug.DebugUiPreviewBridge.overrides.collectAsStateWithLifecycle()
    val dbgTg = debugOverrides?.subjectDetailTelegramPreview
    val state = if (dbgTg == null) {
        rawState
    } else {
        rawState.copy(
            allTelegramStreams = dbgTg.streams,
            telegramBindings = dbgTg.bindings,
            linkedTelegramStreams = dbgTg.streams.filter { dbgTg.bindings[it.streamKey] == subjectId },
        )
    }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    var showEditSubject by remember { mutableStateOf(false) }
    var showAddUrlDialog by remember { mutableStateOf(false) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showAddDeadlineDialog by remember { mutableStateOf(false) }
    var showMetricDialog by remember { mutableStateOf(false) }
    var showRefineDialog by remember { mutableStateOf(false) }
    var showTelegramBindDialog by remember(dbgTg?.openBindDialog) { mutableStateOf(dbgTg?.openBindDialog ?: false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var editingMetric by remember { mutableStateOf<SubjectMetric?>(null) }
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
                        text = state.subject?.name ?: "Курс",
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
                    val currentSubj = state.subject
                    if (currentSubj != null) {
                        val currentLifecycle = currentSubj.rules.lifecycleStatus
                        val currentTemp = currentSubj.rules.manualTemperature
                        Box {
                            IconButton(onClick = { showTopMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Ещё")
                            }
                            DropdownMenu(
                                expanded = showTopMenu,
                                onDismissRequest = { showTopMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (state.isBlueprintAiCompiled) "Уточнить с ИИ" else "Настроить с ИИ") },
                                    leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                                    enabled = !state.isBusy && !state.isAiBusy,
                                    onClick = {
                                        showTopMenu = false
                                        if (state.isBlueprintAiCompiled) {
                                            showRefineDialog = true
                                        } else {
                                            viewModel.compileBlueprintWithAi("", null, null)
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Изменить курс") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        showTopMenu = false
                                        showEditSubject = true
                                    },
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                CourseLifecycleStatus.entries.forEach { lc ->
                                    if (lc != currentLifecycle) {
                                        DropdownMenuItem(
                                            text = { Text("Статус: ${lc.labelRu}") },
                                            onClick = {
                                                showTopMenu = false
                                                viewModel.setLifecycleStatus(lc)
                                            },
                                        )
                                    }
                                }
                                if (currentLifecycle != CourseLifecycleStatus.COMPLETED) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (currentTemp == null) "Приоритет: Авто ✓" else "Приоритет: Авто",
                                            )
                                        },
                                        onClick = {
                                            showTopMenu = false
                                            viewModel.setManualTemperature(null)
                                        },
                                    )
                                    listOf(
                                        CourseTemperature.CALM,
                                        CourseTemperature.ATTENTION,
                                        CourseTemperature.BURNING,
                                    ).forEach { temp ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (currentTemp == temp) "Приоритет: ${temp.labelRu} ✓" else "Приоритет: ${temp.labelRu}",
                                                )
                                            },
                                            onClick = {
                                                showTopMenu = false
                                                viewModel.setManualTemperature(temp)
                                            },
                                        )
                                    }
                                }
                            }
                        }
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
                    onEditMetric = { m ->
                        editingMetric = m
                        showMetricDialog = true
                    },
                    onAdjustMetric = viewModel::adjustMetricManual,
                    onAddTask = { showAddDeadlineDialog = true },
                    onToggleTask = viewModel::toggleTask,
                    onDeleteTask = viewModel::deleteTask,
                    onOpenSourcesTab = { selectedTab = 1 },
                    onOpenEditSubject = { showEditSubject = true },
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
        val tgSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTelegramBindDialog = false },
            sheetState = tgSheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Telegram-чаты курса", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { showTelegramBindDialog = false }) {
                        Text("Готово", maxLines = 1, softWrap = false)
                    }
                }
                if (state.allTelegramStreams.isEmpty()) {
                    Text(
                        text = "Чатов пока нет. Выбери учебную папку в Настройках.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    SettingsGroupCard(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        state.allTelegramStreams.forEachIndexed { idx, stream ->
                            val isBoundHere = state.telegramBindings[stream.streamKey] == subjectId
                            if (idx > 0) SettingsDivider(startIndent = 52.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.toggleTelegramStreamBinding(stream.streamKey) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isBoundHere,
                                    onCheckedChange = { viewModel.toggleTelegramStreamBinding(stream.streamKey) },
                                )
                                Text(
                                    text = stream.displayTitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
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
            onDelete = editingMetric?.let { m ->
                {
                    viewModel.deleteMetric(m.id)
                    showMetricDialog = false
                    editingMetric = null
                }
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun OverviewTab(
    state: SubjectDetailUiState,
    onEditMetric: (SubjectMetric) -> Unit,
    onAdjustMetric: (SubjectMetric, Double) -> Unit,
    onAddTask: () -> Unit,
    onToggleTask: (StudyChecklistItem) -> Unit,
    onDeleteTask: (String) -> Unit,
    onOpenSourcesTab: () -> Unit,
    onOpenEditSubject: () -> Unit,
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
    var showMemoriesSheet by remember { mutableStateOf(false) }
    var showRulesSheet by remember { mutableStateOf(false) }
    var confirmResetBlueprint by remember { mutableStateOf(false) }
    var confirmClearGradeSourceId by remember { mutableStateOf<String?>(null) }

    val termEnd = state.termEndEpochDay
    val showSubmissionDays = state.subject?.isCompleted != true && (termEnd == null || todayEpochDay <= termEnd)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hdr_meta") {
            val formatBadge = state.subject?.displayTargetLabel ?: blueprint.assessmentFormat.labelRu
            val subDays = state.subject?.submissionDaysOfWeek.orEmpty()
            val examTag = state.subject?.examEpochDay?.let { formatEpochDayWithCountdown(it) }
            val currentLifecycle = state.subject?.rules?.lifecycleStatus ?: CourseLifecycleStatus.ACTIVE
            val currentTemp = state.subject?.rules?.manualTemperature
            val isPassFail = state.subject?.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL
            val metaLine = buildList {
                if (isPassFail && examTag != null && formatBadge.equals("Зачёт", ignoreCase = true)) {
                    add("Зачёт $examTag")
                } else {
                    add(formatBadge)
                    if (examTag != null) {
                        val dayLabel = if (isPassFail) "зачёт" else "экз."
                        add("$dayLabel $examTag")
                    }
                }
                if (subDays.isNotEmpty() && showSubmissionDays) {
                    add("сдача: ${subDays.mapNotNull { DOW_SHORT[it] }.joinToString(", ")}")
                }
            }.joinToString(" · ")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenEditSubject)
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (currentLifecycle != CourseLifecycleStatus.ACTIVE) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = currentLifecycle.labelRu,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (currentLifecycle != CourseLifecycleStatus.COMPLETED &&
                    currentTemp != null &&
                    !(currentLifecycle == CourseLifecycleStatus.RELAXED && currentTemp == CourseTemperature.CALM)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = currentTemp.labelRu,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Изменить параметры курса",
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        if (state.sources.isEmpty() && state.metrics.isEmpty() && state.checklist.isEmpty() &&
            state.subject?.examEpochDay == null && !state.isBlueprintAiCompiled
        ) {
            item {
                EmptyStateCard(
                    title = "Источников нет",
                    subtitle = "Подключи таблицу, файл или заметку.",
                    actionLabel = "К источникам",
                    onAction = onOpenSourcesTab,
                )
            }
        } else {
            visibleWidgets.forEach { widget ->
                when (widget.type) {
                    CourseWidgetType.STATUS -> {
                        val gradeSheets = state.grades.filter { it.syllabusRowsSummary.isEmpty() }
                        if (gradeSheets.isEmpty() || (blueprint.scoringMode == CourseScoringMode.EXAM_ONLY && gradeSheets.none { it.matchedStudentDisplay.isBlank() })) {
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
                            item(key = "w_pace_group") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SectionHeader(title = widget.type.defaultTitleRu)
                                    SettingsGroupCard {
                                        state.metrics.forEachIndexed { idx, m ->
                                            if (idx > 0) SettingsDivider()
                                            MetricRow(
                                                metric = m,
                                                forecast = state.metricForecasts[m.id],
                                                onEdit = { onEditMetric(m) },
                                                onAdjust = { delta -> onAdjustMetric(m, delta) },
                                            )
                                        }
                                    }
                                }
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
                                SettingsGroupCard {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "К сдаче (${laggingTasks.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                        )
                                    }
                                    laggingTasks.take(8).forEachIndexed { idx, (_, task) ->
                                        if (idx > 0) SettingsDivider()
                                        val pct = (task.groupCompletionRate * 100f).roundToInt()
                                        val mine = task.studentRawValue.ifBlank { "пусто" }
                                        val delayStr = task.inferredDelayWeeks?.let { " · нед. ${it + 1}" }.orEmpty()
                                        val hint = if (task.cellColorText.isNotBlank()) {
                                            "${task.cellColorText}$delayStr"
                                        } else {
                                            "сдали $pct% · ты: $mine$delayStr"
                                        }
                                        var rowMenuOpen by remember(task.taskTitle) { mutableStateOf(false) }
                                        Box(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .combinedClickable(
                                                        onClick = {},
                                                        onLongClick = { rowMenuOpen = true },
                                                    )
                                                    .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        text = task.taskTitle,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = hint,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { rowMenuOpen = true },
                                                    modifier = Modifier.size(40.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.MoreVert,
                                                        contentDescription = "Действия",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                            DropdownMenu(
                                                expanded = rowMenuOpen,
                                                onDismissRequest = { rowMenuOpen = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Скрыть") },
                                                    leadingIcon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                                                    onClick = {
                                                        rowMenuOpen = false
                                                        onDismissSheetTask(task.taskTitle)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    if (laggingTasks.size > 8) {
                                        Text(
                                            text = "+ ещё ${laggingTasks.size - 8}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    CourseWidgetType.UPCOMING_EVENTS -> Unit
                }
            }
        }

        // Unified tasks / deadlines section in one grouped card
        item(key = "tasks_group") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val openCount = state.checklist.count { it.status != TaskStatus.DONE }
                    val doneCount = state.checklist.size - openCount
                    Text(
                        text = when {
                            openCount > 0 && doneCount > 0 -> "Задачи · осталось $openCount"
                            openCount > 0 -> "Задачи ($openCount)"
                            doneCount > 0 -> "Задачи · готово $doneCount"
                            else -> "Задачи"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    TextButton(onClick = onAddTask) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Добавить", maxLines = 1, softWrap = false)
                    }
                }
                SettingsGroupCard {
                    if (state.checklist.isEmpty()) {
                        Text(
                            text = "Задач пока нет",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    } else {
                        state.checklist.forEachIndexed { idx, item ->
                            if (idx > 0) SettingsDivider(startIndent = 52.dp)
                            val isDone = item.status == TaskStatus.DONE
                            val daysStr = if (isDone) {
                                if (item.dueEpochDay != null) "готово" else ""
                            } else {
                                item.dueEpochDay?.let { due ->
                                    val diff = (due - todayEpochDay).toInt()
                                    when {
                                        diff < 0 -> "просрочено ${-diff} д."
                                        diff == 0 -> "сегодня"
                                        diff == 1 -> "завтра"
                                        else -> "через $diff д."
                                    }
                                }.orEmpty()
                            }
                            val penaltyStr = if (!isDone && item.hasLatePenalty) " · штраф" else ""
                            var taskMenuOpen by remember(item.id) { mutableStateOf(false) }

                            Box(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { onToggleTask(item) },
                                            onLongClick = { taskMenuOpen = true },
                                        )
                                        .padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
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
                                    IconButton(
                                        onClick = { taskMenuOpen = true },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.MoreVert,
                                            contentDescription = "Действия",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = taskMenuOpen,
                                    onDismissRequest = { taskMenuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            taskMenuOpen = false
                                            onDeleteTask(item.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Single clean navigation card replacing both bottom accordions
        item(key = "course_manage_card") {
            val dismissedCount = state.subject?.rules?.dismissedSheetTaskTitles?.size ?: 0
            val importanceLabel = state.subject?.rules?.importance?.labelRu ?: "Обычный"
            val rulesSubtitle = buildList {
                add("Важность: $importanceLabel")
                if (dismissedCount > 0) add("скрыто $dismissedCount")
            }.joinToString(" · ")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsSectionLabel("Дополнительно")
                SettingsGroupCard {
                    if (state.memories.isNotEmpty()) {
                        SettingsNavRow(
                            title = "Заметки и контекст",
                            subtitle = "Факты и договорённости курса",
                            badgeText = "${state.memories.size}",
                            icon = Icons.AutoMirrored.Outlined.Notes,
                            onClick = { showMemoriesSheet = true },
                        )
                        SettingsDivider(startIndent = 66.dp)
                    }
                    SettingsNavRow(
                        title = "Правила курса",
                        subtitle = rulesSubtitle,
                        icon = Icons.Outlined.Tune,
                        onClick = { showRulesSheet = true },
                    )
                }
            }
        }
    }

    if (showMemoriesSheet) {
        CourseMemoriesSheet(
            memories = state.memories,
            onTogglePin = onToggleMemoryPin,
            onResolve = onResolveMemory,
            onDelete = onDeleteMemory,
            onDeleteMany = onDeleteMemories,
            onDeleteAll = onDeleteAllMemories,
            onDismiss = { showMemoriesSheet = false },
        )
    }

    if (showRulesSheet && state.subject != null) {
        val dismissedCount = state.subject.rules.dismissedSheetTaskTitles.size
        CourseRulesSheet(
            subject = state.subject,
            dismissedSheetTasksCount = dismissedCount,
            onSave = onSaveRules,
            onRestoreDismissedTasks = onRestoreDismissedTasks,
            onResetBlueprint = if (state.subject.rules.blueprint != null) {
                {
                    showRulesSheet = false
                    confirmResetBlueprint = true
                }
            } else {
                null
            },
            onDismiss = { showRulesSheet = false },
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
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (blueprint.assessmentFormat == AssessmentFormat.PASS_FAIL) "Подготовка к зачёту" else "Подготовка к экзамену",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (blueprint.gradingSummary.isNotBlank()) {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = "Действия",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Убрать описание") },
                                leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onClearGradingSummary()
                                },
                            )
                        }
                    }
                }
            }
            val examLine = subject?.examEpochDay?.let { "Дата: ${formatEpochDayWithCountdown(it)}" }
                ?: if (blueprint.assessmentFormat == AssessmentFormat.PASS_FAIL) "Дата зачёта не указана" else "Дата экзамена не указана"
            Text(
                text = examLine,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(end = 10.dp),
            )
            if (sourcesCount > 0 || materialsCount > 0) {
                Text(
                    text = "Подключено источников: $sourcesCount${if (materialsCount > 0) " · материалов: $materialsCount" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }
            if (blueprint.gradingSummary.isNotBlank()) {
                Text(
                    text = blueprint.gradingSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 10.dp),
                )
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
                                text = {
                                    Text(if (grade.aiSummaryNote.isNotBlank()) "Убрать комментарий ИИ" else "Убрать описание")
                                },
                                leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                                onClick = {
                                    cardMenuOpen = false
                                    onClearAiNote()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Очистить данные", color = MaterialTheme.colorScheme.error) },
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
                    text = "Строка не найдена — проверь ФИО или колонки",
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
                if (studentScoreVal != null) {
                    val isPassFail = blueprint.assessmentFormat == AssessmentFormat.PASS_FAIL
                    val maxForDisplay = if (isPassFail && threshold != null && grade.maxScore != null && grade.maxScore!! > threshold + 1e-6) {
                        grade.maxScore
                    } else {
                        threshold
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (maxForDisplay != null) {
                                "${formatNum(studentScoreVal)} / ${formatNum(maxForDisplay)}"
                            } else {
                                formatNum(studentScoreVal)
                            },
                            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (isPassFail && threshold != null) {
                            val alreadyLabeledPass = grade.gradeLabel.contains("зачт", ignoreCase = true)
                            val passText = when {
                                maxForDisplay != null && maxForDisplay > threshold + 1e-6 ->
                                    if (studentScoreVal >= threshold - 1e-6) "порог ${formatNum(threshold)}" else "зачёт от ${formatNum(threshold)}"
                                studentScoreVal >= threshold - 1e-6 && !alreadyLabeledPass -> "зачёт набран"
                                studentScoreVal < threshold - 1e-6 -> "порог зачёта"
                                else -> "порог ${formatNum(threshold)}"
                            }
                            Text(
                                text = passText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                }
                if (showPeerComparison && (grade.studentScore != null || grade.groupPeerCount > 0)) {
                    val hasPeerBar = grade.studentPercentile != null || grade.groupPeerCount > 0
                    val clickMod = if (groupRoster != null && groupRoster.peers.isNotEmpty()) {
                        Modifier.clickable { onOpenGroupRoster(groupRoster) }
                    } else {
                        Modifier
                    }
                    if (hasPeerBar) {
                        androidx.compose.foundation.layout.Box(modifier = clickMod) {
                            GroupPercentileBar(
                                studentPercentile = grade.studentPercentile,
                                studentScore = grade.studentScore,
                                groupMedian = grade.groupMedian,
                                groupMax = grade.groupMax,
                                groupCode = grade.matchedGroup,
                                peerCount = grade.groupPeerCount,
                                showScoreLabel = false,
                            )
                        }
                    } else if (threshold != null && grade.studentScore != null && threshold > 0.0) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (grade.studentScore!! / threshold).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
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

            if (groupRoster != null && groupRoster.peers.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenGroupRoster(groupRoster) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Group,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    val footerParts = buildList {
                        val rankText = groupRoster.currentUserRank?.let { "Место #$it из ${groupRoster.rankedCount}" }
                            ?: "${groupRoster.peers.size} чел. в группе"
                        add(rankText)
                        if (grade.groupMedian == null) {
                            groupRoster.medianScore?.let { add("мед. ${formatNum(it)}") }
                        }
                    }
                    Text(
                        text = footerParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricRow(
    metric: SubjectMetric,
    forecast: MetricPaceForecast?,
    onEdit: () -> Unit,
    onAdjust: (Double) -> Unit,
) {
    val status = forecast?.status ?: PaceStatus.UNKNOWN
    val statusColor = when (status) {
        PaceStatus.CRITICAL -> MaterialTheme.colorScheme.error
        PaceStatus.ACCELERATE -> MaterialTheme.colorScheme.primary
        PaceStatus.CLEARED,
        PaceStatus.ON_TRACK,
        PaceStatus.UNKNOWN,
        -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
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
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (status != PaceStatus.UNKNOWN) {
                    Text(
                        text = status.labelRu,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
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
                color = MaterialTheme.colorScheme.onSurface,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    var addMenuOpen by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.sources.isEmpty()) "Источники" else "Источники (${state.sources.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Box {
                    TextButton(onClick = { addMenuOpen = true }) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Добавить", maxLines = 1, softWrap = false)
                    }
                    DropdownMenu(
                        expanded = addMenuOpen,
                        onDismissRequest = { addMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Ссылка") },
                            leadingIcon = { Icon(Icons.Outlined.Link, null) },
                            onClick = {
                                addMenuOpen = false
                                onAddUrl()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Файл") },
                            leadingIcon = { Icon(Icons.Outlined.FileOpen, null) },
                            onClick = {
                                addMenuOpen = false
                                onPickLocalFile()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Текст") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Notes, null) },
                            onClick = {
                                addMenuOpen = false
                                onAddNote()
                            },
                        )
                    }
                }
            }
        }

        if (state.allTelegramStreams.isNotEmpty()) {
            item(key = "tg_bindings") {
                SettingsGroupCard {
                    SettingsNavRow(
                        title = "Telegram-чаты курса",
                        subtitle = if (state.linkedTelegramStreams.isEmpty()) {
                            "Автоопределение"
                        } else {
                            state.linkedTelegramStreams.joinToString(", ") { it.displayTitle }
                        },
                        icon = Icons.Outlined.Forum,
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onOpenTelegramBindings,
                    )
                }
            }
        }

        if (state.sources.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Источников нет",
                    subtitle = "Добавь таблицу, сайт, файл или заметку.",
                )
            }
        } else {
            items(state.sources, key = { it.id }) { source ->
                val mat = materialsBySource[source.id]
                var tabMenuExpanded by remember { mutableStateOf(false) }
                var srcMenuExpanded by remember(source.id) { mutableStateOf(false) }
                val isSheet = source.type == SourceType.GOOGLE_SHEET_GRADES || source.type == SourceType.GOOGLE_SHEET_SYLLABUS

                Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { srcMenuExpanded = true },
                        ),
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onSyncSource(source.id) }) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
                                }
                                IconButton(onClick = { srcMenuExpanded = true }) {
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        contentDescription = "Действия",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        source.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                            val cleanErr = when {
                                err.contains("Unable to resolve host", ignoreCase = true) ||
                                    err.contains("UnknownHostException", ignoreCase = true) ->
                                    "Нет связи с сервером — проверь интернет или ссылку"
                                err.contains("SocketTimeoutException", ignoreCase = true) ||
                                    err.contains("timed out", ignoreCase = true) ->
                                    "Сервер не ответил вовремя"
                                else -> err
                            }
                            Text(cleanErr, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }

                        if (source.availableTabs.size > 1) {
                            Box {
                                Surface(
                                    onClick = { tabMenuExpanded = true },
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = CircleShape,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Лист: ${source.selectedTab ?: "Вкладка"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Icon(
                                            Icons.Outlined.ArrowDropDown,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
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

                        if (mat != null && mat.compactSummary.isNotBlank()) {
                            Text(
                                text = mat.compactSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                DropdownMenu(
                    expanded = srcMenuExpanded,
                    onDismissRequest = { srcMenuExpanded = false },
                ) {
                    if (isSheet) {
                        DropdownMenuItem(
                            text = { Text("Колонки") },
                            onClick = {
                                srcMenuExpanded = false
                                onEditMapping(source)
                            },
                        )
                    }
                    if (mat != null) {
                        DropdownMenuItem(
                            text = { Text("AI-сводка") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                            enabled = !state.isBusy && !state.isAiBusy,
                            onClick = {
                                srcMenuExpanded = false
                                onNormalizeWithAi(source.id)
                            },
                        )
                        if (mat.compactSummary.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Очистить сводку") },
                                leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                                onClick = {
                                    srcMenuExpanded = false
                                    onClearMaterialSummary(source.id)
                                },
                            )
                        }
                    }
                    DropdownMenuItem(
                        text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            srcMenuExpanded = false
                            onDeleteSource(source)
                        },
                    )
                }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CourseMemoriesSheet(
    memories: List<SubjectMemoryEntry>,
    onTogglePin: (SubjectMemoryEntry) -> Unit,
    onResolve: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteMany: (List<String>) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { DateTimeUtils.currentEpochDay() }
    val expiredIds = remember(memories, today) {
        memories.filter { it.decayTier(today) == io.github.deedtm.omniterm.domain.model.MemoryDecayTier.EXPIRED }.map { it.id }
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val activeIds = memories.map { it.id }.toSet()
    val liveSelected = selectedIds.intersect(activeIds)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selectionMode) "Выбрано: ${liveSelected.size}" else "Заметки и контекст",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (selectionMode) {
                    val allSelected = liveSelected.size == activeIds.size && activeIds.isNotEmpty()
                    TextButton(onClick = { selectedIds = if (allSelected) emptySet() else activeIds }) {
                        Text(if (allSelected) "Снять" else "Все", maxLines = 1, softWrap = false)
                    }
                    TextButton(
                        enabled = liveSelected.isNotEmpty(),
                        onClick = {
                            onDeleteMany(liveSelected.toList())
                            selectedIds = emptySet()
                            selectionMode = false
                        },
                    ) {
                        Text(
                            "Удалить",
                            color = if (liveSelected.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    TextButton(onClick = { selectionMode = false; selectedIds = emptySet() }) {
                        Text("Готово", maxLines = 1, softWrap = false)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Действия")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Выбрать") },
                                    onClick = {
                                        menuOpen = false
                                        selectionMode = true
                                    },
                                )
                                if (expiredIds.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Убрать устаревшие (${expiredIds.size})") },
                                        onClick = {
                                            menuOpen = false
                                            onDeleteMany(expiredIds)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Очистить все", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuOpen = false
                                        confirmClearAll = true
                                    },
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = "Закрыть")
                        }
                    }
                }
            }

            if (memories.isEmpty()) {
                Text(
                    text = "Заметок пока нет",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(memories, key = { it.id }) { entry ->
                        val tier = entry.decayTier(today)
                        val isChecked = entry.id in liveSelected
                        val tierSuffix = if (tier != io.github.deedtm.omniterm.domain.model.MemoryDecayTier.FRESH) {
                            " · ${tier.labelRu}"
                        } else {
                            ""
                        }
                        var rowMenuOpen by remember(entry.id) { mutableStateOf(false) }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = if (selectionMode && isChecked) {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                selectedIds = if (isChecked) selectedIds - entry.id else selectedIds + entry.id
                                            }
                                        },
                                        onLongClick = { if (!selectionMode) rowMenuOpen = true },
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = if (selectionMode) 4.dp else 14.dp, end = if (selectionMode) 14.dp else 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (selectionMode) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selectedIds = if (checked) selectedIds + entry.id else selectedIds - entry.id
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
                                                text = "${entry.category.labelRu}$tierSuffix",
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
                                    if (!selectionMode) {
                                        IconButton(onClick = { rowMenuOpen = true }, modifier = Modifier.size(40.dp)) {
                                            Icon(
                                                Icons.Outlined.MoreVert,
                                                contentDescription = "Действия",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (!selectionMode) {
                                DropdownMenu(expanded = rowMenuOpen, onDismissRequest = { rowMenuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(if (entry.pinned) "Открепить" else "Закрепить") },
                                        leadingIcon = {
                                            Icon(
                                                if (entry.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            rowMenuOpen = false
                                            onTogglePin(entry)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Закрыть") },
                                        leadingIcon = { Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null) },
                                        onClick = {
                                            rowMenuOpen = false
                                            onResolve(entry.id)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            rowMenuOpen = false
                                            onDelete(entry.id)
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

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Очистить все заметки?") },
            text = { Text("Все заметки и контекст этого курса (${memories.size}) будут удалены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        selectionMode = false
                        selectedIds = emptySet()
                        onDeleteAll()
                        onDismiss()
                    },
                ) { Text("Удалить все", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun CourseRulesSheet(
    subject: Subject,
    dismissedSheetTasksCount: Int,
    onSave: (CourseImportance, AssessmentFormat, String) -> Unit,
    onRestoreDismissedTasks: () -> Unit,
    onResetBlueprint: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var importance by remember(subject.id, subject.rules.importance) { mutableStateOf(subject.rules.importance) }
    val assessmentFormat = subject.effectiveAssessmentFormat
    var freeform by remember(subject.id, subject.rules.freeformNotes) { mutableStateOf(subject.rules.freeformNotes) }

    fun saveAndClose() {
        val changed = importance != subject.rules.importance ||
            freeform.trim() != subject.rules.freeformNotes.trim()
        if (changed) {
            onSave(importance, assessmentFormat, freeform)
        }
        onDismiss()
    }

    OmniEditorSheet(
        title = "Правила курса",
        confirmLabel = "Готово",
        onDismiss = ::saveAndClose,
        onConfirm = ::saveAndClose,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Важность курса",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp),
            )
            val entries = CourseImportance.entries
            ExpressiveSegmentedTabs(
                tabs = entries.map { it.labelRu },
                selectedIndex = entries.indexOf(importance).coerceAtLeast(0),
                onSelect = { idx -> importance = entries[idx] },
            )
        }

        OutlinedTextField(
            value = freeform,
            onValueChange = { freeform = it },
            label = { Text("Заметки и условия") },
            placeholder = { Text("Пороги, штрафы, особые условия...") },
            minLines = 4,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        if ((dismissedSheetTasksCount > 0) || onResetBlueprint != null) {
            SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                if (dismissedSheetTasksCount > 0) {
                    SettingsNavRow(
                        title = "Показать скрытые пункты ($dismissedSheetTasksCount)",
                        showChevron = false,
                        titleColor = MaterialTheme.colorScheme.primary,
                        onClick = onRestoreDismissedTasks,
                    )
                    if (onResetBlueprint != null) {
                        SettingsDivider()
                    }
                }
                if (onResetBlueprint != null) {
                    SettingsNavRow(
                        title = "Сбросить ИИ-настройку курса",
                        showChevron = false,
                        titleColor = MaterialTheme.colorScheme.error,
                        onClick = onResetBlueprint,
                    )
                }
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
