import SwiftUI
import UserNotifications
@preconcurrency import OmniTermShared

private struct SharePayload: Identifiable {
    let id = UUID()
    let text: String
}

struct SettingsView: View {

    @Environment(AppStore.self) private var store
    @Environment(\.openURL) private var openURL

    @State private var fullName: String = ""
    @State private var groupCode: String = ""
    @State private var globalNotes: String = ""
    @State private var hasTermEnd: Bool = false
    @State private var termEndDate: Date = Date()
    @State private var anonymizeCloud: Bool = true

    @State private var selectedProvider: ProviderType = .deepseek
    @State private var apiKeyInput: String = ""
    @State private var maskedKey: String = ""
    @State private var customBaseUrl: String = ""
    @State private var selectedModel: String = ""
    @State private var availableModels: [String] = []

    @State private var notifStatus: UNAuthorizationStatus = .notDetermined
    @State private var sharePayload: SharePayload? = nil
    @State private var hasInitialized: Bool = false

    private let cloudProviders: [ProviderType] = [.deepseek, .customOpenai]

    var body: some View {
        NavigationStack {
            Form {
                // Profile
                Section {
                    TextField("ФИО (для поиска в таблицах)", text: $fullName)
                    TextField("Группа", text: $groupCode)
                        .textInputAutocapitalization(.characters)
                    TextField("Общие учебные заметки", text: $globalNotes, axis: .vertical)
                        .lineLimit(2...4)
                    Toggle("Конец семестра (начало сессии)", isOn: $hasTermEnd)
                    if hasTermEnd {
                        DatePicker("Последний день учёбы", selection: $termEndDate, displayedComponents: .date)
                    }
                    Toggle("Маскировать ФИО и группу в облачных промптах", isOn: $anonymizeCloud)
                    Button("Сохранить профиль") {
                        Task { await saveProfile() }
                    }
                } header: {
                    Text("Профиль студента")
                } footer: {
                    Text("После даты конца семестра еженедельные окна сдачи не показываются.")
                }

                // AI Provider
                Section {
                    Picker("Провайдер", selection: $selectedProvider) {
                        ForEach(cloudProviders, id: \.self) { p in
                            Text(p.displayName).tag(p)
                        }
                    }
                    .onChange(of: selectedProvider) { _, newProvider in
                        Task { await loadProviderDetails(newProvider) }
                    }

                    if selectedProvider == .customOpenai {
                        TextField("Base URL (https://.../v1)", text: $customBaseUrl)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }

                    SecureField(maskedKey.isEmpty ? "Введите API-ключ" : "Ключ сохранён (\(maskedKey))", text: $apiKeyInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()

                    TextField("Модель", text: $selectedModel)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()

                    if !availableModels.isEmpty {
                        Picker("Выбрать из списка", selection: $selectedModel) {
                            ForEach(availableModels, id: \.self) { m in
                                Text(m).tag(m)
                            }
                        }
                    }

                    Button("Сохранить настройки ИИ") {
                        Task { await saveLlm() }
                    }

                    Button("Проверить подключение и загрузить модели") {
                        Task { await testAndLoadModels() }
                    }
                } header: {
                    Text("Искусственный интеллект")
                } footer: {
                    Text("API-ключи хранятся в аппаратном Apple Keychain.")
                }

                // Telegram Read-Only
                Section("Telegram-мониторинг (только чтение)") {
                    NavigationLink {
                        TelegramSettingsView()
                    } label: {
                        HStack {
                            Label("Telegram-папка", systemImage: "paperplane.fill")
                            Spacer()
                            Text(store.telegramStatus.step.labelRu)
                                .font(.caption)
                                .foregroundStyle(store.telegramStatus.step == .ready ? .green : .secondary)
                        }
                    }
                }

                // Notifications
                Section("Уведомления iOS") {
                    HStack {
                        Text("Статус разрешения")
                        Spacer()
                        Text(notifStatusLabel)
                            .foregroundStyle(notifStatus == .authorized ? .green : .orange)
                    }
                    if notifStatus != .authorized {
                        Button("Разрешить уведомления") {
                            Task { await requestNotifications() }
                        }
                    }
                    Button("Открыть настройки iOS") {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            openURL(url)
                        }
                    }
                }

                // Export, Diagnostics & Updates
                Section("Данные и обновления") {
                    Button {
                        Task {
                            do {
                                let res = try await store.bridge.exportCalculationsReport(anonymize: anonymizeCloud)
                                if res.ok {
                                    sharePayload = SharePayload(text: res.payload)
                                } else {
                                    store.handleResult(res)
                                }
                            } catch {
                                store.showToast("Ошибка экспорта: \(error.localizedDescription)", isError: true)
                            }
                        }
                    } label: {
                        Label("Экспорт отчёта расчётов (Markdown)", systemImage: "doc.text")
                    }

                    Button {
                        Task {
                            do {
                                let res = try await store.bridge.exportBackupJson()
                                if res.ok {
                                    sharePayload = SharePayload(text: res.payload)
                                } else {
                                    store.handleResult(res)
                                }
                            } catch {
                                store.showToast("Ошибка экспорта: \(error.localizedDescription)", isError: true)
                            }
                        }
                    } label: {
                        Label("Экспорт резервной копии (JSON)", systemImage: "square.and.arrow.up")
                    }

                    NavigationLink {
                        DiagnosticsView()
                    } label: {
                        Label("Журнал диагностики (\(store.diagnosticLogs.count))", systemImage: "ladybug")
                    }

                    HStack {
                        Text("Версия приложения")
                        Spacer()
                        Text("v\(store.bridge.currentAppVersion())")
                            .foregroundStyle(.secondary)
                    }

                    Button {
                        Task { await store.checkUpdates(silent: false) }
                    } label: {
                        Label("Проверить обновления (.ipa)", systemImage: "arrow.down.circle")
                    }
                }
            }
            .navigationTitle("Настройки")
            .task {
                if !hasInitialized {
                    syncFieldsFromStore()
                    hasInitialized = true
                    await loadProviderDetails(selectedProvider)
                }
                await refreshNotificationStatus()
            }
            .sheet(item: $sharePayload) { payload in
                ShareSheet(items: [payload.text])
            }
        }
    }

