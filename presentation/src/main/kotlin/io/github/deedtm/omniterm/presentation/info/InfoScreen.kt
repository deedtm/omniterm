package io.github.deedtm.omniterm.presentation.info

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.domain.model.StudyInfoCategory
import io.github.deedtm.omniterm.domain.model.StudyInfoNote
import io.github.deedtm.omniterm.domain.model.Subject
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"'\)\]]+""", RegexOption.IGNORE_CASE)
private const val FILTER_ALL = "__ALL__"
private const val FILTER_GENERAL = "__GENERAL__"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InfoScreen(
    viewModel: InfoViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { snackbar.showSnackbar(it) }
    }

    val subjectNameById = remember(state.subjects) {
        state.subjects.associate { it.id to it.name }
    }

    val filteredNotes = remember(state.notes, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        state.notes.filter { note ->
            val matchesScope = when (selectedFilter) {
                FILTER_ALL -> true
                FILTER_GENERAL -> note.subjectId.isNullOrBlank()
                else -> note.subjectId == selectedFilter
            }
            val matchesQuery = q.isEmpty() ||
                note.title.lowercase().contains(q) ||
                note.content.lowercase().contains(q) ||
                note.sourceLabel.lowercase().contains(q)
            matchesScope && matchesQuery
        }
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
                        Text("Инфо", style = MaterialTheme.typography.headlineMedium)
                        if (state.notes.isNotEmpty()) {
                            Text(
                                text = "Заметок: ${state.notes.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    if (state.isTelegramReady) {
                        FilledTonalIconButton(
                            onClick = viewModel::syncTelegramFolder,
                            enabled = !state.isSyncingTelegram && !state.isAiBusy,
                        ) {
                            if (state.isSyncingTelegram) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.Forum, contentDescription = "Собрать новости из Telegram")
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("Заметка", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "info_search") {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Поиск по ссылкам, аудиториям, новостям...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "info_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedFilter == FILTER_ALL,
                        onClick = { selectedFilter = FILTER_ALL },
                        shape = CircleShape,
                        label = { Text("Все (${state.notes.size})", maxLines = 1, softWrap = false) },
                    )
                    FilterChip(
                        selected = selectedFilter == FILTER_GENERAL,
                        onClick = { selectedFilter = FILTER_GENERAL },
                        shape = CircleShape,
                        label = { Text("Общее", maxLines = 1, softWrap = false) },
                    )
                    state.subjects.forEach { subj ->
                        FilterChip(
                            selected = selectedFilter == subj.id,
                            onClick = { selectedFilter = subj.id },
                            shape = CircleShape,
                            label = {
                                Text(
                                    text = subj.name,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            if (filteredNotes.isEmpty()) {
                item(key = "info_empty") {
                    EmptyStateCard(
                        title = if (state.notes.isEmpty()) "Учебной инфы пока нет" else "Ничего не найдено",
                        subtitle = if (state.notes.isEmpty()) {
                            "Сюда попадают объявления, ссылки, аудитории, консультации и материалы без дедлайнов — из «Вброса», Telegram-папки или вручную."
                        } else {
                            "Попробуйте сбросить фильтр или изменить запрос."
                        },
                        actionLabel = if (state.notes.isEmpty()) "Добавить" else null,
                        onAction = if (state.notes.isEmpty()) ({ showAddDialog = true }) else null,
                    )
                }
            } else {
                items(filteredNotes, key = { it.id }) { note ->
                    StudyInfoNoteCard(
                        note = note,
                        subjectName = note.subjectId?.let { subjectNameById[it] } ?: "Общее",
                        onTogglePin = { viewModel.togglePinned(note) },
                        onDelete = { viewModel.deleteNote(note.id) },
                        onOpenUrl = { url -> runCatching { uriHandler.openUri(url) } },
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddStudyInfoDialog(
            subjects = state.subjects,
            defaultSubjectId = selectedFilter.takeIf { it != FILTER_ALL && it != FILTER_GENERAL },
            onDismiss = { showAddDialog = false },
            onConfirm = { subjId, cat, title, content ->
                viewModel.addManualNote(subjId, cat, title, content)
                showAddDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudyInfoNoteCard(
    note: StudyInfoNote,
    subjectName: String,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val urls = remember(note.content) {
        URL_EXTRACT_REGEX.findAll(note.content).map { it.value.trimEnd('.', ',', ';') }.distinct().take(3).toList()
    }
    val dateText = remember(note.createdAtEpochMs) {
        if (note.createdAtEpochMs > 0L) {
            SimpleDateFormat("dd.MM", Locale.getDefault()).format(Date(note.createdAtEpochMs))
        } else {
            ""
        }
    }

    var menuOpen by remember(note.id) { mutableStateOf(false) }

    Surface(
        color = if (note.pinned) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = if (note.pinned) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (note.pinned) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        shape = CircleShape,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (note.pinned) {
                                Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(12.dp))
                            }
                            Text(
                                text = note.category.labelRu,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    Text(
                        text = subjectName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Действия",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (note.pinned) "Открепить" else "Закрепить") },
                            onClick = {
                                menuOpen = false
                                onTogglePin()
                            },
                        )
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

            Text(
                text = note.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            if (note.content.isNotBlank()) {
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (urls.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    urls.forEach { url ->
                        val shortLabel = url.removePrefix("https://").removePrefix("http://").take(32)
                        AssistChip(
                            onClick = { onOpenUrl(url) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text(shortLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            val footer = listOfNotNull(
                note.sourceLabel.takeIf { it.isNotBlank() },
                dateText.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (footer.isNotBlank()) {
                Text(
                    text = footer,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddStudyInfoDialog(
    subjects: List<Subject>,
    defaultSubjectId: String?,
    onDismiss: () -> Unit,
    onConfirm: (subjectId: String?, category: StudyInfoCategory, title: String, content: String) -> Unit,
) {
    var selectedSubjectId by remember { mutableStateOf(defaultSubjectId) }
    var category by remember { mutableStateOf(StudyInfoCategory.ANNOUNCEMENT) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новая учебная заметка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StudyInfoCategory.entries.forEach { c ->
                        FilterChip(
                            selected = category == c,
                            onClick = { category = c },
                            label = { Text(c.labelRu, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedSubjectId == null,
                        onClick = { selectedSubjectId = null },
                        label = { Text("Общее", maxLines = 1, softWrap = false) },
                    )
                    subjects.forEach { subj ->
                        FilterChip(
                            selected = selectedSubjectId == subj.id,
                            onClick = { selectedSubjectId = subj.id },
                            label = {
                                Text(
                                    text = subj.name,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Заголовок") },
                    placeholder = { Text("Например: Консультации, ссылка на материалы, аудитория") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Текст или ссылки") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedSubjectId, category, title, content) },
                enabled = title.isNotBlank(),
            ) {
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
