import AppCore
import BlockEngine
import SwiftUI

extension Theme {
    static let star = Color(red: 1.0, green: 0.80, blue: 0.22)

    static func color(forWorld id: Int) -> Color {
        switch id {
        case 1: return Color(red: 0.24, green: 0.62, blue: 0.50)
        case 2: return Color(red: 0.88, green: 0.46, blue: 0.26)
        case 3: return Color(red: 0.25, green: 0.52, blue: 0.88)
        default: return Color(red: 0.60, green: 0.40, blue: 0.86)
        }
    }

    static func symbol(forWorld id: Int) -> String {
        switch id {
        case 1: return "figure.walk"
        case 2: return "repeat"
        case 3: return "eye.fill"
        default: return "brain.head.profile"
        }
    }
}

/// Rangée de 3 étoiles, pleines ou vides.
struct StarRow: View {
    let count: Int
    var size: CGFloat = 16

    var body: some View {
        HStack(spacing: size * 0.15) {
            ForEach(1...3, id: \.self) { index in
                Image(systemName: index <= count ? "star.fill" : "star")
                    .font(.system(size: size, weight: .bold))
                    .foregroundStyle(index <= count ? Theme.star : Color.white.opacity(0.35))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(tr("\(plural(count, "étoile")) sur 3", "\(plural(count, "star")) out of 3"))
    }
}

// MARK: - Carte

/// Chemin horizontal de niveaux, un tronçon par monde.
struct AdventureMapView: View {
    let store: AdventureStore
    private var track: AdventureTrack { store.track }

    @State private var progress = AdventureProgress()
    @State private var opened: AdventureLevel?

    private static let columnWidth: CGFloat = 150

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Image(systemName: "star.fill").foregroundStyle(Theme.star)
                Text("\(progress.totalStars) / \(track.levels.count * 3)")
                    .foregroundStyle(.white)
            }
            .font(.system(size: 20, weight: .heavy, design: .rounded))
            .padding(.bottom, 10)

            GeometryReader { proxy in
                ScrollViewReader { scroller in
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 0) {
                            ForEach(track.worlds) { world in
                                section(world, height: proxy.size.height)
                            }
                        }
                        .background(alignment: .topLeading) { road(height: proxy.size.height) }
                        .background(alignment: .topLeading) { landscape }
                    }
                    .onAppear {
                        reload()
                        scroller.scrollTo(track.currentLevel(store.loadProgress()).id, anchor: .center)
                        #if DEBUG
                        // Captures d'écran automatiques : « -niveauOuvert 2 » ouvre directement un niveau.
                        let id = UserDefaults.standard.integer(forKey: "niveauOuvert")
                        if id > 0 { opened = track.levels.first { $0.id == id } }
                        #endif
                    }
                }
            }
        }
        .fullScreenCover(item: $opened, onDismiss: reload) { level in
            AdventurePlayView(level: level, store: store)
        }
    }

    private func reload() {
        progress = store.loadProgress()
    }

    /// Écart vertical d'un niveau par rapport au milieu : dessine les virages du chemin.
    private static func offset(_ index: Int, height: CGFloat) -> CGFloat {
        sin(CGFloat(index) * 1.05) * min(150, height * 0.22) + 20
    }

    private func section(_ world: AdventureWorld, height: CGFloat) -> some View {
        HStack(spacing: 0) {
            ForEach(world.levels) { level in
                node(level, world: world)
                    .offset(y: Self.offset(level.id - 1, height: height))
                    .frame(width: Self.columnWidth, height: height)
                    .id(level.id)
            }
        }
        .overlay(alignment: .topLeading) {
            Label(tr("Monde \(world.id) · \(world.title)", "World \(world.id) · \(world.title)"), systemImage: Theme.symbol(forWorld: world.id))
                .font(.system(size: 22, weight: .heavy, design: .rounded))
                .foregroundStyle(.white)
                .padding(.horizontal, 18)
                .padding(.vertical, 10)
                .background(Capsule().fill(Theme.color(forWorld: world.id)))
                .padding(18)
        }
    }

    /// Fond coloré de chaque monde.
    private var landscape: some View {
        HStack(spacing: 0) {
            ForEach(track.worlds) { world in
                LinearGradient(colors: [Theme.color(forWorld: world.id).opacity(0.12),
                                        Theme.color(forWorld: world.id).opacity(0.38)],
                               startPoint: .top, endPoint: .bottom)
                    .frame(width: Self.columnWidth * CGFloat(world.levels.count))
            }
        }
    }

    private func road(height: CGFloat) -> some View {
        let unlocked = track.currentLevel(progress).id
        return Canvas { context, _ in
            func path(upTo count: Int) -> Path {
                var path = Path()
                for index in 0..<count {
                    let point = CGPoint(x: (CGFloat(index) + 0.5) * Self.columnWidth,
                                        y: height / 2 + Self.offset(index, height: height))
                    if index == 0 {
                        path.move(to: point)
                    } else {
                        let previous = path.currentPoint ?? point
                        let middle = (previous.x + point.x) / 2
                        path.addCurve(to: point, control1: CGPoint(x: middle, y: previous.y),
                                      control2: CGPoint(x: middle, y: point.y))
                    }
                }
                return path
            }
            let style = StrokeStyle(lineWidth: 16, lineCap: .round, lineJoin: .round)
            context.stroke(path(upTo: track.levels.count), with: .color(.white.opacity(0.14)), style: style)
            context.stroke(path(upTo: unlocked), with: .color(Theme.star.opacity(0.75)), style: style)
        }
        .frame(width: Self.columnWidth * CGFloat(track.levels.count), height: height)
        .allowsHitTesting(false)
    }

    private func node(_ level: AdventureLevel, world: AdventureWorld) -> some View {
        let isUnlocked = progress.isUnlocked(level)
        let isCurrent = track.currentLevel(progress).id == level.id
        // La bulle est centrée sur le chemin ; étoiles et titre sont posés dessous.
        return Button {
            opened = level
        } label: {
            ZStack {
                Circle().fill(isUnlocked ? Theme.color(forWorld: world.id) : Color(white: 0.28))
                Circle().strokeBorder(isCurrent ? Theme.star : Color.white.opacity(isUnlocked ? 0.85 : 0.2),
                                      lineWidth: isCurrent ? 7 : 4)
                if isUnlocked {
                    Text("\(level.id)").font(.system(size: 32, weight: .heavy, design: .rounded))
                } else {
                    Image(systemName: "lock.fill").font(.system(size: 26, weight: .bold)).opacity(0.6)
                }
            }
            .foregroundStyle(.white)
            .frame(width: 84, height: 84)
            .shadow(color: .black.opacity(0.4), radius: 6, y: 4)
        }
        .buttonStyle(.plain)
        .disabled(!isUnlocked)
        .accessibilityLabel(tr("Niveau \(level.id), \(level.title)\(isUnlocked ? "" : tr(", verrouillé", ", locked"))", "Level \(level.id), \(level.title)\(isUnlocked ? "" : tr(", verrouillé", ", locked"))"))
        .overlay(alignment: .top) {
            VStack(spacing: 4) {
                StarRow(count: progress.stars(for: level), size: 18)
                Text(level.title)
                    .font(.system(size: 14, weight: .bold, design: .rounded))
                    .foregroundStyle(.white.opacity(isUnlocked ? 1 : 0.5))
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
            }
            .frame(width: Self.columnWidth - 12)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 94)
            .allowsHitTesting(false)
        }
    }
}

