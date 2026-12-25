import SwiftUI
import Charts
@preconcurrency import OmniTermShared

/// Local-only peer standings sheet.
/// Shows real peer names by default (user decision) with a 1-tap "Скрыть имена" toggle.
struct GroupPerformanceView: View {
    @Environment(\.dismiss) private var dismiss
    let roster: GroupRosterSnapshot
    @State private var hideNames: Bool = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack(spacing: 10) {
                        statBox("Место", roster.currentUserRank.map { "#\($0.intValue)/\(roster.rankedCount)" } ?? "—")
                        statBox("Медиана", roster.medianScore.map { formatScore($0.doubleValue) } ?? "—")
                        statBox("Среднее", roster.meanScore.map { formatScore($0.doubleValue) } ?? "—")
                    }
                    .listRowInsets(EdgeInsets(top: 10, leading: 12, bottom: 10, trailing: 12))

                    if !roster.histogram.isEmpty {
                        Chart(Array(roster.histogram.enumerated()), id: \.offset) { _, bin in
                            BarMark(
                                x: .value("Диапазон", bin.rangeLabel),
                                y: .value("Человек", bin.count)
                            )
                            .foregroundStyle(bin.containsCurrentUser ? Color.accentColor : Color.secondary.opacity(0.35))
                            .cornerRadius(4)
                        }
                        .frame(height: 130)
                        .padding(.vertical, 4)
                    }

                    Text("Хранится только на устройстве. Не отправляется в облачный ИИ и бэкапы.")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                Section("Рейтинг группы (\(roster.peers.count))") {
                    ForEach(Array(roster.peers.enumerated()), id: \.offset) { _, peer in
                        HStack(spacing: 10) {
                            Text(peer.rank > 0 ? "#\(peer.rank)" : "—")
                                .font(.caption.weight(.bold).monospacedDigit())
                                .foregroundStyle(peer.isCurrentUser ? Color.accentColor : .secondary)
                                .frame(width: 30, alignment: .leading)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(hideNames ? peer.anonymizedLabel : peer.displayName)
                                    .font(.subheadline.weight(peer.isCurrentUser ? .bold : .regular))
                                    .foregroundStyle(peer.isCurrentUser ? Color.accentColor : .primary)
                                if !peer.gradeLabel.isEmpty || !peer.admissionStatus.isEmpty {
                                    Text([peer.gradeLabel, peer.admissionStatus].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            Spacer()
                            if let sc = peer.totalScore?.doubleValue {
                                Text(formatScore(sc))
                                    .font(.subheadline.weight(.semibold).monospacedDigit())
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle(roster.groupCode.isEmpty ? "Успеваемость группы" : "Группа \(roster.groupCode)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        hideNames.toggle()
                    } label: {
                        Label(hideNames ? "Показать" : "Скрыть имена", systemImage: hideNames ? "eye" : "eye.slash")
                    }
                }
            }
        }
    }

    private func statBox(_ title: String, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.headline.monospacedDigit())
            Text(title)
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func formatScore(_ val: Double) -> String {
        abs(val - round(val)) < 0.05 ? String(format: "%.0f", val) : String(format: "%.1f", val)
    }
}
