package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CheatabilityLevel
import io.github.deedtm.omniterm.domain.model.CourseImportance
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseUrgencyPolicy
import io.github.deedtm.omniterm.domain.model.DeterministicSubjectScore
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.MetricPaceForecast
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Zero-token local analytics engine combining barrier trajectory pacing, weekly submission-window
 * cadence, sheet-inferred escalating delay penalties, and group percentile comparisons.
 */
class DeterministicPriorityEngine {

    fun evaluate(
        subjects: List<CanonicalSubjectState>,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): List<DeterministicSubjectScore> {
        if (subjects.isEmpty()) return emptyList()

        val drafts = subjects.map { state -> scoreSingle(state, todayEpochDay) }
        val activeUrgentExists = drafts.any { it.healthBadge != SubjectHealth.COMPLETED && it.urgencyScore >= 25 }
        val focusWeights = drafts.map { draft ->
            when {
                draft.healthBadge == SubjectHealth.COMPLETED -> 0
                draft.urgencyScore < 25 && activeUrgentExists -> 0
                draft.urgencyScore < 15 -> 0
                else -> draft.urgencyScore
            }
        }
        val shares = allocateFocusShares(focusWeights)

        return drafts.mapIndexed { index, draft ->
            draft.copy(focusSharePercent = shares[index])
        }.sortedByDescending { it.urgencyScore }
    }

    fun computeMetricForecasts(
        state: CanonicalSubjectState,
        todayEpochDay: Long = DateTimeUtils.currentEpochDay(),
    ): Map<String, MetricPaceForecast> {
        val out = linkedMapOf<String, MetricPaceForecast>()
        state.metrics.forEach { metric ->
            out[metric.id] = evaluateSingleMetric(
                m = metric,
                history = state.metricHistory.filter { it.metricId == metric.id },
                examDaysRemaining = state.examDaysRemaining,
                termDaysRemaining = state.termDaysRemaining,
                todayEpochDay = todayEpochDay,
                weakSpots = null,
                strongSpots = null,
                reasons = null,
            ).forecast
        }
        return out
    }

    private fun allocateFocusShares(weights: List<Int>): List<Int> {
        if (weights.isEmpty()) return emptyList()
        val sumWeights = weights.sum()
        if (sumWeights <= 0) return List(weights.size) { 0 }
        val nonZeroIndices = weights.indices.filter { weights[it] > 0 }
        if (nonZeroIndices.size == 1) {
            return List(weights.size) { if (it == nonZeroIndices[0]) 100 else 0 }
        }

        val exact = weights.map { (it.toDouble() / sumWeights.toDouble()) * 100.0 }
        val base = exact.map { it.toInt() }.toMutableList()
        var remainder = 100 - base.sum()

        val order = nonZeroIndices.sortedByDescending { exact[it] - base[it] }
        var idx = 0
        while (remainder > 0 && order.isNotEmpty()) {
            base[order[idx % order.size]] += 1
            remainder -= 1
            idx += 1
        }
        return base
    }

