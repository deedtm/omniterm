package io.github.deedtm.omniterm.data.telegram

import dev.g000sha256.tdl.TdlClient
import dev.g000sha256.tdl.TdlResult
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeCall
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeFirebaseAndroid
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeFlashCall
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeFragment
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeMissedCall
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeSms
import dev.g000sha256.tdl.dto.AuthenticationCodeTypeTelegramMessage
import dev.g000sha256.tdl.dto.AuthorizationState
import dev.g000sha256.tdl.dto.AuthorizationStateClosed
import dev.g000sha256.tdl.dto.AuthorizationStateClosing
import dev.g000sha256.tdl.dto.AuthorizationStateLoggingOut
import dev.g000sha256.tdl.dto.AuthorizationStateReady
import dev.g000sha256.tdl.dto.AuthorizationStateWaitCode
import dev.g000sha256.tdl.dto.AuthorizationStateWaitEmailAddress
import dev.g000sha256.tdl.dto.AuthorizationStateWaitEmailCode
import dev.g000sha256.tdl.dto.AuthorizationStateWaitOtherDeviceConfirmation
import dev.g000sha256.tdl.dto.AuthorizationStateWaitPassword
import dev.g000sha256.tdl.dto.AuthorizationStateWaitPhoneNumber
import dev.g000sha256.tdl.dto.AuthorizationStateWaitRegistration
import dev.g000sha256.tdl.dto.AuthorizationStateWaitTdlibParameters
import dev.g000sha256.tdl.dto.ChatListFolder
import dev.g000sha256.tdl.dto.ChatTypeSupergroup
import dev.g000sha256.tdl.dto.ConnectionState
import dev.g000sha256.tdl.dto.ConnectionStateConnecting
import dev.g000sha256.tdl.dto.ConnectionStateConnectingToProxy
import dev.g000sha256.tdl.dto.ConnectionStateReady
import dev.g000sha256.tdl.dto.ConnectionStateUpdating
import dev.g000sha256.tdl.dto.ConnectionStateWaitingForNetwork
import dev.g000sha256.tdl.dto.FormattedText
import dev.g000sha256.tdl.dto.Message
import dev.g000sha256.tdl.dto.MessageDocument
import dev.g000sha256.tdl.dto.MessagePhoto
import dev.g000sha256.tdl.dto.MessageReplyToMessage
import dev.g000sha256.tdl.dto.MessageSenderChat
import dev.g000sha256.tdl.dto.MessageSenderUser
import dev.g000sha256.tdl.dto.MessageText
import dev.g000sha256.tdl.dto.MessageVideo
import dev.g000sha256.tdl.dto.PhoneNumberAuthenticationSettings
import dev.g000sha256.tdl.dto.ResendCodeReasonUserRequest
import dev.g000sha256.tdl.dto.TextEntityTypeTextUrl
import io.github.deedtm.omniterm.core.coroutines.DispatcherProvider
import io.github.deedtm.omniterm.core.result.AppError
import io.github.deedtm.omniterm.core.result.AppResult
import io.github.deedtm.omniterm.data.diagnostics.DiagnosticLogger
import io.github.deedtm.omniterm.data.local.db.SubjectDao
import io.github.deedtm.omniterm.data.local.db.toDomain
import io.github.deedtm.omniterm.data.local.security.PreferencesStore
import io.github.deedtm.omniterm.domain.engine.TelegramFloodFilter
import io.github.deedtm.omniterm.domain.engine.TelegramStreamMatcher
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramAuthStep
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.domain.model.TelegramFolderItem
import io.github.deedtm.omniterm.domain.model.TelegramRawMessage
import io.github.deedtm.omniterm.domain.model.TelegramReplyContext
import io.github.deedtm.omniterm.domain.model.TelegramStatus
import io.github.deedtm.omniterm.domain.model.TelegramSyncResult
import io.github.deedtm.omniterm.domain.repository.SourceRepository
import io.github.deedtm.omniterm.domain.repository.TelegramRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.deedtm.omniterm.core.time.DateTimeUtils
import io.github.deedtm.omniterm.data.platform.PlatformEnvironment
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * Strictly READ-ONLY TDLib client integration for scanning a user's chosen Telegram study folder,
 * including Forum Supergroups (multiple topics per chat), filtering out flood locally (0 tokens),
 * and handing only important updates to the Inbox AI pipeline.
 *
 * Never sends messages, never modifies chats, and never marks chats as read.
 */
