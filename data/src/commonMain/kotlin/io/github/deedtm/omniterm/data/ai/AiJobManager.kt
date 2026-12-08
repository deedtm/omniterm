package io.github.deedtm.omniterm.data.ai

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.platform.PlatformLock
import io.github.deedtm.omniterm.domain.model.AiJobKind
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Coordinates single-flight execution across all AI features in an application-scoped
 * coroutine scope so work survives screen navigation and app backgrounding
 * and notifies the user upon completion only when the app is backgrounded.
 */
@OptIn(ExperimentalUuidApi::class)
class AiJobManager(
    dispatchers: DispatcherProvider,
    private val logger: DiagnosticLogger,
    private val onKeepAliveStart: (label: String) -> Unit = {},
    private val onKeepAliveUpdate: (label: String) -> Unit = {},
    private val onKeepAliveStop: () -> Unit = {},
    private val onBackgroundCompleted: (title: String, body: String) -> Unit = { _, _ -> },
) : AiJobTracker {

    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val stateLock = PlatformLock()
    private val keepAliveLock = PlatformLock()
    private var keepAliveRefCount = 0

    private val _state = MutableStateFlow<AiJobState>(AiJobState.Idle)
    override val state: StateFlow<AiJobState> = _state.asStateFlow()

    private var activeDeferred: Deferred<*>? = null
    private var activeJobId: String? = null

    private fun acquireKeepAlive(label: String) {
        val count = keepAliveLock.withLock {
            keepAliveRefCount += 1
            keepAliveRefCount
        }
        if (count == 1) {
            onKeepAliveStart(label)
        } else {
            onKeepAliveUpdate(label)
        }
    }

    private fun releaseKeepAlive(completionNotification: Pair<String, String>? = null) {
        val shouldStop = keepAliveLock.withLock {
            if (keepAliveRefCount > 0) {
                keepAliveRefCount -= 1
            }
            keepAliveRefCount == 0
        }
        if (shouldStop) {
            onKeepAliveStop()
            if (completionNotification != null) {
                onBackgroundCompleted(completionNotification.first, completionNotification.second)
            }
        }
    }

    override suspend fun <T> runWithKeepAlive(
        label: String,
        notifyTitle: String?,
        summarize: (T) -> String?,
        block: suspend () -> T,
    ): T {
        val deferred = appScope.async {
            acquireKeepAlive(label)
            var notif: Pair<String, String>? = null
            try {
                val res = block()
                if (!notifyTitle.isNullOrBlank()) {
                    val body = summarize(res)?.takeIf { it.isNotBlank() } ?: "Обработка завершена"
                    notif = notifyTitle to body
                }
                res
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (!notifyTitle.isNullOrBlank()) {
                    notif = notifyTitle to (t.message ?: "Ошибка обработки")
                }
                throw t
            } finally {
                releaseKeepAlive(notif)
            }
        }
        return deferred.await()
    }

    suspend fun <T> runExclusive(
        kind: AiJobKind,
        label: String,
        provider: ProviderType,
        modelId: String,
        estimatedDurationMs: Long = defaultEstimatedDurationMs(kind, provider),
        summarizeSuccess: (T) -> String = { "Готово" },
        block: suspend () -> AppResult<T>,
    ): AppResult<T> {
        val jobId = Uuid.random().toString()
        val startedAt = DateTimeUtils.currentEpochMillis()
        var busyLabel: String? = null
        var deferred: Deferred<AppResult<T>>? = null

        stateLock.withLock {
            if (activeDeferred?.isActive == true) {
                busyLabel = (_state.value as? AiJobState.Running)?.label ?: "другая операция"
            } else {
                _state.value = AiJobState.Running(
                    jobId = jobId,
                    kind = kind,
                    label = label,
                    provider = provider,
                    modelId = modelId,
                    startedAtEpochMs = startedAt,
                    estimatedDurationMs = estimatedDurationMs,
                    detail = if (provider.isLocal) "Локально на устройстве" else provider.displayName,
                )
                val job = appScope.async(start = CoroutineStart.LAZY) {
                    acquireKeepAlive(label)
                    var completionNotif: Pair<String, String>? = null
                    try {
                        val result: AppResult<T> = try {
                            block()
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            AppResult.Failure(AppError.Unknown(t.message ?: "Неизвестная ошибка ИИ"))
                        }
                        finalizeJob(jobId, kind, label, startedAt, result, summarizeSuccess)
                        if (kind != AiJobKind.CONNECTION_PING) {
                            completionNotif = when (result) {
                                is AppResult.Success -> label to summarizeSuccess(result.value)
                                is AppResult.Failure -> "Ошибка: $label" to result.error.message
                            }
                        }
                        result
                    } finally {
                        stateLock.withLock {
                            if (activeJobId == jobId) {
                                activeDeferred = null
                                activeJobId = null
                                if (_state.value is AiJobState.Running) {
                                    _state.value = AiJobState.Idle
                                }
                            }
                        }
                        releaseKeepAlive(completionNotif)
                    }
                }
                activeDeferred = job
                activeJobId = jobId
                deferred = job
            }
        }

        busyLabel?.let { labelInProgress ->
            return AppResult.Failure(AppError.Busy(labelInProgress))
        }

        val createdDeferred = deferred!!
        createdDeferred.start()

        return try {
            createdDeferred.await()
        } catch (ce: CancellationException) {
            // Rethrow ONLY if caller coroutine (e.g. a ViewModel leaving screen) was cancelled;
            // the appScope job keeps running until completion or explicit cancelActive().
            currentCoroutineContext().ensureActive()
            AppResult.Failure(AppError.Unknown("Задача ИИ отменена"))
        }
    }

    fun updateActiveProgress(label: String? = null, detail: String? = null) {
        val updatedLabel = stateLock.withLock {
            val current = _state.value as? AiJobState.Running ?: return@withLock null
            val updated = current.copy(
                label = label ?: current.label,
                detail = detail ?: current.detail,
            )
            _state.value = updated
            label
        }
        if (updatedLabel != null && keepAliveLock.withLock { keepAliveRefCount > 0 }) {
            onKeepAliveUpdate(updatedLabel)
        }
    }

    override fun cancelActive() {
        val toCancel = stateLock.withLock {
            val current = activeDeferred
            activeDeferred = null
            activeJobId = null
            if (_state.value is AiJobState.Running) {
                _state.value = AiJobState.Idle
            }
            current
        }
        toCancel?.cancel()
        if (toCancel != null) {
            appScope.launch {
                logger.info("AiJobManager", "Активная задача ИИ отменена пользователем")
            }
        }
    }

    override fun dismiss() {
        stateLock.withLock {
            if (_state.value !is AiJobState.Running) {
                _state.value = AiJobState.Idle
            }
        }
    }

    private fun <T> finalizeJob(
        jobId: String,
        kind: AiJobKind,
        label: String,
        startedAt: Long,
        result: AppResult<T>,
        summarizeSuccess: (T) -> String,
    ) {
        stateLock.withLock {
            if (activeJobId != jobId) return@withLock
            activeDeferred = null
            activeJobId = null
            val finishedAt = DateTimeUtils.currentEpochMillis()
            val durationMs = (finishedAt - startedAt).coerceAtLeast(1L)
            _state.value = when (result) {
                is AppResult.Success -> AiJobState.Completed(
                    jobId = jobId,
                    kind = kind,
                    label = label,
                    durationMs = durationMs,
                    summary = summarizeSuccess(result.value),
                    finishedAtEpochMs = finishedAt,
                )
                is AppResult.Failure -> AiJobState.Failed(
                    jobId = jobId,
                    kind = kind,
                    label = label,
                    errorMessage = result.error.message,
                    durationMs = durationMs,
                    finishedAtEpochMs = finishedAt,
                )
            }
        }
    }

    companion object {
        fun defaultEstimatedDurationMs(kind: AiJobKind, provider: ProviderType): Long {
            val isLocal = provider == ProviderType.AICORE_LOCAL
            return when (kind) {
                AiJobKind.PLAN_GENERATION -> if (isLocal) 45_000L else 14_000L
                AiJobKind.SHEET_SCHEMA_INFERENCE -> if (isLocal) 18_000L else 7_000L
                AiJobKind.MATERIAL_NORMALIZATION -> if (isLocal) 22_000L else 8_000L
                AiJobKind.COURSE_BLUEPRINT_COMPILE -> if (isLocal) 30_000L else 15_000L
                AiJobKind.INBOX_PARSE -> if (isLocal) 15_000L else 6_000L
                AiJobKind.TELEGRAM_SYNC -> if (isLocal) 25_000L else 10_000L
                AiJobKind.CONNECTION_PING -> if (isLocal) 3_000L else 2_000L
            }
        }
    }
}
