import SwiftUI
@preconcurrency import OmniTermShared

struct DashboardView: View {

    @Environment(AppStore.self) private var store
    @Binding var selectedTab: Int
    @State private var isGeneratingPlan: Bool = false
    @State private var expandHeroDetails: Bool = false
    @State private var showChangesSheet: Bool = false
    @State private var navSubject: Subject? = nil
    @State private var showNavSubject: Bool = false

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 16) {
                    if store.dashboard.subjects.isEmpty {
                        ContentUnavailableView {
                            Label("Добавь курсы", systemImage: "books.vertical")
                        } description: {
                            Text("Отправь расписание или список курсов во вброс")
                        } actions: {
                            Button("Открыть вброс") {
                                store.pendingInboxText = ""
                                store.pendingInboxAttachments = []
                                store.showInboxSheet = true
                            }
                            .omniProminentButtonStyle()
                        }
                        .padding(.top, 40)
                    } else {
                        heroStatusCard

                        if !store.dashboard.topActionItems.isEmpty &&
                            (store.dashboard.latestAiPlan?.prioritizedTasks.isEmpty ?? true) {
                            topActionsCard
                        } else if let tasks = store.dashboard.latestAiPlan?.prioritizedTasks, !tasks.isEmpty {
                            aiTasksCard(tasks)
                        }

                        subjectsStatusSection
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Сегодня")
            .refreshable {
                await store.refreshAllAndGeneratePlan()
            }
            .toolbar {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        store.showInboxSheet = true
                    } label: {
                        Image(systemName: "sparkles")
                    }
                    .accessibilityLabel("Вброс")

                    if !store.changeEvents.isEmpty || store.unreadChangesCount > 0 {
                        Button {
                            showChangesSheet = true
                        } label: {
                            ZStack(alignment: .topTrailing) {
                                Image(systemName: "clock.arrow.circlepath")
                                if store.unreadChangesCount > 0 {
                                    Circle()
                                        .fill(Color.accentColor)
                                        .frame(width: 8, height: 8)
                                        .offset(x: 3, y: -2)
                                }
                            }
                        }
                        .accessibilityLabel("Что изменилось")
                    }

                    Button {
                        Task { await store.refreshAllAndGeneratePlan() }
                    } label: {
                        if store.isRefreshing {
                            ProgressView()
                        } else {
                            Image(systemName: "arrow.clockwise")
                        }
                    }
                    .disabled(store.isRefreshing)
                    .accessibilityLabel("Обновить всё")
                }
            }
            .sheet(isPresented: $showChangesSheet) {
                ChangeFeedView { subjectId in
                    if let subj = store.dashboard.subjects.first(where: { $0.id == subjectId }) {
                        navSubject = subj
                        showNavSubject = true
                    }
                }
            }
            .navigationDestination(isPresented: $showNavSubject) {
                if let subj = navSubject {
                    SubjectDetailView(subject: subj)
                }
            }
        }
    }

    private var heroStatusCard: some View {
        let statuses = store.dashboard.subjectStatuses
        let burning = statuses.filter { $0.temperature == .burning }
        let attention = statuses.filter { $0.temperature == .attention }
        let headline: String = {
            if statuses.isEmpty && !store.dashboard.completedSubjects.isEmpty { return "Все курсы сданы" }
            if burning.count == 1 { return "Срочно: \(burning[0].subject.name)" }
            if burning.count > 1 { return "Срочно: \(pluralCoursesRu(burning.count))" }
            if attention.count == 1 { return "Скоро: \(attention[0].subject.name)" }
            if attention.count > 1 { return "Скоро: \(pluralCoursesRu(attention.count))" }
            return "Всё спокойно"
        }()
        let accent: Color = !burning.isEmpty ? OmniCalmPalette.urgent : (!attention.isEmpty ? OmniCalmPalette.soon : OmniCalmPalette.calm)
        let plan = store.dashboard.latestAiPlan
        let fallbackNote = burning.first?.statusNote ?? attention.first?.statusNote ?? ""
        let lead = (plan?.executiveSummary.isEmpty == false ? plan?.executiveSummary : nil) ?? fallbackNote
        let hasDetails = !lead.isEmpty || !(plan?.weakSpots.isEmpty ?? true) || !(plan?.tacticalAdvice.isEmpty ?? true)

        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Text(headline)
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(2)
                Spacer(minLength: 4)
                if plan == nil || store.dashboard.isAiPlanStale {
                    Button {
                        guard !isGeneratingPlan else { return }
                        isGeneratingPlan = true
                        Task {
                            defer { isGeneratingPlan = false }
                            await store.runAction { try await store.bridge.generateAiPlan(force: true) }
                        }
                    } label: {
                        if isGeneratingPlan {
                            ProgressView().controlSize(.small)
                        } else {
                            Label(plan == nil ? "Собрать" : "Обновить", systemImage: "sparkles")
                                .font(.caption.weight(.semibold))
                        }
                    }
                    .buttonStyle(.borderless)
                    .disabled(isGeneratingPlan)
                }
                if hasDetails {
                    Image(systemName: "chevron.down")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(accent)
                        .rotationEffect(.degrees(expandHeroDetails ? 180 : 0))
                }
            }
            if expandHeroDetails && hasDetails {
                VStack(alignment: .leading, spacing: 4) {
                    if !lead.isEmpty {
                        Text(lead)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(Array((plan?.weakSpots ?? []).prefix(3).enumerated()), id: \.offset) { _, w in
                        Text("• \(w)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(Array((plan?.tacticalAdvice ?? []).prefix(2).enumerated()), id: \.offset) { _, tip in
                        Text("→ \(tip)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.top, 2)
            }
        }
        .omniContentCard()
        .contentShape(Rectangle())
        .onTapGesture {
            if hasDetails {
                withAnimation(.spring(duration: 0.28)) {
                    expandHeroDetails.toggle()
                }
            }
        }
    }

    private func aiTasksCard(_ tasks: [PrioritizedTask]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Сейчас")
                .font(.headline)
            ForEach(Array(tasks.prefix(3).enumerated()), id: \.offset) { _, task in
                Button {
                    if let target = store.dashboard.subjectStatuses.first(where: { $0.subject.name == task.subjectName })?.subject {
                        navSubject = target
                        showNavSubject = true
                    }
                } label: {
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(task.taskTitle)
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(.primary)
                                .lineLimit(2)
                            Text(task.subjectName)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        Spacer()
                        let hint = task.dueHint.isEmpty ? task.effort : task.dueHint
                        if !hint.isEmpty {
                            Text(hint)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(task.priority.caseInsensitiveCompare("CRITICAL") == .orderedSame ? OmniCalmPalette.urgent : .secondary)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(Color(.tertiarySystemFill), in: Capsule())
                        }
                    }
                    .padding(.vertical, 2)
                }
                .buttonStyle(.plain)
            }
        }
        .omniContentCard()
    }

    private var topActionsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Ближайшие дедлайны", systemImage: "checklist")
                .font(.headline)
            ForEach(store.dashboard.topActionItems, id: \.second?.id) { pair in
                if let subject = pair.first, let item = pair.second {
                    HStack(spacing: 10) {
                        Button {
                            Task {
                                await store.runAction { try await store.bridge.toggleChecklistDone(itemId: item.id) }
                            }
                        } label: {
                            Image(systemName: item.status == .done ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(item.status == .done ? .green : .secondary)
                        }
                        .buttonStyle(.plain)

                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.title)
                                .font(.subheadline.weight(.medium))
                            HStack(spacing: 6) {
                                Text(subject.name)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                if let due = item.dueEpochDay {
                                    Text("· до \(OmniDateFormat.formatShortRu(epochDay: due.int64Value))")
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(.orange)
                                }
                            }
                        }
                        Spacer()
                    }
                    .padding(.vertical, 2)
                }
            }
        }
        .omniContentCard()
    }

    private var subjectsStatusSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            if !store.dashboard.subjectStatuses.isEmpty {
                Text("Курсы")
                    .font(.headline)
                    .padding(.horizontal, 4)
            }

            ForEach(store.dashboard.subjectStatuses, id: \.subject.id) { status in
                NavigationLink {
                    SubjectDetailView(subject: status.subject)
                } label: {
                    HStack(alignment: .center, spacing: 10) {
                        Circle()
                            .fill(OmniDateFormat.colorFromHex(status.subject.colorHex))
                            .frame(width: 9, height: 9)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(status.subject.name)
                                .font(.headline)
                                .foregroundStyle(.primary)
                                .lineLimit(1)
                            if status.temperature != .calm && !status.statusNote.isEmpty {
                                Text(status.statusNote)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 3) {
                            if let grade = status.primaryGradeSummary, let score = grade.studentScore {
                                let fmt: (Double) -> String = { v in
                                    v.truncatingRemainder(dividingBy: 1) == 0 ? String(format: "%.0f", v) : String(format: "%.1f", v)
                                }
                                let maxStr = grade.maxScore.map { "/\(fmt($0.doubleValue))" } ?? ""
                                Text("\(fmt(score.doubleValue))\(maxStr)")
                                    .font(.subheadline.weight(.bold).monospacedDigit())
                                    .foregroundStyle(.primary)
                            }
                            if status.temperature != .calm {
                                TemperatureBadge(temperature: status.temperature)
                            }
                        }
                    }
                    .omniContentCard()
                }
                .buttonStyle(.plain)
            }
        }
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
}
