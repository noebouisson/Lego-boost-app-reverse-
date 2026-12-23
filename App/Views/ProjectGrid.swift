import AppCore
import SwiftUI

/// Grille de projets : ouvrir, créer, renommer, dupliquer, supprimer.
struct ProjectGrid<Document: StoredDocument, Editor: View>: View {
    let store: DocumentStore<Document>
    let symbol: String
    let summary: (Document) -> String
    let create: (String) throws -> Document
    @ViewBuilder let editor: (Document) -> Editor

    @State private var projects: [Document] = []
    @State private var opened: Document?
    @State private var renaming: Document?
    @State private var deleting: Document?
    @State private var nameDraft = ""
    @State private var errorMessage: String?

    var body: some View {
        ScrollView {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 240, maximum: 320), spacing: 20)], spacing: 20) {
                newProjectCard
                ForEach(projects) { project in
                    card(for: project)
                }
            }
            .padding(24)
        }
        .onAppear(perform: reload)
        .fullScreenCover(item: $opened, onDismiss: reload) { project in
            editor(project)
        }
        .alert(tr("Renommer le projet", "Rename the project"), isPresented: isSet($renaming)) {
            TextField(tr("Nom", "Name"), text: $nameDraft)
            Button(tr("Renommer", "Rename")) { commitRename() }
            Button(tr("Annuler", "Cancel"), role: .cancel) { renaming = nil }
        }
        .alert(tr("Supprimer ce projet ?", "Delete this project?"), isPresented: isSet($deleting)) {
            Button(tr("Supprimer", "Delete"), role: .destructive) { commitDelete() }
            Button(tr("Annuler", "Cancel"), role: .cancel) { deleting = nil }
        } message: {
            Text(tr("« \(deleting?.name ?? "") » sera supprimé définitivement.", "“\(deleting?.name ?? "")” will be deleted forever."))
        }
        .alert(tr("Erreur", "Error"), isPresented: isSet($errorMessage)) {
            Button("OK", role: .cancel) { errorMessage = nil }
        } message: {
            Text(errorMessage ?? "")
        }
    }

    private var newProjectCard: some View {
        Button {
            perform { opened = try create(tr("Projet \(projects.count + 1)", "Project \(projects.count + 1)")) }
        } label: {
            VStack(spacing: 12) {
                Image(systemName: "plus.circle.fill").font(.system(size: 44))
                Text(tr("Nouveau projet", "New project")).font(.system(size: 18, weight: .bold, design: .rounded))
            }
            .foregroundStyle(Theme.accent)
            .frame(maxWidth: .infinity, minHeight: 170)
            .background(
                RoundedRectangle(cornerRadius: 20)
                    .strokeBorder(Theme.accent.opacity(0.7), style: StrokeStyle(lineWidth: 2, dash: [8, 6]))
            )
        }
        .buttonStyle(.plain)
    }

    private func card(for project: Document) -> some View {
        Button {
            opened = project
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                Image(systemName: symbol)
                    .font(.system(size: 26, weight: .bold))
                    .foregroundStyle(Theme.accent)
                Spacer(minLength: 0)
                Text(project.name)
                    .font(.system(size: 20, weight: .bold, design: .rounded))
                    .foregroundStyle(.white)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                Text(summary(project))
                    .font(.system(size: 13, design: .rounded))
                    .foregroundStyle(.secondary)
                Text(project.modifiedAt.formatted(Date.FormatStyle(date: .abbreviated, time: .shortened, locale: AppLanguage.current.locale)))
                    .font(.system(size: 12, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .padding(18)
            .frame(maxWidth: .infinity, minHeight: 170, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 20).fill(Theme.panelBackground))
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button {
                nameDraft = project.name
                renaming = project
            } label: {
                Label(tr("Renommer", "Rename"), systemImage: "pencil")
            }
            Button {
                perform { _ = try store.duplicate(project) }
            } label: {
                Label(tr("Dupliquer", "Duplicate"), systemImage: "plus.square.on.square")
            }
            Button(role: .destructive) {
                deleting = project
            } label: {
                Label(tr("Supprimer", "Delete"), systemImage: "trash")
            }
        }
    }

    // MARK: - Actions

    private func reload() {
        projects = store.loadAll()
    }

    private func commitRename() {
        guard var project = renaming else { return }
        renaming = nil
        let name = nameDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return }
        project.name = name
        project.modifiedAt = Date()
        perform { try store.save(project) }
    }

    private func commitDelete() {
        guard let project = deleting else { return }
        deleting = nil
        perform { try store.delete(project.id) }
    }

    /// Exécute une opération sur le stockage, affiche l'erreur éventuelle, puis recharge la liste.
    private func perform(_ operation: () throws -> Void) {
        do {
            try operation()
        } catch {
            errorMessage = error.localizedDescription
        }
        reload()
    }

    private func isSet<T>(_ value: Binding<T?>) -> Binding<Bool> {
        Binding(get: { value.wrappedValue != nil }, set: { if !$0 { value.wrappedValue = nil } })
    }
}