class TelegramTdLibRepository(
    private val platform: PlatformEnvironment,
    private val dispatchers: DispatcherProvider,
    private val preferencesStore: PreferencesStore,
    private val subjectDao: SubjectDao,
    private val sourceRepository: SourceRepository,
    private val logger: DiagnosticLogger,
) : TelegramRepository {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val clientMutex = Mutex()

    @Volatile
    private var client: TdlClient? = null
    private var collectorJobs: List<Job> = emptyList()

    private val _status = MutableStateFlow(TelegramStatus())
    override val status: StateFlow<TelegramStatus> = _status.asStateFlow()

    override fun observeConfig(): Flow<TelegramConfig> = preferencesStore.observeTelegramConfig()

    override suspend fun hasApiHash(): Boolean = preferencesStore.getTelegramApiHash().isNotBlank()

    override suspend fun saveCredentialsAndStart(apiId: Int, apiHash: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            if (apiId <= 0 || apiHash.trim().length < 16) {
                return@withContext AppResult.Failure(
                    AppError.Parse("Укажи корректные API ID (число) и API Hash с my.telegram.org"),
                )
            }
            val currentCfg = preferencesStore.observeTelegramConfig().first()
            preferencesStore.saveTelegramConfig(currentCfg.copy(apiId = apiId))
            preferencesStore.saveTelegramApiHash(apiHash.trim())
            ensureStarted(apiId, apiHash.trim())
        }

    override suspend fun connectIfConfigured(): AppResult<Unit> = withContext(dispatchers.io) {
        val cfg = preferencesStore.observeTelegramConfig().first()
        val hash = preferencesStore.getTelegramApiHash()
        if (cfg.apiId <= 0 || hash.isBlank()) {
            return@withContext AppResult.Success(Unit)
        }
        ensureStarted(cfg.apiId, hash)
    }

    override suspend fun submitPhone(phone: String): AppResult<Unit> = withContext(dispatchers.io) {
        val cleaned = phone.trim()
        if (cleaned.length < 7) {
            return@withContext AppResult.Failure(AppError.Parse("Введи номер в международном формате (+7...)"))
        }
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Клиент Telegram не запущен"))
        val settings = PhoneNumberAuthenticationSettings(
            allowFlashCall = false,
            allowMissedCall = false,
            isCurrentPhoneNumber = false,
            hasUnknownPhoneNumber = false,
            allowSmsRetrieverApi = false,
            firebaseAuthenticationSettings = null,
            authenticationTokens = emptyArray(),
        )
        logger.info("Telegram", "Отправка номера телефона в TDLib (сеть: ${_status.value.connectionLabel})")
        when (val res = td.setAuthenticationPhoneNumber(cleaned, settings)) {
            is TdlResult.Success -> {
                logger.info("Telegram", "setAuthenticationPhoneNumber принят сервером")
                AppResult.Success(Unit)
            }
            is TdlResult.Failure -> {
                logger.error("Telegram", "Ошибка отправки номера: ${res.code} ${res.message}")
                AppResult.Failure(AppError.Network("Telegram (${res.code}): ${res.message}"))
            }
        }
    }

    override suspend fun requestQrLogin(): AppResult<Unit> = withContext(dispatchers.io) {
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Клиент Telegram не запущен"))
        logger.info("Telegram", "Запрос QR-входа (requestQrCodeAuthentication)")
        when (val res = td.requestQrCodeAuthentication(longArrayOf())) {
            is TdlResult.Success -> AppResult.Success(Unit)
            is TdlResult.Failure -> {
                logger.error("Telegram", "Ошибка QR-входа: ${res.code} ${res.message}")
                AppResult.Failure(AppError.Network("Telegram (${res.code}): ${res.message}"))
            }
        }
    }

    override suspend fun resendCode(): AppResult<Unit> = withContext(dispatchers.io) {
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Клиент Telegram не запущен"))
        logger.info("Telegram", "Повторный запрос кода (resendAuthenticationCode)")
        when (val res = td.resendAuthenticationCode(ResendCodeReasonUserRequest())) {
            is TdlResult.Success -> AppResult.Success(Unit)
            is TdlResult.Failure -> {
                logger.error("Telegram", "Ошибка повторной отправки кода: ${res.code} ${res.message}")
                AppResult.Failure(AppError.Network("Telegram (${res.code}): ${res.message}"))
            }
        }
    }

    override suspend fun submitCode(code: String): AppResult<Unit> = withContext(dispatchers.io) {
        val cleaned = code.trim()
        if (cleaned.isEmpty()) {
            return@withContext AppResult.Failure(AppError.Parse("Введи код подтверждения"))
        }
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Клиент Telegram не запущен"))
        when (val res = td.checkAuthenticationCode(cleaned)) {
            is TdlResult.Success -> AppResult.Success(Unit)
            is TdlResult.Failure -> {
                logger.error("Telegram", "Ошибка кода: ${res.code} ${res.message}")
                AppResult.Failure(AppError.Network("Telegram: ${res.message}"))
            }
        }
    }

    override suspend fun submitPassword(password: String): AppResult<Unit> = withContext(dispatchers.io) {
        if (password.isEmpty()) {
            return@withContext AppResult.Failure(AppError.Parse("Введи облачный пароль"))
        }
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Клиент Telegram не запущен"))
        when (val res = td.checkAuthenticationPassword(password)) {
            is TdlResult.Success -> AppResult.Success(Unit)
            is TdlResult.Failure -> {
                logger.error("Telegram", "Ошибка пароля 2FA: ${res.code} ${res.message}")
                AppResult.Failure(AppError.Network("Telegram: ${res.message}"))
            }
        }
    }

    override suspend fun selectFolder(folderId: Int?, folderTitle: String) {
        val current = preferencesStore.observeTelegramConfig().first()
        preferencesStore.saveTelegramConfig(
            current.copy(
                selectedFolderId = folderId,
                selectedFolderTitle = folderTitle.trim(),
            ),
        )
        scope.launch { loadFolderStreams() }
    }

    override suspend fun updateLookbackDays(days: Int) {
        val safeDays = days.coerceIn(1, 30)
        val current = preferencesStore.observeTelegramConfig().first()
        preferencesStore.saveTelegramConfig(current.copy(lookbackDays = safeDays))
    }

    override suspend fun setAutoApplyUpdates(enabled: Boolean) {
        val current = preferencesStore.observeTelegramConfig().first()
        preferencesStore.saveTelegramConfig(current.copy(autoApplyUpdates = enabled))
    }

    override suspend fun setStreamBinding(streamKey: String, subjectId: String?) {
        val current = preferencesStore.observeTelegramConfig().first()
        val updated = current.chatSubjectBindings.toMutableMap()
        if (subjectId.isNullOrBlank()) {
            updated.remove(streamKey)
        } else {
            updated[streamKey] = subjectId
        }
        preferencesStore.saveTelegramConfig(current.copy(chatSubjectBindings = updated))
    }

    override suspend fun autoBindStreams(subjects: List<Subject>): AppResult<Int> = withContext(dispatchers.io) {
        val cfg = preferencesStore.observeTelegramConfig().first()
        val streams = _status.value.streams.ifEmpty { cfg.cachedStreams }
        if (streams.isEmpty()) {
            val loaded = loadFolderStreams()
            if (loaded is AppResult.Failure) return@withContext loaded
        }
        val latestCfg = preferencesStore.observeTelegramConfig().first()
        val latestStreams = _status.value.streams.ifEmpty { latestCfg.cachedStreams }
        val activeSubjects = subjects.ifEmpty { subjectDao.getActiveSubjects().map { it.toDomain() } }
        val matched = TelegramStreamMatcher.autoBind(
            streams = latestStreams,
            subjects = activeSubjects,
            existingBindings = latestCfg.chatSubjectBindings,
        )
        val newlyBound = matched.size - latestCfg.chatSubjectBindings.size
        preferencesStore.saveTelegramConfig(latestCfg.copy(chatSubjectBindings = matched))
        AppResult.Success(newlyBound.coerceAtLeast(0))
    }

    override suspend fun loadFolderStreams(): AppResult<List<TelegramChatStream>> = withContext(dispatchers.io) {
        val started = connectIfConfigured()
        if (started is AppResult.Failure) return@withContext started
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Telegram не подключён"))
        if (_status.value.step != TelegramAuthStep.READY) {
            return@withContext AppResult.Failure(AppError.Network("Сначала заверши вход в Telegram"))
        }

        val cfg = preferencesStore.observeTelegramConfig().first()
        val folders = _status.value.folders
        val resolvedFolder = cfg.selectedFolderId?.let { id -> folders.firstOrNull { it.id == id } }
            ?: cfg.selectedFolderTitle.trim().takeIf { it.isNotEmpty() }?.let { wanted ->
                folders.firstOrNull { it.title.equals(wanted, ignoreCase = true) }
                    ?: folders.firstOrNull { it.title.contains(wanted, ignoreCase = true) }
            }
            ?: return@withContext AppResult.Failure(AppError.Parse("Сначала выбери учебную папку"))

        val chatList = ChatListFolder(resolvedFolder.id)
        runCatching { td.loadChats(chatList, 60) }
        delay(250L)

        val chatIds = linkedSetOf<Long>()
        when (val chatsRes = td.getChats(chatList, 60)) {
            is TdlResult.Success -> chatsRes.result.chatIds.forEach { chatIds.add(it) }
            is TdlResult.Failure -> logger.warn("Telegram", "loadFolderStreams getChats: ${chatsRes.message}")
        }
        when (val folderRes = td.getChatFolder(resolvedFolder.id)) {
            is TdlResult.Success -> {
                val excluded = folderRes.result.excludedChatIds.toSet()
                folderRes.result.pinnedChatIds.forEach { if (it !in excluded) chatIds.add(it) }
                folderRes.result.includedChatIds.forEach { if (it !in excluded) chatIds.add(it) }
            }
            is TdlResult.Failure -> logger.warn("Telegram", "loadFolderStreams getChatFolder: ${folderRes.message}")
        }

        val discovered = mutableListOf<TelegramChatStream>()
        for (chatId in chatIds.take(40)) {
            val chat = (td.getChat(chatId) as? TdlResult.Success)?.result ?: continue
            val chatTitle = chat.title.ifBlank { "Чат $chatId" }
            val isForum = when (val chatType = chat.type) {
                is ChatTypeSupergroup -> (td.getSupergroup(chatType.supergroupId) as? TdlResult.Success)?.result?.isForum == true
                else -> false
            }
            if (isForum) {
                val topics = (td.getForumTopics(chatId, "", 0, 0L, 0, 30) as? TdlResult.Success)
                    ?.result?.topics?.filter { !it.info.isHidden }?.take(25).orEmpty()
                if (topics.isNotEmpty()) {
                    topics.forEach { t ->
                        val tid = t.info.forumTopicId
                        discovered.add(
                            TelegramChatStream(
                                streamKey = "$chatId:$tid",
                                chatId = chatId,
                                chatTitle = chatTitle,
                                topicId = tid,
                                topicTitle = t.info.name.ifBlank { "Топик #$tid" },
                            ),
                        )
                    }
                    continue
                }
            }
            discovered.add(
                TelegramChatStream(
                    streamKey = "$chatId:0",
                    chatId = chatId,
                    chatTitle = chatTitle,
                ),
            )
        }

        val subjects = subjectDao.getActiveSubjects().map { it.toDomain() }
        val latestCfg = preferencesStore.observeTelegramConfig().first()
        val updatedBindings = TelegramStreamMatcher.autoBind(
            streams = discovered,
            subjects = subjects,
            existingBindings = latestCfg.chatSubjectBindings,
        )
        preferencesStore.saveTelegramConfig(
            latestCfg.copy(
                cachedStreams = discovered,
                chatSubjectBindings = updatedBindings,
            ),
        )
        _status.update { it.copy(streams = discovered) }
        AppResult.Success(discovered)
    }

    override suspend fun refreshFolders(): AppResult<List<TelegramFolderItem>> = withContext(dispatchers.io) {
        val started = connectIfConfigured()
        if (started is AppResult.Failure) return@withContext started
        val td = client ?: return@withContext AppResult.Failure(AppError.Network("Telegram не подключён"))
        if (_status.value.step != TelegramAuthStep.READY) {
            return@withContext AppResult.Failure(AppError.Network("Сначала заверши вход в Telegram"))
        }
        runCatching { td.loadChats(null, 50) }
        delay(350L)
        AppResult.Success(_status.value.folders)
    }

    override suspend fun logoutAndDisconnect(): AppResult<Unit> = withContext(dispatchers.io) {
        clientMutex.withLock {
            val td = client
            if (td != null) {
                runCatching { td.logOut() }
                runCatching { td.close() }
            }
            collectorJobs.forEach { it.cancel() }
            collectorJobs = emptyList()
            client = null
        }
        preferencesStore.clearTelegramSessionData()
        platform.clearTdLibDirectories()
        _status.value = TelegramStatus(step = TelegramAuthStep.DISCONNECTED)
        logger.info("Telegram", "Сессия Telegram отключена и локальный кэш очищен")
        AppResult.Success(Unit)
    }

    override suspend fun commitWatermarks(watermarks: Map<String, Long>) {
        if (watermarks.isEmpty()) return
        val existing = preferencesStore.getTelegramWatermarks().toMutableMap()
        watermarks.forEach { (streamKey, msgId) ->
            val prev = existing[streamKey] ?: 0L
            if (msgId > prev) existing[streamKey] = msgId
        }
        preferencesStore.saveTelegramWatermarks(existing)
        val cfg = preferencesStore.observeTelegramConfig().first()
        preferencesStore.saveTelegramConfig(cfg.copy(lastSyncedEpochMs = DateTimeUtils.currentEpochMillis()))
    }

    override suspend fun syncSelectedFolder(resetWatermarks: Boolean): AppResult<TelegramSyncResult> =
        withContext(dispatchers.io) {
            val started = connectIfConfigured()
            if (started is AppResult.Failure) return@withContext started
            val td = client ?: return@withContext AppResult.Failure(
                AppError.Network("Telegram не настроен. Подключи его в «Настройках»."),
            )

            var waitAttempts = 0
            while (_status.value.step == TelegramAuthStep.INITIALIZING && waitAttempts < 20) {
                delay(200L)
                waitAttempts++
            }
            if (_status.value.step != TelegramAuthStep.READY) {
                return@withContext AppResult.Failure(
                    AppError.Network("Telegram не авторизован (${_status.value.step.labelRu}). Заверши вход в «Настройках»."),
                )
            }

            val cfg = preferencesStore.observeTelegramConfig().first()
            val folders = _status.value.folders
            val resolvedFolder = cfg.selectedFolderId?.let { id -> folders.firstOrNull { it.id == id } }
                ?: cfg.selectedFolderTitle.trim().takeIf { it.isNotEmpty() }?.let { wanted ->
                    folders.firstOrNull { it.title.equals(wanted, ignoreCase = true) }
                        ?: folders.firstOrNull { it.title.contains(wanted, ignoreCase = true) }
                }

            if (resolvedFolder == null) {
                val hint = if (folders.isEmpty()) {
                    "Список папок Telegram пока пуст — нажми «Обновить папки» в Настройках."
                } else {
                    "Папка «${cfg.selectedFolderTitle}» не найдена. Доступные папки: ${folders.joinToString { it.title }}"
                }
                return@withContext AppResult.Failure(AppError.Parse(hint))
            }

            logger.info("Telegram", "Начато сканирование папки «${resolvedFolder.title}» (id=${resolvedFolder.id})")

            val chatList = ChatListFolder(resolvedFolder.id)
            runCatching { td.loadChats(chatList, 60) }
            delay(250L)

            val chatIds = linkedSetOf<Long>()
            when (val chatsRes = td.getChats(chatList, 60)) {
                is TdlResult.Success -> chatsRes.result.chatIds.forEach { chatIds.add(it) }
                is TdlResult.Failure -> logger.warn("Telegram", "getChats(folder): ${chatsRes.message}")
            }
            when (val folderRes = td.getChatFolder(resolvedFolder.id)) {
                is TdlResult.Success -> {
                    val excluded = folderRes.result.excludedChatIds.toSet()
                    folderRes.result.pinnedChatIds.forEach { if (it !in excluded) chatIds.add(it) }
                    folderRes.result.includedChatIds.forEach { if (it !in excluded) chatIds.add(it) }
                }
                is TdlResult.Failure -> logger.warn("Telegram", "getChatFolder: ${folderRes.message}")
            }

            if (chatIds.isEmpty()) {
                return@withContext AppResult.Failure(
                    AppError.Parse("В папке «${resolvedFolder.title}» не найдено ни одного чата."),
                )
            }

            val savedWatermarks = if (resetWatermarks) emptyMap() else preferencesStore.getTelegramWatermarks()
            val lookbackCutoffSec = ((DateTimeUtils.currentEpochMillis() / 1000L) - cfg.lookbackDays.coerceIn(1, 30) * 86_400L).toInt()

            val collectedMessages = mutableListOf<TelegramRawMessage>()
            val discoveredStreams = mutableListOf<TelegramChatStream>()
            var chatsScanned = 0
            var topicsScanned = 0

            for (chatId in chatIds.take(40)) {
                val chat = when (val c = td.getChat(chatId)) {
                    is TdlResult.Success -> c.result
                    is TdlResult.Failure -> continue
                }
                chatsScanned++
                val chatTitle = chat.title.ifBlank { "Чат $chatId" }
                val adminInfo = fetchChatAdminInfo(td, chatId)
                val knownMessagesById = HashMap<Long, Message>()

                val isForum = when (val chatType = chat.type) {
                    is ChatTypeSupergroup -> {
                        when (val sg = td.getSupergroup(chatType.supergroupId)) {
                            is TdlResult.Success -> sg.result.isForum
                            is TdlResult.Failure -> false
                        }
                    }
                    else -> false
                }

                if (isForum) {
                    val topicsResult = td.getForumTopics(chatId, "", 0, 0L, 0, 30)
                    val topics = (topicsResult as? TdlResult.Success)?.result?.topics?.toList().orEmpty()
                    val activeTopics = topics
                        .filter { !it.info.isHidden }
                        .take(25)

                    if (activeTopics.isNotEmpty()) {
                        for (topic in activeTopics) {
                            val topicId = topic.info.forumTopicId
                            val topicName = topic.info.name.ifBlank { "Топик #$topicId" }
                            topicsScanned++
                            val streamKey = "$chatId:$topicId"
                            discoveredStreams.add(
                                TelegramChatStream(
                                    streamKey = streamKey,
                                    chatId = chatId,
                                    chatTitle = chatTitle,
                                    topicId = topicId,
                                    topicTitle = topicName,
                                ),
                            )
                            val lastSeenId = savedWatermarks[streamKey] ?: 0L

                            val historyRes = td.getForumTopicHistory(chatId, topicId, 0L, 0, 25)
                            val msgs = (historyRes as? TdlResult.Success)?.result?.messages?.filterNotNull().orEmpty()
                            msgs.forEach { knownMessagesById[it.id] = it }
                            for (m in msgs) {
                                if (!isFreshMessage(m, lastSeenId, lookbackCutoffSec)) continue
                                val text = extractReadableText(m)
                                if (text.isBlank()) continue
                                val (isAdmin, role) = resolveSenderRole(m, adminInfo)
                                val replyChain = if (isAdmin) {
                                    resolveReplyChain(td, chatId, m, adminInfo, knownMessagesById)
                                } else {
                                    emptyList()
                                }
                                collectedMessages.add(
                                    TelegramRawMessage(
                                        chatId = chatId,
                                        chatTitle = chatTitle,
                                        topicId = topicId,
                                        topicTitle = topicName,
                                        messageId = m.id,
                                        epochSec = m.date,
                                        text = text,
                                        isPinned = m.isPinned,
                                        isFromAdmin = isAdmin,
                                        authorRole = role,
                                        replyChain = replyChain,
                                    ),
                                )
                            }
                        }
                        continue
                    }
                }

                val streamKey = "$chatId:0"
                discoveredStreams.add(
                    TelegramChatStream(
                        streamKey = streamKey,
                        chatId = chatId,
                        chatTitle = chatTitle,
                    ),
                )
                val lastSeenId = savedWatermarks[streamKey] ?: 0L
                val historyRes = td.getChatHistory(chatId, 0L, 0, 40, false)
                val msgs = (historyRes as? TdlResult.Success)?.result?.messages?.filterNotNull().orEmpty()
                msgs.forEach { knownMessagesById[it.id] = it }
                for (m in msgs) {
                    if (!isFreshMessage(m, lastSeenId, lookbackCutoffSec)) continue
                    val text = extractReadableText(m)
                    if (text.isBlank()) continue
                    val (isAdmin, role) = resolveSenderRole(m, adminInfo)
                    val replyChain = if (isAdmin) {
                        resolveReplyChain(td, chatId, m, adminInfo, knownMessagesById)
                    } else {
                        emptyList()
                    }
                    collectedMessages.add(
                        TelegramRawMessage(
                            chatId = chatId,
                            chatTitle = chatTitle,
                            topicId = null,
                            topicTitle = null,
                            messageId = m.id,
                            epochSec = m.date,
                            text = text,
                            isPinned = m.isPinned,
                            isFromAdmin = isAdmin,
                            authorRole = role,
                            replyChain = replyChain,
                        ),
                    )
                }
            }

            // Keep cached streams & auto-bindings up to date and pass explicit bindings into the prompt
            val activeSubjects = subjectDao.getActiveSubjects().map { it.toDomain() }
            val subjectsById = activeSubjects.associateBy { it.id }
            val latestCfg = preferencesStore.observeTelegramConfig().first()
            val mergedBindings = TelegramStreamMatcher.autoBind(
                streams = discoveredStreams,
                subjects = activeSubjects,
                existingBindings = latestCfg.chatSubjectBindings,
            )
            preferencesStore.saveTelegramConfig(
                latestCfg.copy(
                    cachedStreams = discoveredStreams,
                    chatSubjectBindings = mergedBindings,
                ),
            )
            _status.update { it.copy(streams = discoveredStreams) }

            val subjectHeaderByStream = mergedBindings.mapNotNull { (key, targetId) ->
                when (targetId) {
                    TelegramConfig.GENERAL_BINDING -> key to "ПРИВЯЗАН К: Общее"
                    else -> subjectsById[targetId]?.let { subj ->
                        key to "ПРИВЯЗАН К КУРСУ: subjectId=${subj.id} «${subj.name}»"
                    }
                }
            }.toMap()

            val digest = TelegramFloodFilter.filterAndBuildDigest(
                messages = collectedMessages,
                folderTitle = resolvedFolder.title,
                chatsScanned = chatsScanned,
                topicsScanned = topicsScanned,
                subjectHeaderByStreamKey = subjectHeaderByStream,
            )

            logger.info(
                "Telegram",
                "Папка «${resolvedFolder.title}»: чатов=$chatsScanned, топиков=$topicsScanned, " +
                    "сообщений=${digest.rawMessagesScanned}, после фильтра=${digest.keptMessagesCount}",
            )

            if (digest.keptMessagesCount == 0) {
                commitWatermarks(digest.watermarkUpdates)
                return@withContext AppResult.Success(
                    TelegramSyncResult(
                        folderTitle = resolvedFolder.title,
                        chatsScanned = chatsScanned,
                        topicsScanned = topicsScanned,
                        rawMessagesScanned = digest.rawMessagesScanned,
                        keptMessagesCount = 0,
                        parseResult = null,
                        watermarkUpdates = digest.watermarkUpdates,
                    ),
                )
            }

            when (val parseRes = sourceRepository.parseInboxWithAi(digest.formattedDigest, null, null)) {
                is AppResult.Success -> {
                    val parsed = parseRes.value
                    var appliedCount = 0
                    if (latestCfg.autoApplyUpdates) {
                        if (parsed.proposals.isNotEmpty()) {
                            val applyRes = sourceRepository.applyInboxProposals(
                                parsed.proposals,
                                origin = io.github.deedtm.omniterm.domain.model.ChangeEventSource.TELEGRAM_AUTO,
                            )
                            if (applyRes is AppResult.Success) {
                                appliedCount = applyRes.value
                            }
                        }
                        commitWatermarks(digest.watermarkUpdates)
                    }
                    AppResult.Success(
                        TelegramSyncResult(
                            folderTitle = resolvedFolder.title,
                            chatsScanned = chatsScanned,
                            topicsScanned = topicsScanned,
                            rawMessagesScanned = digest.rawMessagesScanned,
                            keptMessagesCount = digest.keptMessagesCount,
                            parseResult = parsed,
                            watermarkUpdates = digest.watermarkUpdates,
                            autoAppliedCount = appliedCount,
                        ),
                    )
                }
                is AppResult.Failure -> parseRes
            }
        }

    private suspend fun ensureStarted(apiId: Int, apiHash: String): AppResult<Unit> = clientMutex.withLock {
        if (client != null && _status.value.step != TelegramAuthStep.ERROR && _status.value.step != TelegramAuthStep.DISCONNECTED) {
            return@withLock AppResult.Success(Unit)
        }
        // Clean up any stale client/collectors from a previous ERROR or DISCONNECTED state before restarting.
        collectorJobs.forEach { it.cancel() }
        collectorJobs = emptyList()
        client?.let { stale ->
            runCatching { stale.close() }
        }
        client = null

        return@withLock runCatching {
            _status.value = _status.value.copy(step = TelegramAuthStep.INITIALIZING, message = "")
            val td = TdlClient.create()
            client = td
            runCatching { td.setLogVerbosityLevel(1) }

            val authJob = scope.launch {
                td.authorizationStateUpdates.collect { update ->
                    handleAuthorizationState(td, update.authorizationState, apiId, apiHash)
                }
            }
            val folderJob = scope.launch {
                td.chatFoldersUpdates.collect { update ->
                    val items = update.chatFolders.map { info ->
                        TelegramFolderItem(
                            id = info.id,
                            title = info.name.text.text.trim().ifBlank { "Папка #${info.id}" },
                        )
                    }
                    _status.update { it.copy(folders = items) }
                }
            }
            val connJob = scope.launch {
                td.connectionStateUpdates.collect { update ->
                    val label = formatConnectionState(update.state)
                    _status.update { it.copy(connectionLabel = label) }
                    logger.info("Telegram", "Статус сети TDLib: $label")
                }
            }
            collectorJobs = listOf(authJob, folderJob, connJob)

            when (val st = td.getAuthorizationState()) {
                is TdlResult.Success -> handleAuthorizationState(td, st.result, apiId, apiHash)
                is TdlResult.Failure -> logger.warn("Telegram", "getAuthorizationState: ${st.message}")
            }
            AppResult.Success(Unit)
        }.getOrElse { ex ->
            collectorJobs.forEach { it.cancel() }
            collectorJobs = emptyList()
            client?.let { failed -> runCatching { failed.close() } }
            client = null
            logger.error("Telegram", "Не удалось запустить TDLib: ${ex.message}")
            val friendly = io.github.deedtm.omniterm.data.util.toFriendlyUserError(ex.message, "Не удалось запустить клиент Telegram")
            _status.value = TelegramStatus(step = TelegramAuthStep.ERROR, message = friendly)
            AppResult.Failure(AppError.Network(friendly))
        }
    }

    private suspend fun handleAuthorizationState(
        td: TdlClient,
        state: AuthorizationState,
        apiId: Int,
        apiHash: String,
    ) {
        when (state) {
            is AuthorizationStateWaitTdlibParameters -> {
                val dbDir = platform.tdLibDatabaseDir()
                val filesDir = platform.tdLibFilesDir()
                val encKey = preferencesStore.getOrCreateTelegramDbKey()
                val res = td.setTdlibParameters(
                    useTestDc = false,
                    databaseDirectory = dbDir,
                    filesDirectory = filesDir,
                    databaseEncryptionKey = encKey,
                    useFileDatabase = false,
                    useChatInfoDatabase = true,
                    useMessageDatabase = true,
                    useSecretChats = false,
                    apiId = apiId,
                    apiHash = apiHash,
                    systemLanguageCode = platform.systemLanguageCode,
                    deviceModel = platform.deviceModel,
                    systemVersion = platform.systemVersion,
                    applicationVersion = platform.currentAppVersion,
                )
                if (res is TdlResult.Failure) {
                    logger.error("Telegram", "setTdlibParameters failed: ${res.code} ${res.message}")
                    _status.update { it.copy(step = TelegramAuthStep.ERROR, message = res.message) }
                }
            }
            is AuthorizationStateWaitPhoneNumber -> {
                _status.update { it.copy(step = TelegramAuthStep.WAIT_PHONE, message = "", qrLink = "") }
            }
            is AuthorizationStateWaitOtherDeviceConfirmation -> {
                logger.info("Telegram", "Ожидание подтверждения QR-кода на другом устройстве")
                _status.update {
                    it.copy(
                        step = TelegramAuthStep.WAIT_QR,
                        qrLink = state.link,
                        message = "Открой Telegram на телефоне → Настройки → Устройства → Подключить устройство",
                    )
                }
            }
            is AuthorizationStateWaitCode -> {
                val info = state.codeInfo
                val deliveryMsg = when (val t = info.type) {
                    is AuthenticationCodeTypeTelegramMessage ->
                        "Код (${t.length} цифр) отправлен в служебный чат «Telegram» в приложении на другом устройстве (НЕ по SMS!). Если не приходит — нажми «Войти по QR-коду»."
                    is AuthenticationCodeTypeSms ->
                        "Код (${t.length} цифр) отправлен по SMS."
                    is AuthenticationCodeTypeCall ->
                        "Жди голосовой звонок с кодом (${t.length} цифр)."
                    is AuthenticationCodeTypeFlashCall ->
                        "Жди звонок-сброс с кодом."
                    is AuthenticationCodeTypeMissedCall ->
                        "Жди пропущенный звонок (${t.length} последних цифр номера)."
                    is AuthenticationCodeTypeFragment ->
                        "Код отправлен через Fragment (${t.url})."
                    is AuthenticationCodeTypeFirebaseAndroid ->
                        "Telegram запросил Firebase-проверку (недоступна для сторонних клиентов). Используй «Войти по QR-коду»!"
                    else ->
                        "Код запрошен (${t::class.simpleName}). Если не приходит — используй «Войти по QR-коду»."
                }
                logger.info("Telegram", "WaitCode: type=${info.type::class.simpleName}, next=${info.nextType?.let { it::class.simpleName }}, timeout=${info.timeout}")
                _status.update { it.copy(step = TelegramAuthStep.WAIT_CODE, message = deliveryMsg, qrLink = "") }
            }
            is AuthorizationStateWaitEmailAddress,
            is AuthorizationStateWaitEmailCode,
            -> {
                logger.warn("Telegram", "Telegram запросил email-подтверждение: ${state::class.simpleName}")
                _status.update {
                    it.copy(
                        step = TelegramAuthStep.WAIT_PHONE,
                        message = "Telegram запросил подтверждение почты для входа по номеру. Нажми «Войти по QR-коду» — это обойдёт проверку!",
                    )
                }
            }
            is AuthorizationStateWaitRegistration -> {
                _status.update {
                    it.copy(
                        step = TelegramAuthStep.ERROR,
                        message = "Этот номер не зарегистрирован в Telegram.",
                    )
                }
            }
            is AuthorizationStateWaitPassword -> {
                _status.update {
                    it.copy(
                        step = TelegramAuthStep.WAIT_PASSWORD,
                        qrLink = "",
                        message = state.passwordHint.takeIf { h -> h.isNotBlank() }?.let { h -> "Подсказка: $h" }.orEmpty(),
                    )
                }
            }
            is AuthorizationStateReady -> {
                _status.update { it.copy(step = TelegramAuthStep.READY, message = "", qrLink = "") }
                scope.launch { runCatching { td.loadChats(null, 50) } }
            }
            is AuthorizationStateLoggingOut,
            is AuthorizationStateClosing,
            is AuthorizationStateClosed,
            -> {
                _status.update { it.copy(step = TelegramAuthStep.DISCONNECTED, message = "", qrLink = "") }
            }
            else -> {
                logger.warn("Telegram", "Необработанное состояние авторизации: ${state::class.simpleName}")
            }
        }
    }

    private fun formatConnectionState(state: ConnectionState): String = when (state) {
        is ConnectionStateWaitingForNetwork -> "Ожидание сети"
        is ConnectionStateConnectingToProxy -> "Подключение к прокси..."
        is ConnectionStateConnecting -> "Подключение к серверам Telegram..."
        is ConnectionStateUpdating -> "Обновление данных..."
        is ConnectionStateReady -> "Подключено к серверам Telegram"
    }

    private data class ChatAdminInfo(
        val adminUserIds: Set<Long> = emptySet(),
        val adminTitleByUserId: Map<Long, String> = emptyMap(),
    )

    private suspend fun fetchChatAdminInfo(td: TdlClient, chatId: Long): ChatAdminInfo {
        return when (val res = runCatching { td.getChatAdministrators(chatId) }.getOrNull()) {
            is TdlResult.Success -> {
                val ids = mutableSetOf<Long>()
                val titles = mutableMapOf<Long, String>()
                res.result.administrators.forEach { admin ->
                    ids.add(admin.userId)
                    val title = admin.customTitle.trim().ifBlank { if (admin.isOwner) "Владелец" else "" }
                    if (title.isNotEmpty()) titles[admin.userId] = title
                }
                ChatAdminInfo(ids, titles)
            }
            else -> ChatAdminInfo()
        }
    }

    private fun resolveSenderRole(message: Message, adminInfo: ChatAdminInfo): Pair<Boolean, String> {
        return when (val sender = message.senderId) {
            is MessageSenderChat -> true to "Канал/Админ"
            is MessageSenderUser -> {
                val isAdmin = sender.userId in adminInfo.adminUserIds
                val role = if (isAdmin) adminInfo.adminTitleByUserId[sender.userId].orEmpty() else ""
                isAdmin to role
            }
        }
    }

    /**
     * Recursively follows replyTo links on an admin's message up the entire thread
     * (reply -> parent -> grandparent -> ...) so the AI gets the full Q&A context.
     */
    private suspend fun resolveReplyChain(
        td: TdlClient,
        chatId: Long,
        adminMessage: Message,
        adminInfo: ChatAdminInfo,
        knownMessagesById: MutableMap<Long, Message>,
        maxDepth: Int = 12,
    ): List<TelegramReplyContext> {
        val chainReversed = mutableListOf<TelegramReplyContext>()
        val visited = hashSetOf(adminMessage.id)
        var current: Message = adminMessage
        var depth = 0

        while (depth < maxDepth) {
            val reply = current.replyTo as? MessageReplyToMessage ?: break
            val targetMsgId = reply.messageId
            val targetChatId = if (reply.chatId != 0L) reply.chatId else chatId
            if (targetMsgId == 0L || !visited.add(targetMsgId)) break

            val parentMsg: Message? = if (targetChatId == chatId) {
                knownMessagesById[targetMsgId] ?: run {
                    val fetched = (runCatching { td.getMessage(targetChatId, targetMsgId) }.getOrNull() as? TdlResult.Success)?.result
                    if (fetched != null) knownMessagesById[targetMsgId] = fetched
                    fetched
                }
            } else {
                (runCatching { td.getMessage(targetChatId, targetMsgId) }.getOrNull() as? TdlResult.Success)?.result
            }

            if (parentMsg == null) {
                val quoted = reply.quote?.text?.text?.trim().orEmpty()
                if (quoted.isNotBlank()) {
                    chainReversed.add(
                        TelegramReplyContext(
                            messageId = targetMsgId,
                            epochSec = reply.originSendDate,
                            text = quoted,
                            isFromAdmin = false,
                        ),
                    )
                }
                break
            }

            val parentText = extractReadableText(parentMsg).ifBlank {
                reply.quote?.text?.text?.trim().orEmpty()
            }
            if (parentText.isNotBlank()) {
                val (pAdmin, pRole) = if (targetChatId == chatId) {
                    resolveSenderRole(parentMsg, adminInfo)
                } else {
                    (parentMsg.senderId is MessageSenderChat) to ""
                }
                chainReversed.add(
                    TelegramReplyContext(
                        messageId = parentMsg.id,
                        epochSec = parentMsg.date,
                        text = parentText,
                        isFromAdmin = pAdmin,
                        authorRole = pRole,
                    ),
                )
            }
            current = parentMsg
            depth++
        }

        return chainReversed.asReversed()
    }

    private fun isFreshMessage(message: Message, lastSeenId: Long, lookbackCutoffSec: Int): Boolean {
        if (lastSeenId > 0L) {
            return message.id > lastSeenId
        }
        return message.date >= lookbackCutoffSec
    }

    private fun extractReadableText(message: Message): String {
        val formatted: FormattedText? = when (val c = message.content) {
            is MessageText -> c.text
            is MessagePhoto -> c.caption
            is MessageDocument -> c.caption
            is MessageVideo -> c.caption
            else -> null
        }
        if (formatted == null) return ""
        val baseText = formatted.text.trim()
        val extraUrls = formatted.entities
            .mapNotNull { (it.type as? TextEntityTypeTextUrl)?.url?.trim() }
            .filter { it.isNotBlank() && !baseText.contains(it, ignoreCase = true) }
            .distinct()
        return if (extraUrls.isEmpty()) {
            baseText
        } else {
            buildString {
                if (baseText.isNotBlank()) {
                    append(baseText)
                    append('\n')
                }
                append("Ссылки: ")
                append(extraUrls.joinToString(" "))
            }
        }
    }
}
