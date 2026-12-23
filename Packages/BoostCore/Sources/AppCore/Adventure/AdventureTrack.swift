/// Aventure en blocs ou en Python : chacune a sa carte et ses étoiles.
public enum AdventureTrack: String, Sendable {
    case blocks
    case python

    public var worlds: [AdventureWorld] {
        self == .blocks ? AdventureCatalog.worlds : PythonCatalog.worlds
    }

    public var levels: [AdventureLevel] {
        self == .blocks ? AdventureCatalog.levels : PythonCatalog.levels
    }

    /// Unité de taille d'un programme.
    public var sizeUnit: String { self == .blocks ? tr("bloc", "block") : tr("ligne", "line") }

    var folderName: String { self == .blocks ? "Aventures" : "Aventures Python" }

    public func level(after level: AdventureLevel) -> AdventureLevel? {
        levels.first { $0.id == level.id + 1 }
    }

    /// Premier niveau ouvert et pas encore réussi, ou le dernier si tout est fini.
    public func currentLevel(_ progress: AdventureProgress) -> AdventureLevel {
        levels.first { progress.stars(for: $0) == 0 } ?? levels[levels.count - 1]
    }
}