    private fun scoreSingle(state: CanonicalSubjectState, todayEpochDay: Long): DeterministicSubjectScore {
        val primaryGrade = state.gradeSummaries.firstOrNull {
            it.groupPeerCount > 0 || it.overallColorScore != null
        } ?: state.gradeSummaries.firstOrNull()

        if (state.rules.lifecycleStatus == CourseLifecycleStatus.COMPLETED) {
            val label = state.rules.finalResultLabel.ifBlank { "Курс завершён" }
            return DeterministicSubjectScore(
                subjectId = state.subjectId,
                subjectName = state.subjectName,
                urgencyScore = 0,
                healthBadge = SubjectHealth.COMPLETED,
                focusSharePercent = 0,
                primaryGradeSummary = primaryGrade,
                metricForecasts = emptyMap(),
                weakSpots = emptyList(),
                strongSpots = listOf(label),
                reasons = listOf(label),
            )
        }

        var score = 15
        val weakSpots = mutableListOf<String>()
        val strongSpots = mutableListOf<String>()
        val reasons = mutableListOf<String>()
        var hasCriticalStatus = false

        val blueprint = state.rules.blueprint
        val policy = blueprint?.urgencyPolicy ?: CourseUrgencyPolicy()
        val isPassFail = state.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL
        val isRelaxed = state.rules.lifecycleStatus == CourseLifecycleStatus.RELAXED
        val daysLeft = state.examDaysRemaining

        state.gradeSummaries.forEach { summary ->
            val adm = summary.admissionStatus.lowercase()
            val gr = summary.gradeLabel.lowercase()
            val hasExplicitAdmissionFail = adm.contains("недопуск") || adm.contains("fail") || gr.contains("недопуск")
            val comfortableCohortPace = policy.ignoreMidSemesterFailGrades &&
                summary.studentPercentile != null &&
                summary.studentPercentile >= 0.55f &&
                (daysLeft == null || daysLeft > 14)

            when {
                hasExplicitAdmissionFail -> {
                    hasCriticalStatus = true
                    score += 35
                    val label = summary.admissionStatus.ifBlank { summary.gradeLabel }
                    weakSpots.add("${summary.sourceTitle}: статус «$label»")
                    reasons.add("Критический статус: $label")
                }
                gr == "fx" || gr == "f" -> {
                    when {
                        comfortableCohortPace -> {
                            score += 10
                            reasons.add("Текущая оценка ${summary.gradeLabel} (семестр идёт, темп выше медианы)")
                        }
                        summary.studentPercentile == null && (daysLeft == null || daysLeft > 14) -> {
                            score += 10
                            reasons.add("Текущая оценка ${summary.gradeLabel} (семестр идёт, рейтинг группы не задан)")
                        }
                        (summary.studentPercentile != null && summary.studentPercentile < 0.30f) ||
                            (daysLeft != null && daysLeft in 0..14) ||
                            !policy.ignoreMidSemesterFailGrades -> {
                            hasCriticalStatus = true
                            score += 32
                            weakSpots.add("${summary.sourceTitle}: оценка «${summary.gradeLabel}»")
                            reasons.add("Срочный статус: ${summary.gradeLabel}")
                        }
                        else -> {
                            score += 18
                            weakSpots.add("${summary.sourceTitle}: оценка «${summary.gradeLabel}»")
                            reasons.add("Оценка ${summary.gradeLabel} (нужен добор баллов)")
                        }
                    }
                }
                gr.startsWith("f -") || gr.startsWith("f-") -> {
                    if (comfortableCohortPace) {
                        score += 6
                        reasons.add("Текущая оценка ${summary.gradeLabel} (выше медианы группы)")
                    } else {
                        score += 18
                        reasons.add("Оценка ${summary.gradeLabel} (близко к порогу)")
                    }
                }
            }

            if (!summary.usesColorBasedGrading &&
                summary.scoreDeltaSinceLastSync != null &&
                summary.scoreDeltaSinceLastSync > 0.0
            ) {
                strongSpots.add("${summary.sourceTitle}: +${formatNum(summary.scoreDeltaSinceLastSync)} б. с последнего обновления")
            }

            summary.graderComments.take(3).forEach { comment ->
                weakSpots.add("Комментарий: $comment")
            }
        }

        val metricEval = evaluateMetrics(
            state = state,
            todayEpochDay = todayEpochDay,
            weakSpots = weakSpots,
            strongSpots = strongSpots,
            reasons = reasons,
        )
        score += metricEval.boost
        if (metricEval.critical) hasCriticalStatus = true

        if (primaryGrade != null) {
            val (peerDelta, colorOrTaskCritical) = evaluatePeerAndColorComparison(
                summary = primaryGrade,
                daysUntilNextSubmission = state.daysUntilNextSubmission,
                policy = policy,
                weakSpots = weakSpots,
                strongSpots = strongSpots,
                reasons = reasons,
            )
            score += peerDelta
            if (colorOrTaskCritical) hasCriticalStatus = true
        }

        var passThresholdMet = false
        val passThr = blueprint?.passThresholdScore
        if (isPassFail && passThr != null && primaryGrade?.studentScore != null) {
            if (primaryGrade.studentScore >= passThr - 1e-6) {
                passThresholdMet = true
                score -= 14
                strongSpots.add("Порог зачёта выполнен (${formatNum(primaryGrade.studentScore)}/${formatNum(passThr)})")
                reasons.add("Порог зачёта набран")
            } else {
                val missing = passThr - primaryGrade.studentScore
                weakSpots.add("До зачёта: не хватает ${formatNum(missing)} б. (порог ${formatNum(passThr)})")
            }
        }

        if (daysLeft != null && daysLeft >= 0) {
            val examBoost = when {
                daysLeft == 0 -> 25
                daysLeft <= 3 -> 24
                daysLeft <= 7 -> 18
                daysLeft <= 14 -> 12
                daysLeft <= 30 -> 6
                daysLeft <= 60 -> 2
                else -> 0
            }
            if (examBoost > 0) {
                score += examBoost
                reasons.add(
                    if (daysLeft == 0) "Экзамен или зачёт сегодня"
                    else "До экзамена $daysLeft дн.",
                )
            }
        }

        val deadlineEval = evaluateDeadlines(
            state = state,
            weakSpots = weakSpots,
            reasons = reasons,
        )
        score += deadlineEval.first
        if (deadlineEval.second) hasCriticalStatus = true

        if (state.checklistSummary.total > 0 && state.checklistSummary.done == state.checklistSummary.total) {
            strongSpots.add("Все ${state.checklistSummary.total} дедлайнов закрыты")
        }

        // If pass/fail credit threshold is already met, downgrade any residual noise to calm/ahead.
        if (isPassFail && passThresholdMet) {
            hasCriticalStatus = false
            score = score.coerceAtMost(20)
        }

        val baseImportance = if (hasCriticalStatus && !isRelaxed) {
            state.rules.importance.multiplier.coerceAtLeast(1.0f)
        } else {
            state.rules.importance.multiplier * state.rules.cheatability.loadMultiplier
        }
        val lifecycleMultiplier = if (isRelaxed) 0.4f else 1.0f
        if (isRelaxed) {
            hasCriticalStatus = false
            reasons.add("Спокойный режим")
        }
        if (state.rules.importance == CourseImportance.CRITICAL && !isRelaxed) {
            reasons.add("Приоритетный предмет")
        }
        if (state.rules.cheatability == CheatabilityLevel.HIGH && !hasCriticalStatus) {
            strongSpots.add("Низкие затраты на поддержание курса")
        }

        var finalUrgency = (score * baseImportance * lifecycleMultiplier).roundToInt().coerceIn(5, 100)
        if (isPassFail && passThresholdMet) {
            finalUrgency = finalUrgency.coerceAtMost(20)
        }
        val hasActiveLagging = policy.trackLaggingTasks &&
            primaryGrade?.taskComparisons?.any {
                it.isLaggingBehindGroup && !it.isExpired && it.retakePolicy != TaskRetakePolicy.CONTINUOUS_POOL
            } == true
        val hasImminentLagging = hasActiveLagging && state.daysUntilNextSubmission != null && state.daysUntilNextSubmission <= 2
        val hasImminentDeadline = state.upcomingDeadlines.any { it.daysUntilDue != null && it.daysUntilDue in 0..2 }
        val isAheadByColor = primaryGrade?.overallColorScore?.let { it >= 0.50f } == true
        val isAheadByPercentile = policy.trackPeerComparison &&
            !primaryGrade?.usesColorBasedGrading.orFalse() &&
            primaryGrade?.studentPercentile != null &&
            primaryGrade.studentPercentile >= 0.70f
        val isAheadByMetric = state.metrics.isNotEmpty() &&
            metricEval.forecasts.values.none { it.status == PaceStatus.CRITICAL || it.status == PaceStatus.ACCELERATE } &&
            metricEval.forecasts.values.any { it.status == PaceStatus.CLEARED || it.status == PaceStatus.ON_TRACK }

        val health = when {
            hasCriticalStatus || finalUrgency >= 75 -> SubjectHealth.CRITICAL
            finalUrgency >= 52 -> SubjectHealth.BEHIND
            !hasImminentLagging && !hasImminentDeadline &&
                (passThresholdMet || isAheadByColor || isAheadByPercentile || isAheadByMetric) &&
                finalUrgency < 38 -> SubjectHealth.AHEAD
            else -> SubjectHealth.ON_TRACK
        }

        if (reasons.isEmpty()) {
            reasons.add("Ровный темп без срочных рисков")
        }

        return DeterministicSubjectScore(
            subjectId = state.subjectId,
            subjectName = state.subjectName,
            urgencyScore = finalUrgency,
            healthBadge = health,
            focusSharePercent = 0,
            primaryGradeSummary = primaryGrade,
            metricForecasts = metricEval.forecasts,
            weakSpots = weakSpots.distinct(),
            strongSpots = strongSpots.distinct(),
            reasons = reasons.distinct(),
        )
    }

