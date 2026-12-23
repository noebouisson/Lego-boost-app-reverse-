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
            circleButton("square.grid.2x2.fill", label: tr("Retour", "Back")) {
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
                TextField(tr("Nom du projet", "Project name"), text: $editor.name)
                    .font(.system(size: 18, weight: .bold, design: .rounded))
                    .textFieldStyle(.plain)
                    .padding(.horizontal, 14)
                    .frame(width: 260, height: 48)
                    .background(Capsule().fill(Theme.panelBackground))
            }
            Spacer()
            circleButton("questionmark", label: tr("Aide Python", "Python help")) { showsGuide = true }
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
            Label(tr("Résultat", "Output"), systemImage: "text.bubble.fill")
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
                            Text(tr("print(…) écrit ici.", "print(…) writes here."))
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

    private static var sections: [(title: String, lines: [(code: String, text: String)])] { [
        (tr("Bouger", "Moving"), [
            (tr("robot.avance(2)", "robot.forward(2)"), tr("avance 2 secondes", "goes forward for 2 seconds")),
            (tr("robot.avance(2, 80)", "robot.forward(2, 80)"), tr("avance 2 secondes, vitesse 80", "goes forward for 2 seconds, speed 80")),
            (tr("robot.recule(1)", "robot.backward(1)"), tr("recule 1 seconde", "goes backward for 1 second")),
            (tr("robot.tourne(1)", "robot.turn(1)"), tr("tourne. Vitesse négative : l'autre sens", "turns. Negative speed: the other way")),
            (tr("robot.demarre()", "robot.start()"), tr("roule sans s'arrêter", "drives without stopping")),
            ("robot.stop()", tr("arrête le robot", "stops the robot")),
            (tr("robot.roule(50, 20, 1)", "robot.drive(50, 20, 1)"), tr("vitesse du moteur A, du moteur B, durée", "speed of motor A, of motor B, duration")),
            (tr("robot.moteur(\"externe\", 50, 1)", "robot.motor(\"external\", 50, 1)"), tr("un seul moteur : \"A\", \"B\" ou \"externe\"", "a single motor: \"A\", \"B\" or \"external\"")),
        ]),
        (tr("Lumière et sons", "Light and sounds"), [
            (tr("robot.lumiere(\"vert\")", "robot.light(\"green\")"), PythonGuide.names(PythonLibraryNames.lights)),
            (tr("robot.son(\"bip\")", "robot.sound(\"beep\")"), PythonGuide.names(PythonLibraryNames.sounds)),
            (tr("attendre(1)", "wait(1)"), tr("fait une pause d'une seconde", "pauses for one second")),
            (tr("print(\"bonjour\")", "print(\"hello\")"), tr("écrit dans le panneau Résultat", "writes in the Output panel")),
        ]),
        (tr("Capteurs", "Sensors"), [
            ("robot.distance()", tr("de 0 (tout près) à 10 (loin ou rien)", "from 0 (very close) to 10 (far or nothing)")),
            (tr("robot.couleur()", "robot.color()"), PythonGuide.names(PythonLibraryNames.colors) + tr(", ou None", ", or None")),
            (tr("robot.bouton()", "robot.button()"), tr("vrai si le bouton du hub est pressé", "true if the hub button is pressed")),
            (tr("robot.secoue()", "robot.shaken()"), tr("vrai si on vient de secouer le robot", "true if the robot was just shaken")),
            (tr("robot.penche(\"gauche\")", "robot.tilted(\"left\")"), tr("gauche, droite, avant ou arrière", "left, right, forward or backward")),
        ]),
        ("Python", [
            ("for i in range(3):", tr("répète 3 fois les lignes décalées", "repeats the indented lines 3 times")),
            ("while robot.distance() > 5:", tr("répète tant que c'est vrai", "repeats while it is true")),
            ("if x == 3:   elif …:   else:", tr("choisit quoi faire", "chooses what to do")),
            (tr("def danse():", "def dance():"), tr("crée ta propre commande", "makes your own command")),
            (tr("couleurs = [\"rouge\", \"bleu\"]", "colors = [\"red\", \"blue\"]"), tr("une liste", "a list")),
            (tr("hasard(1, 6)", "random(1, 6)"), tr("un nombre au hasard", "a random number")),
        ]),
    ] }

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
            .navigationTitle(tr("Aide Python", "Python help"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(tr("Fermer", "Close")) { dismiss() } }
            }
        }
    }
}
