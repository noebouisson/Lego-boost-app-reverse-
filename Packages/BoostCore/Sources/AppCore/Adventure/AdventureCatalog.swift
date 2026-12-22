import BlockEngine

/// Les niveaux du mode Aventures.
public enum AdventureCatalog {

    public static let worlds: [AdventureWorld] = [
        AdventureWorld(id: 1, title: "Premiers pas", levels: firstSteps),
        AdventureWorld(id: 2, title: "Boucles", levels: loops),
        AdventureWorld(id: 3, title: "Capteurs", levels: sensors),
        AdventureWorld(id: 4, title: "Cerveau", levels: brain),
    ]

    public static let levels: [AdventureLevel] = worlds.flatMap(\.levels)

    public static func level(after id: Int) -> AdventureLevel? {
        levels.first { $0.id == id + 1 }
    }

    // MARK: - Monde 1

    private static let firstSteps = [
        AdventureLevel(
            id: 1, title: "En route !",
            mission: "Fais avancer ton robot.",
            hint: "Dans Actions, prends « rouler ». Colle-le après « au démarrage ».",
            blocks: [.whenStarted, .tankRunForSeconds],
            goals: [.sequence([MissionStep(.forward)])],
            threeStars: 1, twoStars: 2),
        AdventureLevel(
            id: 2, title: "Feu vert",
            mission: "Avance pendant 2 secondes, puis allume la lumière en vert.",
            hint: "Touche le nombre du bloc « rouler » pour changer la durée.",
            blocks: [.whenStarted, .tankRunForSeconds, .setLight],
            goals: [.sequence([MissionStep(.forward, seconds: 1.7...2.5), MissionStep(.light(.green))])],
            threeStars: 2, twoStars: 3),
        AdventureLevel(
            id: 3, title: "Marche arrière",
            mission: "Avance, joue un bip, puis recule.",
            hint: "Pour reculer, mets les deux vitesses en négatif, par exemple -50.",
            blocks: [.whenStarted, .tankRunForSeconds, .playSound],
            goals: [.sequence([MissionStep(.forward), MissionStep(.sound(.beep)), MissionStep(.backward)])],
            threeStars: 3, twoStars: 4),
        AdventureLevel(
            id: 4, title: "Virage",
            mission: "Avance, tourne, puis avance encore.",
            hint: "Le robot tourne quand les vitesses A et B sont différentes.",
            blocks: [.whenStarted, .tankRunForSeconds, .tankRunForDegrees],
            goals: [.sequence([MissionStep(.forward), MissionStep(.turn), MissionStep(.forward)])],
            threeStars: 3, twoStars: 4),
        AdventureLevel(
            id: 5, title: "Le petit spectacle",
            mission: "Lumière bleue. Attends 1 seconde. Lumière rouge. Puis joue le son « réussite ».",
            hint: "Le bloc « attendre » est dans Contrôle.",
            blocks: [.whenStarted, .setLight, .playSound, .wait],
            goals: [.sequence([MissionStep(.light(.blue)), MissionStep(.light(.red), pauseBefore: 0.9),
                               MissionStep(.sound(.success))])],
            threeStars: 4, twoStars: 5),
    ]

    // MARK: - Monde 2

    private static let loops = [
        AdventureLevel(
            id: 6, title: "Clignotant",
            mission: "Lumière rouge, puis éteinte, 4 fois. Attends une demi-seconde entre chaque changement.",
            hint: "Mets 4 blocs dans « répéter 4 fois » : rouge, attendre, éteinte, attendre.",
            blocks: [.whenStarted, .setLight, .wait, .repeatTimes],
            goals: [.sequence(repeated(4, [MissionStep(.light(.red)), MissionStep(.light(.off), pauseBefore: 0.4)]))],
            threeStars: 5, twoStars: 8),
        AdventureLevel(
            id: 7, title: "Aller-retour",
            mission: "Avance puis recule, 3 fois de suite.",
            hint: "Construis un seul aller-retour, puis mets-le dans « répéter ».",
            blocks: [.whenStarted, .tankRunForSeconds, .repeatTimes],
            goals: [.sequence(repeated(3, [MissionStep(.forward), MissionStep(.backward)]))],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 8, title: "Le carré",
            mission: "Dessine un carré : avance puis tourne, 4 fois.",
            hint: "Un carré, c'est 4 fois la même chose : un côté, puis un coin.",
            blocks: [.whenStarted, .tankRunForSeconds, .tankRunForDegrees, .repeatTimes],
            goals: [.sequence(repeated(4, [MissionStep(.forward), MissionStep(.turn)]))],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 9, title: "L'alarme",
            mission: "Lumière rouge, bip, lumière bleue, bip. Le tout 4 fois.",
            hint: "Il faut 4 blocs dans la boucle.",
            blocks: [.whenStarted, .setLight, .playSound, .repeatTimes],
            goals: [.sequence(repeated(4, [MissionStep(.light(.red)), MissionStep(.sound(.beep)),
                                           MissionStep(.light(.blue)), MissionStep(.sound(.beep))]))],
            threeStars: 5, twoStars: 9),
        AdventureLevel(
            id: 10, title: "Boucle dans la boucle",
            mission: "Avance 3 fois, puis joue un double bip. Fais tout ça 2 fois.",
            hint: "Une boucle peut contenir une autre boucle.",
            blocks: [.whenStarted, .tankRunForSeconds, .playSound, .repeatTimes],
            goals: [.sequence(repeated(2, repeated(3, [MissionStep(.forward)]) + [MissionStep(.sound(.doubleBeep))]))],
            threeStars: 4, twoStars: 6),
    ]

    // MARK: - Monde 3

