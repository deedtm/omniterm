package io.github.deedtm.omniterm.debug

import io.github.deedtm.omniterm.BuildConfig
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.data.local.db.ChangeEventDao
import io.github.deedtm.omniterm.data.local.db.GradeHistoryDao
import io.github.deedtm.omniterm.data.local.db.GradeSnapshotDao
import io.github.deedtm.omniterm.data.local.db.GroupRosterDao
import io.github.deedtm.omniterm.data.local.db.SubjectMemoryDao
import io.github.deedtm.omniterm.data.local.db.toEntity
import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.ChangeEventKind
import io.github.deedtm.omniterm.domain.model.ChangeEventSource
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.model.GroupPeerEntry
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.PlannedAction
import io.github.deedtm.omniterm.domain.model.ScoreHistogramBucket
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectAllocation
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.SyncStatus
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Strictly DEBUG-only synthetic fixture seeder for Waydroid screenshot verification.
 * Uses 100% fictional names and generic academic subjects.
 */
object DemoDataSeeder : KoinComponent {
    private val profileRepo: ProfileRepository by inject()
    private val subjectRepo: SubjectRepository by inject()
    private val sourceRepo: SourceRepository by inject()
    private val gradeSnapshotDao: GradeSnapshotDao by inject()
    private val gradeHistoryDao: GradeHistoryDao by inject()
    private val groupRosterDao: GroupRosterDao by inject()
    private val changeEventDao: ChangeEventDao by inject()
    private val subjectMemoryDao: SubjectMemoryDao by inject()
    private val planRepo: PlanRepository by inject()

    suspend fun seedSyntheticData() {
        if (!BuildConfig.DEBUG) return
        val today = DateTimeUtils.currentEpochDay()
        val nowMs = System.currentTimeMillis()

        profileRepo.saveProfile(
            StudentProfile(
                fullName = "Демо Студент",
                groupCode = "G101",
                termEndEpochDay = today + 28L,
                onboardingCompleted = true,
                anonymizeCloudPrompts = true,
            ),
        )

        val sCalm = Subject(
            id = "demo_alg",
            name = "Алгоритмы и структуры",
            colorHex = 0xFF0F766E,
            targetGrade = "A",
            examEpochDay = today + 18L,
            submissionDaysOfWeek = listOf(2, 5),
            rules = AcademicRules(
                manualTemperature = CourseTemperature.CALM,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
            ),
        )
        val sAttn = Subject(
            id = "demo_math",
            name = "Линейная алгебра",
            colorHex = 0xFFB45309,
            targetGrade = "B",
            examEpochDay = today + 9L,
            submissionDaysOfWeek = listOf(3),
            rules = AcademicRules(
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
            ),
        )
        val sUrg = Subject(
            id = "demo_db",
            name = "Базы данных",
            colorHex = 0xFFB91C1C,
            targetGrade = "A",
            examEpochDay = today + 3L,
            submissionDaysOfWeek = listOf(4),
            rules = AcademicRules(
                manualTemperature = CourseTemperature.BURNING,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
            ),
        )
        val sDone = Subject(
            id = "demo_eng",
            name = "Иностранный язык",
            colorHex = 0xFF059669,
            targetGrade = "Зачёт",
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.PASS_FAIL,
                lifecycleStatus = CourseLifecycleStatus.COMPLETED,
                finalResultLabel = "Зачтено",
            ),
        )
        listOf(sCalm, sAttn, sUrg, sDone).forEach { subjectRepo.upsertSubject(it) }

        val srcCalm = DataSource(
            id = "demo_src_alg",
            subjectId = sCalm.id,
            title = "Ведомость G101",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/sheet-alg",
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 3_600_000L,
        )
        val srcWeb = DataSource(
            id = "demo_src_alg_web",
            subjectId = sCalm.id,
            title = "Конспекты и правила",
            type = SourceType.WEB_PAGE,
            location = "https://example.invalid/alg-syllabus",
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 7_200_000L,
        )
        sourceRepo.upsertSource(srcCalm)
        sourceRepo.upsertSource(srcWeb)

        subjectRepo.upsertMetric(
            SubjectMetric(
                id = "demo_m_labs",
                subjectId = sCalm.id,
                title = "Лабораторные",
                currentNumeric = 6.0,
                targetNumeric = 8.0,
                unit = "шт.",
                isHardBarrier = true,
                deadlineEpochDay = today + 14L,
                updatedAtEpochMs = nowMs,
            ),
        )
        subjectRepo.upsertMetric(
            SubjectMetric(
                id = "demo_m_prac",
                subjectId = sCalm.id,
                title = "Практики",
                currentNumeric = 9.0,
                targetNumeric = 10.0,
                unit = "б.",
                updatedAtEpochMs = nowMs,
            ),
        )

