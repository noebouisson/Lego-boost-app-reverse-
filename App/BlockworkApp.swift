import AppCore
import SwiftUI

@main
struct BlockworkApp: App {
    @State private var app = AppModel()
    private let store = ProjectStore(directory: ProjectStore.defaultDirectory())
    private let adventures = AdventureStore(directory: AdventureStore.defaultDirectory())

    var body: some Scene {
        WindowGroup {
            HomeView(store: store, adventures: adventures)
                .environment(app)
                .preferredColorScheme(.dark)
        }
    }
}
