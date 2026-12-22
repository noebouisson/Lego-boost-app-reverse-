import AppCore
import BlockEngine
import PythonEngine
import SwiftUI

/// Écran d'accueil : projets libres et carte des aventures, en blocs ou en Python.
struct HomeView: View {
    private enum Tab: String, CaseIterable {
        case projects = "Mes projets"
        case adventures = "Aventures"

        var symbol: String { self == .projects ? "square.stack.3d.up.fill" : "map.fill" }
    }

    private enum Language: String, CaseIterable {
        case blocks = "Blocs"
        case python = "Python"

        var symbol: String { self == .blocks ? "puzzlepiece.fill" : "chevron.left.forwardslash.chevron.right" }
    }

    @AppStorage("ongletAccueil") private var tab: Tab = .projects
    @AppStorage("langage") private var language: Language = .blocks
    @State private var showsHub = false

    @State private var blockProjects = ProjectStore(directory: ProjectStore.defaultDirectory())
    @State private var pythonProjects = DocumentStore<PythonProject>(directory: DocumentStore<PythonProject>.defaultDirectory())
    @State private var blockAdventures = AdventureStore(track: .blocks)
    @State private var pythonAdventures = AdventureStore(track: .python)

    var body: some View {
        VStack(spacing: 0) {
            header
            content
        }
        .background(Theme.canvasBackground.ignoresSafeArea())
        .sheet(isPresented: $showsHub) {
            ConnectionSheet()
        }
    }

    @ViewBuilder
    private var content: some View {
        switch (tab, language) {
        case (.projects, .blocks):
            ProjectGrid(store: blockProjects, symbol: Language.blocks.symbol, summary: Self.summary,
                        create: { try blockProjects.create(name: $0) }) { project in
                EditorView(project: project, store: blockProjects)
            }
        case (.projects, .python):
            ProjectGrid(store: pythonProjects, symbol: Language.python.symbol, summary: Self.summary,
                        create: { try pythonProjects.create(name: $0) }) { project in
                PythonEditorView(project: project, store: pythonProjects)
            }
        case (.adventures, .blocks): AdventureMapView(store: blockAdventures).id(language)
        case (.adventures, .python): AdventureMapView(store: pythonAdventures).id(language)
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            ForEach(Tab.allCases, id: \.self) { item in
                Button {
                    tab = item
                } label: {
                    Label(item.rawValue, systemImage: item.symbol)
                        .font(.system(size: 20, weight: .heavy, design: .rounded))
                        .lineLimit(1)
                        .foregroundStyle(item == tab ? Color.black.opacity(0.85) : Color.white.opacity(0.8))
                        .padding(.horizontal, 18)
                        .frame(height: 52)
                        .background(Capsule().fill(item == tab ? Theme.accent : Theme.panelBackground))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(item == tab ? .isSelected : [])
            }
            languageSwitch
            Spacer(minLength: 0)
            HubStatusButton {
                showsHub = true
            }
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 16)
    }

    /// Choix du langage : il vaut pour les projets et pour les aventures.
    private var languageSwitch: some View {
        HStack(spacing: 4) {
            ForEach(Language.allCases, id: \.self) { item in
                Button {
                    language = item
                } label: {
                    Label(item.rawValue, systemImage: item.symbol)
                        .font(.system(size: 16, weight: .bold, design: .rounded))
                        .lineLimit(1)
                        .foregroundStyle(item == language ? Color.black.opacity(0.85) : Color.white.opacity(0.8))
                        .padding(.horizontal, 14)
                        .frame(height: 44)
                        .background(Capsule().fill(item == language ? Theme.star : Color.clear))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(item == language ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Capsule().fill(Theme.panelBackground))
    }

    private static func summary(of project: Project) -> String {
        let scripts = project.scripts.filter(\.isRunnable).count
        let blocks = project.scripts.reduce(0) { $0 + Project.allIDs(in: $1.blocks).count }
        return "\(scripts) script\(scripts > 1 ? "s" : "") · \(blocks) bloc\(blocks > 1 ? "s" : "")"
    }

    private static func summary(of project: PythonProject) -> String {
        let lines = PythonRunner.lineCount(of: project.code)
        return "\(lines) ligne\(lines > 1 ? "s" : "") de code"
    }
}
