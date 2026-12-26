import SwiftUI

@main
struct HisaabKitaabApp: App {
    @StateObject private var store = LedgerStore()

    var body: some Scene {
        WindowGroup {
            HomeView()
                .environmentObject(store)
        }
    }
}
