package io.github.deedtm.omniterm.presentation.calendar

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.CalendarEventKind
import io.github.deedtm.omniterm.domain.model.CalendarScheduleItem
import io.github.deedtm.omniterm.domain.model.OverloadLevel
import io.github.deedtm.omniterm.presentation.components.OmniDatePickerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import java.time.LocalDate
import java.time.ZoneOffset

private val DOW_SHORT = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekCalendarScreen(
    onOpenSubject: (String) -> Unit,
    onOpenInbox: () -> Unit = {},
    viewModel: WeekCalendarViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val sem = LocalSemanticColors.current

    // Default to current week (index 1 because weeksBefore=1)
    var selectedWeekIdx by remember(state.weeks.size) {
        mutableIntStateOf(if (state.weeks.size > 1) 1 else 0)
    }
    var showTermEndPicker by remember { mutableStateOf(false) }
    var showWeekMenu by remember { mutableStateOf(false) }
    val selectedWeek = state.weeks.getOrNull(selectedWeekIdx.coerceIn(0, (state.weeks.size - 1).coerceAtLeast(0)))

    val saveIcsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/calendar"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                when (val res = viewModel.buildIcsExport()) {
                    is AppResult.Success -> {
                        val written = withContext(Dispatchers.IO) {
                            runCatching {
                                val out = context.contentResolver.openOutputStream(uri)
                                    ?: error("Не удалось открыть файл для записи")
                                out.use { it.write(res.value.toByteArray(Charsets.UTF_8)) }
                            }
                        }
                        written.onSuccess {
                            snackbar.showSnackbar("Календарь .ics сохранён")
                        }.onFailure {
                            snackbar.showSnackbar("Не удалось сохранить файл")
                        }
                    }
                    is AppResult.Failure -> snackbar.showSnackbar(res.error.message)
                }
            }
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
                        Text("Неделя", style = MaterialTheme.typography.headlineMedium)
                        selectedWeek?.let { wk ->
                            Text(
                                text = "${DateTimeUtils.formatRuDate(wk.weekStartEpochDay)} – ${DateTimeUtils.formatRuDate(wk.weekEndEpochDay)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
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
                        FilledTonalIconButton(onClick = { showWeekMenu = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "Действия")
                        }
                        DropdownMenu(
                            expanded = showWeekMenu,
                            onDismissRequest = { showWeekMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Конец семестра") },
                                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
                                onClick = {
                                    showWeekMenu = false
                                    showTermEndPicker = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Экспорт .ics") },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                onClick = {
                                    showWeekMenu = false
                                    saveIcsLauncher.launch("omniterm-schedule.ics")
                                },
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.weeks.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Сроков пока нет",
                        subtitle = "Добавь дедлайны или экзамены в курсах",
                    )
                }
                return@LazyColumn
            }

            state.termEndEpochDay?.let { termEnd ->
                item(key = "term_end_pill") {
                    val isSession = state.todayEpochDay > termEnd
                    Surface(
                        onClick = { showTermEndPicker = true },
                        shape = CircleShape,
                        color = if (isSession) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (isSession) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        Text(
                            text = if (isSession) {
                                "Сессия с ${DateTimeUtils.formatRuDate(termEnd)}"
                            } else {
                                "Учёба до ${DateTimeUtils.formatRuDate(termEnd)}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            // 8-week overload horizontal selector strip
            item(key = "weeks_strip") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    itemsIndexed(state.weeks, key = { _, wk -> wk.weekStartEpochDay }) { idx, wk ->
                        val active = idx == selectedWeekIdx
                        val (accent, bg) = when (wk.level) {
                            OverloadLevel.OVERLOAD -> sem.critical to sem.criticalContainer
                            OverloadLevel.HEAVY -> sem.behind to sem.behindContainer
                            OverloadLevel.MODERATE -> sem.onTrack to sem.onTrackContainer
                            OverloadLevel.LIGHT -> sem.ahead to sem.aheadContainer
                        }
                        Surface(
                            onClick = { selectedWeekIdx = idx },
                            shape = RoundedCornerShape(18.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else bg.copy(alpha = 0.65f),
                            contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else accent,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = if (state.todayEpochDay in wk.weekStartEpochDay..wk.weekEndEpochDay) {
                                        "Эта"
                                    } else {
                                        DateTimeUtils.formatRuDate(wk.weekStartEpochDay).take(5)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    text = if (wk.actionableCount == 0) "·" else "${wk.actionableCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .width(28.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = if (active) 0.95f else 0.7f)),
                                )
                            }
                        }
                    }
                }
            }

            selectedWeek?.let { wk ->
                val warning = wk.warningNote
                if (!warning.isNullOrBlank()) {
                    item(key = "overload_banner") {
                        val fg = if (wk.level == OverloadLevel.OVERLOAD) sem.critical else sem.behind
                        Text(
                            text = warning,
                            style = MaterialTheme.typography.labelLarge,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                val nonEmptyDays = wk.days.filter { it.items.isNotEmpty() }
                if (nonEmptyDays.isEmpty()) {
                    item(key = "quiet_week") {
                        EmptyStateCard(
                            title = "Свободная неделя",
                            subtitle = "",
                        )
                    }
                } else {
                    items(nonEmptyDays, key = { it.epochDay }) { day ->
                        val isToday = day.epochDay == state.todayEpochDay
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val dowLabel = DOW_SHORT.getOrElse(day.isoDayOfWeek - 1) { "" }
                                Text(
                                    text = "$dowLabel, ${DateTimeUtils.formatRuDate(day.epochDay)}" +
                                        if (isToday) " · сегодня" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (day.isOverloaded) {
                                    Surface(
                                        color = sem.criticalContainer,
                                        contentColor = sem.critical,
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = "пик",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }

                            day.items.forEach { item ->
                                ScheduleAgendaRow(
                                    item = item,
                                    onOpenSubject = { onOpenSubject(item.subjectId) },
                                    onAddToCalendar = { openSystemCalendarInsert(context, item) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTermEndPicker) {
        OmniDatePickerDialog(
            initialEpochDay = state.termEndEpochDay,
            title = "Конец семестра (начало сессии)",
            onDateSelected = { picked ->
                viewModel.setTermEndEpochDay(picked)
                showTermEndPicker = false
                scope.launch {
                    snackbar.showSnackbar("Конец семестра: ${DateTimeUtils.formatRuDate(picked)}")
                }
            },
            onClear = {
                viewModel.setTermEndEpochDay(null)
                showTermEndPicker = false
                scope.launch {
                    snackbar.showSnackbar("Дата конца семестра сброшена")
                }
            },
            onDismiss = { showTermEndPicker = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScheduleAgendaRow(
    item: CalendarScheduleItem,
    onOpenSubject: () -> Unit,
    onAddToCalendar: () -> Unit,
) {
    val sem = LocalSemanticColors.current
    val isSubmission = item.kind == CalendarEventKind.SUBMISSION_WINDOW
    var showMenu by remember { mutableStateOf(false) }

    if (isSubmission) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onOpenSubject)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color(item.subjectColorHex)),
            )
            Text(
                text = "Сдача: ${item.subjectName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    onClick = onOpenSubject,
                    onLongClick = { showMenu = true },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(item.subjectColorHex)),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (item.isDone) sem.completed else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildList {
                        add(item.subjectName)
                        if (item.hasLatePenalty) add("штраф")
                        if (item.isDone) add("сдано")
                    }.joinToString(" · ")
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            DropdownMenuItem(
                text = { Text("Открыть курс") },
                leadingIcon = { Icon(Icons.Outlined.Book, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onOpenSubject()
                },
            )
            DropdownMenuItem(
                text = { Text("В календарь") },
                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
                onClick = {
                    showMenu = false
                    onAddToCalendar()
                },
            )
        }
    }
}

private fun openSystemCalendarInsert(context: Context, item: CalendarScheduleItem) {
    val startMillis = LocalDate.ofEpochDay(item.epochDay)
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()
    val endMillis = LocalDate.ofEpochDay(item.epochDay + 1L)
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()
    val title = if (item.title.startsWith(item.subjectName, ignoreCase = true)) {
        item.title
    } else {
        "${item.subjectName}: ${item.title}"
    }
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, title)
        putExtra(CalendarContract.Events.DESCRIPTION, item.detail.ifBlank { item.kind.labelRu })
        putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
    }
    runCatching { context.startActivity(intent) }
}

private fun pluralTasksRu(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    val word = when {
        mod100 in 11..14 -> "дел"
        mod10 == 1 -> "дело"
        mod10 in 2..4 -> "дела"
        else -> "дел"
    }
    return "$n $word"
}
