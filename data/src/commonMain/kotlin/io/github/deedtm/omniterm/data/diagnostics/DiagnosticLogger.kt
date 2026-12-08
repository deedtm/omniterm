package io.github.deedtm.omniterm.data.diagnostics

import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.data.local.db.DiagnosticLogDao
import io.github.deedtm.omniterm.data.local.db.DiagnosticLogEntity
import io.github.deedtm.omniterm.data.local.db.toDomain
import io.github.deedtm.omniterm.domain.model.DiagnosticLevel
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class DiagnosticLogger(
    private val dao: DiagnosticLogDao,
    private val dispatchers: DispatcherProvider,
) {
    fun observeLogs(): Flow<List<DiagnosticLogEntry>> =
        dao.observeLatest().map { list -> list.map { it.toDomain() } }

    suspend fun clear() = withContext(dispatchers.io) {
        runCatching { dao.clearAll() }
    }

    suspend fun info(tag: String, message: String, details: String? = null) =
        log(DiagnosticLevel.INFO, tag, message, details)

    suspend fun warn(tag: String, message: String, details: String? = null) =
        log(DiagnosticLevel.WARN, tag, message, details)

    suspend fun error(tag: String, message: String, details: String? = null) =
        log(DiagnosticLevel.ERROR, tag, message, details)

    @OptIn(ExperimentalUuidApi::class)
    suspend fun log(
        level: DiagnosticLevel,
        tag: String,
        message: String,
        details: String? = null,
    ) = withContext(dispatchers.io) {
        runCatching {
            dao.insert(
                DiagnosticLogEntity(
                    id = Uuid.random().toString(),
                    timestampEpochMs = DateTimeUtils.currentEpochMillis(),
                    level = level.name,
                    tag = tag,
                    message = message.take(500),
                    details = details?.take(2500),
                ),
            )
            dao.trimExcess()
        }
    }
}
