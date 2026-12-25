import Foundation

public struct SharedInboxAttachmentRecord: Codable, Sendable {
    public let fileURLString: String
    public let displayName: String
    public let mimeType: String

    public init(fileURLString: String, displayName: String, mimeType: String) {
        self.fileURLString = fileURLString
        self.displayName = displayName
        self.mimeType = mimeType
    }
}

public struct SharedInboxPayload: Codable, Sendable {
    public let text: String
    public let attachments: [SharedInboxAttachmentRecord]
    public let createdAtEpochMs: Int64

    public init(text: String, attachments: [SharedInboxAttachmentRecord], createdAtEpochMs: Int64) {
        self.text = text
        self.attachments = attachments
        self.createdAtEpochMs = createdAtEpochMs
    }
}

public enum SharedInboxPayloadBridge {
    private static let maxFileBytes: Int64 = 15 * 1024 * 1024

    public static func savePayload(_ payload: SharedInboxPayload) {
        guard let url = AppGroupLocator.pendingSharePayloadFileURL() else { return }
        if let data = try? JSONEncoder().encode(payload) {
            try? data.write(to: url, options: .atomic)
            AppGroupLocator.excludeFromBackup(url)
        }
    }

    public static func consumePayload() -> SharedInboxPayload? {
        guard let url = AppGroupLocator.pendingSharePayloadFileURL(),
              FileManager.default.fileExists(atPath: url.path) else {
            return nil
        }
        defer { try? FileManager.default.removeItem(at: url) }
        guard let data = try? Data(contentsOf: url),
              let payload = try? JSONDecoder().decode(SharedInboxPayload.self, from: data) else {
            return nil
        }
        return payload
    }

    private static func sanitizeLeafName(_ raw: String, fallback: String = "attachment") -> String {
        let leaf = raw.components(separatedBy: CharacterSet(charactersIn: "/\\")).last ?? fallback
        let trimmed = leaf.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "..", with: "_")
            .replacingOccurrences(of: " ", with: "_")
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "._-"))
        let cleaned = trimmed.unicodeScalars.map { allowed.contains($0) ? Character($0) : "_" }
        let result = String(cleaned).trimmingCharacters(in: CharacterSet(charactersIn: "._"))
        return result.isEmpty ? fallback : String(result.prefix(80))
    }

    public static func copyFileIntoSharedInbox(sourceURL: URL, preferredName: String, mimeType: String) -> SharedInboxAttachmentRecord? {
        guard let dir = AppGroupLocator.sharedInboxDirectory() else { return nil }
        let safeLeaf = sanitizeLeafName(preferredName)
        let dest = dir.appendingPathComponent("\(UUID().uuidString)_\(safeLeaf)")
        let needsStop = sourceURL.startAccessingSecurityScopedResource()
        defer { if needsStop { sourceURL.stopAccessingSecurityScopedResource() } }
        do {
            let resolved = sourceURL.resolvingSymlinksInPath()
            let values = try resolved.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
            guard values.isRegularFile == true,
                  let size = values.fileSize,
                  size > 0,
                  Int64(size) <= maxFileBytes else {
                return nil
            }
            if FileManager.default.fileExists(atPath: dest.path) {
                try FileManager.default.removeItem(at: dest)
            }
            try FileManager.default.copyItem(at: resolved, to: dest)
            AppGroupLocator.excludeFromBackup(dest)
            return SharedInboxAttachmentRecord(
                fileURLString: dest.absoluteString,
                displayName: safeLeaf,
                mimeType: mimeType
            )
        } catch {
            try? FileManager.default.removeItem(at: dest)
            return nil
        }
    }

    public static func saveDataIntoSharedInbox(data: Data, fileName: String, mimeType: String) -> SharedInboxAttachmentRecord? {
        guard Int64(data.count) <= maxFileBytes,
              let dir = AppGroupLocator.sharedInboxDirectory() else { return nil }
        let safeLeaf = sanitizeLeafName(fileName, fallback: "shared_file")
        let dest = dir.appendingPathComponent("\(UUID().uuidString)_\(safeLeaf)")
        do {
            try data.write(to: dest, options: .atomic)
            AppGroupLocator.excludeFromBackup(dest)
            return SharedInboxAttachmentRecord(
                fileURLString: dest.absoluteString,
                displayName: safeLeaf,
                mimeType: mimeType
            )
        } catch {
            return nil
        }
    }

    public static func cleanupExpiredFiles(maxAgeSeconds: TimeInterval = 86_400) {
        guard let dir = AppGroupLocator.sharedInboxDirectory(),
              let files = try? FileManager.default.contentsOfDirectory(
                at: dir,
                includingPropertiesForKeys: [.contentModificationDateKey]
              ) else { return }
        let cutoff = Date().addingTimeInterval(-maxAgeSeconds)
        for file in files {
            if let values = try? file.resourceValues(forKeys: [.contentModificationDateKey]),
               let mod = values.contentModificationDate,
               mod < cutoff {
                try? FileManager.default.removeItem(at: file)
            }
        }
    }
}
