package fr.blockwork.app

import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.Opcode
import fr.blockwork.blocks.SoundId

/** Les niveaux en blocs. */
object AdventureCatalog {

    val worlds: List<AdventureWorld> by lazy { listOf(
        AdventureWorld(id = 1, title = "Premiers pas", levels = firstSteps),
        AdventureWorld(id = 2, title = "Boucles", levels = loops),
        AdventureWorld(id = 3, title = "Capteurs", levels = sensors),
        AdventureWorld(id = 4, title = "Cerveau", levels = brain),
    ) }

    val levels: List<AdventureLevel> by lazy { worlds.flatMap { it.levels } }

    // MARK: Monde 1

    private val firstSteps by lazy { listOf(
        AdventureLevel(
            id = 1, title = "En route !",
            mission = "Fais avancer ton robot.",
            hint = "Dans Actions, prends « rouler ». Colle-le après « au démarrage ».",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward)))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 2, title = "Feu vert",
            mission = "Avance pendant 2 secondes, puis allume la lumière en vert.",
            hint = "Touche le nombre du bloc « rouler » pour changer la durée.",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, seconds = 1.7..2.5), MissionStep(MissionAction.Light(LightColor.green))))),
            threeStars = 2, twoStars = 3),
        AdventureLevel(
            id = 3, title = "Marche arrière",
            mission = "Avance, joue un bip, puis recule.",
            hint = "Pour reculer, mets les deux vitesses en négatif, par exemple -50.",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Sound(SoundId.beep)), MissionStep(MissionAction.Backward)))),
            threeStars = 3, twoStars = 4),
        AdventureLevel(
            id = 4, title = "Virage",
            mission = "Avance, tourne, puis avance encore.",
            hint = "Le robot tourne quand les vitesses A et B sont différentes.",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.tankRunForDegrees),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn), MissionStep(MissionAction.Forward)))),
            threeStars = 3, twoStars = 4),
        AdventureLevel(
            id = 5, title = "Le petit spectacle",
            mission = "Lumière bleue. Attends 1 seconde. Lumière rouge. Puis joue le son « réussite ».",
            hint = "Le bloc « attendre » est dans Contrôle.",
            blocks = listOf(Opcode.whenStarted, Opcode.setLight, Opcode.playSound, Opcode.wait),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.blue)), MissionStep(MissionAction.Light(LightColor.red), pauseBefore = 0.9),
                               MissionStep(MissionAction.Sound(SoundId.success))))),
            threeStars = 4, twoStars = 5),
    ) }

    // MARK: Monde 2

    private val loops by lazy { listOf(
        AdventureLevel(
            id = 6, title = "Clignotant",
            mission = "Lumière rouge, puis éteinte, 4 fois. Attends une demi-seconde entre chaque changement.",
            hint = "Mets 4 blocs dans « répéter 4 fois » : rouge, attendre, éteinte, attendre.",
            blocks = listOf(Opcode.whenStarted, Opcode.setLight, Opcode.wait, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Light(LightColor.off), pauseBefore = 0.4))))),
            threeStars = 5, twoStars = 8),
        AdventureLevel(
            id = 7, title = "Aller-retour",
            mission = "Avance puis recule, 3 fois de suite.",
            hint = "Construis un seul aller-retour, puis mets-le dans « répéter ».",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(3, listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Backward))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 8, title = "Le carré",
            mission = "Dessine un carré : avance puis tourne, 4 fois.",
            hint = "Un carré, c'est 4 fois la même chose : un côté, puis un coin.",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.tankRunForDegrees, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 9, title = "L'alarme",
            mission = "Lumière rouge, bip, lumière bleue, bip. Le tout 4 fois.",
            hint = "Il faut 4 blocs dans la boucle.",
            blocks = listOf(Opcode.whenStarted, Opcode.setLight, Opcode.playSound, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Sound(SoundId.beep)),
                                           MissionStep(MissionAction.Light(LightColor.blue)), MissionStep(MissionAction.Sound(SoundId.beep)))))),
            threeStars = 5, twoStars = 9),
        AdventureLevel(
            id = 10, title = "Boucle dans la boucle",
            mission = "Avance 3 fois, puis joue un double bip. Fais tout ça 2 fois.",
            hint = "Une boucle peut contenir une autre boucle.",
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.playSound, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(2, repeated(3, listOf(MissionStep(MissionAction.Forward))) + listOf(MissionStep(MissionAction.Sound(SoundId.doubleBeep)))))),
            threeStars = 4, twoStars = 6),
    ) }

    // MARK: Monde 3

    private val sensors by lazy { listOf(
        AdventureLevel(
            id = 11, title = "Bouton magique",
            mission = "Quand on appuie sur le bouton du hub, joue le son « robot ».",
            hint = "Commence par le déclencheur « quand le bouton est pressé ».",
            blocks = listOf(Opcode.whenStarted, Opcode.whenButton, Opcode.playSound, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Sound(SoundId.robot), on = listOf(MissionCondition.Button))))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 12, title = "Œil rouge",
            mission = "Quand le capteur voit du rouge, allume la lumière en rouge.",
            hint = "Lance le programme, puis montre un objet rouge au capteur.",
            blocks = listOf(Opcode.whenStarted, Opcode.whenColor, Opcode.setLight, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red), on = listOf(MissionCondition.Sees(DetectedColor.red)))))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 13, title = "Secousse",
            mission = "Quand on secoue le hub, lumière orange, puis son « erreur ».",
            hint = "Commence par « quand le hub est secoué ». Lance, puis secoue le robot.",
            blocks = listOf(Opcode.whenStarted, Opcode.whenShaken, Opcode.setLight, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.orange), on = listOf(MissionCondition.Shaken)),
                               MissionStep(MissionAction.Sound(SoundId.error), on = listOf(MissionCondition.Shaken))))),
            threeStars = 2, twoStars = 3),
        AdventureLevel(
            id = 14, title = "Stop, obstacle !",
            mission = "Avance. Arrête-toi quand un objet est à moins de 5.",
            hint = "« Démarrer moteur A+B » roule sans fin. Puis attends que distance < 5, et arrête le moteur A+B.",
            blocks = listOf(Opcode.whenStarted, Opcode.whenDistanceBelow, Opcode.motorStart, Opcode.motorStop, Opcode.waitUntil, Opcode.distance, Opcode.compare),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.NearerThan(5.0)))))),
            threeStars = 5, twoStars = 6),
        AdventureLevel(
            id = 15, title = "Feu tricolore",
            mission = "Quand le capteur voit du vert, avance. Quand il voit du rouge, arrête-toi.",
            hint = "Fais deux petits programmes : un pour le vert, un pour le rouge. Choisis le moteur A+B.",
            blocks = listOf(Opcode.whenColor, Opcode.motorStart, Opcode.motorStop, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.Sees(DetectedColor.green))),
                               MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.Sees(DetectedColor.red)))))),
            threeStars = 2, twoStars = 4),
    ) }

    // MARK: Monde 4

    private val brain by lazy { listOf(
        AdventureLevel(
            id = 16, title = "Le choix",
            mission = "Sans arrêt : si le capteur voit du rouge, lumière rouge. Sinon, lumière verte.",
            hint = "Mets « si / sinon » dans « répéter indéfiniment ». Montre du rouge, puis enlève-le.",
            blocks = listOf(Opcode.whenStarted, Opcode.forever, Opcode.ifElse, Opcode.colorIs, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red), on = listOf(MissionCondition.Sees(DetectedColor.red))))),
                    MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.green), on = listOf(MissionCondition.SeesNot(DetectedColor.red)))))),
            threeStars = 5, twoStars = 6),
        AdventureLevel(
            id = 17, title = "Toujours plus vite",
            mission = "Avance 5 fois, chaque fois plus vite.",
            hint = "Dans la boucle : ajoute 20 à une variable, puis lance le moteur A+B avec cette variable comme vitesse.",
            blocks = listOf(Opcode.whenStarted, Opcode.motorRunForSeconds, Opcode.repeatTimes, Opcode.setVariable, Opcode.changeVariable, Opcode.variableValue),
            goals = listOf(MissionGoal.Accelerate(5)),
            threeStars = 4, twoStars = 5),
        AdventureLevel(
            id = 18, title = "Le coffre-fort",
            mission = "Joue le son « réussite » seulement si le bouton est pressé ET si le capteur voit du bleu.",
            hint = "Dans « attendre jusqu'à », mets le bloc « et » avec les deux conditions.",
            blocks = listOf(Opcode.whenStarted, Opcode.waitUntil, Opcode.isButtonPressed, Opcode.colorIs, Opcode.and, Opcode.or, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Sound(SoundId.success), on = listOf(MissionCondition.Button, MissionCondition.Sees(DetectedColor.blue)))))),
            rules = listOf(MissionRule(action = MissionAction.Sound(SoundId.success), onlyWhen = listOf(MissionCondition.Button, MissionCondition.Sees(DetectedColor.blue)))),
            threeStars = 5, twoStars = 6),
        AdventureLevel(
            id = 19, title = "Radar",
            mission = "Sans arrêt : si un objet est à moins de 4, recule. Sinon, avance.",
            hint = "Compare « distance » à 4 dans un bloc « si / sinon ». Garde des mouvements courts.",
            blocks = listOf(Opcode.whenStarted, Opcode.forever, Opcode.ifElse, Opcode.distance, Opcode.compare, Opcode.tankRunForSeconds),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Backward, on = listOf(MissionCondition.NearerThan(4.0))))),
                    MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.NotNearerThan(4.0)))))),
            threeStars = 6, twoStars = 7),
        AdventureLevel(
            id = 20, title = "Le grand explorateur",
            mission = "Bouton pressé : avance. Objet à moins de 5 : arrête-toi, lumière rouge, recule, puis son « réussite ».",
            hint = "Reprends le niveau « Stop, obstacle ! » et ajoute la suite après l'arrêt.",
            blocks = listOf(Opcode.whenStarted, Opcode.whenButton, Opcode.motorStart, Opcode.motorStop, Opcode.tankRunForSeconds, Opcode.setLight, Opcode.playSound,
                     Opcode.waitUntil, Opcode.distance, Opcode.compare),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.Button)), MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.NearerThan(5.0))),
                               MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Backward), MissionStep(MissionAction.Sound(SoundId.success))))),
            threeStars = 8, twoStars = 10),
    ) }
}

internal fun repeated(times: Int, steps: List<MissionStep>) = List(times) { steps }.flatten()
