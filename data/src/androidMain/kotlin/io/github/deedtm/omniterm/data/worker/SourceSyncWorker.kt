package io.github.deedtm.omniterm.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.local.db.ChecklistDao
import io.github.deedtm.omniterm.data.local.db.SubjectDao
import io.github.deedtm.omniterm.data.local.db.toDomain
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.TaskKind
import io.github.deedtm.omniterm.domain.model.TaskStatus
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.github.deedtm.omniterm.domain.usecase.SyncAllSourcesUseCase
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Quiet background worker:
 * 1) Refreshes Google Sheets / web sources (0 LLM tokens)
 * 2) Runs 0-token Telegram folder pre-filter & applies new study updates if found
 * 3) Sends deduplicated, helpful reminders for upcoming tests/deadlines and post-deadline inbox check-ins.
 */
class SourceSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
    private val syncAllSources: SyncAllSourcesUseCase,
    private val telegramRepository: TelegramRepository,
    private val subjectDao: SubjectDao,
    private val checklistDao: ChecklistDao,
    private val preferencesStore: PreferencesStore,
    private val notificationHelper: StudyNotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val llmCfg = preferencesStore.observeLlmConfig().first()
        val report = if (llmCfg.autoBackgroundSheetSync) {
            syncAllSources(
                subjectId = null,
                allowLlmNormalization = false,
                allowAiSheetEvaluation = false,
            )
        } else {
            null
        }

        if (llmCfg.notificationsEnabled && notificationHelper.canPost()) {
            val notifiedKeys = preferencesStore.getNotifiedKeys()
            val newlyNotified = mutableListOf<String>()
            val todayEpochDay = LocalDate.now().toEpochDay()

            if (llmCfg.autoBackgroundSheetSync && llmCfg.telegramDigestNotificationsEnabled && !llmCfg.activeProvider.isLocal) {
                val tgCfg = preferencesStore.observeTelegramConfig().first()
                if (tgCfg.apiId > 0 && (tgCfg.selectedFolderId != null || tgCfg.selectedFolderTitle.isNotBlank())) {
                    val tgRes = try {
                        telegramRepository.syncSelectedFolder(resetWatermarks = false)
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                    if (tgRes is AppResult.Success && tgRes.value.autoAppliedCount > 0) {
                        val r = tgRes.value
                        val summary = r.parseResult?.summary?.takeIf { it.isNotBlank() }
                            ?: "Применено обновлений: ${r.autoAppliedCount}"
                        notificationHelper.postDigest(
                            title = "OmniTerm · Новости из «${r.folderTitle}»",
                            body = summary,
                            notificationId = 1001,
                        )
                    }
                }
            }

            if (llmCfg.deadlineRemindersEnabled) {
                val subjectsById = subjectDao.getActiveSubjects()
                    .map { it.toDomain() }
                    .filter { !it.isCompleted }
                    .associateBy { it.id }
                val activeTasks = checklistDao.observeAll().first()
                    .map { it.toDomain() }
                    .filter { it.status != TaskStatus.DONE && it.dueEpochDay != null && it.subjectId in subjectsById }

                val upcoming = activeTasks.firstOrNull { item ->
                    val diff = (item.dueEpochDay ?: return@firstOrNull false) - todayEpochDay
                    diff in 0L..2L
                }
                if (upcoming != null) {
                    val key = "up_${upcoming.id}_$todayEpochDay"
                    if (key !in notifiedKeys) {
                        val subjName = subjectsById[upcoming.subjectId]?.name ?: "Курс"
                        val diff = (upcoming.dueEpochDay ?: todayEpochDay) - todayEpochDay
                        val whenWord = when (diff) {
                            0L -> "сегодня"
                            1L -> "завтра"
                            else -> "через $diff дн."
                        }
                        val verb = when (upcoming.kind) {
                            TaskKind.TEST, TaskKind.EXAM_QUESTION -> "Пора готовиться!"
                            else -> "Не забудь закрыть вовремя."
                        }
                        notificationHelper.postReminder(
                            title = "Скоро: $subjName ($whenWord)",
                            body = "${upcoming.title} — $verb",
                            openInbox = false,
                            notificationId = 2001,
                        )
                        newlyNotified.add(key)
                    }
                }

                val soonExam = subjectsById.values.firstOrNull { subj ->
                    val diff = (subj.examEpochDay ?: return@firstOrNull false) - todayEpochDay
                    diff in 1L..3L
                }
                if (soonExam != null) {
                    val key = "exam_${soonExam.id}_$todayEpochDay"
                    if (key !in notifiedKeys) {
                        val diff = (soonExam.examEpochDay ?: todayEpochDay) - todayEpochDay
                        val whenWord = if (diff == 1L) "завтра" else "через $diff дн."
                        notificationHelper.postReminder(
                            title = "Скоро экзамен: ${soonExam.name}",
                            body = "До сдачи $whenWord — проверь главные темы и барьеры.",
                            openInbox = false,
                            notificationId = 2002,
                        )
                        newlyNotified.add(key)
                    }
                }

                val passed = activeTasks.firstOrNull { item ->
                    val diff = todayEpochDay - (item.dueEpochDay ?: return@firstOrNull false)
                    diff in 1L..2L
                }
                if (passed != null) {
                    val key = "done_${passed.id}_$todayEpochDay"
                    if (key !in notifiedKeys) {
                        val subjName = subjectsById[passed.subjectId]?.name ?: "Курс"
                        notificationHelper.postReminder(
                            title = "Сдал $subjName — ${passed.title}?",
                            body = "Нажми, чтобы сделать короткий вброс — ИИ сам закроет задачу и обновит план.",
                            openInbox = true,
                            notificationId = 2003,
                        )
                        newlyNotified.add(key)
                    }
                }
            }

            if (newlyNotified.isNotEmpty()) {
                preferencesStore.markNotifiedKeys(newlyNotified)
            }
        }

        return if (report != null && report.total > 0 && report.succeeded == 0) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "omniterm_periodic_source_sync"

        fun schedule(context: Context, config: LlmProviderConfig) {
            val manager = WorkManager.getInstance(context)
            if (!config.autoBackgroundSheetSync && !config.notificationsEnabled) {
                manager.cancelUniqueWork(WORK_NAME)
                return
            }

            val networkType = if (config.syncOnlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = PeriodicWorkRequestBuilder<SourceSyncWorker>(
                config.syncIntervalHours.toLong().coerceAtLeast(4L),
                TimeUnit.HOURS,
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(networkType)
                        .build(),
                )
                .build()

            manager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}
