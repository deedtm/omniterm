package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.core.hash.ContentHasher
import io.github.deedtm.omniterm.core.privacy.PromptAnonymizer
import io.github.deedtm.omniterm.core.text.NumberFormatter
import io.github.deedtm.omniterm.core.text.TokenEstimator
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalSubjectState
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DeterministicSubjectScore
import io.github.deedtm.omniterm.domain.model.MemoryDecayTier
import io.github.deedtm.omniterm.domain.model.PaceStatus
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.SubjectHealth
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.TaskRetakePolicy
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Builds calm-first, anonymized, recency-aware strategic planning prompts from canonical summaries.
 * - Excludes COMPLETED courses completely.
 * - Compresses pure-CALM courses in compact (AICore local) mode so output stays well under token caps.
 * - Applies memory decay tiers (FRESH > AGING; EXPIRED excluded) so stale notes never trigger hallucinations.
 * - Uses structured per-subject truncation instead of mid-line slicing.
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
        todayEpochDay: Long = 0L,
    ): BuiltPrompt {
        val compactMode = provider == ProviderType.AICORE_LOCAL
        val anonymize = profile.anonymizeCloudPrompts && !provider.isLocal
        val scoreById = baselineScores.associateBy { it.subjectId }
        val activeSubjects = subjects
            .filter { it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED }
            .sortedBy { it.subjectName.lowercase() }

        val systemPrompt = if (compactMode) {
            """
Ты — спокойный планировщик учёбы OmniTerm. Обращайся к студенту на «ты» (не «вы»).
0 срочных курсов и 0–2 задачи — АБСОЛЮТНО НОРМАЛЬНО. Не придумывай панику и не включай спокойные курсы в prioritizedTasks, если по ним нечего делать.
Учитывай свежесть фактов: [свежо] главнее таблиц, [фон] проверяй по дате таблицы.
Верни СТРОГО один JSON без markdown. Внутри строк ЗАПРЕЩЕНЫ двойные кавычки " (пиши «ёлочки»):
{"executiveSummary":"1 короткая фраза до 90 символов","allocations":[{"subjectName":"строка","temperature":"BURNING|ATTENTION|CALM","priorityRank":1,"statusNote":"3-6 слов фактом"}],"prioritizedTasks":[{"subjectName":"строка","taskTitle":"действие","dueHint":"срок","effort":"S|M|L","priority":"CRITICAL|HIGH|MEDIUM|LOW","rationale":"коротко"}]}
            """.trimIndent()
        } else {
            """
Ты — спокойный стратегический планировщик OmniTerm. Обращайся к студенту на «ты» (не «вы»).
Твоя задача — трезво оценить ТОЛЬКО активные курсы и предложить конкретные шаги на ближайшие 3–7 дней без искусственной драмы.

ПРИОРИТЕТ И СВЕЖЕСТЬ ДАННЫХ:
1. Свежий контекст студента с пометкой [свежо] важнее старых таблиц. Если студент недавно сдал работу, перенёс дедлайн или закрыл курс — верь свежему контексту.
2. Заметки с пометкой [фон] старше 3 дней: используй их как справочный контекст, но НЕ позволяй старой заметке перебивать более свежую синхронизацию таблицы.
3. Учитывай реальные даты дедлайнов, жёсткие штрафы, темп к барьерам и объективное отставание от медианы группы. Промежуточный FX в середине семестра при нормальном темпе — НЕ ЧС.

КАЛИБРОВКА ТЕМПЕРАТУРЫ (КРИТИЧЕСКИ ВАЖНО):
- 0 срочных курсов (и даже 0 задач, если всё спокойно и закрыто) — абсолютно нормальный и хороший результат!
- НЕ включай спокойные курсы в prioritizedTasks «для галочки».
- BURNING («Срочно») — ТОЛЬКО реальная ЧС: просроченный жёсткий штрафной дедлайн, угроза недопуска/провала барьера, экзамен через 0–3 дня при отставании, либо ручной статус «Срочно».
- ATTENTION («Скоро») — плановая работа на неделю (ближайшая сдача/дедлайн 0–7 дней, умеренное отставание от медианы).
- CALM («Спокойно») — всё ровно, просрочек и рисков нет (либо курс в режиме «Спокойный режим» / ручной статус «Спокойно»).

Отвечай СТРОГО валидным JSON без markdown-обёртки и пояснений:
{
  "executiveSummary": "1 короткая фраза до 90 символов, без воды и общих советов",
  "allocations": [
    {"subjectName": "строка", "temperature": "BURNING|ATTENTION|CALM", "priorityRank": 1, "statusNote": "3–6 слов, только факт (например: «ДЗ 3 до Ср», «+4 к медиане»)"}
  ],
  "prioritizedTasks": [
    {"subjectName": "строка", "taskTitle": "конкретное действие", "dueHint": "до Ср или 2д", "effort": "S|M|L", "priority": "CRITICAL|HIGH|MEDIUM|LOW", "rationale": "краткая причина"}
  ],
  "weakSpots": ["только реальные риски, иначе []"],
  "tacticalAdvice": ["максимум 2 конкретных совета до 60 символов, иначе []"]
}
Внутри строк используй «ёлочки» вместо двойных кавычек.
            """.trimIndent()
        }

        val effectiveEpochDay = if (todayEpochDay > 0L) todayEpochDay else DateTimeUtils.currentEpochDay()

        val headerPrefix = buildString {
            appendLine("=== ПРОФИЛЬ ===")
            val studentLabel = if (anonymize) {
                PromptAnonymizer.TARGET_STUDENT_TOKEN
            } else {
                profile.fullName.ifBlank { PromptAnonymizer.TARGET_STUDENT_TOKEN }
            }
            val groupLabel = if (anonymize) {
                PromptAnonymizer.TARGET_GROUP_TOKEN
            } else {
                profile.groupCode.ifBlank { PromptAnonymizer.TARGET_GROUP_TOKEN }
            }
            appendLine("Студент: $studentLabel | Группа: $groupLabel | Дата: $todayIsoDate")
            if (profile.globalStudyNotes.isNotBlank()) {
                appendLine("Заметки: ${maybeMask(profile.globalStudyNotes, profile, anonymize).take(if (compactMode) 120 else 420)}")
            }
        }.trimEnd()

        val subjectBlocks = activeSubjects.map { subj ->
            val det = scoreById[subj.subjectId]
            val latestSheetTs = subj.gradeSummaries.map { it.updatedAtEpochMs }.maxOrNull()?.takeIf { it > 0L }
            val isPureCalm = det != null &&
                (det.healthBadge == SubjectHealth.AHEAD || det.healthBadge == SubjectHealth.ON_TRACK) &&
                subj.rules.manualTemperature != CourseTemperature.BURNING &&
                subj.rules.manualTemperature != CourseTemperature.ATTENTION &&
                subj.upcomingDeadlines.none { it.daysUntilDue != null && it.daysUntilDue <= 5 } &&
                (subj.examDaysRemaining == null || subj.examDaysRemaining > 7) &&
                subj.memoryEntries.none {
                    (it.category == io.github.deedtm.omniterm.domain.model.MemoryCategory.LIVE_STATUS ||
                        it.category == io.github.deedtm.omniterm.domain.model.MemoryCategory.RESULT_OVERRIDE) &&
                        it.decayTier(effectiveEpochDay, latestSheetTs) == MemoryDecayTier.FRESH
                }

            buildSubjectSection(
                subj = subj,
                baseline = det,
                profile = profile,
                anonymize = anonymize,
                compactMode = compactMode,
                compressedCalm = compactMode && isPureCalm,
                todayEpochDay = effectiveEpochDay,
            )
        }

        val maxBudget = if (compactMode) 900 else 7500
        val userPrompt = assembleWithinBudget(
            systemPrompt = systemPrompt,
            headerPrefix = headerPrefix,
            subjectBlocks = subjectBlocks,
            maxBudget = maxBudget,
        )

        val dossierHash = computeDossierHash(
            profile = profile,
            subjects = activeSubjects,
            baselineScores = baselineScores,
            todayEpochDay = effectiveEpochDay,
        )

        val fullInput = "$systemPrompt\n$userPrompt"
        return BuiltPrompt(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            dossierHash = dossierHash,
            estimatedPromptTokens = TokenEstimator.estimateTokens(fullInput),
            isAnonymized = anonymize,
        )
    }

    /**
     * Fast semantic hash without allocating full prompt text.
     * Buckets volatile day counters so cache stays valid within the same urgency band.
     */
    fun computeDossierHash(
        profile: StudentProfile,
        subjects: List<CanonicalSubjectState>,
        baselineScores: List<DeterministicSubjectScore>,
        todayEpochDay: Long = 0L,
    ): String {
        val scoreById = baselineScores.associateBy { it.subjectId }
        val sortedSubjects = subjects
            .filter { it.rules.lifecycleStatus != CourseLifecycleStatus.COMPLETED }
            .sortedBy { it.subjectId }
        val effectiveEpochDay = if (todayEpochDay > 0L) todayEpochDay else DateTimeUtils.currentEpochDay()

        val canonical = buildString {
            appendLine("notes=${profile.globalStudyNotes.trim()}")
            sortedSubjects.forEach { subj ->
                val score = scoreById[subj.subjectId]
                val bp = subj.rules.blueprint
                appendLine(
                    "S:${subj.subjectId}|${subj.subjectName}|${subj.targetGrade}|${subj.effectiveAssessmentFormat}|" +
                        "lc=${subj.rules.lifecycleStatus}|ex=${bucketDays(subj.examDaysRemaining)}|" +
                        "imp=${subj.rules.importance}|mt=${subj.rules.manualTemperature}|" +
                        "sc=${score?.urgencyScore?.div(5)}|hb=${score?.healthBadge}",
                )
                appendLine("R:${subj.rules.freeformNotes.trim()}|${subj.rules.passThreshold.trim()}|${subj.rules.gradingSystem.trim()}")
                val latestSheetTs = subj.gradeSummaries.map { it.updatedAtEpochMs }.maxOrNull()?.takeIf { it > 0L }
                val activeMemories = subj.memoryEntries
                    .filter { it.category.feedsPlanner }
                    .filter { it.decayTier(effectiveEpochDay, latestSheetTs) != MemoryDecayTier.EXPIRED }
                    .sortedBy { it.id }
                activeMemories.forEach { m ->
                    val tier = m.decayTier(effectiveEpochDay, latestSheetTs)
                    appendLine("MEM:${m.id}|${m.category}|${m.topicKey}|${tier.name}|${m.title}|${m.detail.take(80)}")
                }
                if (bp != null) {
                    appendLine("BP:${bp.version}|${bp.assessmentFormat}|${bp.passThresholdScore}|${bp.urgencyPolicy.defaultTaskPolicy}")
                }
                subj.metrics.sortedBy { it.id }.forEach { m ->
                    appendLine("M:${m.id}|${m.title}|${m.effectiveNumeric}|${m.targetNumeric}|${m.currentText}|${m.isHardBarrier}|${m.deadlineEpochDay}")
                }
                subj.gradeSummaries.sortedBy { it.sourceId }.forEach { g ->
                    appendLine("G:${g.sourceId}|${g.studentScore}|${g.maxScore}|${g.gradeLabel}|${g.admissionStatus}|${g.studentPercentile}|${g.overallColorScore}|${g.usesColorBasedGrading}")
                    g.taskComparisons.filter { it.isLaggingBehindGroup && !it.isExpired }.forEach { t ->
                        appendLine("T:${t.taskTitle}|${t.studentRawValue}|${t.inferredDelayWeeks}")
                    }
                }
                appendLine("CL:${subj.checklistSummary.done}/${subj.checklistSummary.total}|ov=${subj.checklistSummary.overdue}")
                subj.upcomingDeadlines.forEach { d ->
                    appendLine("D:${d.title}|${bucketDays(d.daysUntilDue)}|${d.hasLatePenalty}")
                }
                subj.materialSummaries.sortedBy { it.sourceId }.forEach { mat ->
                    appendLine("MAT:${mat.sourceId}|${mat.compactSummary.take(120)}")
                }
            }
        }
        return ContentHasher.sha256(canonical)
    }

    private fun buildSubjectSection(
        subj: CanonicalSubjectState,
        baseline: DeterministicSubjectScore?,
        profile: StudentProfile,
        anonymize: Boolean,
        compactMode: Boolean,
        compressedCalm: Boolean,
        todayEpochDay: Long,
    ): Pair<Int, String> {
        val priorityWeight = when {
            subj.rules.manualTemperature == CourseTemperature.BURNING -> 0
            baseline?.healthBadge == SubjectHealth.CRITICAL -> 1
            subj.rules.manualTemperature == CourseTemperature.ATTENTION -> 2
            baseline?.healthBadge == SubjectHealth.BEHIND -> 3
            else -> 4
        }
        val latestSheetTs = subj.gradeSummaries.map { it.updatedAtEpochMs }.maxOrNull()?.takeIf { it > 0L }

        if (compressedCalm) {
            val g = subj.gradeSummaries.firstOrNull()
            val scoreHint = g?.studentScore?.let { s ->
                val maxPart = g.maxScore?.let { "/${formatNum(it)}" }.orEmpty()
                val medPart = g.groupMedian?.let { ", мед=${formatNum(it)}" }.orEmpty()
                "балл ${formatNum(s)}$maxPart$medPart"
            } ?: "спокойно"
            val examPart = subj.examDaysRemaining?.takeIf { it >= 0 }?.let { ", экз ${it}д" }.orEmpty()
            return priorityWeight to "[${subj.subjectName}] СПОКОЙНО ($scoreHint$examPart)"
        }

        val text = buildString {
            val formatLabel = if (subj.effectiveAssessmentFormat == AssessmentFormat.PASS_FAIL) {
                "Зачёт"
            } else {
                "Оценка(${subj.targetGrade})"
            }
            val tags = buildList {
                add("формат=$formatLabel")
                if (subj.rules.lifecycleStatus == CourseLifecycleStatus.RELAXED) add("режим=спокойный")
                subj.rules.manualTemperature?.let { add("ручной_статус=${it.name}(${it.labelRu})") }
                subj.examDaysRemaining?.takeIf { it >= 0 }?.let { add("экзамен через ${it}д") }
                subj.daysUntilNextSubmission?.let { add("след. сдача через ${it}д") }
            }
            appendLine("[${subj.subjectName}] ${tags.joinToString(", ")}")

            val r = subj.rules
            val bp = r.blueprint
            if (bp != null && bp.gradingSummary.isNotBlank()) {
                appendLine("  Правила: ${maybeMask(bp.gradingSummary, profile, anonymize).take(if (compactMode) 110 else 280)}")
            } else if (r.freeformNotes.isNotBlank()) {
                appendLine("  Правила: ${maybeMask(r.freeformNotes, profile, anonymize).take(if (compactMode) 100 else 240)}")
            }
            if (!compactMode) {
                if (bp?.passThresholdScore != null) {
                    appendLine("  Порог зачёта: ${formatNum(bp.passThresholdScore)}")
                } else if (r.passThreshold.isNotBlank()) {
                    appendLine("  Порог: ${maybeMask(r.passThreshold, profile, anonymize)}")
                }
                if (bp?.urgencyPolicy?.defaultTaskPolicy != null && bp.urgencyPolicy.defaultTaskPolicy != TaskRetakePolicy.UNKNOWN) {
                    appendLine("  Политика заданий: ${bp.urgencyPolicy.defaultTaskPolicy.labelRu}")
                }
            }

            val relevantMemories = subj.memoryEntries
                .filter { it.category.feedsPlanner }
                .map { it to it.decayTier(todayEpochDay, latestSheetTs) }
                .filter { (_, tier) -> tier != MemoryDecayTier.EXPIRED }
                .sortedWith(
                    compareBy<Pair<SubjectMemoryEntry, MemoryDecayTier>> { if (it.second == MemoryDecayTier.FRESH) 0 else 1 }
                        .thenByDescending { it.first.observedAtEpochMs },
                )
                .take(if (compactMode) 3 else 8)

            relevantMemories.forEach { (m, tier) ->
                val age = m.ageDays(todayEpochDay)
                val ageText = when {
                    m.observedAtEpochMs <= 0L -> ""
                    age == 0 -> ", сегодня"
                    age == 1 -> ", вчера"
                    else -> ", $age дн. назад"
                }
                val body = listOfNotNull(
                    m.title.takeIf { it.isNotBlank() },
                    m.detail.takeIf { it.isNotBlank() },
                ).joinToString(" — ")
                val limit = if (compactMode) 110 else 220
                appendLine("  Контекст [${tier.labelRu}$ageText · ${m.category.labelRu}]: ${maybeMask(body, profile, anonymize).take(limit)}")
            }

            subj.metrics.take(if (compactMode) 3 else 8).forEach { m ->
                val eff = m.effectiveNumeric?.let { formatNum(it) } ?: m.currentText.ifBlank { "нет" }
                val tgt = m.targetNumeric?.let { "/${formatNum(it)}" }.orEmpty()
                val forecast = baseline?.metricForecasts?.get(m.id)
                val paceTag = when (forecast?.status) {
                    PaceStatus.CLEARED -> " [ПРОЙДЕН]"
                    PaceStatus.ON_TRACK -> " [В ТЕМПЕ]"
                    PaceStatus.ACCELERATE -> " [УСКОРИТЬСЯ]"
                    PaceStatus.CRITICAL -> " [РИСК БАРЬЕРА]"
                    PaceStatus.UNKNOWN, null -> if (m.isHardBarrier) " [барьер]" else ""
                }
                appendLine("  Метрика '${m.title}': $eff$tgt ${m.unit}$paceTag")
            }

            subj.gradeSummaries.forEach { g ->
                val scoreStr = g.studentScore?.let { formatNum(it) } ?: "нет"
                val maxStr = g.maxScore?.let { formatNum(it) } ?: "?"
                val medStr = g.groupMedian?.let { formatNum(it) } ?: "?"
                val pctStr = g.studentPercentile?.let { "${(it * 100).toInt()}%" } ?: "?"
                val rankPart = g.studentRank?.takeIf { g.groupPeerCount > 0 }?.let { ", место $it/${g.groupPeerCount}" }.orEmpty()
                val colorAttr = if (g.usesColorBasedGrading && g.overallColorText.isNotBlank()) {
                    ", цвет='${g.overallColorText}', оценка_по_цвету=да"
                } else {
                    ""
                }
                val ageTs = g.updatedAtEpochMs.takeIf { it > 0L } ?: g.lastSyncedEpochMs
                val ageTag = if (ageTs > 0L) {
                    val age = (todayEpochDay - (ageTs / 86_400_000L)).coerceAtLeast(0L)
                    if (age > 0L) ", обн. ${age}д назад" else ", обн. сегодня"
                } else {
                    ""
                }
                val safeTitle = maybeMask(g.sourceTitle, profile, anonymize)
                appendLine("  Ведомость '$safeTitle': $scoreStr/$maxStr, оценка='${g.gradeLabel}', допуск='${g.admissionStatus}', мед=$medStr, перц=$pctStr$rankPart$colorAttr$ageTag")
                val lagging = g.taskComparisons
                    .filter { it.isLaggingBehindGroup && !it.isExpired }
                    .take(if (compactMode) 2 else 6)
                if (lagging.isNotEmpty()) {
                    val lagLine = lagging.joinToString("; ") { t ->
                        val delay = t.inferredDelayWeeks?.let { ", задерж. ${it}н" }.orEmpty()
                        "${t.taskTitle}(${(t.groupCompletionRate * 100).toInt()}% гр., у нас=${t.studentRawValue.ifBlank { "0" }}$delay)"
                    }
                    appendLine("  Отставания: $lagLine")
                }
                if (!compactMode) {
                    if (g.graderComments.isNotEmpty()) {
                        appendLine("  Комментарии: ${maybeMask(g.graderComments.take(3).joinToString(" | "), profile, anonymize)}")
                    }
                    if (g.aiSummaryNote.isNotBlank()) {
                        appendLine("  Разбор: ${maybeMask(g.aiSummaryNote, profile, anonymize).take(220)}")
                    }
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

            if (!compactMode) {
                subj.materialSummaries.take(2).forEach { mat ->
                    val snippet = mat.compactSummary.ifBlank { mat.topics.take(4).joinToString("; ") }
                    if (snippet.isNotBlank()) {
                        appendLine("  Материал (${maybeMask(mat.sourceTitle, profile, anonymize)}): ${maybeMask(snippet, profile, anonymize).take(180)}")
                    }
                }
            }
        }.trimEnd()

        return priorityWeight to text
    }

    private fun assembleWithinBudget(
        systemPrompt: String,
        headerPrefix: String,
        subjectBlocks: List<Pair<Int, String>>,
        maxBudget: Int,
    ): String {
        val sortedBlocks = subjectBlocks.sortedBy { it.first }.map { it.second }.toMutableList()
        var candidate = buildCandidate(headerPrefix, sortedBlocks)
        // Drop lowest-priority blocks cleanly at section boundaries rather than slicing mid-line
        while (TokenEstimator.estimateTokens("$systemPrompt\n$candidate") > maxBudget && sortedBlocks.size > 1) {
            val lastIdx = sortedBlocks.lastIndex
            val last = sortedBlocks[lastIdx]
            val firstLine = last.lineSequence().firstOrNull().orEmpty()
            if (last.contains('\n') && firstLine.isNotBlank()) {
                sortedBlocks[lastIdx] = "$firstLine (детали сокращены)"
            } else {
                sortedBlocks.removeAt(lastIdx)
            }
            candidate = buildCandidate(headerPrefix, sortedBlocks)
        }
        return candidate
    }

    private fun buildCandidate(headerPrefix: String, blocks: List<String>): String = buildString {
        appendLine(headerPrefix)
        appendLine()
        appendLine("=== АКТИВНЫЕ КУРСЫ ===")
        if (blocks.isEmpty()) {
            appendLine("(активных курсов нет — все курсы завершены или ещё не добавлены)")
        } else {
            blocks.forEach { appendLine(it) }
        }
    }.trimEnd()

    private fun bucketDays(days: Int?): String = when {
        days == null -> "n"
        days < 0 -> "past"
        days == 0 -> "0"
        days <= 2 -> "1-2"
        days <= 5 -> "3-5"
        days <= 10 -> "6-10"
        days <= 21 -> "11-21"
        else -> "22+"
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
            NumberFormatter.formatDecimal(value, 1)
        }
    }
}