        val summary = CanonicalGradeSummary(
            sourceId = srcCalm.id,
            sourceTitle = srcCalm.title,
            matchedStudentDisplay = "Демо Студент",
            matchedGroup = "G101",
            studentScore = 78.0,
            maxScore = 100.0,
            gradeLabel = "Хорошо",
            admissionStatus = "Допущен",
            groupPeerCount = 6,
            groupMedian = 66.0,
            groupP25 = 54.0,
            groupP75 = 76.0,
            groupMax = 92.0,
            studentPercentile = 0.80f,
            studentRank = 2,
            lastSyncedEpochMs = nowMs - 3_600_000L,
            updatedAtEpochMs = nowMs - 3_600_000L,
        )
        gradeSnapshotDao.upsert(summary.toEntity(sCalm.id))

        listOf(21L to 42.0, 14L to 54.0, 7L to 65.0, 2L to 72.0, 0L to 78.0).forEach { (ago, sc) ->
            gradeHistoryDao.upsert(
                GradeHistoryPoint(
                    sourceId = srcCalm.id,
                    subjectId = sCalm.id,
                    epochDay = today - ago,
                    studentScore = sc,
                    maxScore = 100.0,
                    groupMedian = sc - 10.0,
                    groupP25 = sc - 18.0,
                    groupP75 = sc - 2.0,
                    studentPercentile = 0.72f,
                    recordedAtEpochMs = nowMs - ago * 86_400_000L,
                ).toEntity(),
            )
        }

        val roster = GroupRosterSnapshot(
            sourceId = srcCalm.id,
            subjectId = sCalm.id,
            sourceTitle = srcCalm.title,
            groupCode = "G101",
            maxScore = 100.0,
            meanScore = 67.5,
            medianScore = 66.0,
            p25 = 54.0,
            p75 = 76.0,
            currentUserRank = 2,
            rankedCount = 6,
            peers = listOf(
                GroupPeerEntry(rank = 1, displayName = "Пример Один", anonymizedLabel = "Студент #1", isCurrentUser = false, totalScore = 92.0),
                GroupPeerEntry(rank = 2, displayName = "Демо Студент", anonymizedLabel = "Вы", isCurrentUser = true, totalScore = 78.0),
                GroupPeerEntry(rank = 3, displayName = "Пример Два", anonymizedLabel = "Студент #2", isCurrentUser = false, totalScore = 71.0),
                GroupPeerEntry(rank = 4, displayName = "Пример Три", anonymizedLabel = "Студент #3", isCurrentUser = false, totalScore = 61.0),
                GroupPeerEntry(rank = 5, displayName = "Пример Четыре", anonymizedLabel = "Студент #4", isCurrentUser = false, totalScore = 55.0),
                GroupPeerEntry(rank = 6, displayName = "Пример Пять", anonymizedLabel = "Студент #5", isCurrentUser = false, totalScore = 48.0),
            ),
            histogram = listOf(
                ScoreHistogramBucket("40–55", 40.0, 56.0, 2, false),
                ScoreHistogramBucket("56–70", 56.0, 71.0, 1, false),
                ScoreHistogramBucket("71–85", 71.0, 86.0, 2, true),
                ScoreHistogramBucket("86–100", 86.0, 101.0, 1, false),
            ),
            updatedAtEpochMs = nowMs,
        )
        groupRosterDao.upsert(roster.toEntity())

        subjectRepo.upsertChecklistItems(
            listOf(
                StudyChecklistItem(
                    id = "demo_t1",
                    subjectId = sUrg.id,
                    title = "Защита лабораторной №4",
                    kind = TaskKind.LAB,
                    dueEpochDay = today + 1L,
                    hasLatePenalty = true,
                ),
                StudyChecklistItem(
                    id = "demo_t2",
                    subjectId = sAttn.id,
                    title = "Домашняя работа: матрицы",
                    kind = TaskKind.HOMEWORK,
                    dueEpochDay = today + 4L,
                ),
                StudyChecklistItem(
                    id = "demo_t3",
                    subjectId = sCalm.id,
                    title = "Контрольная №2",
                    kind = TaskKind.TEST,
                    dueEpochDay = today + 10L,
                ),
                StudyChecklistItem(
                    id = "demo_t4",
                    subjectId = sUrg.id,
                    title = "Нормализация схемы БД",
                    kind = TaskKind.HOMEWORK,
                    dueEpochDay = today + 1L,
                    hasLatePenalty = true,
                ),
                StudyChecklistItem(
                    id = "demo_t5",
                    subjectId = sAttn.id,
                    title = "Коллоквиум по пространствам",
                    kind = TaskKind.TEST,
                    dueEpochDay = today + 2L,
                ),
                StudyChecklistItem(
                    id = "demo_t6",
                    subjectId = sCalm.id,
                    title = "Сдать лабу №7",
                    kind = TaskKind.LAB,
                    dueEpochDay = today + 8L,
                ),
            ),
        )