    private data class MetricsEvalResult(
        val boost: Int,
        val critical: Boolean,
        val forecasts: Map<String, MetricPaceForecast>,
    )

    private data class SingleMetricOutcome(
        val boost: Int,
        val critical: Boolean,
        val forecast: MetricPaceForecast,
    )

    private fun evaluateMetrics(
        state: CanonicalSubjectState,
        todayEpochDay: Long,
        weakSpots: MutableList<String>,
        strongSpots: MutableList<String>,
        reasons: MutableList<String>,
    ): MetricsEvalResult {
        var totalBoost = 0
        var anyCritical = false
        val forecasts = linkedMapOf<String, MetricPaceForecast>()

        state.metrics.forEach { m ->
            val outcome = evaluateSingleMetric(
                m = m,
                history = state.metricHistory.filter { it.metricId == m.id },
                examDaysRemaining = state.examDaysRemaining,
                termDaysRemaining = state.termDaysRemaining,
                todayEpochDay = todayEpochDay,
                weakSpots = weakSpots,
                strongSpots = strongSpots,
                reasons = reasons,
            )
            forecasts[m.id] = outcome.forecast
            totalBoost += outcome.boost
            if (outcome.critical) anyCritical = true
        }

        return MetricsEvalResult(
            boost = totalBoost.coerceIn(-12, 45),
            critical = anyCritical,
            forecasts = forecasts,
        )
    }

