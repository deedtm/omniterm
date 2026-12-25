import SwiftUI
import EventKit
import EventKitUI
@preconcurrency import OmniTermShared

struct WeekCalendarView: View {
    @Environment(AppStore.self) private var store
    @State private var selectedWeekIndex: Int = 1
    @State private var exportedIcsURL: URL? = nil
    @State private var calendarEventItem: CalendarScheduleItem? = nil

    private var selectedWeek: WeekOverloadSummary? {
        guard !store.calendarWeeks.isEmpty else { return nil }
        let idx = min(max(selectedWeekIndex, 0), store.calendarWeeks.count - 1)
        return store.calendarWeeks[idx]
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 16) {
                    if store.calendarWeeks.isEmpty {
                        ContentUnavailableView {
                            Label("Календарь пуст", systemImage: "calendar")
                        } description: {
                            Text("Добавьте дедлайны, даты экзаменов или пары — здесь появится карта нагрузки по неделям.")
                        }
                        .padding(.top, 40)
                    } else {
                        overloadStrip
                        if let week = selectedWeek {
                            weekAgenda(week)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 96)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Неделя")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    if let url = exportedIcsURL {
                        ShareLink(item: url) {
                            Image(systemName: "square.and.arrow.up")
                        }
                    } else {
                        Button {
                            Task { await prepareIcsExport() }
                        } label: {
                            Image(systemName: "calendar.badge.plus")
                        }
                        .accessibilityLabel("Экспорт .ics")
                    }
                }
            }
            .sheet(item: Binding(
                get: { calendarEventItem.map { IdentifiableCalendarItem(item: $0) } },
                set: { calendarEventItem = $0?.item }
            )) { wrapper in
                EventKitEditorSheet(item: wrapper.item)
            }
            .task(id: store.calendarWeeks.count) {
                exportedIcsURL = nil
                if store.calendarWeeks.count > 1 && selectedWeekIndex >= store.calendarWeeks.count {
                    selectedWeekIndex = 1
                }
            }
        }
    }

    private var overloadStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ForEach(Array(store.calendarWeeks.enumerated()), id: \.offset) { idx, week in
                    let isSelected = idx == selectedWeekIndex
                    let loadColor = colorForLoad(week.level)
                    Button {
                        selectedWeekIndex = idx
                    } label: {
                        VStack(spacing: 4) {
                            Text(idx == 1 ? "Эта нед." : weekLabel(week))
                                .font(.caption2.weight(isSelected ? .bold : .medium))
                                .lineLimit(1)
                            Text("\(week.actionableCount)")
                                .font(.title3.weight(.bold).monospacedDigit())
                                .foregroundStyle(loadColor)
                            Capsule()
                                .fill(loadColor)
                                .frame(width: 28, height: 4)
                        }
                        .frame(width: 72)
                        .padding(.vertical, 10)
                        .background(
                            isSelected ? Color.accentColor.opacity(0.14) : Color(.secondarySystemGroupedBackground),
                            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder(isSelected ? Color.accentColor : .clear, lineWidth: 1.5)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func weekAgenda(_ week: WeekOverloadSummary) -> some View {
        let nonEmptyDays = week.days.filter { !$0.items.isEmpty }
        let totalCount = nonEmptyDays.reduce(0) { $0 + $1.items.count }
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(weekLabel(week))
                        .font(.headline)
                    Text(week.level.labelRu)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(colorForLoad(week.level))
                }
                Spacer()
                Text("Событий: \(totalCount)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            .padding(.horizontal, 4)

            if nonEmptyDays.isEmpty {
                Text("На этой неделе ничего не запланировано — спокойно.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .omniContentCard()
            } else {
                ForEach(nonEmptyDays, id: \.epochDay) { day in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 6) {
                            Text(OmniDateFormat.formatShortRu(epochDay: day.epochDay))
                                .font(.subheadline.weight(.semibold))
                            if day.isOverloaded {
                                Text("пик")
                                    .font(.caption2.weight(.bold))
                                    .foregroundStyle(OmniCalmPalette.urgent)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(OmniCalmPalette.urgent.opacity(0.14), in: Capsule())
                            }
                        }
                        .padding(.horizontal, 4)

                        ForEach(day.items, id: \.stableId) { item in
                            HStack(spacing: 12) {
                                RoundedRectangle(cornerRadius: 3)
                                    .fill(OmniDateFormat.colorFromHex(item.subjectColorHex))
                                    .frame(width: 4, height: 38)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.title)
                                        .font(.subheadline.weight(.medium))
                                        .lineLimit(2)
                                    HStack(spacing: 6) {
                                        Text(item.subjectName)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(1)
                                        if item.hasLatePenalty {
                                            Text("· штраф")
                                                .font(.caption.weight(.medium))
                                                .foregroundStyle(OmniCalmPalette.urgent)
                                        }
                                    }
                                }
                                Spacer()
                                Button {
                                    calendarEventItem = item
                                } label: {
                                    Image(systemName: "plus.circle")
                                        .font(.title3)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Добавить в Календарь")
                            }
                            .omniContentCard()
                        }
                    }
                }
            }
        }
    }

    private func weekLabel(_ week: WeekOverloadSummary) -> String {
        "\(OmniDateFormat.formatShortRu(epochDay: week.weekStartEpochDay))"
    }

    private func colorForLoad(_ level: OverloadLevel) -> Color {
        switch level {
        case .overload: return OmniCalmPalette.urgent
        case .heavy: return OmniCalmPalette.soon
        case .moderate: return .blue
        case .light: return OmniCalmPalette.calm
        }
    }

    private func prepareIcsExport() async {
        let res = await store.runAction { try await store.bridge.exportCalendarIcs() }
        guard res.ok, !res.payload.isEmpty else { return }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("omniterm_schedule.ics")
        do {
            try res.payload.write(to: url, atomically: true, encoding: .utf8)
            exportedIcsURL = url
            store.showToast("Файл .ics готов — нажмите кнопку «Поделиться»")
        } catch {
            store.showToast("Не удалось создать .ics: \(error.localizedDescription)", isError: true)
        }
    }
}

