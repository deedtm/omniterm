package io.github.deedtm.omniterm.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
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
import androidx.glance.text.TextStyle
import io.github.deedtm.omniterm.MainActivity
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.WidgetSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OmniTermGlanceWidget : GlanceAppWidget() {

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
                WidgetContent(context = context, snapshot = snapshot, todayEpochDay = today)
            }
        }
    }
}

@Composable
private fun WidgetContent(
    context: Context,
    snapshot: WidgetSnapshot,
    todayEpochDay: Long,
) {
    val openInboxIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse("omniterm://inbox")
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openWeekIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = Uri.parse("omniterm://week")
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(20.dp)
            .padding(14.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openWeekIntent)),
            ) {
                Text(
                    text = "OmniTerm",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                    text = snapshot.headlineText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Text(
                text = "Вброс",
                modifier = GlanceModifier
                    .background(GlanceTheme.colors.primaryContainer)
                    .cornerRadius(14.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clickable(actionStartActivity(openInboxIntent)),
                style = TextStyle(
                    color = GlanceTheme.colors.onPrimaryContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        if (snapshot.topDeadlines.isNotEmpty()) {
            snapshot.topDeadlines.take(3).forEach { dl ->
                val openSubjIntent = Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.Builder().scheme("omniterm").authority("subject").appendPath(dl.subjectId).build()
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val daysText = dl.dueEpochDay?.let { due ->
                    val diff = (due - todayEpochDay).toInt()
                    when {
                        diff < 0 -> "проср. ${-diff}д"
                        diff == 0 -> "сегодня"
                        diff == 1 -> "завтра"
                        else -> "через ${diff}д"
                    }
                }.orEmpty()
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clickable(actionStartActivity(openSubjIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "• ${dl.title}",
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                    if (daysText.isNotEmpty()) {
                        Spacer(modifier = GlanceModifier.width(8.dp))
                        val isOverdue = dl.dueEpochDay?.let { it < todayEpochDay } == true
                        Text(
                            text = daysText,
                            style = TextStyle(
                                color = if (dl.hasLatePenalty || isOverdue) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        } else if (snapshot.topSubjects.isNotEmpty()) {
            snapshot.topSubjects.take(2).forEach { subj ->
                val openSubjIntent = Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.Builder().scheme("omniterm").authority("subject").appendPath(subj.id).build()
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clickable(actionStartActivity(openSubjIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = subj.name,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 12.sp,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = subj.scoreText.ifBlank { subj.statusNote },
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
        } else {
            Text(
                text = "Ближайших дедлайнов нет — можно отдохнуть",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
                maxLines = 2,
            )
        }
    }
}
