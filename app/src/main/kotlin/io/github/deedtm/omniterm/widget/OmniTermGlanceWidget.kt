package io.github.deedtm.omniterm.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.deedtm.omniterm.MainActivity
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.WidgetDeadlineItem
import io.github.deedtm.omniterm.domain.model.WidgetSnapshot
import io.github.deedtm.omniterm.domain.model.WidgetSubjectItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val MONTHS_RU_SHORT = listOf(
    "янв", "фев", "мар", "апр", "май", "июн",
    "июл", "авг", "сен", "окт", "ноя", "дек",
)
private val DOW_RU_SHORT = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

class OmniTermGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = DateTimeUtils.currentEpochDay()
        val cached = WidgetSnapshotStore.load(context)
        val snapshot = if (cached.generatedEpochDay != today || cached.generatedAtEpochMs == 0L) {
            withContext(Dispatchers.IO) {
                WidgetSnapshotStore.refreshAndReturn(context) ?: cached
            }
        } else {
            cached
        }
        provideContent {
            GlanceTheme {
                ResponsiveWidgetContent(
                    context = context,
                    snapshot = snapshot,
                    todayEpochDay = today,
                )
            }
        }
    }
}

@Composable
internal fun ResponsiveWidgetContent(
    context: Context,
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
) {
    val size = LocalSize.current
    val w = size.width
    val h = size.height

    val openInbox = mainIntent(context, "omniterm://inbox")
    val openWeek = mainIntent(context, "omniterm://week")
    val dateHeader = formatDateHeaderRu(todayEpochDay)

    when {
        // Tier 1: Tiny 1x1 or slim 1x2 vertical slot — single bold hero signal
        w < 120.dp -> TinyWidgetView(
            snapshot = snapshot,
            todayEpochDay = todayEpochDay,
            openWeek = openWeek,
        )

        // Tier 2: Horizontal strip (2x1..5x1) — single crisp row with #1 task
        h < 110.dp -> StripWidgetView(
            context = context,
            snapshot = snapshot,
            todayEpochDay = todayEpochDay,
            showSubject = w >= 220.dp,
            showAddButton = w >= 175.dp,
            ultraShortDue = w < 210.dp,
            openInbox = openInbox,
            openWeek = openWeek,
        )

        // Tier 3: Compact square (2x2) — header + 2 bold cards
        w < 195.dp -> CompactSquareWidgetView(
            context = context,
            snapshot = snapshot,
            todayEpochDay = todayEpochDay,
            dateHeader = dateHeader,
            maxDeadlines = if (h >= 220.dp) 3 else 2,
            openInbox = openInbox,
            openWeek = openWeek,
        )

        // Tier 4: Medium (3x2 & 4x2) — rich card layout filling full height
        h < 245.dp -> MediumWidgetView(
            context = context,
            snapshot = snapshot,
            todayEpochDay = todayEpochDay,
            dateHeader = dateHeader,
            wideMode = w >= 265.dp,
            maxDeadlines = if (h >= 190.dp) 3 else 2,
            openInbox = openInbox,
            openWeek = openWeek,
        )

        // Tier 5: Large / Tall (3x3..5x4+) — nested deadline list (stays well under Glance 10-child limit)
        else -> LargeWidgetView(
            context = context,
            snapshot = snapshot,
            todayEpochDay = todayEpochDay,
            dateHeader = dateHeader,
            wideMode = w >= 265.dp,
            maxDeadlines = ((h.value - 125f) / 52f).toInt().coerceIn(3, 5),
            showSubjectsStrip = h >= 275.dp && snapshot.topSubjects.isNotEmpty(),
            openInbox = openInbox,
            openWeek = openWeek,
        )
    }
}

