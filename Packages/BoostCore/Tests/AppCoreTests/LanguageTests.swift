import AppCore
import BlockEngine
import PythonEngine
import XCTest

final class LanguageTests: XCTestCase {

    override func tearDown() { AppLanguage.current = .french }

    private func inEnglish<T>(_ body: () -> T) -> T {
        AppLanguage.current = .english
        defer { AppLanguage.current = .french }
        return body()
    }

    /// Tous les textes des blocs et des niveaux, dans la langue en cours.
    private func texts() -> [String] {
        var result = BlockCategory.allCases.map(\.title)
        for opcode in Opcode.allCases {
            let spec = BlockCatalog.spec(for: opcode)
            result += [spec.name] + spec.branchLabels
            for case .text(let text) in spec.layout { result.append(text) }
            for input in spec.inputs {
                if case .option(let options, _) = input.kind { result += options.map(\.label) }
            }
        }
        for track in [AdventureTrack.blocks, .python] {
            result += track.worlds.map(\.title)
            for level in track.levels { result += [level.title, level.mission, level.hint, level.starterCode] }
        }
        for snippet in CodeSnippet.all { result += [snippet.label, snippet.code] }
        return result
    }

    func testDeviceLanguageDecidesAtFirstLaunch() {
        XCTAssertEqual(AppLanguage.matching(["fr-CA", "en-US"]), .french)
        XCTAssertEqual(AppLanguage.matching(["en-US", "fr-FR"]), .english)
        XCTAssertEqual(AppLanguage.matching(["de-DE"]), .english)
        XCTAssertEqual(AppLanguage.matching([]), .english)
    }

    func testNothingStaysInFrench() {
        let french = texts()
        let english = inEnglish(texts)
        XCTAssertEqual(french.count, english.count)
        let pattern = #"[àâçéèêëîïôûùœÀÉÈÊ«»]|\b(le|la|les|une|des|avec|pour|dans|puis|est|robot\.(avance|recule|tourne|son|lumiere))\b"#
        func isFrench(_ text: String) -> Bool { text.range(of: pattern, options: .regularExpression) != nil }
        for (before, after) in zip(french, english) {
            XCTAssertFalse(isFrench(after), after)
            if isFrench(before) { XCTAssertNotEqual(before, after) }
        }
        XCTAssertEqual(texts(), french)
    }

    /// Seuls les textes changent : mêmes objectifs, mêmes blocs, mêmes étoiles.
    func testLevelsAreTheSameInBothLanguages() {
        func bare(_ track: AdventureTrack) -> [AdventureLevel] {
            track.levels.map { level in
                var level = level
                level.title = ""
                level.mission = ""
                level.hint = ""
                level.starterCode = ""
                return level
            }
        }
        for track in [AdventureTrack.blocks, .python] {
            XCTAssertEqual(bare(track), inEnglish { bare(track) })
        }
    }

    func testPlurals() {
        XCTAssertEqual((0...2).map { plural($0, "bloc") }, ["0 bloc", "1 bloc", "2 blocs"])
        XCTAssertEqual(inEnglish { (0...2).map { plural($0, "block") } }, ["0 blocks", "1 block", "2 blocks"])
    }
}
