import SwiftUI
import Charts
@preconcurrency import OmniTermShared

/// Strictly LOCAL-ONLY single-page cross-subject results & group standings view ("Итоги и группа").
struct GroupOverviewView: View {

    let overview: GroupSemesterOverview
    let subjectsById: [String: Subject]

    @Binding var hideNames: Bool
    @Binding var selectedSubjectId: String?
    @State private var comparingPeer: PeerWrapper? = nil

    private struct PeerWrapper: Identifiable {
        let id: String
        let peer: AggregatedGroupPeer
    }

    private var selectedRoster: GroupRosterSnapshot? {
        guard let id = selectedSubjectId else { return nil }
        return overview.rostersBySubject.first(where: { $0.subjectId == id })
    }

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        HStack(spacing: 6) {
                            Text(overview.groupCode.isEmpty ? "Сводка" : "Группа \(overview.groupCode)")
                                .font(.headline)
                            Image(systemName: "lock.fill")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button {
                            hideNames.toggle()
                        } label: {
                            Label(hideNames ? "Показать имена" : "Скрыть имена", systemImage: hideNames ? "eye" : "eye.slash")
                                .font(.caption.weight(.medium))
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                    }

                    HStack(spacing: 8) {
                        statTile(
                            title: "Место",
                            value: overview.currentUserOverallRank.map { "#\($0.intValue)/\(overview.totalRankedPeers)" } ?? "—"
                        )
                        statTile(
                            title: "Выше группы",
                            value: overview.currentUserAveragePercentile.map { "\(Int(($0.floatValue * 100).rounded()))%" } ?? "—"
                        )
                        statTile(
                            title: "Выше медианы",
                            value: overview.subjectsWithMedianCount > 0
                                ? "\(overview.subjectsAboveMedianCount)/\(overview.subjectsWithMedianCount)"
                                : "—"
                        )
                    }
                }
                .padding(.vertical, 4)
            }

            Section("Все мои результаты (\(overview.personalResults.count))") {
                if overview.personalResults.isEmpty {
                    Text("Добавь курсы и подключи таблицы — здесь соберутся итоги.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(overview.personalResults, id: \.subjectId) { row in
                        if let subj = subjectsById[row.subjectId] {
                            NavigationLink {
                                SubjectDetailView(subject: subj)
                            } label: {
                                resultRowContent(row)
                            }
                        } else {
                            resultRowContent(row)
                        }
                    }
                }
            }

            Section("Рейтинг группы") {
                if !overview.rostersBySubject.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            filterPill(title: "Все курсы", isSelected: selectedSubjectId == nil) {
                                selectedSubjectId = nil
                            }
                            ForEach(overview.rostersBySubject, id: \.subjectId) { roster in
                                let name = overview.subjectNamesById[roster.subjectId] ?? roster.sourceTitle
                                filterPill(title: name, isSelected: selectedSubjectId == roster.subjectId) {
                                    selectedSubjectId = roster.subjectId
                                }
                            }
                        }
                        .padding(.vertical, 2)
                    }
                    .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                }

                if overview.rankedPeers.isEmpty {
                    Text("Подключи и обнови таблицы, чтобы увидеть рейтинг группы.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else if let roster = selectedRoster {
                    if !roster.histogram.isEmpty {
                        Chart(Array(roster.histogram.enumerated()), id: \.offset) { _, bin in
                            BarMark(
                                x: .value("Диапазон", bin.rangeLabel),
                                y: .value("Человек", bin.count)
                            )
                            .foregroundStyle(bin.containsCurrentUser ? Color.accentColor : Color.secondary.opacity(0.35))
                            .cornerRadius(4)
                        }
                        .frame(height: 120)
                        .padding(.vertical, 4)
                    }

                    ForEach(Array(roster.peers.enumerated()), id: \.offset) { _, peer in
                        let matchedAgg: AggregatedGroupPeer? = peer.isCurrentUser ? nil : overview.rankedPeers.first(where: {
                            !$0.isCurrentUser && FuzzyNameMatcher.shared.matchScore(
                                queryFullName: $0.displayName,
                                candidateCell: peer.displayName
                            ) >= 0.84
                        })
                        Button {
                            if let agg = matchedAgg {
                                comparingPeer = PeerWrapper(id: agg.peerKey, peer: agg)
                            }
                        } label: {
                            HStack(spacing: 10) {
                                Text(peer.rank > 0 ? "#\(peer.rank)" : "—")
                                    .font(.caption.weight(.bold).monospacedDigit())
                                    .foregroundStyle(peer.isCurrentUser ? Color.accentColor : .secondary)
                                    .frame(width: 32, alignment: .leading)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(hideNames ? peer.anonymizedLabel : peer.displayName)
                                        .font(.subheadline.weight(peer.isCurrentUser ? .bold : .regular))
                                        .foregroundStyle(peer.isCurrentUser ? Color.accentColor : .primary)
                                        .lineLimit(1)
                                    let meta = [peer.gradeLabel, peer.admissionStatus].filter { !$0.isEmpty }.joined(separator: " · ")
                                    if !meta.isEmpty {
                                        Text(meta)
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(1)
                                    }
                                }
                                Spacer()
                                Text(peer.totalScore.map { fmtScore($0.doubleValue) } ?? "—")
                                    .font(.subheadline.weight(.semibold).monospacedDigit())
                                    .foregroundStyle(.primary)
                            }
                        }
                        .buttonStyle(.plain)
                        .disabled(matchedAgg == nil)
                        .listRowBackground(peer.isCurrentUser ? Color.accentColor.opacity(0.08) : nil)
                    }
                } else {
                    ForEach(overview.rankedPeers, id: \.peerKey) { peer in
                        Button {
                            guard !peer.isCurrentUser else { return }
                            comparingPeer = PeerWrapper(id: peer.peerKey, peer: peer)
                        } label: {
                            HStack(spacing: 10) {
                                Text("#\(peer.overallRank)")
                                    .font(.caption.weight(.bold).monospacedDigit())
                                    .foregroundStyle(peer.isCurrentUser ? Color.accentColor : .secondary)
                                    .frame(width: 32, alignment: .leading)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(hideNames ? peer.anonymizedLabel : peer.displayName)
                                        .font(.subheadline.weight(peer.isCurrentUser ? .bold : .regular))
                                        .foregroundStyle(peer.isCurrentUser ? Color.accentColor : .primary)
                                        .lineLimit(1)
                                    let avgRankPart = peer.averageRank.map { " · ср. #\(fmtScore(Double($0.floatValue)))" } ?? ""
                                    Text("\(peer.subjectsCoveredCount)/\(peer.totalGroupSubjectsCount) курс.\(avgRankPart)")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text("\(Int((peer.averagePercentile * 100).rounded()))%")
                                    .font(.subheadline.weight(.semibold).monospacedDigit())
                                    .foregroundStyle(.primary)
                            }
                        }
                        .buttonStyle(.plain)
                        .disabled(peer.isCurrentUser)
                        .listRowBackground(peer.isCurrentUser ? Color.accentColor.opacity(0.08) : nil)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .contentMargins(.bottom, 88, for: .scrollContent)
        .sheet(item: $comparingPeer) { wrapper in
            PeerComparisonSheetView(peer: wrapper.peer, hideNames: hideNames)
        }
    }

    private func resultRowContent(_ row: SubjectPersonalResultRow) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                Circle()
                    .fill(OmniDateFormat.colorFromHex(row.colorHex))
                    .frame(width: 9, height: 9)
                VStack(alignment: .leading, spacing: 2) {
                    Text(row.subjectName)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                    let meta = buildMeta(row)
                    if !meta.isEmpty {
                        Text(meta)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text(primaryScoreText(row))
                        .font(.subheadline.weight(.bold).monospacedDigit())
                    if let delta = row.deltaFromMedian?.doubleValue {
                        let label: String = {
                            if abs(delta) < 0.05 { return "= мед." }
                            let sign = delta > 0 ? "+" : ""
                            return "\(sign)\(fmtScore(delta)) к мед."
                        }()
                        Text(label)
                            .font(.caption2.weight(.medium).monospacedDigit())
                            .foregroundStyle(delta >= 0 ? OmniCalmPalette.completed : .orange)
                    } else if row.score != nil && !row.gradeLabel.isEmpty {
                        Text(row.gradeLabel)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
            }

            if let sc = row.score?.doubleValue,
               let barMax = (row.maxScore?.doubleValue).flatMap({ $0 > 0 ? $0 : nil })
                    ?? (row.groupMax?.doubleValue).flatMap({ $0 > 0 ? $0 : nil }) {
                let frac = min(max(sc / barMax, 0), 1)
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule()
                            .fill(Color(.tertiarySystemFill))
                        Capsule()
                            .fill(OmniDateFormat.colorFromHex(row.colorHex))
                            .frame(width: geo.size.width * frac)
                        if let med = row.groupMedian?.doubleValue {
                            let medFrac = min(max(med / barMax, 0), 1)
                            Rectangle()
                                .fill(Color.primary.opacity(0.65))
                                .frame(width: 2, height: 6)
                                .offset(x: max(0, geo.size.width * medFrac - 1))
                        }
                    }
                }
                .frame(height: 6)
            }
        }
        .padding(.vertical, 2)
    }

    private func buildMeta(_ row: SubjectPersonalResultRow) -> String {
        var parts: [String] = []
        if row.isCompleted {
            parts.append(row.finalResultLabel.isEmpty ? "Сдан" : row.finalResultLabel)
        }
        if let r = row.rank?.intValue, row.rankedCount > 0 {
            parts.append("#\(r)/\(row.rankedCount)")
        }
        if let med = row.groupMedian?.doubleValue {
            parts.append("мед. \(fmtScore(med))")
        }
        if !row.admissionStatus.isEmpty {
            parts.append(row.admissionStatus)
        }
        return parts.joined(separator: " · ")
    }

    private func primaryScoreText(_ row: SubjectPersonalResultRow) -> String {
        if let sc = row.score?.doubleValue {
            if let mx = row.maxScore?.doubleValue, mx > 0 {
                return "\(fmtScore(sc))/\(fmtScore(mx))"
            }
            return fmtScore(sc)
        }
        if !row.gradeLabel.isEmpty { return row.gradeLabel }
        if row.isCompleted { return row.finalResultLabel.isEmpty ? "Сдан" : row.finalResultLabel }
        return "—"
    }

    private func statTile(title: String, value: String) -> some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.headline.monospacedDigit())
            Text(title)
                .font(.caption2)
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 8)
        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func filterPill(title: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.medium))
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(isSelected ? Color.accentColor : Color(.tertiarySystemFill), in: Capsule())
                .foregroundStyle(isSelected ? .white : .primary)
        }
        .buttonStyle(.plain)
    }

    private func fmtScore(_ val: Double) -> String {
        let clean = abs(val) < 0.05 ? 0.0 : val
        return abs(clean - round(clean)) < 0.05 ? String(format: "%.0f", clean) : String(format: "%.1f", clean)
    }
}

