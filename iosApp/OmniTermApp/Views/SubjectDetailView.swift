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

    @State private var expandMemories = false
    @State private var expandRules = false
    @State private var memorySelectionMode = false
    @State private var selectedMemoryIds: Set<String> = []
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
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    guard !isSyncing else { return }
                    isSyncing = true
                    Task { await syncThisSubject() }
                } label: {
                    if isSyncing {
                        ProgressView()
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .disabled(isSyncing)

                Button {
                    showEditSheet = true
                } label: {
                    Image(systemName: "pencil")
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
        .onChange(of: expandMemories) { _, expanded in
            if !expanded {
                memorySelectionMode = false
                selectedMemoryIds = []
            }
        }
        .onChange(of: memories.isEmpty) { _, isEmpty in
            if isEmpty {
                memorySelectionMode = false
                selectedMemoryIds = []
            }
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
                        selectedMemoryIds = []
                        memorySelectionMode = false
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
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text(liveSubject.displayTargetLabel)
                        .font(.subheadline.weight(.semibold))
                    if let exam = liveSubject.examEpochDay {
                        Text("Экзамен: \(OmniDateFormat.formatFullRu(epochDay: exam.int64Value))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if let status = liveStatus {
                    TemperatureBadge(temperature: status.temperature)
                }
            }

            Menu {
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
            } label: {
                Label("Режим курса: \(liveSubject.rules.lifecycleStatus.labelRu)", systemImage: "flag")
            }

            if liveSubject.rules.lifecycleStatus != .completed {
                Menu {
                    Button("Авто (по данным и ИИ)") {
                        Task { await setTemperature(nil) }
                    }
                    Divider()
                    ForEach([CourseTemperature.calm, .attention, .burning], id: \.self) { temp in
                        Button(temp.labelRu) {
                            Task { await setTemperature(temp) }
                        }
                    }
                } label: {
                    Label("Статус срочности", systemImage: "thermometer.medium")
                }
            }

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
                if isCompilingBlueprint {
                    Label("Собираем паспорт курса...", systemImage: "sparkles")
                } else {
                    Label("Собрать паспорт курса через ИИ", systemImage: "sparkles")
                }
            }
            .disabled(isCompilingBlueprint)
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
                Text("Задач и дедлайнов пока нет")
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
            Text("Задачи и дедлайны")
        }

        if !memories.isEmpty {
            Section {
                DisclosureGroup("Заметки и контекст (\(memories.count))", isExpanded: $expandMemories) {
                    HStack(spacing: 12) {
                        if !memorySelectionMode {
                            Button("Выбрать") {
                                memorySelectionMode = true
                            }
                            .font(.caption.weight(.semibold))
                            .buttonStyle(.borderless)
                            Spacer()
                            Button("Очистить все", role: .destructive) {
                                confirmClearAllMemories = true
                            }
                            .font(.caption)
                            .buttonStyle(.borderless)
                        } else {
                            let allIds = Set(memories.map { $0.id })
                            let allSelected = !allIds.isEmpty && selectedMemoryIds.isSuperset(of: allIds)
                            Button(allSelected ? "Снять все" : "Выбрать все") {
                                selectedMemoryIds = allSelected ? [] : allIds
                            }
                            .font(.caption.weight(.semibold))
                            .buttonStyle(.borderless)
                            Spacer()
                            let liveIds = Array(selectedMemoryIds.intersection(allIds))
                            Button("Удалить (\(liveIds.count))", role: .destructive) {
                                guard !liveIds.isEmpty else { return }
                                Task {
                                    let res = await store.runAction { try await store.bridge.deleteMemories(memoryIds: liveIds) }
                                    if res.ok {
                                        selectedMemoryIds = []
                                        memorySelectionMode = false
                                    }
                                }
                            }
                            .font(.caption.weight(.semibold))
                            .disabled(liveIds.isEmpty)
                            .buttonStyle(.borderless)
                            Button("Готово") {
                                memorySelectionMode = false
                                selectedMemoryIds = []
                            }
                            .font(.caption)
                            .buttonStyle(.borderless)
                        }
                    }
                    .padding(.vertical, 2)

                    ForEach(memories, id: \.id) { mem in
                        let isSelected = selectedMemoryIds.contains(mem.id)
                        HStack(alignment: .top, spacing: 10) {
                            if memorySelectionMode {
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
                                    if !memorySelectionMode {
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
                            if memorySelectionMode {
                                if isSelected {
                                    selectedMemoryIds.remove(mem.id)
                                } else {
                                    selectedMemoryIds.insert(mem.id)
                                }
                            }
                        }
                        .swipeActions {
                            if !memorySelectionMode {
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
        }

        Section {
            DisclosureGroup("Правила курса", isExpanded: $expandRules) {
                if let bp = liveSubject.rules.blueprint, !bp.gradingSummary.isEmpty {
                    HStack(alignment: .top, spacing: 8) {
                        Text(bp.gradingSummary)
                            .font(.subheadline)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Button {
                            Task {
                                await store.runAction {
                                    try await store.bridge.clearCourseGradingSummary(subjectId: liveSubject.id)
                                }
                            }
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(.secondary)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Очистить описание оценивания")
                    }
                }
                if !liveSubject.rules.freeformNotes.isEmpty {
                    Text(liveSubject.rules.freeformNotes)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Button("Изменить правила") {
                    showEditSheet = true
                }
                if liveSubject.rules.blueprint != nil {
                    Button("Сбросить ИИ-настройку курса", role: .destructive) {
                        confirmResetBlueprint = true
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var sourcesSections: some View {
        Section {
            if sources.isEmpty {
                Text("Подключите Google Таблицу, сайт курса, Git-репозиторий или PDF/DOCX файл.")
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
            Button {
                showAddSourceSheet = true
            } label: {
                Label("Подключить ссылку / таблицу", systemImage: "link.badge.plus")
            }
            Button {
                showFileImporter = true
            } label: {
                Label("Прикрепить PDF / DOCX / TXT", systemImage: "doc.badge.plus")
            }
        } header: {
            Text("Подключённые источники")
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
                Picker("Тип источника", selection: $sourceType) {
                    ForEach(linkTypes, id: \.self) { t in
                        Text(t.labelRu).tag(t)
                    }
                }
                TextField("Название (например, Таблица баллов)", text: $title)
                TextField("URL (https://...)", text: $url)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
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
                TextField("Название задачи", text: $title)
                Picker("Тип", selection: $kind) {
                    ForEach([TaskKind.homework, .lab, .test, .examQuestion, .other], id: \.self) { k in
                        Text(k.labelRu).tag(k)
                    }
                }
                Toggle("Дедлайн", isOn: $hasDueDate)
                if hasDueDate {
                    DatePicker("Срок сдачи", selection: $dueDate, displayedComponents: .date)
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

private struct IdentifiableRoster: Identifiable {
    let roster: GroupRosterSnapshot
    var id: String { roster.sourceId }
}
