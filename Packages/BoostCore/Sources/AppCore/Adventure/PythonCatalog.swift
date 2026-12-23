import BlockEngine
import Localization

/// Les niveaux Python.
public enum PythonCatalog {

    public static var worlds: [AdventureWorld] { cached.value }
    public static var levels: [AdventureLevel] { worlds.flatMap(\.levels) }

    private static let cached = PerLanguage<[AdventureWorld]> { [
        AdventureWorld(id: 1, title: tr("Premières lignes", "First lines"), levels: firstLines),
        AdventureWorld(id: 2, title: tr("Boucles", "Loops"), levels: loops),
        AdventureWorld(id: 3, title: tr("Capteurs", "Sensors"), levels: sensors),
        AdventureWorld(id: 4, title: tr("Fonctions", "Functions"), levels: functions),
    ] }

    private static func repeated(_ times: Int, _ steps: [MissionStep]) -> [MissionStep] {
        AdventureCatalog.repeated(times, steps)
    }

    // MARK: - Monde 1

    private static var firstLines: [AdventureLevel] { [
        AdventureLevel(
            id: 1, title: tr("Bonjour robot", "Hello robot"),
            mission: tr("Fais avancer ton robot.", "Make your robot go forward."),
            hint: tr("Écris : robot.avance(1)   Le nombre est la durée en secondes.", "Write: robot.forward(1)   The number is the duration in seconds."),
            starterCode: tr("# Écris ton code sous cette ligne.\n", "# Write your code below this line.\n"),
            goals: [.sequence([MissionStep(.forward)])],
            threeStars: 1, twoStars: 2),
        AdventureLevel(
            id: 2, title: tr("Feu vert", "Green light"),
            mission: tr("Avance pendant 2 secondes, puis allume la lumière en vert.", "Go forward for 2 seconds, then turn the light green."),
            hint: tr("Une instruction par ligne. La couleur s'écrit entre guillemets : robot.lumiere(\"vert\")", "One instruction per line. The color goes between quotes: robot.light(\"green\")"),
            starterCode: tr("# robot.lumiere(\"bleu\") allume la lumière en bleu.\n", "# robot.light(\"blue\") turns the light blue.\n"),
            goals: [.sequence([MissionStep(.forward, seconds: 1.7...2.5), MissionStep(.light(.green))])],
            threeStars: 2, twoStars: 3),
        AdventureLevel(
            id: 3, title: tr("Marche arrière", "Reverse"),
            mission: tr("Avance, joue un bip, puis recule.", "Go forward, play a beep, then go backward."),
            hint: tr("Les commandes : robot.avance(1), robot.son(\"bip\") et robot.recule(1).", "The commands: robot.forward(1), robot.sound(\"beep\") and robot.backward(1)."),
            starterCode: tr("# robot.son(\"laser\") joue un son.\n", "# robot.sound(\"laser\") plays a sound.\n"),
            goals: [.sequence([MissionStep(.forward), MissionStep(.sound(.beep)), MissionStep(.backward)])],
            threeStars: 3, twoStars: 4),
        AdventureLevel(
            id: 4, title: tr("Virage", "Turning"),
            mission: tr("Avance, tourne, puis avance encore.", "Go forward, turn, then go forward again."),
            hint: tr("robot.tourne(1) tourne d'un côté. robot.tourne(1, -50) tourne de l'autre.", "robot.turn(1) turns one way. robot.turn(1, -50) turns the other way."),
            starterCode: tr("# robot.tourne(0.5) tourne pendant une demi-seconde.\n", "# robot.turn(0.5) turns for half a second.\n"),
            goals: [.sequence([MissionStep(.forward), MissionStep(.turn), MissionStep(.forward)])],
            threeStars: 3, twoStars: 4),
        AdventureLevel(
            id: 5, title: tr("Le petit spectacle", "The little show"),
            mission: tr("Lumière bleue. Attends 1 seconde. Lumière rouge. Puis joue le son « réussite ».", "Blue light. Wait 1 second. Red light. Then play the “success” sound."),
            hint: tr("attendre(1) fait une pause d'une seconde. Il n'y a pas « robot. » devant.", "wait(1) pauses for one second. There is no “robot.” in front."),
            starterCode: tr("# attendre(1) fait une pause.\n", "# wait(1) makes a pause.\n"),
            goals: [.sequence([MissionStep(.light(.blue)), MissionStep(.light(.red), pauseBefore: 0.9),
                               MissionStep(.sound(.success))])],
            threeStars: 4, twoStars: 5),
    ] }

