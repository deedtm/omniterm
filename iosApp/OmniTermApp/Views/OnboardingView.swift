import SwiftUI
@preconcurrency import OmniTermShared

struct OnboardingView: View {

    @Environment(AppStore.self) private var store

    @State private var fullName: String = ""
    @State private var groupCode: String = ""
    @State private var selectedProvider: ProviderType = .deepseek
    @State private var apiKey: String = ""
    @State private var customBaseUrl: String = ""
    @State private var modelId: String = "deepseek-flash"
    @State private var isSaving: Bool = false

    private let cloudProviders: [ProviderType] = [.deepseek, .customOpenai]

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 12) {
                            Image(systemName: "graduationcap.fill")
                                .font(.title)
                                .foregroundStyle(Color.accentColor)
                                .padding(10)
                                .background(Color.accentColor.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Добро пожаловать в OmniTerm")
                                    .font(.headline)
                                Text("Умный помощник для учёбы, таблиц оценок и дедлайнов")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    .padding(.vertical, 4)
                }

                Section("Профиль студента") {
                    TextField("ФИО (как в ведомостях)", text: $fullName)
                        .textContentType(.name)
                    TextField("Группа (например, ГР-101)", text: $groupCode)
                        .textInputAutocapitalization(.characters)
                }

                Section {
                    Picker("Провайдер ИИ", selection: $selectedProvider) {
                        ForEach(cloudProviders, id: \.self) { provider in
                            Text(provider.displayName).tag(provider)
                        }
                    }
                    .onChange(of: selectedProvider) { _, newValue in
                        if newValue == .deepseek {
                            modelId = "deepseek-flash"
                        } else if modelId == "deepseek-flash" {
                            modelId = ""
                        }
                    }

                    if selectedProvider == .customOpenai {
                        TextField("Base URL (https://.../v1)", text: $customBaseUrl)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }

                    SecureField("API-ключ (хранится в iOS Keychain)", text: $apiKey)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()

                    TextField("Модель", text: $modelId)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                } header: {
                    Text("Настройка ИИ")
                } footer: {
                    Text("API-ключ можно ввести позже в «Настройках». Ключи шифруются в аппаратном Apple Keychain.")
                }

                Section {
                    Button {
                        Task { await finishOnboarding() }
                    } label: {
                        HStack {
                            Spacer()
                            if isSaving {
                                ProgressView()
                            } else {
                                Text("Начать работу")
                                    .fontWeight(.semibold)
                            }
                            Spacer()
                        }
                    }
                    .disabled(isSaving)
                }
            }
            .navigationTitle("Настройка")
        }
    }

    private func finishOnboarding() async {
        isSaving = true
        defer { isSaving = false }
        await store.runAction {
            try await store.bridge.completeOnboarding(
                fullName: fullName,
                groupCode: groupCode,
                provider: selectedProvider,
                apiKey: apiKey,
                customBaseUrl: customBaseUrl,
                modelId: modelId
            )
        }
    }
}
