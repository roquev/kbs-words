# KBS WORDS – L'Empire des Mots

Jeu de lettres Android hors connexion. Une création originale de **K.B.SYLVESTRE**.

> Plus qu'un jeu de lettres. L'intelligence a son empire.

## Contenu

- Plateau 15 × 15, sac commun, jokers, échange, passe, bonus de 50 points, chronomètre facultatif.
- 9 décors de plateau (dont « Couleurs de l'application ») et 6 modèles de lettres au choix.
- Chevalet : glisser une lettre le long de la rangée pour la ranger, ou toucher deux lettres pour les échanger.
- Solo contre 10 niveaux d'IA, duel et parties de 2 à 4 sur le même appareil, championnat (élimination ou groupes).
- Entraînement, défis quotidiens, dictionnaire, Génie KBS, Mémoire des mots, profils, Panthéon KBS.
- Français, anglais et espagnol pour le jeu ; interface en français.
- Français : environ 1,38 million de formes (Grammalecte et Wiktionnaire), avec définitions ; liste proche mais distincte de l'Officiel du Scrabble.
- « Mes mots » : depuis le dictionnaire, le joueur ajoute un mot absent ; il est accepté au jeu, jamais proposé par l'ordinateur.
- Aucune permission Android, aucun compte, aucun serveur.

## Organisation

| Dossier | Rôle |
|---|---|
| `engine/` | Règles, génération des coups, IA, championnat, défis (Kotlin pur, testé) |
| `app/` | Application Android (Jetpack Compose, Room, DataStore) |
| `tools/` | Construction des dictionnaires, ressources graphiques et sonores, tests |
| `brand/` | Logo original et déclinaisons |
| `docs/` | Installation, compilation, signature, technique, rapport de tests |

## Démarrer

Voir [la compilation](docs/COMPILATION.md), [l'installation](docs/INSTALLATION.md),
[la clé de signature](docs/SIGNATURE.md) et [le rapport de tests](docs/RAPPORT_DE_TESTS.md).

## Ce qui n'est pas inclus

- Jeu en réseau (Bluetooth, Wi-Fi ou Internet).
- Interface en anglais et en espagnol.
- Définitions en français : les sources embarquées fournissent des synonymes, pas de définitions.
- Listes officielles de compétition (ODS, etc.) : les dictionnaires sont des ressources libres.
- Navigation complète du plateau case par case avec TalkBack.

Crédits et licences : `app/src/main/assets/LICENCES.txt` (aussi visibles dans l'application).
Avant une publication commerciale, faites vérifier par un juriste le nom, la disposition classique
des cases et les licences des dictionnaires.
