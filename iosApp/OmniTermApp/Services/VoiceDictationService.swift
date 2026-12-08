import AVFoundation
import Foundation
import Observation
import Speech

private final class SendableRecognitionRequest: @unchecked Sendable {
    let raw: SFSpeechAudioBufferRecognitionRequest
    init(_ raw: SFSpeechAudioBufferRecognitionRequest) { self.raw = raw }
}

/// Native Apple SFSpeechRecognizer continuous voice dictation (ru-RU) for «Вброс».
@MainActor
@Observable
final class VoiceDictationService {

    var isListening: Bool = false
    var liveTranscript: String = ""
    var errorMessage: String? = nil

    private let speechRecognizer = SFSpeechRecognizer(locale: Locale(identifier: "ru-RU"))
    private let audioEngine = AVAudioEngine()
    private var recognitionRequest: SFSpeechAudioBufferRecognitionRequest?
    private var recognitionTask: SFSpeechRecognitionTask?

    func toggle(onTranscriptUpdate: @escaping @MainActor (String) -> Void) {
        if isListening {
            stop()
        } else {
            Task { await start(onTranscriptUpdate: onTranscriptUpdate) }
        }
    }

    func start(onTranscriptUpdate: @escaping @MainActor (String) -> Void) async {
        errorMessage = nil

        let speechAllowed = await Self.requestSpeechAuthorization()
        guard speechAllowed else {
            errorMessage = "Разрешите распознавание речи в Настройках iOS"
            return
        }

        let micAllowed = await AVAudioApplication.requestRecordPermission()
        guard micAllowed else {
            errorMessage = "Разрешите доступ к микрофону в Настройках iOS"
            return
        }

        guard let recognizer = speechRecognizer, recognizer.isAvailable else {
            errorMessage = "Распознавание речи временно недоступно"
            return
        }

        if isListening {
            stop()
        }

        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.record, mode: .measurement, options: .duckOthers)
            try session.setActive(true, options: .notifyOthersOnDeactivation)

            let inputNode = audioEngine.inputNode
            let recordingFormat = inputNode.outputFormat(forBus: 0)
            guard recordingFormat.sampleRate > 0 && recordingFormat.channelCount > 0 else {
                errorMessage = "Аудиовход недоступен на этом устройстве"
                return
            }

            let request = SFSpeechAudioBufferRecognitionRequest()
            request.shouldReportPartialResults = true
            request.addsPunctuation = true
            self.recognitionRequest = request

            let sendableReq = SendableRecognitionRequest(request)
            Self.installAudioTap(on: inputNode, format: recordingFormat, request: sendableReq)

            audioEngine.prepare()
            try audioEngine.start()
            isListening = true
            liveTranscript = ""

            recognitionTask = Self.startRecognitionTask(
                recognizer: recognizer,
                request: request,
                onUpdate: { [weak self] text in
                    Task { @MainActor [weak self] in
                        guard let self else { return }
                        self.liveTranscript = text
                        onTranscriptUpdate(text)
                    }
                },
                onDone: { [weak self] in
                    Task { @MainActor [weak self] in
                        self?.stop()
                    }
                }
            )
        } catch {
            errorMessage = "Ошибка микрофона: \(error.localizedDescription)"
            stop()
        }
    }

    func stop() {
        let wasListening = isListening
        if audioEngine.isRunning {
            audioEngine.stop()
        }
        audioEngine.inputNode.removeTap(onBus: 0)
        recognitionRequest?.endAudio()
        recognitionRequest = nil
        recognitionTask?.finish()
        recognitionTask = nil
        isListening = false
        if wasListening {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }

    nonisolated private static func installAudioTap(
        on inputNode: AVAudioInputNode,
        format: AVAudioFormat,
        request: SendableRecognitionRequest
    ) {
        inputNode.removeTap(onBus: 0)
        inputNode.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
            request.raw.append(buffer)
        }
    }

    nonisolated private static func startRecognitionTask(
        recognizer: SFSpeechRecognizer,
        request: SFSpeechAudioBufferRecognitionRequest,
        onUpdate: @escaping @Sendable (String) -> Void,
        onDone: @escaping @Sendable () -> Void
    ) -> SFSpeechRecognitionTask {
        recognizer.recognitionTask(with: request) { result, error in
            if let result {
                onUpdate(result.bestTranscription.formattedString)
            }
            if error != nil || (result?.isFinal == true) {
                onDone()
            }
        }
    }

    nonisolated private static func requestSpeechAuthorization() async -> Bool {
        await withCheckedContinuation { continuation in
            SFSpeechRecognizer.requestAuthorization { status in
                continuation.resume(returning: status == .authorized)
            }
        }
    }
}
