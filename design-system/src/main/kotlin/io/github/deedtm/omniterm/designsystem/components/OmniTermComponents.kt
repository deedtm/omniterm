package io.github.deedtm.omniterm.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TemperaturePill(
    temperature: CourseTemperature,
    sourceTag: String = "",
    modifier: Modifier = Modifier,
) {
    val sem = LocalSemanticColors.current
    val (fg, bg, icon) = when (temperature) {
        CourseTemperature.BURNING -> Triple(sem.critical, sem.criticalContainer, Icons.Outlined.WarningAmber)
        CourseTemperature.ATTENTION -> Triple(sem.behind, sem.behindContainer, Icons.AutoMirrored.Outlined.TrendingDown)
        CourseTemperature.CALM -> Triple(sem.onTrack, sem.onTrackContainer, Icons.Outlined.CheckCircleOutline)
    }
    val label = if (sourceTag.isNotBlank()) "${temperature.labelRu} · $sourceTag" else temperature.labelRu
    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = temperature.labelRu, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun UrgencyPill(
    urgencyScore: Int,
    health: SubjectHealth,
    modifier: Modifier = Modifier,
) {
    val sem = LocalSemanticColors.current
    val (fg, bg, icon) = when (health) {
        SubjectHealth.CRITICAL -> Triple(sem.critical, sem.criticalContainer, Icons.Outlined.WarningAmber)
        SubjectHealth.BEHIND -> Triple(sem.behind, sem.behindContainer, Icons.AutoMirrored.Outlined.TrendingDown)
        SubjectHealth.ON_TRACK -> Triple(sem.onTrack, sem.onTrackContainer, Icons.Outlined.CheckCircleOutline)
        SubjectHealth.AHEAD -> Triple(sem.ahead, sem.aheadContainer, Icons.AutoMirrored.Outlined.TrendingUp)
        SubjectHealth.COMPLETED -> Triple(sem.completed, sem.completedContainer, Icons.Outlined.CheckCircleOutline)
    }
    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = health.labelRu, modifier = Modifier.size(14.dp))
            Text(
                text = "${health.labelRu} · $urgencyScore",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Translates spreadsheet cell background color into a concise accessible badge.
 */
@Composable
fun CellColorStatusBadge(
    colorScore: Float?,
    colorText: String,
    modifier: Modifier = Modifier,
) {
    if (colorText.isBlank()) return
    val sem = LocalSemanticColors.current
    val score = colorScore ?: 0f
    val (fg, bg, icon) = when {
        colorText.startsWith("Инфо") -> Triple(
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.secondaryContainer,
            Icons.Outlined.Info,
        )
        score >= 0.45f -> Triple(sem.ahead, sem.aheadContainer, Icons.AutoMirrored.Outlined.TrendingUp)
        score >= 0.15f -> Triple(sem.onTrack, sem.onTrackContainer, Icons.Outlined.CheckCircleOutline)
        score > -0.22f -> Triple(sem.behind, sem.behindContainer, Icons.Outlined.RemoveCircleOutline)
        score > -0.60f -> Triple(sem.behind, sem.behindContainer, Icons.AutoMirrored.Outlined.TrendingDown)
        else -> Triple(sem.critical, sem.criticalContainer, Icons.Outlined.WarningAmber)
    }

    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = colorText, modifier = Modifier.size(15.dp))
            Text(
                text = colorText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun GroupPercentileBar(
    studentPercentile: Float?,
    studentScore: Double?,
    groupMedian: Double?,
    groupMax: Double?,
    groupCode: String,
    peerCount: Int,
    modifier: Modifier = Modifier,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val medianColor = MaterialTheme.colorScheme.outline

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val leftText = if (studentScore != null) {
                "Балл: ${formatCompact(studentScore)}"
            } else {
                "Балл не найден"
            }
            val rightText = buildString {
                if (groupCode.isNotBlank()) append("$groupCode ")
                if (peerCount > 0) append("(n=$peerCount)")
                if (groupMedian != null) append(" · мед. ${formatCompact(groupMedian)}")
                if (studentPercentile != null) append(" · ${(studentPercentile * 100f).roundToInt()}%")
            }
            Text(
                text = leftText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = rightText.trim(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            drawRect(color = trackColor, size = size)
            val pct = (studentPercentile ?: 0f).coerceIn(0f, 1f)
            drawRect(
                color = primaryColor,
                size = Size(width = size.width * pct, height = size.height),
            )
            if (groupMedian != null && groupMax != null && groupMax > 0.0) {
                val medFrac = (groupMedian / groupMax).toFloat().coerceIn(0.02f, 0.98f)
                val x = size.width * medFrac
                drawLine(
                    color = medianColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 3f,
                )
            }
        }
    }
}

data class FocusSlice(
    val name: String,
    val sharePercent: Int,
    val colorHex: Long,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusShareBar(
    slices: List<FocusSlice>,
    modifier: Modifier = Modifier,
) {
    val active = slices.filter { it.sharePercent > 0 }
    val total = active.sumOf { it.sharePercent }.coerceAtLeast(1).toFloat()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            active.forEach { slice ->
                Box(
                    modifier = Modifier
                        .weight(slice.sharePercent / total)
                        .height(10.dp)
                        .background(Color(slice.colorHex)),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            active.take(4).forEach { slice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(slice.colorHex)),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${slice.name} ${slice.sharePercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun StalePlanBanner(
    onRegenerateAiPlan: () -> Unit,
    onSyncOnly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "Данные обновились",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Приоритеты уже пересчитаны. Можно обновить AI-план.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRegenerateAiPlan) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Обновить план", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = onSyncOnly) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Синхр.", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun TokenCostChip(
    providerLabel: String,
    modelId: String,
    promptTokens: Int,
    cachedPromptTokens: Int,
    completionTokens: Int,
    estimatedCostUsd: Double,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
    ) {
        val cacheInfo = if (cachedPromptTokens > 0) " (кэш:$cachedPromptTokens)" else ""
        val costText = if (estimatedCostUsd <= 0.0) {
            "локально"
        } else {
            String.format(Locale.US, "$%.4f", estimatedCostUsd)
        }
        Text(
            text = "$providerLabel · $modelId · $promptTokens$cacheInfo+$completionTokens ток. · $costText",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = onAction, shape = CircleShape) {
                    Text(actionLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Material 3 Expressive hero status block for the Dashboard: tells the student at a 0.5s glance
 * whether anything is burning, needs attention, or is calm, with optional expandable details.
 */
@Composable
fun ExpressiveHeroStatusCard(
    temperature: CourseTemperature,
    headline: String,
    summary: String,
    badgeText: String = "",
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    expandedContent: (@Composable () -> Unit)? = null,
) {
    val sem = LocalSemanticColors.current
    val accent = when (temperature) {
        CourseTemperature.BURNING -> sem.critical
        CourseTemperature.ATTENTION -> sem.behind
        CourseTemperature.CALM -> sem.ahead
    }
    val fg = MaterialTheme.colorScheme.onSurface
    val bg = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(30.dp),
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (badgeText.isNotBlank()) {
                Surface(
                    color = accent.copy(alpha = 0.14f),
                    contentColor = accent,
                    shape = CircleShape,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.headlineMedium,
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.88f),
                    maxLines = if (expandedContent != null) 6 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            expandedContent?.invoke()
        }
    }
}

/**
 * Material 3 Expressive squircle icon/monogram badge for subject cards and settings groups.
 */
@Composable
fun ExpressiveAvatarBadge(
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    letter: String = "",
) {
    Surface(
        modifier = modifier.size(44.dp),
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(16.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            } else {
                Text(
                    text = letter.take(2).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Material 3 Expressive pill segmented tab switcher.
 */
@Composable
fun ExpressiveSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CircleShape,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { idx, label ->
                val active = idx == selectedIndex
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            selected = active
                            role = Role.Tab
                        },
                    onClick = { onSelect(idx) },
                    shape = CircleShape,
                    color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive expandable card with squircle accent icon, live status subtitle,
 * rotating chevron, and spring physics. Keeps complex screens clean and scannable.
 */
@Composable
fun ExpressiveExpandableSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainerColor: Color,
    iconContentColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "chevron_rotation",
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(26.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Surface(
                onClick = onToggle,
                color = Color.Transparent,
                shape = RoundedCornerShape(26.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ExpressiveAvatarBadge(
                        containerColor = iconContainerColor,
                        contentColor = iconContentColor,
                        icon = icon,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!badgeText.isNullOrBlank()) {
                                Surface(
                                    color = iconContainerColor,
                                    contentColor = iconContentColor,
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Свернуть" else "Развернуть",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.rotate(chevronRotation),
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(
                    animationSpec = tween(210),
                ) + fadeOut(animationSpec = tween(140)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
        }
    }
}

private fun formatCompact(v: Double): String {
    return if (kotlin.math.abs(v - v.toLong()) < 0.05) {
        v.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", v)
    }
}
