package io.github.deedtm.omniterm.data.local.db

import io.github.deedtm.omniterm.domain.model.AcademicRules
import io.github.deedtm.omniterm.domain.model.AiStudyPlan
import io.github.deedtm.omniterm.domain.model.CanonicalGradeSummary
import io.github.deedtm.omniterm.domain.model.CanonicalMaterialIndex
import io.github.deedtm.omniterm.domain.model.DataSource
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.MetricHistoryPoint
import io.github.deedtm.omniterm.domain.model.SourceType
import io.github.deedtm.omniterm.domain.model.StudyChecklistItem
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.SubjectMetric
import io.github.deedtm.omniterm.domain.model.SyncStatus
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.model.TokenUsageRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val dataJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
}

fun SubjectEntity.toDomain(): Subject = Subject(
    id = id,
    name = name,
    colorHex = colorHex,
    targetGrade = targetGrade,
    examEpochDay = examEpochDay,
    weeklyClassHours = weeklyClassHours,
    submissionDaysOfWeek = runCatching { dataJson.decodeFromString<List<Int>>(submissionDaysJson) }.getOrDefault(emptyList()),
    rules = runCatching { dataJson.decodeFromString<AcademicRules>(rulesJson) }.getOrDefault(AcademicRules()),
    archived = archived,
)

fun Subject.toEntity(): SubjectEntity = SubjectEntity(
    id = id,
    name = name,
    colorHex = colorHex,
    targetGrade = targetGrade,
    examEpochDay = examEpochDay,
    weeklyClassHours = weeklyClassHours,
    submissionDaysJson = dataJson.encodeToString(submissionDaysOfWeek),
    rulesJson = dataJson.encodeToString(rules),
    archived = archived,
)

fun DataSourceEntity.toDomain(): DataSource = DataSource(
    id = id,
    subjectId = subjectId,
    title = title,
    type = runCatching { SourceType.valueOf(type) }.getOrDefault(SourceType.WEB_PAGE),
    location = location,
    selectedTab = selectedTab,
    availableTabs = runCatching { dataJson.decodeFromString<List<String>>(availableTabsJson) }.getOrDefault(emptyList()),
    contentHash = contentHash,
    headerFingerprint = headerFingerprint,
    schemaMappingJson = schemaMappingJson,
    lastSyncedEpochMs = lastSyncedEpochMs,
    syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.NEVER_SYNCED),
    lastError = lastError,
)

fun DataSource.toEntity(): DataSourceEntity = DataSourceEntity(
    id = id,
    subjectId = subjectId,
    title = title,
    type = type.name,
    location = location,
    selectedTab = selectedTab,
    availableTabsJson = dataJson.encodeToString(availableTabs),
    contentHash = contentHash,
    headerFingerprint = headerFingerprint,
    schemaMappingJson = schemaMappingJson,
    lastSyncedEpochMs = lastSyncedEpochMs,
    syncStatus = syncStatus.name,
    lastError = lastError,
)

fun GradeSnapshotEntity.toDomain(): CanonicalGradeSummary? =
    runCatching { dataJson.decodeFromString<CanonicalGradeSummary>(summaryJson) }.getOrNull()

fun CanonicalGradeSummary.toEntity(subjectId: String): GradeSnapshotEntity = GradeSnapshotEntity(
    sourceId = sourceId,
    subjectId = subjectId,
    summaryJson = dataJson.encodeToString(this),
    updatedAtEpochMs = updatedAtEpochMs,
)

fun MaterialDigestEntity.toDomain(): CanonicalMaterialIndex? =
    runCatching { dataJson.decodeFromString<CanonicalMaterialIndex>(materialIndexJson) }.getOrNull()

fun CanonicalMaterialIndex.toEntity(
    subjectId: String,
    compactTextCache: String,
    updatedAtEpochMs: Long,
): MaterialDigestEntity = MaterialDigestEntity(
    sourceId = sourceId,
    subjectId = subjectId,
    materialIndexJson = dataJson.encodeToString(this),
    compactTextCache = compactTextCache,
    updatedAtEpochMs = updatedAtEpochMs,
)

fun ChecklistItemEntity.toDomain(): StudyChecklistItem = StudyChecklistItem(
    id = id,
    subjectId = subjectId,
    sourceId = sourceId,
    title = title,
    kind = runCatching { TaskKind.valueOf(kind) }.getOrDefault(TaskKind.OTHER),
    dueEpochDay = dueEpochDay,
    hasLatePenalty = hasLatePenalty,
    maxLateWeeks = maxLateWeeks,
    status = runCatching { TaskStatus.valueOf(status) }.getOrDefault(TaskStatus.TODO),
    sortOrder = sortOrder,
)

