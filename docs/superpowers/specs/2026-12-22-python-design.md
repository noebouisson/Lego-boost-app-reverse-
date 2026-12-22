# Mode Python et Aventures Python

Validé le 2026-12-22.

**But.** Passer des blocs au code, avec le même robot, la même simulation et une aventure dédiée.

**Contenu.** Un sélecteur Blocs / Python à l'accueil. Projets Python, éditeur coloré, raccourcis au-dessus du
clavier, messages d'erreur en français, et 20 niveaux (Premières lignes, Boucles, Capteurs, Fonctions).
Les étoiles dépendent du nombre de lignes, hors lignes vides et commentaires.

**Hors périmètre.** `import`, classes, fichiers, `input`, dictionnaires, compréhensions, exceptions.

## Approches

- **Petit interpréteur écrit en Swift (choisie)** : léger, hors ligne, arrêt immédiat, erreurs adaptées aux débutants.
- Embarquer CPython : langage complet, mais app bien plus lourde et programme bloqué difficile à arrêter.
- Générer du Python depuis les blocs : lecture seule, on n'apprend pas à écrire.

## Organisation

- `PythonEngine` : `Lexer`, `Parser`, `PythonMachine` (exécution), `PythonRunner` (pilotage), `CodeEditing`
  (coloration, indentation, raccourcis). Ne connaît que `RobotDevice`.
- `AppCore` : `PythonCatalog` (niveaux), `DocumentStore` (sauvegarde commune), `AdventureTrack` (blocs ou Python).
- `App` : `PythonEditorView`, `CodeEditor`, `ProjectGrid`.

Le jugement des missions réutilise `MissionDevice` tel quel.

## Limites connues

- `tourne` fait tourner les moteurs en sens opposés ; le côté réel dépend du montage.
- Bornes de sécurité : 200 appels imbriqués, 100 000 éléments par liste, 1 million de caractères par texte.
