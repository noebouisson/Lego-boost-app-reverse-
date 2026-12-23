import BlockEngine
import Foundation
import Localization

/// Document créé par l'utilisateur et rangé dans un fichier à son identifiant.
public protocol StoredDocument: Codable, Identifiable, Equatable, Sendable where ID == UUID {
    var id: UUID { get set }
    var name: String { get set }
    var modifiedAt: Date { get set }
    /// Dossier par défaut, dans les documents de l'app.
    static var folderName: String { get }
}

extension Project: StoredDocument {
    public static let folderName = "Projets"
}

/// Programme Python enregistré.
public struct PythonProject: StoredDocument {
    public static let folderName = "Projets Python"

    public var id: UUID
    public var name: String
    public var modifiedAt: Date
    public var code: String

    public init(id: UUID = UUID(), name: String, modifiedAt: Date = Date(), code: String = "") {
        self.id = id
        self.name = name
        self.modifiedAt = modifiedAt
        self.code = code
    }
}

public typealias ProjectStore = DocumentStore<Project>

/// Sauvegarde des documents : un fichier JSON chacun, dans un dossier.
public final class DocumentStore<Document: StoredDocument>: @unchecked Sendable {
    public let directory: URL
    private let lock = NSLock()

    public init(directory: URL) {
        self.directory = directory
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
    }

    public static func defaultDirectory() -> URL {
        let base = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent(Document.folderName, isDirectory: true)
    }

    /// Tous les documents lisibles, du plus récent au plus ancien.
    public func loadAll() -> [Document] {
        lock.lock(); defer { lock.unlock() }
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? []
        return files
            .filter { $0.pathExtension == "json" }
            .compactMap(Self.read)
            .sorted { $0.modifiedAt > $1.modifiedAt }
    }

    /// Document enregistré sous cet identifiant, nil s'il est absent ou illisible.
    public func load(_ id: UUID) -> Document? {
        lock.lock(); defer { lock.unlock() }
        return Self.read(url(for: id))
    }

    public func save(_ document: Document) throws {
        lock.lock(); defer { lock.unlock() }
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .secondsSince1970
        encoder.outputFormatting = [.sortedKeys]
        try encoder.encode(document).write(to: url(for: document.id), options: .atomic)
    }

    public func delete(_ id: UUID) throws {
        lock.lock(); defer { lock.unlock() }
        let target = url(for: id)
        if FileManager.default.fileExists(atPath: target.path) {
            try FileManager.default.removeItem(at: target)
        }
    }

    /// Copie un document sous un nouvel identifiant.
    public func duplicate(_ document: Document) throws -> Document {
        var copy = document
        copy.id = UUID()
        copy.name = document.name + tr(" (copie)", " (copy)")
        copy.modifiedAt = Date()
        try save(copy)
        return copy
    }

    private func url(for id: UUID) -> URL {
        directory.appendingPathComponent(id.uuidString).appendingPathExtension("json")
    }

    private static func read(_ url: URL) -> Document? {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .secondsSince1970
        return (try? Data(contentsOf: url)).flatMap { try? decoder.decode(Document.self, from: $0) }
    }
}

extension DocumentStore where Document == Project {
    /// Crée et enregistre un projet avec un script de départ.
    public func create(name: String) throws -> Project {
        let project = Project(name: name, scripts: [
            Script(x: 80, y: 120, blocks: [BlockCatalog.makeBlock(.whenStarted)]),
        ])
        try save(project)
        return project
    }
}

extension DocumentStore where Document == PythonProject {
    /// Crée et enregistre un programme avec une première ligne.
    public func create(name: String) throws -> PythonProject {
        let project = PythonProject(name: name, code: tr("# Mon programme\nrobot.avance(1)\n", "# My program\nrobot.forward(1)\n"))
        try save(project)
        return project
    }
}