fun StudyChecklistItem.toEntity(): ChecklistItemEntity = ChecklistItemEntity(
    id = id,
    subjectId = subjectId,
    sourceId = sourceId,
    title = title,
    kind = kind.name,
    dueEpochDay = dueEpochDay,
    hasLatePenalty = hasLatePenalty,
    maxLateWeeks = maxLateWeeks,
    status = status.name,
    sortOrder = sortOrder,
)

fun SubjectMetricEntity.toDomain(): SubjectMetric = SubjectMetric(
    id = id,
    subjectId = subjectId,
    title = title,
    currentNumeric = currentNumeric,
    manualAdjustment = manualAdjustment,
    targetNumeric = targetNumeric,
    maxNumeric = maxNumeric,
    currentText = currentText,
    unit = unit,
    isHardBarrier = isHardBarrier,
    deadlineEpochDay = deadlineEpochDay,
    maxWeeklyRate = maxWeeklyRate,
    linkedSourceId = linkedSourceId,
    linkedColumnHeader = linkedColumnHeader,
    updatedAtEpochMs = updatedAtEpochMs,
)

fun SubjectMetric.toEntity(): SubjectMetricEntity = SubjectMetricEntity(
    id = id,
    subjectId = subjectId,
    title = title,
    currentNumeric = currentNumeric,
    manualAdjustment = manualAdjustment,
    targetNumeric = targetNumeric,
    maxNumeric = maxNumeric,
    currentText = currentText,
    unit = unit,
    isHardBarrier = isHardBarrier,
    deadlineEpochDay = deadlineEpochDay,
    maxWeeklyRate = maxWeeklyRate,
    linkedSourceId = linkedSourceId,
    linkedColumnHeader = linkedColumnHeader,
    updatedAtEpochMs = updatedAtEpochMs,
)

fun MetricHistoryEntity.toDomain(): MetricHistoryPoint = MetricHistoryPoint(
    metricId = metricId,
    epochDay = epochDay,
    effectiveNumeric = effectiveNumeric,
    recordedAtEpochMs = recordedAtEpochMs,
)

fun MetricHistoryPoint.toEntity(): MetricHistoryEntity = MetricHistoryEntity(
    metricId = metricId,
    epochDay = epochDay,
    effectiveNumeric = effectiveNumeric,
    recordedAtEpochMs = recordedAtEpochMs,
)

fun DiagnosticLogEntity.toDomain(): DiagnosticLogEntry = DiagnosticLogEntry(
    id = id,
    timestampEpochMs = timestampEpochMs,
    level = runCatching { DiagnosticLevel.valueOf(level) }.getOrDefault(DiagnosticLevel.INFO),
    tag = tag,
    message = message,
    details = details,
)

fun DiagnosticLogEntry.toEntity(): DiagnosticLogEntity = DiagnosticLogEntity(
    id = id,
    timestampEpochMs = timestampEpochMs,
    level = level.name,
    tag = tag,
    message = message,
    details = details,
)

fun AiStudyPlanEntity.toDomain(): AiStudyPlan? =
    runCatching { dataJson.decodeFromString<AiStudyPlan>(planJson) }.getOrNull()

fun AiStudyPlan.toEntity(): AiStudyPlanEntity = AiStudyPlanEntity(
    id = id,
    generatedAtEpochMs = generatedAtEpochMs,
    providerId = providerId,
    modelId = modelId,
    dossierHash = dossierHash,
    planJson = dataJson.encodeToString(this),
)

fun TokenUsageEntity.toDomain(): TokenUsageRecord = TokenUsageRecord(
    id = id,
    timestampEpochMs = timestampEpochMs,
    providerId = providerId,
    modelId = modelId,
    operation = operation,
    promptTokens = promptTokens,
    cachedPromptTokens = cachedPromptTokens,
    completionTokens = completionTokens,
    estimatedCostUsd = estimatedCostUsd,
)

fun TokenUsageRecord.toEntity(): TokenUsageEntity = TokenUsageEntity(
    id = id,
    timestampEpochMs = timestampEpochMs,
    providerId = providerId,
    modelId = modelId,
    operation = operation,
    promptTokens = promptTokens,
    cachedPromptTokens = cachedPromptTokens,
    completionTokens = completionTokens,
    estimatedCostUsd = estimatedCostUsd,
)

fun StudyInfoNoteEntity.toDomain(): io.github.deedtm.omniterm.domain.model.StudyInfoNote =
    io.github.deedtm.omniterm.domain.model.StudyInfoNote(
        id = id,
        subjectId = subjectId,
        category = runCatching {
            io.github.deedtm.omniterm.domain.model.StudyInfoCategory.valueOf(category)
        }.getOrDefault(io.github.deedtm.omniterm.domain.model.StudyInfoCategory.ANNOUNCEMENT),
        title = title,
        content = content,
        sourceLabel = sourceLabel,
        pinned = pinned,
        createdAtEpochMs = createdAtEpochMs,
    )

