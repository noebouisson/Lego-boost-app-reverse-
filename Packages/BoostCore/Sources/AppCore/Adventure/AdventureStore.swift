import BlockEngine
import Foundation

/// Étoiles gagnées, par numéro de niveau.
public struct AdventureProgress: Codable, Equatable, Sendable {
    public private(set) var stars: [Int: Int] = [:]

    public init() {}

    public var totalStars: Int { stars.values.reduce(0, +) }

    public func stars(for level: AdventureLevel) -> Int { stars[level.id] ?? 0 }

    /// Le premier niveau est ouvert ; les autres le sont dès que le précédent est réussi.
    public func isUnlocked(_ level: AdventureLevel) -> Bool {
        level.id == 1 || (stars[level.id - 1] ?? 0) > 0
    }

    /// Garde la meilleure note.
    public mutating func record(_ count: Int, for level: AdventureLevel) {
        stars[level.id] = max(stars(for: level), min(3, count))
    }
}

/// Sauvegarde d'une aventure : progression et programme de chaque niveau.
public final class AdventureStore: @unchecked Sendable {
    public let track: AdventureTrack
    /// Programmes en blocs.
    public let programs: ProjectStore
    /// Programmes Python.
    public let codes: DocumentStore<PythonProject>
    private let progressURL: URL

    public init(track: AdventureTrack, directory: URL) {
        self.track = track
        let folder = directory.appendingPathComponent("Programmes", isDirectory: true)
        programs = ProjectStore(directory: folder)
        codes = DocumentStore(directory: folder)
        progressURL = directory.appendingPathComponent("progression.json")
    }

    /// Aventure rangée dans les documents de l'app.
    public convenience init(track: AdventureTrack) {
        self.init(track: track, directory: ProjectStore.defaultDirectory().deletingLastPathComponent()
            .appendingPathComponent(track.folderName, isDirectory: true))
    }

    public func loadProgress() -> AdventureProgress {
        guard let data = try? Data(contentsOf: progressURL) else { return AdventureProgress() }
        return (try? JSONDecoder().decode(AdventureProgress.self, from: data)) ?? AdventureProgress()
    }

    public func save(_ progress: AdventureProgress) throws {
        try JSONEncoder().encode(progress).write(to: progressURL, options: .atomic)
    }

    /// Programme en cours pour ce niveau en blocs, ou un programme de départ.
    public func program(for level: AdventureLevel) -> Project {
        let id = Self.programID(for: level)
        if let saved = programs.load(id) { return saved }
        let trigger = level.blocks.first { BlockCatalog.spec(for: $0).shape == .trigger } ?? .whenStarted
        return Project(id: id, name: level.title, scripts: [
            Script(x: 80, y: 160, blocks: [BlockCatalog.makeBlock(trigger)]),
        ])
    }

    /// Code en cours pour ce niveau Python, ou le texte de départ.
    public func code(for level: AdventureLevel) -> PythonProject {
        let id = Self.programID(for: level)
        return codes.load(id) ?? PythonProject(id: id, name: level.title, code: level.starterCode)
    }

    /// Identifiant fixe, pour retrouver le programme d'un niveau.
    static func programID(for level: AdventureLevel) -> UUID {
        let n = UInt16(level.id)
        return UUID(uuid: (0xAD, 0x7E, 0, 0, 0, 0, 0x40, 0, 0x80, 0, 0, 0, 0, 0, UInt8(n >> 8), UInt8(n & 0xFF)))
    }
}
