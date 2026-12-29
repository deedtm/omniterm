package io.github.deedtm.omniterm.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.ScoreHistogramBucket

/**
 * Clean Compose Canvas histogram illustrating how classmate scores are distributed
 * with the current student's bucket highlighted.
 */
@Composable
fun GroupDistributionChart(
    buckets: List<ScoreHistogramBucket>,
    modifier: Modifier = Modifier,
) {
    if (buckets.isEmpty()) return
    val sem = LocalSemanticColors.current
    val activeColor = MaterialTheme.colorScheme.primary
    val neutralColor = sem.completedContainer
    val maxCount = (buckets.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)

    val userBucket = buckets.firstOrNull { it.containsCurrentUser }
    val totalPeers = buckets.sumOf { it.count }
    val a11ySummary = buildString {
        append("Распределение баллов группы: всего $totalPeers")
        if (userBucket != null) {
            append(", твой диапазон ${userBucket.rangeLabel} (${userBucket.count})")
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            buckets.forEach { bucket ->
                Text(
                    text = bucket.count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (bucket.containsCurrentUser) FontWeight.Bold else FontWeight.Medium,
                    color = if (bucket.containsCurrentUser) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .semantics { contentDescription = a11ySummary },
        ) {
            val count = buckets.size
            val gap = 10f
            val totalGap = gap * (count - 1).coerceAtLeast(0)
            val barW = ((size.width - totalGap) / count).coerceAtLeast(8f)
            val maxH = size.height - 6f

            buckets.forEachIndexed { idx, bucket ->
                val frac = bucket.count.toFloat() / maxCount.toFloat()
                val h = (maxH * frac).coerceAtLeast(if (bucket.count > 0) 10f else 4f)
                val x = idx * (barW + gap)
                val y = size.height - h
                drawRoundRect(
                    color = if (bucket.containsCurrentUser) activeColor else neutralColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(12f, 12f),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            buckets.forEach { bucket ->
                Text(
                    text = bucket.rangeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (bucket.containsCurrentUser) FontWeight.Bold else FontWeight.Normal,
                    color = if (bucket.containsCurrentUser) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
