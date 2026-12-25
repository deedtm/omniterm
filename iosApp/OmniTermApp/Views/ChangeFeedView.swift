import SwiftUI
@preconcurrency import OmniTermShared

struct ChangeFeedView: View {
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss

    let onOpenSubject: (String) -> Void

    var body: some View {
        NavigationStack {
            Group {
                if store.changeEvents.isEmpty {
                    ContentUnavailableView {
                        Label("Пока без изменений", systemImage: "clock.badge.checkmark")
                    } description: {
                        Text("Здесь будут появляться обновления баллов, дедлайнов и заметок после синхронизации.")
                    }
                } else {
                    List {
                        ForEach(store.changeEvents, id: \.id) { event in
                            Button {
                                if let subjectId = event.subjectId, !subjectId.isEmpty {
                                    dismiss()
                                    onOpenSubject(subjectId)
                                }
                            } label: {
                                VStack(alignment: .leading, spacing: 4) {
                                    HStack(spacing: 6) {
                                        if !event.isRead {
                                            Circle()
                                                .fill(Color.accentColor)
                                                .frame(width: 7, height: 7)
                                        }
                                        Text(event.eventKind.labelRu)
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(Color.accentColor)
                                        if !event.subjectName.isEmpty {
                                            Text("· \(event.subjectName)")
                                                .font(.caption)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Text(event.sourceType.labelRu)
                                            .font(.caption2)
                                            .foregroundStyle(.tertiary)
                                    }
                                    Text(event.title)
                                        .font(.subheadline.weight(.medium))
                                        .foregroundStyle(.primary)
                                    if !event.detail.isEmpty {
                                        Text(event.detail)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(3)
                                    }
                                }
                                .padding(.vertical, 2)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .navigationTitle("Что изменилось")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear {
                if store.unreadChangesCount > 0 {
                    Task {
                        await store.runAction { try await store.bridge.markAllChangesRead() }
                    }
                }
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Закрыть") { dismiss() }
                }
                if !store.changeEvents.isEmpty {
                    ToolbarItemGroup(placement: .topBarTrailing) {
                        Button("Прочитано") {
                            Task {
                                await store.runAction { try await store.bridge.markAllChangesRead() }
                            }
                        }
                        Button(role: .destructive) {
                            Task {
                                await store.runAction { try await store.bridge.clearChangeEvents() }
                            }
                        } label: {
                            Image(systemName: "trash")
                        }
                        .accessibilityLabel("Очистить историю")
                    }
                }
            }
        }
    }
}
