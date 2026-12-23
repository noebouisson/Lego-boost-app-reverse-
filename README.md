# Blockwork

App iPad et Android de programmation visuelle par blocs pour un hub robotique Bluetooth
compatible « LEGO Wireless Protocol 3.0 » (documentation publique :
https://lego.github.io/lego-ble-wireless-protocol-docs/).

Projet indépendant, sans lien avec le groupe LEGO. Aucun code ni asset tiers.

## Installer sur un iPad

Il faut un Mac avec Xcode 16 ou plus récent.

1. Ouvre `Blockwork.xcodeproj`.
2. Sélectionne la cible **Blockwork**, onglet **Signing & Capabilities**, et choisis ton équipe
   (un identifiant Apple gratuit suffit). Remplace l'identifiant `com.example.blockwork` par le tien.
3. Branche l'iPad en USB, déverrouille-le, accepte « Faire confiance à cet ordinateur ».
   Sur l'iPad : Réglages → Confidentialité et sécurité → **Mode développeur** → activer, puis redémarrer.
4. Choisis l'iPad comme destination dans Xcode, puis ⌘R.
5. Au premier lancement, sur l'iPad : Réglages → Général → VPN et gestion de l'appareil → faire confiance
   à ton certificat de développeur.

Sans iPad, choisis un simulateur iPad : l'app démarre en mode simulation (faux hub).

## Installer sur Android

Téléphone ou tablette, Android 8 ou plus récent. Aucun ordinateur nécessaire.

1. Sur l'appareil, ouvre la page
   [Version Android](https://github.com/noebouisson/Lego-boost-app-reverse-/releases/tag/android-latest)
   et télécharge `Blockwork.apk`.
2. Ouvre le fichier et accepte l'installation d'« applications inconnues » pour ton navigateur.
3. Dans l'app, touche **Connecter** : choisis **Simulation**, ou **Hub réel** et accepte l'autorisation Bluetooth.

La clé `android/app/blockwork.keystore` est publique : elle permet d'installer une mise à jour par-dessus
l'ancienne version, mais ne prouve pas l'origine de l'app. À remplacer avant toute publication sur une boutique.

## Lancer les tests

```sh
cd Packages/BoostCore
swift test
```

Ou dans Xcode : ouvrir `Packages/BoostCore/Package.swift`, puis ⌘U.

Le glisser-déposer et le changement de langue sont essayés sur un iPad simulé par
`.github/workflows/build-ipad.yml` ; les essais sont dans `UITests/`.

Version Android (Java 17 suffit, sans les outils Android) :

```sh
cd android
./gradlew -PcoreOnly :core:test
```

L'app Android est compilée puis essayée sur trois appareils simulés par
`.github/workflows/build-android.yml` ; le parcours est dans `android/e2e/essai.py`.

## Mode Aventures

20 niveaux en blocs et 20 niveaux Python, en 4 mondes chacun. L'app juge ce que le programme fait faire au robot, pas l'écriture du programme.
Les niveaux sont dans `Packages/BoostCore/Sources/AppCore/Adventure/` (`AdventureCatalog.swift` et `PythonCatalog.swift`).

## Mode Python

Un petit interpréteur maison : variables, calculs, textes, listes, `if`, `for`, `while`, `def`, `print`.
Pas de `import`, de classes, de dictionnaires ni de fichiers. Les commandes du robot sont dans
`Packages/BoostCore/Sources/PythonEngine/RobotLibrary.swift`, et l'aide est dans l'app (bouton « ? »).

## Français et anglais

Le bouton **Français / English** de l'accueil change toute l'app. Au premier lancement, l'app suit la langue de l'appareil.
Chaque texte est écrit dans les deux langues là où il sert : `tr("Lancer", "Run")`.
En Python, `robot.avance(2)` et `robot.forward(2)` marchent tous les deux, quelle que soit la langue de l'app.

## Organisation

| Dossier | Contenu |
|---|---|
| `Packages/BoostCore/Sources/Localization` | Choix de la langue, textes en français et en anglais |
| `Packages/BoostCore/Sources/HubLink` | Couche BLE : codec du protocole, Bluetooth, faux hub, session |
| `Packages/BoostCore/Sources/BlockEngine` | Modèle des blocs, catalogue, interpréteur, opérations d'édition |
| `Packages/BoostCore/Sources/PythonEngine` | Interpréteur Python, erreurs pour débutants, aide à la saisie |
| `Packages/BoostCore/Sources/AppCore` | Pont moteur ↔ BLE, sauvegarde des projets, calcul des cibles de dépôt |
| `App` | App SwiftUI : accueil, éditeur, palette, connexion, sons |
| `android/core` | Les mêmes couches, réécrites en Kotlin, avec les mêmes tests |
| `android/app` | App Android (Jetpack Compose) et Bluetooth Android |

## Points du protocole non couverts par la doc officielle

Repérés dans le code par la mention « NON DOCUMENTÉ » (`LWPConstants.swift`) :

- numéros de mode du capteur couleur/distance (mode 8) et du capteur d'inclinaison (mode 0) ;
- unité de la distance (échelle brute 0 à 10) ;
- correspondance numéro → teinte pour la LED et le capteur de couleur ;
- détection de secousse, déduite d'une variation rapide de l'inclinaison.

À la connexion, la session interroge le nom de chaque mode utilisé et écrit un
avertissement dans le journal s'il ne correspond pas à celui attendu.