    private var notifStatusLabel: String {
        switch notifStatus {
        case .authorized, .provisional, .ephemeral: return "Включены"
        case .denied: return "Отключены"
        case .notDetermined: return "Не запрошены"
        @unknown default: return "Неизвестно"
        }
    }

    private func syncFieldsFromStore() {
        let p = store.dashboard.profile
        fullName = p.fullName
        groupCode = p.groupCode
        globalNotes = p.globalStudyNotes
        if let termEnd = p.termEndEpochDay {
            hasTermEnd = true
            termEndDate = OmniDateFormat.dateFromEpochDay(termEnd.int64Value)
        } else {
            hasTermEnd = false
            termEndDate = Date()
        }
        anonymizeCloud = p.anonymizeCloudPrompts
        let active = store.llmConfig.activeProvider
        selectedProvider = active == .aicoreLocal ? .deepseek : active
        customBaseUrl = store.llmConfig.customBaseUrl
    }

    private func loadProviderDetails(_ provider: ProviderType) async {
        maskedKey = (try? await store.bridge.getMaskedApiKey(provider: provider)) ?? ""
        if let saved = store.llmConfig.selectedModelByProvider[provider], !saved.isEmpty {
            selectedModel = saved
        } else {
            selectedModel = provider.defaultModels.first ?? ""
        }
        availableModels = provider.defaultModels
    }

    private func saveProfile() async {
        let termEnd: KotlinLong? = hasTermEnd ? KotlinLong(value: OmniDateFormat.epochDayFromDate(termEndDate)) : nil
        let updated = StudentProfile(
            fullName: fullName.trimmingCharacters(in: .whitespacesAndNewlines),
            groupCode: groupCode.trimmingCharacters(in: .whitespacesAndNewlines),
            globalStudyNotes: globalNotes.trimmingCharacters(in: .whitespacesAndNewlines),
            termEndEpochDay: termEnd,
            anonymizeCloudPrompts: anonymizeCloud,
            onboardingCompleted: true
        )
        await store.runAction { try await store.bridge.saveProfile(profile: updated) }
    }

    private func saveLlm() async {
        await store.runAction {
            try await store.bridge.saveLlmSettings(
                provider: selectedProvider,
                apiKey: apiKeyInput,
                customBaseUrl: customBaseUrl,
                selectedModel: selectedModel
            )
        }
        apiKeyInput = ""
        await loadProviderDetails(selectedProvider)
    }

    private func testAndLoadModels() async {
        if !apiKeyInput.isEmpty {
            await saveLlm()
        }
        let res = await store.runAction { try await store.bridge.testLlmConnection(provider: selectedProvider) }
        if res.ok, let fetched = try? await store.bridge.fetchProviderModels(provider: selectedProvider) {
            availableModels = fetched
        }
    }

    private func refreshNotificationStatus() async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        notifStatus = settings.authorizationStatus
    }

    private func requestNotifications() async {
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
        await refreshNotificationStatus()
    }
}

struct TelegramSettingsView: View {
    @Environment(AppStore.self) private var store

    @State private var apiIdText: String = ""
    @State private var apiHash: String = ""
    @State private var phone: String = ""
    @State private var code: String = ""
    @State private var password: String = ""
    @State private var folders: [TelegramFolderItem] = []
    @State private var isSyncing: Bool = false

