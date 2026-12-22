package fr.blockwork.app

import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.SoundId

/** Les niveaux Python. */
object PythonCatalog {

    val worlds: List<AdventureWorld> by lazy { listOf(
        AdventureWorld(id = 1, title = "Premières lignes", levels = firstLines),
        AdventureWorld(id = 2, title = "Boucles", levels = loops),
        AdventureWorld(id = 3, title = "Capteurs", levels = sensors),
        AdventureWorld(id = 4, title = "Fonctions", levels = functions),
    ) }

    val levels: List<AdventureLevel> by lazy { worlds.flatMap { it.levels } }

    
    // MARK: Monde 1

    private val firstLines by lazy { listOf(
        AdventureLevel(
            id = 1, title = "Bonjour robot",
            mission = "Fais avancer ton robot.",
            hint = "Écris : robot.avance(1)   Le nombre est la durée en secondes.",
            starterCode = "# Écris ton code sous cette ligne.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward)))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 2, title = "Feu vert",
            mission = "Avance pendant 2 secondes, puis allume la lumière en vert.",
            hint = "Une instruction par ligne. La couleur s'écrit entre guillemets : robot.lumiere(\"vert\")",
            starterCode = "# robot.lumiere(\"bleu\") allume la lumière en bleu.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, seconds = 1.7..2.5), MissionStep(MissionAction.Light(LightColor.green))))),
            threeStars = 2, twoStars = 3),
        AdventureLevel(
            id = 3, title = "Marche arrière",
            mission = "Avance, joue un bip, puis recule.",
            hint = "Les commandes : robot.avance(1), robot.son(\"bip\") et robot.recule(1).",
            starterCode = "# robot.son(\"laser\") joue un son.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Sound(SoundId.beep)), MissionStep(MissionAction.Backward)))),
            threeStars = 3, twoStars = 4),
        AdventureLevel(
            id = 4, title = "Virage",
            mission = "Avance, tourne, puis avance encore.",
            hint = "robot.tourne(1) tourne d'un côté. robot.tourne(1, -50) tourne de l'autre.",
            starterCode = "# robot.tourne(0.5) tourne pendant une demi-seconde.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn), MissionStep(MissionAction.Forward)))),
            threeStars = 3, twoStars = 4),
        AdventureLevel(
            id = 5, title = "Le petit spectacle",
            mission = "Lumière bleue. Attends 1 seconde. Lumière rouge. Puis joue le son « réussite ».",
            hint = "attendre(1) fait une pause d'une seconde. Il n'y a pas « robot. » devant.",
            starterCode = "# attendre(1) fait une pause.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.blue)), MissionStep(MissionAction.Light(LightColor.red), pauseBefore = 0.9),
                               MissionStep(MissionAction.Sound(SoundId.success))))),
            threeStars = 4, twoStars = 5),
    ) }

    // MARK: Monde 2

    private val loops by lazy { listOf(
        AdventureLevel(
            id = 6, title = "Clignotant",
            mission = "Lumière rouge, puis éteinte, 4 fois. Attends une demi-seconde entre chaque changement.",
            hint = "Décale les 4 lignes sous le « for » : rouge, attendre(0.5), éteinte, attendre(0.5).",
            starterCode = "# Exemple de boucle :\n# for i in range(2):\n#     robot.son(\"bip\")\n",
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Light(LightColor.off), pauseBefore = 0.4))))),
            threeStars = 5, twoStars = 8),
        AdventureLevel(
            id = 7, title = "Aller-retour",
            mission = "Avance puis recule, 3 fois de suite.",
            hint = "for i in range(3): répète 3 fois les lignes décalées.",
            starterCode = "",
            goals = listOf(MissionGoal.Sequence(repeated(3, listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Backward))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 8, title = "Le carré",
            mission = "Dessine un carré : avance puis tourne, 4 fois.",
            hint = "Un carré, c'est 4 fois : un côté, puis un coin.",
            starterCode = "",
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 9, title = "Toujours plus vite",
            mission = "Avance 5 fois, chaque fois plus vite.",
            hint = "range(20, 101, 20) donne 20, 40, 60, 80, 100. Mets ce nombre comme vitesse.",
            starterCode = "# robot.avance(1, 30) avance 1 seconde à la vitesse 30.\n# for v in range(10, 31, 10): v vaut 10, puis 20, puis 30.\n",
            goals = listOf(MissionGoal.Accelerate(5)),
            threeStars = 2, twoStars = 4),
        AdventureLevel(
            id = 10, title = "Boucle dans la boucle",
            mission = "Avance 3 fois, puis joue un double bip. Fais tout ça 2 fois.",
            hint = "Mets un « for » dans un autre « for ». Décale encore de 4 espaces.",
            starterCode = "# Le son s'appelle \"double bip\".\n",
            goals = listOf(MissionGoal.Sequence(repeated(2, repeated(3, listOf(MissionStep(MissionAction.Forward))) + listOf(MissionStep(MissionAction.Sound(SoundId.doubleBeep)))))),
            threeStars = 4, twoStars = 6),
    ) }

    // MARK: Monde 3

    private val sensors by lazy { listOf(
        AdventureLevel(
            id = 11, title = "Bouton magique",
            mission = "Attends qu'on appuie sur le bouton du hub, puis joue le son « robot ».",
            hint = "« pass » veut dire : ne fais rien. La boucle attend tant que le bouton n'est pas pressé.",
            starterCode = "while not robot.bouton():\n    pass\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Sound(SoundId.robot), on = listOf(MissionCondition.Button))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 12, title = "Œil rouge",
            mission = "Attends que le capteur voie du rouge, puis allume la lumière en rouge.",
            hint = "« != » veut dire différent. Commence par : while robot.couleur() != \"rouge\":",
            starterCode = "# robot.couleur() donne la couleur vue, par exemple \"bleu\".\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red), on = listOf(MissionCondition.Sees(DetectedColor.red)))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 13, title = "Secousse",
            mission = "Quand on secoue le hub, lumière orange, puis son « erreur ».",
            hint = "robot.secoue() est vrai si le robot vient d'être secoué. Attends avec « while not ».",
            starterCode = "",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.orange), on = listOf(MissionCondition.Shaken)),
                               MissionStep(MissionAction.Sound(SoundId.error), on = listOf(MissionCondition.Shaken))))),
            threeStars = 4, twoStars = 6),
        AdventureLevel(
            id = 14, title = "Stop, obstacle !",
            mission = "Avance. Arrête-toi quand un objet est à moins de 5.",
            hint = "Démarre, puis attends tant que robot.distance() >= 5, puis arrête.",
            starterCode = "# robot.demarre() roule sans s'arrêter.\n# robot.stop() arrête le robot.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.NearerThan(5.0)))))),
            threeStars = 4, twoStars = 6),
        AdventureLevel(
            id = 15, title = "Le choix",
            mission = "Sans arrêt : si le capteur voit du rouge, lumière rouge. Sinon, lumière verte.",
            hint = "Dans la boucle : if robot.couleur() == \"rouge\":  puis  else:  Montre du rouge, puis enlève-le.",
            starterCode = "# Cette boucle ne finit jamais :\nwhile True:\n    \n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red), on = listOf(MissionCondition.Sees(DetectedColor.red))))),
                    MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.green), on = listOf(MissionCondition.SeesNot(DetectedColor.red)))))),
            threeStars = 5, twoStars = 7),
    ) }

    // MARK: Monde 4

    private val functions by lazy { listOf(
        AdventureLevel(
            id = 16, title = "La danse",
            mission = "Crée une danse : avance, tourne, bip. Danse, lumière rouge, danse, lumière bleue, danse.",
            hint = "Après « def danse(): », décale les 3 pas. Ensuite écris danse() pour danser.",
            starterCode = "def danse():\n    robot.avance(1)\n\ndanse()\n",
            goals = listOf(MissionGoal.Sequence(dance + listOf(MissionStep(MissionAction.Light(LightColor.red))) + dance + listOf(MissionStep(MissionAction.Light(LightColor.blue))) + dance)),
            threeStars = 9, twoStars = 11),
        AdventureLevel(
            id = 17, title = "Feu d'artifice",
            mission = "Allume rouge, jaune, vert, bleu, puis violet. Attends une demi-seconde entre chaque couleur.",
            hint = "« for » peut parcourir une liste : for c in couleurs: puis robot.lumiere(c)",
            starterCode = "couleurs = [\"rouge\", \"jaune\"]\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red))) + listOf(LightColor.yellow, LightColor.green, LightColor.blue, LightColor.purple).map {
                MissionStep(MissionAction.Light(it), pauseBefore = 0.4)
            })),
            threeStars = 4, twoStars = 6),
        AdventureLevel(
            id = 18, title = "Le coffre-fort",
            mission = "Joue le son « réussite » seulement si le bouton est pressé ET si le capteur voit du bleu.",
            hint = "Attends avec : while not (robot.bouton() and robot.couleur() == \"bleu\"):",
            starterCode = "# « and » veut dire : les deux en même temps.\n",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Sound(SoundId.success), on = listOf(MissionCondition.Button, MissionCondition.Sees(DetectedColor.blue)))))),
            rules = listOf(MissionRule(action = MissionAction.Sound(SoundId.success), onlyWhen = listOf(MissionCondition.Button, MissionCondition.Sees(DetectedColor.blue)))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 19, title = "Radar",
            mission = "Sans arrêt : si un objet est à moins de 4, recule. Sinon, avance.",
            hint = "Dans « while True: », compare robot.distance() à 4. Garde des mouvements courts.",
            starterCode = "",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Backward, on = listOf(MissionCondition.NearerThan(4.0))))),
                    MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.NotNearerThan(4.0)))))),
            threeStars = 5, twoStars = 7),
        AdventureLevel(
            id = 20, title = "Le grand explorateur",
            mission = "Bouton pressé : avance. Objet à moins de 5 : arrête-toi, lumière rouge, recule, puis son « réussite ».",
            hint = "Attends le bouton, démarre, attends l'obstacle, arrête. Puis ajoute les 3 dernières actions.",
            starterCode = "",
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.Button)), MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.NearerThan(5.0))),
                               MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Backward), MissionStep(MissionAction.Sound(SoundId.success))))),
            threeStars = 9, twoStars = 12),
    ) }

    private val dance by lazy { listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn), MissionStep(MissionAction.Sound(SoundId.beep))) }
}
