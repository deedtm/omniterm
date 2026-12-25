package io.github.deedtm.omniterm.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.designsystem.theme.OmniTermTheme
import io.github.deedtm.omniterm.domain.model.AiJobState
import io.github.deedtm.omniterm.domain.model.DiagnosticLogEntry
import io.github.deedtm.omniterm.domain.model.InboxAttachment
import io.github.deedtm.omniterm.domain.model.InboxProposal
import io.github.deedtm.omniterm.domain.model.LlmProviderConfig
import io.github.deedtm.omniterm.domain.model.ProviderType
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramSyncResult
import io.github.deedtm.omniterm.domain.repository.AiJobTracker
import io.github.deedtm.omniterm.domain.repository.LlmSettingsRepository
import io.github.deedtm.omniterm.domain.repository.ProfileRepository
import io.github.deedtm.omniterm.domain.repository.SubjectRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import io.github.deedtm.omniterm.domain.usecase.ApplyInboxProposalsUseCase
import io.github.deedtm.omniterm.domain.usecase.GenerateAiStudyPlanUseCase
import io.github.deedtm.omniterm.domain.usecase.ParseInboxWithAiUseCase
import io.github.deedtm.omniterm.presentation.components.GlobalAiStatusBanner
import io.github.deedtm.omniterm.presentation.calendar.WeekCalendarScreen
import io.github.deedtm.omniterm.presentation.dashboard.DashboardScreen
import io.github.deedtm.omniterm.presentation.dashboard.InboxDialogState
import io.github.deedtm.omniterm.presentation.inbox.InboxIntakeDialog
import io.github.deedtm.omniterm.presentation.inbox.PendingInboxPayload
import io.github.deedtm.omniterm.presentation.inbox.SharedInboxHolder
import io.github.deedtm.omniterm.presentation.navigation.OmniTermRoute
import io.github.deedtm.omniterm.presentation.onboarding.OnboardingScreen
import io.github.deedtm.omniterm.presentation.settings.DiagnosticLogDialog
import io.github.deedtm.omniterm.presentation.settings.SettingsScreen
import io.github.deedtm.omniterm.presentation.subjects.SubjectDetailScreen
import io.github.deedtm.omniterm.presentation.subjects.SubjectsScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import java.util.UUID

sealed interface StartupDestinationState {
    data object Loading : StartupDestinationState
    data class Ready(
        val startRoute: String,
    ) : StartupDestinationState
}

