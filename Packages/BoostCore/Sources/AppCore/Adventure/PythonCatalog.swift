import BlockEngine

/// Les niveaux Python.
public enum PythonCatalog {

    public static let worlds: [AdventureWorld] = [
        AdventureWorld(id: 1, title: "Premières lignes", levels: firstLines),
        AdventureWorld(id: 2, title: "Boucles", levels: loops),
        AdventureWorld(id: 3, title: "Capteurs", levels: sensors),
        AdventureWorld(id: 4, title: "Fonctions", levels: functions),
    ]

    public static let levels: [AdventureLevel] = worlds.flatMap(\.levels)

    private static func repeated(_ times: Int, _ steps: [MissionStep]) -> [MissionStep] {
        AdventureCatalog.repeated(times, steps)
    }

    // MARK: - Monde 1

    private static let firstLines = [
        AdventureLevel(
            id: 1, title: "Bonjour robot",
            mission: "Fais avancer ton robot.",
            hint: "Écris : robot.avance(1)   Le nombre est la durée en secondes.",
            starterCode: "# Écris ton code sous cette ligne.\n",
            goals: [.sequence([MissionStep(.forward)])],
            threeStars: 1, twoStars: 2),
        AdventureLevel(
            id: 2, title: "Feu vert",
            mission: "Avance pendant 2 secondes, puis allume la lumière en vert.",
            hint: "Une instruction par ligne. La couleur s'écrit entre guillemets : robot.lumiere(\"vert\")",
            starterCode: "# robot.lumiere(\"bleu\") allume la lumière en bleu.\n",
            goals: [.sequence([MissionStep(.forward, seconds: 1.7...2.5), MissionStep(.light(.green))])],
            threeStars: 2, twoStars: 3),
        AdventureLevel(
            id: 3, title: "Marche arrière",
            mission: "Avance, joue un bip, puis recule.",
            hint: "Les commandes : robot.avance(1), robot.son(\"bip\") et robot.recule(1).",
            starterCode: "# robot.son(\"laser\") joue un son.\n",
            goals: [.sequence([MissionStep(.forward), MissionStep(.sound(.beep)), MissionStep(.backward)])],
            threeStars: 3, twoStars: 4),
        AdventureLevel(
            id: 4, title: "Virage",
            mission: "Avance, tourne, puis avance encore.",
            hint: "robot.tourne(1) tourne d'un côté. robot.tourne(1, -50) tourne de l'autre.",
            starterCode: "# robot.tourne(0.5) tourne pendant une demi-seconde.\n",
            goals: [.sequence([MissionStep(.forward), MissionStep(.turn), MissionStep(.forward)])],
            threeStars: 3, twoStars: 4),
        AdventureLevel(
            id: 5, title: "Le petit spectacle",
            mission: "Lumière bleue. Attends 1 seconde. Lumière rouge. Puis joue le son « réussite ».",
            hint: "attendre(1) fait une pause d'une seconde. Il n'y a pas « robot. » devant.",
            starterCode: "# attendre(1) fait une pause.\n",
            goals: [.sequence([MissionStep(.light(.blue)), MissionStep(.light(.red), pauseBefore: 0.9),
                               MissionStep(.sound(.success))])],
            threeStars: 4, twoStars: 5),
    ]

    // MARK: - Monde 2

    private static let loops = [
        AdventureLevel(
            id: 6, title: "Clignotant",
            mission: "Lumière rouge, puis éteinte, 4 fois. Attends une demi-seconde entre chaque changement.",
            hint: "Décale les 4 lignes sous le « for » : rouge, attendre(0.5), éteinte, attendre(0.5).",
            starterCode: "# Exemple de boucle :\n# for i in range(2):\n#     robot.son(\"bip\")\n",
            goals: [.sequence(repeated(4, [MissionStep(.light(.red)), MissionStep(.light(.off), pauseBefore: 0.4)]))],
            threeStars: 5, twoStars: 8),
        AdventureLevel(
            id: 7, title: "Aller-retour",
            mission: "Avance puis recule, 3 fois de suite.",
            hint: "for i in range(3): répète 3 fois les lignes décalées.",
            starterCode: "",
            goals: [.sequence(repeated(3, [MissionStep(.forward), MissionStep(.backward)]))],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 8, title: "Le carré",
            mission: "Dessine un carré : avance puis tourne, 4 fois.",
            hint: "Un carré, c'est 4 fois : un côté, puis un coin.",
            starterCode: "",
            goals: [.sequence(repeated(4, [MissionStep(.forward), MissionStep(.turn)]))],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 9, title: "Toujours plus vite",
            mission: "Avance 5 fois, chaque fois plus vite.",
            hint: "range(20, 101, 20) donne 20, 40, 60, 80, 100. Mets ce nombre comme vitesse.",
            starterCode: "# robot.avance(1, 30) avance 1 seconde à la vitesse 30.\n# for v in range(10, 31, 10): v vaut 10, puis 20, puis 30.\n",
            goals: [.accelerate(times: 5)],
            threeStars: 2, twoStars: 4),
        AdventureLevel(
            id: 10, title: "Boucle dans la boucle",
            mission: "Avance 3 fois, puis joue un double bip. Fais tout ça 2 fois.",
            hint: "Mets un « for » dans un autre « for ». Décale encore de 4 espaces.",
            starterCode: "# Le son s'appelle \"double bip\".\n",
            goals: [.sequence(repeated(2, repeated(3, [MissionStep(.forward)]) + [MissionStep(.sound(.doubleBeep))]))],
            threeStars: 4, twoStars: 6),
    ]

