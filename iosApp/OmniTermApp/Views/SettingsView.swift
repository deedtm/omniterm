import SwiftUI
import CoreImage.CIFilterBuiltins
import UserNotifications
@preconcurrency import OmniTermShared

private struct SharePayload: Identifiable {
    let id = UUID()
    let text: String
}

struct SettingsView: View {

    @Environment(AppStore.self) private var store
    @State private var notifStatus: UNAuthorizationStatus = .notDetermined

    var body: some View {
        NavigationStack {
            List {
                Section("Профиль") {
                    NavigationLink {
                        ProfileSettingsView()
                    } label: {
                        settingsRow(
                            title: store.dashboard.profile.fullName.isEmpty ? "Профиль студента" : store.dashboard.profile.fullName,
                            subtitle: {
                                let p = store.dashboard.profile
                                var parts: [String] = []
                                if !p.groupCode.isEmpty { parts.append(p.groupCode) }
                                if let end = p.termEndEpochDay {
                                    parts.append("сессия с \(OmniDateFormat.formatShortRu(epochDay: end.int64Value))")
                                }
                                return parts.isEmpty ? "ФИО, группа и конец семестра" : parts.joined(separator: " · ")
                            }(),
                            systemImage: "person.fill",
                            tint: .accentColor
                        )
                    }
                }

                Section("Подключения") {
                    NavigationLink {
                        AiSettingsView()
                    } label: {
                        let active = store.llmConfig.activeProvider == .aicoreLocal ? ProviderType.deepseek : store.llmConfig.activeProvider
                        let model = store.llmConfig.selectedModelByProvider[active] ?? active.defaultModels.first ?? ""
                        settingsRow(
                            title: "Нейросеть",
                            subtitle: model.isEmpty ? active.displayName : "\(active.displayName) · \(model)",
                            systemImage: "sparkles",
                            tint: .purple
                        )
                    }

                    NavigationLink {
                        TelegramSettingsView()
                    } label: {
                        let folder = store.telegramConfig.selectedFolderTitle
                        settingsRow(
                            title: "Telegram",
                            subtitle: folder.isEmpty ? store.telegramStatus.step.labelRu : folder,
                            systemImage: "paperplane.fill",
                            tint: .blue
                        )
                    }

                    NavigationLink {
                        NotificationsSettingsView(notifStatus: $notifStatus)
                    } label: {
                        settingsRow(
                            title: "Уведомления",
                            subtitle: notifSummary,
                            systemImage: "bell.fill",
                            tint: notifStatus == .authorized ? .green : .orange
                        )
                    }
                }

                Section("Данные и система") {
                    NavigationLink {
                        DataAndDiagnosticsView()
                    } label: {
                        let errCount = store.diagnosticLogs.filter { $0.level == .error }.count
                        settingsRow(
                            title: "Данные и диагностика",
                            subtitle: errCount > 0 ? "Ошибок: \(errCount)" : "Отчёты, копии и журнал",
                            systemImage: "slider.horizontal.3",
                            tint: errCount > 0 ? .red : .gray
                        )
                    }

                    Button {
                        Task { await store.checkUpdates(silent: false) }
                    } label: {
                        settingsRow(
                            title: "Обновления",
                            subtitle: "Сейчас v\(store.bridge.currentAppVersion()) · проверить",
                            systemImage: "arrow.down.circle.fill",
                            tint: .teal
                        )
                    }
                    .foregroundStyle(.primary)
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Настройки")
            .task {
                let settings = await UNUserNotificationCenter.current().notificationSettings()
                notifStatus = settings.authorizationStatus
            }
        }
    }

    private var notifSummary: String {
        switch notifStatus {
        case .authorized, .provisional, .ephemeral: return "Включены"
        case .denied: return "Нет доступа"
        case .notDetermined: return "Не запрошены"
        @unknown default: return "Неизвестно"
        }
    }

    private func settingsRow(title: String, subtitle: String, systemImage: String, tint: Color) -> some View {
        HStack(spacing: 12) {
            Image(systemName: systemImage)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
                .frame(width: 32, height: 32)
                .background(tint.gradient, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.body.weight(.medium))
                    .lineLimit(1)
                Text(subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .padding(.vertical, 2)
    }
}

private struct ProfileSettingsView: View {
    @Environment(AppStore.self) private var store

    @State private var fullName: String = ""
    @State private var groupCode: String = ""
    @State private var globalNotes: String = ""
    @State private var hasTermEnd: Bool = false
    @State private var termEndDate: Date = Date()
    @State private var anonymizeCloud: Bool = true
    @State private var initialized: Bool = false

    var body: some View {
        Form {
            Section("Студент") {
                TextField("ФИО (для поиска в таблицах)", text: $fullName)
                TextField("Группа", text: $groupCode)
                    .textInputAutocapitalization(.characters)
            }

            Section {
                Toggle("Конец семестра (начало сессии)", isOn: $hasTermEnd)
                if hasTermEnd {
                    DatePicker("Последний день учёбы", selection: $termEndDate, displayedComponents: .date)
                }
            } header: {
                Text("Семестр")
            } footer: {
                Text("После этой даты окна сдачи скрываются из расписания.")
            }

            Section("Контекст и приватность") {
                TextField("Общие учебные заметки", text: $globalNotes, axis: .vertical)
                    .lineLimit(2...4)
                Toggle("Скрывать ФИО во внешних API", isOn: $anonymizeCloud)
            }
        }
        .navigationTitle("Профиль")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            guard !initialized else { return }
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
            initialized = true
        }
        .onChange(of: fullName) { _, _ in scheduleAutoSave() }
        .onChange(of: groupCode) { _, _ in scheduleAutoSave() }
        .onChange(of: globalNotes) { _, _ in scheduleAutoSave() }
        .onChange(of: hasTermEnd) { _, _ in scheduleAutoSave() }
        .onChange(of: termEndDate) { _, _ in scheduleAutoSave() }
        .onChange(of: anonymizeCloud) { _, _ in scheduleAutoSave() }
    }

    private func scheduleAutoSave() {
        guard initialized else { return }
        let termEnd: KotlinLong? = hasTermEnd ? KotlinLong(value: OmniDateFormat.epochDayFromDate(termEndDate)) : nil
        let updated = StudentProfile(
            fullName: fullName.trimmingCharacters(in: .whitespacesAndNewlines),
            groupCode: groupCode.trimmingCharacters(in: .whitespacesAndNewlines),
            globalStudyNotes: globalNotes.trimmingCharacters(in: .whitespacesAndNewlines),
            termEndEpochDay: termEnd,
            anonymizeCloudPrompts: anonymizeCloud,
            onboardingCompleted: true
        )
        Task {
            _ = try? await store.bridge.saveProfile(profile: updated)
        }
    }
}

private struct AiSettingsView: View {
    @Environment(AppStore.self) private var store

    @State private var selectedProvider: ProviderType = .deepseek
    @State private var apiKeyInput: String = ""
    @State private var maskedKey: String = ""
    @State private var customBaseUrl: String = ""
    @State private var selectedModel: String = ""
    @State private var availableModels: [String] = []
    @State private var isTesting: Bool = false
    @State private var initialized: Bool = false

    private let cloudProviders: [ProviderType] = [.deepseek, .customOpenai]

    var body: some View {
        Form {
            Section {
                Picker("Провайдер", selection: $selectedProvider) {
                    ForEach(cloudProviders, id: \.self) { p in
                        Text(p.displayName).tag(p)
                    }
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets(top: 6, leading: 0, bottom: 6, trailing: 0))
                .onChange(of: selectedProvider) { _, newProvider in
                    Task {
                        await loadProviderDetails(newProvider)
                        await saveLlmSilently()
                    }
                }
            }

            Section {
                if selectedProvider == .customOpenai {
                    TextField("Base URL (https://.../v1)", text: $customBaseUrl)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .onChange(of: customBaseUrl) { _, _ in
                            Task { await saveLlmSilently() }
                        }
                }

                HStack {
                    SecureField(maskedKey.isEmpty ? "API-ключ" : "Ключ: \(maskedKey)", text: $apiKeyInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    if !apiKeyInput.trimmingCharacters(in: .whitespaces).isEmpty {
                        Button("Сохранить") {
                            Task { await commitApiKey() }
                        }
                        .buttonStyle(.borderless)
                    }
                }
            } header: {
                Text("Подключение")
            } footer: {
                Text("Ключ хранится локально и защищён системой.")
            }

            Section("Модель") {
                TextField("Название модели", text: $selectedModel)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onChange(of: selectedModel) { _, _ in
                        Task { await saveLlmSilently() }
                    }

                if !availableModels.isEmpty {
                    Picker("Из списка", selection: $selectedModel) {
                        ForEach(availableModels, id: \.self) { m in
                            Text(m).tag(m)
                        }
                    }
                }

                Button {
                    guard !isTesting else { return }
                    isTesting = true
                    Task { await testAndLoadModels() }
                } label: {
                    HStack {
                        if isTesting { ProgressView().padding(.trailing, 4) }
                        Text(isTesting ? "Проверка..." : "Проверить и загрузить модели")
                    }
                }
                .disabled(isTesting)
            }
        }
        .navigationTitle("Нейросеть")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !initialized else { return }
            let active = store.llmConfig.activeProvider
            selectedProvider = active == .aicoreLocal ? .deepseek : active
            customBaseUrl = store.llmConfig.customBaseUrl
            await loadProviderDetails(selectedProvider)
            initialized = true
        }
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

    private func commitApiKey() async {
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

    private func saveLlmSilently() async {
        guard initialized else { return }
        _ = try? await store.bridge.saveLlmSettings(
            provider: selectedProvider,
            apiKey: "",
            customBaseUrl: customBaseUrl,
            selectedModel: selectedModel
        )
    }

    private func testAndLoadModels() async {
        defer { isTesting = false }
        if !apiKeyInput.trimmingCharacters(in: .whitespaces).isEmpty {
            await commitApiKey()
        }
        let res = await store.runAction { try await store.bridge.testLlmConnection(provider: selectedProvider) }
        if res.ok, let fetched = try? await store.bridge.fetchProviderModels(provider: selectedProvider) {
            availableModels = fetched
        }
    }
}

private struct NotificationsSettingsView: View {
    @Environment(\.openURL) private var openURL
    @Binding var notifStatus: UNAuthorizationStatus

    var body: some View {
        Form {
            Section {
                HStack {
                    Text("Разрешение системы")
                    Spacer()
                    Text(statusLabel)
                        .foregroundStyle(notifStatus == .authorized ? .green : .orange)
                }
                if notifStatus != .authorized {
                    Button("Разрешить уведомления") {
                        Task {
                            _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
                            let settings = await UNUserNotificationCenter.current().notificationSettings()
                            notifStatus = settings.authorizationStatus
                        }
                    }
                }
                Button("Открыть настройки iOS") {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        openURL(url)
                    }
                }
            } footer: {
                Text("Уведомления о дедлайнах и тихий дайджест управляются системой.")
            }
        }
        .navigationTitle("Уведомления")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var statusLabel: String {
        switch notifStatus {
        case .authorized, .provisional, .ephemeral: return "Включены"
        case .denied: return "Отключены"
        case .notDetermined: return "Не запрошены"
        @unknown default: return "Неизвестно"
        }
    }
}

private struct DataAndDiagnosticsView: View {
    @Environment(AppStore.self) private var store
    @State private var sharePayload: SharePayload? = nil

    var body: some View {
        Form {
            Section("Экспорт") {
                Button {
                    Task {
                        do {
                            let res = try await store.bridge.exportCalculationsReport(anonymize: store.dashboard.profile.anonymizeCloudPrompts)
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
                    Label("Отчёт расчётов (.md)", systemImage: "doc.text")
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
                    Label("Резервная копия (JSON)", systemImage: "square.and.arrow.up")
                }
            }

            Section("Диагностика") {
                NavigationLink {
                    DiagnosticsView()
                } label: {
                    Label("Журнал (\(store.diagnosticLogs.count))", systemImage: "ladybug")
                }
            }
        }
        .navigationTitle("Данные и диагностика")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $sharePayload) { payload in
            ShareSheet(items: [payload.text])
        }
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
    @State private var confirmDisconnect: Bool = false

    private var isAuthInProgress: Bool {
        switch store.telegramStatus.step {
        case .waitPhone, .waitQr, .waitCode, .waitPassword, .initializing:
            return true
        case .disconnected, .error, .ready:
            return false
        }
    }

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
                Text("Только чтение — сообщения не отправляются.")
            }

            switch store.telegramStatus.step {
            case .disconnected, .error:
                Section("Ключи my.telegram.org") {
                    TextField("API ID (число)", text: $apiIdText)
                        .keyboardType(.numberPad)
                    SecureField("API Hash", text: $apiHash)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Подключить Telegram") {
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
                    Button("Войти по QR-коду") {
                        Task {
                            await store.runAction { try await store.bridge.telegramRequestQr() }
                        }
                    }
                }

            case .waitQr:
                Section("QR-авторизация") {
                    if let qrImage = makeQrImage(from: store.telegramStatus.qrLink) {
                        HStack {
                            Spacer()
                            Image(uiImage: qrImage)
                                .interpolation(.none)
                                .resizable()
                                .scaledToFit()
                                .frame(width: 210, height: 210)
                                .padding(12)
                                .background(.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            Spacer()
                        }
                        .padding(.vertical, 8)
                    } else if !store.telegramStatus.qrLink.isEmpty {
                        Text(store.telegramStatus.qrLink)
                            .font(.caption.monospaced())
                            .textSelection(.enabled)
                    }
                    Text("Отсканируй в Telegram: Настройки → Устройства → Подключить устройство.")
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
                        confirmDisconnect = true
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
        .toolbar {
            if isAuthInProgress {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Отмена") {
                        Task { await store.runAction { try await store.bridge.telegramDisconnect() } }
                    }
                }
            }
        }
        .alert("Отключить Telegram?", isPresented: $confirmDisconnect) {
            Button("Отмена", role: .cancel) {}
            Button("Отключить", role: .destructive) {
                Task { await store.runAction { try await store.bridge.telegramDisconnect() } }
            }
        } message: {
            Text("Текущая сессия будет сброшена.")
        }
        .onAppear {
            if store.telegramConfig.apiId > 0 && apiIdText.isEmpty {
                apiIdText = "\(store.telegramConfig.apiId)"
            }
        }
    }

    private func makeQrImage(from link: String) -> UIImage? {
        guard !link.isEmpty else { return nil }
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(link.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 8, y: 8))
        guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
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
            ToolbarItemGroup(placement: .topBarTrailing) {
                if !store.diagnosticLogs.isEmpty {
                    Button {
                        let text = store.diagnosticLogs.map { "[\($0.level.name)/\($0.tag)] \($0.message)" }.joined(separator: "\n")
                        UIPasteboard.general.string = text
                        store.showToast("Журнал скопирован", isError: false)
                    } label: {
                        Image(systemName: "doc.on.doc")
                    }
                    .accessibilityLabel("Копировать")
                }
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
