package io.github.deedtm.omniterm.presentation.subjects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.designsystem.components.GroupDistributionChart
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Local-only group standings bottom sheet.
 * Shows real peer names by default (user decision) with a 1-tap "Скрыть имена" toggle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupPerformanceSheet(
    roster: GroupRosterSnapshot,
    onDismiss: () -> Unit,
) {
    var hideNames by remember(roster.sourceId) { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (roster.groupCode.isNotBlank()) "Группа ${roster.groupCode}" else "Успеваемость группы",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilterChip(
                    selected = hideNames,
                    onClick = { hideNames = !hideNames },
                    shape = CircleShape,
                    leadingIcon = {
                        Icon(
                            imageVector = if (hideNames) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = {
                        Text(
                            text = if (hideNames) "Показать имена" else "Скрыть имена",
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip(
                    label = "Место",
                    value = roster.currentUserRank?.let { "#$it/${roster.rankedCount}" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = "Медиана",
                    value = roster.medianScore?.let(::fmtScore) ?: "—",
                    modifier = Modifier.weight(1f),
                )
                StatChip(
                    label = "Среднее",
                    value = roster.meanScore?.let(::fmtScore) ?: "—",
                    modifier = Modifier.weight(1f),
                )
                val topPeerScore = remember(roster.peers) {
                    roster.peers.mapNotNull { it.totalScore }.maxOrNull()
                }
                StatChip(
                    label = "Лидер",
                    value = (topPeerScore ?: roster.maxScore)?.let(::fmtScore) ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }

            if (roster.histogram.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Распределение баллов",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GroupDistributionChart(buckets = roster.histogram)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(
                    roster.peers,
                    key = { idx, it -> "${idx}_${it.rank}_${it.anonymizedLabel}" },
                ) { _, peer ->
                    val bg = if (peer.isCurrentUser) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val fg = if (peer.isCurrentUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Surface(
                        color = bg,
                        contentColor = fg,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (peer.rank > 0) "#${peer.rank}" else "—",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(34.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                val shownName = if (hideNames) peer.anonymizedLabel else peer.displayName
                                Text(
                                    text = shownName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (peer.isCurrentUser) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildList {
                                    if (peer.gradeLabel.isNotBlank()) add(peer.gradeLabel)
                                    if (peer.admissionStatus.isNotBlank()) add(peer.admissionStatus)
                                    if (peer.totalTasksCount > 0) add("работ ${peer.completedTasksCount}/${peer.totalTasksCount}")
                                }.joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fg.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = peer.totalScore?.let(::fmtScore) ?: "—",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun fmtScore(v: Double): String =
    if (abs(v - v.toLong()) < 0.05) v.roundToInt().toString()
    else String.format(Locale.US, "%.1f", v)
