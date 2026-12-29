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
        case "BURNING": return Color(red: 0.85, green: 0.28, blue: 0.24)
        case "ATTENTION": return Color(red: 0.86, green: 0.50, blue: 0.12)
        default: return Color(red: 0.12, green: 0.56, blue: 0.48)
        }
    }

    private var inboxURL: URL? {
        URL(string: "\(AppGroupLocator.urlSchemeBase)://inbox")
    }

    private var weekURL: URL? {
        URL(string: "\(AppGroupLocator.urlSchemeBase)://week")
    }

    private var liveTodayEpochDay: Int64 {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = .gmt
        let comps = Calendar.current.dateComponents([.year, .month, .day], from: entry.date)
        let utcDate = utc.date(from: comps) ?? entry.date
        return Int64(floor(utcDate.timeIntervalSince1970 / 86_400.0))
    }

    private var dateHeaderRu: String {
        entry.date.formatted(
            .dateTime.day().month(.abbreviated).weekday(.abbreviated).locale(Locale(identifier: "ru_RU"))
        ).replacingOccurrences(of: ".", with: "")
    }

    var body: some View {
        switch family {
        case .accessoryCircular:
            accessoryCircularView
        case .accessoryRectangular:
            accessoryRectangularView
        case .systemSmall:
            smallView
        case .systemLarge:
            largeView
        default:
            mediumView
        }
    }

    private var accessoryCircularView: some View {
        let first = entry.snapshot.topDeadlines.first
        let hero: String = {
            if let due = first?.dueEpochDay {
                return formatDueTiny(due)
            }
            if entry.snapshot.urgentCount > 0 { return "\(entry.snapshot.urgentCount)" }
            return "Ок"
        }()
        return ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: 1) {
                Text(hero)
                    .font(.headline.weight(.bold))
                    .minimumScaleFactor(0.6)
                    .lineLimit(1)
                Text(first != nil ? "сдача" : "всё ок")
                    .font(.system(size: 9, weight: .medium))
                    .lineLimit(1)
            }
            .padding(.horizontal, 5)
        }
        .widgetURL(weekURL)
    }

    private var accessoryRectangularView: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(dateHeaderRu)
                .font(.caption2.weight(.bold))
            Text(entry.snapshot.headlineText)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
            if let first = entry.snapshot.topDeadlines.first {
                let due = first.dueEpochDay.map { " · \(formatDueShort($0))" } ?? ""
                Text("\(first.title)\(due)")
                    .font(.caption2)
                    .lineLimit(1)
            }
        }
        .widgetURL(weekURL)
    }

    private var smallView: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(dateHeaderRu)
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(accentColor)
                    Text(compactHeadline)
                        .font(.subheadline.weight(.bold))
                        .lineLimit(1)
                }
                Spacer(minLength: 4)
                if let url = inboxURL {
                    Link(destination: url) {
                        Text("+")
                            .font(.subheadline.weight(.bold))
                            .frame(width: 32, height: 32)
                            .background(accentColor.opacity(0.18), in: Circle())
                            .foregroundStyle(accentColor)
                    }
                }
            }

            if entry.snapshot.topDeadlines.isEmpty {
                Spacer()
                Text("Всё спокойно")
                    .font(.title3.weight(.bold))
                Text("Дедлайнов нет")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                VStack(spacing: 6) {
                    ForEach(entry.snapshot.topDeadlines.prefix(2)) { dl in
                        deadlineRowCard(dl, showSubject: false, compact: true)
                    }
                }
                .frame(maxHeight: .infinity)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(weekURL)
    }

    private var mediumView: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center) {
                Text("\(dateHeaderRu) · \(entry.snapshot.headlineText)")
                    .font(.subheadline.weight(.bold))
                    .lineLimit(1)
                Spacer(minLength: 8)
                if let url = inboxURL {
                    Link(destination: url) {
                        Text("+ Вброс")
                            .font(.caption.weight(.bold))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(accentColor.opacity(0.18), in: Capsule())
                            .foregroundStyle(accentColor)
                    }
                }
            }

            if !entry.snapshot.topDeadlines.isEmpty {
                VStack(spacing: 6) {
                    ForEach(entry.snapshot.topDeadlines.prefix(3)) { dl in
                        deadlineRowCard(dl, showSubject: false, compact: true)
                    }
                }
                .frame(maxHeight: .infinity)
            } else if !entry.snapshot.topSubjects.isEmpty {
                VStack(spacing: 6) {
                    ForEach(entry.snapshot.topSubjects.prefix(2)) { subj in
                        subjectPulseCard(subj)
                    }
                }
                .frame(maxHeight: .infinity)
            } else {
                calmEmptyCard
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(weekURL)
    }

    private var largeView: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(dateHeaderRu)
                        .font(.caption.weight(.bold))
                        .foregroundStyle(accentColor)
                    Text(entry.snapshot.headlineText)
                        .font(.title3.weight(.bold))
                        .lineLimit(1)
                }
                Spacer(minLength: 8)
                if let url = inboxURL {
                    Link(destination: url) {
                        Text("+ Вброс")
                            .font(.caption.weight(.bold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(accentColor.opacity(0.18), in: Capsule())
                            .foregroundStyle(accentColor)
                    }
                }
            }

            if entry.snapshot.topDeadlines.isEmpty {
                calmEmptyCard
            } else {
                VStack(spacing: 7) {
                    ForEach(entry.snapshot.topDeadlines.prefix(5)) { dl in
                        deadlineRowCard(dl, showSubject: true, compact: false)
                    }
                }
                .frame(maxHeight: .infinity)
            }

            if !entry.snapshot.topSubjects.isEmpty {
                HStack(spacing: 6) {
                    ForEach(entry.snapshot.topSubjects.prefix(3)) { subj in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(subj.name)
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(colorFromHex(subj.colorHex))
                                .lineLimit(1)
                            Text(subj.scoreText.isEmpty ? tempLabelShort(subj.temperature) : subj.scoreText)
                                .font(.caption.weight(.bold))
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                        .background(Color.secondary.opacity(0.12), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .widgetURL(weekURL)
    }

    private func deadlineRowCard(_ dl: SharedWidgetDeadlineItem, showSubject: Bool, compact: Bool) -> some View {
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(colorFromHex(dl.subjectColorHex))
                .frame(width: 4)
                .padding(.vertical, 2)
            VStack(alignment: .leading, spacing: 1) {
                Text(dl.title)
                    .font(compact ? .caption.weight(.bold) : .subheadline.weight(.bold))
                    .lineLimit(1)
                if showSubject && !dl.subjectName.isEmpty {
                    Text(dl.subjectName)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 4)
            if let due = dl.dueEpochDay {
                duePill(dueEpochDay: due, hasPenalty: dl.hasLatePenalty)
            }
        }
        .padding(.horizontal, 9)
        .padding(.vertical, compact ? 6 : 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.secondary.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func subjectPulseCard(_ subj: SharedWidgetSubjectItem) -> some View {
        HStack(spacing: 8) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(colorFromHex(subj.colorHex))
                .frame(width: 4)
                .padding(.vertical, 2)
            Text(subj.name)
                .font(.subheadline.weight(.bold))
                .lineLimit(1)
            Spacer(minLength: 6)
            Text(subj.scoreText.isEmpty ? subj.statusNote : subj.scoreText)
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.secondary.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private var calmEmptyCard: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text("Всё спокойно")
                .font(.subheadline.weight(.bold))
            Text("Дедлайнов нет")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .padding(12)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(Color.secondary.opacity(0.10), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private func duePill(dueEpochDay: Int64, hasPenalty: Bool) -> some View {
        let diff = Int(dueEpochDay - liveTodayEpochDay)
        let isUrgent = diff < 0 || (diff == 0 && hasPenalty)
        let bg: Color = isUrgent ? Color.red.opacity(0.20) : diff <= 1 ? accentColor.opacity(0.20) : Color.secondary.opacity(0.16)
        let fg: Color = isUrgent ? .red : diff <= 1 ? accentColor : .secondary
        return Text(formatDueShort(dueEpochDay))
            .font(.caption2.weight(.bold))
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(bg, in: Capsule())
            .foregroundStyle(fg)
            .lineLimit(1)
    }

    private var compactHeadline: String {
        if entry.snapshot.urgentCount > 0 { return "Срочно: \(pluralCoursesRu(Int(entry.snapshot.urgentCount)))" }
        if entry.snapshot.soonCount > 0 { return "Скоро: \(pluralCoursesRu(Int(entry.snapshot.soonCount)))" }
        return "Спокойно"
    }

    private func pluralCoursesRu(_ n: Int) -> String {
        let mod100 = n % 100
        let mod10 = n % 10
        let word: String
        if (11...14).contains(mod100) {
            word = "курсов"
        } else if mod10 == 1 {
            word = "курс"
        } else if (2...4).contains(mod10) {
            word = "курса"
        } else {
            word = "курсов"
        }
        return "\(n) \(word)"
    }

    private func formatDueShort(_ dueEpochDay: Int64) -> String {
        let diff = Int(dueEpochDay - liveTodayEpochDay)
        if diff < 0 { return "−\(-diff)д" }
        if diff == 0 { return "Сегодня" }
        if diff == 1 { return "Завтра" }
        return "\(diff)д"
    }

    private func formatDueTiny(_ dueEpochDay: Int64) -> String {
        let diff = Int(dueEpochDay - liveTodayEpochDay)
        if diff < 0 { return "−\(-diff)д" }
        if diff == 0 { return "Сег" }
        if diff == 1 { return "1д" }
        return "\(diff)д"
    }

    private func tempLabelShort(_ temp: String) -> String {
        switch temp {
        case "BURNING": return "Срочно"
        case "ATTENTION": return "Скоро"
        default: return "Ок"
        }
    }

    private func colorFromHex(_ raw: Int64) -> Color {
        let r = Double((raw >> 16) & 0xFF) / 255.0
        let g = Double((raw >> 8) & 0xFF) / 255.0
        let b = Double(raw & 0xFF) / 255.0
        return Color(red: r, green: g, blue: b)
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
        .description("Ближайшие дедлайны, пульс курсов и быстрый переход во «Вброс».")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .accessoryRectangular, .accessoryCircular])
    }
}

@main
struct OmniTermWidgetBundle: WidgetBundle {
    var body: some Widget {
        OmniTermWidget()
    }
}
