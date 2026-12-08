package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DeterministicSubjectScore
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.TotalScoreMode
import io.github.deedtm.omniterm.domain.usecase.DashboardState
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Formats all computed OmniTerm analytics (urgency ranking, pace forecasts, parsed sheets,
 * task lag/expiry, materials, deadlines, and latest AI plan) into a clean Markdown report
 * ready for external review without exposing raw URLs or personal identifiers when masked.
 */
object CalculationsReportFormatter {

    private val lenientJson = Json { ignoreUnknownKeys = true }
    private val ruDateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val tsFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    private val dowShort = mapOf(1 to "Пн", 2 to "Вт", 3 to "Ср", 4 to "Чт", 5 to "Пт", 6 to "Сб", 7 to "Вс")

    fun format(
        dashboard: DashboardState,
        sources: List<DataSource>,
        todayEpochDay: Long,
        anonymizePersonalInfo: Boolean = true,
        aiPromptText: String? = null,
    ): String {
        val profile = dashboard.profile
        val todayDate = LocalDate.ofEpochDay(todayEpochDay)
        val subjectsById = dashboard.subjects.associateBy { it.id }
        val statesById = dashboard.canonicalStates.associateBy { it.subjectId }
        val scoresSorted = dashboard.deterministicScores.sortedByDescending { it.urgencyScore }
        val scoresById = scoresSorted.associateBy { it.subjectId }
        val sourcesBySubject = sources.groupBy { it.subjectId }
        val orderedIds = (scoresSorted.map { it.subjectId } + dashboard.subjects.map { it.id }).distinct()

        return buildString {
            appendLine("# OmniTerm — Выгрузка всех расчётов")
            appendLine("- Дата расчёта: $todayDate")
            val groupDisplay = when {
                profile.groupCode.isBlank() -> "не указана"
                anonymizePersonalInfo -> PromptAnonymizer.TARGET_GROUP_TOKEN
                else -> profile.groupCode
            }
            appendLine("- Группа: $groupDisplay")
            profile.termEndEpochDay?.let { endDay ->
                val daysLeft = endDay - todayEpochDay
                appendLine("- Конец семестра: ${LocalDate.ofEpochDay(endDay).format(ruDateFmt)} (осталось $daysLeft дн.)")
            }
            dashboard.lastSyncedEpochMs?.let { ts ->
                val dt = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDateTime()
                appendLine("- Последняя синхронизация: ${dt.format(tsFmt)}")
            }
            appendLine("- Приватность: ${if (anonymizePersonalInfo) "ФИО и группа скрыты" else "без маскировки"} · ссылки (URL) исключены")
            if (profile.globalStudyNotes.isNotBlank()) {
                appendLine("- Общие заметки: ${maskText(profile.globalStudyNotes, profile, anonymizePersonalInfo)}")
            }
            appendLine()

            appendLine("## 1. Сводная таблица приоритетов")
            if (orderedIds.isEmpty()) {
                appendLine("_Предметы ещё не добавлены._")
            } else {
                appendLine("| Предмет | Статус | Срочность | Фокус % | Экзамен | След. сдача | Причины |")
                appendLine("|---|---|---:|---:|---|---|---|")
                orderedIds.forEach { sid ->
                    val subj = subjectsById[sid]
                    val state = statesById[sid]
                    val score = scoresById[sid]
                    val name = escapeTableCell(score?.subjectName ?: subj?.name ?: sid)
                    val health = score?.healthBadge?.labelRu ?: "—"
                    val urg = score?.urgencyScore?.toString() ?: "—"
                    val focus = score?.focusSharePercent?.let { "$it%" } ?: "—"
                    val examStr = formatExamCompact(subj?.examEpochDay, state?.examDaysRemaining)
                    val nextSubStr = formatNextSubCompact(subj?.submissionDaysOfWeek.orEmpty(), state?.daysUntilNextSubmission)
                    val reasonsStr = escapeTableCell(
                        score?.reasons.orEmpty().joinToString("; ").ifBlank { "—" },
                    )
                    appendLine("| $name | $health | $urg | $focus | $examStr | $nextSubStr | $reasonsStr |")
                }
            }
            appendLine()

            appendLine("## 2. Подробности по предметам")
            if (orderedIds.isEmpty()) {
                appendLine("_Нет данных._")
            } else {
                orderedIds.forEach { sid ->
                    appendSubjectSection(
                        sb = this,
                        subject = subjectsById[sid],
                        state = statesById[sid],
                        score = scoresById[sid],
                        subjectSources = sourcesBySubject[sid].orEmpty(),
                        profile = profile,
                        anonymize = anonymizePersonalInfo,
                    )
                }
            }

            appendLine("## 3. Топ действий на сейчас")
            if (dashboard.topActionItems.isEmpty()) {
                appendLine("_Открытых приоритетных действий нет._")
            } else {
                dashboard.topActionItems.forEach { (subj, item) ->
                    val dueStr = item.dueEpochDay?.let { due ->
                        val diff = due - todayEpochDay
                        val dateText = LocalDate.ofEpochDay(due).format(ruDateFmt)
                        when {
                            diff < 0L -> "просрочено ${-diff} дн. ($dateText)"
                            diff == 0L -> "сегодня ($dateText)"
                            else -> "через $diff дн. ($dateText)"
                        }
                    } ?: "без срока"
                    val pen = if (item.hasLatePenalty) " [штраф]" else ""
                    val lateWin = item.maxLateWeeks?.let { " [окно ${it} нед.]" } ?: ""
                    appendLine("- **${subj.name}**: ${maskText(item.title, profile, anonymizePersonalInfo)} — ${item.kind.labelRu}, $dueStr$pen$lateWin")
                }
            }
            appendLine()

            appendLine("## 4. Последний AI-план")
            val plan = dashboard.latestAiPlan
            if (plan == null) {
                appendLine("_AI-план ещё не генерировался._")
            } else {
                val planDt = Instant.ofEpochMilli(plan.generatedAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDateTime()
                val staleStr = if (dashboard.isAiPlanStale) " · **УСТАРЕЛ (данные обновились)**" else ""
                appendLine("- Провайдер: `${plan.providerId}` / `${plan.modelId}` · ${planDt.format(tsFmt)}$staleStr")
                appendLine("- Токены: вх=${plan.promptTokens} (кэш=${plan.cachedPromptTokens}), вых=${plan.completionTokens}, оценка ~$${formatNum(plan.estimatedCostUsd, 4)}")
                appendLine("- Вывод: ${maskText(plan.executiveSummary, profile, anonymizePersonalInfo)}")
                if (plan.allocations.isNotEmpty()) {
                    appendLine("- Распределение фокуса ИИ:")
                    plan.allocations.forEach { a ->
                        val note = if (a.statusNote.isNotBlank()) " — ${maskText(a.statusNote, profile, anonymizePersonalInfo)}" else ""
                        appendLine("  - ${a.priorityRank}. ${a.subjectName}: ${a.sharePercent}%$note")
                    }
                }
                if (plan.prioritizedTasks.isNotEmpty()) {
                    appendLine("- Приоритетные задачи ИИ:")
                    plan.prioritizedTasks.forEach { t ->
                        val rat = if (t.rationale.isNotBlank()) " — ${maskText(t.rationale, profile, anonymizePersonalInfo)}" else ""
                        appendLine("  - [${t.priority}/${t.effort}] **${t.subjectName}**: ${maskText(t.taskTitle, profile, anonymizePersonalInfo)}$rat")
                    }
                }
                if (plan.weakSpots.isNotEmpty()) {
                    appendLine("- Слабые стороны (ИИ): ${plan.weakSpots.joinToString("; ") { maskText(it, profile, anonymizePersonalInfo) }}")
                }
                if (plan.strongSpots.isNotEmpty()) {
                    appendLine("- Сильные стороны (ИИ): ${plan.strongSpots.joinToString("; ") { maskText(it, profile, anonymizePersonalInfo) }}")
                }
                if (plan.tacticalAdvice.isNotEmpty()) {
                    appendLine("- Тактика (ИИ): ${plan.tacticalAdvice.joinToString("; ") { maskText(it, profile, anonymizePersonalInfo) }}")
                }
            }
            appendLine()

            val brokenSources = sources.filter { !it.lastError.isNullOrBlank() }
            if (brokenSources.isNotEmpty()) {
                appendLine("## 5. Ошибки синхронизации источников")
                brokenSources.forEach { s ->
                    val subjName = subjectsById[s.subjectId]?.name ?: s.subjectId
                    appendLine("- **${s.title}** ($subjName, ${s.type.labelRu}): ${maskText(s.lastError.orEmpty(), profile, anonymizePersonalInfo)}")
                }
                appendLine()
            }

            if (!aiPromptText.isNullOrBlank()) {
                appendLine("## ${if (brokenSources.isNotEmpty()) "6" else "5"}. Промпт для ИИ (userPrompt)")
                appendLine("````text")
                appendLine(maskText(aiPromptText, profile, anonymizePersonalInfo))
                appendLine("````")
            }
        }.trimEnd()
    }

    private fun appendSubjectSection(
        sb: StringBuilder,
        subject: io.github.deedtm.omniterm.domain.model.Subject?,
        state: CanonicalSubjectState?,
        score: DeterministicSubjectScore?,
        subjectSources: List<DataSource>,
        profile: StudentProfile,
        anonymize: Boolean,
    ) = with(sb) {
        val title = score?.subjectName ?: state?.subjectName ?: subject?.name ?: "Предмет"
        val formatStr = subject?.displayTargetLabel ?: state?.targetGrade ?: "—"
        val imp = (state?.rules ?: subject?.rules)?.importance?.labelRu ?: "—"
        val manualTemp = (state?.rules ?: subject?.rules)?.manualTemperature?.let { ", статус: ${it.labelRu} (вручную)" }.orEmpty()
        appendLine("### $title (цель: $formatStr, важность: $imp$manualTemp)")
        val activeFacts = (state?.rules ?: subject?.rules)?.activeFacts.orEmpty().filter { !it.resolved }
        if (activeFacts.isNotEmpty()) {
            appendLine("- **Актуальные факты и разовые результаты (${activeFacts.size})**:")
            activeFacts.forEach { f ->
                val detail = f.summary.takeIf { it.isNotBlank() }?.let { " — ${maskText(it, profile, anonymize)}" }.orEmpty()
                appendLine("  - [${f.kind.labelRu}] ${maskText(f.title, profile, anonymize)}$detail")
            }
        }
        subject?.rules?.blueprint?.let { bp ->
            val widgetsStr = bp.widgets.filter { it.visible }.joinToString(", ") { it.type.name }
            if (bp.gradingSummary.isNotBlank()) {
                appendLine("- **Паспорт курса (${bp.generatedBy}, ${bp.scoringMode.labelRu})**: ${maskText(bp.gradingSummary, profile, anonymize)}")
            }
            appendLine("- Политика: ${bp.assessmentFormat.labelRu} · задания=${bp.urgencyPolicy.defaultTaskPolicy.labelRu}${if (widgetsStr.isNotEmpty()) " · виджеты=[$widgetsStr]" else ""}")
        }

        if (score != null) {
            appendLine("- **Оценка движка**: ${score.healthBadge.labelRu} · срочность **${score.urgencyScore}** · доля фокуса **${score.focusSharePercent}%**")
            if (score.reasons.isNotEmpty()) appendLine("- Причины срочности: ${score.reasons.joinToString("; ")}")
            if (score.weakSpots.isNotEmpty()) appendLine("- Слабые места: ${score.weakSpots.joinToString("; ") { maskText(it, profile, anonymize) }}")
            if (score.strongSpots.isNotEmpty()) appendLine("- Сильные места: ${score.strongSpots.joinToString("; ") { maskText(it, profile, anonymize) }}")
        }

        val metaParts = mutableListOf<String>()
        val examStr = formatExamCompact(subject?.examEpochDay, state?.examDaysRemaining)
        if (examStr != "—") metaParts += "экзамен: $examStr"
        val subDays = subject?.submissionDaysOfWeek.orEmpty()
        val subDaysStr = formatNextSubCompact(subDays, state?.daysUntilNextSubmission)
        if (subDaysStr != "—") metaParts += "окна сдачи: $subDaysStr"
        val hours = state?.weeklyClassHours ?: subject?.weeklyClassHours ?: 0f
        if (hours > 0f) metaParts += "пар в нед.: ${formatNum(hours.toDouble(), 1)}"
        if (metaParts.isNotEmpty()) {
            appendLine("- Расписание и экзамен: ${metaParts.joinToString(" · ")}")
        }

        val notes = (state?.rules ?: subject?.rules)?.freeformNotes.orEmpty()
        if (notes.isNotBlank()) {
            appendLine("- Заметки по предмету: ${maskText(notes, profile, anonymize)}")
        }

        val metrics = state?.metrics.orEmpty()
        if (metrics.isNotEmpty()) {
            appendLine("- Метрики и прогноз темпа:")
            val historyByMetric = state?.metricHistory.orEmpty().groupBy { it.metricId }
            val forecasts = score?.metricForecasts.orEmpty()
            metrics.forEach { m ->
                val rawStr = m.currentNumeric?.let { formatNum(it, 2) } ?: m.currentText.ifBlank { "—" }
                val adjStr = when {
                    m.manualAdjustment > 0.0 -> " + ${formatNum(m.manualAdjustment, 2)} ручн."
                    m.manualAdjustment < 0.0 -> " - ${formatNum(-m.manualAdjustment, 2)} ручн."
                    else -> ""
                }
                val effStr = m.effectiveNumeric?.let { formatNum(it, 2) } ?: m.currentText.ifBlank { "—" }
                val targetPart = buildString {
                    m.targetNumeric?.let { append("порог ${formatNum(it, 2)}") }
                    m.maxNumeric?.let {
                        if (isNotEmpty()) append(", ")
                        append("макс ${formatNum(it, 2)}")
                    }
                }.let { if (it.isNotEmpty()) " / $it" else "" }
                val barrierTag = if (m.isHardBarrier) " [барьер]" else ""
                val linkTag = m.linkedColumnHeader?.takeIf { it.isNotBlank() }?.let { " ← кол. «${maskText(it, profile, anonymize)}»" } ?: ""
                val deadlineTag = m.deadlineEpochDay?.let { " · срок ${LocalDate.ofEpochDay(it).format(ruDateFmt)}" } ?: ""
                val rateTag = m.maxWeeklyRate?.let { " · макс ${formatNum(it, 1)}/нед." } ?: ""

                val f = forecasts[m.id]
                val forecastTag = if (f != null) {
                    val obs = f.observedPerWeek?.let { formatNum(it, 1) } ?: "—"
                    val req = f.requiredPerWeek?.let { formatNum(it, 1) } ?: "—"
                    val wl = f.weeksLeft?.let { formatNum(it, 1) } ?: "—"
                    " | темп: **${f.status.labelRu}** (факт $obs/нед., надо $req/нед., нед. до срока $wl)"
                } else {
                    ""
                }

                val pts = historyByMetric[m.id].orEmpty().sortedBy { it.epochDay }
                val histTag = if (pts.isNotEmpty()) {
                    val first = pts.first()
                    val last = pts.last()
                    " | история ${pts.size} тчк (${formatNum(first.effectiveNumeric, 1)}→${formatNum(last.effectiveNumeric, 1)})"
                } else {
                    ""
                }

                appendLine("  - ${m.title}: $effStr (${m.unit}; из табл. $rawStr$adjStr)$targetPart$barrierTag$linkTag$deadlineTag$rateTag$forecastTag$histTag")
            }
        }

        val grades = state?.gradeSummaries.orEmpty()
        val srcById = subjectSources.associateBy { it.id }
        if (grades.isNotEmpty()) {
            appendLine("- Распарсенные таблицы:")
            grades.forEach { g ->
                appendGradeSummary(sb, g, srcById[g.sourceId], profile, anonymize)
            }
        }

        val sheetSourcesWithoutGrade = subjectSources.filter { s ->
            grades.none { it.sourceId == s.id }
        }
        if (sheetSourcesWithoutGrade.isNotEmpty()) {
            appendLine("- Источники без распарсенной сводки:")
            sheetSourcesWithoutGrade.forEach { s ->
                val tabInfo = s.selectedTab?.let { " (вкладка «${maskText(it, profile, anonymize)}»)" } ?: ""
                val errInfo = s.lastError?.takeIf { it.isNotBlank() }?.let { " · ошибка: ${maskText(it, profile, anonymize)}" } ?: ""
                appendLine("  - [${s.type.labelRu}] ${maskText(s.title, profile, anonymize)}$tabInfo · статус ${s.syncStatus.name}$errInfo")
            }
        }

        val mats = state?.materialSummaries.orEmpty()
        if (mats.isNotEmpty()) {
            appendLine("- Индексированные материалы:")
            mats.forEach { m ->
                val normBy = m.normalizedBy.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
                val summary = m.compactSummary.takeIf { it.isNotBlank() }
                    ?.let { maskText(it.take(260), profile, anonymize) }
                    ?: m.topics.take(5).joinToString(", ")
                appendLine("  - ${m.sourceTitle}$normBy (тем: ${m.topics.size}): $summary")
                if (m.rulesExtracted.isNotEmpty()) {
                    appendLine("    - Правила: ${m.rulesExtracted.take(5).joinToString("; ") { maskText(it, profile, anonymize) }}")
                }
            }
        }

        val cl = state?.checklistSummary
        val deadlines = state?.upcomingDeadlines.orEmpty()
        if ((cl != null && cl.total > 0) || deadlines.isNotEmpty()) {
            val countsStr = if (cl != null) {
                "выполнено ${cl.done}/${cl.total}, в работе ${cl.inProgress}, просрочено ${cl.overdue}"
            } else {
                ""
            }
            appendLine("- Дедлайны и задачи${if (countsStr.isNotEmpty()) " ($countsStr)" else ""}:")
            if (deadlines.isEmpty()) {
                appendLine("  - Активных дедлайнов нет")
            } else {
                deadlines.forEach { d ->
                    val due = d.daysUntilDue?.let {
                        when {
                            it < 0 -> "просрочено ${-it} дн."
                            it == 0 -> "сегодня"
                            else -> "через $it дн."
                        }
                    } ?: "без срока"
                    val pen = if (d.hasLatePenalty) " [штраф]" else ""
                    val win = d.maxLateWeeks?.let { " [окно $it нед.]" } ?: ""
                    appendLine("  - [${d.kind.labelRu}] ${maskText(d.title, profile, anonymize)} — $due$pen$win")
                }
            }
        }

        appendLine()
    }

    private fun appendGradeSummary(
        sb: StringBuilder,
        g: CanonicalGradeSummary,
        source: DataSource?,
        profile: StudentProfile,
        anonymize: Boolean,
    ) = with(sb) {
        val tabPart = source?.selectedTab?.let { " · вкладка «${maskText(it, profile, anonymize)}»" } ?: ""
        val availTabs = source?.availableTabs.orEmpty().map { maskText(it, profile, anonymize) }
        val tabsList = if (availTabs.size > 1) " (всего вкладок: ${availTabs.size}: ${availTabs.joinToString(", ")})" else ""
        val statusPart = source?.syncStatus?.name ?: "SYNCED"
        appendLine("  - **${maskText(g.sourceTitle, profile, anonymize)}**$tabPart$tabsList · $statusPart")

        val studentDisp = when {
            g.matchedStudentDisplay.isBlank() -> "НЕ НАЙДЕН"
            anonymize -> PromptAnonymizer.TARGET_STUDENT_TOKEN
            else -> g.matchedStudentDisplay
        }
        val groupDisp = when {
            g.matchedGroup.isBlank() -> "—"
            anonymize -> PromptAnonymizer.TARGET_GROUP_TOKEN
            else -> g.matchedGroup
        }
        val scoreStr = g.studentScore?.let { formatNum(it, 2) } ?: "—"
        val maxStr = g.maxScore?.let { "/${formatNum(it, 2)}" } ?: ""
        val deltaSync = g.scoreDeltaSinceLastSync?.let { d ->
            val sign = if (d >= 0) "+" else ""
            " (Δ с посл. синка: $sign${formatNum(d, 2)})"
        } ?: ""
        val parsedMapping = source?.schemaMappingJson?.let { raw ->
            runCatching { lenientJson.decodeFromString<SheetSchemaMapping>(raw) }.getOrNull()
        }
        val modeNote = when (parsedMapping?.totalScoreMode) {
            TotalScoreMode.SUM_OF_COLUMNS -> " [сумма ${parsedMapping.sumScoreColumnIndices.size} кол.]"
            else -> ""
        }
        val labelPart = listOf(g.gradeLabel, g.admissionStatus).filter { it.isNotBlank() }.joinToString(" · ")
        appendLine("    - Студент: $studentDisp · гр. $groupDisp · балл: $scoreStr$maxStr$modeNote$deltaSync${if (labelPart.isNotEmpty()) " · $labelPart" else ""}")
        parsedMapping?.sheetNotes?.takeIf { it.isNotBlank() }?.let { note ->
            appendLine("    - Правила/заметки таблицы: ${maskText(note, profile, anonymize)}")
        }

        if (g.groupPeerCount > 0 || g.groupMedian != null) {
            val stats = listOfNotNull(
                g.groupPeerCount.takeIf { it > 0 }?.let { "n=$it" },
                g.groupMedian?.let { "мед=${formatNum(it, 2)}" },
                g.groupP25?.let { "P25=${formatNum(it, 2)}" },
                g.groupP75?.let { "P75=${formatNum(it, 2)}" },
                g.groupMax?.let { "макс=${formatNum(it, 2)}" },
                g.studentPercentile?.let { "перцентиль=${(it * 100f).roundToInt()}%" },
                g.deltaFromMedian?.let { d ->
                    val s = if (d >= 0) "+" else ""
                    "Δот мед=$s${formatNum(d, 2)}"
                },
            )
            appendLine("    - Группа: ${stats.joinToString(", ")}")
        }

        if (g.usesColorBasedGrading || g.overallColorText.isNotBlank()) {
            val scoreColor = g.overallColorScore?.let { " (${(it * 100f).roundToInt()}%)" } ?: ""
            appendLine("    - Цветовая оценка (${if (g.usesColorBasedGrading) "активна" else "инфо"}): ${g.overallColorText.ifBlank { "—" }}$scoreColor")
        }

        if (g.graderComments.isNotEmpty()) {
            appendLine("    - Комментарии: ${g.graderComments.joinToString(" | ") { maskText(it, profile, anonymize) }}")
        }

        if (g.extraTabsSummary.isNotEmpty()) {
            appendLine("    - Доп. листы (${g.extraTabsSummary.size}):")
            g.extraTabsSummary.forEach { line ->
                appendLine("      - ${maskText(line, profile, anonymize)}")
            }
        }

        if (g.syllabusRowsSummary.isNotEmpty()) {
            appendLine("    - Строки силлабуса:")
            g.syllabusRowsSummary.forEach { line ->
                appendLine("      - ${maskText(line, profile, anonymize)}")
            }
        }

        val lagging = g.taskComparisons.filter { it.isLaggingBehindGroup && !it.isExpired }
        val expiredCount = g.taskComparisons.count { it.isExpired }
        appendLine("    - Задания таблицы: всего=${g.taskComparisons.size}, к сдаче (отставание)=${lagging.size}, истекших=$expiredCount")
        if (lagging.isNotEmpty()) {
            lagging.forEach { t ->
                val colorTag = if (g.usesColorBasedGrading && t.cellColorText.isNotBlank()) ", цвет=${t.cellColorText}" else ""
                val delayTag = when {
                    t.inferredDelayWeeks != null && t.maxObservedDelayWeeks != null && t.inferredDelayWeeks >= t.maxObservedDelayWeeks ->
                        ", ПОСЛЕДНЯЯ НЕДЕЛЯ (задержка ${t.inferredDelayWeeks} нед., окно группы ${t.maxObservedDelayWeeks})"
                    t.inferredDelayWeeks != null -> ", задержка ${t.inferredDelayWeeks} нед."
                    else -> ""
                }
                val peerRate = "${(t.groupCompletionRate * 100).roundToInt()}% гр."
                val medStr = t.groupMedianScore?.let { ", мед=${formatNum(it, 1)}" } ?: ""
                val studentRaw = t.studentRawValue.ifBlank { "пусто" }
                appendLine("      - ${t.taskTitle}: у нас=«$studentRaw» ($peerRate$medStr$colorTag$delayTag)")
            }
        }

        if (g.availableColumnHeaders.isNotEmpty()) {
            val colsStr = g.availableColumnHeaders.take(25).joinToString(", ") { maskText(it, profile, anonymize) }
            appendLine("    - Доступные колонки (${g.availableColumnHeaders.size}): $colsStr")
        }
    }

    private fun maskText(raw: String, profile: StudentProfile, anonymize: Boolean): String {
        if (!anonymize || raw.isBlank()) return raw
        var res = PromptAnonymizer.anonymizeText(
            text = raw,
            userFullName = profile.fullName,
            userGroupCode = profile.groupCode,
        )
        // Also mask standalone surname / given-name tokens (>= 3 chars) so partial references in comments disappear
        val nameTokens = profile.fullName
            .trim()
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 3 }
        for (token in nameTokens) {
            val escaped = Regex.escape(token).replace("е", "[её]").replace("Е", "[ЕЁ]")
            val wordRegex = Regex("(?<![\\p{L}\\p{Nd}])$escaped(?![\\p{L}\\p{Nd}])", RegexOption.IGNORE_CASE)
            res = wordRegex.replace(res, PromptAnonymizer.TARGET_STUDENT_TOKEN)
        }
        return res
    }

