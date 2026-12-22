import AppCore
import PythonEngine
import SwiftUI

/// Éditeur plein écran d'un programme Python, ou d'un niveau Python.
struct PythonEditorView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss

    @State private var editor: PythonEditorModel
    @State private var showsHub = false
    @State private var showsGuide = false
    private let level: AdventureLevel?

    init(project: PythonProject, store: DocumentStore<PythonProject>, level: AdventureLevel? = nil) {
        self.level = level
        _editor = State(initialValue: PythonEditorModel(project: project, store: store))
    }

    var body: some View {
        @Bindable var editor = editor
        VStack(spacing: 10) {
            topBar
            if let level {
                MissionPanel(level: level, track: .python, size: PythonRunner.lineCount(of: editor.code))
            }
            HStack(spacing: 12) {
                CodeEditor(text: $editor.code, selection: $editor.selection,
                           activeLine: app.python.line, errorLine: app.python.error?.line)
                    .background(RoundedRectangle(cornerRadius: 16).fill(Color.black.opacity(0.35)))
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                console.frame(width: 300)
            }
            .padding(.horizontal, 16)
            snippets
        }
        .background(Theme.canvasBackground.ignoresSafeArea())
        .statusBarHidden()
        .sheet(isPresented: $showsHub) { ConnectionSheet() }
        .sheet(isPresented: $showsGuide) { PythonGuide() }
        .onChange(of: editor.code) { _, _ in
            // Une erreur signalée ne vaut plus dès que le code change.
            if app.python.error != nil { app.clearPythonOutput() }
        }
        .onChange(of: app.mission) { _, mission in
            // La victoire s'affiche sous les feuilles et le clavier : on les referme.
            guard case .succeeded = mission else { return }
            showsHub = false
            showsGuide = false
            hideKeyboard()
        }
        .onAppear { app.clearPythonOutput() }
        .onDisappear {
            app.stop()
            editor.saveNow()
        }
        #if DEBUG
        .task { await runDemo() }
        #endif
    }

    private func hideKeyboard() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    private func run() {
        hideKeyboard()
        if let level {
            app.run(python: editor.code, for: level)
        } else {
            app.run(python: editor.code)
        }
    }

    // MARK: - Barre du haut

    private var topBar: some View {
        @Bindable var editor = editor
        return HStack(spacing: 12) {
            circleButton("square.grid.2x2.fill", label: "Retour") {
                app.stop()
                editor.saveNow()
                dismiss()
            }
            if let level {
                Text("\(level.id). \(level.title)")
                    .font(.system(size: 18, weight: .bold, design: .rounded))
                    .lineLimit(1)
                    .padding(.horizontal, 18)
                    .frame(height: 48)
                    .background(Capsule().fill(Theme.panelBackground))
            } else {
                TextField("Nom du projet", text: $editor.name)
                    .font(.system(size: 18, weight: .bold, design: .rounded))
                    .textFieldStyle(.plain)
                    .padding(.horizontal, 14)
                    .frame(width: 260, height: 48)
                    .background(Capsule().fill(Theme.panelBackground))
            }
            Spacer()
            circleButton("questionmark", label: "Aide Python") { showsGuide = true }
            HubStatusButton { showsHub = true }
            RunButton(isRunning: app.python.isRunning, showsHub: $showsHub, run: run)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 16)
        .padding(.top, 12)
    }

    private func circleButton(_ symbol: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 20, weight: .semibold))
                .frame(width: 48, height: 48)
                .background(Circle().fill(Theme.panelBackground))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - Résultat

    /// Ce que le programme affiche, et son erreur.
    private var console: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Résultat", systemImage: "text.bubble.fill")
                .font(.system(size: 16, weight: .bold, design: .rounded))
                .foregroundStyle(.white.opacity(0.8))
            if let error = app.python.error {
                Text(error.errorDescription ?? "")
                    .font(.system(size: 16, weight: .semibold, design: .rounded))
                    .foregroundStyle(.white)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color.red.opacity(0.75)))
            }
            ScrollViewReader { scroller in
                ScrollView {
                    VStack(alignment: .leading, spacing: 4) {
                        if app.python.output.isEmpty, app.python.error == nil {
                            Text("print(…) écrit ici.")
                                .font(.system(size: 15, design: .rounded))
                                .foregroundStyle(.secondary)
                        }
                        ForEach(Array(app.python.output.enumerated()), id: \.offset) { _, line in
                            Text(line)
                                .font(.system(size: 16, design: .monospaced))
                                .foregroundStyle(.white)
                                .textSelection(.enabled)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Color.clear.frame(height: 1).id("fin")
                }
                .onChange(of: app.python.output) { _, _ in scroller.scrollTo("fin", anchor: .bottom) }
                }
            }
            .padding(14)
            .frame(maxHeight: .infinity, alignment: .top)
            .background(RoundedRectangle(cornerRadius: 16).fill(Theme.panelBackground))
        }

        // MARK: - Raccourcis

        /// Boutons qui écrivent le code ; ils restent au-dessus du clavier.
        private var snippets: some View {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(CodeSnippet.all) { snippet in
                        Button {
                            editor.insert(snippet)
                        } label: {
                            Text(snippet.label)
                                .font(.system(size: 17, weight: .semibold, design: .monospaced))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 14)
                                .frame(height: 44)
                                .background(RoundedRectangle(cornerRadius: 10)
                                    .fill(snippet.isStatement ? Theme.color(for: .actions).opacity(0.75)
                                                              : Theme.color(for: .sensors).opacity(0.75)))
                        }
                        .buttonStyle(.plain)
                    }
            }
            .padding(.horizontal, 16)
        }
        .frame(height: 60)
        .background(Theme.panelBackground)
    }

    #if DEBUG
    /// Captures d'écran automatiques : « -codeDemo "robot.avance(1)" » écrit ce code et le lance sur le faux hub.
    private func runDemo() async {
        guard let demo = UserDefaults.standard.string(forKey: "codeDemo") else { return }
        editor.code = demo.replacingOccurrences(of: "\\n", with: "\n")
        app.setMode(.simulated)
        app.connect()
        for _ in 0..<100 where !app.hub.isConnected {
            try? await Task.sleep(nanoseconds: 100_000_000)
        }
        // Laisse le faux hub annoncer ses moteurs.
        try? await Task.sleep(nanoseconds: 2_000_000_000)
        run()
    }
    #endif
}

