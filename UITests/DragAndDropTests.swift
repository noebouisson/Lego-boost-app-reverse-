import XCTest

/// Glisse des blocs avec le doigt dans l'app installée sur un iPad simulé.
final class DragAndDropTests: XCTestCase {
    private let app = XCUIApplication(bundleIdentifier: "com.example.blockwork")

    @MainActor
    func testBlockDropsIntoEmptyLoop() {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .landscapeLeft
        app.launchArguments = ["-ongletAccueil", "Mes projets", "-langage", "Blocs", "-langue", "fr"]
        app.launch()
        app.staticTexts["Nouveau projet"].firstMatch.tap()

        let trigger = onCanvas("au démarrage")
        app.buttons["Contrôle"].firstMatch.tap()
        dragFromPalette("répéter", toRightOf: trigger, by: 50)

        let end = onCanvas("fois")
        dragFromPalette("attendre", toRightOf: end, by: 60)
        let dropped = onCanvas("attendre")
        add(XCTAttachment(screenshot: app.screenshot()))

        // Dans la boucle, le bloc suit « fois » de près ; posé après elle, il serait au-delà de la case vide.
        let gap = dropped.minX - end.maxX
        XCTAssertGreaterThan(gap, 0)
        XCTAssertLessThan(gap, 60, "Le bloc est tombé après la boucle, pas dedans")
        XCTAssertEqual(dropped.midY, end.midY, accuracy: 10)
    }

    /// Cadre d'un texte de bloc sur le plan de travail, et non dans la palette du bas.
    @MainActor
    private func onCanvas(_ text: String) -> CGRect {
        let limit = Date().addingTimeInterval(10)
        while Date() < limit {
            if let frame = frames(text).first(where: { $0.midY < app.frame.height * 0.75 }) { return frame }
            usleep(300_000)
        }
        XCTFail("« \(text) » absent du plan de travail")
        return .zero
    }

    @MainActor
    private func dragFromPalette(_ text: String, toRightOf target: CGRect, by distance: CGFloat) {
        guard let start = frames(text).first(where: { $0.midY > app.frame.height * 0.75 }) else {
            return XCTFail("« \(text) » absent de la palette")
        }
        point(start.midX, start.midY).press(forDuration: 0.1, thenDragTo: point(target.maxX + distance, target.midY),
                                             withVelocity: .slow, thenHoldForDuration: 0.5)
    }

    @MainActor
    private func frames(_ text: String) -> [CGRect] {
        app.staticTexts.matching(NSPredicate(format: "label == %@", text)).allElementsBoundByIndex.map(\.frame)
    }

    @MainActor
    private func point(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x, dy: y))
    }
}
