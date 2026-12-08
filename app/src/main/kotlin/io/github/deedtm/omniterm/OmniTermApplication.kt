package io.github.deedtm.omniterm

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import io.github.deedtm.omniterm.data.di.dataModule
import io.github.deedtm.omniterm.data.worker.SourceSyncWorker
import io.github.deedtm.omniterm.di.domainModule
import io.github.deedtm.omniterm.di.presentationModule
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

class OmniTermApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)

        startKoin {
            androidContext(this@OmniTermApplication)
            workManagerFactory()
            modules(dataModule, domainModule, presentationModule)
        }

        val foregroundTracker: io.github.deedtm.omniterm.data.worker.AppForegroundTracker by inject()
        registerActivityLifecycleCallbacks(foregroundTracker)

        val llmSettings: LlmSettingsRepository by inject()
        appScope.launch {
            runCatching {
                val cfg = llmSettings.observeConfig().first()
                SourceSyncWorker.schedule(this@OmniTermApplication, cfg)
            }
        }
    }
}
