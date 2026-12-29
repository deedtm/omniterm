import SwiftUI
@preconcurrency import OmniTermShared

struct GeneralMemoriesSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    @State private var selectionMode = false
    @State private var selectedIds: Set<String> = []
    @State private var confirmClearAll = false

    var body: some View {
        NavigationStack {
            Group {
                if store.generalMemories.isEmpty {
                    ContentUnavailableView {
                        Label("Заметок пока нет", systemImage: "bookmark")
                    }
                } else {
                    List {
                        if selectionMode {
                            Section {
                                HStack(spacing: 12) {
                                    let allIds = Set(store.generalMemories.map { $0.id })
                                    let allSelected = !allIds.isEmpty && selectedIds.isSuperset(of: allIds)
                                    Button(allSelected ? "Снять все" : "Выбрать все") {
                                        selectedIds = allSelected ? [] : allIds
                                    }
                                    .font(.caption.weight(.semibold))
                                    .buttonStyle(.borderless)
                                    Spacer()
                                    let liveIds = Array(selectedIds.intersection(allIds))
                                    Button("Удалить (\(liveIds.count))", role: .destructive) {
                                        guard !liveIds.isEmpty else { return }
                                        Task {
                                            let res = await store.runAction {
                                                try await store.bridge.deleteMemories(memoryIds: liveIds)
                                            }
                                            if res.ok {
                                                selectedIds = []
                                                selectionMode = false
                                            }
                                        }
                                    }
                                    .font(.caption.weight(.semibold))
                                    .disabled(liveIds.isEmpty)
                                    .buttonStyle(.borderless)
                                    Button("Готово") {
                                        selectionMode = false
                                        selectedIds = []
                                    }
                                    .font(.caption)
                                    .buttonStyle(.borderless)
                                }
                                .padding(.vertical, 2)
                            }
                        }

                        Section {
                            ForEach(store.generalMemories, id: \.id) { mem in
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
                                                Button {
                                                    Task {
                                                        await store.runAction {
                                                            try await store.bridge.toggleMemoryPinned(memoryId: mem.id, pinned: !mem.pinned)
                                                        }
                                                    }
                                                } label: {
                                                    Image(systemName: mem.pinned ? "pin.fill" : "pin")
                                                        .font(.caption)
                                                }
                                                .buttonStyle(.plain)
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
                                    guard selectionMode else { return }
                                    if isSelected {
                                        selectedIds.remove(mem.id)
                                    } else {
                                        selectedIds.insert(mem.id)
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
                                        Button {
                                            Task {
                                                await store.runAction { try await store.bridge.resolveMemory(memoryId: mem.id) }
                                            }
                                        } label: {
                                            Label("Закрыть", systemImage: "checkmark")
                                        }
                                        .tint(OmniCalmPalette.calm)
                                    }
                                }
                            }
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .onChange(of: store.generalMemories.isEmpty) { _, isEmpty in
                if isEmpty {
                    selectionMode = false
                    selectedIds = []
                }
            }
            .alert("Очистить все заметки?", isPresented: $confirmClearAll) {
                Button("Отмена", role: .cancel) {}
                Button("Удалить все", role: .destructive) {
                    Task {
                        let res = await store.runAction {
                            try await store.bridge.deleteAllMemories(subjectId: nil)
                        }
                        if res.ok {
                            selectedIds = []
                            selectionMode = false
                        }
                    }
                }
            } message: {
                Text("Все общие заметки (\(store.generalMemories.count)) будут удалены.")
            }
            .navigationTitle("Общие заметки")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
                if !store.generalMemories.isEmpty && !selectionMode {
                    ToolbarItem(placement: .primaryAction) {
                        Menu {
                            Button {
                                selectionMode = true
                            } label: {
                                Label("Выбрать", systemImage: "checkmark.circle")
                            }
                            Button(role: .destructive) {
                                confirmClearAll = true
                            } label: {
                                Label("Очистить все", systemImage: "trash")
                            }
                        } label: {
                            Image(systemName: "ellipsis.circle")
                        }
                    }
                }
            }
        }
    }
}