    // MARK: - Monde 2

    private static var loops: [AdventureLevel] { [
        AdventureLevel(
            id: 6, title: tr("Clignotant", "Blinker"),
            mission: tr("Lumière rouge, puis éteinte, 4 fois. Attends une demi-seconde entre chaque changement.", "Light red, then off, 4 times. Wait half a second between changes."),
            hint: tr("Décale les 4 lignes sous le « for » : rouge, attendre(0.5), éteinte, attendre(0.5).", "Indent the 4 lines under the “for”: red, wait(0.5), off, wait(0.5)."),
            starterCode: tr("# Exemple de boucle :\n# for i in range(2):\n#     robot.son(\"bip\")\n", "# Example of a loop:\n# for i in range(2):\n#     robot.sound(\"beep\")\n"),
            goals: [.sequence(repeated(4, [MissionStep(.light(.red)), MissionStep(.light(.off), pauseBefore: 0.4)]))],
            threeStars: 5, twoStars: 8),
        AdventureLevel(
            id: 7, title: tr("Aller-retour", "Back and forth"),
            mission: tr("Avance puis recule, 3 fois de suite.", "Go forward then backward, 3 times in a row."),
            hint: tr("for i in range(3): répète 3 fois les lignes décalées.", "for i in range(3): repeats the indented lines 3 times."),
            starterCode: "",
            goals: [.sequence(repeated(3, [MissionStep(.forward), MissionStep(.backward)]))],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 8, title: tr("Le carré", "The square"),
            mission: tr("Dessine un carré : avance puis tourne, 4 fois.", "Draw a square: go forward then turn, 4 times."),
            hint: tr("Un carré, c'est 4 fois : un côté, puis un coin.", "A square is 4 times: a side, then a corner."),
            starterCode: "",
            goals: [.sequence(repeated(4, [MissionStep(.forward), MissionStep(.turn)]))],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 9, title: tr("Toujours plus vite", "Faster and faster"),
            mission: tr("Avance 5 fois, chaque fois plus vite.", "Go forward 5 times, faster each time."),
            hint: tr("range(20, 101, 20) donne 20, 40, 60, 80, 100. Mets ce nombre comme vitesse.", "range(20, 101, 20) gives 20, 40, 60, 80, 100. Use that number as the speed."),
            starterCode: tr("# robot.avance(1, 30) avance 1 seconde à la vitesse 30.\n# for v in range(10, 31, 10): v vaut 10, puis 20, puis 30.\n", "# robot.forward(1, 30) goes forward for 1 second at speed 30.\n# for v in range(10, 31, 10): v is 10, then 20, then 30.\n"),
            goals: [.accelerate(times: 5)],
            threeStars: 2, twoStars: 4),
        AdventureLevel(
            id: 10, title: tr("Boucle dans la boucle", "Loop in a loop"),
            mission: tr("Avance 3 fois, puis joue un double bip. Fais tout ça 2 fois.", "Go forward 3 times, then play a double beep. Do all that 2 times."),
            hint: tr("Mets un « for » dans un autre « for ». Décale encore de 4 espaces.", "Put a “for” inside another “for”. Indent 4 more spaces."),
            starterCode: tr("# Le son s'appelle \"double bip\".\n", "# The sound is called \"double beep\".\n"),
            goals: [.sequence(repeated(2, repeated(3, [MissionStep(.forward)]) + [MissionStep(.sound(.doubleBeep))]))],
            threeStars: 4, twoStars: 6),
    ] }

