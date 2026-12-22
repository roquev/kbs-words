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
- Réflexion de l'ordinateur en partie (1.7.0) : `AiLevel.playBudgetMs` donne le temps maximal de simulation des niveaux
  8, 9 et 10 (500, 800 et 1 300 ms au lieu de 1 200, 2 200 et 3 800 ms), `AiLevel.forPlay()` applique ce temps. Il ne
  dépend pas du temps par tour. `timeBudgetMs`, la valeur complète, reste dans la définition pour les mesures
  (`Arena`, avec `-Dkbs.slow=4` pour simuler un téléphone quatre fois plus lent). Les indices et l'analyse du Génie KBS
  n'utilisent pas ces niveaux. La génération des coups elle-même n'est pas bornée : elle fixe le plus long coup possible.
  La pause visible avant chaque coup passe de 900 à 500 ms (divisée par la vitesse des animations).
- Temps par tour : `GameViewModel.tick` compte les secondes ; à zéro, `pass()` joue un tour passé pour le joueur qui
  ne joue pas à temps, la partie continue et la main va à l'adversaire. Aucune défaite au temps n'existe dans ce jeu.
  Par Bluetooth, l'invité demande le passage à l'hôte comme pour un tour passé ordinaire, donc le protocole n'a pas changé
  (`LinkCodec.VERSION` reste 1).
- Deux Grands Maîtres : mode `SPECTATE` du `GameViewModel`, deux `PlayerState` d'ordinateur du même niveau (8 à 10).
  Le spectateur voit le chevalet de celui qui va jouer (`viewer = current`) ; `paused` retient le coup choisi
  jusqu'à la reprise ; trois allures règlent seulement la pause entre deux coups (5 s, 3 s, 0,9 s). Une partie
  terminée est gardée sous le profil 0 (aucune statistique, aucun trophée) pour être revue avec les chevalets ;
  l'analyse n'y est pas proposée, elle compare les coups des joueurs humains. Une partie en cours n'est pas sauvegardée.
- Sauvegardes : texte versionné avec somme de contrôle CRC32 (détecte les fichiers abîmés ;
  ce n'est pas un chiffrement ni une protection contre une modification volontaire).
- Partie par Bluetooth (classique, RFCOMM, appareils déjà associés) : un message par ligne de texte.
  L'hôte est l'arbitre : il garde le sac et le dictionnaire de référence, vérifie chaque coup demandé par
  l'invité puis lui renvoie une vue où la graine, le sac et le chevalet de l'hôte sont masqués
  (`LinkMessage`, `LinkReferee`, `LinkMirror` dans `engine`, `LinkController` et `BluetoothPort` dans `app`).
  Une partie Bluetooth n'est pas sauvegardée pour être reprise ; après une coupure, « Reconnecter » sur les
  deux téléphones renvoie l'état complet. Chaque téléphone fait confiance à l'application de l'autre.
