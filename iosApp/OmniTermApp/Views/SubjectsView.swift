import SwiftUI
@preconcurrency import OmniTermShared

struct SubjectsView: View {

    @Environment(AppStore.self) private var store
    @State private var showAddSubjectSheet = false
    @State private var showImportScheduleSheet = false
    @State private var showGeneralNotesSheet = false
    @State private var showCompleted = false
    @State private var deepLinkSubject: Subject? = nil
    @State private var showDeepLinkSubject = false
    @State private var searchText = ""
    @State private var selectedSection = 0
    @State private var groupHideNames = false
    @State private var groupSelectedSubjectId: String? = nil

    private var filteredStatuses: [DashboardSubjectStatus] {
        let all = store.dashboard.subjectStatuses
        if searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return all
        }
        return all.filter { $0.subject.name.localizedCaseInsensitiveContains(searchText) }
    }

    private var sourceCountsBySubject: [String: Int] {
        Dictionary(grouping: store.allSources, by: \.subjectId).mapValues(\.count)
    }

    private var completedSubjects: [Subject] {
        let list = store.dashboard.completedSubjects.map(\.subject)
        if searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return list
        }
        return list.filter { $0.name.localizedCaseInsensitiveContains(searchText) }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if !store.dashboard.subjects.isEmpty {
                    Picker("Раздел", selection: $selectedSection) {
                        Text("Курсы").tag(0)
                        Text("Итоги и группа").tag(1)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }

                Group {
                    if selectedSection == 1 && !store.dashboard.subjects.isEmpty {
                        GroupOverviewView(
                            overview: store.groupOverview,
                            subjectsById: Dictionary(uniqueKeysWithValues: store.dashboard.subjects.map { ($0.id, $0) }),
                            hideNames: $groupHideNames,
                            selectedSubjectId: $groupSelectedSubjectId
                        )
                    } else if store.dashboard.subjects.isEmpty {
                    ContentUnavailableView {
                        Label("Нет предметов", systemImage: "books.vertical")
                    } description: {
                        Text("Добавьте предмет вручную или импортируйте всё расписание группы одной ссылкой или HTML-файлом.")
                    } actions: {
                        Button {
                            showImportScheduleSheet = true
                        } label: {
                            Label("Импорт расписания", systemImage: "calendar.badge.plus")
                        }
                        .omniProminentButtonStyle()

                        Button {
                            showAddSubjectSheet = true
                        } label: {
                            Label("Добавить вручную", systemImage: "plus")
                        }
                        .omniSecondaryButtonStyle()
                    }
                } else {
                    List {
                        ForEach(filteredStatuses, id: \.subject.id) { status in
                            NavigationLink {
                                SubjectDetailView(subject: status.subject)
                            } label: {
                                HStack(spacing: 12) {
                                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                                        .fill(OmniDateFormat.colorFromHex(status.subject.colorHex))
                                        .frame(width: 5, height: 40)

                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(status.subject.name)
                                            .font(.headline)
                                        HStack(spacing: 8) {
                                            Text(status.subject.displayTargetLabel)
                                                .font(.caption)
                                                .foregroundStyle(.secondary)
                                            if let examDay = status.subject.examEpochDay {
                                                Text("· \(OmniDateFormat.formatShortRu(epochDay: examDay.int64Value))")
                                                    .font(.caption)
                                                    .foregroundStyle(.secondary)
                                            }
                                            if let srcCount = sourceCountsBySubject[status.subject.id], srcCount > 0 {
                                                Text("· ист: \(srcCount)")
                                                    .font(.caption)
                                                    .foregroundStyle(.secondary)
                                            }
                                        }
                                    }

                                    Spacer()
                                    TemperatureBadge(temperature: status.temperature)
                                }
                                .padding(.vertical, 2)
                            }
                            .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                                Button(role: .destructive) {
                                    Task {
                                        await store.runAction { try await store.bridge.deleteSubject(subjectId: status.subject.id) }
                                    }
                                } label: {
                                    Label("Удалить", systemImage: "trash")
                                }
                                Button {
                                    Task {
                                        await store.runAction {
                                            try await store.bridge.setCourseLifecycleStatus(
                                                subjectId: status.subject.id,
                                                status: .completed,
                                                finalResultLabel: ""
                                            )
                                        }
                                    }
                                } label: {
                                    Label("Сдан", systemImage: "checkmark.seal")
                                }
                                .tint(OmniCalmPalette.completed)
                            }
                        }

                        if !completedSubjects.isEmpty {
                            Section {
                                DisclosureGroup("Завершённые (\(completedSubjects.count))", isExpanded: $showCompleted) {
                                    ForEach(completedSubjects, id: \.id) { subj in
                                        NavigationLink {
                                            SubjectDetailView(subject: subj)
                                        } label: {
                                            HStack(spacing: 12) {
                                                RoundedRectangle(cornerRadius: 4, style: .continuous)
                                                    .fill(OmniCalmPalette.completed)
                                                    .frame(width: 5, height: 32)
                                                VStack(alignment: .leading, spacing: 2) {
                                                    Text(subj.name).font(.subheadline.weight(.medium))
                                                    Text(subj.rules.finalResultLabel.isEmpty ? "Сдан" : subj.rules.finalResultLabel)
                                                        .font(.caption)
                                                        .foregroundStyle(OmniCalmPalette.completed)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .listStyle(.insetGrouped)
                    .contentMargins(.bottom, 88, for: .scrollContent)
                    .searchable(text: $searchText, prompt: "Поиск курса")
                    .refreshable {
                        await store.syncAllSources()
                    }
                }
            }
            }
            .navigationTitle(selectedSection == 1 && !store.dashboard.subjects.isEmpty ? "Итоги и группа" : "Курсы")
            .toolbar {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        showGeneralNotesSheet = true
                    } label: {
                        Image(systemName: store.generalMemories.isEmpty ? "bookmark" : "bookmark.fill")
                    }
                    .accessibilityLabel("Общие заметки")

                    Button {
                        Task { await store.syncAllSources() }
                    } label: {
                        if store.isRefreshing {
                            ProgressView()
                        } else {
                            Image(systemName: "arrow.clockwise")
                        }
                    }
                    .disabled(store.isRefreshing)
                    .accessibilityLabel("Синхронизировать источники")

                    Menu {
                        Button {
                            showAddSubjectSheet = true
                        } label: {
                            Label("Новый курс", systemImage: "plus")
                        }
                        Button {
                            showImportScheduleSheet = true
                        } label: {
                            Label("Импорт расписания", systemImage: "calendar.badge.plus")
                        }
                    } label: {
                        Image(systemName: "plus")
                    }
                }
            }
            .sheet(isPresented: $showAddSubjectSheet) {
                SubjectEditorSheet(existing: nil)
            }
            .sheet(isPresented: $showImportScheduleSheet) {
                ImportScheduleSheet()
            }
            .sheet(isPresented: $showGeneralNotesSheet) {
                GeneralMemoriesSheet()
            }
            .navigationDestination(isPresented: $showDeepLinkSubject) {
                if let subj = deepLinkSubject {
                    SubjectDetailView(subject: subj)
                }
            }
            .task(id: "\(store.pendingSubjectId ?? "")_\(store.dashboard.subjects.count)") {
                guard let nextId = store.pendingSubjectId, !store.dashboard.subjects.isEmpty else { return }
                if let subj = store.dashboard.subjects.first(where: { $0.id == nextId }) {
                    store.pendingSubjectId = nil
                    deepLinkSubject = subj
                    showDeepLinkSubject = true
                }
            }
        }
    }
}

struct SubjectEditorSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    let existing: Subject?

    @State private var name: String = ""
    @State private var targetGrade: String = "5"
    @State private var hasExamDate: Bool = false
    @State private var examDate: Date = Date().addingTimeInterval(30 * 86_400)
    @State private var weeklyHours: Double = 3.0
    @State private var selectedDays: Set<Int32> = []
    @State private var gradingSystem: String = ""
    @State private var passThreshold: String = ""
    @State private var freeformNotes: String = ""
    @State private var filterByAcademicGroup: Bool = true
    @State private var customCohortMarker: String = ""
    @State private var isSaving: Bool = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Основное") {
                    TextField("Название предмета", text: $name)
                    TextField("Цель (например, 5, Автомат, Зачёт)", text: $targetGrade)
                    Stepper("Пар/часов в неделю: \(String(format: "%.1f", weeklyHours))", value: $weeklyHours, in: 0...20, step: 0.5)
                }

                Section("Экзамен / зачёт") {
                    Toggle("Указать дату", isOn: $hasExamDate)
                    if hasExamDate {
                        DatePicker("Дата", selection: $examDate, displayedComponents: .date)
                    }
                }

                Section("Дни занятий / сдачи") {
                    HStack(spacing: 6) {
                        ForEach(OmniDateFormat.weekdayLabels, id: \.0) { dayNum, label in
                            let isSelected = selectedDays.contains(dayNum)
                            Button(label) {
                                if isSelected {
                                    selectedDays.remove(dayNum)
                                } else {
                                    selectedDays.insert(dayNum)
                                }
                            }
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(
                                isSelected ? Color.accentColor : Color(.tertiarySystemFill),
                                in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                            )
                            .foregroundStyle(isSelected ? .white : .primary)
                            .buttonStyle(.plain)
                        }
                    }
                }

                Section {
                    Toggle("Учитывать учебную группу", isOn: $filterByAcademicGroup)
                    if !filterByAcademicGroup {
                        TextField("Отличительный признак (необязательно)", text: $customCohortMarker)
                    }
                } header: {
                    Text("Выборка в таблицах")
                } footer: {
                    if filterByAcademicGroup {
                        Text("В рейтинге и медиане учитывается только ваша учебная группа.")
                    } else {
                        Text("Например, поток, преподаватель или трек. Если оставить пустым — учитываются все студенты.")
                    }
                }

                Section("Правила курса (для ИИ)") {
                    TextField("Система оценивания", text: $gradingSystem, axis: .vertical)
                        .lineLimit(2...4)
                    TextField("Порог зачёта / экзамена", text: $passThreshold)
                    TextField("Свои заметки и нюансы", text: $freeformNotes, axis: .vertical)
                        .lineLimit(2...5)
                }
            }
            .navigationTitle(existing == nil ? "Новый предмет" : "Редактировать")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Отмена") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Сохранить") {
                        guard !isSaving else { return }
                        isSaving = true
                        Task { await save() }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || isSaving)
                }
            }
            .onAppear {
                guard let existing else { return }
                name = existing.name
                targetGrade = existing.targetGrade
                weeklyHours = Double(existing.weeklyClassHours)
                if let exam = existing.examEpochDay {
                    hasExamDate = true
                    examDate = OmniDateFormat.dateFromEpochDay(exam.int64Value)
                }
                selectedDays = Set(existing.submissionDaysOfWeek.map { $0.int32Value })
                gradingSystem = existing.rules.gradingSystem
                passThreshold = existing.rules.passThreshold
                freeformNotes = existing.rules.freeformNotes
                filterByAcademicGroup = existing.rules.filterByAcademicGroup
                customCohortMarker = existing.rules.customCohortMarker
            }
        }
    }

    private func save() async {
        defer { isSaving = false }
        let examEpoch: KotlinLong? = hasExamDate ? KotlinLong(value: OmniDateFormat.epochDayFromDate(examDate)) : nil
        let days = selectedDays.sorted().map { KotlinInt(value: $0) }
        let res = await store.runAction {
            try await store.bridge.createOrUpdateSubject(
                id: existing?.id,
                name: name,
                targetGrade: targetGrade,
                examEpochDay: examEpoch,
                weeklyClassHours: Float(weeklyHours),
                submissionDays: days,
                gradingSystem: gradingSystem,
                passThreshold: passThreshold,
                freeformNotes: freeformNotes,
                filterByAcademicGroup: filterByAcademicGroup,
                customCohortMarker: customCohortMarker
            )
        }
        if res.ok { dismiss() }
    }
}

