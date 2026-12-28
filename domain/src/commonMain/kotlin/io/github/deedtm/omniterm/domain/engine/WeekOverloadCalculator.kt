package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.CalendarEventKind
import io.github.deedtm.omniterm.domain.model.CalendarScheduleItem
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.DayScheduleBucket
import io.github.deedtm.omniterm.domain.model.OverloadLevel
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.WeekOverloadSummary

/**
 * Pure-Kotlin 8-week schedule & workload aggregator detecting overloaded weeks/days.
 */
object WeekOverloadCalculator {

    private val shortDayNames = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    fun buildHorizon(
        subjects: List<Subject>,
        checklist: List<StudyChecklistItem>,
        metrics: List<SubjectMetric>,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
        weeksBefore: Int = 1,
        weeksAfter: Int = 6,
        termEndEpochDay: Long? = null,
    ): List<WeekOverloadSummary> {
        val activeSubjects = subjects.filter {
            !it.archived && it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED
        }
        val subjectMap = activeSubjects.associateBy { it.id }

        val todayDow = DateTimeUtils.isoDayOfWeek(todayEpochDay) // 1=Mon..7=Sun
        val currentWeekStart = todayEpochDay - (todayDow - 1)
        val horizonStart = currentWeekStart - weeksBefore * 7L
        val horizonEnd = currentWeekStart + (weeksAfter + 1) * 7L - 1L

        val events = collectEvents(
            activeSubjects = activeSubjects,
            subjectMap = subjectMap,
            checklist = checklist,
            metrics = metrics,
            horizonStart = horizonStart,
            horizonEnd = horizonEnd,
            termEndEpochDay = termEndEpochDay,
        )
        val eventsByDay = events.groupBy { it.epochDay }

        val weeks = mutableListOf<WeekOverloadSummary>()
        for (w in -weeksBefore..weeksAfter) {
            val weekStart = currentWeekStart + w * 7L
            val weekEnd = weekStart + 6L
            val days = (0L..6L).map { offset ->
                val day = weekStart + offset
                val dayItems = eventsByDay[day].orEmpty()
                    .sortedWith(
                        compareBy<CalendarScheduleItem> { it.kind.ordinal }
                            .thenBy { it.isDone }
                            .thenBy { it.subjectName.lowercase() },
                    )
                val dayWeight = dayItems
                    .filter { !it.isDone && it.kind != CalendarEventKind.SUBMISSION_WINDOW }
                    .sumOf { it.weight }
                DayScheduleBucket(
                    epochDay = day,
                    isoDayOfWeek = (offset + 1).toInt(),
                    items = dayItems,
                    totalWeight = dayWeight,
                )
            }
            val actionableCount = days.sumOf { it.actionableCount }
            val totalWeight = days.sumOf { it.totalWeight }
            val peakDay = days.maxByOrNull { it.actionableCount * 10.0 + it.totalWeight }
                ?.takeIf { it.actionableCount > 0 }
            val hasExam = days.any { bucket -> bucket.items.any { it.kind == CalendarEventKind.EXAM && !it.isDone } }
            val peakCount = peakDay?.actionableCount ?: 0

            val level = when {
                peakCount >= 3 || totalWeight >= 13.0 || (hasExam && actionableCount >= 4) -> OverloadLevel.OVERLOAD
                peakCount >= 2 && actionableCount >= 4 || totalWeight >= 9.0 -> OverloadLevel.HEAVY
                actionableCount >= 2 || totalWeight >= 4.0 -> OverloadLevel.MODERATE
                else -> OverloadLevel.LIGHT
            }
            val warning = when {
                peakDay != null && peakCount >= 3 -> {
                    val dowLabel = shortDayNames.getOrElse(peakDay.isoDayOfWeek - 1) { "" }
                    val sdachiWord = pluralRu(peakCount, "сдача", "сдачи", "сдач")
                    "Нагруженная неделя: пик в $dowLabel ($peakCount $sdachiWord) — начни заранее"
                }
                level == OverloadLevel.OVERLOAD -> {
                    val deadlineWord = pluralRu(actionableCount, "дедлайн", "дедлайна", "дедлайнов")
                    "Плотная неделя: $actionableCount $deadlineWord, лучше распределить заранее"
                }
                level == OverloadLevel.HEAVY && hasExam ->
                    "Экзаменационная неделя: лучше разгрузить остальные задачи"
                else -> null
            }

            weeks.add(
                WeekOverloadSummary(
                    weekStartEpochDay = weekStart,
                    weekEndEpochDay = weekEnd,
                    days = days,
                    actionableCount = actionableCount,
                    totalWeight = totalWeight,
                    level = level,
                    peakDayEpochDay = peakDay?.epochDay,
                    warningNote = warning,
                ),
            )
        }
        return weeks
    }

