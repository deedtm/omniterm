package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.DeterministicSubjectScore
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Builds anonymized, prefix-cache-friendly strategic planning prompts strictly from
 * canonical summaries. Keeps dossierHash purely semantic (invariant to wall-clock date
 * or volatile sheet update timestamps).
 */
class PromptBudgetBuilder {

    data class BuiltPrompt(
        val systemPrompt: String,
        val userPrompt: String,
        val dossierHash: String,
        val estimatedPromptTokens: Int,
        val isAnonymized: Boolean,
    )

    fun buildStrategicPrompt(
        profile: StudentProfile,
        subjects: List<CanonicalSubjectState>,
        baselineScores: List<DeterministicSubjectScore>,
        provider: ProviderType,
        todayIsoDate: String,
    ): BuiltPrompt {
        val compactMode = provider == ProviderType.AICORE_LOCAL
        val anonymize = profile.anonymizeCloudPrompts && !provider.isLocal
        val sortedSubjects = subjects.sortedBy { it.subjectName.lowercase() }
        val scoreById = baselineScores.associateBy { it.subjectId }

        val systemPrompt = if (compactMode) {
            """
Ты — главный планировщик учёбы OmniTerm. Оцени каждый предмет здраво и выбери 3-5 конкретных дел на ближайшие 3-7 дней.
ПРИОРИТЕТ ИСТИНЫ: «Вбросы студента» (активные факты) ВСЕГДА главнее таблиц и других источников! Если вброс противоречит таблице (например, работа уже сдана/перезачтена, а в таблице ещё 0) — ВЕРЬ ВБРОСУ и игнорируй противоречащие данные источников, пока вброс активен.
КАЛИБРОВКА: 0 горящих курсов — АБСОЛЮТНО НОРМАЛЬНО! НЕ ищи искусственно проблемные места и НЕ ставь BURNING «для галочки». Ставь BURNING ТОЛЬКО при реальной ЧС (просроченный жёсткий дедлайн со штрафом, угроза недопуска, сильный провал от медианы перед контрольной/сессией или ручной статус «Горит»).
НЕ паникуй из-за промежуточного FX в середине семестра при нормальном темпе и НЕ завышай пустые предметы.
Отвечай СТРОГО одним JSON без markdown. Внутри строк ЗАПРЕЩЕНЫ двойные кавычки " (используй «ёлочки»):
{"executiveSummary":"1-2 предложения","allocations":[{"subjectName":"строка","temperature":"BURNING|ATTENTION|CALM","priorityRank":1,"statusNote":"1 короткая причина"}],"prioritizedTasks":[{"subjectName":"строка","taskTitle":"конкретное действие","dueHint":"до Ср (2 д.)","effort":"S|M|L","priority":"CRITICAL|HIGH|MEDIUM|LOW","rationale":"зачем"}],"weakSpots":["..."],"strongSpots":["..."],"tacticalAdvice":["..."]}
            """.trimIndent()
        } else {
            """
Ты — главный стратегический планировщик OmniTerm.
Твоя задача — трезво и честно оценить ВСЕ предметы и составить конкретный список дел на ближайшие 3-7 дней.

ПРАВИЛО ПРИОРИТЕТА ИСТИНЫ (ОБЯЗАТЕЛЬНО):
- «Вбросы студента» (помечены как «Вброс студента [ВЫСШИЙ ПРИОРИТЕТ]») ВСЕГДА главнее таблиц, ведомостей, сайтов и остальных источников!
- Если вброс противоречит таблице или другому источнику (например, студент вкинул, что уже сдал ДЗ/лабу, получил баллы, договорился о переносе или получил автомат/зачёт, а в таблице всё ещё старый 0 или долг) — БЕЗОГОВОРОЧНО ВЕРЬ ВБРОСУ и ИГНОРИРУЙ противоречащую старую инфу из источников, пока этот вброс активен.

Главные сигналы приоритета (по убыванию важности):
1. Вбросы студента (высший приоритет) и его ручная оценка статуса (если задана).
2. Реальные ближайшие дедлайны и окна сдачи (особенно с жёстким штрафом за просрочку).
3. Темп движения к жёстким барьерам/квотам.
4. Цветовой статус ведомости (если указано «оценка_по_цвету=да», опирайся на цвет) и объективное отставание от медианы группы.
НЕ считай критичным промежуточный FX в середине семестра, если студент идёт на уровне группы. НЕ поднимай наверх предметы без срочных дел только из-за отсутствия таблицы.

КАЛИБРОВКА ТЕМПЕРАТУРЫ (КРИТИЧЕСКИ ВАЖНО):
- 0 горящих курсов (когда все предметы CALM или ATTENTION) — АБСОЛЮТНО НОРМАЛЬНЫЙ и желаемый результат!
- КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО притягивать проблемы за уши или ставить BURNING «для галочки», чтобы хоть один курс горел.
- BURNING — ТОЛЬКО реальная ЧС: просроченный жёсткий дедлайн со штрафом, реальная угроза недопуска/провала барьера, сильный отрыв вниз от медианы группы при близкой контрольной/экзамене, или студент сам пометил «Горит».
- ATTENTION — обычная рабочая ситуация на эту неделю (есть сдача/тест в ближайшие 1-5 дней, умеренное отставание от медианы, нужно планово поработать).
- CALM — всё идёт ровно (баллы около медианы или выше, просрочек нет, срочных хвостов нет, либо студент пометил «Спокойно»).
Отвечай СТРОГО валидным JSON без markdown-обёртки и пояснений:
{
  "executiveSummary": "1-2 честных предложения: реальная картина без лишней паники и на чём фокус",
  "allocations": [
    {"subjectName": "строка", "temperature": "BURNING|ATTENTION|CALM", "priorityRank": 1, "statusNote": "1 короткая конкретная причина такого статуса"}
  ],
  "prioritizedTasks": [
    {"subjectName": "строка", "taskTitle": "конкретное действие", "dueHint": "до Ср (2 д.) или на этой неделе", "effort": "S|M|L", "priority": "CRITICAL|HIGH|MEDIUM|LOW", "rationale": "почему важно сейчас"}
  ],
  "weakSpots": ["только реальные риски, если их нет — оставь []"],
  "strongSpots": ["где всё хорошо"],
  "tacticalAdvice": ["практический совет на неделю"]
}
Внутри строк используй «ёлочки» вместо двойных кавычек.
            """.trimIndent()
        }

        val stablePrefix = buildString {
            appendLine("=== ПРОФИЛЬ ===")
            val studentLabel = if (anonymize) PromptAnonymizer.TARGET_STUDENT_TOKEN else profile.fullName.ifBlank { PromptAnonymizer.TARGET_STUDENT_TOKEN }
            val groupLabel = if (anonymize) PromptAnonymizer.TARGET_GROUP_TOKEN else profile.groupCode.ifBlank { PromptAnonymizer.TARGET_GROUP_TOKEN }
            appendLine("Студент: $studentLabel | Группа: $groupLabel")
            if (profile.globalStudyNotes.isNotBlank()) {
                val cleanNotes = maybeMask(profile.globalStudyNotes, profile, anonymize)
                appendLine("Заметки: ${cleanNotes.take(if (compactMode) 140 else 500)}")
            }
            appendLine()
            appendLine("=== ПРЕДМЕТЫ И ПРАВИЛА ===")
            sortedSubjects.forEach { subj ->
                val formatLabel = if (subj.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) {
                    "Зачёт"
                } else {
                    "Оценка(${subj.targetGrade})"
                }
                appendLine("[${subj.subjectName}] формат=$formatLabel, важность=${subj.rules.importance.labelRu}")
                val r = subj.rules
                val bp = r.blueprint
                if (bp != null) {
                    if (bp.gradingSummary.isNotBlank()) {
                        appendLine("  Паспорт курса: ${maybeMask(bp.gradingSummary, profile, anonymize).take(if (compactMode) 120 else 320)}")
                    }
                    bp.passThresholdScore?.let { thr ->
                        appendLine("  Порог зачёта: ${formatNum(thr)}")
                    }
                    if (bp.urgencyPolicy.defaultTaskPolicy != TaskRetakePolicy.UNKNOWN) {
                        appendLine("  Задания: ${bp.urgencyPolicy.defaultTaskPolicy.labelRu}")
                    }
                }
                if (r.freeformNotes.isNotBlank()) {
                    appendLine("  Правила: ${maybeMask(r.freeformNotes, profile, anonymize).take(if (compactMode) 110 else 280)}")
                }
                if (!compactMode) {
                    if (r.passThreshold.isNotBlank()) appendLine("  Порог: ${maybeMask(r.passThreshold, profile, anonymize)}")
                    if (r.gradingSystem.isNotBlank()) appendLine("  Оценивание: ${maybeMask(r.gradingSystem, profile, anonymize)}")
                    if (r.checkingFormat.isNotBlank()) appendLine("  Формат: ${maybeMask(r.checkingFormat, profile, anonymize)}")
                }
                val matLimit = if (compactMode) 1 else 3
                val snippetLimit = if (compactMode) 100 else 220
                subj.materialSummaries.take(matLimit).forEach { mat ->
                    val snippet = mat.compactSummary.ifBlank { mat.topics.take(5).joinToString("; ") }
                    if (snippet.isNotBlank()) {
                        appendLine("  Материал (${mat.sourceTitle}): ${maybeMask(snippet, profile, anonymize).take(snippetLimit)}")
                    }
                }
            }
        }.trimEnd()

        val semanticStateBody = buildString {
            sortedSubjects.forEach { subj ->
                val baseline = scoreById[subj.subjectId]
                val manualTempTag = subj.rules.manualTemperature?.let { " | ручной_статус=${it.name}(${it.labelRu})" }.orEmpty()
                appendLine("Предмет: ${subj.subjectName}$manualTempTag")
                subj.examDaysRemaining?.let { appendLine("  До экзамена/зачёта: $it дн.") }
                subj.daysUntilNextSubmission?.let { appendLine("  Следующая сдача через $it дн.") }

                val activeFacts = subj.rules.activeFacts.filter { !it.resolved }
                if (activeFacts.isNotEmpty()) {
                    activeFacts.take(if (compactMode) 4 else 10).forEach { f ->
                        val body = listOfNotNull(
                            f.title.takeIf { it.isNotBlank() },
                            f.summary.takeIf { it.isNotBlank() },
                        ).joinToString(" — ")
                        appendLine("  Вброс студента [ВЫСШИЙ ПРИОРИТЕТ · ${f.kind.labelRu}]: ${maybeMask(body, profile, anonymize).take(if (compactMode) 130 else 260)}")
                    }
                }

                subj.metrics.take(if (compactMode) 4 else 10).forEach { m ->
                    val eff = m.effectiveNumeric?.let { formatNum(it) } ?: m.currentText.ifBlank { "нет" }
                    val tgt = m.targetNumeric?.let { "/${formatNum(it)}" }.orEmpty()
                    val adj = if (m.manualAdjustment != 0.0) " (ручн:${formatSigned(m.manualAdjustment)})" else ""
                    val forecast = baseline?.metricForecasts?.get(m.id)
                    val paceTag = when (forecast?.status) {
                        PaceStatus.CLEARED -> " [ПРОЙДЕН]"
                        PaceStatus.ON_TRACK -> " [В ТЕМПЕ]"
                        PaceStatus.ACCELERATE -> " [УСКОРИТЬСЯ]"
                        PaceStatus.CRITICAL -> " [РИСК БАРЬЕРА]"
                        PaceStatus.UNKNOWN, null -> if (m.isHardBarrier) " [барьер]" else ""
                    }
                    val rateDetail = buildString {
                        forecast?.observedPerWeek?.let { append(", темп ~${formatNum(it)}/нед") }
                        forecast?.requiredPerWeek?.takeIf { it > 0.0 }?.let { append(", нужно ${formatNum(it)}/нед") }
                    }
                    appendLine("  Метрика '${m.title}': $eff$tgt ${m.unit}$adj$rateDetail$paceTag")
                }

                subj.gradeSummaries.forEach { g ->
                    val scoreStr = g.studentScore?.let { formatNum(it) } ?: "нет"
                    val maxStr = g.maxScore?.let { formatNum(it) } ?: "?"
                    val medStr = g.groupMedian?.let { formatNum(it) } ?: "?"
                    val pctStr = g.studentPercentile?.let { "${(it * 100).toInt()}%" } ?: "?"
                    val colorAttr = if (g.usesColorBasedGrading && g.overallColorText.isNotBlank()) {
                        ", цвет='${g.overallColorText}', оценка_по_цвету=да"
                    } else {
                        ""
                    }
                    appendLine(
                        "  Таблица '${g.sourceTitle}': $scoreStr/$maxStr, оценка='${g.gradeLabel}', " +
                            "допуск='${g.admissionStatus}', гр=${if (anonymize) PromptAnonymizer.TARGET_GROUP_TOKEN else g.matchedGroup}(n=${g.groupPeerCount}), " +
                            "мед=$medStr, перц=$pctStr$colorAttr",
                    )
                    val lagging = g.taskComparisons
                        .filter { it.isLaggingBehindGroup && !it.isExpired }
                        .take(if (compactMode) 2 else 6)
                    if (lagging.isNotEmpty()) {
                        val lagLine = lagging.joinToString("; ") { t ->
                            val cText = if (g.usesColorBasedGrading && t.cellColorText.isNotBlank()) ", цвет=${t.cellColorText}" else ""
                            val delayText = when {
                                t.inferredDelayWeeks != null && t.maxObservedDelayWeeks != null && t.inferredDelayWeeks >= t.maxObservedDelayWeeks ->
                                    ", последняя нед. (задержка ${t.inferredDelayWeeks} нед.)"
                                t.inferredDelayWeeks != null -> ", задержка ${t.inferredDelayWeeks} нед."
                                else -> ""
                            }
                            "${t.taskTitle}(${(t.groupCompletionRate * 100).toInt()}% гр., у нас=${t.studentRawValue.ifBlank { "0" }}$cText$delayText)"
                        }
                        appendLine("  Отставания: $lagLine")
                    }
                    val comments = g.graderComments.take(if (compactMode) 1 else 3)
                    if (comments.isNotEmpty()) {
                        appendLine("  Комментарии: ${maybeMask(comments.joinToString(" | "), profile, anonymize)}")
                    }
                    if (g.extraTabsSummary.isNotEmpty()) {
                        appendLine("  Доп. листы: ${maybeMask(g.extraTabsSummary.take(if (compactMode) 2 else 6).joinToString(" | "), profile, anonymize)}")
                    }
                    if (g.aiSummaryNote.isNotBlank()) {
                        appendLine("  Разбор ведомости ИИ: ${maybeMask(g.aiSummaryNote, profile, anonymize)}")
                    }
                    if (g.rawStudentRowDigest.isNotBlank()) {
                        val rawLimit = if (compactMode) 180 else 650
                        appendLine("  Строка студента (если Итого сломано — считай сумму по работам): ${maybeMask(g.rawStudentRowDigest.take(rawLimit), profile, anonymize)}")
                    }
                }

                if (subj.upcomingDeadlines.isNotEmpty()) {
                    val dlStr = subj.upcomingDeadlines.take(if (compactMode) 3 else 6).joinToString("; ") { d ->
                        val due = d.daysUntilDue?.let { "${it}д" } ?: "б/д"
                        val pen = if (d.hasLatePenalty) " [ШТРАФ]" else ""
                        "${d.title}($due$pen)"
                    }
                    appendLine("  Дедлайны: $dlStr")
                }
            }
        }.trimEnd()

        val dossierHash = computeCanonicalDossierHash(
            profile = profile,
            sortedSubjects = sortedSubjects,
            scoreById = scoreById,
        )

        val dynamicSuffix = "=== СОСТОЯНИЕ НА $todayIsoDate ===\n$semanticStateBody"
        val maxBudget = if (compactMode) 1150 else 7500
        var userPrompt = "$stablePrefix\n\n$dynamicSuffix"
        while (TokenEstimator.estimateTokens("$systemPrompt\n$userPrompt") > maxBudget && userPrompt.length > 400) {
            val trimTo = (userPrompt.length * 0.85).toInt().coerceAtLeast(350)
            userPrompt = userPrompt.take(trimTo)
        }

        val fullInput = "$systemPrompt\n$userPrompt"
        return BuiltPrompt(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            dossierHash = dossierHash,
            estimatedPromptTokens = TokenEstimator.estimateTokens(fullInput),
            isAnonymized = anonymize,
        )
    }

