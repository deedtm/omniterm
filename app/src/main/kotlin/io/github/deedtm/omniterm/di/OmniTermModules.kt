package io.github.deedtm.omniterm.di

import io.github.deedtm.omniterm.data.worker.SourceSyncWorker
import io.github.deedtm.omniterm.domain.engine.DeterministicPriorityEngine
import io.github.deedtm.omniterm.domain.engine.PromptBudgetBuilder
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.usecase.ApplyInboxProposalsUseCase
import io.github.deedtm.omniterm.domain.usecase.AttachLocalDocumentUseCase
import io.github.deedtm.omniterm.domain.usecase.BuildWidgetSnapshotUseCase
import io.github.deedtm.omniterm.domain.usecase.CompileAllSubjectsWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.CompileSubjectBlueprintUseCase
import io.github.deedtm.omniterm.domain.usecase.ExportBackupUseCase
import io.github.deedtm.omniterm.domain.usecase.ExportCalculationsReportUseCase
import io.github.deedtm.omniterm.domain.usecase.ExportCalendarIcsUseCase
import io.github.deedtm.omniterm.domain.usecase.GenerateAiStudyPlanUseCase
import io.github.deedtm.omniterm.domain.usecase.ImportBackupUseCase
import io.github.deedtm.omniterm.domain.usecase.ImportSubjectsFromScheduleUseCase
import io.github.deedtm.omniterm.domain.usecase.InferSheetSchemaWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.NormalizeMaterialWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveCalendarScheduleUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveChangeFeedUseCase
import io.github.deedtm.omniterm.domain.usecase.ObserveDashboardUseCase
import io.github.deedtm.omniterm.domain.usecase.ParseInboxWithAiUseCase
import io.github.deedtm.omniterm.domain.usecase.PreviewAiPlanGenerationUseCase
import io.github.deedtm.omniterm.domain.usecase.SyncAllSourcesUseCase
import io.github.deedtm.omniterm.domain.usecase.SyncSourceUseCase
import io.github.deedtm.omniterm.presentation.RootViewModel
import io.github.deedtm.omniterm.presentation.calendar.WeekCalendarViewModel
import io.github.deedtm.omniterm.presentation.dashboard.DashboardViewModel
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
import io.github.deedtm.omniterm.presentation.onboarding.OnboardingViewModel
import io.github.deedtm.omniterm.presentation.settings.SettingsViewModel
import io.github.deedtm.omniterm.presentation.subjects.SubjectDetailViewModel
import io.github.deedtm.omniterm.presentation.subjects.SubjectsViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val domainModule = module {
    single { DeterministicPriorityEngine() }
    single { PromptBudgetBuilder() }

    factoryOf(::ObserveDashboardUseCase)
    factoryOf(::ObserveCalendarScheduleUseCase)
    factoryOf(::ExportCalendarIcsUseCase)
    factoryOf(::ObserveChangeFeedUseCase)
    factoryOf(::BuildWidgetSnapshotUseCase)
    factoryOf(::SyncSourceUseCase)
    factoryOf(::SyncAllSourcesUseCase)
    factoryOf(::InferSheetSchemaWithAiUseCase)
    factoryOf(::NormalizeMaterialWithAiUseCase)
    factoryOf(::CompileSubjectBlueprintUseCase)
    factoryOf(::CompileAllSubjectsWithAiUseCase)
    factoryOf(::ParseInboxWithAiUseCase)
    factoryOf(::ApplyInboxProposalsUseCase)
    factoryOf(::ImportSubjectsFromScheduleUseCase)
    factoryOf(::AttachLocalDocumentUseCase)
    factoryOf(::PreviewAiPlanGenerationUseCase)
    factoryOf(::GenerateAiStudyPlanUseCase)
    factoryOf(::ExportBackupUseCase)
    factoryOf(::ImportBackupUseCase)
    factoryOf(::ExportCalculationsReportUseCase)
}

val presentationModule = module {
    single { SharedInboxHolder() }
    viewModelOf(::RootViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::DashboardViewModel)
    viewModelOf(::WeekCalendarViewModel)
    viewModelOf(::SubjectsViewModel)
    viewModel { (subjectId: String) ->
        SubjectDetailViewModel(
            subjectId = subjectId,
            subjectRepository = get(),
            sourceRepository = get(),
            subjectMemoryRepository = get(),
            analyticsRepository = get(),
            profileRepository = get(),
            priorityEngine = get(),
            syncSource = get(),
            inferSheetSchemaWithAi = get(),
            normalizeMaterialWithAi = get(),
            compileSubjectBlueprint = get(),
            attachLocalDocument = get(),
            llmSettingsRepository = get(),
            telegramRepository = get(),
            aiJobTracker = get(),
        )
    }
    viewModel {
        val ctx = androidContext()
        SettingsViewModel(
            profileRepository = get(),
            subjectRepository = get(),
            llmSettingsRepository = get(),
            planRepository = get(),
            telegramRepository = get(),
            sharedInboxHolder = get(),
            exportBackup = get(),
            importBackup = get(),
            exportCalculationsReport = get(),
            onSyncScheduleChanged = { cfg: LlmProviderConfig ->
                SourceSyncWorker.schedule(ctx, cfg)
            },
            aiJobTracker = get(),
            appUpdateRepository = get(),
        )
    }
}