/// Aide-mémoire des commandes.
struct PythonGuide: View {
    @Environment(\.dismiss) private var dismiss

    private static let sections: [(title: String, lines: [(code: String, text: String)])] = [
        ("Bouger", [
            ("robot.avance(2)", "avance 2 secondes"),
            ("robot.avance(2, 80)", "avance 2 secondes, vitesse 80"),
            ("robot.recule(1)", "recule 1 seconde"),
            ("robot.tourne(1)", "tourne. Vitesse négative : l'autre sens"),
            ("robot.demarre()", "roule sans s'arrêter"),
            ("robot.stop()", "arrête le robot"),
            ("robot.roule(50, 20, 1)", "vitesse du moteur A, du moteur B, durée"),
            ("robot.moteur(\"externe\", 50, 1)", "un seul moteur : \"A\", \"B\" ou \"externe\""),
        ]),
        ("Lumière et sons", [
            ("robot.lumiere(\"vert\")", PythonGuide.names(PythonLibraryNames.lights)),
            ("robot.son(\"bip\")", PythonGuide.names(PythonLibraryNames.sounds)),
            ("attendre(1)", "fait une pause d'une seconde"),
            ("print(\"bonjour\")", "écrit dans le panneau Résultat"),
        ]),
        ("Capteurs", [
            ("robot.distance()", "de 0 (tout près) à 10 (loin ou rien)"),
            ("robot.couleur()", PythonGuide.names(PythonLibraryNames.colors) + ", ou None"),
            ("robot.bouton()", "vrai si le bouton du hub est pressé"),
            ("robot.secoue()", "vrai si on vient de secouer le robot"),
            ("robot.penche(\"gauche\")", "gauche, droite, avant ou arrière"),
        ]),
        ("Python", [
            ("for i in range(3):", "répète 3 fois les lignes décalées"),
            ("while robot.distance() > 5:", "répète tant que c'est vrai"),
            ("if x == 3:   elif …:   else:", "choisit quoi faire"),
            ("def danse():", "crée ta propre commande"),
            ("couleurs = [\"rouge\", \"bleu\"]", "une liste"),
            ("hasard(1, 6)", "un nombre au hasard"),
        ]),
    ]

    private static func names(_ values: [String]) -> String { values.joined(separator: ", ") }

    var body: some View {
        NavigationStack {
            List {
                ForEach(Self.sections, id: \.title) { section in
                    Section(section.title) {
                        ForEach(section.lines, id: \.code) { line in
                            VStack(alignment: .leading, spacing: 4) {
                                Text(line.code).font(.system(size: 17, weight: .semibold, design: .monospaced))
                                Text(line.text).font(.system(size: 15, design: .rounded)).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Aide Python")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Fermer") { dismiss() } }
            }
        }
    }
}