struct ImportScheduleSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    @State private var scheduleInput: String = ""
    @State private var groupCode: String = ""
    @State private var isImporting: Bool = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Ссылка на таблицу или HTML-расписание", text: $scheduleInput, axis: .vertical)
                        .lineLimit(2...4)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    TextField("Код группы (необязательно)", text: $groupCode)
                        .textInputAutocapitalization(.characters)
                } header: {
                    Text("Источник расписания")
                } footer: {
                    Text("Поддерживаются Google Sheets, веб-страницы расписания вуза (HTML) и прямые ссылки на .ics. Если страница нестандартная — подключится ИИ.")
                }

                Section {
                    Button {
                        guard !isImporting else { return }
                        isImporting = true
                        Task { await runImport() }
                    } label: {
                        HStack {
                            Spacer()
                            if isImporting {
                                ProgressView()
                            } else {
                                Label("Импортировать предметы", systemImage: "calendar.badge.plus")
                                    .fontWeight(.semibold)
                            }
                            Spacer()
                        }
                    }
                    .disabled(scheduleInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isImporting)
                }
            }
            .navigationTitle("Импорт расписания")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
            }
            .onAppear {
                if groupCode.isEmpty {
                    groupCode = store.dashboard.profile.groupCode
                }
            }
        }
    }

    private func runImport() async {
        defer { isImporting = false }
        let res = await store.runAction {
            try await store.bridge.importSubjectsFromSchedule(
                scheduleUrlOrHtml: scheduleInput,
                groupCode: groupCode
            )
        }
        if res.ok { dismiss() }
    }
}
