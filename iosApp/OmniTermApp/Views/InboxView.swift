import PhotosUI
import SwiftUI
import UniformTypeIdentifiers
@preconcurrency import OmniTermShared

private let inboxAllowedTypes: [UTType] = [
    .pdf,
    .plainText,
    .html,
    .commaSeparatedText,
    UTType("org.openxmlformats.wordprocessingml.document") ?? .plainText,
    UTType("org.openxmlformats.spreadsheetml.sheet") ?? .commaSeparatedText,
    UTType("com.apple.ical.ics") ?? .plainText
]

struct InboxView: View {

    @Environment(AppStore.self) private var store
    @State private var voice = VoiceDictationService()

    @State private var rawText: String = ""
    @State private var baseTextBeforeDictation: String = ""
    @State private var attachments: [InboxAttachment] = []
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var showFileImporter: Bool = false

    @State private var isParsing: Bool = false
    @State private var parseResult: InboxParseResult? = nil
    @State private var selectedProposalIds: Set<String> = []
    @State private var isApplying: Bool = false

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                inputCard

                if let voiceError = voice.errorMessage {
                    Label(voiceError, systemImage: "mic.slash.fill")
                        .font(.caption)
                        .foregroundStyle(.red)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 4)
                }

                if let parsed = parseResult {
                    proposalsSection(parsed)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)
            .padding(.bottom, 88)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("Вброс")
        .onAppear {
            consumePendingFromStore()
        }
        .onChange(of: store.pendingInboxVersion) { _, _ in
            consumePendingFromStore()
        }
        .onDisappear {
            if voice.isListening { voice.stop() }
        }
        .fileImporter(
            isPresented: $showFileImporter,
            allowedContentTypes: inboxAllowedTypes,
            allowsMultipleSelection: true
        ) { result in
            switch result {
            case .success(let urls):
                for url in urls.prefix(max(0, 4 - attachments.count)) {
                    if let imported = store.copyImportedFileToSandbox(url: url) {
                        let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType ?? "application/octet-stream"
                        attachments.append(
                            InboxAttachment(
                                uriString: imported.uriString,
                                displayName: imported.displayName,
                                mimeType: mime
                            )
                        )
                    }
                }
            case .failure(let error):
                store.showToast("Ошибка выбора файла: \(error.localizedDescription)", isError: true)
            }
        }
        .onChange(of: photoItems) { _, newItems in
            Task {
                for item in newItems {
                    if attachments.count >= 4 { break }
                    if let data = try? await item.loadTransferable(type: Data.self),
                       let uri = store.saveTempImageData(data) {
                        attachments.append(
                            InboxAttachment(
                                uriString: uri,
                                displayName: "Скриншот_\(attachments.count + 1).jpg",
                                mimeType: "image/jpeg"
                            )
                        )
                    }
                }
                photoItems = []
            }
        }
    }

    private func consumePendingFromStore() {
        guard !store.pendingInboxText.isEmpty || !store.pendingInboxAttachments.isEmpty else { return }
        if !store.pendingInboxText.isEmpty {
            rawText = store.pendingInboxText
            store.pendingInboxText = ""
        }
        if !store.pendingInboxAttachments.isEmpty {
            attachments = store.pendingInboxAttachments
            store.pendingInboxAttachments = []
        }
    }

    private var inputCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            TextEditor(text: $rawText)
                .frame(minHeight: 120)
                .padding(8)
                .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(alignment: .topLeading) {
                    if rawText.isEmpty {
                        Text("Текст, ссылка, дедлайн или фото...")
                            .font(.subheadline)
                            .foregroundStyle(.tertiary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 16)
                            .allowsHitTesting(false)
                    }
                }

            if !attachments.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(attachments, id: \.uriString) { att in
                            HStack(spacing: 4) {
                                Image(systemName: att.isImage ? "photo" : "paperclip")
                                    .font(.caption2)
                                Text(att.displayName)
                                    .font(.caption)
                                    .lineLimit(1)
                                Button {
                                    attachments.removeAll { $0.uriString == att.uriString }
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.caption2.weight(.bold))
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(Color(.tertiarySystemFill), in: Capsule())
                        }
                    }
                }
            }

            HStack(spacing: 10) {
                Button {
                    if !voice.isListening {
                        baseTextBeforeDictation = rawText
                    }
                    voice.toggle { partial in
                        let prefix = baseTextBeforeDictation.trimmingCharacters(in: .whitespacesAndNewlines)
                        rawText = prefix.isEmpty ? partial : "\(prefix) \(partial)"
                    }
                } label: {
                    Image(systemName: voice.isListening ? "stop.fill" : "mic.fill")
                        .font(.subheadline.weight(.medium))
                        .symbolEffect(.pulse, isActive: voice.isListening)
                        .frame(width: 36, height: 36)
                        .background(voice.isListening ? Color.red.opacity(0.18) : Color(.tertiarySystemFill), in: Circle())
                        .foregroundStyle(voice.isListening ? .red : .primary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(voice.isListening ? "Стоп" : "Голос")

                PhotosPicker(selection: $photoItems, maxSelectionCount: 4, matching: .images) {
                    Image(systemName: "photo")
                        .font(.subheadline.weight(.medium))
                        .frame(width: 36, height: 36)
                        .background(Color(.tertiarySystemFill), in: Circle())
                        .foregroundStyle(.primary)
                }
                .accessibilityLabel("Фото")

                Button {
                    showFileImporter = true
                } label: {
                    Image(systemName: "paperclip")
                        .font(.subheadline.weight(.medium))
                        .frame(width: 36, height: 36)
                        .background(Color(.tertiarySystemFill), in: Circle())
                        .foregroundStyle(.primary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Файл")

                Spacer()

                Button {
                    guard !isParsing && !isApplying else { return }
                    isParsing = true
                    if voice.isListening { voice.stop() }
                    Task { await runParse() }
                } label: {
                    if isParsing {
                        ProgressView().tint(.white)
                            .padding(.horizontal, 12)
                    } else {
                        Label("Вброс", systemImage: "sparkles")
                            .font(.subheadline.weight(.semibold))
                    }
                }
                .omniProminentButtonStyle()
                .disabled((rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && attachments.isEmpty) || isParsing || isApplying)
            }
        }
        .omniContentCard()
    }

    private func proposalsSection(_ parsed: InboxParseResult) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if !parsed.summary.isEmpty {
                Text(parsed.summary)
                    .font(.subheadline)
                    .foregroundStyle(.primary)
            }

            if !parsed.oneOffSheets.isEmpty {
                ForEach(Array(parsed.oneOffSheets.enumerated()), id: \.offset) { _, sheet in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(sheet.tabName.isEmpty ? "Таблица" : "Таблица: \(sheet.tabName)")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(Color.accentColor)
                        if !sheet.compactSummary.isEmpty {
                            Text(sheet.compactSummary)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }

            if parsed.proposals.isEmpty {
                Text("Конкретных обновлений не найдено — уточни формулировку.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            } else {
                ForEach(parsed.proposals, id: \.id) { proposal in
                    let isSelected = selectedProposalIds.contains(proposal.id)
                    HStack(alignment: .top, spacing: 10) {
                        Button {
                            if isSelected {
                                selectedProposalIds.remove(proposal.id)
                            } else {
                                selectedProposalIds.insert(proposal.id)
                            }
                        } label: {
                            Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(isSelected ? Color.accentColor : .secondary)
                        }
                        .buttonStyle(.plain)

                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(proposal.type.labelRu)
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(Color.accentColor)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(Color.accentColor.opacity(0.12), in: Capsule())
                                if !proposal.subjectName.isEmpty {
                                    Text(proposal.subjectName)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(.secondary)
                                }
                            }
                            Text(proposal.title)
                                .font(.subheadline.weight(.medium))
                            if !proposal.detail.isEmpty {
                                Text(proposal.detail)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Spacer()
                    }
                    .padding(.vertical, 4)
                    Divider()
                }

                Button {
                    guard !isApplying && !isParsing else { return }
                    isApplying = true
                    Task { await applySelected(from: parsed) }
                } label: {
                    HStack {
                        Spacer()
                        if isApplying {
                            ProgressView()
                        } else {
                            Label("Применить выбранные (\(selectedProposalIds.count))", systemImage: "checkmark.circle.fill")
                                .fontWeight(.semibold)
                        }
                        Spacer()
                    }
                    .padding(.vertical, 4)
                }
                .omniProminentButtonStyle()
                .disabled(selectedProposalIds.isEmpty || isApplying || isParsing)
            }
        }
        .omniContentCard()
    }

    private func runParse() async {
        defer { isParsing = false }
        do {
            let outcome = try await store.bridge.parseInbox(rawText: rawText, attachments: attachments)
            if outcome.ok, let result = outcome.result {
                parseResult = result
                selectedProposalIds = Set(result.proposals.filter { $0.selected }.map { $0.id })
            } else {
                store.showToast(outcome.errorMessage.isEmpty ? "Не удалось разобрать сообщение" : outcome.errorMessage, isError: true)
            }
        } catch is CancellationError {
            return
        } catch {
            store.showToast("Ошибка разбора: \(error.localizedDescription)", isError: true)
        }
    }

    private func applySelected(from parsed: InboxParseResult) async {
        defer { isApplying = false }
        let chosen = parsed.proposals.filter { selectedProposalIds.contains($0.id) }
        let res = await store.runAction { try await store.bridge.applyInboxProposals(proposals: chosen) }
        if res.ok {
            rawText = ""
            attachments = []
            parseResult = nil
            selectedProposalIds = []
        }
    }
}