    private fun formatExamCompact(examEpochDay: Long?, daysRemaining: Int?): String {
        return when {
            examEpochDay != null && daysRemaining != null ->
                "${LocalDate.ofEpochDay(examEpochDay).format(ruDateFmt)} (${daysRemaining}д)"
            examEpochDay != null -> LocalDate.ofEpochDay(examEpochDay).format(ruDateFmt)
            daysRemaining != null -> "${daysRemaining}д"
            else -> "—"
        }
    }

    private fun formatNextSubCompact(daysOfWeek: List<Int>, nextSubDays: Int?): String {
        val daysStr = daysOfWeek.mapNotNull { dowShort[it] }.joinToString(",")
        return when {
            daysStr.isNotEmpty() && nextSubDays != null -> "$daysStr (через ${nextSubDays}д)"
            daysStr.isNotEmpty() -> daysStr
            nextSubDays != null -> "через ${nextSubDays}д"
            else -> "—"
        }
    }

    private fun escapeTableCell(raw: String): String =
        raw.replace("|", "\\|").replace("\r", " ").replace("\n", " ").trim()

    private fun formatNum(value: Double, decimals: Int = 2): String {
        val longVal = value.toLong()
        if (value == longVal.toDouble() && decimals <= 2) return longVal.toString()
        val formatted = String.format(Locale.US, "%.${decimals}f", value)
        return formatted.trimEnd('0').trimEnd('.')
    }
}
