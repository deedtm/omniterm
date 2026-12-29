package io.github.deedtm.omniterm

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.deedtm.omniterm.data.worker.StudyNotificationHelper
import io.github.deedtm.omniterm.debug.DebugWidgetShowcaseOverlay
import io.github.deedtm.omniterm.debug.DemoDataSeeder
import io.github.deedtm.omniterm.domain.model.AiJobKind
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.AppUpdateInfo
import io.github.deedtm.omniterm.domain.model.CourseTemperature
import io.github.deedtm.omniterm.domain.model.InboxActionType
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxParseResult
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.LlmAvailability
import io.github.deedtm.omniterm.domain.model.OneOffSheetExtract
import io.github.deedtm.omniterm.domain.model.ProviderBalanceState
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.TelegramAuthStep
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import io.github.deedtm.omniterm.domain.model.TelegramFolderItem
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import io.github.deedtm.omniterm.presentation.OmniTermRootUi
import io.github.deedtm.omniterm.presentation.debug.DebugInboxPreview
import io.github.deedtm.omniterm.presentation.debug.DebugOnboardingPreview
import io.github.deedtm.omniterm.presentation.debug.DebugSettingsPreview
import io.github.deedtm.omniterm.presentation.debug.DebugSubjectTelegramPreview
import io.github.deedtm.omniterm.presentation.debug.DebugUiPreviewBridge
import io.github.deedtm.omniterm.presentation.debug.DebugUiPreviewOverrides
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
import io.github.deedtm.omniterm.presentation.navigation.OmniTermRoute
import io.github.deedtm.omniterm.widget.WidgetSnapshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    private val sharedInboxHolder: SharedInboxHolder by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            cleanupExpiredSharedInboxCache()
        }
        handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            OmniTermRootUi()
            if (BuildConfig.DEBUG) {
                val dbg by DebugUiPreviewBridge.overrides.collectAsStateWithLifecycle()
                dbg?.widgetShowcaseMode?.let { mode ->
                    DebugWidgetShowcaseOverlay(
                        mode = mode,
                        onDismiss = { DebugUiPreviewBridge.clear() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) {
            WidgetSnapshotStore.refreshFromDomain(applicationContext)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_SEED_DEMO, false)) {
            intent.removeExtra(EXTRA_DEBUG_SEED_DEMO)
            lifecycleScope.launch(Dispatchers.IO) {
                DemoDataSeeder.seedSyntheticData()
                WidgetSnapshotStore.refreshFromDomain(applicationContext)
            }
        }

        if (intent.getBooleanExtra(StudyNotificationHelper.EXTRA_OPEN_INBOX, false)) {
            sharedInboxHolder.publish(text = "", openEvenIfEmpty = true)
            intent.removeExtra(StudyNotificationHelper.EXTRA_OPEN_INBOX)
            return
        }

        if (intent.action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null && data.scheme == "omniterm") {
                handleDeepLink(data)
                intent.action = Intent.ACTION_MAIN
                intent.data = null
                return
            }
        }

        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            val combinedText = listOf(subject, text).filter { it.isNotEmpty() }.joinToString("\n")
            val uris = extractStreamUris(intent).take(MAX_SHARED_ATTACHMENTS)
            val fallbackMime = intent.type
            intent.action = Intent.ACTION_MAIN

            if (combinedText.isNotEmpty() || uris.isNotEmpty()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val attachments = uris.mapNotNull { uri ->
                        copySharedUriToCacheAttachment(uri, fallbackMime)
                    }
                    if (combinedText.isNotEmpty() || attachments.isNotEmpty()) {
                        sharedInboxHolder.publish(text = combinedText, attachments = attachments)
                    }
                }
            }
        }
    }

    private fun handleDeepLink(uri: Uri) {
        when (uri.host?.lowercase()) {
            "inbox" -> sharedInboxHolder.publish(text = "", openEvenIfEmpty = true)
            "week" -> sharedInboxHolder.publishRoute(OmniTermRoute.Week.route)
            "subject" -> {
                val id = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
                val safeId = Uri.encode(id)
                sharedInboxHolder.publishRoute(OmniTermRoute.SubjectDetail.create(safeId))
            }
            "debug-seed" -> if (BuildConfig.DEBUG) {
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedSyntheticData()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
            "debug-seed-max" -> if (BuildConfig.DEBUG) {
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedMaxStressData()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
            "debug-seed-all-done" -> if (BuildConfig.DEBUG) {
                DebugUiPreviewBridge.clear()
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedAllDone()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
            "debug-seed-calm-no-plan" -> if (BuildConfig.DEBUG) {
                DebugUiPreviewBridge.clear()
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedCalmNoPlan()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
            "debug-seed-session" -> if (BuildConfig.DEBUG) {
                DebugUiPreviewBridge.clear()
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedSessionMode()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
            "debug-seed-empty-home" -> if (BuildConfig.DEBUG) {
                DebugUiPreviewBridge.clear()
                lifecycleScope.launch(Dispatchers.IO) {
                    DemoDataSeeder.seedEmptyHome()
                    WidgetSnapshotStore.refreshFromDomain(applicationContext)
                }
            }
            "debug-notify-all" -> if (BuildConfig.DEBUG) {
                val helper = StudyNotificationHelper(applicationContext)
                helper.postPostDeadlineCheckIn(
                    title = "Вычмат: Лаба №3",
                    body = "Сдал? Отметь или сделай вброс",
                    taskItemId = "stress_t1",
                    notificationId = 9001,
                )
                helper.postReminder(
                    title = "Дискретка: Контрольная по графам",
                    body = "завтра · штраф",
                    openInbox = false,
                    notificationId = 9002,
                )
                helper.postReminder(
                    title = "Экзамен · Вычислительная математика",
                    body = "через 4 дн.",
                    openInbox = false,
                    notificationId = 9003,
                )
                helper.postDigest(
                    title = "Telegram: применено 3",
                    body = "Обновления таблиц и чатов готовы",
                    notificationId = 9004,
                )
                val nm = getSystemService(android.app.NotificationManager::class.java)
                nm?.notify(9005, helper.buildOngoingAiNotification("ИИ обрабатывает запрос..."))
            }
            "debug-widgets" -> if (BuildConfig.DEBUG) {
                val mode = uri.getQueryParameter("mode") ?: "urgent"
                if (mode == "off") {
                    DebugUiPreviewBridge.clear()
                } else {
                    DebugUiPreviewBridge.set(DebugUiPreviewOverrides(widgetShowcaseMode = mode))
                }
            }
            "debug-preview" -> if (BuildConfig.DEBUG) {
                applyDebugPreviewCase(uri.getQueryParameter("case").orEmpty())
            }
        }
    }

    private fun applyDebugPreviewCase(caseName: String) {
        if (!BuildConfig.DEBUG) return
        val demoUpdate = AppUpdateInfo(
            currentVersion = "0.7.2-gamma",
            latestVersion = "0.8.0-delta",
            releaseName = "v0.8.0-delta",
            releaseNotes = "• Минималистичный интерфейс с меньшим шумом\n• Быстрая кнопка «Сдал» прямо в уведомлении\n• Плотный рейтинг группы (1, 2, 2, 3)",
            releasePageUrl = "https://example.invalid/release",
            apkDownloadUrl = "https://example.invalid/omniterm.apk",
            matchedAbi = "arm64-v8a",
            isUpdateAvailable = true,
        )
        val demoUpToDate = demoUpdate.copy(latestVersion = "0.7.2-gamma", releaseNotes = "", isUpdateAvailable = false)
        val demoStreams = listOf(
            TelegramChatStream("100:0", 100L, "Вычмат · объявления"),
            TelegramChatStream("200:5", 200L, "Учебный поток", 5, "Дискретка и графы"),
        )
        val demoFolders = listOf(
            TelegramFolderItem(1, "Учёба"),
            TelegramFolderItem(2, "Сессия 2027"),
        )
        val now = System.currentTimeMillis()
        when (caseName) {
            "clear" -> DebugUiPreviewBridge.clear()
            "update_dialog" -> DebugUiPreviewBridge.set(DebugUiPreviewOverrides(availableUpdate = demoUpdate))
            "ai_running" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    aiJobState = AiJobState.Running("j1", AiJobKind.PLAN_GENERATION, "План ИИ", ProviderType.DEEPSEEK, "deepseek-chat", now - 4_000L, 12_000L, "Анализ курсов..."),
                ),
            )
            "ai_completed" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    aiJobState = AiJobState.Completed("j2", AiJobKind.INBOX_PARSE, "Вброс", 2_400L, "Применено: 3", now),
                ),
            )
            "ai_failed" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    aiJobState = AiJobState.Failed("j3", AiJobKind.PLAN_GENERATION, "План ИИ", "Таймаут ответа от API", 15_000L, now),
                ),
            )
            "onb_url_imported" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    onboardingPreview = DebugOnboardingPreview(
                        step = 0,
                        fullName = "Демо Студент",
                        groupCode = "G101",
                        scheduleUrl = "https://example.invalid/schedule.ics",
                        importMessage = "Добавлено курсов: 3",
                        importedSubjectNames = listOf("Вычмат", "Дискретка", "Теорвер"),
                    ),
                ),
            )
            "onb_aicore_ready" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    onboardingPreview = DebugOnboardingPreview(
                        step = 1,
                        aiCoreStatus = LlmAvailability.Available,
                        selectedProvider = ProviderType.AICORE_LOCAL,
                    ),
                ),
            )
            "onb_aicore_need" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    onboardingPreview = DebugOnboardingPreview(
                        step = 1,
                        aiCoreStatus = LlmAvailability.NeedsDownload,
                        selectedProvider = ProviderType.AICORE_LOCAL,
                    ),
                ),
            )
            "onb_aicore_dl" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    onboardingPreview = DebugOnboardingPreview(
                        step = 1,
                        aiCoreStatus = LlmAvailability.Downloading,
                        downloadProgressBytes = 420L * 1024L * 1024L,
                        selectedProvider = ProviderType.AICORE_LOCAL,
                    ),
                ),
            )
            "inbox_voice" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    inboxPreview = DebugInboxPreview(
                        open = true,
                        rawText = "Лаба по вычмату",
                        isDictatingSpeech = true,
                        livePartialSpeech = "перенесли на пятницу",
                        recordingSeconds = 7,
                    ),
                ),
            )
            "inbox_att_err" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    inboxPreview = DebugInboxPreview(
                        open = true,
                        rawText = "Проверь фото доски",
                        attachments = listOf(
                            InboxAttachment("file:///demo/board.jpg", "board.jpg", "image/jpeg"),
                            InboxAttachment("file:///demo/voice.wav", "Голосовое (5с).wav", "audio/wav"),
                        ),
                        voiceStatusHint = "Голосовое прикреплено — отправь ИИ",
                        parseError = "Не удалось распознать ответ ИИ — попробуй ещё раз",
                    ),
                ),
            )
            "inbox_parsing" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    inboxPreview = DebugInboxPreview(
                        open = true,
                        rawText = "КР по дискретке в среду, экзамен 20 января",
                        isParsing = true,
                        autoApply = true,
                    ),
                ),
            )
            "inbox_proposals" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    inboxPreview = DebugInboxPreview(
                        open = true,
                        parseResult = InboxParseResult(
                            summary = "Telegram «Учёба» · чатов: 4, топиков: 6, важных: 3/42",
                            oneOffSheets = listOf(
                                OneOffSheetExtract(
                                    url = "https://example.invalid/kr2",
                                    tabName = "КР-2",
                                    compactSummary = "Твой балл 18/20 · медиана 14 · выше 80%",
                                ),
                            ),
                            proposals = listOf(
                                InboxProposal(
                                    id = "p1",
                                    type = InboxActionType.ADD_DEADLINE,
                                    subjectId = "stress_long",
                                    subjectName = "Вычмат",
                                    title = "Сдать лабу №4",
                                    dueIsoDate = "2027-01-12",
                                    examIsoDate = "2027-01-24",
                                    temperature = CourseTemperature.ATTENTION,
                                    metricDelta = 5.0,
                                ),
                                InboxProposal(
                                    id = "p2",
                                    type = InboxActionType.ADD_INFO_NOTE,
                                    subjectId = "stress_color",
                                    subjectName = "Дискретка",
                                    title = "Консультация в ауд. 312",
                                    detail = "Разбор билетов к экзамену",
                                    sourceLabel = "Чат потока",
                                ),
                            ),
                        ),
                    ),
                ),
            )
            "inbox_empty_result" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    inboxPreview = DebugInboxPreview(
                        open = true,
                        parseResult = InboxParseResult(
                            summary = "Проверено сообщение без сроков.",
                            proposals = emptyList(),
                        ),
                    ),
                ),
            )
            "set_hub" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        hasNotificationPermission = true,
                        notificationsEnabled = true,
                        latestUpdateInfo = demoUpToDate,
                    ),
                ),
            )
            "set_hub_upd" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        hasNotificationPermission = false,
                        notificationsEnabled = true,
                        latestUpdateInfo = demoUpdate,
                    ),
                ),
            )
            "set_upd_dialog" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        latestUpdateInfo = demoUpdate,
                        openUpdateDialog = true,
                    ),
                ),
            )
            "set_profile" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandProfile = true,
                    ),
                ),
            )
            "set_ai_deepseek_nokey" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.DEEPSEEK,
                        forceMissingKey = true,
                    ),
                ),
            )
            "set_ai_custom" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.CUSTOM_OPENAI,
                        maskedKey = "sk-***42ab",
                        fetchedModels = listOf("gpt-4o-mini", "gpt-4o"),
                    ),
                ),
            )
            "set_ai_models_sheet" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.DEEPSEEK,
                        maskedKey = "sk-***9f3a",
                        fetchedModels = listOf("deepseek-chat", "deepseek-reasoner", "deepseek-coder"),
                        openModelPickerSheet = true,
                    ),
                ),
            )
            "set_tg_disc" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.DISCONNECTED, connectionLabel = "Отключён"),
                    ),
                ),
            )
            "set_notif_on" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandNotifications = true,
                        hasNotificationPermission = true,
                        notificationsEnabled = true,
                    ),
                ),
            )
            "set_data" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandDiagnostics = true,
                        openLogsDialog = false,
                    ),
                ),
            )
            "set_report" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandDiagnostics = true,
                        openReportDialog = true,
                    ),
                ),
            )
            "set_logs_filled" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandDiagnostics = true,
                        emptyDiagnosticLogs = false,
                        openLogsDialog = true,
                    ),
                ),
            )
            "set_ai_aicore_ready" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.AICORE_LOCAL,
                        aiCoreStatus = LlmAvailability.Available,
                        pingStatus = "Пинг AICore успешен",
                    ),
                ),
            )
            "set_ai_aicore_dl" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.AICORE_LOCAL,
                        aiCoreStatus = LlmAvailability.Downloading,
                        aiCoreDownloadBytes = 310L * 1024L * 1024L,
                    ),
                ),
            )
            "set_ai_aicore_need" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.AICORE_LOCAL,
                        aiCoreStatus = LlmAvailability.NeedsDownload,
                    ),
                ),
            )
            "set_ai_bal_ok" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.DEEPSEEK,
                        balanceState = ProviderBalanceState.Available("$4.82", "Пополнено: $4.82 · бонус: $0.00"),
                        maskedKey = "sk-***9f3a",
                        fetchedModels = listOf("deepseek-chat", "deepseek-reasoner"),
                    ),
                ),
            )
            "set_ai_bal_loading" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.DEEPSEEK,
                        maskedKey = "sk-***9f3a",
                        balanceState = ProviderBalanceState.Loading,
                    ),
                ),
            )
            "set_ai_bal_err" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandAi = true,
                        activeProvider = ProviderType.DEEPSEEK,
                        maskedKey = "sk-***9f3a",
                        balanceState = ProviderBalanceState.Error("Ошибка сети при проверке баланса"),
                    ),
                ),
            )
            "set_tg_init" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.INITIALIZING, connectionLabel = "Подключение"),
                    ),
                ),
            )
            "set_tg_phone" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.WAIT_PHONE, connectionLabel = "Онлайн"),
                    ),
                ),
            )
            "set_tg_qr" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(
                            step = TelegramAuthStep.WAIT_QR,
                            connectionLabel = "Ожидание QR",
                            qrLink = "tg://login?token=omniterm_demo_qr_token_12345",
                        ),
                    ),
                ),
            )
            "set_tg_code" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.WAIT_CODE, connectionLabel = "Код отправлен"),
                    ),
                ),
            )
            "set_tg_2fa" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.WAIT_PASSWORD, connectionLabel = "Нужен 2FA"),
                    ),
                ),
            )
            "set_tg_ready" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(
                            step = TelegramAuthStep.READY,
                            connectionLabel = "Готово",
                            folders = demoFolders,
                            streams = demoStreams,
                        ),
                        telegramFolderId = 1,
                        telegramFolderTitle = "Учёба",
                        telegramChatBindings = mapOf("100:0" to "stress_long"),
                        telegramCachedStreams = demoStreams,
                    ),
                ),
            )
            "set_tg_ready_empty" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.READY, connectionLabel = "Готово"),
                    ),
                ),
            )
            "set_tg_bindings_empty" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.READY),
                        openTelegramBindingsDialog = true,
                    ),
                ),
            )
            "set_tg_bindings_full" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.READY, streams = demoStreams),
                        telegramCachedStreams = demoStreams,
                        telegramChatBindings = mapOf("100:0" to "stress_long", "200:5" to "__GENERAL__"),
                        openTelegramBindingsDialog = true,
                    ),
                ),
            )
            "set_tg_picker" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandTelegram = true,
                        telegramStatus = TelegramStatus(step = TelegramAuthStep.READY, streams = demoStreams),
                        telegramCachedStreams = demoStreams,
                        openTelegramBindingsDialog = true,
                        openTelegramStreamPickerKey = "200:5",
                    ),
                ),
            )
            "set_notif_denied" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandNotifications = true,
                        hasNotificationPermission = false,
                    ),
                ),
            )
            "set_notif_off" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandNotifications = true,
                        hasNotificationPermission = true,
                        notificationsEnabled = false,
                    ),
                ),
            )
            "set_upd_avail" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(latestUpdateInfo = demoUpdate),
                ),
            )
            "set_upd_latest" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(latestUpdateInfo = demoUpToDate),
                ),
            )
            "set_logs_empty" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    settingsPreview = DebugSettingsPreview(
                        expandDiagnostics = true,
                        emptyDiagnosticLogs = true,
                        openLogsDialog = true,
                    ),
                ),
            )
            "detail_tg_empty" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    subjectDetailTelegramPreview = DebugSubjectTelegramPreview(
                        streams = emptyList(),
                        bindings = emptyMap(),
                        openBindDialog = true,
                    ),
                ),
            )
            "detail_tg_full" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    subjectDetailTelegramPreview = DebugSubjectTelegramPreview(
                        streams = demoStreams,
                        bindings = mapOf("100:0" to "stress_long"),
                        openBindDialog = true,
                    ),
                ),
            )
            "detail_tg_card" -> DebugUiPreviewBridge.set(
                DebugUiPreviewOverrides(
                    subjectDetailTelegramPreview = DebugSubjectTelegramPreview(
                        streams = demoStreams,
                        bindings = mapOf("100:0" to "stress_long"),
                        openBindDialog = false,
                    ),
                ),
            )
        }
    }

    private fun extractStreamUris(intent: Intent): List<Uri> {
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val single: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(single)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val multi: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                multi.orEmpty()
            }
            else -> emptyList()
        }
    }

    private fun copySharedUriToCacheAttachment(uri: Uri, fallbackMime: String?): InboxAttachment? {
        // Confused-deputy protection: accept ONLY external content:// URIs, never file:// or our own FileProvider
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        val ownAuthority = "${packageName}.fileprovider"
        if (uri.authority.equals(ownAuthority, ignoreCase = true)) return null

        val mime = contentResolver.getType(uri) ?: fallbackMime.orEmpty().ifBlank { "application/octet-stream" }
        val displayName = resolveDisplayName(uri) ?: when {
            mime.startsWith("image/") -> "screenshot.jpg"
            mime.startsWith("audio/") -> "voice.ogg"
            else -> "attachment"
        }
        val safeLeaf = displayName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9А-Яа-яЁё._-]"), "_")
            .trim('.')
            .take(80)
            .ifBlank { "shared.bin" }

        val dir = File(cacheDir, SHARED_INBOX_DIR).apply { mkdirs() }
        val currentTotalBytes = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        if (currentTotalBytes >= MAX_TOTAL_SHARED_CACHE_BYTES) {
            cleanupExpiredSharedInboxCache(forceOldest = true)
        }

        val dest = File(dir, "${UUID.randomUUID()}_$safeLeaf")
        val copied = runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                var total = 0L
                dest.outputStream().use { output ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_SHARED_FILE_BYTES) {
                            error("Shared file exceeds 15 MB limit")
                        }
                        output.write(buf, 0, n)
                    }
                }
                total > 0L
            } ?: false
        }.getOrDefault(false)

        return if (copied) {
            InboxAttachment(
                uriString = Uri.fromFile(dest).toString(),
                displayName = displayName,
                mimeType = mime,
            )
        } else {
            dest.delete()
            null
        }
    }

    private fun cleanupExpiredSharedInboxCache(forceOldest: Boolean = false) {
        runCatching {
            val dir = File(cacheDir, SHARED_INBOX_DIR)
            if (!dir.isDirectory) return
            val cutoff = System.currentTimeMillis() - SHARED_FILE_TTL_MS
            val files = dir.listFiles()?.filter { it.isFile }.orEmpty().sortedBy { it.lastModified() }
            files.forEach { file ->
                if (file.lastModified() < cutoff) file.delete()
            }
            if (forceOldest) {
                var remainingBytes = dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                for (file in files) {
                    if (remainingBytes < MAX_TOTAL_SHARED_CACHE_BYTES / 2) break
                    if (file.exists()) {
                        remainingBytes -= file.length()
                        file.delete()
                    }
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        const val EXTRA_DEBUG_SEED_DEMO = "DEBUG_SEED_DEMO"
        private const val SHARED_INBOX_DIR = "shared_inbox"
        private const val MAX_SHARED_ATTACHMENTS = 4
        private const val MAX_SHARED_FILE_BYTES = 15L * 1024L * 1024L
        private const val MAX_TOTAL_SHARED_CACHE_BYTES = 48L * 1024L * 1024L
        private const val SHARED_FILE_TTL_MS = 24L * 60L * 60L * 1000L
    }
}