// MARK: - Partie

/// Éditeur d'un niveau, et écran de victoire. Passe au niveau suivant sans revenir à la carte.
struct AdventurePlayView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss

    let store: AdventureStore
    @State private var level: AdventureLevel

    init(level: AdventureLevel, store: AdventureStore) {
        self.store = store
        _level = State(initialValue: level)
    }

    var body: some View {
        ZStack {
            editor.id(level.id)
            if case .succeeded(let stars) = app.mission {
                VictoryView(level: level, unit: store.track.sizeUnit, stars: stars,
                            onReplay: { app.stop() },
                            onMap: {
                                app.stop()
                                dismiss()
                            },
                            onNext: store.track.level(after: level).map { next in
                                {
                                    app.stop()
                                    level = next
                                }
                            })
                    .transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.25), value: app.mission)
        .onChange(of: app.mission) { _, mission in
            guard case .succeeded(let stars) = mission else { return }
            var progress = store.loadProgress()
            progress.record(stars, for: level)
            try? store.save(progress)
        }
    }

    @ViewBuilder
    private var editor: some View {
        switch store.track {
        case .blocks: EditorView(project: store.program(for: level), store: store.programs, level: level)
        case .python: PythonEditorView(project: store.code(for: level), store: store.codes, level: level)
        }
    }
}

/// Mission, avancement, indice et barème, sous la barre du haut.
struct MissionPanel: View {
    @Environment(AppModel.self) private var app
    let level: AdventureLevel
    let track: AdventureTrack
    /// Nombre de blocs ou de lignes du programme.
    let size: Int

