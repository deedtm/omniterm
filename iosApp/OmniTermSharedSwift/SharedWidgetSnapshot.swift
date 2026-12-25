import Foundation

public struct SharedWidgetDeadlineItem: Codable, Sendable, Identifiable {
    public let id: String
    public let subjectId: String
    public let subjectName: String
    public let subjectColorHex: Int64
    public let title: String
    public let dueEpochDay: Int64?
    public let hasLatePenalty: Bool

    public init(
        id: String,
        subjectId: String,
        subjectName: String,
        subjectColorHex: Int64,
        title: String,
        dueEpochDay: Int64? = nil,
        hasLatePenalty: Bool = false
    ) {
        self.id = id
        self.subjectId = subjectId
        self.subjectName = subjectName
        self.subjectColorHex = subjectColorHex
        self.title = title
        self.dueEpochDay = dueEpochDay
        self.hasLatePenalty = hasLatePenalty
    }
}

public struct SharedWidgetSubjectItem: Codable, Sendable, Identifiable {
    public let id: String
    public let name: String
    public let colorHex: Int64
    public let temperature: String
    public let scoreText: String
    public let statusNote: String

    public init(
        id: String,
        name: String,
        colorHex: Int64,
        temperature: String,
        scoreText: String,
        statusNote: String
    ) {
        self.id = id
        self.name = name
        self.colorHex = colorHex
        self.temperature = temperature
        self.scoreText = scoreText
        self.statusNote = statusNote
    }
}

/// Pure-Swift Codable mirror of Kotlin `WidgetSnapshot`.
/// Zero dependency on OmniTermShared.xcframework.
public struct SharedWidgetSnapshot: Codable, Sendable {
    public let generatedAtEpochMs: Int64
    public let generatedEpochDay: Int64
    public let headlineTemp: String
    public let headlineText: String
    public let urgentCount: Int
    public let soonCount: Int
    public let calmCount: Int
    public let unreadChangesCount: Int
    public let weekLoadLevel: String
    public let weekDeadlinesCount: Int
    public let topDeadlines: [SharedWidgetDeadlineItem]
    public let topSubjects: [SharedWidgetSubjectItem]

    public static let placeholder = SharedWidgetSnapshot(
        generatedAtEpochMs: 0,
        generatedEpochDay: 0,
        headlineTemp: "CALM",
        headlineText: "Всё спокойно",
        urgentCount: 0,
        soonCount: 0,
        calmCount: 0,
        unreadChangesCount: 0,
        weekLoadLevel: "LIGHT",
        weekDeadlinesCount: 0,
        topDeadlines: [],
        topSubjects: []
    )

    public init(
        generatedAtEpochMs: Int64,
        generatedEpochDay: Int64,
        headlineTemp: String,
        headlineText: String,
        urgentCount: Int,
        soonCount: Int,
        calmCount: Int,
        unreadChangesCount: Int,
        weekLoadLevel: String,
        weekDeadlinesCount: Int,
        topDeadlines: [SharedWidgetDeadlineItem],
        topSubjects: [SharedWidgetSubjectItem]
    ) {
        self.generatedAtEpochMs = generatedAtEpochMs
        self.generatedEpochDay = generatedEpochDay
        self.headlineTemp = headlineTemp
        self.headlineText = headlineText
        self.urgentCount = urgentCount
        self.soonCount = soonCount
        self.calmCount = calmCount
        self.unreadChangesCount = unreadChangesCount
        self.weekLoadLevel = weekLoadLevel
        self.weekDeadlinesCount = weekDeadlinesCount
        self.topDeadlines = topDeadlines
        self.topSubjects = topSubjects
    }

    public static func saveRawJson(_ rawJson: String) {
        guard !rawJson.isEmpty, let url = AppGroupLocator.widgetSnapshotFileURL() else { return }
        let data = Data(rawJson.utf8)
        try? data.write(to: url, options: .atomic)
        AppGroupLocator.excludeFromBackup(url)
        AppGroupLocator.sharedDefaults().set(rawJson, forKey: "widget_snapshot_json")
    }

    public static func load() -> SharedWidgetSnapshot {
        let decoder = JSONDecoder()
        if let url = AppGroupLocator.widgetSnapshotFileURL(),
           let data = try? Data(contentsOf: url),
           let decoded = try? decoder.decode(SharedWidgetSnapshot.self, from: data) {
            return decoded
        }
        if let raw = AppGroupLocator.sharedDefaults().string(forKey: "widget_snapshot_json"),
           let data = raw.data(using: .utf8),
           let decoded = try? decoder.decode(SharedWidgetSnapshot.self, from: data) {
            return decoded
        }
        return .placeholder
    }
}