fun io.github.deedtm.omniterm.domain.model.StudyInfoNote.toEntity(): StudyInfoNoteEntity = StudyInfoNoteEntity(
    id = id,
    subjectId = subjectId,
    category = category.name,
    title = title,
    content = content,
    sourceLabel = sourceLabel,
    pinned = pinned,
    createdAtEpochMs = createdAtEpochMs,
)

fun SubjectMemoryEntity.toDomain(): io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry =
    io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry(
        id = id,
        subjectId = subjectId,
        category = runCatching {
            io.github.deedtm.omniterm.domain.model.MemoryCategory.valueOf(category)
        }.getOrDefault(io.github.deedtm.omniterm.domain.model.MemoryCategory.LIVE_STATUS),
        topicKey = topicKey,
        title = title,
        detail = detail,
        sourceLabel = sourceLabel,
        status = runCatching {
            io.github.deedtm.omniterm.domain.model.MemoryStatus.valueOf(status)
        }.getOrDefault(io.github.deedtm.omniterm.domain.model.MemoryStatus.ACTIVE),
        supersededById = supersededById,
        observedAtEpochMs = observedAtEpochMs,
        validUntilEpochDay = validUntilEpochDay,
        pinned = pinned,
    )

fun io.github.deedtm.omniterm.domain.model.SubjectMemoryEntry.toEntity(): SubjectMemoryEntity =
    SubjectMemoryEntity(
        id = id,
        subjectId = subjectId,
        category = category.name,
        topicKey = topicKey,
        title = title,
        detail = detail,
        sourceLabel = sourceLabel,
        status = status.name,
        supersededById = supersededById,
        observedAtEpochMs = observedAtEpochMs,
        validUntilEpochDay = validUntilEpochDay,
        pinned = pinned,
    )

fun ChangeEventEntity.toDomain(): io.github.deedtm.omniterm.domain.model.ChangeEvent =
    io.github.deedtm.omniterm.domain.model.ChangeEvent(
        id = id,
        subjectId = subjectId,
        subjectName = subjectName,
        sourceType = runCatching {
            io.github.deedtm.omniterm.domain.model.ChangeEventSource.valueOf(sourceType)
        }.getOrDefault(io.github.deedtm.omniterm.domain.model.ChangeEventSource.SHEET_SYNC),
        eventKind = runCatching {
            io.github.deedtm.omniterm.domain.model.ChangeEventKind.valueOf(eventKind)
        }.getOrDefault(io.github.deedtm.omniterm.domain.model.ChangeEventKind.MEMORY_UPDATED),
        title = title,
        detail = detail,
        deltaNumeric = deltaNumeric,
        timestampEpochMs = timestampEpochMs,
        isRead = isRead,
    )

fun io.github.deedtm.omniterm.domain.model.ChangeEvent.toEntity(): ChangeEventEntity =
    ChangeEventEntity(
        id = id,
        subjectId = subjectId,
        subjectName = subjectName,
        sourceType = sourceType.name,
        eventKind = eventKind.name,
        title = title,
        detail = detail,
        deltaNumeric = deltaNumeric,
        timestampEpochMs = timestampEpochMs,
        isRead = isRead,
    )

fun GradeHistoryEntity.toDomain(): io.github.deedtm.omniterm.domain.model.GradeHistoryPoint =
    io.github.deedtm.omniterm.domain.model.GradeHistoryPoint(
        sourceId = sourceId,
        subjectId = subjectId,
        epochDay = epochDay,
        studentScore = studentScore,
        maxScore = maxScore,
        groupMedian = groupMedian,
        groupP25 = groupP25,
        groupP75 = groupP75,
        studentPercentile = studentPercentile,
        gradeLabel = gradeLabel,
        recordedAtEpochMs = recordedAtEpochMs,
    )

fun io.github.deedtm.omniterm.domain.model.GradeHistoryPoint.toEntity(): GradeHistoryEntity =
    GradeHistoryEntity(
        sourceId = sourceId,
        subjectId = subjectId,
        epochDay = epochDay,
        studentScore = studentScore,
        maxScore = maxScore,
        groupMedian = groupMedian,
        groupP25 = groupP25,
        groupP75 = groupP75,
        studentPercentile = studentPercentile,
        gradeLabel = gradeLabel,
        recordedAtEpochMs = recordedAtEpochMs,
    )

fun GroupRosterEntity.toDomain(): io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot? =
    runCatching {
        dataJson.decodeFromString<io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot>(rosterJson)
    }.getOrNull()

fun io.github.deedtm.omniterm.domain.model.GroupRosterSnapshot.toEntity(): GroupRosterEntity =
    GroupRosterEntity(
        sourceId = sourceId,
        subjectId = subjectId,
        rosterJson = dataJson.encodeToString(this),
        updatedAtEpochMs = updatedAtEpochMs,
    )
