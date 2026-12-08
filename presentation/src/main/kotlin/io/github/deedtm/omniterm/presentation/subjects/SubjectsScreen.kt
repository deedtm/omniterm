package io.github.deedtm.omniterm.presentation.subjects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.designsystem.components.ExpressiveAvatarBadge
import io.github.deedtm.omniterm.designsystem.components.SubjectIconCatalog
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.presentation.components.BatchExamDatesDialog
import io.github.deedtm.omniterm.presentation.components.formatEpochDayRu
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectsScreen(
    onOpenSubject: (String) -> Unit,
    viewModel: SubjectsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showAddDialog by remember { mutableStateOf(false) }
    var showImportScheduleDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var showBatchExamDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Column {
                        Text(
                            text = "Предметы",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        if (state.subjects.isNotEmpty()) {
                            Text(
                                text = "${state.subjects.size} в семестре",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    FilledTonalIconButton(onClick = viewModel::syncAll, enabled = !state.isBusy) {
                        if (state.isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Обновить все источники предметов")
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                },
            )
        },
        floatingActionButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExtendedFloatingActionButton(
                    onClick = { showImportScheduleDialog = true },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    icon = { Icon(Icons.Outlined.Event, contentDescription = null) },
                    text = { Text("Расписание", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold) },
                )
                ExtendedFloatingActionButton(
                    onClick = { showAddDialog = true },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("Курс", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.subjects.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Предметов пока нет",
                        subtitle = "Вкинь расписание (скрин, .ics, .xlsx, голос или текст) — ИИ сам создаст курсы с правилами.",
                        actionLabel = "Настроить с ИИ",
                        onAction = viewModel::openAiSemesterSetup,
                    )
                }
            } else {
                item(key = "quick_actions_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { viewModel.compileAllWithAi(null, null) },
                            enabled = !state.isBusy && !state.isAiBusy,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Собрать ИИ", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = { showBatchExamDialog = true },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Экзамены", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                itemsIndexed(state.subjects, key = { _, s -> s.id }) { idx, subject ->
                    val sources = state.sourcesBySubject[subject.id].orEmpty()
                    var menuOpen by remember(subject.id) { mutableStateOf(false) }
                    val (badgeBg, badgeFg) = when (idx % 3) {
                        0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        1 -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    val subjectIcon = remember(subject.id, subject.name, subject.rules.iconKey, subject.rules.freeformNotes) {
                        SubjectIconCatalog.resolveIcon(subject)
                    }

                    Surface(
                        onClick = { onOpenSubject(subject.id) },
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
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
                                val goalPart = if (subject.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) {
                                    "Зачёт"
                                } else {
                                    "Цель ${subject.targetGrade}"
                                }
                                val examPart = subject.examEpochDay?.let { " · экз. ${formatEpochDayRu(it)}" }.orEmpty()
                                val srcPart = if (sources.isNotEmpty()) " · ист. ${sources.size}" else ""
                                Text(
                                    text = "$goalPart$examPart$srcPart",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        contentDescription = "Действия",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Изменить") },
                                        onClick = {
                                            menuOpen = false
                                            editingSubject = subject
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            menuOpen = false
                                            viewModel.deleteSubject(subject.id)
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

    if (showAddDialog) {
        EditSubjectDialog(
            subject = null,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, target, format, examDay, submissionDays, iconKey ->
                viewModel.addSubject(name, target, format, examDay, submissionDays, iconKey)
                showAddDialog = false
            },
        )
    }

    editingSubject?.let { subj ->
        EditSubjectDialog(
            subject = subj,
            onDismiss = { editingSubject = null },
            onConfirm = { name, target, format, examDay, submissionDays, iconKey ->
                viewModel.updateSubject(subj, name, target, format, examDay, submissionDays, iconKey)
                editingSubject = null
            },
        )
    }

    if (showBatchExamDialog) {
        BatchExamDatesDialog(
            subjects = state.subjects,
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
