package io.github.deedtm.omniterm.debug

import android.content.Context
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.WidgetDeadlineItem
import io.github.deedtm.omniterm.domain.model.WidgetSnapshot
import io.github.deedtm.omniterm.domain.model.WidgetSubjectItem
import io.github.deedtm.omniterm.widget.ResponsiveWidgetContent

/**
 * Strictly DEBUG-only showcase rendering the REAL OmniTermGlanceWidget across all 5 size tiers
 * via GlanceRemoteViews so automated Waydroid screenshots verify every widget layout.
 */
@Composable
fun DebugWidgetShowcaseOverlay(mode: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val today = remember { DateTimeUtils.currentEpochDay() }
    val snapshot = remember(mode, today) {
        if (mode == "empty") {
            WidgetSnapshot(
                generatedAtEpochMs = System.currentTimeMillis(),
                generatedEpochDay = today,
                headlineTemp = "CALM",
                headlineText = "Всё спокойно",
                urgentCount = 0,
                soonCount = 0,
                calmCount = 3,
                unreadChangesCount = 0,
                weekLoadLevel = "LIGHT",
                weekDeadlinesCount = 0,
                topDeadlines = emptyList(),
                topSubjects = listOf(
                    WidgetSubjectItem("s1", "Английский язык", 0xFF0F766E, "CALM", "74/100", "Зачтено"),
                ),
            )
        } else {
            WidgetSnapshot(
                generatedAtEpochMs = System.currentTimeMillis(),
                generatedEpochDay = today,
                headlineTemp = "BURNING",
                headlineText = "Срочно: 2 курса",
                urgentCount = 2,
                soonCount = 1,
                calmCount = 2,
                unreadChangesCount = 4,
                weekLoadLevel = "OVERLOADED",
                weekDeadlinesCount = 6,
                topDeadlines = listOf(
                    WidgetDeadlineItem("d1", "stress_long", "Вычмат", 0xFFB91C1C, "Лаба №3: интерполяция", today - 1L, true),
                    WidgetDeadlineItem("d2", "stress_long", "Вычмат", 0xFFB91C1C, "ДЗ №4: СЛАУ", today, false),
                    WidgetDeadlineItem("d3", "stress_color", "Дискретка", 0xFFB45309, "Контрольная по графам", today + 1L, true),
                    WidgetDeadlineItem("d4", "stress_unmatched", "Теорвер", 0xFF7C3AED, "Тест: условная вер.", today + 2L, false),
                ),
                topSubjects = listOf(
                    WidgetSubjectItem("stress_long", "Вычмат", 0xFFB91C1C, "BURNING", "62.5/100", "Удовл."),
                    WidgetSubjectItem("stress_color", "Дискретка", 0xFFB45309, "ATTENTION", "70/100", "Хор."),
                    WidgetSubjectItem("stress_relaxed", "Английский", 0xFF0F766E, "CALM", "74/100", "Зачтено"),
                ),
            )
        }
    }

    val tiers = remember {
        listOf(
            "1×1 (96×96)" to DpSize(96.dp, 96.dp),
            "3×1 (260×88)" to DpSize(260.dp, 88.dp),
            "2×2 (165×165)" to DpSize(165.dp, 165.dp),
            "3×2 (290×180)" to DpSize(290.dp, 180.dp),
            "4×3 (320×270)" to DpSize(320.dp, 270.dp),
        )
    }

    Surface(
        color = Color(0xFF1A1412),
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Виджеты · ${if (mode == "empty") "Спокойно" else "Срочно"}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                TextButton(onClick = onDismiss) {
                    Text("Закрыть", color = Color(0xFFFFC1A6))
                }
            }
            tiers.forEach { (label, dpSize) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = Color(0xFFBDB0A8))
                    RenderedGlanceTier(context = context, snapshot = snapshot, today = today, size = dpSize)
                }
            }
        }
    }
}

@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@Composable
private fun RenderedGlanceTier(
    context: Context,
    snapshot: WidgetSnapshot,
    today: Long,
    size: DpSize,
) {
    var remoteViews by remember(snapshot, size) { mutableStateOf<RemoteViews?>(null) }
    LaunchedEffect(snapshot, size) {
        val result = GlanceRemoteViews().compose(context = context, size = size) {
            GlanceTheme {
                ResponsiveWidgetContent(
                    context = context,
                    snapshot = snapshot,
                    todayEpochDay = today,
                )
            }
        }
        remoteViews = result.remoteViews
    }
    val rv = remoteViews
    if (rv != null) {
        Box(
            modifier = Modifier
                .background(Color(0xFF2B2320), shape = RoundedCornerShape(16.dp))
                .padding(6.dp),
        ) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        val density = ctx.resources.displayMetrics.density
                        layoutParams = FrameLayout.LayoutParams(
                            (size.width.value * density).toInt(),
                            (size.height.value * density).toInt(),
                        )
                        addView(rv.apply(ctx, this))
                    }
                },
                update = { container ->
                    container.removeAllViews()
                    container.addView(rv.apply(container.context, container))
                },
            )
        }
    }
}
