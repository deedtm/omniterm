import Foundation
import Observation
import UniformTypeIdentifiers
import UserNotifications
import WidgetKit
@preconcurrency import OmniTermShared

// Immutable Kotlin data classes bridged from KMP via Objective-C
extension InboxAttachment: @retroactive @unchecked Sendable {}
extension InboxProposal: @retroactive @unchecked Sendable {}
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
    var generalMemories: [SubjectMemoryEntry] = []
    var changeEvents: [ChangeEvent] = []
    var unreadChangesCount: Int = 0
    var calendarWeeks: [WeekOverloadSummary] = []
    var groupOverview: GroupSemesterOverview
    var diagnosticLogs: [DiagnosticLogEntry] = []

    var selectedTab: Int = 0
    var showInboxSheet: Bool = false
    var pendingInboxText: String = ""
    var pendingInboxAttachments: [InboxAttachment] = []
    var pendingInboxVersion: Int = 0
    var pendingSubjectId: String? = nil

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
        self.groupOverview = bridge.emptyGroupOverview()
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
                for await mems in bridge.observeGeneralMemories() {
                    guard let self else { break }
                    self.generalMemories = mems.filter { $0.status == .active }
                }
            },
            Task { [weak self] in
                for await events in bridge.observeChangeEvents() {
                    guard let self else { break }
                    self.changeEvents = events
                }
            },
            Task { [weak self] in
                for await cnt in bridge.observeUnreadChangesCount() {
                    guard let self else { break }
                    self.unreadChangesCount = cnt.intValue
                }
            },
            Task { [weak self] in
                for await weeks in bridge.observeCalendarSchedule() {
                    guard let self else { break }
                    self.calendarWeeks = weeks
                }
            },
            Task { [weak self] in
                for await overview in bridge.observeGroupOverview() {
                    guard let self else { break }
                    self.groupOverview = overview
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
        SharedInboxPayloadBridge.cleanupExpiredFiles()
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        if settings.authorizationStatus == .notDetermined {
            _ = try? await center.requestAuthorization(options: [.alert, .sound, .badge])
        }
        try? await bridge.telegramConnectIfConfigured()
        consumePendingSharedInbox()
        await refreshWidgetSnapshot()
        await checkUpdates(silent: true)
    }

    func refreshWidgetSnapshot() async {
        guard let rawJson = try? await bridge.buildWidgetSnapshotJson(), !rawJson.isEmpty else { return }
        SharedWidgetSnapshot.saveRawJson(rawJson)
        WidgetCenter.shared.reloadAllTimelines()
    }

    private static let maxImportFileBytes: Int64 = 15 * 1024 * 1024

    func consumePendingSharedInbox() {
        guard let payload = SharedInboxPayloadBridge.consumePayload() else { return }
        let inboxRoot = AppGroupLocator.sharedInboxDirectory().map {
            "/\($0.resolvingSymlinksInPath().path.trimmingCharacters(in: CharacterSet(charactersIn: "/")))/"
        }
        guard let inboxRoot else { return }
        var copied: [InboxAttachment] = []
        for rec in payload.attachments {
            guard let srcUrl = URL(string: rec.fileURLString), srcUrl.isFileURL else { continue }
            let resolvedSrc = srcUrl.resolvingSymlinksInPath()
            if !resolvedSrc.path.hasPrefix(inboxRoot) {
                continue
            }
            if let imported = copyImportedFileToSandbox(url: resolvedSrc, preferredDisplayName: rec.displayName) {
                copied.append(
                    InboxAttachment(
                        uriString: imported.uriString,
                        displayName: imported.displayName,
                        mimeType: rec.mimeType
                    )
                )
            }
            try? FileManager.default.removeItem(at: resolvedSrc)
        }
        pendingInboxText = payload.text
        pendingInboxAttachments = copied
        pendingInboxVersion += 1
        showInboxSheet = true
    }

    func handleDeepLink(url: URL) {
        if url.isFileURL {
            if let imported = copyImportedFileToSandbox(url: url) {
                let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType ?? "application/octet-stream"
                pendingInboxText = ""
                pendingInboxAttachments = [
                    InboxAttachment(uriString: imported.uriString, displayName: imported.displayName, mimeType: mime)
                ]
                pendingInboxVersion += 1
                showInboxSheet = true
            }
            return
        }
        guard url.scheme?.lowercased() == AppGroupLocator.urlSchemeBase else { return }
        switch url.host?.lowercased() {
        case "inbox":
            consumePendingSharedInbox()
            showInboxSheet = true
        case "week":
            selectedTab = 1
        case "subject":
            let id = url.pathComponents.dropFirst().first
            if let id, !id.isEmpty {
                selectedTab = 2
                pendingSubjectId = id
            }
        default:
            break
        }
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
    func runAction(_ operation: @MainActor () async throws -> IosActionResult) async -> IosActionResult {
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
        await refreshWidgetSnapshot()
    }

    func syncAllSources() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        defer { isRefreshing = false }
        await runAction { try await bridge.syncAllSources() }
        await refreshWidgetSnapshot()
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

    private func sanitizeLeafName(_ raw: String, fallback: String = "file") -> String {
        let leaf = raw.components(separatedBy: CharacterSet(charactersIn: "/\\")).last ?? fallback
        let trimmed = leaf.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "..", with: "_")
            .replacingOccurrences(of: " ", with: "_")
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "._-"))
        let cleaned = trimmed.unicodeScalars.map { allowed.contains($0) ? Character($0) : "_" }
        let result = String(cleaned).trimmingCharacters(in: CharacterSet(charactersIn: "._"))
        return result.isEmpty ? fallback : String(result.prefix(80))
    }

    func copyImportedFileToSandbox(url: URL, preferredDisplayName: String? = nil) -> (uriString: String, displayName: String)? {
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }

        let fm = FileManager.default
        guard let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first else {
            return nil
        }
        let resolvedSource = url.resolvingSymlinksInPath()
        let forbiddenPrefixes: [String] = [
            docs.appendingPathComponent("OmniTermData").resolvingSymlinksInPath().path + "/",
            docs.appendingPathComponent("tdlib_db").resolvingSymlinksInPath().path + "/",
            fm.urls(for: .cachesDirectory, in: .userDomainMask).first
                .map { $0.appendingPathComponent("tdlib_files").resolvingSymlinksInPath().path + "/" }
        ].compactMap { $0 }
        if forbiddenPrefixes.contains(where: { resolvedSource.path.hasPrefix($0) }) {
            return nil
        }

        do {
            let values = try resolvedSource.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
            guard values.isRegularFile == true,
                  let size = values.fileSize,
                  size > 0,
                  Int64(size) <= Self.maxImportFileBytes else {
                showToast("Файл не подходит или превышает 15 МБ", isError: true)
                return nil
            }
        } catch {
            showToast("Не удалось прочитать файл: \(error.localizedDescription)", isError: true)
            return nil
        }

        let importsDir = docs.appendingPathComponent("Imports", isDirectory: true)
        try? fm.createDirectory(at: importsDir, withIntermediateDirectories: true)
        AppGroupLocator.excludeFromBackup(importsDir)

        let rawName: String
        if let preferredDisplayName, !preferredDisplayName.isEmpty {
            rawName = preferredDisplayName
        } else {
            rawName = resolvedSource.lastPathComponent
        }
        let safeName = sanitizeLeafName(rawName, fallback: "document")
        let dest = importsDir.appendingPathComponent("\(UUID().uuidString)_\(safeName)")
        do {
            if fm.fileExists(atPath: dest.path) {
                try fm.removeItem(at: dest)
            }
            try fm.copyItem(at: resolvedSource, to: dest)
            AppGroupLocator.excludeFromBackup(dest)
            return (dest.absoluteString, safeName)
        } catch {
            showToast("Не удалось скопировать файл: \(error.localizedDescription)", isError: true)
            return nil
        }
    }

    func saveTempImageData(_ data: Data, fileName: String = "photo.jpg") -> String? {
        let fm = FileManager.default
        let safeName = sanitizeLeafName(fileName, fallback: "photo.jpg")
        let dest = fm.temporaryDirectory.appendingPathComponent("\(UUID().uuidString)_\(safeName)")
        do {
            try data.write(to: dest, options: .atomic)
            AppGroupLocator.excludeFromBackup(dest)
            return dest.absoluteString
        } catch {
            showToast("Не удалось сохранить фото: \(error.localizedDescription)", isError: true)
            return nil
        }
    }
}
