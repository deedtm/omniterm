import UIKit
import UniformTypeIdentifiers

private struct SendableProviderBox: @unchecked Sendable {
    let provider: NSItemProvider
}

/// Pure-Swift Share Extension: writes shared text/URL/image/PDF into the App Group container
/// and opens `omniterm://inbox`. ZERO dependency on OmniTermShared.xcframework.
@MainActor
final class ShareViewController: UIViewController {

    private var didStart = false
    private static let maxAttachments = 4

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard !didStart else { return }
        didStart = true
        Task { await handleSharedItems() }
    }

    private func handleSharedItems() async {
        let items = extensionContext?.inputItems as? [NSExtensionItem] ?? []
        var textParts: [String] = []
        var attachments: [SharedInboxAttachmentRecord] = []

        for item in items {
            if let attrText = item.attributedContentText?.string.trimmingCharacters(in: .whitespacesAndNewlines),
               !attrText.isEmpty {
                textParts.append(attrText)
            }
            guard let providers = item.attachments else { continue }
            for provider in providers {
                let box = SendableProviderBox(provider: provider)
                if provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
                    if attachments.count < Self.maxAttachments,
                       let rec = await Self.loadFileOrData(box, type: .image, defaultName: "shared_image.jpg", defaultMime: "image/jpeg") {
                        attachments.append(rec)
                    }
                } else if provider.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) {
                    if attachments.count < Self.maxAttachments,
                       let rec = await Self.loadFileURL(box) {
                        attachments.append(rec)
                    }
                } else if provider.hasItemConformingToTypeIdentifier(UTType.pdf.identifier) {
                    if attachments.count < Self.maxAttachments,
                       let rec = await Self.loadFileOrData(box, type: .pdf, defaultName: "document.pdf", defaultMime: "application/pdf") {
                        attachments.append(rec)
                    }
                } else if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier) {
                    if let url = await Self.loadURL(box) {
                        textParts.append(url.absoluteString)
                    }
                } else if provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
                    if let str = await Self.loadText(box), !str.isEmpty {
                        textParts.append(str)
                    }
                }
            }
        }

        let combined = textParts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        if !combined.isEmpty || !attachments.isEmpty {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            SharedInboxPayloadBridge.savePayload(
                SharedInboxPayload(text: combined, attachments: attachments, createdAtEpochMs: nowMs)
            )
            openHostAppInboxAndComplete()
            return
        }

        extensionContext?.completeRequest(returningItems: [], completionHandler: nil)
    }

    private func openHostAppInboxAndComplete() {
        guard let url = URL(string: "\(AppGroupLocator.urlSchemeBase)://inbox") else {
            extensionContext?.completeRequest(returningItems: [], completionHandler: nil)
            return
        }
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication {
                application.open(url, options: [:]) { [weak self] _ in
                    Task { @MainActor in
                        self?.extensionContext?.completeRequest(returningItems: [], completionHandler: nil)
                    }
                }
                return
            }
            responder = current.next
        }
        extensionContext?.completeRequest(returningItems: [], completionHandler: nil)
    }

    nonisolated private static func loadText(_ box: SendableProviderBox) async -> String? {
        await withCheckedContinuation { continuation in
            box.provider.loadItem(forTypeIdentifier: UTType.plainText.identifier, options: nil) { item, _ in
                continuation.resume(returning: (item as? String)?.trimmingCharacters(in: .whitespacesAndNewlines))
            }
        }
    }

    nonisolated private static func loadURL(_ box: SendableProviderBox) async -> URL? {
        await withCheckedContinuation { continuation in
            box.provider.loadItem(forTypeIdentifier: UTType.url.identifier, options: nil) { item, _ in
                continuation.resume(returning: item as? URL)
            }
        }
    }

    nonisolated private static func loadFileURL(_ box: SendableProviderBox) async -> SharedInboxAttachmentRecord? {
        await withCheckedContinuation { continuation in
            box.provider.loadItem(forTypeIdentifier: UTType.fileURL.identifier, options: nil) { item, _ in
                guard let url = item as? URL else {
                    continuation.resume(returning: nil)
                    return
                }
                let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType ?? "application/octet-stream"
                let rec = SharedInboxPayloadBridge.copyFileIntoSharedInbox(
                    sourceURL: url,
                    preferredName: url.lastPathComponent,
                    mimeType: mime
                )
                continuation.resume(returning: rec)
            }
        }
    }

    nonisolated private static func loadFileOrData(
        _ box: SendableProviderBox,
        type: UTType,
        defaultName: String,
        defaultMime: String
    ) async -> SharedInboxAttachmentRecord? {
        let fromFile: SharedInboxAttachmentRecord? = await withCheckedContinuation { continuation in
            box.provider.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, _ in
                guard let url else {
                    continuation.resume(returning: nil)
                    return
                }
                let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType ?? defaultMime
                let name = url.lastPathComponent.isEmpty ? defaultName : url.lastPathComponent
                let rec = SharedInboxPayloadBridge.copyFileIntoSharedInbox(
                    sourceURL: url,
                    preferredName: name,
                    mimeType: mime
                )
                continuation.resume(returning: rec)
            }
        }
        if let fromFile { return fromFile }
        return await withCheckedContinuation { continuation in
            box.provider.loadDataRepresentation(forTypeIdentifier: type.identifier) { data, _ in
                guard let data else {
                    continuation.resume(returning: nil)
                    return
                }
                let rec = SharedInboxPayloadBridge.saveDataIntoSharedInbox(
                    data: data,
                    fileName: defaultName,
                    mimeType: type.preferredMIMEType ?? defaultMime
                )
                continuation.resume(returning: rec)
            }
        }
    }
}
