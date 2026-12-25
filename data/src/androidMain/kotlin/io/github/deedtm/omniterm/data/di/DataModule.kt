package io.github.deedtm.omniterm.data.di

import androidx.room.Room
import io.github.deedtm.omniterm.core.coroutines.DefaultDispatcherProvider
import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.data.ai.AiCoreLlmProvider
import io.github.deedtm.omniterm.data.ai.AiJobManager
import io.github.deedtm.omniterm.data.ai.LlmRouter
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.db.AppDatabase
import io.github.deedtm.omniterm.data.local.security.AndroidKeystoreCipher
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.data.local.security.SecretCipher
import io.github.deedtm.omniterm.data.local.security.omniTermDataStore
import io.github.deedtm.omniterm.data.platform.AndroidPlatformEnvironment
import io.github.deedtm.omniterm.data.platform.PdfDocumentReader
import io.github.deedtm.omniterm.data.platform.PlatformEnvironment
import io.github.deedtm.omniterm.data.parser.document.PdfDocumentParser
import io.github.deedtm.omniterm.data.parser.document.TextAndDocxParser
import io.github.deedtm.omniterm.data.parser.web.WebAndGitParser
import io.github.deedtm.omniterm.data.repository.AnalyticsRepositoryImpl
import io.github.deedtm.omniterm.data.repository.BackupRepositoryImpl
import io.github.deedtm.omniterm.data.repository.LlmSettingsRepositoryImpl
import io.github.deedtm.omniterm.data.repository.PlanRepositoryImpl
import io.github.deedtm.omniterm.data.repository.ProfileRepositoryImpl
import io.github.deedtm.omniterm.data.repository.SourceRepositoryImpl
import io.github.deedtm.omniterm.data.repository.StudyInfoRepositoryImpl
import io.github.deedtm.omniterm.data.repository.SubjectMemoryRepositoryImpl
import io.github.deedtm.omniterm.data.repository.SubjectRepositoryImpl
import io.github.deedtm.omniterm.data.telegram.TelegramTdLibRepository
import io.github.deedtm.omniterm.data.worker.SourceSyncWorker
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.AnalyticsRepository
import io.github.deedtm.omniterm.domain.repository.BackupRepository
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.PlanRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.StudyInfoRepository
import io.github.deedtm.omniterm.domain.repository.SubjectMemoryRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.dsl.module
import java.util.concurrent.TimeUnit

