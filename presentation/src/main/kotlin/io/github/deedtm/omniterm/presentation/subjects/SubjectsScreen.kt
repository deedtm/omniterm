package io.github.deedtm.omniterm.presentation.subjects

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.designsystem.components.ExpressiveAvatarBadge
import io.github.deedtm.omniterm.designsystem.components.ExpressiveSegmentedTabs
import io.github.deedtm.omniterm.designsystem.components.SubjectIconCatalog
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.presentation.components.BatchExamDatesDialog
import io.github.deedtm.omniterm.presentation.components.formatEpochDayRu
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectsScreen(
    onOpenSubject: (String) -> Unit,
    onOpenInbox: () -> Unit = {},
    viewModel: SubjectsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showAddDialog by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showImportScheduleDialog by remember { mutableStateOf(false) }
    var showGeneralNotesSheet by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var deletingSubject by remember { mutableStateOf<Subject?>(null) }
    var showBatchExamDialog by remember { mutableStateOf(false) }
    var expandCompleted by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    var groupHideNames by remember { mutableStateOf(false) }
    var groupSelectedSubjectId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    val activeSubjects = state.activeSubjects
    val completedSubjects = state.completedSubjects

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        text = "Курсы",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                actions = {
                    FilledTonalIconButton(
                        onClick = onOpenInbox,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = "Вброс",
                        )
                    }
                    Box {
                        FilledTonalIconButton(onClick = { showAddMenu = true }) {
                            Icon(Icons.Outlined.Add, contentDescription = "Добавить")
                        }
                        DropdownMenu(
                            expanded = showAddMenu,
                            onDismissRequest = { showAddMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Новый курс") },
                                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                                onClick = {
                                    showAddMenu = false
                                    showAddDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Импорт расписания") },
                                leadingIcon = { Icon(Icons.Outlined.Event, contentDescription = null) },
                                onClick = {
                                    showAddMenu = false
                                    showImportScheduleDialog = true
                                },
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            if (state.isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else if (state.generalMemories.isNotEmpty()) {
                                BadgedBox(badge = { Badge() }) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "Ещё")
                                }
                            } else {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Ещё")
                            }
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    val count = state.generalMemories.size
                                    Text(if (count > 0) "Общие заметки ($count)" else "Общие заметки")
                                },
                                leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showGeneralNotesSheet = true
                                },
                            )
                            if (activeSubjects.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Даты экзаменов") },
                                    leadingIcon = { Icon(Icons.Outlined.Event, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showBatchExamDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Обновить всё") },
                                    leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                    enabled = !state.isBusy,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.syncAll()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Настроить с ИИ") },
                                    leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                                    enabled = !state.isBusy && !state.isAiBusy,
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.compileAllWithAi(null, null)
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            ExpressiveSegmentedTabs(
                tabs = listOf("Курсы", "Итоги и группа"),
                selectedIndex = selectedTab.coerceIn(0, 1),
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            if (selectedTab == 1) {
                GroupOverviewSection(
                    overview = state.groupOverview,
                    onOpenSubject = onOpenSubject,
                    hideNames = groupHideNames,
                    onHideNamesChange = { groupHideNames = it },
                    selectedSubjectId = groupSelectedSubjectId,
                    onSelectSubject = { groupSelectedSubjectId = it },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.subjects.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Курсов пока нет",
                        subtitle = "Отправь расписание через «Вброс» или нажми «+».",
                        actionLabel = "Настроить с ИИ",
                        onAction = viewModel::openAiSemesterSetup,
                    )
                }
            } else {
                itemsIndexed(activeSubjects, key = { _, s -> s.id }) { idx, subject ->
                    SubjectListRow(
                        idx = idx,
                        subject = subject,
                        sources = state.sourcesBySubject[subject.id].orEmpty(),
                        onClick = { onOpenSubject(subject.id) },
                        onEdit = { editingSubject = subject },
                        onSetLifecycle = { status -> viewModel.setLifecycleStatus(subject, status) },
                        onDelete = { deletingSubject = subject },
                    )
                }

                if (completedSubjects.isNotEmpty()) {
                    item(key = "completed_header") {
                        Surface(
                            onClick = { expandCompleted = !expandCompleted },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Завершённые (${completedSubjects.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = LocalSemanticColors.current.completed,
                                )
                                Icon(
                                    imageVector = if (expandCompleted) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    item(key = "completed_items") {
                        AnimatedVisibility(visible = expandCompleted) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                completedSubjects.forEachIndexed { idx, subject ->
                                    SubjectListRow(
                                        idx = idx + activeSubjects.size,
                                        subject = subject,
                                        sources = state.sourcesBySubject[subject.id].orEmpty(),
                                        onClick = { onOpenSubject(subject.id) },
                                        onEdit = { editingSubject = subject },
                                        onSetLifecycle = { status -> viewModel.setLifecycleStatus(subject, status) },
                                        onDelete = { deletingSubject = subject },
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

    if (showGeneralNotesSheet) {
        GeneralMemoriesSheet(
            entries = state.generalMemories,
            onTogglePin = viewModel::toggleGeneralMemoryPinned,
            onResolve = viewModel::resolveGeneralMemory,
            onDelete = viewModel::deleteGeneralMemory,
            onDeleteMany = viewModel::deleteGeneralMemories,
            onDeleteAll = viewModel::deleteAllGeneralMemories,
            onDismiss = { showGeneralNotesSheet = false },
        )
    }

    if (showAddDialog) {
        EditSubjectDialog(
            subject = null,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, target, format, examDay, submissionDays, iconKey, filterByGroup, customMarker ->
                viewModel.addSubject(
                    name = name,
                    targetGrade = target,
                    assessmentFormat = format,
                    examEpochDay = examDay,
                    submissionDays = submissionDays,
                    iconKey = iconKey,
                    filterByAcademicGroup = filterByGroup,
                    customCohortMarker = customMarker,
                )
                showAddDialog = false
            },
        )
    }

    editingSubject?.let { subj ->
        EditSubjectDialog(
            subject = subj,
            onDismiss = { editingSubject = null },
            onConfirm = { name, target, format, examDay, submissionDays, iconKey, filterByGroup, customMarker ->
                viewModel.updateSubject(
                    subject = subj,
                    name = name,
                    targetGrade = target,
                    assessmentFormat = format,
                    examEpochDay = examDay,
                    submissionDays = submissionDays,
                    iconKey = iconKey,
                    filterByAcademicGroup = filterByGroup,
                    customCohortMarker = customMarker,
                )
                editingSubject = null
            },
        )
    }

    deletingSubject?.let { subj ->
        AlertDialog(
            onDismissRequest = { deletingSubject = null },
            title = { Text("Удалить курс?") },
            text = { Text("Курс «${subj.name}» и все его источники, метрики и заметки будут удалены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSubject(subj.id)
                        deletingSubject = null
                    },
                ) { Text("Удалить", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { deletingSubject = null }) {
                    Text("Отмена", maxLines = 1, softWrap = false)
                }
            },
        )
    }

    if (showBatchExamDialog) {
        BatchExamDatesDialog(
            subjects = activeSubjects,
            onDismiss = { showBatchExamDialog = false },
            onApply = { updates ->
                viewModel.applyBatchExamDates(updates)
                showBatchExamDialog = false
            },
        )
    }

    if (showImportScheduleDialog) {
        ImportScheduleDialog(
            initialGroupCode = state.userGroupCode,
            isBusy = state.isBusy,
            onDismiss = { showImportScheduleDialog = false },
            onImportUrl = { url, group ->
                showImportScheduleDialog = false
                viewModel.importSchedule(url, group)
            },
            onPickLocalFile = { attachment ->
                viewModel.openScheduleFileInInbox(attachment)
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubjectListRow(
    idx: Int,
    subject: Subject,
    sources: List<DataSource>,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onSetLifecycle: (CourseLifecycleStatus) -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember(subject.id) { mutableStateOf(false) }
    val sem = LocalSemanticColors.current
    val lifecycle = subject.rules.lifecycleStatus
    val (badgeBg, badgeFg) = when {
        lifecycle == CourseLifecycleStatus.COMPLETED -> sem.completedContainer to sem.completed
        idx % 3 == 0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        idx % 3 == 1 -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    val subjectIcon = remember(subject.id, subject.name, subject.rules.iconKey, subject.rules.freeformNotes) {
        SubjectIconCatalog.resolveIcon(subject)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveAvatarBadge(
                    containerColor = badgeBg,
                    contentColor = badgeFg,
                    icon = subjectIcon,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val goalPart = when (lifecycle) {
                        CourseLifecycleStatus.COMPLETED -> subject.rules.finalResultLabel.ifBlank { "Сдан" }
                        CourseLifecycleStatus.RELAXED -> "Спокойный режим"
                        CourseLifecycleStatus.ACTIVE -> if (subject.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) {
                            "Зачёт"
                        } else {
                            "Цель ${subject.targetGrade}"
                        }
                    }
                    val isActivePassFail = lifecycle == CourseLifecycleStatus.ACTIVE &&
                        subject.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL
                    val examPart = if (lifecycle != CourseLifecycleStatus.COMPLETED) {
                        subject.examEpochDay?.let {
                            val dayLabel = if (subject.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) "зачёт" else "экз."
                            if (isActivePassFail) " ${formatEpochDayRu(it)}" else " · $dayLabel ${formatEpochDayRu(it)}"
                        }.orEmpty()
                    } else {
                        ""
                    }
                    val srcPart = if (sources.isNotEmpty()) " · ист. ${sources.size}" else ""
                    Text(
                        text = "$goalPart$examPart$srcPart",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (lifecycle == CourseLifecycleStatus.COMPLETED) sem.completed else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text("Изменить") },
                onClick = {
                    menuOpen = false
                    onEdit()
                },
            )
            if (lifecycle != CourseLifecycleStatus.RELAXED && lifecycle != CourseLifecycleStatus.COMPLETED) {
                DropdownMenuItem(
                    text = { Text("Спокойный режим") },
                    onClick = {
                        menuOpen = false
                        onSetLifecycle(CourseLifecycleStatus.RELAXED)
                    },
                )
            } else if (lifecycle == CourseLifecycleStatus.RELAXED) {
                DropdownMenuItem(
                    text = { Text("Обычный режим") },
                    onClick = {
                        menuOpen = false
                        onSetLifecycle(CourseLifecycleStatus.ACTIVE)
                    },
                )
            }
            if (lifecycle != CourseLifecycleStatus.COMPLETED) {
                DropdownMenuItem(
                    text = { Text("Завершить курс") },
                    onClick = {
                        menuOpen = false
                        onSetLifecycle(CourseLifecycleStatus.COMPLETED)
                    },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("Вернуть в работу") },
                    onClick = {
                        menuOpen = false
                        onSetLifecycle(CourseLifecycleStatus.ACTIVE)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GeneralMemoriesSheet(
    entries: List<SubjectMemoryEntry>,
    onTogglePin: (SubjectMemoryEntry) -> Unit,
    onResolve: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteMany: (List<String>) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val today = remember { DateTimeUtils.currentEpochDay() }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var headerMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(entries.isEmpty()) {
        if (entries.isEmpty()) {
            selectionMode = false
            selectedIds = emptySet()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val activeIds = entries.map { it.id }.toSet()
            val liveSelected = selectedIds.intersect(activeIds)
            val expiredIds = entries
                .filter { it.decayTier(today) == io.github.deedtm.omniterm.domain.model.MemoryDecayTier.EXPIRED }
                .map { it.id }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (entries.isNotEmpty()) "Общие заметки (${entries.size})" else "Общие заметки",
                    style = MaterialTheme.typography.titleLarge,
                )
                if (entries.isNotEmpty() && !selectionMode) {
                    Box {
                        IconButton(onClick = { headerMenuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Действия")
                        }
                        DropdownMenu(
                            expanded = headerMenuOpen,
                            onDismissRequest = { headerMenuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Выбрать") },
                                onClick = {
                                    headerMenuOpen = false
                                    selectionMode = true
                                },
                            )
                            if (expiredIds.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Убрать устаревшие (${expiredIds.size})") },
                                    onClick = {
                                        headerMenuOpen = false
                                        onDeleteMany(expiredIds)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Очистить все", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    headerMenuOpen = false
                                    confirmClearAll = true
                                },
                            )
                        }
                    }
                }
            }
            if (entries.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Заметок пока нет",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                if (selectionMode) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val allSelected = liveSelected.size == activeIds.size && activeIds.isNotEmpty()
                        TextButton(
                            onClick = { selectedIds = if (allSelected) emptySet() else activeIds },
                        ) {
                            Text(if (allSelected) "Снять все" else "Выбрать все", maxLines = 1, softWrap = false)
                        }
                        androidx.compose.material3.Button(
                            onClick = {
                                onDeleteMany(liveSelected.toList())
                                selectedIds = emptySet()
                                selectionMode = false
                            },
                            enabled = liveSelected.isNotEmpty(),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text("Удалить (${liveSelected.size})", maxLines = 1, softWrap = false)
                        }
                        TextButton(
                            onClick = {
                                selectionMode = false
                                selectedIds = emptySet()
                            },
                        ) {
                            Text("Готово", maxLines = 1, softWrap = false)
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val tier = entry.decayTier(today)
                        val isChecked = entry.id in liveSelected
                        var menuOpen by remember(entry.id) { mutableStateOf(false) }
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
                                            selectedIds = if (isChecked) {
                                                selectedIds - entry.id
                                            } else {
                                                selectedIds + entry.id
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        if (!selectionMode) menuOpen = true
                                    },
                                ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = if (selectionMode) 4.dp else 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selectionMode) {
                                    androidx.compose.material3.Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedIds = if (checked) {
                                                selectedIds + entry.id
                                            } else {
                                                selectedIds - entry.id
                                            }
                                        },
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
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
                                        val tierLabel = if (tier != io.github.deedtm.omniterm.domain.model.MemoryDecayTier.FRESH) {
                                            " · ${tier.labelRu}"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "${entry.category.labelRu}$tierLabel",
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
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        if (!selectionMode) {
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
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
                                        menuOpen = false
                                        onTogglePin(entry)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Закрыть") },
                                    leadingIcon = { Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onResolve(entry.id)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuOpen = false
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
            title = { Text("Очистить все общие заметки?") },
            text = { Text("Все общие заметки (${entries.size}) будут удалены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        selectionMode = false
                        selectedIds = emptySet()
                        onDeleteAll()
                    },
                ) { Text("Удалить все", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("Отмена") }
            },
        )
    }
}
