import SwiftUI
import UniformTypeIdentifiers
@preconcurrency import OmniTermShared

private let docxUTType = UTType("org.openxmlformats.wordprocessingml.document") ?? .plainText

struct SubjectDetailView: View {

    @Environment(AppStore.self) private var store
    let subject: Subject

    @State private var selectedSegment: Int = 0
    @State private var sources: [DataSource] = []
    @State private var checklist: [StudyChecklistItem] = []
    @State private var gradeSummaries: [CanonicalGradeSummary] = []
    @State private var memories: [SubjectMemoryEntry] = []
    @State private var gradeHistory: [GradeHistoryPoint] = []
    @State private var groupRosters: [GroupRosterSnapshot] = []

    @State private var showMemoriesSheet = false
    @State private var showRulesSheet = false
    @State private var confirmClearAllMemories = false
    @State private var confirmResetBlueprint = false
    @State private var pendingClearGradeSourceId: String? = nil
    @State private var showEditSheet = false
    @State private var showAddSourceSheet = false
    @State private var showAddTaskSheet = false
    @State private var showFileImporter = false
    @State private var selectedRosterItem: IdentifiableRoster? = nil
    @State private var isSyncing = false
    @State private var isCompilingBlueprint = false

    private var liveSubject: Subject {
        store.dashboard.subjects.first(where: { $0.id == subject.id }) ?? subject
    }

    private var liveStatus: DashboardSubjectStatus? {
        store.dashboard.subjectStatuses.first(where: { $0.subject.id == subject.id })
    }

