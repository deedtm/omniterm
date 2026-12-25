import Foundation

/// Dynamically locates the shared App Group container without hardcoding a team-specific ID.
/// Falls back gracefully to the app's own Documents / standard UserDefaults when sideloaded
/// without App Group entitlements (e.g. free Apple ID / SideStore).
public enum AppGroupLocator {

    public static var appGroupIdentifier: String {
        let bundleId = Bundle.main.bundleIdentifier ?? "io.github.deedtm.omniterm"
        let baseId: String
        if bundleId.hasSuffix(".widget") {
            baseId = String(bundleId.dropLast(".widget".count))
        } else if bundleId.hasSuffix(".share") {
            baseId = String(bundleId.dropLast(".share".count))
        } else {
            baseId = bundleId
        }
        return "group.\(baseId)"
    }

    public static var urlSchemeBase: String { "omniterm" }

    public static func containerURL() -> URL? {
        if let groupUrl = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: appGroupIdentifier
        ) {
            return groupUrl
        }
        return FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
    }

    public static func sharedDefaults() -> UserDefaults {
        UserDefaults(suiteName: appGroupIdentifier) ?? .standard
    }

    public static func sharedInboxDirectory() -> URL? {
        guard let root = containerURL() else { return nil }
        var dir = root.appendingPathComponent("shared_inbox", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)
        return dir
    }

    public static func excludeFromBackup(_ url: URL) {
        var mutable = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutable.setResourceValues(values)
    }

    public static func widgetSnapshotFileURL() -> URL? {
        containerURL()?.appendingPathComponent("widget_snapshot.json")
    }

    public static func pendingSharePayloadFileURL() -> URL? {
        containerURL()?.appendingPathComponent("pending_share_payload.json")
    }
}
