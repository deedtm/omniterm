package io.github.deedtm.omniterm.presentation.subjects

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.deedtm.omniterm.core.text.FuzzyNameMatcher
import io.github.deedtm.omniterm.designsystem.components.EmptyStateCard
import io.github.deedtm.omniterm.designsystem.components.GroupDistributionChart
import io.github.deedtm.omniterm.designsystem.theme.LocalSemanticColors
import io.github.deedtm.omniterm.domain.model.AggregatedGroupPeer
import io.github.deedtm.omniterm.domain.model.GroupSemesterOverview
import io.github.deedtm.omniterm.domain.model.SubjectPersonalResultRow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single-page cross-subject results & group standings overview ("Итоги и группа").
 * Strictly LOCAL-ONLY peer standings with 1-tap "Скрыть имена" toggle and head-to-head comparison.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupOverviewSection(
    overview: GroupSemesterOverview,
    onOpenSubject: (String) -> Unit,
    modifier: Modifier = Modifier,
    hideNames: Boolean = false,
    onHideNamesChange: (Boolean) -> Unit = {},
    selectedSubjectId: String? = null,
    onSelectSubject: (String?) -> Unit = {},
) {
    var comparingPeer by remember { mutableStateOf<AggregatedGroupPeer?>(null) }

    val semantic = LocalSemanticColors.current
    val selectedRoster = remember(overview.rostersBySubject, selectedSubjectId) {
        selectedSubjectId?.let { id -> overview.rostersBySubject.firstOrNull { it.subjectId == id } }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hero") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (overview.groupCode.isNotBlank()) "Группа ${overview.groupCode}" else "Сводка",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Только на устройстве",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        if (overview.rankedPeers.isNotEmpty() || overview.rostersBySubject.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            FilterChip(
                                selected = hideNames,
                                onClick = { onHideNamesChange(!hideNames) },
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
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OverviewStatTile(
                            label = "Место",
                            value = overview.currentUserOverallRank?.let { "#$it/${overview.totalRankedPeers}" } ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                        OverviewStatTile(
                            label = "Выше группы",
                            value = overview.currentUserAveragePercentile?.let { "${(it * 100f).roundToInt()}%" } ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                        OverviewStatTile(
                            label = "Выше медианы",
                            value = if (overview.subjectsWithMedianCount > 0) {
                                "${overview.subjectsAboveMedianCount}/${overview.subjectsWithMedianCount}"
                            } else {
                                "—"
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item(key = "results_header") {
            Text(
                text = "Все мои результаты (${overview.personalResults.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            )
        }

        if (overview.personalResults.isEmpty()) {
            item(key = "no_subjects") {
                EmptyStateCard(
                    title = "Курсов пока нет",
                    subtitle = "Добавь курсы и подключи таблицы — здесь соберутся итоги.",
                )
            }
        } else {
            items(overview.personalResults, key = { "res_${it.subjectId}" }) { row ->
                PersonalResultCard(
                    row = row,
                    positiveColor = semantic.ahead,
                    warnColor = semantic.behind,
                    onClick = { onOpenSubject(row.subjectId) },
                )
            }
        }

        item(key = "standings_header") {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Рейтинг группы",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp),
                )
                if (overview.rostersBySubject.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedSubjectId == null,
                            onClick = { onSelectSubject(null) },
                            shape = CircleShape,
                            label = { Text("Все курсы", maxLines = 1, softWrap = false) },
                        )
                        overview.rostersBySubject.forEach { roster ->
                            val label = overview.subjectNamesById[roster.subjectId] ?: roster.sourceTitle
                            FilterChip(
                                selected = selectedSubjectId == roster.subjectId,
                                onClick = { onSelectSubject(roster.subjectId) },
                                shape = CircleShape,
                                label = { Text(label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                }
            }
        }

        if (overview.rankedPeers.isEmpty()) {
            item(key = "no_group_data") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Подключи и обнови таблицы, чтобы увидеть рейтинг группы.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else if (selectedRoster != null) {
            if (selectedRoster.histogram.isNotEmpty()) {
                item(key = "subject_hist") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Распределение · мед. ${selectedRoster.medianScore?.let(::fmtNum) ?: "—"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            GroupDistributionChart(buckets = selectedRoster.histogram)
                        }
                    }
                }
            }
            itemsIndexed(
                selectedRoster.peers,
                key = { idx, p -> "sub_${selectedRoster.subjectId}_${idx}_${p.anonymizedLabel}" },
            ) { _, peer ->
                val matchedPeer = if (!peer.isCurrentUser) {
                    overview.rankedPeers.firstOrNull { agg ->
                        !agg.isCurrentUser && FuzzyNameMatcher.matchScore(agg.displayName, peer.displayName) >= 0.84
                    }
                } else {
                    null
                }
                val bg = if (peer.isCurrentUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                val fg = if (peer.isCurrentUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                Surface(
                    color = bg,
                    contentColor = fg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = matchedPeer != null) {
                            if (matchedPeer != null) comparingPeer = matchedPeer
                        },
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
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.widthIn(min = 34.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hideNames) peer.anonymizedLabel else peer.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (peer.isCurrentUser) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = listOfNotNull(
                                peer.gradeLabel.takeIf { it.isNotBlank() },
                                peer.admissionStatus.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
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
                            text = peer.totalScore?.let(::fmtNum) ?: "—",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (matchedPeer != null) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = fg.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        } else {
            items(overview.rankedPeers, key = { "agg_${it.peerKey}" }) { peer ->
                val bg = if (peer.isCurrentUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                val fg = if (peer.isCurrentUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                Surface(
                    color = bg,
                    contentColor = fg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !peer.isCurrentUser) { comparingPeer = peer },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "#${peer.overallRank}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(34.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hideNames) peer.anonymizedLabel else peer.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (peer.isCurrentUser) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val avgRankText = peer.averageRank?.let { " · ср. #${fmtNum(it.toDouble())}" }.orEmpty()
                            Text(
                                text = "${peer.subjectsCoveredCount}/${peer.totalGroupSubjectsCount} курс.$avgRankText",
                                style = MaterialTheme.typography.labelSmall,
                                color = fg.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "${(peer.averagePercentile * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!peer.isCurrentUser) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = fg.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    comparingPeer?.let { peer ->
        PeerComparisonSheet(
            peer = peer,
            hideNames = hideNames,
            onDismiss = { comparingPeer = null },
        )
    }
}

@Composable
private fun OverviewStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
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

@Composable
private fun PersonalResultCard(
    row: SubjectPersonalResultRow,
    positiveColor: Color,
    warnColor: Color,
    onClick: () -> Unit,
) {
    val accent = Color(row.colorHex.toInt() or 0xFF000000.toInt())
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val score = row.score
            val maxScore = row.maxScore
            val groupMedian = row.groupMedian
            val deltaFromMedian = row.deltaFromMedian
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.subjectName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaParts = buildList {
                        val completionWord = row.finalResultLabel.ifBlank { "Сдан" }
                        if (row.isCompleted && (score != null || (row.gradeLabel.isNotBlank() && row.gradeLabel != completionWord))) {
                            add(completionWord)
                        }
                        if (row.rank != null && row.rankedCount > 0) add("#${row.rank}/${row.rankedCount}")
                        if (deltaFromMedian == null && groupMedian != null) add("мед. ${fmtNum(groupMedian)}")
                        if (row.admissionStatus.isNotBlank()) add(row.admissionStatus)
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    val primaryText = when {
                        score != null && maxScore != null && maxScore > 0.0 ->
                            "${fmtNum(score)}/${fmtNum(maxScore)}"
                        score != null -> fmtNum(score)
                        row.gradeLabel.isNotBlank() -> row.gradeLabel
                        row.isCompleted -> row.finalResultLabel.ifBlank { "Сдан" }
                        else -> "—"
                    }
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val secondaryText = when {
                        deltaFromMedian != null -> {
                            if (kotlin.math.abs(deltaFromMedian) < 0.05) {
                                "= мед."
                            } else {
                                val sign = if (deltaFromMedian > 0.0) "+" else ""
                                "$sign${fmtNum(deltaFromMedian)} к мед."
                            }
                        }
                        score != null && row.gradeLabel.isNotBlank() -> row.gradeLabel
                        else -> ""
                    }
                    if (secondaryText.isNotBlank()) {
                        val secColor = when {
                            deltaFromMedian != null && deltaFromMedian >= 0.0 -> positiveColor
                            deltaFromMedian != null -> warnColor
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = secondaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = secColor,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            val scoreForBar = row.score
            val barMax = row.maxScore?.takeIf { it > 0.0 } ?: row.groupMax?.takeIf { it > 0.0 }
            if (scoreForBar != null && barMax != null) {
                val frac = (scoreForBar / barMax).toFloat().coerceIn(0f, 1f)
                val medFrac = row.groupMedian?.let { (it / barMax).toFloat().coerceIn(0f, 1f) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(accent),
                    )
                    if (medFrac != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(medFrac)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeerComparisonSheet(
    peer: AggregatedGroupPeer,
    hideNames: Boolean,
    onDismiss: () -> Unit,
) {
    val semantic = LocalSemanticColors.current
    val shownName = if (hideNames) peer.anonymizedLabel else peer.displayName
    val comparable = peer.subjectScores.filter { it.currentUserScore != null && it.score != null }
    val aheadCount = comparable.count { (it.deltaVsCurrentUser ?: 0.0) > 0.05 }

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
            Column {
                Text(
                    text = "Ты vs $shownName",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (comparable.isNotEmpty()) {
                    Text(
                        text = "Ты выше по $aheadCount из ${comparable.size} общих курсов",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(peer.subjectScores, key = { "cmp_${it.subjectId}" }) { item ->
                    val delta = item.deltaVsCurrentUser
                    val deltaColor = when {
                        delta == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        delta > 0.05 -> semantic.ahead
                        delta < -0.05 -> semantic.behind
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.subjectName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val myPart = item.currentUserScore?.let { sc ->
                                    val r = item.currentUserRank?.let { " (#$it)" }.orEmpty()
                                    "Ты: ${fmtNum(sc)}$r"
                                } ?: "Ты: —"
                                val peerPart = item.score?.let { sc ->
                                    val r = if (item.rank > 0) " (#${item.rank})" else ""
                                    "$shownName: ${fmtNum(sc)}$r"
                                } ?: "$shownName: —"
                                Text(
                                    text = "$myPart · $peerPart",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (delta != null) {
                                val sign = if (delta > 0.05) "+" else ""
                                Text(
                                    text = "$sign${fmtNum(delta)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = deltaColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fmtNum(v: Double): String =
    if (abs(v - v.toLong()) < 0.05) v.roundToInt().toString()
    else String.format(Locale.US, "%.1f", v)