private struct PeerComparisonSheetView: View {
    @Environment(\.dismiss) private var dismiss
    let peer: AggregatedGroupPeer
    let hideNames: Bool

    private var comparable: [PeerSubjectScore] {
        peer.subjectScores.filter { $0.currentUserScore != nil && $0.score != nil }
    }

    private var aheadCount: Int {
        comparable.filter { ($0.deltaVsCurrentUser?.doubleValue ?? 0) > 0.05 }.count
    }

    var body: some View {
        NavigationStack {
            List {
                if !comparable.isEmpty {
                    Section {
                        Text("Ты выше по \(aheadCount) из \(comparable.count) общих курсов")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                Section("Сравнение по курсам") {
                    ForEach(peer.subjectScores, id: \.subjectId) { item in
                        HStack(spacing: 10) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.subjectName)
                                    .font(.subheadline.weight(.semibold))
                                    .lineLimit(1)
                                let peerName = hideNames ? peer.anonymizedLabel : peer.displayName
                                let myPart = item.currentUserScore.map { sc in
                                    let r = item.currentUserRank.map { " (#\($0.intValue))" } ?? ""
                                    return "Ты: \(fmt(sc.doubleValue))\(r)"
                                } ?? "Ты: —"
                                let peerPart = item.score.map { sc in
                                    let r = item.rank > 0 ? " (#\(item.rank))" : ""
                                    return "\(peerName): \(fmt(sc.doubleValue))\(r)"
                                } ?? "\(peerName): —"
                                Text("\(myPart) · \(peerPart)")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if let d = item.deltaVsCurrentUser?.doubleValue {
                                let sign = d > 0.05 ? "+" : ""
                                Text("\(sign)\(fmt(d))")
                                    .font(.subheadline.weight(.bold).monospacedDigit())
                                    .foregroundStyle(d > 0.05 ? OmniCalmPalette.completed : (d < -0.05 ? .orange : .secondary))
                            }
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Ты vs \(hideNames ? peer.anonymizedLabel : peer.displayName)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") { dismiss() }
                }
            }
        }
    }

    private func fmt(_ val: Double) -> String {
        let clean = abs(val) < 0.05 ? 0.0 : val
        return abs(clean - round(clean)) < 0.05 ? String(format: "%.0f", clean) : String(format: "%.1f", clean)
    }
}