private struct IdentifiableCalendarItem: Identifiable {
    let item: CalendarScheduleItem
    var id: String { item.stableId }
}

private struct EventKitEditorSheet: UIViewControllerRepresentable {
    let item: CalendarScheduleItem
    @Environment(\.dismiss) private var dismiss

    func makeCoordinator() -> Coordinator {
        let dismissAction = dismiss
        return Coordinator { dismissAction() }
    }

    func makeUIViewController(context: Context) -> EKEventEditViewController {
        let store = EKEventStore()
        let event = EKEvent(eventStore: store)
        event.title = "\(item.subjectName): \(item.title)"
        event.notes = item.detail
        let start = OmniDateFormat.dateFromEpochDay(item.epochDay)
        event.startDate = start
        event.endDate = start.addingTimeInterval(3600)
        event.isAllDay = true
        event.calendar = store.defaultCalendarForNewEvents

        let vc = EKEventEditViewController()
        vc.eventStore = store
        vc.event = event
        vc.editViewDelegate = context.coordinator
        return vc
    }

    func updateUIViewController(_ uiViewController: EKEventEditViewController, context: Context) {}

    final class Coordinator: NSObject, EKEventEditViewDelegate, @unchecked Sendable {
        let onDismiss: @MainActor () -> Void
        init(onDismiss: @escaping @MainActor () -> Void) { self.onDismiss = onDismiss }

        nonisolated func eventEditViewController(_ controller: EKEventEditViewController, didCompleteWith action: EKEventEditViewAction) {
            Task { @MainActor in
                self.onDismiss()
            }
        }
    }
}
