# Mode anglais

Validé le 2026-12-23.

**But.** Toute l'app en français ou en anglais, sur iPad et Android : écrans, blocs, 40 niveaux, aide, erreurs, commandes Python.

**Choix de la langue.** Bouton « Français / English » sur l'accueil. Au premier lancement : français si l'appareil est en
français, sinon anglais. Le choix est gardé (clé `langue`, valeurs `fr` et `en`).

## Textes

- `tr("français", "anglais")` : les deux textes côte à côte, à l'endroit où ils servent. Impossible d'en oublier un.
- `PerLanguage` (Swift) et `perLanguage` (Kotlin) : catalogues construits une fois par langue. Un texte rangé dans une
  constante resterait figé dans la première langue.
- Les noms de dossiers et de réglages enregistrés ne se traduisent pas : projets et étoiles sont gardés.
- Virgule en français, point en anglais pour les nombres.

## Python

- Le moteur travaille avec les noms français ; `RobotLibrary` donne les noms anglais des commandes, paramètres et choix.
- Les deux langues marchent toujours, pour que les anciens programmes continuent de tourner.
- `robot.couleur()` rend « rouge », `robot.color()` rend « red ».
- Un programme déjà écrit n'est pas traduit.

## Limites connues

- Les lignes déjà écrites dans le journal du hub restent dans la langue du moment.
