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

                if !attachments.isEmpty {
                    attachmentsCard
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
        VStack(alignment: .leading, spacing: 12) {
            Text("Напишите, надиктуйте или приложите скриншот / файл — ИИ сам создаст или обновит предметы, подключит ссылки, добавит дедлайны и учтёт факты.")
                .font(.footnote)
                .foregroundStyle(.secondary)

            TextEditor(text: $rawText)
                .frame(minHeight: 130)
                .padding(8)
                .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(alignment: .topLeading) {
                    if rawText.isEmpty {
                        Text("Например: «Перенесли дедлайн по 3 лабе на пятницу, вот таблица https://...»")
                            .font(.subheadline)
                            .foregroundStyle(.tertiary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 16)
                            .allowsHitTesting(false)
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
                    Label(voice.isListening ? "Стоп" : "Голос", systemImage: voice.isListening ? "waveform" : "mic.fill")
                        .font(.subheadline.weight(.medium))
                        .symbolEffect(.pulse, isActive: voice.isListening)
                }
                .tint(voice.isListening ? .red : .accentColor)
                .omniSecondaryButtonStyle()

                PhotosPicker(selection: $photoItems, maxSelectionCount: 4, matching: .images) {
                    Label("Фото", systemImage: "photo")
                        .font(.subheadline.weight(.medium))
                }
                .omniSecondaryButtonStyle()

                Button {
                    showFileImporter = true
                } label: {
                    Label("Файл", systemImage: "paperclip")
                        .font(.subheadline.weight(.medium))
                }
                .omniSecondaryButtonStyle()

                Spacer()
            }

            Button {
                guard !isParsing && !isApplying else { return }
                isParsing = true
                if voice.isListening { voice.stop() }
                Task { await runParse() }
            } label: {
                HStack {
                    Spacer()
                    if isParsing {
                        ProgressView()
                            .tint(.white)
                    } else {
                        Label("Разобрать через ИИ", systemImage: "sparkles")
                            .fontWeight(.semibold)
                    }
                    Spacer()
                }
                .padding(.vertical, 4)
            }
            .omniProminentButtonStyle()
            .disabled((rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && attachments.isEmpty) || isParsing || isApplying)
        }
        .omniContentCard()
    }

    private var attachmentsCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Вложения (\(attachments.count)/4)")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
            ForEach(attachments, id: \.uriString) { att in
                HStack {
                    Image(systemName: att.isImage ? "photo.fill" : "doc.fill")
                        .foregroundStyle(Color.accentColor)
                    Text(att.displayName)
                        .font(.subheadline)
                        .lineLimit(1)
                    Spacer()
                    Button(role: .destructive) {
                        attachments.removeAll { $0.uriString == att.uriString }
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                }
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

            if parsed.proposals.isEmpty {
                Text("ИИ не нашёл конкретных действий — попробуйте уточнить формулировку.")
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