    private fun evaluateSingleMetric(
        m: SubjectMetric,
        history: List<MetricHistoryPoint>,
        examDaysRemaining: Int?,
        termDaysRemaining: Int?,
        todayEpochDay: Long,
        weakSpots: MutableList<String>?,
        strongSpots: MutableList<String>?,
        reasons: MutableList<String>?,
    ): SingleMetricOutcome {
        val daysLeft = m.deadlineEpochDay?.let { (it - todayEpochDay).toInt() }
            ?: examDaysRemaining
            ?: termDaysRemaining
        val weeksLeft = daysLeft?.takeIf { it > 0 }?.let { (it / 7.0).coerceAtLeast(0.25) }

        val sortedHist = history.sortedBy { it.epochDay }
        var observedPerWeek: Double? = null
        var historySpanDays = 0
        if (sortedHist.size >= 2) {
            val latest = sortedHist.last()
            val window = sortedHist.filter { latest.epochDay - it.epochDay <= 28 }
                .let { if (it.size >= 2) it else sortedHist }
            val earliest = window.first()
            historySpanDays = (latest.epochDay - earliest.epochDay).toInt()
            if (historySpanDays >= 3) {
                observedPerWeek = ((latest.effectiveNumeric - earliest.effectiveNumeric) / (historySpanDays / 7.0))
                    .coerceAtLeast(0.0)
            }
        }

        val eff = m.effectiveNumeric
        val target = m.targetNumeric
        val adjSuffix = when {
            m.manualAdjustment > 0 -> " (+${formatNum(m.manualAdjustment)} доп.)"
            m.manualAdjustment < 0 -> " (${formatNum(m.manualAdjustment)} штраф)"
            else -> ""
        }

        val lowText = m.currentText.lowercase()
        val explicitFail = lowText.contains("незач") || lowText.contains("недоп") ||
            lowText.contains("долг") || lowText.contains("fail")
        if (explicitFail) {
            weakSpots?.add("${m.title}: ${m.currentText}$adjSuffix")
            reasons?.add("Статус по «${m.title}»: ${m.currentText}")
            return SingleMetricOutcome(
                boost = if (m.isHardBarrier) 35 else 20,
                critical = m.isHardBarrier,
                forecast = MetricPaceForecast(m.id, null, observedPerWeek, weeksLeft, PaceStatus.CRITICAL),
            )
        }

        if (eff == null || target == null || target <= 0.0) {
            return SingleMetricOutcome(
                boost = 0,
                critical = false,
                forecast = MetricPaceForecast(m.id, null, observedPerWeek, weeksLeft, PaceStatus.UNKNOWN),
            )
        }

        if (eff + 1e-6 >= target) {
            strongSpots?.add("${m.title}: ${formatNum(eff)}/${formatNum(target)}$adjSuffix")
            return SingleMetricOutcome(
                boost = -6,
                critical = false,
                forecast = MetricPaceForecast(m.id, 0.0, observedPerWeek, weeksLeft, PaceStatus.CLEARED),
            )
        }

        if (daysLeft != null && daysLeft <= 0) {
            if (daysLeft < -14) {
                // Distant past metric deadline is stale noise — do not keep course permanently CRITICAL
                return SingleMetricOutcome(
                    boost = 0,
                    critical = false,
                    forecast = MetricPaceForecast(m.id, null, observedPerWeek, 0.0, PaceStatus.UNKNOWN),
                )
            }
            if (m.isHardBarrier) {
                weakSpots?.add("${m.title}: ${formatNum(eff)}/${formatNum(target)} — срок барьера истёк")
                reasons?.add("Не выполнен барьер в срок: ${m.title}")
            } else {
                weakSpots?.add("${m.title}: ${formatNum(eff)}/${formatNum(target)} — срок вышел")
            }
            return SingleMetricOutcome(
                boost = if (m.isHardBarrier) 38 else 18,
                critical = m.isHardBarrier,
                forecast = MetricPaceForecast(m.id, null, observedPerWeek, 0.0, PaceStatus.CRITICAL),
            )
        }

        if (weeksLeft == null) {
            return SingleMetricOutcome(
                boost = 5,
                critical = false,
                forecast = MetricPaceForecast(m.id, null, observedPerWeek, null, PaceStatus.UNKNOWN),
            )
        }

        val requiredPerWeek = ((target - eff) / weeksLeft).coerceAtLeast(0.0)

        if (m.maxWeeklyRate != null && requiredPerWeek > m.maxWeeklyRate) {
            weakSpots?.add(
                "${m.title}: нужно ${formatNum(requiredPerWeek)}/нед (макс. ${formatNum(m.maxWeeklyRate)}/нед)",
            )
            reasons?.add("${m.title}: темп выше недельного лимита")
            return SingleMetricOutcome(
                boost = 36,
                critical = true,
                forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.CRITICAL),
            )
        }

