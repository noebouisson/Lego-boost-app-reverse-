import Foundation

/// Langue de l'app. Chaque texte est écrit dans les deux langues, à l'endroit où il sert.
public enum AppLanguage: String, CaseIterable, Sendable {
    case french = "fr"
    case english = "en"

    /// Nom de la langue, dans cette langue.
    public var title: String { self == .french ? "Français" : "English" }

    public var locale: Locale { Locale(identifier: rawValue) }

    /// Français si l'appareil est en français, sinon anglais.
    public static func matching(_ preferred: [String]) -> AppLanguage {
        preferred.first?.lowercased().hasPrefix("fr") == true ? .french : .english
    }

    private static let box = Box()

    /// Langue en cours, lisible depuis n'importe quel fil d'exécution.
    public static var current: AppLanguage {
        get { box.lock.withLock { box.language } }
        set { box.lock.withLock { box.language = newValue } }
    }

    private final class Box: @unchecked Sendable {
        let lock = NSLock()
        var language = AppLanguage.french
    }
}

/// Texte dans la langue en cours.
public func tr(_ french: @autoclosure () -> String, _ english: @autoclosure () -> String) -> String {
    AppLanguage.current == .french ? french() : english()
}

/// « 1 bloc », « 2 blocs ».
public func plural(_ count: Int, _ word: String) -> String {
    // En anglais, zéro prend aussi un « s ».
    let isPlural = AppLanguage.current == .french ? count > 1 : count != 1
    return "\(count) \(word)\(isPlural ? "s" : "")"
}

/// Valeur construite une seule fois par langue : catalogues de blocs, de niveaux…
public final class PerLanguage<Value>: @unchecked Sendable {
    private let build: () -> Value
    private let lock = NSLock()
    private var built: [AppLanguage: Value] = [:]

    public init(_ build: @escaping () -> Value) { self.build = build }

    public var value: Value {
        let language = AppLanguage.current
        if let value = lock.withLock({ built[language] }) { return value }
        let value = build()
        // Si la langue a changé pendant la construction, les textes peuvent être mélangés : on ne garde rien.
        if AppLanguage.current == language { lock.withLock { built[language] = value } }
        return value
    }
}