    var body: some View {
        Form {
            Section {
                HStack {
                    Text("Статус")
                    Spacer()
                    Text(store.telegramStatus.step.labelRu)
                        .foregroundStyle(store.telegramStatus.step == .ready ? .green : .secondary)
                }
                if !store.telegramStatus.message.isEmpty {
                    Text(store.telegramStatus.message)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            } header: {
                Text("Состояние")
            } footer: {
                Text("OmniTerm работает строго в режиме только чтения: никогда не отправляет сообщения и не отмечает чаты прочитанными.")
            }

            switch store.telegramStatus.step {
            case .disconnected, .error:
                Section("Ключи my.telegram.org") {
                    TextField("API ID (число)", text: $apiIdText)
                        .keyboardType(.numberPad)
                    SecureField("API Hash", text: $apiHash)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Подключить TDLib") {
                        Task {
                            let id = Int32(apiIdText.trimmingCharacters(in: .whitespaces)) ?? 0
                            await store.runAction { try await store.bridge.telegramStart(apiId: id, apiHash: apiHash) }
                        }
                    }
                    .disabled(apiIdText.isEmpty || apiHash.isEmpty)
                }

            case .waitPhone:
                Section("Авторизация") {
                    TextField("Телефон (+7...)", text: $phone)
                        .keyboardType(.phonePad)
                    Button("Отправить код") {
                        Task {
                            await store.runAction { try await store.bridge.telegramSubmitPhone(phone: phone) }
                        }
                    }
                    Button("Войти по QR-ссылке") {
                        Task {
                            await store.runAction { try await store.bridge.telegramRequestQr() }
                        }
                    }
                }

            case .waitQr:
                Section("QR-авторизация") {
                    if !store.telegramStatus.qrLink.isEmpty {
                        Text(store.telegramStatus.qrLink)
                            .font(.caption.monospaced())
                            .textSelection(.enabled)
                    }
                    Text("Откройте ссылку в Telegram (Устройства → Подключить устройство).")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

            case .waitCode:
                Section("Код подтверждения") {
                    TextField("Код из Telegram", text: $code)
                        .keyboardType(.numberPad)
                        .textContentType(.oneTimeCode)
                    Button("Подтвердить код") {
                        Task {
                            await store.runAction { try await store.bridge.telegramSubmitCode(code: code) }
                        }
                    }
                }

            case .waitPassword:
                Section("Облачный пароль (2FA)") {
                    SecureField("Пароль", text: $password)
                    Button("Войти") {
                        Task {
                            await store.runAction { try await store.bridge.telegramSubmitPassword(password: password) }
                        }
                    }
                }

            case .ready:
                Section("Учебная папка") {
                    if !store.telegramConfig.selectedFolderTitle.isEmpty {
                        HStack {
                            Text("Выбранная папка")
                            Spacer()
                            Text(store.telegramConfig.selectedFolderTitle)
                                .foregroundStyle(Color.accentColor)
                        }
                    }
                    Button("Загрузить список папок") {
                        Task {
                            if let loaded = try? await store.bridge.telegramLoadFolders() {
                                folders = loaded
                            } else {
                                store.showToast("Не удалось загрузить папки Telegram", isError: true)
                            }
                        }
                    }
                    ForEach(folders, id: \.id) { folder in
                        Button {
                            Task {
                                await store.runAction {
                                    try await store.bridge.telegramSelectFolder(folderId: folder.id, folderTitle: folder.title)
                                }
                            }
                        } label: {
                            HStack {
                                Text(folder.title)
                                Spacer()
                                if store.telegramConfig.selectedFolderId?.int32Value == folder.id {
                                    Image(systemName: "checkmark")
                                        .foregroundStyle(Color.accentColor)
                                }
                            }
                        }
                    }
                    Button {
                        Task {
                            isSyncing = true
                            defer { isSyncing = false }
                            await store.runAction { try await store.bridge.telegramSyncFolder() }
                        }
                    } label: {
                        HStack {
                            if isSyncing { ProgressView() }
                            Label("Проверить папку сейчас", systemImage: "arrow.clockwise")
                        }
                    }
                    .disabled(store.telegramConfig.selectedFolderId == nil || isSyncing)
                }

                Section {
                    Button("Отключить Telegram", role: .destructive) {
                        Task {
                            await store.runAction { try await store.bridge.telegramDisconnect() }
                        }
                    }
                }

            case .initializing:
                Section {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("Запуск клиента Telegram...")
                    }
                }
            }
        }
        .navigationTitle("Telegram")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            if store.telegramConfig.apiId > 0 && apiIdText.isEmpty {
                apiIdText = "\(store.telegramConfig.apiId)"
            }
        }
    }
}

struct DiagnosticsView: View {
    @Environment(AppStore.self) private var store

    var body: some View {
        List {
            if store.diagnosticLogs.isEmpty {
                ContentUnavailableView("Журнал пуст", systemImage: "checkmark.shield")
            } else {
                ForEach(store.diagnosticLogs, id: \.id) { log in
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(log.tag)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(Color.accentColor)
                            Spacer()
                            Text(log.level.name)
                                .font(.caption2)
                                .foregroundStyle(log.level == .error ? .red : .secondary)
                        }
                        Text(log.message)
                            .font(.footnote)
                        if let details = log.details, !details.isEmpty {
                            Text(details)
                                .font(.caption2.monospaced())
                                .foregroundStyle(.secondary)
                                .lineLimit(4)
                        }
                    }
                }
            }
        }
        .navigationTitle("Диагностика")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Очистить", role: .destructive) {
                    Task { try? await store.bridge.clearDiagnosticLogs() }
                }
            }
        }
    }
}

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
