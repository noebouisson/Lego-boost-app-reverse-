# Version Android

Validé le 2026-12-22.

**But.** La même app que sur iPad, pour téléphones et tablettes Android 8 ou plus récents, en paysage.
Projets en blocs et en Python, 40 niveaux, robot réel et simulation. Installation par un fichier APK.

**Hors périmètre.** Boutique d'apps, transfert des projets ou des étoiles entre iPad et Android.

## Approches

- **Réécriture en Kotlin (choisie)** : app Android normale, légère ; deux versions à maintenir.
- Partager le moteur Swift : un seul moteur, mais outils encore jeunes et app plus lourde.
- Version web : pas de Bluetooth sur iPad, et moins fiable hors ligne.

## Organisation

- `android/core` : hub, blocs, Python, aventures. Kotlin pur, testé sans Android. Suit la version Swift fichier par
  fichier : toute correction dans l'une doit être reportée dans l'autre.
- `android/app` : écrans Compose et Bluetooth.

## Limites connues

- Bluetooth essayé sans robot : seulement la demande d'autorisation et la recherche.
- Pas encore essayé sur un appareil physique.
