import Foundation
import Observation
@preconcurrency import OmniTermShared

// Immutable Kotlin data classes bridged from KMP via Objective-C
extension InboxAttachment: @retroactive @unchecked Sendable {}
extension InboxProposal: @retroactive @unchecked Sendable {}
import UserNotifications

extension IosAppBridge: @unchecked @retroactive Sendable {}

@MainActor
@Observable
final class AppStore {

    let bridge: IosAppBridge

    var dashboard: DashboardState
    var aiJobState: AiJobState
    var llmConfig: LlmProviderConfig
    var telegramStatus: TelegramStatus
    var telegramConfig: TelegramConfig
    var allSources: [DataSource] = []
    var studyNotes: [StudyInfoNote] = []
    var diagnosticLogs: [DiagnosticLogEntry] = []

    var isRefreshing: Bool = false
    var toastMessage: String? = nil
    var toastIsError: Bool = false
    var availableUpdate: AppUpdateInfo? = nil
    var showUpdateAlert: Bool = false
    var hasLoadedProfile: Bool = false

    private var streamTasks: [Task<Void, Never>] = []
    private var toastDismissTask: Task<Void, Never>? = nil

    init(bridge: IosAppBridge = IosAppBridge()) {
        self.bridge = bridge
        self.dashboard = bridge.emptyDashboardState()
        self.aiJobState = bridge.defaultAiJobState()
        self.llmConfig = bridge.defaultLlmConfig()
        self.telegramStatus = bridge.defaultTelegramStatus()
        self.telegramConfig = bridge.defaultTelegramConfig()
        startObservers()
    }

    func startObservers() {
        streamTasks.forEach { $0.cancel() }
        let bridge = self.bridge
        streamTasks = [
            Task { [weak self] in
                for await state in bridge.observeDashboard() {
                    guard let self else { break }
                    self.dashboard = state
                    self.hasLoadedProfile = true
                }
            },
            Task { [weak self] in
                for await job in bridge.observeAiJobState() {
                    guard let self else { break }
                    self.aiJobState = job
                }
            },
            Task { [weak self] in
                for await cfg in bridge.observeLlmConfig() {
                    guard let self else { break }
                    self.llmConfig = cfg
                }
            },
            Task { [weak self] in
                for await tg in bridge.observeTelegramStatus() {
                    guard let self else { break }
                    self.telegramStatus = tg
                }
            },
            Task { [weak self] in
                for await cfg in bridge.observeTelegramConfig() {
                    guard let self else { break }
                    self.telegramConfig = cfg
                }
            },
            Task { [weak self] in
                for await sources in bridge.observeAllSources() {
                    guard let self else { break }
                    self.allSources = sources
                }
            },
            Task { [weak self] in
                for await notes in bridge.observeStudyInfoNotes() {
                    guard let self else { break }
                    self.studyNotes = notes
                }
            },
            Task { [weak self] in
                for await logs in bridge.observeDiagnosticLogs() {
                    guard let self else { break }
                    self.diagnosticLogs = logs
                }
            }
        ]
    }

    func onAppLaunch() async {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        if settings.authorizationStatus == .notDetermined {
            _ = try? await center.requestAuthorization(options: [.alert, .sound, .badge])
        }
        try? await bridge.telegramConnectIfConfigured()
        await checkUpdates(silent: true)
    }

    func showToast(_ message: String, isError: Bool = false) {
        toastDismissTask?.cancel()
        toastMessage = message
        toastIsError = isError
        toastDismissTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(3.5))
            guard !Task.isCancelled else { return }
            self?.toastMessage = nil
        }
    }

    func handleResult(_ res: IosActionResult) {
        showToast(res.message, isError: !res.ok)
    }

    @discardableResult
    func runAction(_ operation: () async throws -> IosActionResult) async -> IosActionResult {
        do {
            let res = try await operation()
            handleResult(res)
            return res
        } catch is CancellationError {
            return IosActionResult(ok: false, message: "Операция отменена", payload: "")
        } catch {
            let err = IosActionResult(ok: false, message: error.localizedDescription, payload: "")
            handleResult(err)
            return err
        }
    }

    func refreshAllAndGeneratePlan() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        defer { isRefreshing = false }
        await runAction { try await bridge.refreshAllAndGeneratePlan() }
    }

    func syncAllSources() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        defer { isRefreshing = false }
        await runAction { try await bridge.syncAllSources() }
    }

    func checkUpdates(silent: Bool = false) async {
        guard let info = try? await bridge.checkForAppUpdate() else {
            if !silent {
                showToast("Не удалось проверить обновления", isError: true)
            }
            return
        }
        availableUpdate = info
        if info.isUpdateAvailable {
            showUpdateAlert = true
        } else if !silent {
            showToast("Установлена актуальная версия v\(info.currentVersion)")
        }
    }

    func copyImportedFileToSandbox(url: URL) -> (uriString: String, displayName: String)? {
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }

        let fm = FileManager.default
        guard let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first else {
            return nil
        }
        let importsDir = docs.appendingPathComponent("Imports", isDirectory: true)
        try? fm.createDirectory(at: importsDir, withIntermediateDirectories: true)

        let displayName = url.lastPathComponent
        let dest = importsDir.appendingPathComponent("\(UUID().uuidString)_\(displayName)")
        do {
            if fm.fileExists(atPath: dest.path) {
                try fm.removeItem(at: dest)
            }
            try fm.copyItem(at: url, to: dest)
            return (dest.absoluteString, displayName)
        } catch {
            showToast("Не удалось скопировать файл: \(error.localizedDescription)", isError: true)
            return nil
        }
    }

    func saveTempImageData(_ data: Data, fileName: String = "photo.jpg") -> String? {
        let fm = FileManager.default
        let dest = fm.temporaryDirectory.appendingPathComponent("\(UUID().uuidString)_\(fileName)")
        do {
            try data.write(to: dest, options: .atomic)
            return dest.absoluteString
        } catch {
            return nil
        }
    }
}
