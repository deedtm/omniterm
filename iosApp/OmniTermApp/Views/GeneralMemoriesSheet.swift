import SwiftUI
@preconcurrency import OmniTermShared

struct GeneralMemoriesSheet: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                if store.generalMemories.isEmpty {
                    ContentUnavailableView {
                        Label("Нет общих заметок", systemImage: "bookmark")
                    } description: {
                        Text("Заметки и справки вне конкретных курсов появятся здесь после «Вброса».")
                    }
                } else {
                    List {
                        ForEach(store.generalMemories, id: \.id) { mem in
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Text(mem.category.labelRu)
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(Color.accentColor)
                                    Spacer()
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
                                Text(mem.title)
                                    .font(.subheadline.weight(.medium))
                                if !mem.detail.isEmpty {
                                    Text(mem.detail)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .swipeActions {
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
                    .listStyle(.insetGrouped)
                }
            }
            .navigationTitle("Общие заметки")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
            }
        }
    }
}