@Composable
private fun TinyWidgetView(
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
    openWeek: Intent,
) {
    val first = snapshot.topDeadlines.firstOrNull()
    val firstDue = first?.dueEpochDay
    val heroText = when {
        firstDue != null -> formatDueTiny(firstDue, todayEpochDay)
        snapshot.urgentCount > 0 -> "${snapshot.urgentCount}"
        snapshot.weekDeadlinesCount > 0 -> "${snapshot.weekDeadlinesCount}"
        else -> "Ок"
    }
    val subText = first?.title ?: if (snapshot.urgentCount > 0) "срочно" else "спокойно"
    val accentColor = when {
        firstDue != null && firstDue < todayEpochDay -> GlanceTheme.colors.error
        snapshot.headlineTemp == "BURNING" -> GlanceTheme.colors.error
        else -> GlanceTheme.colors.primary
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(22.dp)
            .clickable(actionStartActivity(openWeek))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = heroText,
            style = TextStyle(
                color = accentColor,
                fontSize = if (heroText.length > 3) 16.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(2.dp))
        Text(
            text = subText,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun StripWidgetView(
    context: Context,
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
    showSubject: Boolean,
    showAddButton: Boolean,
    ultraShortDue: Boolean,
    openInbox: Intent,
    openWeek: Intent,
) {
    val first = snapshot.topDeadlines.firstOrNull()
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(20.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (first != null) {
            val openSubj = subjectIntent(context, first.subjectId)
            Box(
                modifier = GlanceModifier
                    .width(4.dp)
                    .height(28.dp)
                    .cornerRadius(2.dp)
                    .background(ColorProvider(safeSubjectColor(first.subjectColorHex))),
            ) {}
            Spacer(modifier = GlanceModifier.width(10.dp))
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openSubj)),
            ) {
                Text(
                    text = first.title,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (showSubject && first.subjectName.isNotBlank()) {
                    Text(
                        text = first.subjectName,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            first.dueEpochDay?.let { due ->
                Spacer(modifier = GlanceModifier.width(8.dp))
                DuePill(
                    dueEpochDay = due,
                    todayEpochDay = todayEpochDay,
                    hasPenalty = first.hasLatePenalty,
                    onCard = false,
                    ultraShort = ultraShortDue,
                )
            }
        } else {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openWeek)),
            ) {
                Text(
                    text = snapshot.headlineText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (showSubject) {
                    Text(
                        text = "Дедлайнов нет",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
        if (showAddButton) {
            Spacer(modifier = GlanceModifier.width(8.dp))
            ActionPill(label = "+", compact = true, intent = openInbox)
        }
    }
}

@Composable
private fun CompactSquareWidgetView(
    context: Context,
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
    dateHeader: String,
    maxDeadlines: Int,
    openInbox: Intent,
    openWeek: Intent,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(22.dp)
            .padding(12.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openWeek)),
            ) {
                Text(
                    text = dateHeader,
                    style = TextStyle(
                        color = statusAccentColor(snapshot.headlineTemp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = compactHeadline(snapshot),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            ActionPill(label = "+", compact = true, intent = openInbox)
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        if (snapshot.topDeadlines.isNotEmpty()) {
            val first = snapshot.topDeadlines.first()
            val extra = snapshot.topDeadlines.size - 1
            Column(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                Box(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                    DeadlineCard(
                        context = context,
                        item = first,
                        todayEpochDay = todayEpochDay,
                        showSubject = true,
                        compact = true,
                        ultraShortDue = true,
                    )
                }
                if (extra > 0) {
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = "+$extra ещё",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        } else {
            EmptyCalmCard(
                headline = "Дедлайнов нет",
                subtitle = "",
                intent = openWeek,
            )
        }
    }
}

@Composable
private fun MediumWidgetView(
    context: Context,
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
    dateHeader: String,
    wideMode: Boolean,
    maxDeadlines: Int,
    openInbox: Intent,
    openWeek: Intent,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(24.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openWeek)),
            ) {
                Text(
                    text = dateHeader,
                    style = TextStyle(
                        color = statusAccentColor(snapshot.headlineTemp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = snapshot.headlineText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            ActionPill(
                label = if (wideMode) "+ Вброс" else "+",
                compact = !wideMode,
                intent = openInbox,
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        when {
            snapshot.topDeadlines.isNotEmpty() -> {
                Column(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                    snapshot.topDeadlines.take(maxDeadlines).forEachIndexed { idx, dl ->
                        Box(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxWidth()
                                .padding(top = if (idx > 0) 6.dp else 0.dp),
                        ) {
                            DeadlineCard(
                                context = context,
                                item = dl,
                                todayEpochDay = todayEpochDay,
                                showSubject = wideMode && maxDeadlines <= 2,
                                compact = maxDeadlines >= 3,
                                ultraShortDue = !wideMode,
                            )
                        }
                    }
                }
            }
            snapshot.topSubjects.isNotEmpty() -> {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    snapshot.topSubjects.take(2).forEachIndexed { idx, subj ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.height(6.dp))
                        SubjectPulseRow(context = context, subject = subj)
                    }
                    Text(
                        text = "Дедлайнов нет",
                        modifier = GlanceModifier.padding(top = 6.dp, start = 2.dp),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            else -> {
                EmptyCalmCard(
                    headline = "Всё спокойно",
                    subtitle = "Дедлайнов нет",
                    intent = openWeek,
                )
            }
        }
    }
}

@Composable
private fun LargeWidgetView(
    context: Context,
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
    dateHeader: String,
    wideMode: Boolean,
    maxDeadlines: Int,
    showSubjectsStrip: Boolean,
    openInbox: Intent,
    openWeek: Intent,
) {
    // Keep root Column to <= 5 direct children (Glance RemoteViews limit is 10 per container)
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(24.dp)
            .padding(16.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openWeek)),
            ) {
                Text(
                    text = dateHeader,
                    style = TextStyle(
                        color = statusAccentColor(snapshot.headlineTemp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = snapshot.headlineText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            ActionPill(label = "+ Вброс", compact = false, intent = openInbox)
        }

        Spacer(modifier = GlanceModifier.height(10.dp))

        when {
            snapshot.topDeadlines.isNotEmpty() -> {
                Column(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                    snapshot.topDeadlines.take(maxDeadlines).forEachIndexed { idx, dl ->
                        Box(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxWidth()
                                .padding(top = if (idx > 0) 6.dp else 0.dp),
                        ) {
                            DeadlineCard(
                                context = context,
                                item = dl,
                                todayEpochDay = todayEpochDay,
                                showSubject = wideMode,
                                compact = false,
                                ultraShortDue = false,
                            )
                        }
                    }
                }
            }
            snapshot.topSubjects.isNotEmpty() -> {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    snapshot.topSubjects.take(3).forEachIndexed { idx, subj ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.height(6.dp))
                        SubjectPulseRow(context = context, subject = subj)
                    }
                    Text(
                        text = "Дедлайнов нет",
                        modifier = GlanceModifier.padding(top = 8.dp, start = 2.dp),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            else -> {
                EmptyCalmCard(
                    headline = "Всё спокойно",
                    subtitle = "Дедлайнов нет",
                    intent = openWeek,
                )
            }
        }

        if (showSubjectsStrip && snapshot.topDeadlines.isNotEmpty()) {
            Spacer(modifier = GlanceModifier.height(10.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val stripCount = if (wideMode) 3 else 2
                snapshot.topSubjects.take(stripCount).forEachIndexed { idx, subj ->
                    if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                    SubjectMiniChip(
                        context = context,
                        subject = subj,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DeadlineCard(
    context: Context,
    item: WidgetDeadlineItem,
    todayEpochDay: Long,
    showSubject: Boolean,
    compact: Boolean,
    ultraShortDue: Boolean,
) {
    val openSubj = subjectIntent(context, item.subjectId)
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(14.dp)
            .clickable(actionStartActivity(openSubj))
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 5.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .width(4.dp)
                .height(if (compact) 22.dp else 28.dp)
                .cornerRadius(2.dp)
                .background(ColorProvider(safeSubjectColor(item.subjectColorHex))),
        ) {}
        Spacer(modifier = GlanceModifier.width(if (compact) 7.dp else 9.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = item.title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (showSubject && item.subjectName.isNotBlank()) {
                Text(
                    text = item.subjectName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
        item.dueEpochDay?.let { due ->
            Spacer(modifier = GlanceModifier.width(6.dp))
            DuePill(
                dueEpochDay = due,
                todayEpochDay = todayEpochDay,
                hasPenalty = item.hasLatePenalty,
                onCard = true,
                ultraShort = ultraShortDue,
            )
        }
    }
}

@Composable
private fun SubjectPulseRow(
    context: Context,
    subject: WidgetSubjectItem,
) {
    val openSubj = subjectIntent(context, subject.id)
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(14.dp)
            .clickable(actionStartActivity(openSubj))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .width(4.dp)
                .height(26.dp)
                .cornerRadius(2.dp)
                .background(ColorProvider(safeSubjectColor(subject.colorHex))),
        ) {}
        Spacer(modifier = GlanceModifier.width(10.dp))
        Text(
            text = subject.name,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(8.dp))
        Text(
            text = formatWidgetScore(subject.scoreText).ifBlank { subject.statusNote },
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun SubjectMiniChip(
    context: Context,
    subject: WidgetSubjectItem,
    modifier: GlanceModifier = GlanceModifier,
) {
    val openSubj = subjectIntent(context, subject.id)
    Row(
        modifier = modifier
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(12.dp)
            .clickable(actionStartActivity(openSubj))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .width(3.dp)
                .height(24.dp)
                .cornerRadius(2.dp)
                .background(ColorProvider(safeSubjectColor(subject.colorHex))),
        ) {}
        Spacer(modifier = GlanceModifier.width(6.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = subject.name,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Text(
                text = formatWidgetScore(subject.scoreText).ifBlank { temperatureLabelShort(subject.temperature) },
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EmptyCalmCard(
    headline: String,
    subtitle: String,
    intent: Intent,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(16.dp)
            .clickable(actionStartActivity(intent))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = headline,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun DuePill(
    dueEpochDay: Long,
    todayEpochDay: Long,
    hasPenalty: Boolean,
    onCard: Boolean,
    ultraShort: Boolean,
) {
    val diff = (dueEpochDay - todayEpochDay).toInt()
    val isUrgent = diff < 0 || (diff == 0 && hasPenalty)
    val isSoon = diff in 0..1
    val bg = when {
        isUrgent -> GlanceTheme.colors.errorContainer
        isSoon -> GlanceTheme.colors.primaryContainer
        onCard -> GlanceTheme.colors.surface
        else -> GlanceTheme.colors.surfaceVariant
    }
    val fg = when {
        isUrgent -> GlanceTheme.colors.onErrorContainer
        isSoon -> GlanceTheme.colors.onPrimaryContainer
        else -> GlanceTheme.colors.onSurfaceVariant
    }
    val label = if (ultraShort) {
        formatDueTiny(dueEpochDay, todayEpochDay)
    } else {
        formatDueShort(dueEpochDay, todayEpochDay)
    }
    Text(
        text = label,
        modifier = GlanceModifier
            .background(bg)
            .cornerRadius(10.dp)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        style = TextStyle(
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
}

@Composable
private fun ActionPill(
    label: String,
    compact: Boolean,
    intent: Intent,
) {
    Box(
        modifier = GlanceModifier
            .height(36.dp)
            .then(if (compact) GlanceModifier.width(36.dp) else GlanceModifier)
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(18.dp)
            .clickable(actionStartActivity(intent))
            .padding(horizontal = if (compact) 0.dp else 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                color = GlanceTheme.colors.onPrimaryContainer,
                fontSize = if (compact) 18.sp else 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun statusAccentColor(headlineTemp: String): ColorProvider = when (headlineTemp) {
    "BURNING" -> GlanceTheme.colors.error
    else -> GlanceTheme.colors.primary
}

private fun safeSubjectColor(rawHex: Long): Color {
    val withAlpha = if ((rawHex and 0xFF000000L) == 0L) (rawHex or 0xFF000000L) else rawHex
    return Color(withAlpha.toInt())
}

private fun formatWidgetScore(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return ""
    return if (t.toDoubleOrNull() != null) "$t б." else t
}

private fun formatDueShort(dueEpochDay: Long, todayEpochDay: Long): String {
    val diff = (dueEpochDay - todayEpochDay).toInt()
    return when {
        diff < 0 -> "−${-diff}д"
        diff == 0 -> "Сегодня"
        diff == 1 -> "Завтра"
        else -> "${diff}д"
    }
}

private fun formatDueTiny(dueEpochDay: Long, todayEpochDay: Long): String {
    val diff = (dueEpochDay - todayEpochDay).toInt()
    return when {
        diff < 0 -> "−${-diff}д"
        diff == 0 -> "Сег."
        diff == 1 -> "Зав."
        else -> "${diff}д"
    }
}

private fun compactHeadline(snapshot: WidgetSnapshot): String = when {
    snapshot.urgentCount > 0 -> "Срочно: ${pluralCoursesRu(snapshot.urgentCount)}"
    snapshot.soonCount > 0 -> "Скоро: ${pluralCoursesRu(snapshot.soonCount)}"
    else -> "Спокойно"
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

private fun temperatureLabelShort(temp: String): String = when (temp) {
    "BURNING" -> "Срочно"
    "ATTENTION" -> "Скоро"
    else -> "Ок"
}

private fun formatDateHeaderRu(epochDay: Long): String {
    val date = LocalDate.ofEpochDay(epochDay)
    val month = MONTHS_RU_SHORT.getOrElse(date.monthValue - 1) { "" }
    val dow = DOW_RU_SHORT.getOrElse(date.dayOfWeek.value - 1) { "" }
    return "${date.dayOfMonth} $month · $dow"
}

private fun mainIntent(context: Context, uriString: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse(uriString)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

private fun subjectIntent(context: Context, subjectId: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.Builder().scheme("omniterm").authority("subject").appendPath(subjectId).build()
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