    private static let sensors = [
        AdventureLevel(
            id: 11, title: "Bouton magique",
            mission: "Quand on appuie sur le bouton du hub, joue le son « robot ».",
            hint: "Commence par le déclencheur « quand le bouton est pressé ».",
            blocks: [.whenStarted, .whenButton, .playSound, .setLight],
            goals: [.sequence([MissionStep(.sound(.robot), when: [.button])])],
            threeStars: 1, twoStars: 2),
        AdventureLevel(
            id: 12, title: "Œil rouge",
            mission: "Quand le capteur voit du rouge, allume la lumière en rouge.",
            hint: "Lance le programme, puis montre un objet rouge au capteur.",
            blocks: [.whenStarted, .whenColor, .setLight, .playSound],
            goals: [.sequence([MissionStep(.light(.red), when: [.color(.red)])])],
            threeStars: 1, twoStars: 2),
        AdventureLevel(
            id: 13, title: "Secousse",
            mission: "Quand on secoue le hub, lumière orange, puis son « erreur ».",
            hint: "Commence par « quand le hub est secoué ». Lance, puis secoue le robot.",
            blocks: [.whenStarted, .whenShaken, .setLight, .playSound],
            goals: [.sequence([MissionStep(.light(.orange), when: [.shaken]),
                               MissionStep(.sound(.error), when: [.shaken])])],
            threeStars: 2, twoStars: 3),
        AdventureLevel(
            id: 14, title: "Stop, obstacle !",
            mission: "Avance. Arrête-toi quand un objet est à moins de 5.",
            hint: "« Démarrer moteur A+B » roule sans fin. Puis attends que distance < 5, et arrête le moteur A+B.",
            blocks: [.whenStarted, .whenDistanceBelow, .motorStart, .motorStop, .waitUntil, .distance, .compare],
            goals: [.sequence([MissionStep(.forward), MissionStep(.stopped, when: [.nearerThan(5)])])],
            threeStars: 5, twoStars: 6),
        AdventureLevel(
            id: 15, title: "Feu tricolore",
            mission: "Quand le capteur voit du vert, avance. Quand il voit du rouge, arrête-toi.",
            hint: "Fais deux petits programmes : un pour le vert, un pour le rouge. Choisis le moteur A+B.",
            blocks: [.whenColor, .motorStart, .motorStop, .setLight],
            goals: [.sequence([MissionStep(.forward, when: [.color(.green)]),
                               MissionStep(.stopped, when: [.color(.red)])])],
            threeStars: 2, twoStars: 4),
    ]

    // MARK: - Monde 4

    private static let brain = [
        AdventureLevel(
            id: 16, title: "Le choix",
            mission: "Sans arrêt : si le capteur voit du rouge, lumière rouge. Sinon, lumière verte.",
            hint: "Mets « si / sinon » dans « répéter indéfiniment ». Montre du rouge, puis enlève-le.",
            blocks: [.whenStarted, .forever, .ifElse, .colorIs, .setLight],
            goals: [.sequence([MissionStep(.light(.red), when: [.color(.red)])]),
                    .sequence([MissionStep(.light(.green), when: [.notColor(.red)])])],
            threeStars: 5, twoStars: 6),
        AdventureLevel(
            id: 17, title: "Toujours plus vite",
            mission: "Avance 5 fois, chaque fois plus vite.",
            hint: "Dans la boucle : ajoute 20 à une variable, puis lance le moteur A+B avec cette variable comme vitesse.",
            blocks: [.whenStarted, .motorRunForSeconds, .repeatTimes, .setVariable, .changeVariable, .variableValue],
            goals: [.accelerate(times: 5)],
            threeStars: 4, twoStars: 5),
        AdventureLevel(
            id: 18, title: "Le coffre-fort",
            mission: "Joue le son « réussite » seulement si le bouton est pressé ET si le capteur voit du bleu.",
            hint: "Dans « attendre jusqu'à », mets le bloc « et » avec les deux conditions.",
            blocks: [.whenStarted, .waitUntil, .isButtonPressed, .colorIs, .and, .or, .playSound],
            goals: [.sequence([MissionStep(.sound(.success), when: [.button, .color(.blue)])])],
            rules: [MissionRule(action: .sound(.success), onlyWhen: [.button, .color(.blue)])],
            threeStars: 5, twoStars: 6),
        AdventureLevel(
            id: 19, title: "Radar",
            mission: "Sans arrêt : si un objet est à moins de 4, recule. Sinon, avance.",
            hint: "Compare « distance » à 4 dans un bloc « si / sinon ». Garde des mouvements courts.",
            blocks: [.whenStarted, .forever, .ifElse, .distance, .compare, .tankRunForSeconds],
            goals: [.sequence([MissionStep(.backward, when: [.nearerThan(4)])]),
                    .sequence([MissionStep(.forward, when: [.notNearerThan(4)])])],
            threeStars: 6, twoStars: 7),
        AdventureLevel(
            id: 20, title: "Le grand explorateur",
            mission: "Bouton pressé : avance. Objet à moins de 5 : arrête-toi, lumière rouge, recule, puis son « réussite ».",
            hint: "Reprends le niveau « Stop, obstacle ! » et ajoute la suite après l'arrêt.",
            blocks: [.whenStarted, .whenButton, .motorStart, .motorStop, .tankRunForSeconds, .setLight, .playSound,
                     .waitUntil, .distance, .compare],
            goals: [.sequence([MissionStep(.forward, when: [.button]), MissionStep(.stopped, when: [.nearerThan(5)]),
                               MissionStep(.light(.red)), MissionStep(.backward), MissionStep(.sound(.success))])],
            threeStars: 8, twoStars: 10),
    ]

    private static func repeated(_ times: Int, _ steps: [MissionStep]) -> [MissionStep] {
        Array(repeating: steps, count: times).flatMap { $0 }
    }
}
