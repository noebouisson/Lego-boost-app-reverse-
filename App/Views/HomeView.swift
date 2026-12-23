import AppCore
import BlockEngine
import PythonEngine
import SwiftUI

/// Écran d'accueil : projets libres et carte des aventures, en blocs ou en Python.
struct HomeView: View {
    // Les valeurs « Mes projets », « Blocs »… sont enregistrées sur l'iPad : ne pas les traduire.
    private enum Tab: String, CaseIterable {
        case projects = "Mes projets"
        case adventures = "Aventures"

        var title: String { self == .projects ? tr("Mes projets", "My projects") : tr("Aventures", "Adventures") }
        var symbol: String { self == .projects ? "square.stack.3d.up.fill" : "map.fill" }
    }

    private enum CodeKind: String, CaseIterable {
        case blocks = "Blocs"
        case python = "Python"

        var title: String { self == .blocks ? tr("Blocs", "Blocks") : "Python" }
        var symbol: String { self == .blocks ? "puzzlepiece.fill" : "chevron.left.forwardslash.chevron.right" }
    }

    @Binding var language: AppLanguage
    @AppStorage("ongletAccueil") private var tab: Tab = .projects
    @AppStorage("langage") private var kind: CodeKind = .blocks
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
        switch (tab, kind) {
        case (.projects, .blocks):
            ProjectGrid(store: blockProjects, symbol: CodeKind.blocks.symbol, summary: Self.summary,
                        create: { try blockProjects.create(name: $0) }) { project in
                EditorView(project: project, store: blockProjects)
            }
        case (.projects, .python):
            ProjectGrid(store: pythonProjects, symbol: CodeKind.python.symbol, summary: Self.summary,
                        create: { try pythonProjects.create(name: $0) }) { project in
                PythonEditorView(project: project, store: pythonProjects)
            }
        case (.adventures, .blocks): AdventureMapView(store: blockAdventures).id(kind)
        case (.adventures, .python): AdventureMapView(store: pythonAdventures).id(kind)
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            ForEach(Tab.allCases, id: \.self) { item in
                Button {
                    tab = item
                } label: {
                    Label(item.title, systemImage: item.symbol)
                        .font(.system(size: 20, weight: .heavy, design: .rounded))
                        .lineLimit(1)
                        .foregroundStyle(item == tab ? Color.black.opacity(0.85) : Color.white.opacity(0.8))
                        .padding(.horizontal, 18)
                        .frame(height: 52)
                        .background(Capsule().fill(item == tab ? Theme.accent : Theme.panelBackground))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(item == tab ? .isSelected : [])
                .layoutPriority(1)
            }
            // Les choix gardent leur texte entier ; le bouton du hub prend la place qui reste.
            kindSwitch.layoutPriority(1)
            Spacer(minLength: 0).layoutPriority(-1)
            languageSwitch.layoutPriority(1)
            HubStatusButton {
                showsHub = true
            }
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 16)
    }

    /// Français ou anglais, pour toute l'app.
    private var languageSwitch: some View {
        HStack(spacing: 2) {
            ForEach(AppLanguage.allCases, id: \.self) { item in
                Button {
                    language = item
                } label: {
                    Text(item.title)
                        .font(.system(size: 14, weight: .bold, design: .rounded))
                        .lineLimit(1)
                        .fixedSize()
                        .foregroundStyle(.white.opacity(item == language ? 1 : 0.6))
                        .padding(.horizontal, 10)
                        .frame(height: 44)
                        .background(Capsule().fill(Color.white.opacity(item == language ? 0.2 : 0)))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(item == language ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Capsule().fill(Theme.panelBackground))
    }

    /// Choix du langage : il vaut pour les projets et pour les aventures.
    private var kindSwitch: some View {
        HStack(spacing: 4) {
            ForEach(CodeKind.allCases, id: \.self) { item in
                Button {
                    kind = item
                } label: {
                    Label(item.title, systemImage: item.symbol)
                        .font(.system(size: 16, weight: .bold, design: .rounded))
                        .lineLimit(1)
                        .foregroundStyle(item == kind ? Color.black.opacity(0.85) : Color.white.opacity(0.8))
                        .padding(.horizontal, 14)
                        .frame(height: 44)
                        .background(Capsule().fill(item == kind ? Theme.star : Color.clear))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(item == kind ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Capsule().fill(Theme.panelBackground))
    }

    private static func summary(of project: Project) -> String {
        let scripts = project.scripts.filter(\.isRunnable).count
        let blocks = project.scripts.reduce(0) { $0 + Project.allIDs(in: $1.blocks).count }
        return "\(plural(scripts, "script")) · \(plural(blocks, tr("bloc", "block")))"
    }

    private static func summary(of project: PythonProject) -> String {
        let lines = PythonRunner.lineCount(of: project.code)
        return tr("\(plural(lines, "ligne")) de code", "\(plural(lines, "line")) of code")
    }
}