        if (observedPerWeek != null && observedPerWeek > 0.05) {
            val ratio = requiredPerWeek / observedPerWeek
            return when {
                ratio <= 0.95 -> {
                    strongSpots?.add(
                        "${m.title}: темп ~${formatNum(observedPerWeek)}/нед опережает норму (${formatNum(requiredPerWeek)}/нед)",
                    )
                    SingleMetricOutcome(
                        boost = 0,
                        critical = false,
                        forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.ON_TRACK),
                    )
                }
                ratio <= 1.30 -> {
                    reasons?.add(
                        "${m.title}: темп ~${formatNum(observedPerWeek)}/нед, нужно ${formatNum(requiredPerWeek)}/нед",
                    )
                    SingleMetricOutcome(
                        boost = 10,
                        critical = false,
                        forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.ACCELERATE),
                    )
                }
                ratio <= 1.75 -> {
                    weakSpots?.add(
                        "${m.title}: нужно ускориться до ${formatNum(requiredPerWeek)}/нед (сейчас ~${formatNum(observedPerWeek)}/нед)",
                    )
                    reasons?.add("${m.title}: отставание от темпа")
                    SingleMetricOutcome(
                        boost = 20,
                        critical = false,
                        forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.ACCELERATE),
                    )
                }
                else -> {
                    weakSpots?.add(
                        "${m.title}: с темпом ~${formatNum(observedPerWeek)}/нед не успеть — нужно ${formatNum(requiredPerWeek)}/нед",
                    )
                    reasons?.add("${m.title}: критическое отставание темпа")
                    SingleMetricOutcome(
                        boost = 34,
                        critical = true,
                        forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.CRITICAL),
                    )
                }
            }
        }

        // No reliable positive velocity history yet (or flat over long span)
        val remainingFraction = (target - eff) / target
        return when {
            weeksLeft <= 2.0 && remainingFraction > 0.35 -> {
                weakSpots?.add("${m.title}: осталось ${formatNum(weeksLeft)} нед., нужно ${formatNum(requiredPerWeek)}/нед")
                reasons?.add("${m.title}: мало времени до порога")
                SingleMetricOutcome(
                    boost = if (m.isHardBarrier) 32 else 22,
                    critical = m.isHardBarrier,
                    forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.CRITICAL),
                )
            }
            observedPerWeek != null && observedPerWeek <= 0.05 && historySpanDays >= 14 -> {
                weakSpots?.add("${m.title}: нет прогресса 2+ нед., нужно ${formatNum(requiredPerWeek)}/нед")
                reasons?.add("${m.title}: застой прогресса")
                SingleMetricOutcome(
                    boost = 14,
                    critical = false,
                    forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.ACCELERATE),
                )
            }
            weeksLeft <= 4.0 && remainingFraction > 0.50 -> {
                weakSpots?.add("${m.title}: нужно держать темп ${formatNum(requiredPerWeek)}/нед")
                reasons?.add("${m.title}: нужно ускориться")
                SingleMetricOutcome(
                    boost = 18,
                    critical = false,
                    forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.ACCELERATE),
                )
            }
            else -> {
                reasons?.add("${m.title}: нужно ~${formatNum(requiredPerWeek)}/нед$adjSuffix")
                SingleMetricOutcome(
                    boost = 5,
                    critical = false,
                    forecast = MetricPaceForecast(m.id, requiredPerWeek, observedPerWeek, weeksLeft, PaceStatus.ON_TRACK),
                )
            }
        }
    }

    private fun evaluateDeadlines(
        state: CanonicalSubjectState,
        weakSpots: MutableList<String>,
        reasons: MutableList<String>,
    ): Pair<Int, Boolean> {
        var boost = 0
        var critical = false
        val windowFactor = submissionWindowFactor(state.daysUntilNextSubmission)
        val subHint = submissionHint(state.daysUntilNextSubmission)

        state.upcomingDeadlines.forEach { d ->
            val days = d.daysUntilDue ?: return@forEach
            val weeksLate = if (days < 0) ((-days - 1) / 7) + 1 else 0
            if (d.maxLateWeeks != null && weeksLate > d.maxLateWeeks) {
                return@forEach // Closed / expired task should not drive urgency
            }
            // Ignore zombie overdue items when no explicit late window was configured
            if (d.maxLateWeeks == null) {
                val isTestLike = d.kind == io.github.deedtm.omniterm.domain.model.TaskKind.TEST ||
                    d.kind == io.github.deedtm.omniterm.domain.model.TaskKind.EXAM_QUESTION
                if ((isTestLike && days < -2) || days < -10) return@forEach
            }

            if (state.daysUntilNextSubmission != null) {
                val baseWeight = when {
                    weeksLate == 0 && days <= 3 -> if (d.hasLatePenalty) 8 else 6
                    weeksLate == 0 -> 2
                    weeksLate == 1 -> if (d.hasLatePenalty) 15 else 12
                    else -> if (d.hasLatePenalty) 24 else 18
                }
                val modulated = (baseWeight * windowFactor).roundToInt()
                boost += modulated
                if (d.hasLatePenalty && weeksLate >= 2 && state.daysUntilNextSubmission <= 1) {
                    critical = true
                    weakSpots.add("Последнее окно со штрафом (${d.title})$subHint")
                    reasons.add("Критичный дедлайн: ${d.title}")
                } else if (weeksLate >= 1) {
                    reasons.add("${d.title}: задержка $weeksLate нед.$subHint")
                } else if (days <= 3) {
                    reasons.add("Скоро сдача: ${d.title}$subHint")
                }
            } else {
                when {
                    days in 0..1 -> {
                        val b = if (d.hasLatePenalty) 18 else 14
                        boost += b
                        reasons.add("Скоро сдача: ${d.title}")
                    }
                    days in 2..3 -> {
                        val b = if (d.hasLatePenalty) 11 else 8
                        boost += b
                        reasons.add("Скоро сдача: ${d.title}")
                    }
                    days in -2..-1 -> {
                        boost += if (d.hasLatePenalty) 9 else 6
                        reasons.add("${d.title}: задержка ${-days} дн.")
                    }
                    days in -7..-3 -> {
                        boost += if (d.hasLatePenalty) 16 else 12
                        weakSpots.add("${d.title}: просрочка ${-days} дн.")
                    }
                    days < -7 -> {
                        val b = if (d.hasLatePenalty) 24 else 18
                        boost += b
                        if (d.hasLatePenalty) critical = true
                        weakSpots.add("Сильная просрочка${if (d.hasLatePenalty) " со штрафом" else ""}: ${d.title}")
                    }
                }
            }
        }

        return boost.coerceAtMost(32) to critical
    }

    private fun evaluatePeerAndColorComparison(
        summary: CanonicalGradeSummary,
        daysUntilNextSubmission: Int?,
        policy: CourseUrgencyPolicy,
        weakSpots: MutableList<String>,
        strongSpots: MutableList<String>,
        reasons: MutableList<String>,
    ): Pair<Int, Boolean> {
        var boost = 0
        var isCritical = false

        val activeLagging = if (policy.trackLaggingTasks) {
            summary.taskComparisons.filter {
                it.isLaggingBehindGroup &&
                    !it.isExpired &&
                    it.retakePolicy != TaskRetakePolicy.CONTINUOUS_POOL
            }
        } else {
            emptyList()
        }
        val hasImminentLagging = activeLagging.isNotEmpty() &&
            daysUntilNextSubmission != null &&
            daysUntilNextSubmission <= 2

        val colorScore = if (summary.usesColorBasedGrading) summary.overallColorScore else null
        if (colorScore != null) {
            when {
                colorScore <= -0.60f -> {
                    boost += 32
                    isCritical = true
                    weakSpots.add("Цвет итога: ${summary.overallColorText}")
                    reasons.add("Критический цвет ячейки: ${summary.overallColorText}")
                }
                colorScore <= -0.22f -> {
                    boost += 18
                    weakSpots.add("Цвет итога: ${summary.overallColorText}")
                    reasons.add("Требует внимания: ${summary.overallColorText}")
                }
                colorScore >= 0.55f -> {
                    if (!hasImminentLagging) {
                        boost -= 10
                    }
                    strongSpots.add("Цвет итога: ${summary.overallColorText}")
                }
                else -> {
                    reasons.add("Цвет итога: ${summary.overallColorText}")
                }
            }
        }

        if (!summary.usesColorBasedGrading && policy.trackPeerComparison) {
            val percentile = summary.studentPercentile
            val delta = summary.deltaFromMedian

            if (percentile != null) {
                val pctInt = (percentile * 100f).roundToInt()
                when {
                    percentile < 0.25f -> {
                        boost += 24
                        reasons.add("Нижняя четверть группы ($pctInt-й перцентиль)")
                    }
                    percentile < 0.45f -> {
                        boost += 14
                        reasons.add("Ниже середины группы ($pctInt-й перцентиль)")
                    }
                    percentile >= 0.75f -> {
                        if (!hasImminentLagging) {
                            boost -= 10
                        }
                        strongSpots.add("Топ-${(100 - pctInt).coerceAtLeast(1)}% группы (${summary.matchedGroup})")
                    }
                    else -> {
                        strongSpots.add("Середина группы ($pctInt-й перцентиль)")
                    }
                }
            }

            if (delta != null) {
                if (delta < -1.0) {
                    weakSpots.add("Отставание от медианы (${summary.matchedGroup}) на ${formatNum(-delta)} б.")
                } else if (delta > 1.0) {
                    strongSpots.add("Опережение медианы группы на +${formatNum(delta)} б.")
                }
            }
        }

        if (activeLagging.isNotEmpty()) {
            val taskWeights = activeLagging.map { task ->
                val d = task.inferredDelayWeeks
                val maxD = task.maxObservedDelayWeeks
                when {
                    d != null && maxD != null && d >= maxD -> 22
                    d != null && d >= 2 -> 22
                    d == 1 -> 12
                    d == 0 -> 5
                    else -> 7
                }
            }
            val rawTaskBoost = ((taskWeights.maxOrNull() ?: 5) + ((activeLagging.size - 1) * 3)).coerceAtMost(32)
            val windowFactor = submissionWindowFactor(daysUntilNextSubmission)
            val modulatedBoost = (rawTaskBoost * windowFactor).roundToInt().coerceAtMost(36)
            boost += modulatedBoost

            val hasLastChanceTask = activeLagging.any { t ->
                val d = t.inferredDelayWeeks
                val maxD = t.maxObservedDelayWeeks
                d != null && (d >= 2 || (maxD != null && d >= maxD))
            }
            if (hasLastChanceTask && daysUntilNextSubmission != null && daysUntilNextSubmission <= 2) {
                isCritical = true
            }

            val subHint = submissionHint(daysUntilNextSubmission)
            activeLagging
                .sortedByDescending { it.inferredDelayWeeks ?: 0 }
                .take(4)
                .forEach { task ->
                    val d = task.inferredDelayWeeks
                    val maxD = task.maxObservedDelayWeeks
                    val delayTag = when {
                        d != null && maxD != null && d >= maxD -> " (нед. ${d + 1}, последний шанс)"
                        d != null && d >= 1 -> " (нед. ${d + 1})"
                        d == 0 -> " (нед. 1)"
                        else -> ""
                    }
                    if (summary.usesColorBasedGrading && task.cellColorText.isNotBlank()) {
                        weakSpots.add("«${task.taskTitle}»$delayTag: ${task.cellColorText}$subHint")
                    } else {
                        val donePct = (task.groupCompletionRate * 100f).roundToInt()
                        val mine = task.studentRawValue.ifBlank { "пусто" }
                        weakSpots.add("«${task.taskTitle}»$delayTag: сдали $donePct% гр., у тебя «$mine»$subHint")
                    }
                }
            reasons.add("Активных заданий к сдаче: ${activeLagging.size}$subHint")
        }

        return boost to isCritical
    }

    private fun submissionWindowFactor(daysUntilNextSubmission: Int?): Float = when (daysUntilNextSubmission) {
        null -> 1.0f
        0, 1 -> 1.4f
        2 -> 1.15f
        3 -> 1.0f
        else -> 0.45f
    }

    private fun submissionHint(daysUntilNextSubmission: Int?): String = when (daysUntilNextSubmission) {
        null -> ""
        0 -> " · сдача сегодня"
        1 -> " · сдача завтра"
        else -> " · сдача через $daysUntilNextSubmission дн."
    }

    private fun Boolean?.orFalse(): Boolean = this == true

    private fun formatNum(value: Double): String {
        return if (abs(value - value.toLong()) < 0.05) {
            value.roundToInt().toString()
        } else {
            NumberFormatter.formatDecimal(value, 1)
        }
    }
}