    var body: some View {
        List {
            Section {
                Picker("Раздел", selection: $selectedSegment) {
                    Text("Обзор").tag(0)
                    Text("Источники").tag(1)
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets(top: 6, leading: 0, bottom: 6, trailing: 0))
            }

            if selectedSegment == 0 {
                overviewSections
            } else {
                sourcesSections
            }
        }
        .listStyle(.insetGrouped)
        .contentMargins(.bottom, 88, for: .scrollContent)
        .navigationTitle(liveSubject.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button {
                        guard !isSyncing else { return }
                        isSyncing = true
                        Task { await syncThisSubject() }
                    } label: {
                        Label(isSyncing ? "Обновление..." : "Обновить источники", systemImage: "arrow.clockwise")
                    }
                    .disabled(isSyncing)

                    Button {
                        guard !isCompilingBlueprint else { return }
                        isCompilingBlueprint = true
                        Task {
                            defer { isCompilingBlueprint = false }
                            await store.runAction {
                                try await store.bridge.compileSubjectBlueprint(subjectId: liveSubject.id, userInstruction: "")
                            }
                        }
                    } label: {
                        Label(isCompilingBlueprint ? "Настройка ИИ..." : "Настройка ИИ", systemImage: "sparkles")
                    }
                    .disabled(isCompilingBlueprint)

                    Button {
                        showEditSheet = true
                    } label: {
                        Label("Изменить курс", systemImage: "pencil")
                    }

                    Divider()

                    Menu("Режим: \(liveSubject.rules.lifecycleStatus.labelRu)") {
                        ForEach([CourseLifecycleStatus.active, .relaxed, .completed], id: \.self) { lc in
                            Button(lc.labelRu) {
                                Task {
                                    await store.runAction {
                                        try await store.bridge.setCourseLifecycleStatus(
                                            subjectId: liveSubject.id,
                                            status: lc,
                                            finalResultLabel: ""
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if liveSubject.rules.lifecycleStatus != .completed {
                        Menu("Приоритет") {
                            Button("Авто") {
                                Task { await setTemperature(nil) }
                            }
                            Divider()
                            ForEach([CourseTemperature.calm, .attention, .burning], id: \.self) { temp in
                                Button(temp.labelRu) {
                                    Task { await setTemperature(temp) }
                                }
                            }
                        }
                    }
                } label: {
                    if isSyncing || isCompilingBlueprint {
                        ProgressView()
                    } else {
                        Image(systemName: "ellipsis.circle")
                    }
                }
            }
        }
        .task(id: subject.id) {
            for await list in store.bridge.observeSources(subjectId: subject.id) {
                sources = list
            }
        }
        .task(id: subject.id) {
            for await list in store.bridge.observeChecklist(subjectId: subject.id) {
                checklist = list
            }
        }
        .task(id: subject.id) {
            for await list in store.bridge.observeGradeSummaries(subjectId: subject.id) {
                gradeSummaries = list
            }
        }
        .task(id: subject.id) {
            for await list in store.bridge.observeSubjectMemories(subjectId: subject.id) {
                memories = list.filter { $0.status == .active }
            }
        }
        .task(id: subject.id) {
            for await list in store.bridge.observeGradeHistory(subjectId: subject.id) {
                gradeHistory = list
            }
        }
        .task(id: subject.id) {
            for await list in store.bridge.observeGroupRosters(subjectId: subject.id) {
                groupRosters = list
            }
        }
        .sheet(isPresented: $showEditSheet) {
            SubjectEditorSheet(existing: liveSubject)
        }
        .sheet(isPresented: $showAddSourceSheet) {
            AddSourceSheet(subjectId: liveSubject.id)
        }
        .sheet(isPresented: $showAddTaskSheet) {
            AddTaskSheet(subjectId: liveSubject.id)
        }
        .sheet(item: $selectedRosterItem) { wrapper in
            GroupPerformanceView(roster: wrapper.roster)
        }
        .sheet(isPresented: $showMemoriesSheet) {
            CourseMemoriesSheet(
                subjectId: liveSubject.id,
                memories: memories,
                confirmClearAll: $confirmClearAllMemories
            )
        }
        .sheet(isPresented: $showRulesSheet) {
            CourseRulesSheet(
                subject: liveSubject,
                onResetBlueprint: { confirmResetBlueprint = true }
            )
        }
        .alert("Очистить данные таблицы?", isPresented: Binding(
            get: { pendingClearGradeSourceId != nil },
            set: { if !$0 { pendingClearGradeSourceId = nil } }
        )) {
            Button("Отмена", role: .cancel) {
                pendingClearGradeSourceId = nil
            }
            Button("Очистить", role: .destructive) {
                guard let sourceId = pendingClearGradeSourceId else { return }
                pendingClearGradeSourceId = nil
                Task {
                    await store.runAction { try await store.bridge.clearGradeSummary(sourceId: sourceId) }
                }
            }
        } message: {
            Text("Собранные баллы и комментарий ИИ по этой таблице будут удалены. Сам источник останется.")
        }
        .alert("Очистить все заметки?", isPresented: $confirmClearAllMemories) {
            Button("Отмена", role: .cancel) {}
            Button("Удалить все", role: .destructive) {
                Task {
                    let res = await store.runAction {
                        try await store.bridge.deleteAllMemories(subjectId: liveSubject.id)
                    }
                    if res.ok {
                        showMemoriesSheet = false
                    }
                }
            }
        } message: {
            Text("Все заметки и контекст этого курса (\(memories.count)) будут удалены.")
        }
        .alert("Сбросить ИИ-настройку курса?", isPresented: $confirmResetBlueprint) {
            Button("Отмена", role: .cancel) {}
            Button("Сбросить", role: .destructive) {
                Task {
                    await store.runAction { try await store.bridge.resetCourseBlueprint(subjectId: liveSubject.id) }
                }
            }
        } message: {
            Text("Описание оценивания, правила, а также ручные поля системы оценивания и порога будут очищены.")
        }
        .fileImporter(
            isPresented: $showFileImporter,
            allowedContentTypes: [.pdf, .plainText, .html, docxUTType],
            allowsMultipleSelection: false
        ) { result in
            switch result {
            case .success(let urls):
                if let url = urls.first, let imported = store.copyImportedFileToSandbox(url: url) {
                    Task {
                        await store.runAction {
                            try await store.bridge.attachLocalDocument(
                                subjectId: liveSubject.id,
                                fileUri: imported.uriString,
                                displayName: imported.displayName
                            )
                        }
                    }
                }
            case .failure(let error):
                store.showToast("Ошибка выбора файла: \(error.localizedDescription)", isError: true)
            }
        }
    }

    @ViewBuilder
    private var overviewSections: some View {
        Section {
            HStack(spacing: 8) {
                Text({ () -> String in
                    let isPassFail = liveSubject.effectiveAssessmentFormat == .passFail
                    let target = liveSubject.displayTargetLabel
                    if let exam = liveSubject.examEpochDay {
                        let dateStr = OmniDateFormat.formatFullRu(epochDay: exam.int64Value)
                        if isPassFail && target.lowercased() == "зачёт" {
                            return "Зачёт \(dateStr)"
                        }
                        let dayLabel = isPassFail ? "зачёт" : "экз."
                        return "\(target) · \(dayLabel) \(dateStr)"
                    }
                    return target
                }())
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Color.accentColor)
                    .lineLimit(1)
                Spacer()
                if liveSubject.rules.lifecycleStatus != .active {
                    Text(liveSubject.rules.lifecycleStatus.labelRu)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Color(.tertiarySystemFill), in: Capsule())
                }
                if let status = liveStatus, status.temperature != .calm {
                    TemperatureBadge(temperature: status.temperature)
                }
            }
            .contentShape(Rectangle())
            .onTapGesture { showEditSheet = true }
        }

        if !gradeSummaries.isEmpty {
            Section("Успеваемость") {
                ForEach(gradeSummaries, id: \.sourceId) { grade in
                    let roster = groupRosters.first(where: { $0.sourceId == grade.sourceId })
                    let history = gradeHistory.filter { $0.sourceId == grade.sourceId }
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(grade.sourceTitle)
                                .font(.subheadline.weight(.semibold))
                            Spacer()
                            if let score = grade.studentScore {
                                let maxStr = grade.maxScore.map { " / \(String(format: "%.0f", $0.doubleValue))" } ?? ""
                                Text("\(String(format: "%.1f", score.doubleValue))\(maxStr)")
                                    .font(.headline.monospacedDigit())
                                    .foregroundStyle(Color.accentColor)
                            }
                        }
                        HStack(spacing: 12) {
                            if !grade.gradeLabel.isEmpty {
                                Text(grade.gradeLabel)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            if let med = grade.groupMedian {
                                Text("Медиана: \(String(format: "%.1f", med.doubleValue))")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if let roster, !roster.peers.isEmpty {
                                Button {
                                    selectedRosterItem = IdentifiableRoster(roster: roster)
                                } label: {
                                    let rankStr = roster.currentUserRank.map { "#\($0.intValue)/\(roster.rankedCount)" } ?? "\(roster.peers.count)"
                                    Label("Группа \(rankStr)", systemImage: "person.3")
                                        .font(.caption.weight(.semibold))
                                }
                                .buttonStyle(.borderless)
                            }
                        }
                        if !grade.aiSummaryNote.isEmpty {
                            Text(grade.aiSummaryNote)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        ScoreHistoryChartView(points: history)
                    }
                    .padding(.vertical, 2)
                    .swipeActions {
                        Button(role: .destructive) {
                            pendingClearGradeSourceId = grade.sourceId
                        } label: {
                            Label("Очистить", systemImage: "trash")
                        }
                    }
                    .contextMenu {
                        if !grade.aiSummaryNote.isEmpty {
                            Button {
                                Task {
                                    await store.runAction { try await store.bridge.clearGradeAiNote(sourceId: grade.sourceId) }
                                }
                            } label: {
                                Label("Убрать комментарий ИИ", systemImage: "xmark.circle")
                            }
                        }
                        Button(role: .destructive) {
                            pendingClearGradeSourceId = grade.sourceId
                        } label: {
                            Label("Очистить данные таблицы", systemImage: "trash")
                        }
                    }
                }
            }
        }

        Section {
            if checklist.isEmpty {
                Text("Задач пока нет")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            } else {
                ForEach(checklist, id: \.id) { item in
                    HStack(spacing: 10) {
                        Button {
                            Task {
                                await store.runAction { try await store.bridge.toggleChecklistDone(itemId: item.id) }
                            }
                        } label: {
                            Image(systemName: item.status == .done ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(item.status == .done ? OmniCalmPalette.calm : .secondary)
                        }
                        .buttonStyle(.plain)

                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.title)
                                .strikethrough(item.status == .done)
                                .foregroundStyle(item.status == .done ? .secondary : .primary)
                            if let due = item.dueEpochDay {
                                Text("До \(OmniDateFormat.formatFullRu(epochDay: due.int64Value))")
                                    .font(.caption)
                                    .foregroundStyle(item.hasLatePenalty ? OmniCalmPalette.urgent : OmniCalmPalette.soon)
                            }
                        }
                    }
                    .swipeActions {
                        Button(role: .destructive) {
                            Task {
                                await store.runAction { try await store.bridge.deleteChecklistItem(itemId: item.id) }
                            }
                        } label: {
                            Label("Удалить", systemImage: "trash")
                        }
                    }
                }
            }
            Button {
                showAddTaskSheet = true
            } label: {
                Label("Добавить задачу", systemImage: "plus.circle")
            }
        } header: {
            let openCount = checklist.filter { $0.status != .done }.count
            Text(openCount > 0 ? "Задачи (\(openCount))" : "Задачи")
        }

        Section {
            if !memories.isEmpty {
                Button {
                    showMemoriesSheet = true
                } label: {
                    HStack {
                        Label("Заметки и контекст", systemImage: "note.text")
                            .foregroundStyle(.primary)
                        Spacer()
                        Text("\(memories.count)")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .background(Color(.tertiarySystemFill), in: Capsule())
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.tertiary)
                    }
                }
            }

            Button {
                showRulesSheet = true
            } label: {
                HStack {
                    Label("Правила курса", systemImage: "slider.horizontal.3")
                        .foregroundStyle(.primary)
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.tertiary)
                }
            }
        }
    }