        planRepo.savePlan(
            plan = AiStudyPlan(
                id = "demo_plan_1",
                generatedAtEpochMs = nowMs - 900_000L,
                providerId = "DEMO",
                modelId = "demo-preview",
                dossierHash = "demo_hash",
                executiveSummary = "Спокойный темп: в ближайшие 3 дня главный фокус — защита по базам данных, по алгоритмам всё идёт с запасом.",
                allocations = listOf(
                    SubjectAllocation(
                        subjectName = sUrg.name,
                        sharePercent = 60,
                        weeklyHours = 5f,
                        priorityRank = 1,
                        statusNote = "Защита лабы №4 и экзамен через 3 дня.",
                        temperature = CourseTemperature.BURNING.name,
                    ),
                    SubjectAllocation(
                        subjectName = sAttn.name,
                        sharePercent = 40,
                        weeklyHours = 3f,
                        priorityRank = 2,
                        statusNote = "Закрыть домашку и повторить пространства.",
                        temperature = CourseTemperature.ATTENTION.name,
                    ),
                ),
                prioritizedTasks = listOf(
                    PlannedAction(
                        subjectName = sUrg.name,
                        taskTitle = "Подготовить защиту лабораторной №4",
                        effort = "M",
                        estimatedHours = 2f,
                        priority = "CRITICAL",
                        rationale = "Ближайший дедлайн со штрафом.",
                        dueHint = "завтра",
                    ),
                    PlannedAction(
                        subjectName = sAttn.name,
                        taskTitle = "Дорешать задачи на матрицы",
                        effort = "M",
                        estimatedHours = 1.5f,
                        priority = "HIGH",
                        rationale = "Поможет на коллоквиуме.",
                        dueHint = "через 4 д.",
                    ),
                    PlannedAction(
                        subjectName = sCalm.name,
                        taskTitle = "Бегло повторить графы перед КР-2",
                        effort = "S",
                        estimatedHours = 0.5f,
                        priority = "MEDIUM",
                        rationale = "Запас хороший, без спешки.",
                        dueHint = "через 10 д.",
                    ),
                ),
                weakSpots = listOf("Базы данных: плотная неделя перед защитой и экзаменом."),
                strongSpots = listOf("Алгоритмы: #2 из 6 в группе (+6 баллов за неделю)."),
                tacticalAdvice = listOf(
                    "Закройте нормализацию схемы БД до вечера — это разгрузит неделю.",
                    "Иностранный язык уже зачтён и не требует времени.",
                ),
            ),
            usage = TokenUsageRecord(
                id = "demo_usage_1",
                timestampEpochMs = nowMs - 900_000L,
                providerId = "DEMO",
                modelId = "demo-preview",
                operation = "PLAN",
                promptTokens = 0,
                cachedPromptTokens = 0,
                completionTokens = 0,
                estimatedCostUsd = 0.0,
            ),
        )

        subjectMemoryDao.upsert(
            SubjectMemoryEntry(
                id = "demo_mem_1",
                subjectId = sCalm.id,
                category = MemoryCategory.RESULT_OVERRIDE,
                topicKey = "kr-1",
                title = "КР-1 проверена",
                detail = "Зачтено без пересдачи, бонус +3 балла.",
                observedAtEpochMs = nowMs - 86_400_000L,
            ).toEntity(),
        )
        subjectMemoryDao.upsert(
            SubjectMemoryEntry(
                id = "demo_mem_gen",
                subjectId = null,
                category = MemoryCategory.REFERENCE,
                topicKey = "library",
                title = "График консультаций",
                detail = "Кабинет 204, по вторникам с 16:00.",
                observedAtEpochMs = nowMs,
                pinned = true,
            ).toEntity(),
        )

        changeEventDao.insertAll(
            listOf(
                ChangeEvent(
                    id = "demo_ev_1",
                    subjectId = sCalm.id,
                    subjectName = sCalm.name,
                    sourceType = ChangeEventSource.SHEET_SYNC,
                    eventKind = ChangeEventKind.SCORE_CHANGED,
                    title = "Обновлён балл по Алгоритмам",
                    detail = "72 → 78 (+6), место #2 из 6",
                    deltaNumeric = 6.0,
                    timestampEpochMs = nowMs - 1_800_000L,
                ).toEntity(),
                ChangeEvent(
                    id = "demo_ev_2",
                    subjectId = sDone.id,
                    subjectName = sDone.name,
                    sourceType = ChangeEventSource.MANUAL,
                    eventKind = ChangeEventKind.SUBJECT_COMPLETED,
                    title = "Курс отмечен как сдан",
                    detail = "Иностранный язык — Зачтено",
                    timestampEpochMs = nowMs - 7_200_000L,
                    isRead = true,
                ).toEntity(),
            ),
        )
    }
}