    private fun computeCanonicalDossierHash(
        profile: StudentProfile,
        sortedSubjects: List<CanonicalSubjectState>,
        scoreById: Map<String, DeterministicSubjectScore>,
    ): String {
        val canonical = buildString {
            appendLine("notes=${profile.globalStudyNotes.trim()}")
            sortedSubjects.forEach { subj ->
                val score = scoreById[subj.subjectId]
                val bp = subj.rules.blueprint
                appendLine(
                    "S:${subj.subjectId}|${subj.subjectName}|${subj.targetGrade}|${subj.effectiveAssessmentFormat}|" +
                        "ex=${subj.examDaysRemaining}|sub=${subj.daysUntilNextSubmission}|" +
                        "imp=${subj.rules.importance}|ch=${subj.rules.cheatability}|mt=${subj.rules.manualTemperature}|" +
                        "sc=${score?.urgencyScore}|hb=${score?.healthBadge}",
                )
                appendLine("R:${subj.rules.freeformNotes.trim()}|${subj.rules.passThreshold.trim()}|${subj.rules.gradingSystem.trim()}")
                subj.rules.activeFacts.filter { !it.resolved }.sortedBy { it.id }.forEach { f ->
                    appendLine("F:${f.id}|${f.kind}|${f.title}|${f.summary}")
                }
                if (bp != null) {
                    appendLine("BP:${bp.version}|${bp.assessmentFormat}|${bp.passThresholdScore}|${bp.gradingSummary}|${bp.urgencyPolicy}")
                }
                subj.metrics.sortedBy { it.id }.forEach { m ->
                    appendLine("M:${m.id}|${m.title}|${m.effectiveNumeric}|${m.targetNumeric}|${m.currentText}|${m.isHardBarrier}|${m.deadlineEpochDay}|${m.maxWeeklyRate}")
                }
                subj.gradeSummaries.sortedBy { it.sourceId }.forEach { g ->
                    appendLine("G:${g.sourceId}|${g.studentScore}|${g.maxScore}|${g.gradeLabel}|${g.admissionStatus}|${g.studentPercentile}|${g.overallColorScore}|${g.usesColorBasedGrading}|${g.extraTabsSummary.joinToString(",")}")
                    g.taskComparisons.filter { it.isLaggingBehindGroup || it.isExpired }.forEach { t ->
                        appendLine("T:${t.taskTitle}|${t.studentRawValue}|${t.isLaggingBehindGroup}|${t.isExpired}|${t.inferredDelayWeeks}|${t.retakePolicy}")
                    }
                }
                appendLine("CL:${subj.checklistSummary.total}|${subj.checklistSummary.done}|${subj.checklistSummary.inProgress}|${subj.checklistSummary.overdue}")
                subj.upcomingDeadlines.forEach { d ->
                    appendLine("D:${d.title}|${d.daysUntilDue}|${d.hasLatePenalty}")
                }
                subj.materialSummaries.sortedBy { it.sourceId }.forEach { mat ->
                    appendLine("MAT:${mat.sourceId}|${mat.compactSummary}")
                }
            }
        }
        return ContentHasher.sha256(canonical)
    }

    private fun maybeMask(text: String, profile: StudentProfile, anonymize: Boolean): String {
        return if (anonymize) {
            PromptAnonymizer.anonymizeText(
                text = text,
                userFullName = profile.fullName,
                userGroupCode = profile.groupCode,
            )
        } else {
            text
        }
    }

    private fun formatNum(value: Double): String {
        return if (abs(value - value.toLong()) < 0.05) {
            value.roundToInt().toString()
        } else {
            io.github.deedtm.omniterm.core.text.NumberFormatter.formatDecimal(value, 1)
        }
    }

    private fun formatSigned(value: Double): String {
        val formatted = formatNum(abs(value))
        return if (value >= 0) "+$formatted" else "-$formatted"
    }
}
