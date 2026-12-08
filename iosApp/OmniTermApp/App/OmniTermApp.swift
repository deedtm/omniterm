import SwiftUI
@preconcurrency import OmniTermShared

@main
struct OmniTermApp: App {

    @State private var store = AppStore()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootTabView()
                .environment(store)
                .task {
                    await store.onAppLaunch()
                }
                .onChange(of: scenePhase) { _, newPhase in
                    switch newPhase {
                    case .active:
                        store.bridge.onAppForegrounded()
                    case .background:
                        store.bridge.onAppBackgrounded()
                    default:
                        break
                    }
                }
        }
    }
}
