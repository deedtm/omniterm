@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.ChangeEventKind
import io.github.deedtm.omniterm.domain.model.ChangeEventSource
import io.github.deedtm.omniterm.domain.model.Subject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Pure-Kotlin diff generator producing compact, human-readable [ChangeEvent] entries
 * between two consecutive [CanonicalGradeSummary] snapshots (0 LLM tokens).
 */
object GradeSummaryDiffEngine {

    fun computeDiffs(
        subject: Subject?,
        previous: CanonicalGradeSummary?,
        current: CanonicalGradeSummary,
        nowEpochMs: Long,
    ): List<ChangeEvent> {
        if (previous == null) return emptyList()
        val subjectId = subject?.id
        val subjectName = subject?.name ?: current.sourceTitle
        val events = mutableListOf<ChangeEvent>()

        val oldScore = previous.studentScore
        val newScore = current.studentScore
        if (oldScore != null && newScore != null && abs(newScore - oldScore) >= 0.05) {
            val delta = newScore - oldScore
            val sign = if (delta >= 0) "+" else ""
            val pctPart = buildPercentileShift(previous.studentPercentile, current.studentPercentile)
            events.add(
                ChangeEvent(
                    id = Uuid.random().toString(),
                    subjectId = subjectId,
                    subjectName = subjectName,
                    sourceType = ChangeEventSource.SHEET_SYNC,
                    eventKind = ChangeEventKind.SCORE_CHANGED,
                    title = "${formatNum(oldScore)} → ${formatNum(newScore)} б. ($sign${formatNum(delta)})",
                    detail = buildString {
                        append(current.sourceTitle)
                        if (pctPart.isNotEmpty()) append(" · $pctPart")
                        current.groupMedian?.let { append(" · мед. ${formatNum(it)}") }
                    },
                    deltaNumeric = delta,
                    timestampEpochMs = nowEpochMs,
                ),
            )
        }

        val oldGrade = previous.gradeLabel.trim()
        val newGrade = current.gradeLabel.trim()
        if (oldGrade.isNotEmpty() && newGrade.isNotEmpty() && !oldGrade.equals(newGrade, ignoreCase = true)) {
            events.add(
                ChangeEvent(
                    id = Uuid.random().toString(),
                    subjectId = subjectId,
                    subjectName = subjectName,
                    sourceType = ChangeEventSource.SHEET_SYNC,
                    eventKind = ChangeEventKind.GRADE_CHANGED,
                    title = "Оценка: $oldGrade → $newGrade",
                    detail = current.sourceTitle,
                    timestampEpochMs = nowEpochMs,
                ),
            )
        }

        val oldAdm = previous.admissionStatus.trim()
        val newAdm = current.admissionStatus.trim()
        if (oldAdm != newAdm && newAdm.isNotEmpty()) {
            events.add(
                ChangeEvent(
                    id = Uuid.random().toString(),
                    subjectId = subjectId,
                    subjectName = subjectName,
                    sourceType = ChangeEventSource.SHEET_SYNC,
                    eventKind = ChangeEventKind.ADMISSION_CHANGED,
                    title = "Допуск: $newAdm",
                    detail = current.sourceTitle,
                    timestampEpochMs = nowEpochMs,
                ),
            )
        }

        val oldLaggingTitles = previous.taskComparisons
            .filter { it.isLaggingBehindGroup && !it.isExpired }
            .map { it.taskTitle.trim().lowercase() }
            .toSet()
        current.taskComparisons
            .filter { it.isLaggingBehindGroup && !it.isExpired && it.taskTitle.trim().lowercase() !in oldLaggingTitles }
            .take(2)
            .forEach { task ->
                val donePct = (task.groupCompletionRate * 100f).roundToInt()
                events.add(
                    ChangeEvent(
                        id = Uuid.random().toString(),
                        subjectId = subjectId,
                        subjectName = subjectName,
                        sourceType = ChangeEventSource.SHEET_SYNC,
                        eventKind = ChangeEventKind.TASK_LAGGING_NEW,
                        title = "Появилось задание: ${task.taskTitle}",
                        detail = "Сдали $donePct% группы · ${current.sourceTitle}",
                        timestampEpochMs = nowEpochMs,
                    ),
                )
            }

        return events
    }

    private fun buildPercentileShift(oldPct: Float?, newPct: Float?): String {
        if (newPct == null) return ""
        val newInt = (newPct * 100f).roundToInt()
        if (oldPct == null) return "перц. $newInt%"
        val oldInt = (oldPct * 100f).roundToInt()
        return if (abs(newInt - oldInt) >= 2) "перц. $oldInt% → $newInt%" else "перц. $newInt%"
    }

    private fun formatNum(value: Double): String =
        if (abs(value - value.toLong()) < 0.05) value.roundToInt().toString()
        else NumberFormatter.formatDecimal(value, 1)
}
