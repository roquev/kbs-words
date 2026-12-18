# Architecture

- `engine` ne dépend pas d'Android : il se teste sur une machine virtuelle Java.
- `app` : un `AppViewModel` (réglages, navigation), un `GameViewModel` (partie, IA, chronomètre,
  sauvegarde automatique) et un `PuzzleViewModel` (défis). Interface Compose.
- Données : Room (profils, parties, mots, trophées, championnats, défis), DataStore (réglages),
  SQLite en lecture seule pour le dictionnaire.
- Lexiques `lex/*.kbslex` : graphe de mots compact (DAWG) et classe de fréquence de chaque mot.
- Génération des coups : algorithme d'Appel et Jacobson.
- IA : reçoit seulement ce qu'un joueur voit (`PlayerView`). Les niveaux diffèrent par le
  vocabulaire, la longueur des mots, la gestion du reliquat, la défense, la simulation et la fin de partie.
- Sauvegardes : texte versionné avec somme de contrôle CRC32 (détecte les fichiers abîmés ;
  ce n'est pas un chiffrement ni une protection contre une modification volontaire).
- Partie par Bluetooth (classique, RFCOMM, appareils déjà associés) : un message par ligne de texte.
  L'hôte est l'arbitre : il garde le sac et le dictionnaire de référence, vérifie chaque coup demandé par
  l'invité puis lui renvoie une vue où la graine, le sac et le chevalet de l'hôte sont masqués
  (`LinkMessage`, `LinkReferee`, `LinkMirror` dans `engine`, `LinkController` et `BluetoothPort` dans `app`).
  Une partie Bluetooth n'est pas sauvegardée pour être reprise ; après une coupure, « Reconnecter » sur les
  deux téléphones renvoie l'état complet. Chaque téléphone fait confiance à l'application de l'autre.