val dataModule = module {
    single<DispatcherProvider> { DefaultDispatcherProvider() }

    single {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 20_000
                requestTimeoutMillis = 120_000
                socketTimeoutMillis = 120_000
            }
            engine {
                config {
                    followRedirects(true)
                    connectTimeout(20, TimeUnit.SECONDS)
                    readTimeout(120, TimeUnit.SECONDS)
                }
            }
        }
    }

    single {
        Room.databaseBuilder(
            androidContext(),
            AppDatabase::class.java,
            "omniterm.db",
        )
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
            )
            .build()
    }

    single { get<AppDatabase>().subjectDao() }
    single { get<AppDatabase>().dataSourceDao() }
    single { get<AppDatabase>().gradeSnapshotDao() }
    single { get<AppDatabase>().materialDigestDao() }
    single { get<AppDatabase>().checklistDao() }
    single { get<AppDatabase>().subjectMetricDao() }
    single { get<AppDatabase>().metricHistoryDao() }
    single { get<AppDatabase>().aiStudyPlanDao() }
    single { get<AppDatabase>().tokenUsageDao() }
    single { get<AppDatabase>().diagnosticLogDao() }
    single { get<AppDatabase>().studyInfoNoteDao() }
    single { get<AppDatabase>().subjectMemoryDao() }
    single { get<AppDatabase>().changeEventDao() }
    single { get<AppDatabase>().gradeHistoryDao() }
    single { get<AppDatabase>().groupRosterDao() }

    single { DiagnosticLogger(get(), get()) }

    single<PlatformEnvironment> { AndroidPlatformEnvironment(androidContext()) }
    single<SecretCipher> { AndroidKeystoreCipher() }
    single { PreferencesStore(androidContext().omniTermDataStore, get()) }

    single<PdfDocumentReader> { PdfDocumentParser(androidContext()) }
    single { TextAndDocxParser(get()) }
    single { WebAndGitParser(get()) }

    single { io.github.deedtm.omniterm.data.worker.StudyNotificationHelper(androidContext()) }
    single {
        val helper: io.github.deedtm.omniterm.data.worker.StudyNotificationHelper = get()
        io.github.deedtm.omniterm.data.worker.AppForegroundTracker(
            onEnteredForeground = { helper.cancelAiJobFinished() },
        )
    }

    single<io.github.deedtm.omniterm.data.ai.LocalLlmProvider> {
        val tracker: io.github.deedtm.omniterm.data.worker.AppForegroundTracker = get()
        AiCoreLlmProvider(
            dispatchers = get(),
            logger = get(),
            isAppInForeground = { tracker.isForeground.value },
        )
    }
    single {
        val ctx = androidContext()
        val tracker: io.github.deedtm.omniterm.data.worker.AppForegroundTracker = get()
        val notifHelper: io.github.deedtm.omniterm.data.worker.StudyNotificationHelper = get()
        AiJobManager(
            dispatchers = get(),
            logger = get(),
            onKeepAliveStart = { label ->
                io.github.deedtm.omniterm.data.worker.AiExecutionForegroundService.start(ctx, label)
            },
            onKeepAliveUpdate = { label ->
                io.github.deedtm.omniterm.data.worker.AiExecutionForegroundService.update(ctx, label)
            },
            onKeepAliveStop = {
                io.github.deedtm.omniterm.data.worker.AiExecutionForegroundService.stop(ctx)
            },
            onBackgroundCompleted = { title, body ->
                if (!tracker.isForeground.value) {
                    notifHelper.postAiJobFinished(title, body)
                }
            },
        )
    }
    single<AiJobTracker> { get<AiJobManager>() }
    single { LlmRouter(get(), get(), get(), get(), get()) }

    single<ProfileRepository> { ProfileRepositoryImpl(get()) }
    single<SubjectRepository> { SubjectRepositoryImpl(get(), get(), get(), get(), get()) }
    single<StudyInfoRepository> { StudyInfoRepositoryImpl(get()) }
    single<SubjectMemoryRepository> { SubjectMemoryRepositoryImpl(get()) }
    single<AnalyticsRepository> { AnalyticsRepositoryImpl(get(), get(), get()) }
    single<SourceRepository> {
        SourceRepositoryImpl(
            platform = get(),
            dispatchers = get(),
            httpClient = get(),
            subjectDao = get(),
            dataSourceDao = get(),
            gradeSnapshotDao = get(),
            materialDigestDao = get(),
            checklistDao = get(),
            metricDao = get(),
            metricHistoryDao = get(),
            tokenUsageDao = get(),
            studyInfoNoteDao = get(),
            subjectMemoryDao = get(),
            changeEventDao = get(),
            gradeHistoryDao = get(),
            groupRosterDao = get(),
            preferencesStore = get(),
            pdfDocumentParser = get(),
            textAndDocxParser = get(),
            webAndGitParser = get(),
            llmRouter = get(),
            logger = get(),
            aiJobManager = get(),
        )
    }
    single<TelegramRepository> {
        TelegramTdLibRepository(
            platform = get(),
            dispatchers = get(),
            preferencesStore = get(),
            subjectDao = get(),
            sourceRepository = get(),
            logger = get(),
        )
    }
    single<PlanRepository> { PlanRepositoryImpl(get(), get(), get(), get(), get(), get()) }
    single<LlmSettingsRepository> { LlmSettingsRepositoryImpl(get(), get(), get(), get()) }
    single<BackupRepository> { BackupRepositoryImpl(get(), get(), get(), get(), get(), get(), get(), get()) }
    single<io.github.deedtm.omniterm.domain.repository.AppUpdateRepository> {
        io.github.deedtm.omniterm.data.update.GitHubUpdateChecker(
            platform = get(),
            httpClient = get(),
            dispatchers = get(),
        )
    }

    workerOf(::SourceSyncWorker)
}
