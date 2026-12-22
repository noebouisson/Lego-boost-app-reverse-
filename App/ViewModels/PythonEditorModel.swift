import AppCore
import Observation
import PythonEngine
import SwiftUI

/// État de l'éditeur Python : code ouvert et sauvegarde automatique.
@MainActor
@Observable
final class PythonEditorModel {
    private(set) var project: PythonProject
    /// Position du curseur, tenue à jour par l'éditeur.
    var selection: NSRange

    @ObservationIgnored private let store: DocumentStore<PythonProject>
    @ObservationIgnored private var saveTask: Task<Void, Never>?

    init(project: PythonProject, store: DocumentStore<PythonProject>) {
        self.project = project
        self.store = store
        selection = NSRange(location: project.code.utf16.count, length: 0)
    }

    var code: String {
        get { project.code }
        set {
            guard newValue != project.code else { return }
            project.code = newValue
            scheduleSave()
        }
    }

    var name: String {
        get { project.name }
        set {
            guard newValue != project.name else { return }
            project.name = newValue
            scheduleSave()
        }
    }

    func insert(_ snippet: CodeSnippet) {
        let edit = CodeEditing.insert(snippet, in: code, selection: selection)
        code = edit.applied(to: code)
        selection = NSRange(location: edit.cursor, length: 0)
    }

    private func scheduleSave() {
        saveTask?.cancel()
        saveTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 500_000_000)
            guard !Task.isCancelled else { return }
            self?.saveNow()
        }
    }

    func saveNow() {
        saveTask?.cancel()
        saveTask = nil
        project.modifiedAt = Date()
        try? store.save(project)
    }
}
