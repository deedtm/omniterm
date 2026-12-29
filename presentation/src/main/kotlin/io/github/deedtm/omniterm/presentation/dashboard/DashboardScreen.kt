package io.github.deedtm.omniterm.presentation.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import io.github.deedtm.omniterm.designsystem.components.ExpressiveHeroStatusCard
import io.github.deedtm.omniterm.designsystem.components.SectionHeader
import io.github.deedtm.omniterm.designsystem.components.SubjectIconCatalog
import io.github.deedtm.omniterm.designsystem.components.TemperaturePill
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.usecase.TemperatureSource
import org.koin.androidx.compose.koinViewModel
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenSubject: (String) -> Unit,
    onOpenSubjectsTab: () -> Unit,
    onOpenInbox: () -> Unit = {},
    viewModel: DashboardViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dash = uiState.dashboard
    val snackbarHostState = remember { SnackbarHostState() }
    var expandHeroDetails by remember { mutableStateOf(false) }
    var showAllFocus by remember { mutableStateOf(false) }
    var showChangesSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        text = "Сегодня",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                actions = {
                    if (uiState.changeEvents.isNotEmpty() || uiState.unreadChangesCount > 0) {
                        IconButton(
                            onClick = {
                                showChangesSheet = true
                                if (uiState.unreadChangesCount > 0) viewModel.markAllChangesRead()
                            },
                        ) {
                            if (uiState.unreadChangesCount > 0) {
                                androidx.compose.material3.BadgedBox(
                                    badge = {
                                        androidx.compose.material3.Badge()
                                    },
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = "Что изменилось")
                                }
                            } else {
                                Icon(Icons.Outlined.History, contentDescription = "Что изменилось")
                            }
                        }
                    }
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
                    FilledTonalIconButton(
                        onClick = viewModel::syncAllData,
                        enabled = !uiState.isSyncing && !uiState.isAiBusy,
                    ) {
                        if (uiState.isSyncing || uiState.isAiBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Outlined.Refresh,
                                contentDescription = "Обновить всё",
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (dash.subjects.isEmpty()) {
                item(key = "empty_start") {
                    EmptyStateCard(
                        title = "Добавь курсы",
                        subtitle = "Отправь расписание или список курсов во вброс",
                        actionLabel = "Открыть вброс",
                        onAction = viewModel::openSemesterSetup,
                    )
                }
                return@LazyColumn
            }

            // 1. Expressive Hero Status — instant 0.5-second answer to "what's wrong right now?"
            val burningList = dash.subjectStatuses.filter { it.temperature == CourseTemperature.BURNING }
            val attentionList = dash.subjectStatuses.filter { it.temperature == CourseTemperature.ATTENTION }
            val heroTemp = when {
                burningList.isNotEmpty() -> CourseTemperature.BURNING
                attentionList.isNotEmpty() -> CourseTemperature.ATTENTION
                else -> CourseTemperature.CALM
            }
            val heroHeadline = when {
                dash.subjectStatuses.isEmpty() && dash.completedSubjects.isNotEmpty() -> "Все курсы сданы"
                burningList.size == 1 -> "Срочно: ${burningList.first().subject.name}"
                burningList.size > 1 -> "Срочно: ${pluralCoursesRu(burningList.size)}"
                attentionList.size == 1 -> "Скоро: ${attentionList.first().subject.name}"
                attentionList.size > 1 -> "Скоро: ${pluralCoursesRu(attentionList.size)}"
                else -> "Всё спокойно"
            }
            val latestPlan = dash.latestAiPlan
            val hasAiDetails = latestPlan != null && (
                latestPlan.executiveSummary.isNotBlank() ||
                    latestPlan.weakSpots.isNotEmpty() ||
                    latestPlan.tacticalAdvice.isNotEmpty()
                )
            val fallbackReason = when {
                burningList.isNotEmpty() -> burningList.first().statusNote
                attentionList.isNotEmpty() -> attentionList.first().statusNote
                else -> ""
            }
            val heroExpandable = hasAiDetails || fallbackReason.isNotBlank()

            item(key = "hero_status") {
                ExpressiveHeroStatusCard(
                    temperature = heroTemp,
                    headline = heroHeadline,
                    summary = "",
                    badgeText = "",
                    showExpandIndicator = heroExpandable,
                    isExpanded = expandHeroDetails,
                    onClick = if (heroExpandable) ({ expandHeroDetails = !expandHeroDetails }) else null,
                    trailingAction = if (dash.isAiPlanStale || latestPlan == null) {
                        {
                            androidx.compose.material3.TextButton(
                                onClick = { viewModel.refreshAiPriorities() },
                                enabled = !uiState.isAiBusy,
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (latestPlan == null) "Собрать" else "Обновить",
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    } else null,
                    expandedContent = if (heroExpandable) {
                        {
                            AnimatedVisibility(visible = expandHeroDetails) {
                                Column(
                                    modifier = Modifier.padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val lead = latestPlan?.executiveSummary?.takeIf { it.isNotBlank() } ?: fallbackReason
                                    if (lead.isNotBlank()) {
                                        Text(
                                            text = lead,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                        )
                                    }
                                    latestPlan?.weakSpots.orEmpty().take(3).forEach { w ->
                                        Text("• $w", style = MaterialTheme.typography.bodySmall)
                                    }
                                    latestPlan?.tacticalAdvice.orEmpty().take(2).forEach { a ->
                                        Text("→ $a", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            // 2. Top focus actions (minimalist: max 3 by default, expandable)
            val aiTasks = latestPlan?.prioritizedTasks.orEmpty()
            val todayEpoch = LocalDate.now().toEpochDay()
            val upcomingDates = dash.topActionItems.take(3)

            if (aiTasks.isNotEmpty() || upcomingDates.isNotEmpty()) {
                item(key = "sec_now") {
                    SectionHeader(
                        title = "Сейчас",
                        actionLabel = when {
                            aiTasks.size > 3 && !showAllFocus -> "Ещё ${aiTasks.size - 3}"
                            aiTasks.size > 3 && showAllFocus -> "Свернуть"
                            else -> null
                        },
                        onAction = if (aiTasks.size > 3) ({ showAllFocus = !showAllFocus }) else null,
                    )
                }

                if (aiTasks.isNotEmpty()) {
                    val subjectIdByName = dash.subjects.associateBy({ it.name.trim().lowercase() }, { it.id })
                    val shownTasks = if (showAllFocus) aiTasks.take(7) else aiTasks.take(3)
                    itemsIndexed(shownTasks, key = { idx, t -> "ai_task_${idx}_${t.taskTitle}" }) { _, task ->
                        val matchedId = subjectIdByName[task.subjectName.trim().lowercase()]
                        val isCritical = task.priority.equals("CRITICAL", ignoreCase = true)
                        val isHigh = task.priority.equals("HIGH", ignoreCase = true)
                        val sem = LocalSemanticColors.current
                        Surface(
                            onClick = { matchedId?.let(onOpenSubject) },
                            enabled = matchedId != null,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = task.taskTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = task.subjectName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val hint = task.dueHint.ifBlank { task.effort }
                                if (hint.isNotBlank()) {
                                    Spacer(Modifier.width(10.dp))
                                    Surface(
                                        color = when {
                                            isCritical -> sem.criticalContainer
                                            isHigh -> sem.behindContainer
                                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = when {
                                            isCritical -> sem.critical
                                            isHigh -> sem.behind
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = hint,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(upcomingDates, key = { "dl_${it.second.id}" }) { (subject, item) ->
                        val diffDays = item.dueEpochDay?.let { it - todayEpoch }
                        val countdownText = when {
                            diffDays == null -> ""
                            diffDays < 0L -> "просрочено ${-diffDays} д."
                            diffDays == 0L -> "сегодня"
                            diffDays == 1L -> "завтра"
                            else -> "через $diffDays д."
                        }
                        val isUrgent = diffDays != null && diffDays <= 1L
                        val sem = LocalSemanticColors.current
                        Surface(
                            onClick = { onOpenSubject(subject.id) },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = subject.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (countdownText.isNotBlank()) {
                                    Spacer(Modifier.width(10.dp))
                                    Surface(
                                        color = if (isUrgent) sem.criticalContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = if (isUrgent) sem.critical else MaterialTheme.colorScheme.onSurfaceVariant,
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = countdownText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Minimalist Subject List (2 lines max per card — details live inside the Subject screen!)
            if (dash.subjectStatuses.isNotEmpty()) {
                item(key = "sec_subjects") {
                    SectionHeader(
                        title = "Курсы",
                        actionLabel = "Все",
                        onAction = onOpenSubjectsTab,
                    )
                }
            }

            itemsIndexed(dash.subjectStatuses, key = { _, st -> st.subject.id }) { idx, status ->
                val subject = status.subject
                val grade = status.primaryGradeSummary
                val scoreText = when {
                    grade == null -> if (subject.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) "Зачёт" else ""
                    grade.usesColorBasedGrading && grade.overallColorText.isNotBlank() -> grade.overallColorText
                    grade.studentScore != null -> {
                        val sStr = formatShortNum(grade.studentScore ?: 0.0)
                        val mStr = grade.maxScore?.let { "/${formatShortNum(it)}" }.orEmpty()
                        "$sStr$mStr"
                    }
                    grade.gradeLabel.isNotBlank() -> grade.gradeLabel
                    else -> ""
                }
                val factNote = if (status.temperature != CourseTemperature.CALM) {
                    status.statusNote.takeIf { it.isNotBlank() }.orEmpty()
                } else {
                    ""
                }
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
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExpressiveAvatarBadge(
                            containerColor = badgeBg,
                            contentColor = badgeFg,
                            icon = subjectIcon,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (factNote.isNotBlank()) {
                                Text(
                                    text = factNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (scoreText.isNotBlank()) {
                                Text(
                                    text = scoreText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            if (status.temperature != CourseTemperature.CALM) {
                                TemperaturePill(temperature = status.temperature)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChangesSheet) {
        ChangeFeedSheet(
            events = uiState.changeEvents,
            onOpenSubject = onOpenSubject,
            onClear = viewModel::clearChangeEvents,
            onDismiss = { showChangesSheet = false },
        )
    }
}

private fun pluralCoursesRu(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    val word = when {
        mod100 in 11..14 -> "курсов"
        mod10 == 1 -> "курс"
        mod10 in 2..4 -> "курса"
        else -> "курсов"
    }
    return "$n $word"
}

private fun formatShortNum(v: Double): String {
    return if (kotlin.math.abs(v - v.toLong()) < 0.05) {
        v.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", v)
    }
}
