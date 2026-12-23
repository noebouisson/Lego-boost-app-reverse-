import XCTest

/// Change la langue avec le bouton de l'accueil.
final class LanguageTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.example.blockwork")

    @MainActor
    func testLanguageButtonChangesTheWholeApp() {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .landscapeLeft
        app.launchArguments = ["-ongletAccueil", "Mes projets", "-langage", "Blocs"]
        app.launch()

        app.buttons["Français"].firstMatch.tap()
        expect("Nouveau projet")
        app.buttons["English"].firstMatch.tap()
        expect("New project")

        // Le choix est gardé au lancement suivant.
        app.terminate()
        app.launch()
        expect("New project")
        app.staticTexts["New project"].firstMatch.tap()
        expect("when started")
    }

    @MainActor
    private func expect(_ text: String) {
        XCTAssertTrue(app.staticTexts[text].firstMatch.waitForExistence(timeout: 15), "« \(text) » absent")
    }
}