    fun collectAllExportableEvents(
        subjects: List<Subject>,
        checklist: List<StudyChecklistItem>,
        metrics: List<SubjectMetric>,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): List<CalendarScheduleItem> {
        val activeSubjects = subjects.filter {
            !it.archived && it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED
        }
        val subjectMap = activeSubjects.associateBy { it.id }
        val minDay = todayEpochDay - 7L
        val maxDay = todayEpochDay + 180L
        return collectEvents(
            activeSubjects = activeSubjects,
            subjectMap = subjectMap,
            checklist = checklist,
            metrics = metrics,
            horizonStart = minDay,
            horizonEnd = maxDay,
            includeSubmissionWindows = false,
        ).filter { !it.isDone && it.kind != CalendarEventKind.SUBMISSION_WINDOW }
            .sortedBy { it.epochDay }
    }

    private fun collectEvents(
        activeSubjects: List<Subject>,
        subjectMap: Map<String, Subject>,
        checklist: List<StudyChecklistItem>,
        metrics: List<SubjectMetric>,
        horizonStart: Long,
        horizonEnd: Long,
        includeSubmissionWindows: Boolean = true,
        termEndEpochDay: Long? = null,
    ): List<CalendarScheduleItem> {
        val out = mutableListOf<CalendarScheduleItem>()

        activeSubjects.forEach { subj ->
            val examDay = subj.examEpochDay
            if (examDay != null && examDay in horizonStart..horizonEnd) {
                out.add(
                    CalendarScheduleItem(
                        stableId = "exam-${subj.id}",
                        subjectId = subj.id,
                        subjectName = subj.name,
                        subjectColorHex = subj.colorHex,
                        title = "${subj.name}: ${subj.displayTargetLabel}",
                        kind = CalendarEventKind.EXAM,
                        epochDay = examDay,
                        weight = 5.0,
                        hasLatePenalty = true,
                        isDone = false,
                        detail = subj.rules.checkingFormat.ifBlank { subj.rules.gradingSystem }.take(180),
                    ),
                )
            }
        }

        val dedupedChecklist = ChecklistDeduplicator.deduplicate(
            items = checklist,
            subjectNamesById = subjectMap.mapValues { it.value.name },
        ).kept

        dedupedChecklist.forEach { item ->
            val due = item.dueEpochDay ?: return@forEach
            if (due !in horizonStart..horizonEnd) return@forEach
            val subj = subjectMap[item.subjectId] ?: return@forEach
            val weight = when {
                item.kind == TaskKind.TEST || item.kind == TaskKind.EXAM_QUESTION -> 3.5
                item.hasLatePenalty -> 3.0
                else -> 2.0
            }
            out.add(
                CalendarScheduleItem(
                    stableId = "task-${item.id}",
                    subjectId = subj.id,
                    subjectName = subj.name,
                    subjectColorHex = subj.colorHex,
                    title = item.title,
                    kind = CalendarEventKind.DEADLINE,
                    epochDay = due,
                    weight = weight,
                    hasLatePenalty = item.hasLatePenalty,
                    isDone = item.status == TaskStatus.DONE,
                    detail = item.kind.labelRu + if (item.hasLatePenalty) " · штраф за просрочку" else "",
                ),
            )
        }

        metrics.forEach { metric ->
            if (!metric.isHardBarrier) return@forEach
            val deadline = metric.deadlineEpochDay ?: return@forEach
            if (deadline !in horizonStart..horizonEnd) return@forEach
            val subj = subjectMap[metric.subjectId] ?: return@forEach
            val eff = metric.effectiveNumeric
            val done = metric.targetNumeric != null &&
                eff != null &&
                eff >= metric.targetNumeric
            out.add(
                CalendarScheduleItem(
                    stableId = "barrier-${metric.id}",
                    subjectId = subj.id,
                    subjectName = subj.name,
                    subjectColorHex = subj.colorHex,
                    title = "Барьер: ${metric.title}",
                    kind = CalendarEventKind.BARRIER,
                    epochDay = deadline,
                    weight = 3.0,
                    hasLatePenalty = true,
                    isDone = done,
                    detail = metric.targetNumeric?.let { "Цель: $it ${metric.unit}" }.orEmpty(),
                ),
            )
        }

        if (includeSubmissionWindows) {
            for (day in horizonStart..horizonEnd) {
                if (termEndEpochDay != null && day > termEndEpochDay) continue
                val dow = DateTimeUtils.isoDayOfWeek(day)
                activeSubjects.forEach { subj ->
                    val examDay = subj.examEpochDay
                    if (examDay != null && day > examDay) return@forEach
                    if (dow in subj.submissionDaysOfWeek) {
                        out.add(
                            CalendarScheduleItem(
                                stableId = "sub-${subj.id}-$day",
                                subjectId = subj.id,
                                subjectName = subj.name,
                                subjectColorHex = subj.colorHex,
                                title = "Окно сдачи: ${subj.name}",
                                kind = CalendarEventKind.SUBMISSION_WINDOW,
                                epochDay = day,
                                weight = 0.0,
                            ),
                        )
                    }
                }
            }
        }

        return out
    }

    private fun pluralRu(count: Int, one: String, few: String, many: String): String {
        val mod100 = kotlin.math.abs(count) % 100
        val mod10 = mod100 % 10
        return when {
            mod100 in 11..14 -> many
            mod10 == 1 -> one
            mod10 in 2..4 -> few
            else -> many
        }
    }
}
