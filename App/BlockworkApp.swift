import AppCore
import SwiftUI

@main
struct BlockworkApp: App {
    @State private var app = AppModel()

    var body: some Scene {
        WindowGroup {
            HomeView()
                .environment(app)
                .preferredColorScheme(.dark)
        }
    }
}
