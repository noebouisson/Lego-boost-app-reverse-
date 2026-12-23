package fr.blockwork.app

import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.Opcode
import fr.blockwork.blocks.SoundId
import fr.blockwork.i18n.perLanguage
import fr.blockwork.i18n.tr

/** Les niveaux en blocs. */
object AdventureCatalog {

    val worlds: List<AdventureWorld> by perLanguage { listOf(
        AdventureWorld(id = 1, title = tr("Premiers pas", "First steps"), levels = firstSteps),
        AdventureWorld(id = 2, title = tr("Boucles", "Loops"), levels = loops),
        AdventureWorld(id = 3, title = tr("Capteurs", "Sensors"), levels = sensors),
        AdventureWorld(id = 4, title = tr("Cerveau", "Brain"), levels = brain),
    ) }

    val levels: List<AdventureLevel> by perLanguage { worlds.flatMap { it.levels } }

    // MARK: Monde 1

    private val firstSteps by perLanguage { listOf(
        AdventureLevel(
            id = 1, title = tr("En route !", "Let's go!"),
            mission = tr("Fais avancer ton robot.", "Make your robot go forward."),
            hint = tr("Dans Actions, prends « rouler ». Colle-le après « au démarrage ».", "In Actions, take “drive”. Snap it after “when started”."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward)))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 2, title = tr("Feu vert", "Green light"),
            mission = tr("Avance pendant 2 secondes, puis allume la lumière en vert.", "Go forward for 2 seconds, then turn the light green."),
            hint = tr("Touche le nombre du bloc « rouler » pour changer la durée.", "Tap the number in the “drive” block to change the duration."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, seconds = 1.7..2.5), MissionStep(MissionAction.Light(LightColor.green))))),
            threeStars = 2, twoStars = 3),
        AdventureLevel(
            id = 3, title = tr("Marche arrière", "Reverse"),
            mission = tr("Avance, joue un bip, puis recule.", "Go forward, play a beep, then go backward."),
            hint = tr("Pour reculer, mets les deux vitesses en négatif, par exemple -50.", "To go backward, make both speeds negative, for example -50."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Sound(SoundId.beep)), MissionStep(MissionAction.Backward)))),
            threeStars = 3, twoStars = 4),
        AdventureLevel(
            id = 4, title = tr("Virage", "Turning"),
            mission = tr("Avance, tourne, puis avance encore.", "Go forward, turn, then go forward again."),
            hint = tr("Le robot tourne quand les vitesses A et B sont différentes.", "The robot turns when speeds A and B are different."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.tankRunForDegrees),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn), MissionStep(MissionAction.Forward)))),
            threeStars = 3, twoStars = 4),
        AdventureLevel(
            id = 5, title = tr("Le petit spectacle", "The little show"),
            mission = tr("Lumière bleue. Attends 1 seconde. Lumière rouge. Puis joue le son « réussite ».", "Blue light. Wait 1 second. Red light. Then play the “success” sound."),
            hint = tr("Le bloc « attendre » est dans Contrôle.", "The “wait” block is in Control."),
            blocks = listOf(Opcode.whenStarted, Opcode.setLight, Opcode.playSound, Opcode.wait),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.blue)), MissionStep(MissionAction.Light(LightColor.red), pauseBefore = 0.9),
                               MissionStep(MissionAction.Sound(SoundId.success))))),
            threeStars = 4, twoStars = 5),
    ) }

    // MARK: Monde 2

    private val loops by perLanguage { listOf(
        AdventureLevel(
            id = 6, title = tr("Clignotant", "Blinker"),
            mission = tr("Lumière rouge, puis éteinte, 4 fois. Attends une demi-seconde entre chaque changement.", "Light red, then off, 4 times. Wait half a second between changes."),
            hint = tr("Mets 4 blocs dans « répéter 4 fois » : rouge, attendre, éteinte, attendre.", "Put 4 blocks in “repeat 4 times”: red, wait, off, wait."),
            blocks = listOf(Opcode.whenStarted, Opcode.setLight, Opcode.wait, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Light(LightColor.off), pauseBefore = 0.4))))),
            threeStars = 5, twoStars = 8),
        AdventureLevel(
            id = 7, title = tr("Aller-retour", "Back and forth"),
            mission = tr("Avance puis recule, 3 fois de suite.", "Go forward then backward, 3 times in a row."),
            hint = tr("Construis un seul aller-retour, puis mets-le dans « répéter ».", "Build a single back and forth, then put it in “repeat”."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(3, listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Backward))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 8, title = tr("Le carré", "The square"),
            mission = tr("Dessine un carré : avance puis tourne, 4 fois.", "Draw a square: go forward then turn, 4 times."),
            hint = tr("Un carré, c'est 4 fois la même chose : un côté, puis un coin.", "A square is the same thing 4 times: a side, then a corner."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.tankRunForDegrees, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Turn))))),
            threeStars = 3, twoStars = 5),
        AdventureLevel(
            id = 9, title = tr("L'alarme", "The alarm"),
            mission = tr("Lumière rouge, bip, lumière bleue, bip. Le tout 4 fois.", "Red light, beep, blue light, beep. All of it 4 times."),
            hint = tr("Il faut 4 blocs dans la boucle.", "You need 4 blocks in the loop."),
            blocks = listOf(Opcode.whenStarted, Opcode.setLight, Opcode.playSound, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(4, listOf(MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Sound(SoundId.beep)),
                                           MissionStep(MissionAction.Light(LightColor.blue)), MissionStep(MissionAction.Sound(SoundId.beep)))))),
            threeStars = 5, twoStars = 9),
        AdventureLevel(
            id = 10, title = tr("Boucle dans la boucle", "Loop in a loop"),
            mission = tr("Avance 3 fois, puis joue un double bip. Fais tout ça 2 fois.", "Go forward 3 times, then play a double beep. Do all that 2 times."),
            hint = tr("Une boucle peut contenir une autre boucle.", "A loop can hold another loop."),
            blocks = listOf(Opcode.whenStarted, Opcode.tankRunForSeconds, Opcode.playSound, Opcode.repeatTimes),
            goals = listOf(MissionGoal.Sequence(repeated(2, repeated(3, listOf(MissionStep(MissionAction.Forward))) + listOf(MissionStep(MissionAction.Sound(SoundId.doubleBeep)))))),
            threeStars = 4, twoStars = 6),
    ) }

    // MARK: Monde 3

    private val sensors by perLanguage { listOf(
        AdventureLevel(
            id = 11, title = tr("Bouton magique", "Magic button"),
            mission = tr("Quand on appuie sur le bouton du hub, joue le son « robot ».", "When the hub button is pressed, play the “robot” sound."),
            hint = tr("Commence par le déclencheur « quand le bouton est pressé ».", "Start with the “when the button is pressed” trigger."),
            blocks = listOf(Opcode.whenStarted, Opcode.whenButton, Opcode.playSound, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Sound(SoundId.robot), on = listOf(MissionCondition.Button))))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 12, title = tr("Œil rouge", "Red eye"),
            mission = tr("Quand le capteur voit du rouge, allume la lumière en rouge.", "When the sensor sees red, turn the light red."),
            hint = tr("Lance le programme, puis montre un objet rouge au capteur.", "Run the program, then show a red object to the sensor."),
            blocks = listOf(Opcode.whenStarted, Opcode.whenColor, Opcode.setLight, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red), on = listOf(MissionCondition.Sees(DetectedColor.red)))))),
            threeStars = 1, twoStars = 2),
        AdventureLevel(
            id = 13, title = tr("Secousse", "Shake it"),
            mission = tr("Quand on secoue le hub, lumière orange, puis son « erreur ».", "When the hub is shaken, orange light, then the “error” sound."),
            hint = tr("Commence par « quand le hub est secoué ». Lance, puis secoue le robot.", "Start with “when the hub is shaken”. Press Run, then shake the robot."),
            blocks = listOf(Opcode.whenStarted, Opcode.whenShaken, Opcode.setLight, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.orange), on = listOf(MissionCondition.Shaken)),
                               MissionStep(MissionAction.Sound(SoundId.error), on = listOf(MissionCondition.Shaken))))),
            threeStars = 2, twoStars = 3),
        AdventureLevel(
            id = 14, title = tr("Stop, obstacle !", "Stop, obstacle!"),
            mission = tr("Avance. Arrête-toi quand un objet est à moins de 5.", "Go forward. Stop when an object is closer than 5."),
            hint = tr("« Démarrer moteur A+B » roule sans fin. Puis attends que distance < 5, et arrête le moteur A+B.", "“Start motor A+B” drives forever. Then wait until distance < 5, and stop motor A+B."),
            blocks = listOf(Opcode.whenStarted, Opcode.whenDistanceBelow, Opcode.motorStart, Opcode.motorStop, Opcode.waitUntil, Opcode.distance, Opcode.compare),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward), MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.NearerThan(5.0)))))),
            threeStars = 5, twoStars = 6),
        AdventureLevel(
            id = 15, title = tr("Feu tricolore", "Traffic light"),
            mission = tr("Quand le capteur voit du vert, avance. Quand il voit du rouge, arrête-toi.", "When the sensor sees green, go forward. When it sees red, stop."),
            hint = tr("Fais deux petits programmes : un pour le vert, un pour le rouge. Choisis le moteur A+B.", "Make two small programs: one for green, one for red. Choose motor A+B."),
            blocks = listOf(Opcode.whenColor, Opcode.motorStart, Opcode.motorStop, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.Sees(DetectedColor.green))),
                               MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.Sees(DetectedColor.red)))))),
            threeStars = 2, twoStars = 4),
    ) }

    // MARK: Monde 4

    private val brain by perLanguage { listOf(
        AdventureLevel(
            id = 16, title = tr("Le choix", "The choice"),
            mission = tr("Sans arrêt : si le capteur voit du rouge, lumière rouge. Sinon, lumière verte.", "Forever: if the sensor sees red, red light. Otherwise, green light."),
            hint = tr("Mets « si / sinon » dans « répéter indéfiniment ». Montre du rouge, puis enlève-le.", "Put “if / else” in “repeat forever”. Show something red, then take it away."),
            blocks = listOf(Opcode.whenStarted, Opcode.forever, Opcode.ifElse, Opcode.colorIs, Opcode.setLight),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.red), on = listOf(MissionCondition.Sees(DetectedColor.red))))),
                    MissionGoal.Sequence(listOf(MissionStep(MissionAction.Light(LightColor.green), on = listOf(MissionCondition.SeesNot(DetectedColor.red)))))),
            threeStars = 5, twoStars = 6),
        AdventureLevel(
            id = 17, title = tr("Toujours plus vite", "Faster and faster"),
            mission = tr("Avance 5 fois, chaque fois plus vite.", "Go forward 5 times, faster each time."),
            hint = tr("Dans la boucle : ajoute 20 à une variable, puis lance le moteur A+B avec cette variable comme vitesse.", "In the loop: add 20 to a variable, then run motor A+B with that variable as the speed."),
            blocks = listOf(Opcode.whenStarted, Opcode.motorRunForSeconds, Opcode.repeatTimes, Opcode.setVariable, Opcode.changeVariable, Opcode.variableValue),
            goals = listOf(MissionGoal.Accelerate(5)),
            threeStars = 4, twoStars = 5),
        AdventureLevel(
            id = 18, title = tr("Le coffre-fort", "The safe"),
            mission = tr("Joue le son « réussite » seulement si le bouton est pressé ET si le capteur voit du bleu.", "Play the “success” sound only if the button is pressed AND the sensor sees blue."),
            hint = tr("Dans « attendre jusqu'à », mets le bloc « et » avec les deux conditions.", "In “wait until”, put the “and” block with both conditions."),
            blocks = listOf(Opcode.whenStarted, Opcode.waitUntil, Opcode.isButtonPressed, Opcode.colorIs, Opcode.and, Opcode.or, Opcode.playSound),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Sound(SoundId.success), on = listOf(MissionCondition.Button, MissionCondition.Sees(DetectedColor.blue)))))),
            rules = listOf(MissionRule(action = MissionAction.Sound(SoundId.success), onlyWhen = listOf(MissionCondition.Button, MissionCondition.Sees(DetectedColor.blue)))),
            threeStars = 5, twoStars = 6),
        AdventureLevel(
            id = 19, title = "Radar",
            mission = tr("Sans arrêt : si un objet est à moins de 4, recule. Sinon, avance.", "Forever: if an object is closer than 4, go backward. Otherwise, go forward."),
            hint = tr("Compare « distance » à 4 dans un bloc « si / sinon ». Garde des mouvements courts.", "Compare “distance” with 4 in an “if / else” block. Keep the moves short."),
            blocks = listOf(Opcode.whenStarted, Opcode.forever, Opcode.ifElse, Opcode.distance, Opcode.compare, Opcode.tankRunForSeconds),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Backward, on = listOf(MissionCondition.NearerThan(4.0))))),
                    MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.NotNearerThan(4.0)))))),
            threeStars = 6, twoStars = 7),
        AdventureLevel(
            id = 20, title = tr("Le grand explorateur", "The great explorer"),
            mission = tr("Bouton pressé : avance. Objet à moins de 5 : arrête-toi, lumière rouge, recule, puis son « réussite ».", "Button pressed: go forward. Object closer than 5: stop, red light, go backward, then the “success” sound."),
            hint = tr("Reprends le niveau « Stop, obstacle ! » et ajoute la suite après l'arrêt.", "Start from the “Stop, obstacle!” level and add the rest after the stop."),
            blocks = listOf(Opcode.whenStarted, Opcode.whenButton, Opcode.motorStart, Opcode.motorStop, Opcode.tankRunForSeconds, Opcode.setLight, Opcode.playSound,
                     Opcode.waitUntil, Opcode.distance, Opcode.compare),
            goals = listOf(MissionGoal.Sequence(listOf(MissionStep(MissionAction.Forward, on = listOf(MissionCondition.Button)), MissionStep(MissionAction.Stopped, on = listOf(MissionCondition.NearerThan(5.0))),
                               MissionStep(MissionAction.Light(LightColor.red)), MissionStep(MissionAction.Backward), MissionStep(MissionAction.Sound(SoundId.success))))),
            threeStars = 8, twoStars = 10),
    ) }
}

internal fun repeated(times: Int, steps: List<MissionStep>) = List(times) { steps }.flatten()
