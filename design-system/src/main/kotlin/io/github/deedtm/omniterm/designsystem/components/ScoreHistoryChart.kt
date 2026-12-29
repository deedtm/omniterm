package io.github.deedtm.omniterm.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Clean Compose Canvas dual-line trend chart showing student score, group median,
 * and optional P25–P75 interquartile band.
 */
@Composable
fun ScoreHistoryChart(
    points: List<GradeHistoryPoint>,
    modifier: Modifier = Modifier,
) {
    val validPoints = remember(points) {
        points.filter { it.studentScore != null || it.groupMedian != null }.sortedBy { it.epochDay }
    }
    if (validPoints.size < 2) {
        return
    }
    val sem = LocalSemanticColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val medianColor = sem.completed
    val bandColor = sem.onTrack.copy(alpha = 0.14f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    var selectedIdx by remember(validPoints) { mutableStateOf<Int?>(null) }
    val selected = selectedIdx?.let { validPoints.getOrNull(it) } ?: validPoints.last()

    val minVal = remember(validPoints) {
        val rawMin = validPoints.flatMap {
            listOfNotNull(it.studentScore, it.groupMedian, it.groupP25)
        }.minOrNull() ?: 0.0
        (rawMin - 2.0).coerceAtLeast(0.0)
    }
    val maxVal = remember(validPoints) {
        val rawMax = validPoints.flatMap {
            listOfNotNull(it.studentScore, it.groupMedian, it.groupP75, it.maxScore)
        }.maxOrNull() ?: 10.0
        maxOf(rawMax, minVal + 1.0)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Динамика · ${DateTimeUtils.formatRuDate(selected.epochDay)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val sVal = selected.studentScore
            val mVal = selected.groupMedian
            val sText = sVal?.let { fmtChartNum(it) } ?: "—"
            val mText = when {
                sVal != null && mVal != null && kotlin.math.abs(sVal - mVal) < 0.05 -> "= мед."
                mVal != null -> "мед. ${fmtChartNum(mVal)}"
                else -> ""
            }
            Text(
                text = listOf(sText, mText).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = primaryColor,
            )
        }

        val descSummary = "График динамики баллов: от ${fmtChartNum(minVal)} до ${fmtChartNum(maxVal)}, " +
            "последний балл ${selected.studentScore?.let { fmtChartNum(it) } ?: "нет"}"
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier.height(116.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = fmtChartNum(maxVal),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = fmtChartNum(minVal),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(116.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .semantics { contentDescription = descSummary }
                    .pointerInput(validPoints) {
                        detectTapGestures { offset ->
                            val padX = 12f
                            val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                            val step = if (validPoints.size > 1) chartW / (validPoints.size - 1).toFloat() else 1f
                            val idx = ((offset.x - padX) / step).roundToInt().coerceIn(0, validPoints.lastIndex)
                            selectedIdx = idx
                        }
                    },
            ) {
            val padX = 12f
            val padY = 12f
            val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
            val chartH = (size.height - padY * 2f).coerceAtLeast(1f)
            val range = (maxVal - minVal).coerceAtLeast(1.0)

            fun xAt(index: Int): Float = padX + chartW * (index.toFloat() / (validPoints.size - 1).coerceAtLeast(1))
            fun yAt(value: Double): Float {
                val frac = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
                return padY + chartH * (1f - frac)
            }

            for (step in 0..2) {
                val y = padY + chartH * (step / 2f)
                drawLine(gridColor, Offset(padX, y), Offset(size.width - padX, y), strokeWidth = 1.5f)
            }

            val iqrPoints = validPoints.mapIndexedNotNull { idx, pt ->
                val p25 = pt.groupP25 ?: return@mapIndexedNotNull null
                val p75 = pt.groupP75 ?: return@mapIndexedNotNull null
                Triple(xAt(idx), yAt(p25), yAt(p75))
            }
            if (iqrPoints.size >= 2) {
                val bandPath = Path().apply {
                    moveTo(iqrPoints.first().first, iqrPoints.first().third)
                    iqrPoints.drop(1).forEach { lineTo(it.first, it.third) }
                    iqrPoints.asReversed().forEach { lineTo(it.first, it.second) }
                    close()
                }
                drawPath(bandPath, color = bandColor)
            }

            val medPath = Path()
            var medStarted = false
            validPoints.forEachIndexed { idx, pt ->
                val m = pt.groupMedian ?: return@forEachIndexed
                val x = xAt(idx)
                val y = yAt(m)
                if (!medStarted) {
                    medPath.moveTo(x, y)
                    medStarted = true
                } else {
                    medPath.lineTo(x, y)
                }
            }
            if (medStarted) {
                drawPath(
                    path = medPath,
                    color = medianColor,
                    style = Stroke(
                        width = 3f,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    ),
                )
            }

            val studentPath = Path()
            var studentStarted = false
            validPoints.forEachIndexed { idx, pt ->
                val s = pt.studentScore ?: return@forEachIndexed
                val x = xAt(idx)
                val y = yAt(s)
                if (!studentStarted) {
                    studentPath.moveTo(x, y)
                    studentStarted = true
                } else {
                    studentPath.lineTo(x, y)
                }
            }
            if (studentStarted) {
                drawPath(
                    path = studentPath,
                    color = primaryColor,
                    style = Stroke(width = 5f, cap = StrokeCap.Round),
                )
            }

            val activeIdx = selectedIdx ?: validPoints.lastIndex
            validPoints.forEachIndexed { idx, pt ->
                val s = pt.studentScore ?: return@forEachIndexed
                val x = xAt(idx)
                val y = yAt(s)
                val isSelected = idx == activeIdx
                if (isSelected) {
                    drawCircle(color = primaryColor.copy(alpha = 0.22f), radius = 14f, center = Offset(x, y))
                }
                drawCircle(color = primaryColor, radius = if (isSelected) 7f else 4.5f, center = Offset(x, y))
            }
        }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(color = primaryColor, label = "Ты")
            LegendDot(color = medianColor, label = "Медиана")
            if (validPoints.any { it.groupP25 != null && it.groupP75 != null }) {
                LegendDot(color = sem.onTrack.copy(alpha = 0.45f), label = "Середина группы")
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(color = color, shape = CircleShape, modifier = Modifier.size(8.dp)) {}
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun fmtChartNum(v: Double): String =
    if (abs(v - v.toLong()) < 0.05) v.roundToInt().toString()
    else String.format(Locale.US, "%.1f", v)
