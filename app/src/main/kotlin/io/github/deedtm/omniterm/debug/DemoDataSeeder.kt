package io.github.deedtm.omniterm.debug

import io.github.deedtm.omniterm.BuildConfig
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.data.local.db.ChangeEventDao
import io.github.deedtm.omniterm.data.local.db.DiagnosticLogDao
import io.github.deedtm.omniterm.data.local.db.GradeHistoryDao
import io.github.deedtm.omniterm.data.local.db.GradeSnapshotDao
import io.github.deedtm.omniterm.data.local.db.GroupRosterDao
import io.github.deedtm.omniterm.data.local.db.MaterialDigestDao
import io.github.deedtm.omniterm.data.local.db.MetricHistoryDao
import io.github.deedtm.omniterm.data.local.db.SubjectMemoryDao
import io.github.deedtm.omniterm.data.local.db.toEntity
import kotlinx.serialization.json.Json
import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.AssessmentFormat
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.CanonicalTaskComparison
import io.github.deedtm.omniterm.domain.model.ChangeEvent
import io.github.deedtm.omniterm.domain.model.ChangeEventKind
import io.github.deedtm.omniterm.domain.model.ChangeEventSource
import io.github.deedtm.omniterm.domain.model.CourseBlueprint
import io.github.deedtm.omniterm.domain.model.CourseLifecycleStatus
import io.github.deedtm.omniterm.domain.model.CourseScoringMode
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.GradeHistoryPoint
import io.github.deedtm.omniterm.domain.model.GroupPeerEntry
import io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot
import io.github.deedtm.omniterm.domain.model.MemoryCategory
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.PinnedCellRole
import io.github.deedtm.omniterm.domain.model.PlannedAction
import io.github.deedtm.omniterm.domain.model.ScoreHistogramBucket
import io.github.deedtm.omniterm.domain.model.SheetCellRef
import io.github.deedtm.omniterm.domain.model.SheetColumnOption
import io.github.deedtm.omniterm.domain.model.SheetSchemaMapping
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudentProfile
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectAllocation
import io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.SyncStatus
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import kotlinx.serialization.encodeToString
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import kotlinx.coroutines.flow.first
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
    private val materialDigestDao: MaterialDigestDao by inject()
    private val diagnosticLogDao: DiagnosticLogDao by inject()
    private val metricHistoryDao: MetricHistoryDao by inject()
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
                GroupPeerEntry(rank = 2, displayName = "Демо Студент", anonymizedLabel = "Ты", isCurrentUser = true, totalScore = 78.0),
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
                    "Закрой нормализацию схемы БД до вечера — это разгрузит неделю.",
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

    /**
     * Strictly DEBUG-only maxed-out stress fixture covering every UI corner case:
     * long names, dense ties (1,2,2,3,3,4,5), null-score peer, color grading, unmatched row,
     * exam-only, relaxed, completed, custom cohort marker, multi-tab sheet, PDF summary,
     * ERROR source, lagging tasks, CRITICAL barrier metric with pace & adjustment,
     * overdue/today/penalty/DONE checklist, fresh/aging/expired/pinned memories,
     * overloaded week, 5 AI tasks, 4 unread change events, diagnostics ERROR & tokens.
     */
    private suspend fun clearExistingEntities() {
        subjectRepo.observeSubjects(includeArchived = true).first().forEach { subjectRepo.deleteSubject(it.id) }
        changeEventDao.clearAll()
        diagnosticLogDao.clearAll()
        subjectMemoryDao.deleteGeneralAll()
    }

    suspend fun seedMaxStressData(termEndOffsetDays: Long = 14L) {
        if (!BuildConfig.DEBUG) return
        clearExistingEntities()
        val today = DateTimeUtils.currentEpochDay()
        val nowMs = System.currentTimeMillis()

        profileRepo.saveProfile(
            StudentProfile(
                fullName = "Демо Студент",
                groupCode = "G101",
                termEndEpochDay = today + termEndOffsetDays,
                globalStudyNotes = "Сдать сессию без долгов и сохранить стипендию.",
                onboardingCompleted = true,
                anonymizeCloudPrompts = true,
            ),
        )

        val sLong = Subject(
            id = "stress_long",
            name = "Вычислительная математика и численные методы анализа",
            colorHex = 0xFFB91C1C,
            targetGrade = "A",
            examEpochDay = today + 4L,
            submissionDaysOfWeek = listOf(1, 3, 5),
            rules = AcademicRules(
                manualTemperature = CourseTemperature.BURNING,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
                freeformNotes = "Для допуска нужны все 10 лаб. Устный бонус +2 балла за выступление.",
                dismissedSheetTaskTitles = listOf("Старое ДЗ №0"),
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.GRADED,
                    scoringMode = CourseScoringMode.NUMERIC,
                    targetThresholdScore = 85.0,
                    gradingSummary = "60% лабы и контрольные, 40% устный экзамен. Недопуск при <10 лаб.",
                ),
            ),
        )
        val sColor = Subject(
            id = "stress_color",
            name = "Дискретная математика и теория графов",
            colorHex = 0xFFB45309,
            targetGrade = "A",
            examEpochDay = today + 7L,
            submissionDaysOfWeek = listOf(2, 4),
            rules = AcademicRules(
                manualTemperature = CourseTemperature.ATTENTION,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.GRADED,
                    scoringMode = CourseScoringMode.COLOR,
                    gradingSummary = "Оценка по цветовой шкале таблицы.",
                ),
            ),
        )
        val sUnmatched = Subject(
            id = "stress_unmatched",
            name = "Теория вероятностей",
            colorHex = 0xFF7C3AED,
            targetGrade = "Зачёт",
            examEpochDay = today + 9L,
            submissionDaysOfWeek = listOf(3),
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.PASS_FAIL,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
                filterByAcademicGroup = false,
                customCohortMarker = "Поток 2",
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.PASS_FAIL,
                    scoringMode = CourseScoringMode.NUMERIC,
                    passThresholdScore = 60.0,
                ),
            ),
        )
        val sExamOnly = Subject(
            id = "stress_exam_only",
            name = "Философия науки",
            colorHex = 0xFF2563EB,
            targetGrade = "B",
            examEpochDay = today + 12L,
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.GRADED,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.GRADED,
                    scoringMode = CourseScoringMode.EXAM_ONLY,
                    gradingSummary = "Оценка ставится целиком на устном экзамене.",
                ),
            ),
        )
        val sRelaxed = Subject(
            id = "stress_relaxed",
            name = "Иностранный язык (B2)",
            colorHex = 0xFF0F766E,
            targetGrade = "Зачёт",
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.PASS_FAIL,
                lifecycleStatus = CourseLifecycleStatus.RELAXED,
                manualTemperature = CourseTemperature.CALM,
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.PASS_FAIL,
                    scoringMode = CourseScoringMode.NUMERIC,
                    passThresholdScore = 60.0,
                ),
            ),
        )
        val sDone = Subject(
            id = "stress_done",
            name = "История информатики",
            colorHex = 0xFF059669,
            targetGrade = "A",
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.GRADED,
                lifecycleStatus = CourseLifecycleStatus.COMPLETED,
                finalResultLabel = "Отлично",
            ),
        )
        listOf(sLong, sColor, sUnmatched, sExamOnly, sRelaxed, sDone).forEach { subjectRepo.upsertSubject(it) }

        val mapping = SheetSchemaMapping(
            headerRowCount = 2,
            dataStartRow = 2,
            nameColumnIndex = 0,
            groupColumnIndex = 1,
            totalScoreColumnIndex = 4,
            gradeColumnIndex = 5,
            generatedBy = "AI_CELL_PINNED",
            studentRowIndex = 3,
            pinnedScoreCell = SheetCellRef(tabName = "Итоги", rowIndex = 3, colIndex = 4, a1Ref = "E4", label = "Балл", role = PinnedCellRole.TOTAL_SCORE),
            pinnedGradeCell = SheetCellRef(tabName = "Итоги", rowIndex = 3, colIndex = 5, a1Ref = "F4", label = "Оценка", role = PinnedCellRole.GRADE),
        )
        val seedJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val srcSheet = DataSource(
            id = "stress_src_sheet",
            subjectId = sLong.id,
            title = "Ведомость с длинным названием потока (Осень)",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/sheet-stress",
            selectedTab = "Итоги",
            availableTabs = listOf("Осень", "Практики", "Итоги"),
            schemaMappingJson = seedJson.encodeToString(mapping),
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 1_200_000L,
        )
        val srcPdf = DataSource(
            id = "stress_src_pdf",
            subjectId = sLong.id,
            title = "Конспект_лекций_численные_методы.pdf",
            type = SourceType.LOCAL_PDF,
            location = "content://example.invalid/pdf",
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 86_400_000L,
        )
        val srcErr = DataSource(
            id = "stress_src_err",
            subjectId = sLong.id,
            title = "Портал кафедры",
            type = SourceType.WEB_PAGE,
            location = "https://example.invalid/portal",
            syncStatus = SyncStatus.ERROR,
            lastError = "Сервер вернул 403 Forbidden — нет доступа к странице без входа",
            lastSyncedEpochMs = nowMs - 3_600_000L,
        )
        val srcColor = DataSource(
            id = "stress_src_color",
            subjectId = sColor.id,
            title = "Цветовая ведомость ДМ",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/sheet-color",
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 2_400_000L,
        )
        val srcUnmatched = DataSource(
            id = "stress_src_unmatched",
            subjectId = sUnmatched.id,
            title = "Ведомость Поток 2",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/sheet-unmatched",
            syncStatus = SyncStatus.NEEDS_SCHEMA_REVIEW,
            lastSyncedEpochMs = nowMs - 1_800_000L,
        )
        val srcNever = DataSource(
            id = "stress_src_never",
            subjectId = sLong.id,
            title = "Таблица без заголовков",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/sheet-raw",
            syncStatus = SyncStatus.NEVER_SYNCED,
        )
        val srcRelaxed = DataSource(
            id = "stress_src_relaxed",
            subjectId = sRelaxed.id,
            title = "Английский B2 баллы",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/sheet-eng",
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 7_200_000L,
        )
        listOf(srcSheet, srcPdf, srcErr, srcNever, srcColor, srcUnmatched, srcRelaxed).forEach { sourceRepo.upsertSource(it) }

        materialDigestDao.upsert(
            CanonicalMaterialIndex(
                sourceId = srcPdf.id,
                sourceTitle = srcPdf.title,
                docKind = "PDF",
                pageCount = 48,
                topics = listOf("СЛАУ", "Интерполяция", "Квадратуры"),
                compactSummary = "Подробный разбор методов Гаусса, прогонки, сплайнов и формул Симпсона. В конце каждого раздела — типовые билеты к экзамену.",
                normalizedBy = "AI",
            ).toEntity(sLong.id, "СЛАУ, интерполяция, квадратуры", nowMs - 86_400_000L),
        )

        gradeSnapshotDao.upsert(
            CanonicalGradeSummary(
                sourceId = srcSheet.id,
                sourceTitle = srcSheet.title,
                matchedStudentDisplay = "Демо Студент",
                matchedGroup = "G101",
                studentScore = 62.5,
                maxScore = 100.0,
                gradeLabel = "Удовл.",
                admissionStatus = "Нужен допуск",
                groupPeerCount = 7,
                groupMedian = 62.5,
                groupP25 = 51.0,
                groupP75 = 84.0,
                groupMax = 95.0,
                studentPercentile = 0.50f,
                studentRank = 3,
                taskComparisons = listOf(
                    CanonicalTaskComparison(taskTitle = "Лаба №3: интерполяция", studentRawValue = "", groupCompletionRate = 0.86f, isLaggingBehindGroup = true, inferredDelayWeeks = 1),
                    CanonicalTaskComparison(taskTitle = "ДЗ №4: СЛАУ", studentRawValue = "0", groupCompletionRate = 0.78f, isLaggingBehindGroup = true),
                    CanonicalTaskComparison(taskTitle = "Тест по квадратурам", studentRawValue = "пусто", groupCompletionRate = 0.71f, isLaggingBehindGroup = true, cellColorText = "Риск"),
                ),
                availableColumnHeaders = listOf("ФИО", "Группа", "Лаба 1", "Лаба 2", "Итог", "Оценка"),
                availableColumnOptions = listOf(
                    SheetColumnOption(0, "A", "ФИО", "Демо Студент"),
                    SheetColumnOption(1, "B", "Группа", "G101"),
                    SheetColumnOption(4, "E", "Итог", "62.5"),
                    SheetColumnOption(5, "F", "Оценка", "Удовл."),
                ),
                pinnedCellsSummary = "Балл: E4 · Оценка: F4",
                aiSummaryNote = "Нужно добрать 22.5 б. до цели A.",
                lastSyncedEpochMs = nowMs - 1_200_000L,
                updatedAtEpochMs = nowMs - 1_200_000L,
            ).toEntity(sLong.id),
        )
        gradeSnapshotDao.upsert(
            CanonicalGradeSummary(
                sourceId = srcColor.id,
                sourceTitle = srcColor.title,
                matchedStudentDisplay = "Демо Студент",
                matchedGroup = "G101",
                studentScore = 70.0,
                maxScore = 100.0,
                gradeLabel = "Хорошо",
                groupPeerCount = 6,
                groupMedian = 72.0,
                overallColorHex = "#FB8C00",
                overallColorScore = -0.35f,
                overallColorText = "Риск",
                usesColorBasedGrading = true,
                lastSyncedEpochMs = nowMs - 2_400_000L,
                updatedAtEpochMs = nowMs - 2_400_000L,
            ).toEntity(sColor.id),
        )
        gradeSnapshotDao.upsert(
            CanonicalGradeSummary(
                sourceId = srcUnmatched.id,
                sourceTitle = srcUnmatched.title,
                matchedStudentDisplay = "",
                matchedGroup = "Поток 2",
                groupPeerCount = 0,
                lastSyncedEpochMs = nowMs - 1_800_000L,
                updatedAtEpochMs = nowMs - 1_800_000L,
            ).toEntity(sUnmatched.id),
        )
        gradeSnapshotDao.upsert(
            CanonicalGradeSummary(
                sourceId = srcRelaxed.id,
                sourceTitle = srcRelaxed.title,
                matchedStudentDisplay = "Демо Студент",
                matchedGroup = "G101",
                studentScore = 74.0,
                maxScore = 100.0,
                gradeLabel = "Зачтено",
                groupPeerCount = 5,
                groupMedian = 70.0,
                studentPercentile = 0.65f,
                studentRank = 2,
                lastSyncedEpochMs = nowMs - 7_200_000L,
                updatedAtEpochMs = nowMs - 7_200_000L,
            ).toEntity(sRelaxed.id),
        )

        listOf(28L to 24.0, 21L to 35.0, 14L to 46.5, 7L to 55.0, 0L to 62.5).forEach { (ago, sc) ->
            gradeHistoryDao.upsert(
                GradeHistoryPoint(
                    sourceId = srcSheet.id,
                    subjectId = sLong.id,
                    epochDay = today - ago,
                    studentScore = sc,
                    maxScore = 100.0,
                    groupMedian = if (ago == 0L) 62.5 else sc + 2.0,
                    groupP25 = sc - 11.0,
                    groupP75 = sc + 18.0,
                    studentPercentile = 0.50f,
                    recordedAtEpochMs = nowMs - ago * 86_400_000L,
                ).toEntity(),
            )
        }

        // Dense tie ranking: 95(#1), 84(#2), 84(#2), 62.5(#3, Ты), 62.5(#3), 51(#4), 40(#5), null(unranked)
        groupRosterDao.upsert(
            GroupRosterSnapshot(
                sourceId = srcSheet.id,
                subjectId = sLong.id,
                sourceTitle = srcSheet.title,
                groupCode = "G101",
                maxScore = 100.0,
                meanScore = 68.4,
                medianScore = 62.5,
                p25 = 51.0,
                p75 = 84.0,
                currentUserRank = 3,
                rankedCount = 7,
                peers = listOf(
                    GroupPeerEntry(rank = 1, displayName = "Пример Альфа", anonymizedLabel = "Студент #1", isCurrentUser = false, totalScore = 95.0, gradeLabel = "Отл.", completedTasksCount = 8, totalTasksCount = 8),
                    GroupPeerEntry(rank = 2, displayName = "Пример Бета", anonymizedLabel = "Студент #2", isCurrentUser = false, totalScore = 84.0, gradeLabel = "Хор.", completedTasksCount = 7, totalTasksCount = 8),
                    GroupPeerEntry(rank = 2, displayName = "Пример Гамма", anonymizedLabel = "Студент #3", isCurrentUser = false, totalScore = 84.0, gradeLabel = "Хор.", completedTasksCount = 7, totalTasksCount = 8),
                    GroupPeerEntry(rank = 3, displayName = "Демо Студент", anonymizedLabel = "Ты", isCurrentUser = true, totalScore = 62.5, gradeLabel = "Удовл.", completedTasksCount = 5, totalTasksCount = 8),
                    GroupPeerEntry(rank = 3, displayName = "Пример Дельта", anonymizedLabel = "Студент #4", isCurrentUser = false, totalScore = 62.5, gradeLabel = "Удовл.", completedTasksCount = 5, totalTasksCount = 8),
                    GroupPeerEntry(rank = 4, displayName = "Пример Эпсилон", anonymizedLabel = "Студент #5", isCurrentUser = false, totalScore = 51.0, completedTasksCount = 4, totalTasksCount = 8),
                    GroupPeerEntry(rank = 5, displayName = "Пример Дзета", anonymizedLabel = "Студент #6", isCurrentUser = false, totalScore = 40.0, completedTasksCount = 3, totalTasksCount = 8),
                    GroupPeerEntry(rank = 0, displayName = "Пример БезБалла", anonymizedLabel = "Студент #7", isCurrentUser = false, totalScore = null),
                ),
                histogram = listOf(
                    ScoreHistogramBucket("40–55", 40.0, 56.0, 2, false),
                    ScoreHistogramBucket("56–70", 56.0, 71.0, 2, true),
                    ScoreHistogramBucket("71–85", 71.0, 86.0, 2, false),
                    ScoreHistogramBucket("86–100", 86.0, 101.0, 1, false),
                ),
                updatedAtEpochMs = nowMs,
            ).toEntity(),
        )
        groupRosterDao.upsert(
            GroupRosterSnapshot(
                sourceId = srcColor.id,
                subjectId = sColor.id,
                sourceTitle = srcColor.title,
                groupCode = "G101",
                maxScore = 100.0,
                meanScore = 72.0,
                medianScore = 72.0,
                currentUserRank = 2,
                rankedCount = 5,
                peers = listOf(
                    GroupPeerEntry(rank = 1, displayName = "Пример Альфа", anonymizedLabel = "Студент #1", isCurrentUser = false, totalScore = 90.0),
                    GroupPeerEntry(rank = 2, displayName = "Демо Студент", anonymizedLabel = "Ты", isCurrentUser = true, totalScore = 70.0),
                    GroupPeerEntry(rank = 2, displayName = "Пример Бета", anonymizedLabel = "Студент #2", isCurrentUser = false, totalScore = 70.0),
                    GroupPeerEntry(rank = 3, displayName = "Пример Гамма", anonymizedLabel = "Студент #3", isCurrentUser = false, totalScore = 60.0),
                    GroupPeerEntry(rank = 4, displayName = "Пример Дельта", anonymizedLabel = "Студент #4", isCurrentUser = false, totalScore = 50.0),
                ),
                updatedAtEpochMs = nowMs,
            ).toEntity(),
        )

        subjectRepo.upsertMetric(
            SubjectMetric(
                id = "stress_m_labs",
                subjectId = sLong.id,
                title = "Лабораторные работы",
                currentNumeric = 4.0,
                manualAdjustment = 2.0,
                targetNumeric = 10.0,
                unit = "шт.",
                isHardBarrier = true,
                deadlineEpochDay = today + 10L,
                maxWeeklyRate = 2.0,
                linkedSourceId = srcSheet.id,
                updatedAtEpochMs = nowMs,
            ),
        )
        subjectRepo.upsertMetric(
            SubjectMetric(
                id = "stress_m_bonus",
                subjectId = sLong.id,
                title = "Бонусные задачи",
                currentNumeric = 5.0,
                targetNumeric = 5.0,
                unit = "б.",
                updatedAtEpochMs = nowMs,
            ),
        )
        metricHistoryDao.upsert(MetricHistoryPoint("stress_m_labs", today - 14L, 4.0, nowMs - 14L * 86_400_000L).toEntity())
        metricHistoryDao.upsert(MetricHistoryPoint("stress_m_labs", today, 6.0, nowMs).toEntity())

        subjectRepo.upsertChecklistItems(
            listOf(
                StudyChecklistItem(id = "stress_t1", subjectId = sLong.id, title = "Лаба №3: интерполяция сплайнами", kind = TaskKind.LAB, dueEpochDay = today - 2L, hasLatePenalty = true),
                StudyChecklistItem(id = "stress_t2", subjectId = sLong.id, title = "ДЗ №4: решение СЛАУ", kind = TaskKind.HOMEWORK, dueEpochDay = today),
                StudyChecklistItem(id = "stress_t3", subjectId = sLong.id, title = "Защита лабораторной №5", kind = TaskKind.LAB, dueEpochDay = today + 1L, hasLatePenalty = true),
                StudyChecklistItem(id = "stress_t4", subjectId = sLong.id, title = "Повторить билеты к экзамену", kind = TaskKind.EXAM_QUESTION, dueEpochDay = today + 5L),
                StudyChecklistItem(id = "stress_t5", subjectId = sLong.id, title = "Лаба №2: метод Гаусса", kind = TaskKind.LAB, dueEpochDay = today - 1L, status = TaskStatus.DONE),
                StudyChecklistItem(id = "stress_t6", subjectId = sColor.id, title = "Контрольная по графам", kind = TaskKind.TEST, dueEpochDay = today + 1L, hasLatePenalty = true),
                StudyChecklistItem(id = "stress_t7", subjectId = sColor.id, title = "Защита ДЗ по комбинаторике", kind = TaskKind.HOMEWORK, dueEpochDay = today + 1L),
                StudyChecklistItem(id = "stress_t8", subjectId = sUnmatched.id, title = "Тест: условная вероятность", kind = TaskKind.TEST, dueEpochDay = today + 1L),
                StudyChecklistItem(id = "stress_t9", subjectId = sUnmatched.id, title = "Разбор задач с семинара", kind = TaskKind.HOMEWORK, dueEpochDay = today + 1L),
                StudyChecklistItem(id = "stress_t10", subjectId = sExamOnly.id, title = "Подготовить 10 вопросов билетов", kind = TaskKind.EXAM_QUESTION, dueEpochDay = today + 11L),
            ),
        )

        listOf(
            SubjectMemoryEntry(id = "stress_mem_1", subjectId = sLong.id, category = MemoryCategory.COURSE_RULE, topicKey = "admission", title = "Жёсткий допуск к экзамену", detail = "Без 10 сданных лаб допуск не ставят.", observedAtEpochMs = nowMs - 86_400_000L, pinned = true),
            SubjectMemoryEntry(id = "stress_mem_2", subjectId = sLong.id, category = MemoryCategory.LIVE_STATUS, topicKey = "consult", title = "Консультация перенесена на пятницу", detail = "Аудитория 312, 18:00.", observedAtEpochMs = nowMs - 3_600_000L),
            SubjectMemoryEntry(id = "stress_mem_3", subjectId = sLong.id, category = MemoryCategory.LIVE_STATUS, topicKey = "old_note", title = "Уточнение по ДЗ №2", detail = "Старый комментарий по формату PDF.", observedAtEpochMs = nowMs - 15L * 86_400_000L),
            SubjectMemoryEntry(id = "stress_mem_4", subjectId = sLong.id, category = MemoryCategory.RESULT_OVERRIDE, topicKey = "expired_kr", title = "КР-1 уже прошла", detail = "Оценки выложили в таблицу.", observedAtEpochMs = nowMs - 20L * 86_400_000L, validUntilEpochDay = today - 3L),
            SubjectMemoryEntry(id = "stress_gen_1", subjectId = null, category = MemoryCategory.REFERENCE, topicKey = "schedule_ref", title = "График сессии", detail = "Консультации за день до экзамена в 15:00.", observedAtEpochMs = nowMs, pinned = true),
            SubjectMemoryEntry(id = "stress_gen_2", subjectId = null, category = MemoryCategory.LIVE_STATUS, topicKey = "office_hours", title = "Деканат работает до 17:00", detail = "В пятницу — сокращённый день.", observedAtEpochMs = nowMs - 86_400_000L),
            SubjectMemoryEntry(id = "stress_gen_3", subjectId = null, category = MemoryCategory.LIVE_STATUS, topicKey = "old_reg", title = "Запись на факультатив закрыта", detail = "Срок прошёл в начале месяца.", observedAtEpochMs = nowMs - 25L * 86_400_000L, validUntilEpochDay = today - 2L),
        ).forEach { subjectMemoryDao.upsert(it.toEntity()) }

        changeEventDao.insertAll(
            listOf(
                ChangeEvent(id = "stress_ev_1", subjectId = sLong.id, subjectName = sLong.name, sourceType = ChangeEventSource.SHEET_SYNC, eventKind = ChangeEventKind.SCORE_CHANGED, title = "Обновлён балл: 55 → 62.5", detail = "+7.5 б. · место #3 из 7", deltaNumeric = 7.5, timestampEpochMs = nowMs - 900_000L),
                ChangeEvent(id = "stress_ev_2", subjectId = sColor.id, subjectName = sColor.name, sourceType = ChangeEventSource.TELEGRAM_AUTO, eventKind = ChangeEventKind.DEADLINE_ADDED, title = "Новый дедлайн из Telegram", detail = "Контрольная по графам завтра", timestampEpochMs = nowMs - 3_600_000L),
                ChangeEvent(id = "stress_ev_3", subjectId = sLong.id, subjectName = sLong.name, sourceType = ChangeEventSource.INBOX_APPLY, eventKind = ChangeEventKind.MEMORY_UPDATED, title = "Обновлены правила допуска", detail = "Добавлено условие про 10 лаб", timestampEpochMs = nowMs - 7_200_000L),
                ChangeEvent(id = "stress_ev_4", subjectId = sDone.id, subjectName = sDone.name, sourceType = ChangeEventSource.MANUAL, eventKind = ChangeEventKind.SUBJECT_COMPLETED, title = "Курс завершён", detail = "История информатики — Отлично", timestampEpochMs = nowMs - 14_400_000L),
                ChangeEvent(id = "stress_ev_5", subjectId = null, subjectName = "", sourceType = ChangeEventSource.TELEGRAM_AUTO, eventKind = ChangeEventKind.MEMORY_UPDATED, title = "Обновлён график сессии", detail = "Консультации за день до экзамена в 15:00", timestampEpochMs = nowMs - 18_000_000L),
            ).map { it.toEntity() },
        )

        diagnosticLogDao.insert(
            DiagnosticLogEntry(
                id = "stress_log_1",
                timestampEpochMs = nowMs - 600_000L,
                level = DiagnosticLevel.ERROR,
                tag = "WebParser",
                message = "Портал кафедры вернул 403 Forbidden",
                details = "URL: https://example.invalid/portal",
            ).toEntity(),
        )
        diagnosticLogDao.insert(
            DiagnosticLogEntry(
                id = "stress_log_2",
                timestampEpochMs = nowMs - 1_200_000L,
                level = DiagnosticLevel.INFO,
                tag = "SheetSync",
                message = "Ведомость обновлена (7 чел., плотный ранг #3)",
            ).toEntity(),
        )

        planRepo.savePlan(
            plan = AiStudyPlan(
                id = "stress_plan_1",
                generatedAtEpochMs = nowMs - 600_000L,
                providerId = "DEMO",
                modelId = "demo-preview",
                dossierHash = "stress_hash",
                executiveSummary = "Плотный день завтра (5 сдач). Главный риск — просроченная лаба №3 и допуск по вычмату.",
                allocations = listOf(
                    SubjectAllocation(subjectName = sLong.name, sharePercent = 50, weeklyHours = 8f, priorityRank = 1, statusNote = "Просрочена лаба №3, до допуска 4 шт.", temperature = CourseTemperature.BURNING.name),
                    SubjectAllocation(subjectName = sColor.name, sharePercent = 30, weeklyHours = 4f, priorityRank = 2, statusNote = "КР по графам завтра.", temperature = CourseTemperature.ATTENTION.name),
                    SubjectAllocation(subjectName = sUnmatched.name, sharePercent = 20, weeklyHours = 2f, priorityRank = 3, statusNote = "Проверь колонки таблицы.", temperature = CourseTemperature.ATTENTION.name),
                ),
                prioritizedTasks = listOf(
                    PlannedAction(subjectName = sLong.name, taskTitle = "Сдать лабу №3 (интерполяция сплайнами)", effort = "L", estimatedHours = 3f, priority = "CRITICAL", rationale = "Просрочка со штрафом.", dueHint = "срочно"),
                    PlannedAction(subjectName = sLong.name, taskTitle = "Доделать ДЗ №4 (СЛАУ)", effort = "M", estimatedHours = 2f, priority = "CRITICAL", rationale = "Срок сегодня.", dueHint = "сегодня"),
                    PlannedAction(subjectName = sColor.name, taskTitle = "Повторить графы к контрольной", effort = "M", estimatedHours = 2f, priority = "HIGH", rationale = "КР завтра со штрафом.", dueHint = "завтра"),
                    PlannedAction(subjectName = sUnmatched.name, taskTitle = "Тест по условной вероятности", effort = "S", estimatedHours = 1f, priority = "HIGH", rationale = "Завтра на паре.", dueHint = "завтра"),
                    PlannedAction(subjectName = sExamOnly.name, taskTitle = "Набросать конспект первых 5 билетов", effort = "S", estimatedHours = 1f, priority = "MEDIUM", rationale = "Экзамен через 12 дн.", dueHint = "через 11 д."),
                ),
                tacticalAdvice = listOf(
                    "Закрой лабу №3 первой — без неё горит допуск.",
                    "По английскому зачёт уже набран, не трать время.",
                ),
            ),
            usage = TokenUsageRecord(
                id = "stress_usage_1",
                timestampEpochMs = nowMs - 600_000L,
                providerId = "DEMO",
                modelId = "demo-preview",
                operation = "PLAN",
                promptTokens = 1420,
                cachedPromptTokens = 400,
                completionTokens = 380,
                estimatedCostUsd = 0.0012,
            ),
        )
    }

    /** Strictly DEBUG-only: all courses completed, NO AI plan, NO change events, NO diagnostic logs. */
    suspend fun seedAllDone() {
        if (!BuildConfig.DEBUG) return
        clearExistingEntities()
        val today = DateTimeUtils.currentEpochDay()
        profileRepo.saveProfile(
            StudentProfile(
                fullName = "Демо Студент",
                groupCode = "G101",
                termEndEpochDay = today + 10L,
                onboardingCompleted = true,
                anonymizeCloudPrompts = true,
            ),
        )
        listOf(
            Subject(
                id = "done_1",
                name = "История информатики",
                colorHex = 0xFF059669,
                targetGrade = "A",
                rules = AcademicRules(
                    assessmentFormat = AssessmentFormat.GRADED,
                    lifecycleStatus = CourseLifecycleStatus.COMPLETED,
                    finalResultLabel = "Отлично",
                ),
            ),
            Subject(
                id = "done_2",
                name = "Правоведение",
                colorHex = 0xFF0F766E,
                targetGrade = "Зачёт",
                rules = AcademicRules(
                    assessmentFormat = AssessmentFormat.PASS_FAIL,
                    lifecycleStatus = CourseLifecycleStatus.COMPLETED,
                    finalResultLabel = "Зачтено",
                ),
            ),
        ).forEach { subjectRepo.upsertSubject(it) }
    }

    /**
     * Strictly DEBUG-only: calm active courses with NO AI plan and NO group rosters.
     * Exercises: "Всё спокойно" + "Собрать", "зачёт набран", ExamOnly pass-fail without date,
     * completely empty course (0 sources), and Group Overview empty-rosters prompt.
     */
    suspend fun seedCalmNoPlan() {
        if (!BuildConfig.DEBUG) return
        clearExistingEntities()
        val nowMs = System.currentTimeMillis()
        val today = DateTimeUtils.currentEpochDay()
        profileRepo.saveProfile(
            StudentProfile(
                fullName = "Демо Студент",
                groupCode = "G101",
                termEndEpochDay = today + 20L,
                onboardingCompleted = true,
                anonymizeCloudPrompts = true,
            ),
        )
        val sPassCleared = Subject(
            id = "calm_pass",
            name = "Английский язык",
            colorHex = 0xFF0F766E,
            targetGrade = "Зачёт",
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.PASS_FAIL,
                lifecycleStatus = CourseLifecycleStatus.RELAXED,
                manualTemperature = CourseTemperature.CALM,
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.PASS_FAIL,
                    scoringMode = CourseScoringMode.NUMERIC,
                    passThresholdScore = 60.0,
                ),
            ),
        )
        val sExamPassNoDate = Subject(
            id = "calm_exam_nodate",
            name = "Этика ИИ",
            colorHex = 0xFF2563EB,
            targetGrade = "Зачёт",
            examEpochDay = null,
            rules = AcademicRules(
                assessmentFormat = AssessmentFormat.PASS_FAIL,
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
                manualTemperature = CourseTemperature.CALM,
                blueprint = CourseBlueprint(
                    generatedBy = "AI",
                    assessmentFormat = AssessmentFormat.PASS_FAIL,
                    scoringMode = CourseScoringMode.EXAM_ONLY,
                    gradingSummary = "Устный зачёт в конце семестра.",
                ),
            ),
        )
        val sEmpty = Subject(
            id = "calm_empty",
            name = "Пустой курс без источников",
            colorHex = 0xFF6B7280,
            targetGrade = "B",
            rules = AcademicRules(
                lifecycleStatus = CourseLifecycleStatus.ACTIVE,
                manualTemperature = CourseTemperature.CALM,
            ),
        )
        listOf(sPassCleared, sExamPassNoDate, sEmpty).forEach { subjectRepo.upsertSubject(it) }
        val src = DataSource(
            id = "calm_src_pass",
            subjectId = sPassCleared.id,
            title = "Баллы за семестр",
            type = SourceType.GOOGLE_SHEET_GRADES,
            location = "https://example.invalid/calm-eng",
            syncStatus = SyncStatus.SYNCED,
            lastSyncedEpochMs = nowMs - 3_600_000L,
        )
        sourceRepo.upsertSource(src)
        gradeSnapshotDao.upsert(
            CanonicalGradeSummary(
                sourceId = src.id,
                sourceTitle = src.title,
                matchedStudentDisplay = "Демо Студент",
                matchedGroup = "G101",
                studentScore = 74.0,
                maxScore = 100.0,
                gradeLabel = "Зачтено",
                groupPeerCount = 0,
                lastSyncedEpochMs = nowMs - 3_600_000L,
                updatedAtEpochMs = nowMs - 3_600_000L,
            ).toEntity(sPassCleared.id),
        )
    }

    /** Strictly DEBUG-only: max stress dataset with term already ended (session mode). */
    suspend fun seedSessionMode() {
        if (!BuildConfig.DEBUG) return
        seedMaxStressData(termEndOffsetDays = -2L)
    }

    /** Strictly DEBUG-only: onboarding complete, 0 subjects, 0 events, 0 logs. */
    suspend fun seedEmptyHome() {
        if (!BuildConfig.DEBUG) return
        clearExistingEntities()
        profileRepo.saveProfile(
            StudentProfile(
                fullName = "",
                groupCode = "",
                onboardingCompleted = true,
            ),
        )
    }
}
