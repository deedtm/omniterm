import SwiftUI
@preconcurrency import OmniTermShared

struct DashboardView: View {

    @Environment(AppStore.self) private var store
    @Binding var selectedTab: Int
    @State private var isGeneratingPlan: Bool = false

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 16) {
                    if store.dashboard.subjects.isEmpty {
                        ContentUnavailableView {
                            Label("Пока нет предметов", systemImage: "books.vertical")
                        } description: {
                            Text("Импортируйте расписание, добавьте предметы вручную или отправьте всё одним сообщением во «Вброс».")
                        } actions: {
                            Button("Открыть Вброс") {
                                selectedTab = 2
                            }
                            .omniProminentButtonStyle()

                            Button("Перейти к предметам") {
                                selectedTab = 1
                            }
                            .omniSecondaryButtonStyle()
                        }
                        .padding(.top, 40)
                    } else {
                        summaryStrip

                        if let plan = store.dashboard.latestAiPlan {
                            aiPlanCard(plan)
                        } else {
                            generatePlanPromptCard
                        }

                        if !store.dashboard.topActionItems.isEmpty {
                            topActionsCard
                        }

                        subjectsStatusSection
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 88)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Сегодня")
            .refreshable {
                await store.refreshAllAndGeneratePlan()
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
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
                    .accessibilityLabel("Обновить данные и план ИИ")
                }
            }
        }
    }

    private var summaryStrip: some View {
        let statuses = store.dashboard.subjectStatuses
        let burningCount = statuses.filter { $0.temperature == .burning }.count
        let attentionCount = statuses.filter { $0.temperature == .attention }.count
        let calmCount = statuses.filter { $0.temperature == .calm }.count

        return HStack(spacing: 10) {
            SummaryMetricPill(title: "Горит", count: burningCount, tint: burningCount > 0 ? .red : .secondary, icon: "flame.fill")
            SummaryMetricPill(title: "Внимание", count: attentionCount, tint: attentionCount > 0 ? .orange : .secondary, icon: "exclamationmark.triangle.fill")
            SummaryMetricPill(title: "Спокойно", count: calmCount, tint: .green, icon: "checkmark.seal.fill")
        }
    }

    private var generatePlanPromptCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Стратегия дня от ИИ", systemImage: "sparkles")
                .font(.headline)
            Text("Нажмите кнопку обновления справа сверху или запустите анализ прямо сейчас — ИИ учтёт таблицы, дедлайны, Telegram и ваши вбросы.")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            Button {
                Task {
                    guard !isGeneratingPlan else { return }
                    isGeneratingPlan = true
                    defer { isGeneratingPlan = false }
                    let res = await store.bridge.generateAiPlan(force: true)
                    store.handleResult(res)
                }
            } label: {
                if isGeneratingPlan {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                } else {
                    Label("Сгенерировать план", systemImage: "sparkles")
                        .frame(maxWidth: .infinity)
                }
            }
            .disabled(isGeneratingPlan)
            .omniProminentButtonStyle()
        }
        .omniContentCard()
    }

    private func aiPlanCard(_ plan: AiStudyPlan) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("Фокус дня", systemImage: "sparkles")
                    .font(.headline)
                    .foregroundStyle(Color.accentColor)
                Spacer()
                if store.dashboard.isAiPlanStale {
                    Text("Обновились данные")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.orange)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(.orange.opacity(0.14), in: Capsule())
                }
            }

            if !plan.executiveSummary.isEmpty {
                Text(plan.executiveSummary)
                    .font(.subheadline)
                    .foregroundStyle(.primary)
            }

            if !plan.prioritizedTasks.isEmpty {
                Divider()
                VStack(alignment: .leading, spacing: 8) {
                    Text("Приоритетные шаги")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)
                    ForEach(Array(plan.prioritizedTasks.prefix(4).enumerated()), id: \.offset) { _, task in
                        HStack(alignment: .top, spacing: 8) {
                            Image(systemName: "arrow.right.circle.fill")
                                .font(.caption)
                                .foregroundStyle(Color.accentColor)
                                .padding(.top, 3)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(task.subjectName): \(task.taskTitle)")
                                    .font(.subheadline.weight(.medium))
                                if !task.rationale.isEmpty {
                                    Text(task.rationale)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }

            if !plan.tacticalAdvice.isEmpty {
                Divider()
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(plan.tacticalAdvice.prefix(3).enumerated()), id: \.offset) { _, tip in
                        Text("• \(tip)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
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
                                let res = await store.bridge.toggleChecklistDone(itemId: item.id)
                                store.handleResult(res)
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
            Text("Предметы")
                .font(.headline)
                .padding(.horizontal, 4)

            ForEach(store.dashboard.subjectStatuses, id: \.subject.id) { status in
                NavigationLink {
                    SubjectDetailView(subject: status.subject)
                } label: {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(alignment: .center, spacing: 10) {
                            Circle()
                                .fill(OmniDateFormat.colorFromHex(status.subject.colorHex))
                                .frame(width: 10, height: 10)
                            Text(status.subject.name)
                                .font(.headline)
                                .foregroundStyle(.primary)
                                .lineLimit(1)
                            Spacer()
                            TemperatureBadge(temperature: status.temperature)
                        }

                        if !status.statusNote.isEmpty {
                            Text(status.statusNote)
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                        }

                        HStack(spacing: 12) {
                            if let grade = status.primaryGradeSummary, let score = grade.studentScore {
                                let maxStr = grade.maxScore.map { "/\(String(format: "%.0f", $0.doubleValue))" } ?? ""
                                Label("\(String(format: "%.1f", score.doubleValue))\(maxStr)", systemImage: "chart.bar.fill")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(.primary)
                            }
                            if let examDays = status.examDaysRemaining {
                                let days = examDays.intValue
                                if days == 0 {
                                    Label("Экз. сегодня", systemImage: "calendar")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(.red)
                                } else if days > 0 {
                                    Label("Экз. через \(days) дн.", systemImage: "calendar")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            if status.activeFactsCount > 0 {
                                Label("Вбросов: \(status.activeFactsCount)", systemImage: "bolt.fill")
                                    .font(.caption)
                                    .foregroundStyle(Color.accentColor)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .omniContentCard()
                }
                .buttonStyle(.plain)
            }
        }
    }
}

private struct SummaryMetricPill: View {
    let title: String
    let count: Int
    let tint: Color
    let icon: String

    var body: some View {
        VStack(spacing: 4) {
            HStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.caption)
                    .foregroundStyle(tint)
                Text("\(count)")
                    .font(.title3.weight(.bold).monospacedDigit())
                    .foregroundStyle(.primary)
            }
            Text(title)
                .font(.caption2)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