    @ViewBuilder
    private var sourcesSections: some View {
        Section {
            if sources.isEmpty {
                Text("Добавь таблицу, сайт или файл.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            } else {
                ForEach(sources, id: \.id) { src in
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(src.title)
                                .font(.subheadline.weight(.medium))
                            Spacer()
                            Text(syncStatusRu(src.syncStatus))
                                .font(.caption2)
                                .foregroundStyle(src.syncStatus == .error ? OmniCalmPalette.urgent : .secondary)
                        }
                        Text(src.type.labelRu)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        if let err = src.lastError, !err.isEmpty {
                            Text(err)
                                .font(.caption)
                                .foregroundStyle(OmniCalmPalette.urgent)
                                .lineLimit(2)
                        }
                    }
                    .swipeActions {
                        Button(role: .destructive) {
                            Task {
                                await store.runAction { try await store.bridge.deleteSource(sourceId: src.id) }
                            }
                        } label: {
                            Label("Удалить", systemImage: "trash")
                        }
                    }
                }
            }
            Menu {
                Button {
                    showAddSourceSheet = true
                } label: {
                    Label("Ссылка", systemImage: "link")
                }
                Button {
                    showFileImporter = true
                } label: {
                    Label("Файл", systemImage: "doc")
                }
            } label: {
                Label("Добавить источник", systemImage: "plus.circle")
            }
        } header: {
            Text("Источники")
        }
    }

    private func syncStatusRu(_ status: SyncStatus) -> String {
        switch status {
        case .neverSynced: return "Не обновлялся"
        case .syncing: return "Обновляется..."
        case .synced: return "Обновлён"
        case .needsSchemaReview: return "Проверка колонок"
        case .error: return "Ошибка"
        }
    }

    private func syncThisSubject() async {
        defer { isSyncing = false }
        await store.runAction { try await store.bridge.syncSubjectSources(subjectId: liveSubject.id) }
    }

    private func setTemperature(_ temp: CourseTemperature?) async {
        await store.runAction { try await store.bridge.setSubjectManualTemperature(subjectId: liveSubject.id, temp: temp) }
    }
}