    @State private var showsHint = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 14) {
                Image(systemName: "flag.checkered")
                    .font(.system(size: 22, weight: .bold))
                    .foregroundStyle(Theme.star)
                Text(level.mission)
                    .font(.system(size: 18, weight: .bold, design: .rounded))
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 8)
                VStack(spacing: 2) {
                    StarRow(count: level.stars(forSize: size), size: 14)
                    Text("\(plural(size, track.sizeUnit)) · 3★ = \(level.threeStars)")
                        .font(.system(size: 12, weight: .semibold, design: .rounded))
                        .foregroundStyle(.secondary)
                }
                Button {
                    showsHint.toggle()
                } label: {
                    Label(tr("Indice", "Hint"), systemImage: showsHint ? "lightbulb.fill" : "lightbulb")
                        .font(.system(size: 15, weight: .bold, design: .rounded))
                        .padding(.horizontal, 14)
                        .frame(height: 44)
                        .background(Capsule().fill(Color.white.opacity(0.12)))
                }
                .buttonStyle(.plain)
            }
            if showsHint {
                Text(level.hint).font(.system(size: 16, design: .rounded))
                if level.usesSensors, app.mode == .simulated {
                    Text(tr("En simulation : lance, puis touche le bouton du hub en haut pour régler les capteurs.", "In simulation: press Run, then tap the hub button at the top to set the sensors."))
                        .font(.system(size: 14, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            }
            if let status {
                Label(status.text, systemImage: status.symbol)
                    .font(.system(size: 16, weight: .bold, design: .rounded))
                    .foregroundStyle(status.color)
            }
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
        .frame(maxWidth: 820)
        .background(RoundedRectangle(cornerRadius: 18).fill(Theme.panelBackground.opacity(0.95)))
        .padding(.horizontal, 16)
    }

    private var status: (text: String, symbol: String, color: Color)? {
        switch app.mission {
        case .running(let progress):
            return (tr("Étapes : \(progress.completedSteps) / \(level.stepCount)", "Steps: \(progress.completedSteps) / \(level.stepCount)"), "figure.run", Theme.accent)
        case .failed(let progress) where progress.brokeRule:
            return (tr("Trop tôt ! Une condition n'était pas remplie. Réessaie.", "Too soon! A condition was not met. Try again."), "arrow.counterclockwise", .orange)
        case .failed(let progress):
            return (tr("Presque ! \(plural(progress.completedSteps, "étape")) sur \(level.stepCount). Réessaie.",
                       "Almost! \(plural(progress.completedSteps, "step")) out of \(level.stepCount). Try again."),
                    "arrow.counterclockwise", .orange)
        case .succeeded, nil:
            return nil
        }
    }
}

/// Écran de victoire : étoiles qui apparaissent une à une.
struct VictoryView: View {
    let level: AdventureLevel
    let unit: String
    let stars: Int
    let onReplay: () -> Void
    let onMap: () -> Void
    /// Nil au dernier niveau.
    let onNext: (() -> Void)?

    @State private var shown = 0

    var body: some View {
        ZStack {
            Color.black.opacity(0.65).ignoresSafeArea()
            VStack(spacing: 22) {
                Text(onNext == nil ? tr("Aventure terminée !", "Adventure complete!") : tr("Mission réussie !", "Mission complete!"))
                    .font(.system(size: 38, weight: .heavy, design: .rounded))
                HStack(spacing: 14) {
                    ForEach(1...3, id: \.self) { index in
                        let isWon = index <= stars
                        Image(systemName: isWon ? "star.fill" : "star")
                            .font(.system(size: index == 2 ? 84 : 66, weight: .bold))
                            .foregroundStyle(isWon ? Theme.star : Color.white.opacity(0.25))
                            .scaleEffect(!isWon || index <= shown ? 1 : 0.1)
                            .opacity(!isWon || index <= shown ? 1 : 0)
                            .offset(y: index == 2 ? -12 : 0)
                    }
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(tr("\(plural(stars, "étoile")) sur 3", "\(plural(stars, "star")) out of 3"))
                Text(stars == 3 ? tr("Parfait !", "Perfect!") : tr("Essaie avec \(plural(level.threeStars, unit)) ou moins pour 3 étoiles.",
                                                "Try with \(plural(level.threeStars, unit)) or fewer for 3 stars."))
                    .font(.system(size: 18, weight: .semibold, design: .rounded))
                    .foregroundStyle(.white.opacity(0.8))
                HStack(spacing: 14) {
                    button(tr("Carte", "Map"), "map.fill", Color.white.opacity(0.15), onMap)
                    button(tr("Rejouer", "Replay"), "arrow.counterclockwise", Color.white.opacity(0.15), onReplay)
                    if let onNext {
                        button(tr("Suivant", "Next"), "arrow.right", Theme.color(forWorld: 1), onNext)
                    }
                }
            }
            .foregroundStyle(.white)
            .padding(40)
            .background(RoundedRectangle(cornerRadius: 32).fill(Theme.panelBackground))
        }
        .task {
            for index in 1...max(1, stars) {
                try? await Task.sleep(nanoseconds: 300_000_000)
                withAnimation(.spring(response: 0.4, dampingFraction: 0.5)) { shown = index }
            }
        }
    }

    private func button(_ title: String, _ symbol: String, _ color: Color, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: symbol)
                .font(.system(size: 20, weight: .bold, design: .rounded))
                .padding(.horizontal, 24)
                .frame(height: 56)
                .background(Capsule().fill(color))
        }
        .buttonStyle(.plain)
    }
}
