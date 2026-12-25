import SwiftUI
@preconcurrency import OmniTermShared

struct RootTabView: View {

    @Environment(AppStore.self) private var store
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase

    private var showFloatingInboxButton: Bool {
        store.hasLoadedProfile &&
            store.dashboard.profile.onboardingCompleted &&
            store.selectedTab != 3
    }

    var body: some View {
        @Bindable var bindableStore = store

        ZStack(alignment: .bottom) {
            if !store.hasLoadedProfile {
                ProgressView("Загрузка...")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Color(.systemGroupedBackground))
            } else if !store.dashboard.profile.onboardingCompleted {
                OnboardingView()
            } else {
                TabView(selection: $bindableStore.selectedTab) {
                    DashboardView(selectedTab: $bindableStore.selectedTab)
                        .tabItem {
                            Label("Сегодня", systemImage: "house.fill")
                        }
                        .tag(0)

                    WeekCalendarView()
                        .tabItem {
                            Label("Неделя", systemImage: "calendar")
                        }
                        .tag(1)

                    SubjectsView()
                        .tabItem {
                            Label("Курсы", systemImage: "books.vertical.fill")
                        }
                        .tag(2)

                    SettingsView()
                        .tabItem {
                            Label("Настройки", systemImage: "gearshape.fill")
                        }
                        .tag(3)
                }
            }

            if showFloatingInboxButton {
                HStack {
                    Spacer()
                    Button {
                        store.showInboxSheet = true
                    } label: {
                        Label("Вброс", systemImage: "sparkles")
                            .font(.subheadline.weight(.bold))
                            .padding(.horizontal, 18)
                            .padding(.vertical, 12)
                            .omniGlassCapsule(interactive: true)
                            .shadow(color: .black.opacity(0.14), radius: 10, y: 4)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Открыть Вброс")
                }
                .padding(.trailing, 18)
                .padding(.bottom, 64)
            }

            VStack(spacing: 8) {
                AiJobStatusBanner()
                if let toast = store.toastMessage {
                    HStack(spacing: 8) {
                        Image(systemName: store.toastIsError ? "exclamationmark.circle.fill" : "checkmark.circle.fill")
                            .foregroundStyle(store.toastIsError ? OmniCalmPalette.urgent : OmniCalmPalette.calm)
                        Text(toast)
                            .font(.subheadline.weight(.medium))
                            .lineLimit(2)
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .omniGlassCapsule(interactive: false)
                    .shadow(color: .black.opacity(0.12), radius: 10, y: 4)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .onTapGesture { store.toastMessage = nil }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, showFloatingInboxButton ? 118 : 64)
            .animation(.spring(duration: 0.3), value: store.toastMessage)
        }
        .sheet(isPresented: $bindableStore.showInboxSheet) {
            NavigationStack {
                InboxView()
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Закрыть") { store.showInboxSheet = false }
                        }
                    }
            }
        }
        .onOpenURL { url in
            store.handleDeepLink(url: url)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                store.consumePendingSharedInbox()
                Task { await store.refreshWidgetSnapshot() }
            }
        }
        .alert(
            "Доступно обновление",
            isPresented: $bindableStore.showUpdateAlert,
            presenting: store.availableUpdate
        ) { info in
            if let urlStr = info.apkDownloadUrl, let url = URL(string: urlStr) {
                Button("Скачать .ipa") { openURL(url) }
            }
            if let pageUrl = URL(string: info.releasePageUrl) {
                Button("Открыть GitHub") { openURL(pageUrl) }
            }
            Button("Позже", role: .cancel) {}
        } message: { info in
            Text("Версия v\(info.latestVersion) (у вас v\(info.currentVersion))\n\n\(info.releaseNotes.prefix(240))")
        }
    }
}

struct AiJobStatusBanner: View {
    @Environment(AppStore.self) private var store

    var body: some View {
        switch onEnum(of: store.aiJobState) {
        case .idle:
            EmptyView()
        case .running(let running):
            HStack(spacing: 10) {
                Image(systemName: "sparkles")
                    .foregroundStyle(Color.accentColor)
                    .symbolEffect(.pulse)
                VStack(alignment: .leading, spacing: 2) {
                    Text(running.label)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                    if !running.detail.isEmpty {
                        Text(running.detail)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                Button(role: .destructive) {
                    store.bridge.cancelActiveAiJob()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .omniGlassSurface(cornerRadius: 16, interactive: true)
        case .completed(let done):
            HStack(spacing: 10) {
                Image(systemName: "checkmark.circle.fill")
                    .foregroundStyle(OmniCalmPalette.calm)
                VStack(alignment: .leading, spacing: 2) {
                    Text(done.label)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                    Text(done.summary)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 8)
                Button {
                    store.bridge.dismissAiJobBanner()
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .omniGlassSurface(cornerRadius: 16, interactive: true)
        case .failed(let fail):
            HStack(spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(OmniCalmPalette.urgent)
                VStack(alignment: .leading, spacing: 2) {
                    Text(fail.label)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                    Text(fail.errorMessage)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                Spacer(minLength: 8)
                Button {
                    store.bridge.dismissAiJobBanner()
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .omniGlassSurface(cornerRadius: 16, interactive: true)
        }
    }
}
