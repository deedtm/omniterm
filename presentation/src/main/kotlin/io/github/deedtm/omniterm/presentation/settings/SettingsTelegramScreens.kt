package io.github.deedtm.omniterm.presentation.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.deedtm.omniterm.designsystem.components.ExpressiveSegmentedTabs
import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramAuthStep
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import io.github.deedtm.omniterm.domain.model.TelegramConfig
import io.github.deedtm.omniterm.presentation.components.OmniEditorSheet
import io.github.deedtm.omniterm.presentation.components.SettingsDivider
import io.github.deedtm.omniterm.presentation.components.SettingsGroupCard
import io.github.deedtm.omniterm.presentation.components.SettingsNavRow
import io.github.deedtm.omniterm.presentation.components.SettingsSectionLabel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SettingsTelegramSubScreen(
    state: SettingsUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onConnect: (apiId: String, apiHash: String) -> Unit,
    onSubmitPhone: (String) -> Unit,
    onRequestQr: () -> Unit,
    onResendCode: () -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onSelectFolder: (folderId: Int?, folderTitle: String) -> Unit,
    onUpdateLookbackDays: (Int) -> Unit,
    onRefreshFolders: () -> Unit,
    onOpenBindings: () -> Unit,
    onSyncNow: () -> Unit,
    onRescanLookback: () -> Unit,
    onDisconnect: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val tgStatus = state.telegramStatus
    val tgCfg = state.telegramConfig
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    var apiIdInput by remember(tgCfg.apiId) { mutableStateOf(if (tgCfg.apiId > 0) tgCfg.apiId.toString() else "") }
    var apiHashInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var folderNameInput by remember(tgCfg.selectedFolderTitle) { mutableStateOf(tgCfg.selectedFolderTitle) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    val isAuthStep = tgStatus.step in setOf(
        TelegramAuthStep.WAIT_PHONE,
        TelegramAuthStep.WAIT_QR,
        TelegramAuthStep.WAIT_CODE,
        TelegramAuthStep.WAIT_PASSWORD,
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Telegram", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (isAuthStep) {
                        TextButton(onClick = onDisconnect, enabled = !state.isTelegramBusy) {
                            Text("Отмена", maxLines = 1, softWrap = false)
                        }
                    } else if (state.isTelegramBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tgStatus.step == TelegramAuthStep.ERROR && tgStatus.message.isNotBlank()) {
                item(key = "tg_err") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = tgStatus.message,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            when (tgStatus.step) {
                TelegramAuthStep.DISCONNECTED,
                TelegramAuthStep.ERROR,
                -> {
                    item(key = "tg_keys") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Подключение клиента")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                                OutlinedTextField(
                                    value = apiIdInput,
                                    onValueChange = { apiIdInput = it.filter(Char::isDigit) },
                                    label = { Text("API ID (число)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = apiHashInput,
                                    onValueChange = { apiHashInput = it },
                                    label = { Text("API Hash") },
                                    supportingText = if (state.hasTelegramApiHash) {
                                        { Text("API Hash сохранён") }
                                    } else {
                                        null
                                    },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = { onConnect(apiIdInput, apiHashInput) },
                                    enabled = !state.isTelegramBusy && apiIdInput.isNotBlank() && apiHashInput.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Подключить Telegram", maxLines = 1, softWrap = false)
                                }
                            }
                            Text(
                                text = "Получи API ID и API Hash на my.telegram.org. Только чтение — сообщения не отправляются.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }

                TelegramAuthStep.INITIALIZING -> {
                    item(key = "tg_init") {
                        SettingsGroupCard(contentPadding = 24.dp, verticalSpacing = 12.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                                Text("Запуск клиента Telegram…", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Подключение к сети",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                TelegramAuthStep.WAIT_PHONE -> {
                    item(key = "tg_qr_fast") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Быстрый вход")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 10.dp) {
                                Text("Войти по QR-коду", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Быстрее, без ожидания кода в SMS.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = onRequestQr,
                                    enabled = !state.isTelegramBusy,
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Показать QR-код", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                    item(key = "tg_phone") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Или по номеру телефона")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 10.dp) {
                                OutlinedTextField(
                                    value = phoneInput,
                                    onValueChange = { phoneInput = it },
                                    label = { Text("Номер телефона (+7...)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                FilledTonalButton(
                                    onClick = { onSubmitPhone(phoneInput) },
                                    enabled = !state.isTelegramBusy && phoneInput.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Отправить код", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                TelegramAuthStep.WAIT_QR -> {
                    item(key = "tg_qr") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Вход по QR-коду")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                                if (tgStatus.qrLink.isNotBlank()) {
                                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        TelegramQrCodeBox(link = tgStatus.qrLink)
                                    }
                                }
                                Text(
                                    text = "Открой Telegram на другом устройстве → Настройки → Устройства → Подключить устройство.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (tgStatus.qrLink.isNotBlank()) {
                                    Button(
                                        onClick = {
                                            runCatching { uriHandler.openUri(tgStatus.qrLink) }
                                                .onFailure { onNotify("Отсканируй QR-код с другого устройства или скопируй ссылку") }
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Открыть в Telegram", maxLines = 1, softWrap = false)
                                    }
                                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        TextButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Telegram QR", tgStatus.qrLink))
                                                onNotify("Ссылка tg://login скопирована")
                                            },
                                        ) {
                                            Text("Скопировать ссылку", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                TelegramAuthStep.WAIT_CODE -> {
                    item(key = "tg_code") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Код подтверждения")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                                Text(
                                    text = tgStatus.message.ifBlank { "Введи код из сервисного чата Telegram." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = codeInput,
                                    onValueChange = { codeInput = it.filter(Char::isDigit) },
                                    label = { Text("Код из чата Telegram") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = { onSubmitCode(codeInput) },
                                    enabled = !state.isTelegramBusy && codeInput.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Подтвердить", maxLines = 1, softWrap = false)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = onResendCode, enabled = !state.isTelegramBusy) {
                                    Text("Повторить код", maxLines = 1, softWrap = false)
                                }
                                Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = onRequestQr, enabled = !state.isTelegramBusy) {
                                    Text("Войти по QR", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                TelegramAuthStep.WAIT_PASSWORD -> {
                    item(key = "tg_2fa") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Облачный пароль (2FA)")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                                OutlinedTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    label = { Text("Облачный пароль") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = { onSubmitPassword(passwordInput) },
                                    enabled = !state.isTelegramBusy && passwordInput.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Войти", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                TelegramAuthStep.READY -> {
                    val streams = tgStatus.streams.ifEmpty { tgCfg.cachedStreams }
                    val boundCount = streams.count { tgCfg.chatSubjectBindings.containsKey(it.streamKey) }
                    val hasFolder = tgCfg.selectedFolderId != null || tgCfg.selectedFolderTitle.isNotBlank()

                    item(key = "tg_status_line") {
                        Text(
                            text = "Подключено · только чтение",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }

                    item(key = "tg_folder_group") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Фильтр и чаты")
                            SettingsGroupCard {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Учебная папка", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        IconButton(
                                            onClick = onRefreshFolders,
                                            enabled = !state.isTelegramBusy,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Обновить папки", modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    if (tgStatus.folders.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            tgStatus.folders.forEach { folder ->
                                                val isSelected = tgCfg.selectedFolderId == folder.id ||
                                                    (tgCfg.selectedFolderId == null && tgCfg.selectedFolderTitle.equals(folder.title, ignoreCase = true))
                                                FilterChip(
                                                    selected = isSelected,
                                                    shape = CircleShape,
                                                    onClick = {
                                                        folderNameInput = folder.title
                                                        onSelectFolder(folder.id, folder.title)
                                                    },
                                                    label = {
                                                        Text(folder.title, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                                    },
                                                )
                                            }
                                        }
                                    } else {
                                        OutlinedTextField(
                                            value = folderNameInput,
                                            onValueChange = { folderNameInput = it },
                                            label = { Text("Название папки") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            trailingIcon = {
                                                IconButton(
                                                    onClick = {
                                                        onSelectFolder(null, folderNameInput.trim())
                                                    },
                                                    enabled = folderNameInput.isNotBlank(),
                                                ) {
                                                    Icon(Icons.Outlined.Check, contentDescription = "Сохранить папку")
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 8.dp),
                                        )
                                    }
                                }
                                if (hasFolder) {
                                    SettingsDivider()
                                    SettingsNavRow(
                                        title = "Связь чатов с курсами",
                                        subtitle = if (streams.isEmpty()) "Открыть список чатов" else "Настроено $boundCount из ${streams.size}",
                                        onClick = onOpenBindings,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "tg_sync_group") {
                        val periodOpts = listOf(3, 7, 14)
                        val periodIdx = periodOpts.indexOf(tgCfg.lookbackDays).coerceAtLeast(1)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsSectionLabel("Синхронизация новостей")
                            SettingsGroupCard(contentPadding = 16.dp, verticalSpacing = 12.dp) {
                                Text("Глубина чтения", style = MaterialTheme.typography.bodyMedium)
                                ExpressiveSegmentedTabs(
                                    tabs = listOf("3 дня", "7 дней", "14 дней"),
                                    selectedIndex = periodIdx,
                                    onSelect = { idx -> onUpdateLookbackDays(periodOpts[idx]) },
                                )
                                Button(
                                    onClick = onSyncNow,
                                    enabled = !state.isTelegramBusy && !state.isAiBusy && hasFolder,
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Собрать новости", maxLines = 1, softWrap = false)
                                }
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    TextButton(
                                        onClick = onRescanLookback,
                                        enabled = !state.isTelegramBusy && !state.isAiBusy && hasFolder,
                                    ) {
                                        Text("Перечитать всё за ${tgCfg.lookbackDays} дн.", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    item(key = "tg_danger") {
                        Spacer(Modifier.height(4.dp))
                        SettingsGroupCard {
                            SettingsNavRow(
                                title = "Отключить Telegram",
                                titleColor = MaterialTheme.colorScheme.error,
                                showChevron = false,
                                enabled = !state.isTelegramBusy,
                                onClick = { confirmDisconnect = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text("Отключить Telegram?") },
            text = { Text("Сессия и сохранённые привязки на этом устройстве будут сброшены.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDisconnect = false
                        onDisconnect()
                    },
                ) { Text("Отключить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) { Text("Отмена") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTelegramBindingsSubScreen(
    streams: List<TelegramChatStream>,
    subjects: List<Subject>,
    bindings: Map<String, String>,
    isBusy: Boolean,
    initialEditingStreamKey: String? = null,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRefreshStreams: () -> Unit,
    onAutoBind: () -> Unit,
    onBind: (streamKey: String, subjectId: String?) -> Unit,
) {
    var editingStream by remember(initialEditingStreamKey, streams) {
        mutableStateOf(initialEditingStreamKey?.let { key -> streams.firstOrNull { it.streamKey == key } })
    }
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("Связь чатов", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshStreams, enabled = !isBusy) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Обновить чаты")
                        }
                    }
                    TextButton(onClick = onAutoBind, enabled = !isBusy && streams.isNotEmpty()) {
                        Text("Авто", maxLines = 1, softWrap = false)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (streams.isEmpty()) {
                item(key = "empty") {
                    SettingsGroupCard(contentPadding = 20.dp) {
                        Text(
                            text = if (isBusy) "Загрузка чатов…" else "Чатов пока нет — нажми значок обновления справа сверху.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item(key = "streams_group") {
                    SettingsGroupCard {
                        streams.forEachIndexed { idx, st ->
                            if (idx > 0) SettingsDivider()
                            val currentTarget = bindings[st.streamKey]
                            val targetLabel = when (currentTarget) {
                                null -> "Авто (ИИ)"
                                TelegramConfig.GENERAL_BINDING -> "Общее (Инфо)"
                                else -> subjectsById[currentTarget]?.name ?: "Авто (ИИ)"
                            }
                            val sub = if (!st.topicTitle.isNullOrBlank()) {
                                "${st.chatTitle} → $targetLabel"
                            } else {
                                targetLabel
                            }
                            SettingsNavRow(
                                title = st.topicTitle ?: st.chatTitle,
                                subtitle = sub,
                                onClick = { editingStream = st },
                            )
                        }
                    }
                }
            }
        }
    }

    editingStream?.let { stream ->
        val currentTarget = bindings[stream.streamKey]
        val options = buildList<Pair<String?, String>> {
            add(null to "Авто (ИИ)")
            add(TelegramConfig.GENERAL_BINDING to "Общее (Инфо)")
            subjects.forEach { add(it.id to it.name) }
        }
        OmniEditorSheet(
            title = stream.topicTitle ?: stream.chatTitle,
            subtitle = if (!stream.topicTitle.isNullOrBlank()) "Форум: ${stream.chatTitle}" else "Куда направлять сообщения",
            onDismiss = { editingStream = null },
        ) {
            SettingsGroupCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                options.forEachIndexed { idx, (targetId, label) ->
                    if (idx > 0) SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onBind(stream.streamKey, targetId)
                                editingStream = null
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(
                            selected = currentTarget == targetId,
                            onClick = {
                                onBind(stream.streamKey, targetId)
                                editingStream = null
                            },
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramQrCodeBox(link: String) {
    val matrix = remember(link) {
        runCatching {
            QRCodeWriter().encode(
                link,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(EncodeHintType.MARGIN to 1),
            )
        }.getOrNull()
    }
    if (matrix != null) {
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 1.dp,
        ) {
            Canvas(
                modifier = Modifier
                    .padding(12.dp)
                    .size(210.dp),
            ) {
                val cellW = size.width / matrix.width.toFloat()
                val cellH = size.height / matrix.height.toFloat()
                for (y in 0 until matrix.height) {
                    for (x in 0 until matrix.width) {
                        if (matrix.get(x, y)) {
                            drawRect(
                                color = Color.Black,
                                topLeft = Offset(x * cellW, y * cellH),
                                size = Size(cellW + 0.5f, cellH + 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}
