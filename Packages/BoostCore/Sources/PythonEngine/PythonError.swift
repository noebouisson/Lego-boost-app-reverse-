import Foundation
import Localization

/// Erreur de lecture ou d'exécution, avec un message pour débutants.
public struct PythonError: Error, Equatable, LocalizedError, Sendable {
    /// Ligne à partir de 1, nil si inconnue.
    public var line: Int?
    public var message: String

    init(_ message: String, line: Int? = nil) {
        self.line = line
        self.message = message
    }

    public var errorDescription: String? {
        line.map { tr("Ligne \($0) : \(message)", "Line \($0): \(message)") } ?? message
    }
}

enum Suggestion {
    /// Texte en minuscules, sans accent.
    static func fold(_ text: String) -> String {
        text.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "fr_FR"))
    }

    /// « Tu voulais dire … ? » si un nom connu ressemble, sinon une chaîne vide.
    static func hint(for word: String, among candidates: [String]) -> String {
        let target = Array(fold(word))
        let limit = target.count <= 3 ? 1 : 2
        let best = candidates
            .map { ($0, distance(target, Array(fold($0)))) }
            .min { ($0.1, $0.0) < ($1.1, $1.0) }
        guard let best, best.1 <= limit else { return "" }
        return tr(" Tu voulais dire « \(best.0) » ?", " Did you mean “\(best.0)”?")
    }

    /// Distance d'édition entre deux mots.
    private static func distance(_ a: [Character], _ b: [Character]) -> Int {
        var row = Array(0...b.count)
        for (i, x) in a.enumerated() {
            var diagonal = row[0]
            row[0] = i + 1
            for (j, y) in b.enumerated() {
                let above = row[j + 1]
                row[j + 1] = min(above + 1, row[j] + 1, diagonal + (x == y ? 0 : 1))
                diagonal = above
            }
        }
        return row[b.count]
    }
}