    // MARK: - Monde 3

    private static var sensors: [AdventureLevel] { [
        AdventureLevel(
            id: 11, title: tr("Bouton magique", "Magic button"),
            mission: tr("Attends qu'on appuie sur le bouton du hub, puis joue le son « robot ».", "Wait for the hub button to be pressed, then play the “robot” sound."),
            hint: tr("« pass » veut dire : ne fais rien. La boucle attend tant que le bouton n'est pas pressé.", "“pass” means: do nothing. The loop waits as long as the button is not pressed."),
            starterCode: tr("while not robot.bouton():\n    pass\n", "while not robot.button():\n    pass\n"),
            goals: [.sequence([MissionStep(.sound(.robot), when: [.button])])],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 12, title: tr("Œil rouge", "Red eye"),
            mission: tr("Attends que le capteur voie du rouge, puis allume la lumière en rouge.", "Wait until the sensor sees red, then turn the light red."),
            hint: tr("« != » veut dire différent. Commence par : while robot.couleur() != \"rouge\":", "“!=” means different. Start with: while robot.color() != \"red\":"),
            starterCode: tr("# robot.couleur() donne la couleur vue, par exemple \"bleu\".\n", "# robot.color() gives the color it sees, for example \"blue\".\n"),
            goals: [.sequence([MissionStep(.light(.red), when: [.color(.red)])])],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 13, title: tr("Secousse", "Shake it"),
            mission: tr("Quand on secoue le hub, lumière orange, puis son « erreur ».", "When the hub is shaken, orange light, then the “error” sound."),
            hint: tr("robot.secoue() est vrai si le robot vient d'être secoué. Attends avec « while not ».", "robot.shaken() is true if the robot was just shaken. Wait with “while not”."),
            starterCode: "",
            goals: [.sequence([MissionStep(.light(.orange), when: [.shaken]),
                               MissionStep(.sound(.error), when: [.shaken])])],
            threeStars: 4, twoStars: 6),
        AdventureLevel(
            id: 14, title: tr("Stop, obstacle !", "Stop, obstacle!"),
            mission: tr("Avance. Arrête-toi quand un objet est à moins de 5.", "Go forward. Stop when an object is closer than 5."),
            hint: tr("Démarre, puis attends tant que robot.distance() >= 5, puis arrête.", "Start, then wait while robot.distance() >= 5, then stop."),
            starterCode: tr("# robot.demarre() roule sans s'arrêter.\n# robot.stop() arrête le robot.\n", "# robot.start() drives without stopping.\n# robot.stop() stops the robot.\n"),
            goals: [.sequence([MissionStep(.forward), MissionStep(.stopped, when: [.nearerThan(5)])])],
            threeStars: 4, twoStars: 6),
        AdventureLevel(
            id: 15, title: tr("Le choix", "The choice"),
            mission: tr("Sans arrêt : si le capteur voit du rouge, lumière rouge. Sinon, lumière verte.", "Forever: if the sensor sees red, red light. Otherwise, green light."),
            hint: tr("Dans la boucle : if robot.couleur() == \"rouge\":  puis  else:  Montre du rouge, puis enlève-le.", "In the loop: if robot.color() == \"red\":  then  else:  Show something red, then take it away."),
            starterCode: tr("# Cette boucle ne finit jamais :\nwhile True:\n    \n", "# This loop never ends:\nwhile True:\n    \n"),
            goals: [.sequence([MissionStep(.light(.red), when: [.color(.red)])]),
                    .sequence([MissionStep(.light(.green), when: [.notColor(.red)])])],
            threeStars: 5, twoStars: 7),
    ] }

    // MARK: - Monde 4