    // MARK: - Monde 3

    private static let sensors = [
        AdventureLevel(
            id: 11, title: "Bouton magique",
            mission: "Attends qu'on appuie sur le bouton du hub, puis joue le son « robot ».",
            hint: "« pass » veut dire : ne fais rien. La boucle attend tant que le bouton n'est pas pressé.",
            starterCode: "while not robot.bouton():\n    pass\n",
            goals: [.sequence([MissionStep(.sound(.robot), when: [.button])])],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 12, title: "Œil rouge",
            mission: "Attends que le capteur voie du rouge, puis allume la lumière en rouge.",
            hint: "« != » veut dire différent. Commence par : while robot.couleur() != \"rouge\":",
            starterCode: "# robot.couleur() donne la couleur vue, par exemple \"bleu\".\n",
            goals: [.sequence([MissionStep(.light(.red), when: [.color(.red)])])],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 13, title: "Secousse",
            mission: "Quand on secoue le hub, lumière orange, puis son « erreur ».",
            hint: "robot.secoue() est vrai si le robot vient d'être secoué. Attends avec « while not ».",
            starterCode: "",
            goals: [.sequence([MissionStep(.light(.orange), when: [.shaken]),
                               MissionStep(.sound(.error), when: [.shaken])])],
            threeStars: 4, twoStars: 6),
        AdventureLevel(
            id: 14, title: "Stop, obstacle !",
            mission: "Avance. Arrête-toi quand un objet est à moins de 5.",
            hint: "Démarre, puis attends tant que robot.distance() >= 5, puis arrête.",
            starterCode: "# robot.demarre() roule sans s'arrêter.\n# robot.stop() arrête le robot.\n",
            goals: [.sequence([MissionStep(.forward), MissionStep(.stopped, when: [.nearerThan(5)])])],
            threeStars: 4, twoStars: 6),
        AdventureLevel(
            id: 15, title: "Le choix",
            mission: "Sans arrêt : si le capteur voit du rouge, lumière rouge. Sinon, lumière verte.",
            hint: "Dans la boucle : if robot.couleur() == \"rouge\":  puis  else:  Montre du rouge, puis enlève-le.",
            starterCode: "# Cette boucle ne finit jamais :\nwhile True:\n    \n",
            goals: [.sequence([MissionStep(.light(.red), when: [.color(.red)])]),
                    .sequence([MissionStep(.light(.green), when: [.notColor(.red)])])],
            threeStars: 5, twoStars: 7),
    ]

    // MARK: - Monde 4

    private static let functions = [
        AdventureLevel(
            id: 16, title: "La danse",
            mission: "Crée une danse : avance, tourne, bip. Danse, lumière rouge, danse, lumière bleue, danse.",
            hint: "Après « def danse(): », décale les 3 pas. Ensuite écris danse() pour danser.",
            starterCode: "def danse():\n    robot.avance(1)\n\ndanse()\n",
            goals: [.sequence(dance + [MissionStep(.light(.red))] + dance + [MissionStep(.light(.blue))] + dance)],
            threeStars: 9, twoStars: 11),
        AdventureLevel(
            id: 17, title: "Feu d'artifice",
            mission: "Allume rouge, jaune, vert, bleu, puis violet. Attends une demi-seconde entre chaque couleur.",
            hint: "« for » peut parcourir une liste : for c in couleurs: puis robot.lumiere(c)",
            starterCode: "couleurs = [\"rouge\", \"jaune\"]\n",
            goals: [.sequence([MissionStep(.light(.red))] + [LightColor.yellow, .green, .blue, .purple].map {
                MissionStep(.light($0), pauseBefore: 0.4)
            })],
            threeStars: 4, twoStars: 6),
        AdventureLevel(
            id: 18, title: "Le coffre-fort",
            mission: "Joue le son « réussite » seulement si le bouton est pressé ET si le capteur voit du bleu.",
            hint: "Attends avec : while not (robot.bouton() and robot.couleur() == \"bleu\"):",
            starterCode: "# « and » veut dire : les deux en même temps.\n",
            goals: [.sequence([MissionStep(.sound(.success), when: [.button, .color(.blue)])])],
            rules: [MissionRule(action: .sound(.success), onlyWhen: [.button, .color(.blue)])],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 19, title: "Radar",
            mission: "Sans arrêt : si un objet est à moins de 4, recule. Sinon, avance.",
            hint: "Dans « while True: », compare robot.distance() à 4. Garde des mouvements courts.",
            starterCode: "",
            goals: [.sequence([MissionStep(.backward, when: [.nearerThan(4)])]),
                    .sequence([MissionStep(.forward, when: [.notNearerThan(4)])])],
            threeStars: 5, twoStars: 7),
        AdventureLevel(
            id: 20, title: "Le grand explorateur",
            mission: "Bouton pressé : avance. Objet à moins de 5 : arrête-toi, lumière rouge, recule, puis son « réussite ».",
            hint: "Attends le bouton, démarre, attends l'obstacle, arrête. Puis ajoute les 3 dernières actions.",
            starterCode: "",
            goals: [.sequence([MissionStep(.forward, when: [.button]), MissionStep(.stopped, when: [.nearerThan(5)]),
                               MissionStep(.light(.red)), MissionStep(.backward), MissionStep(.sound(.success))])],
            threeStars: 9, twoStars: 12),
    ]

    private static let dance = [MissionStep(.forward), MissionStep(.turn), MissionStep(.sound(.beep))]
}
