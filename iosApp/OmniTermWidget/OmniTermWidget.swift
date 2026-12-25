import SwiftUI
import WidgetKit

struct OmniTermWidgetEntry: TimelineEntry {
    let date: Date
    let snapshot: SharedWidgetSnapshot
}

struct OmniTermWidgetProvider: TimelineProvider {
    func placeholder(in context: Context) -> OmniTermWidgetEntry {
        OmniTermWidgetEntry(date: .now, snapshot: .placeholder)
    }

    func getSnapshot(in context: Context, completion: @escaping (OmniTermWidgetEntry) -> Void) {
        completion(OmniTermWidgetEntry(date: .now, snapshot: SharedWidgetSnapshot.load()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<OmniTermWidgetEntry>) -> Void) {
        let entry = OmniTermWidgetEntry(date: .now, snapshot: SharedWidgetSnapshot.load())
        let nextUpdate = Calendar.current.date(byAdding: .minute, value: 30, to: .now) ?? .now.addingTimeInterval(1800)
        completion(Timeline(entries: [entry], policy: .after(nextUpdate)))
    }
}

struct OmniTermWidgetEntryView: View {
    @Environment(\.widgetFamily) private var family
    let entry: OmniTermWidgetEntry

    private var accentColor: Color {
        switch entry.snapshot.headlineTemp {
        case "BURNING": return Color(red: 0.78, green: 0.25, blue: 0.23)
        case "ATTENTION": return Color(red: 0.76, green: 0.45, blue: 0.08)
        default: return Color(red: 0.12, green: 0.50, blue: 0.44)
        }
    }

    private var inboxURL: URL? {
        URL(string: "\(AppGroupLocator.urlSchemeBase)://inbox")
    }

    private var liveTodayEpochDay: Int64 {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = .gmt
        let comps = Calendar.current.dateComponents([.year, .month, .day], from: entry.date)
        let utcDate = utc.date(from: comps) ?? entry.date
        return Int64(floor(utcDate.timeIntervalSince1970 / 86_400.0))
    }

    var body: some View {
        switch family {
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text("OmniTerm")
                    .font(.caption2.weight(.bold))
                Text(entry.snapshot.headlineText)
                    .font(.caption.weight(.semibold))
                    .lineLimit(1)
                if let first = entry.snapshot.topDeadlines.first {
                    Text(first.title)
                        .font(.caption2)
                        .lineLimit(1)
                }
            }
            .widgetURL(inboxURL)

        case .systemSmall:
            VStack(alignment: .leading, spacing: 6) {
                Text("OmniTerm")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(accentColor)
                Text(entry.snapshot.headlineText)
                    .font(.subheadline.weight(.bold))
                    .lineLimit(2)
                Spacer()
                if let first = entry.snapshot.topDeadlines.first {
                    Text(first.title)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                } else {
                    Text("Нажми для вброса")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .widgetURL(inboxURL)

        default:
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("OmniTerm")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(accentColor)
                        Text(entry.snapshot.headlineText)
                            .font(.headline)
                            .lineLimit(1)
                    }
                    Spacer()
                    if let url = inboxURL {
                        Link(destination: url) {
                            Text("Вброс")
                                .font(.caption.weight(.bold))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(accentColor.opacity(0.16), in: Capsule())
                                .foregroundStyle(accentColor)
                        }
                    }
                }
                if !entry.snapshot.topDeadlines.isEmpty {
                    ForEach(entry.snapshot.topDeadlines.prefix(3)) { dl in
                        HStack {
                            Text("• \(dl.title)")
                                .font(.caption)
                                .lineLimit(1)
                            Spacer()
                            if let due = dl.dueEpochDay {
                                let diff = Int(due - liveTodayEpochDay)
                                Text(diff < 0 ? "проср." : diff == 0 ? "сегодня" : diff == 1 ? "завтра" : "\(diff)д")
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(dl.hasLatePenalty ? .red : .secondary)
                            }
                        }
                    }
                } else {
                    Text("Ближайших дедлайнов нет — всё ровно.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .widgetURL(URL(string: "\(AppGroupLocator.urlSchemeBase)://week"))
        }
    }
}

struct OmniTermWidget: Widget {
    let kind: String = "OmniTermWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: OmniTermWidgetProvider()) { entry in
            OmniTermWidgetEntryView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("OmniTerm")
        .description("Спокойный обзор курсов, ближайших дедлайнов и быстрый переход во «Вброс».")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular])
    }
}

@main
struct OmniTermWidgetBundle: WidgetBundle {
    var body: some Widget {
        OmniTermWidget()
    }
}