class RootViewModel(
    profileRepository: ProfileRepository,
    private val subjectRepository: SubjectRepository,
    private val aiJobTracker: AiJobTracker,
    private val llmSettingsRepository: LlmSettingsRepository,
    private val telegramRepository: TelegramRepository,
    private val sharedInboxHolder: SharedInboxHolder,
    private val parseInboxWithAi: ParseInboxWithAiUseCase,
    private val applyInboxProposals: ApplyInboxProposalsUseCase,
    private val generateAiStudyPlan: GenerateAiStudyPlanUseCase,
    private val appUpdateRepository: io.github.deedtm.omniterm.domain.repository.AppUpdateRepository,
) : ViewModel() {
    private val _availableUpdate = MutableStateFlow<io.github.deedtm.omniterm.domain.model.AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<io.github.deedtm.omniterm.domain.model.AppUpdateInfo?> = _availableUpdate.asStateFlow()

    init {
        viewModelScope.launch {
            val res = appUpdateRepository.checkForUpdate()
            if (res is AppResult.Success && res.value.isUpdateAvailable) {
                _availableUpdate.value = res.value
            }
        }
    }

    fun dismissUpdateDialog() {
        _availableUpdate.value = null
    }
    val startupState: StateFlow<StartupDestinationState> = profileRepository.observeProfile()
        .map { profile ->
            StartupDestinationState.Ready(
                startRoute = if (profile.onboardingCompleted) {
                    OmniTermRoute.Dashboard.route
                } else {
                    OmniTermRoute.Onboarding.route
                },
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StartupDestinationState.Loading,
        )

    val autoApplyUpdates: StateFlow<Boolean> = telegramRepository.observeConfig()
        .map { it.autoApplyUpdates }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val subjects: StateFlow<List<Subject>> = subjectRepository.observeSubjects(includeArchived = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val llmConfig: StateFlow<LlmProviderConfig> = llmSettingsRepository.observeConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LlmProviderConfig())

    val aiJobState: StateFlow<AiJobState> = aiJobTracker.state

    val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> = llmSettingsRepository.observeDiagnosticLogs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val incomingPayload: StateFlow<PendingInboxPayload?> = sharedInboxHolder.pendingPayload
    val incomingTelegramSync: StateFlow<TelegramSyncResult?> = sharedInboxHolder.pendingTelegramResult
    val incomingRoute: StateFlow<String?> = sharedInboxHolder.pendingNavigationRoute

    fun consumeIncomingRoute(): String? = sharedInboxHolder.consumeRoute()

    private val _sharedInboxState = MutableStateFlow(InboxDialogState())
    val sharedInboxState: StateFlow<InboxDialogState> = _sharedInboxState.asStateFlow()

    private var pendingTelegramWatermarks: Map<String, Long> = emptyMap()
    private var inboxSessionGeneration: Long = 0L

    fun openIncomingPayloadIfPresent() {
        val payload = sharedInboxHolder.consumePayload() ?: return
        inboxSessionGeneration++
        pendingTelegramWatermarks = emptyMap()
        _sharedInboxState.value = InboxDialogState(
            isOpen = true,
            initialText = payload.text,
            initialAttachments = payload.attachments,
            hintTitle = payload.hintTitle,
        )
    }

    fun openIncomingTelegramIfPresent() {
        val tg = sharedInboxHolder.consumeTelegramResult() ?: return
        val parseRes = tg.parseResult ?: return
        inboxSessionGeneration++
        pendingTelegramWatermarks = tg.watermarkUpdates
        val header = "Telegram «${tg.folderTitle}» · чатов: ${tg.chatsScanned}, топиков: ${tg.topicsScanned}, " +
            "важных: ${tg.keptMessagesCount}/${tg.rawMessagesScanned}"
        val summary = listOf(header, parseRes.summary).filter { it.isNotBlank() }.joinToString("\n")
        _sharedInboxState.value = InboxDialogState(
            isOpen = true,
            initialText = "",
            isParsing = false,
            parseError = null,
            parseResult = parseRes.copy(summary = summary),
        )
    }

    fun openBlankInbox() {
        inboxSessionGeneration++
        pendingTelegramWatermarks = emptyMap()
        _sharedInboxState.value = InboxDialogState(isOpen = true)
    }

    fun dismissSharedInbox() {
        inboxSessionGeneration++
        pendingTelegramWatermarks = emptyMap()
        _sharedInboxState.value = InboxDialogState()
    }

    fun parseSharedInbox(
        rawText: String,
        attachments: List<InboxAttachment>,
        provider: ProviderType?,
        modelId: String?,
    ) {
        if (aiJobTracker.state.value is AiJobState.Running) return
        val parseGen = ++inboxSessionGeneration
        viewModelScope.launch {
            _sharedInboxState.value = _sharedInboxState.value.copy(isParsing = true, parseError = null)
            try {
                val autoApply = autoApplyUpdates.value
                val outcome = aiJobTracker.runWithKeepAlive(
                    label = "Разбор вброса",
                    notifyTitle = "OmniTerm · вброс обработан",
                    summarize = { it.second },
                ) {
                    when (val res = parseInboxWithAi(rawText, provider, modelId, attachments)) {
                        is AppResult.Success -> {
                            val parsed = res.value
                            if (autoApply) {
                                val applied = if (parsed.proposals.isNotEmpty()) applyInboxProposals(parsed.proposals) else null
                                when {
                                    applied is AppResult.Failure -> Triple(
                                        _sharedInboxState.value.copy(
                                            isParsing = false,
                                            parseError = applied.error.message,
                                            parseResult = parsed,
                                        ),
                                        applied.error.message,
                                        applied.error.message,
                                    )
                                    applied is AppResult.Success && applied.value > 0 -> {
                                        generateAiStudyPlan(forceRegenerate = true)
                                        Triple(InboxDialogState(), "Применено: ${applied.value}", null)
                                    }
                                    else -> Triple(InboxDialogState(), parsed.summary.ifBlank { "Готово" }, null)
                                }
                            } else {
                                Triple(
                                    _sharedInboxState.value.copy(
                                        isParsing = false,
                                        parseError = null,
                                        parseResult = parsed,
                                    ),
                                    "Распознано действий: ${parsed.proposals.size}",
                                    null,
                                )
                            }
                        }
                        is AppResult.Failure -> Triple(
                            _sharedInboxState.value.copy(
                                isParsing = false,
                                parseError = res.error.message,
                            ),
                            res.error.message,
                            res.error.message,
                        )
                    }
                }
                if (inboxSessionGeneration == parseGen) {
                    _sharedInboxState.value = outcome.first
                }
            } finally {
                if (inboxSessionGeneration == parseGen && _sharedInboxState.value.isParsing) {
                    _sharedInboxState.value = _sharedInboxState.value.copy(isParsing = false)
                }
            }
        }
    }

    fun applySharedInbox(proposals: List<InboxProposal>, refreshAiAfter: Boolean) {
        val watermarks = pendingTelegramWatermarks
        val applyGen = inboxSessionGeneration
        viewModelScope.launch {
            when (val res = applyInboxProposals(proposals)) {
                is AppResult.Success -> {
                    if (watermarks.isNotEmpty()) {
                        telegramRepository.commitWatermarks(watermarks)
                    }
                    if (inboxSessionGeneration == applyGen) {
                        pendingTelegramWatermarks = emptyMap()
                        _sharedInboxState.value = InboxDialogState()
                    }
                    if (res.value > 0 && refreshAiAfter) {
                        generateAiStudyPlan(forceRegenerate = true)
                    }
                }
                is AppResult.Failure -> {
                    if (inboxSessionGeneration == applyGen) {
                        _sharedInboxState.value = _sharedInboxState.value.copy(
                            isParsing = false,
                            parseError = res.error.message,
                        )
                    }
                }
            }
        }
    }

    fun cancelAiJob() = aiJobTracker.cancelActive()

    fun dismissAiBanner() = aiJobTracker.dismiss()

    fun clearLogs() {
        viewModelScope.launch { llmSettingsRepository.clearDiagnosticLogs() }
    }
}

@Composable
fun OmniTermRootUi(
    rootViewModel: RootViewModel = koinViewModel(),
) {
    val startup by rootViewModel.startupState.collectAsStateWithLifecycle()
    val aiJobState by rootViewModel.aiJobState.collectAsStateWithLifecycle()
    val diagnosticLogs by rootViewModel.diagnosticLogs.collectAsStateWithLifecycle()
    val incomingPayload by rootViewModel.incomingPayload.collectAsStateWithLifecycle()
    val incomingTelegram by rootViewModel.incomingTelegramSync.collectAsStateWithLifecycle()
    val incomingRoute by rootViewModel.incomingRoute.collectAsStateWithLifecycle()
    val sharedInbox by rootViewModel.sharedInboxState.collectAsStateWithLifecycle()
    val autoApply by rootViewModel.autoApplyUpdates.collectAsStateWithLifecycle()
    val availableUpdate by rootViewModel.availableUpdate.collectAsStateWithLifecycle()
    var showGlobalLogs by remember { mutableStateOf(false) }

    LaunchedEffect(incomingPayload) {
        if (incomingPayload != null) {
            rootViewModel.openIncomingPayloadIfPresent()
        }
    }

    LaunchedEffect(incomingTelegram) {
        if (incomingTelegram != null) {
            rootViewModel.openIncomingTelegramIfPresent()
        }
    }

    when (val s = startup) {
        StartupDestinationState.Loading -> {
            OmniTermTheme {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        is StartupDestinationState.Ready -> OmniTermTheme {
            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = backStackEntry?.destination
            val currentRoute = currentDestination?.route
            val context = androidx.compose.ui.platform.LocalContext.current
            var askedNotifPerm by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { _ -> }

            LaunchedEffect(currentRoute, askedNotifPerm) {
                if (!askedNotifPerm &&
                    currentRoute != null &&
                    currentRoute != OmniTermRoute.Onboarding.route &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                ) {
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.POST_NOTIFICATIONS,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    askedNotifPerm = true
                    if (!granted) {
                        notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            val topTabs = listOf(
                Triple(OmniTermRoute.Dashboard, "Сегодня", Icons.Outlined.Dashboard),
                Triple(OmniTermRoute.Week, "Неделя", Icons.Outlined.CalendarMonth),
                Triple(OmniTermRoute.Subjects, "Курсы", Icons.Outlined.Book),
                Triple(OmniTermRoute.Settings, "Настройки", Icons.Outlined.Settings),
            )
            val showBottomBar = currentRoute in topTabs.map { it.first.route }
            val showGlobalInboxFab = currentRoute in listOf(
                OmniTermRoute.Dashboard.route,
                OmniTermRoute.Week.route,
                OmniTermRoute.Subjects.route,
            )
            val showAiBanner = currentRoute != OmniTermRoute.Onboarding.route

            fun navigateToTopTab(route: String) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            LaunchedEffect(incomingRoute, currentRoute) {
                if (currentRoute != null && currentRoute != OmniTermRoute.Onboarding.route && incomingRoute != null) {
                    val target = rootViewModel.consumeIncomingRoute() ?: return@LaunchedEffect
                    when {
                        target == OmniTermRoute.Week.route ||
                            target == OmniTermRoute.Dashboard.route ||
                            target == OmniTermRoute.Subjects.route ||
                            target == OmniTermRoute.Settings.route -> navigateToTopTab(target)
                        else -> navController.navigate(target) { launchSingleTop = true }
                    }
                }
            }

            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                floatingActionButton = {
                    if (showGlobalInboxFab) {
                        ExtendedFloatingActionButton(
                            onClick = { rootViewModel.openBlankInbox() },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                            text = { Text("Вброс", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) },
                        )
                    }
                },
                bottomBar = {
                    Column {
                        if (showAiBanner) {
                            GlobalAiStatusBanner(
                                state = aiJobState,
                                onCancel = rootViewModel::cancelAiJob,
                                onDismiss = rootViewModel::dismissAiBanner,
                                onOpenLogs = { showGlobalLogs = true },
                                modifier = if (!showBottomBar) Modifier.navigationBarsPadding() else Modifier,
                            )
                        }
                        if (showBottomBar) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                topTabs.forEach { (route, label, icon) ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == route.route } == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTopTab(route.route) },
                                        colors = NavigationBarItemDefaults.colors(
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                        ),
                                        icon = { Icon(icon, contentDescription = label) },
                                        label = {
                                            Text(
                                                text = label,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = s.startRoute,
                    modifier = Modifier
                        .padding(bottom = innerPadding.calculateBottomPadding())
                        .consumeWindowInsets(innerPadding),
                ) {
                    composable(OmniTermRoute.Onboarding.route) {
                        OnboardingScreen(
                            onFinished = {
                                navController.navigate(OmniTermRoute.Dashboard.route) {
                                    popUpTo(OmniTermRoute.Onboarding.route) { inclusive = true }
                                }
                            },
                        )
                    }
                    composable(OmniTermRoute.Dashboard.route) {
                        DashboardScreen(
                            onOpenSubject = { id ->
                                navController.navigate(OmniTermRoute.SubjectDetail.create(id))
                            },
                            onOpenSubjectsTab = { navigateToTopTab(OmniTermRoute.Subjects.route) },
                        )
                    }
                    composable(OmniTermRoute.Week.route) {
                        WeekCalendarScreen(
                            onOpenSubject = { id ->
                                navController.navigate(OmniTermRoute.SubjectDetail.create(id))
                            },
                        )
                    }
                    composable(OmniTermRoute.Subjects.route) {
                        SubjectsScreen(
                            onOpenSubject = { id ->
                                navController.navigate(OmniTermRoute.SubjectDetail.create(id))
                            },
                        )
                    }
                    composable(
                        route = OmniTermRoute.SubjectDetail.route,
                        arguments = listOf(navArgument("subjectId") { type = NavType.StringType }),
                    ) { entry ->
                        val subjectId = entry.arguments?.getString("subjectId").orEmpty()
                        SubjectDetailScreen(
                            subjectId = subjectId,
                            onBack = { navController.popBackStack() },
                        )
                    }
                    composable(OmniTermRoute.Settings.route) {
                        SettingsScreen()
                    }
                }
                if (showGlobalLogs) {
                    DiagnosticLogDialog(
                        logs = diagnosticLogs,
                        onClear = rootViewModel::clearLogs,
                        onDismiss = { showGlobalLogs = false },
                    )
                }
                if (sharedInbox.isOpen) {
                    InboxIntakeDialog(
                        initialText = sharedInbox.initialText,
                        initialAttachments = sharedInbox.initialAttachments,
                        hintTitle = sharedInbox.hintTitle,
                        autoApply = autoApply,
                        isParsing = sharedInbox.isParsing,
                        parseError = sharedInbox.parseError,
                        parseResult = sharedInbox.parseResult,
                        onParseWithAi = rootViewModel::parseSharedInbox,
                        onApplyProposals = rootViewModel::applySharedInbox,
                        onDismiss = rootViewModel::dismissSharedInbox,
                    )
                }
                availableUpdate?.let { upd ->
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = rootViewModel::dismissUpdateDialog,
                        title = { Text("Доступно обновление v${upd.latestVersion}") },
                        text = {
                            Column {
                                Text(
                                    text = "Текущая версия: v${upd.currentVersion}" +
                                        (upd.matchedAbi?.let { " · APK для $it" }.orEmpty()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (upd.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = "\n${upd.releaseNotes.take(450)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    val targetUrl = upd.apkDownloadUrl ?: upd.releasePageUrl
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(targetUrl),
                                    )
                                    runCatching { context.startActivity(intent) }
                                    rootViewModel.dismissUpdateDialog()
                                },
                            ) { Text("Скачать APK", maxLines = 1, softWrap = false) }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(
                                onClick = rootViewModel::dismissUpdateDialog,
                            ) { Text("Позже", maxLines = 1, softWrap = false) }
                        },
                    )
                }
            }
        }
    }
}