private struct AddSourceSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    let subjectId: String

    @State private var title: String = ""
    @State private var url: String = ""
    @State private var sourceType: SourceType = .googleSheetGrades
    @State private var isSaving: Bool = false

    private let linkTypes: [SourceType] = [
        .googleSheetGrades, .googleSheetSyllabus, .webPage, .gitRepo
    ]

    var body: some View {
        NavigationStack {
            Form {
                TextField("URL (https://...)", text: $url)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onChange(of: url) { _, newValue in
                        let low = newValue.lowercased()
                        if low.contains("/git/") || low.contains("github.com") || low.contains("gitlab") {
                            sourceType = .gitRepo
                        } else if low.contains("docs.google.com/spreadsheets") && sourceType != .googleSheetSyllabus {
                            sourceType = .googleSheetGrades
                        } else if low.hasPrefix("http") && !low.contains("docs.google.com/spreadsheets") {
                            sourceType = .webPage
                        }
                    }
                Picker("Тип источника", selection: $sourceType) {
                    ForEach(linkTypes, id: \.self) { t in
                        Text(t.labelRu).tag(t)
                    }
                }
                TextField("Название (необяз.)", text: $title)
            }
            .navigationTitle("Новый источник")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Отмена") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Добавить") {
                        guard !isSaving else { return }
                        isSaving = true
                        Task {
                            defer { isSaving = false }
                            let res = await store.runAction {
                                try await store.bridge.addWebOrSheetSource(
                                    subjectId: subjectId,
                                    title: title,
                                    type: sourceType,
                                    url: url
                                )
                            }
                            if res.ok { dismiss() }
                        }
                    }
                    .disabled(url.trimmingCharacters(in: .whitespaces).isEmpty || isSaving)
                }
            }
        }
    }
}

