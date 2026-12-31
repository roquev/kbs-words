# KBS WORDS – L'Empire des Mots

Jeu de lettres Android hors connexion. Une création originale de **K.B.SYLVESTRE**.

> Plus qu'un jeu de lettres. L'intelligence a son empire.

## Contenu

- Plateau 15 × 15, sac commun, jokers, échange, passe, bonus de 50 points, temps par tour facultatif (de 2 secondes à 5 minutes ;
  quand il s'écoule, le tour est passé et la main va à l'adversaire, la partie continue).
- 9 décors de plateau (dont « Couleurs de l'application ») et 12 couleurs de lettres au choix.
- Chevalet : glisser une lettre le long de la rangée pour la ranger, ou toucher deux lettres pour les échanger.
- Solo contre 10 niveaux d'IA (réflexion de l'ordinateur limitée à environ 0,5 s, 0,8 s et 1,3 s aux niveaux 8, 9 et 10, quel que soit le temps par tour), duel et parties de 2 à 4 sur le même appareil, championnat (élimination ou groupes).
- « Regarder deux Grands Maîtres » : deux ordinateurs de niveau 8, 9 ou 10 jouent l'un contre l'autre ; le spectateur voit le chevalet de celui qui joue, peut mettre en pause, régler l'allure, demander pourquoi un coup a été choisi, puis revoir la partie avec les chevalets.
- Partie de 2 à 4 téléphones par Bluetooth : l'hôte garde le sac et vérifie chaque coup, chacun ne voit que son chevalet ; salle d'attente, retour d'un joueur déconnecté.
- Règle au choix au lancement d'une partie : un mot qui n'existe pas fait perdre le tour (0 point, la main passe) au lieu d'être simplement refusé. En Bluetooth, c'est l'hôte qui la choisit pour tous.
- Conseil « il y avait mieux » après son mot : jamais en Bluetooth par défaut, au choix sur chaque téléphone (les autres joueurs n'en voient rien).
- Entraînement, défis quotidiens, dictionnaire, Génie KBS, Mémoire des mots, profils, Panthéon KBS.
- Français, anglais et espagnol pour le jeu ; interface en français.
- Français : environ 1,38 million de formes (Grammalecte et Wiktionnaire), avec définitions ; liste proche mais distincte de l'Officiel du Scrabble.
- « Mes mots » : depuis le dictionnaire, le joueur ajoute un mot absent ; il est accepté au jeu, jamais proposé par l'ordinateur.
- Seule permission Android : le Bluetooth (« Appareils à proximité » sous Android 12 et plus), pour jouer entre téléphones. Ni Internet, ni localisation, ni compte, ni serveur.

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

- Jeu en réseau par Wi-Fi ou Internet (seul le Bluetooth, entre 2 à 4 téléphones déjà associés, est inclus).
- Interface en anglais et en espagnol.
- Définitions en français : les sources embarquées fournissent des synonymes, pas de définitions.
- Listes officielles de compétition (ODS, etc.) : les dictionnaires sont des ressources libres.
- Navigation complète du plateau case par case avec TalkBack.

Crédits et licences : `app/src/main/assets/LICENCES.txt` (aussi visibles dans l'application).
Avant une publication commerciale, faites vérifier par un juriste le nom, la disposition classique
des cases et les licences des dictionnaires.