    private static var functions: [AdventureLevel] { [
        AdventureLevel(
            id: 16, title: tr("La danse", "The dance"),
            mission: tr("Crée une danse : avance, tourne, bip. Danse, lumière rouge, danse, lumière bleue, danse.", "Create a dance: forward, turn, beep. Dance, red light, dance, blue light, dance."),
            hint: tr("Après « def danse(): », décale les 3 pas. Ensuite écris danse() pour danser.", "After “def dance():”, indent the 3 steps. Then write dance() to dance."),
            starterCode: tr("def danse():\n    robot.avance(1)\n\ndanse()\n", "def dance():\n    robot.forward(1)\n\ndance()\n"),
            goals: [.sequence(dance + [MissionStep(.light(.red))] + dance + [MissionStep(.light(.blue))] + dance)],
            threeStars: 9, twoStars: 11),
        AdventureLevel(
            id: 17, title: tr("Feu d'artifice", "Fireworks"),
            mission: tr("Allume rouge, jaune, vert, bleu, puis violet. Attends une demi-seconde entre chaque couleur.", "Light up red, yellow, green, blue, then purple. Wait half a second between colors."),
            hint: tr("« for » peut parcourir une liste : for c in couleurs: puis robot.lumiere(c)", "“for” can go through a list: for c in colors: then robot.light(c)"),
            starterCode: tr("couleurs = [\"rouge\", \"jaune\"]\n", "colors = [\"red\", \"yellow\"]\n"),
            goals: [.sequence([MissionStep(.light(.red))] + [LightColor.yellow, .green, .blue, .purple].map {
                MissionStep(.light($0), pauseBefore: 0.4)
            })],
            threeStars: 4, twoStars: 6),
        AdventureLevel(
            id: 18, title: tr("Le coffre-fort", "The safe"),
            mission: tr("Joue le son « réussite » seulement si le bouton est pressé ET si le capteur voit du bleu.", "Play the “success” sound only if the button is pressed AND the sensor sees blue."),
            hint: tr("Attends avec : while not (robot.bouton() and robot.couleur() == \"bleu\"):", "Wait with: while not (robot.button() and robot.color() == \"blue\"):"),
            starterCode: tr("# « and » veut dire : les deux en même temps.\n", "# “and” means: both at the same time.\n"),
            goals: [.sequence([MissionStep(.sound(.success), when: [.button, .color(.blue)])])],
            rules: [MissionRule(action: .sound(.success), onlyWhen: [.button, .color(.blue)])],
            threeStars: 3, twoStars: 5),
        AdventureLevel(
            id: 19, title: "Radar",
            mission: tr("Sans arrêt : si un objet est à moins de 4, recule. Sinon, avance.", "Forever: if an object is closer than 4, go backward. Otherwise, go forward."),
            hint: tr("Dans « while True: », compare robot.distance() à 4. Garde des mouvements courts.", "In “while True:”, compare robot.distance() with 4. Keep the moves short."),
            starterCode: "",
            goals: [.sequence([MissionStep(.backward, when: [.nearerThan(4)])]),
                    .sequence([MissionStep(.forward, when: [.notNearerThan(4)])])],
            threeStars: 5, twoStars: 7),
        AdventureLevel(
            id: 20, title: tr("Le grand explorateur", "The great explorer"),
            mission: tr("Bouton pressé : avance. Objet à moins de 5 : arrête-toi, lumière rouge, recule, puis son « réussite ».", "Button pressed: go forward. Object closer than 5: stop, red light, go backward, then the “success” sound."),
            hint: tr("Attends le bouton, démarre, attends l'obstacle, arrête. Puis ajoute les 3 dernières actions.", "Wait for the button, start, wait for the obstacle, stop. Then add the last 3 actions."),
            starterCode: "",
            goals: [.sequence([MissionStep(.forward, when: [.button]), MissionStep(.stopped, when: [.nearerThan(5)]),
                               MissionStep(.light(.red)), MissionStep(.backward), MissionStep(.sound(.success))])],
            threeStars: 9, twoStars: 12),
    ] }

    private static let dance = [MissionStep(.forward), MissionStep(.turn), MissionStep(.sound(.beep))]
}