private struct AddTaskSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    let subjectId: String

    @State private var title: String = ""
    @State private var kind: TaskKind = .homework
    @State private var hasDueDate: Bool = true
    @State private var dueDate: Date = Date().addingTimeInterval(3 * 86_400)
    @State private var isSaving: Bool = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Задача") {
                    TextField("Название задачи", text: $title)
                    Picker("Тип", selection: $kind) {
                        ForEach([TaskKind.homework, .lab, .test, .examQuestion, .other], id: \.self) { k in
                            Text(k.labelRu).tag(k)
                        }
                    }
                }
                Section("Срок") {
                    Toggle("Дедлайн", isOn: $hasDueDate)
                    if hasDueDate {
                        DatePicker("Срок сдачи", selection: $dueDate, displayedComponents: .date)
                    }
                }
            }
            .navigationTitle("Новая задача")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Отмена") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Добавить") {
                        guard !isSaving else { return }
                        isSaving = true
                        Task {
                            defer { isSaving = false }
                            let epoch: KotlinLong? = hasDueDate ? KotlinLong(value: OmniDateFormat.epochDayFromDate(dueDate)) : nil
                            let res = await store.runAction {
                                try await store.bridge.addChecklistItem(
                                    subjectId: subjectId,
                                    title: title,
                                    kind: kind,
                                    dueEpochDay: epoch
                                )
                            }
                            if res.ok { dismiss() }
                        }
                    }
                    .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty || isSaving)
                }
            }
        }
    }
}

