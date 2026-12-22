# Aventures : niveaux à débloquer

Validé le 2026-12-22.

**But.** Apprendre à programmer le robot par missions courtes, avec une carte à niveaux et des étoiles.

**Contenu.** 4 mondes de 5 niveaux : Premiers pas, Boucles, Capteurs, Cerveau. Chaque niveau a une mission,
un indice, une palette réduite et un barème.

**Victoire.** L'app juge ce que le programme fait, pas les blocs utilisés.
1 étoile = mission réussie ; 2 et 3 étoiles = peu de blocs (déclencheurs non comptés).
Une étoile suffit pour débloquer la suite. La meilleure note est gardée.

**Hors périmètre.** Vies, attente, achats, classement, éditeur de niveaux. Visuels 100 % originaux.

## Approches

- **Observer les commandes envoyées au robot (choisie)** : accepte toute solution qui marche, avec ou sans hub réel.
- Comparer à un programme modèle : simple, mais refuse les bonnes idées inattendues.
- Mesurer avec les capteurs du robot : le hub ne connaît pas sa position, donc impossible en général.

## Organisation

- `AppCore/Adventure/AdventureLevel.swift` : modèle d'un niveau et objectifs.
- `AppCore/Adventure/AdventureCatalog.swift` : les 20 niveaux.
- `AppCore/Adventure/MissionDevice.swift` : enveloppe `RobotDevice`, traduit les commandes en événements et suit la mission.
- `AppCore/Adventure/AdventureStore.swift` : étoiles et programmes de chaque niveau.
- `App/Views/AdventureViews.swift` : carte, panneau de mission, écran de victoire.

## Limites connues

- L'app ne voit pas le robot : un objectif « avance » veut dire « les moteurs A et B ont tourné ensemble ».
- Deux scripts parallèles qui pilotent chacun un moteur avec une durée ne sont pas reconnus comme « avance ».
- Les seuils de distance utilisent l'échelle brute du capteur (0 à 10), à confirmer sur le vrai hub.
