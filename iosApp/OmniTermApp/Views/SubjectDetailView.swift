import SwiftUI
import UniformTypeIdentifiers
@preconcurrency import OmniTermShared

private let docxUTType = UTType("org.openxmlformats.wordprocessingml.document") ?? .plainText

struct SubjectDetailView: View {

    @Environment(AppStore.self) private var store
    let subject: Subject

    @State private var sources: [DataSource] = []
    @State private var checklist: [StudyChecklistItem] = []
    @State private var gradeSummaries: [CanonicalGradeSummary] = []

    @State private var showEditSheet = false
    @State private var showAddSourceSheet = false
    @State private var showAddTaskSheet = false
    @State private var showFileImporter = false
    @State private var isSyncing = false

    private var liveSubject: Subject {
        store.dashboard.subjects.first(where: { $0.id == subject.id }) ?? subject
    }

    private var liveStatus: DashboardSubjectStatus? {
        store.dashboard.subjectStatuses.first(where: { $0.subject.id == subject.id })
    }

    var body: some View {
        List {
            // Overview & Manual Temperature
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
                    Button("Авто (по данным и ИИ)") {
                        Task { await setTemperature(nil) }
                    }
                    Divider()
                    ForEach([CourseTemperature.burning, .attention, .calm], id: \.self) { temp in
                        Button(temp.labelRu) {
                            Task { await setTemperature(temp) }
                        }
                    }
                } label: {
                    Label("Изменить статус курса", systemImage: "thermometer.medium")
                }

                if let bp = liveSubject.rules.blueprint, !bp.gradingSummary.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Паспорт курса")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                        Text(bp.gradingSummary)
                            .font(.subheadline)
                    }
                }

                Button {
                    Task {
                        await store.runAction {
                            try await store.bridge.compileSubjectBlueprint(subjectId: liveSubject.id, userInstruction: "")
                        }
                    }
                } label: {
                    Label("Собрать паспорт курса через ИИ", systemImage: "sparkles")
                }
            }

            // Grades
            if !gradeSummaries.isEmpty {
                Section("Успеваемость и таблицы") {
                    ForEach(gradeSummaries, id: \.sourceId) { grade in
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
                                    Text("Оценка: \(grade.gradeLabel)")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                if let med = grade.groupMedian {
                                    Text("Медиана гр.: \(String(format: "%.1f", med.doubleValue))")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            }

            // Active Facts from Inbox
            let activeFacts = liveSubject.rules.activeFacts.filter { !$0.resolved }
            if !activeFacts.isEmpty {
                Section("Вбросы и факты (высший приоритет)") {
                    ForEach(activeFacts, id: \.id) { fact in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(fact.kind.labelRu)
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(Color.accentColor)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(Color.accentColor.opacity(0.12), in: Capsule())
                                Spacer()
                                Button("Закрыть") {
                                    Task {
                                        await store.runAction {
                                            try await store.bridge.resolveSubjectFact(subjectId: liveSubject.id, factId: fact.id)
                                        }
                                    }
                                }
                                .font(.caption)
                            }
                            Text(fact.title)
                                .font(.subheadline.weight(.medium))
                            if !fact.summary.isEmpty {
                                Text(fact.summary)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }

            // Checklist / Deadlines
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
                                    .foregroundStyle(item.status == .done ? .green : .secondary)
                            }
                            .buttonStyle(.plain)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.title)
                                    .strikethrough(item.status == .done)
                                    .foregroundStyle(item.status == .done ? .secondary : .primary)
                                if let due = item.dueEpochDay {
                                    Text("До \(OmniDateFormat.formatFullRu(epochDay: due.int64Value))")
                                        .font(.caption)
                                        .foregroundStyle(.orange)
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
                    Label("Добавить дедлайн / задачу", systemImage: "plus.circle")
                }
            } header: {
                Text("Задачи и дедлайны")
            }

            // Sources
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
                                Text(src.type.labelRu)
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                            if let err = src.lastError, !err.isEmpty {
                                Text(err)
                                    .font(.caption)
                                    .foregroundStyle(.red)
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
                Text("Источники")
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(liveSubject.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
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
            let subjectId = subject.id
            let bridge = store.bridge
            await withTaskGroup(of: Void.self) { group in
                group.addTask { @MainActor in
                    for await list in bridge.observeSources(subjectId: subjectId) {
                        self.sources = list
                    }
                }
                group.addTask { @MainActor in
                    for await list in bridge.observeChecklist(subjectId: subjectId) {
                        self.checklist = list
                    }
                }
                group.addTask { @MainActor in
                    for await list in bridge.observeGradeSummaries(subjectId: subjectId) {
                        self.gradeSummaries = list
                    }
                }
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

    private func syncThisSubject() async {
        isSyncing = true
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
                        Task {
                            isSaving = true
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
                        Task {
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
                    .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }
}
