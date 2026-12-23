import AppCore
import SwiftUI

@main
struct BlockworkApp: App {
    /// Au premier lancement : la langue de l'appareil.
    @AppStorage("langue") private var language = AppLanguage.matching(Locale.preferredLanguages)
    @State private var app: AppModel

    init() {
        // Avant tout le reste : les textes se construisent dans la langue en cours.
        let saved = UserDefaults.standard.string(forKey: "langue").flatMap(AppLanguage.init(rawValue:))
        AppLanguage.current = saved ?? .matching(Locale.preferredLanguages)
        _app = State(initialValue: AppModel())
    }

    var body: some Scene {
        WindowGroup {
            HomeView(language: Binding(get: { language }, set: {
                AppLanguage.current = $0
                language = $0
            }))
                // Tout l'écran est refait dans la nouvelle langue.
                .id(language)
                .environment(\.locale, language.locale)
                .environment(app)
                .preferredColorScheme(.dark)
        }
    }
}