private struct CourseMemoriesSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    let subjectId: String
    let memories: [SubjectMemoryEntry]
    @Binding var confirmClearAll: Bool

    @State private var selectionMode = false
    @State private var selectedIds: Set<String> = []

    var body: some View {
        NavigationStack {
            List {
                if memories.isEmpty {
                    ContentUnavailableView("Заметок нет", systemImage: "note.text")
                } else {
                    ForEach(memories, id: \.id) { mem in
                        let isSelected = selectedIds.contains(mem.id)
                        HStack(alignment: .top, spacing: 10) {
                            if selectionMode {
                                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(isSelected ? Color.red : .secondary)
                                    .padding(.top, 2)
                            }
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Text(mem.category.labelRu)
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(Color.accentColor)
                                    Spacer()
                                    if !selectionMode {
                                        Button("Закрыть") {
                                            Task {
                                                await store.runAction {
                                                    try await store.bridge.resolveMemory(memoryId: mem.id)
                                                }
                                            }
                                        }
                                        .font(.caption)
                                        .buttonStyle(.borderless)
                                    }
                                }
                                Text(mem.title)
                                    .font(.subheadline.weight(.medium))
                                if !mem.detail.isEmpty {
                                    Text(mem.detail)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                        .contentShape(Rectangle())
                        .onTapGesture {
                            if selectionMode {
                                if isSelected { selectedIds.remove(mem.id) } else { selectedIds.insert(mem.id) }
                            }
                        }
                        .swipeActions {
                            if !selectionMode {
                                Button(role: .destructive) {
                                    Task {
                                        await store.runAction { try await store.bridge.deleteMemory(memoryId: mem.id) }
                                    }
                                } label: {
                                    Label("Удалить", systemImage: "trash")
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle(selectionMode ? "Выбрано: \(selectedIds.count)" : "Заметки и контекст")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(selectionMode ? "Готово" : "Закрыть") {
                        if selectionMode {
                            selectionMode = false
                            selectedIds = []
                        } else {
                            dismiss()
                        }
                    }
                }
                if !memories.isEmpty {
                    ToolbarItem(placement: .topBarTrailing) {
                        if selectionMode {
                            let allIds = Set(memories.map { $0.id })
                            let liveIds = Array(selectedIds.intersection(allIds))
                            Button("Удалить (\(liveIds.count))", role: .destructive) {
                                guard !liveIds.isEmpty else { return }
                                Task {
                                    let res = await store.runAction { try await store.bridge.deleteMemories(memoryIds: liveIds) }
                                    if res.ok {
                                        selectedIds = []
                                        selectionMode = false
                                    }
                                }
                            }
                            .disabled(liveIds.isEmpty)
                        } else {
                            Menu {
                                Button("Выбрать") { selectionMode = true }
                                Button("Очистить все", role: .destructive) { confirmClearAll = true }
                            } label: {
                                Image(systemName: "ellipsis.circle")
                            }
                        }
                    }
                }
            }
        }
    }
}

private struct CourseRulesSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    let subject: Subject
    let onResetBlueprint: () -> Void

    @State private var freeformNotes: String = ""
    @State private var isSaving = false

    var body: some View {
        NavigationStack {
            Form {
                if let bp = subject.rules.blueprint, !bp.gradingSummary.isEmpty {
                    Section("Описание оценивания") {
                        HStack(alignment: .top, spacing: 8) {
                            Text(bp.gradingSummary)
                                .font(.subheadline)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Button {
                                Task {
                                    await store.runAction {
                                        try await store.bridge.clearCourseGradingSummary(subjectId: subject.id)
                                    }
                                }
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(.secondary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                Section("Заметки и условия") {
                    TextField("Пороги, штрафы, особые условия...", text: $freeformNotes, axis: .vertical)
                        .lineLimit(4...8)
                }

                if subject.rules.blueprint != nil {
                    Section {
                        Button("Сбросить ИИ-настройку курса", role: .destructive) {
                            dismiss()
                            onResetBlueprint()
                        }
                    }
                }
            }
            .navigationTitle("Правила курса")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") {
                        guard !isSaving else { return }
                        let trimmed = freeformNotes.trimmingCharacters(in: .whitespacesAndNewlines)
                        if trimmed != subject.rules.freeformNotes.trimmingCharacters(in: .whitespacesAndNewlines) {
                            isSaving = true
                            Task {
                                defer { isSaving = false }
                                _ = await store.runAction {
                                    try await store.bridge.createOrUpdateSubject(
                                        id: subject.id,
                                        name: subject.name,
                                        targetGrade: subject.targetGrade,
                                        examEpochDay: subject.examEpochDay,
                                        weeklyClassHours: subject.weeklyClassHours,
                                        submissionDays: subject.submissionDaysOfWeek,
                                        gradingSystem: subject.rules.gradingSystem,
                                        passThreshold: subject.rules.passThreshold,
                                        freeformNotes: trimmed,
                                        filterByAcademicGroup: subject.rules.filterByAcademicGroup,
                                        customCohortMarker: subject.rules.customCohortMarker
                                    )
                                }
                                dismiss()
                            }
                        } else {
                            dismiss()
                        }
                    }
                }
            }
            .onAppear {
                freeformNotes = subject.rules.freeformNotes
            }
        }
    }
}

private struct IdentifiableRoster: Identifiable {
    let roster: GroupRosterSnapshot
    var id: String { roster.sourceId }
}
