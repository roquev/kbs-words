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
- Partie par Bluetooth (classique, RFCOMM, appareils déjà associés) : un message par ligne de texte, de 2 à 4
  téléphones (1.8.0). L'hôte est l'arbitre : il garde le sac et le dictionnaire de référence, accueille jusqu'à
  trois invités sur une même prise d'écoute (salle d'attente, puis « Commencer la partie »), vérifie chaque coup
  demandé par un invité puis envoie à chacun une vue où la graine, le sac et les chevalets des autres sont
  masqués (`LinkMessage`, `LinkReferee`, `LinkMirror`, `LinkRoom` dans `engine`, `LinkController` et
  `BluetoothPort` dans `app`). Chaque invité n'est relié qu'à l'hôte, jamais aux autres invités ; la place d'un
  invité vient de sa connexion, jamais d'un champ du message, donc un invité ne peut pas jouer pour un autre.
  Les invités sont placés dans l'ordre d'arrivée (places 1 à 3) ; les noms sont rendus uniques par l'hôte.
  Une partie Bluetooth n'est pas sauvegardée pour être reprise. Un invité coupé est marqué absent : la partie
  continue, l'hôte s'arrête seulement quand c'est à lui de jouer, et l'invité revient avec son nom en touchant
  « Reconnecter » (l'hôte lui renvoie l'état complet). L'hôte peut ne plus attendre un absent (son tour est alors
  passé à chaque fois) ; un invité qui quitte la partie est traité de même. L'abandon d'un joueur termine la
  partie pour tous, comme en multijoueur local. Compatibilité : le numéro de protocole reste 1 ; la 1.8 ajoute
  des champs en fin de ligne (`HELLO` : fonctions, `START` : place) et deux messages (`ROOM`, `NOTICE`) que les
  versions 1.6 et 1.7 ignorent, donc une 1.6 ou 1.7 peut jouer à deux avec une 1.8 (jamais à trois ou quatre).
  Chaque téléphone fait confiance à l'application de l'autre.

## Règle « mot inexistant = tour perdu » (1.8.0)

- Moteur : `Game.penalize(mots)` note un tour de type PASS avec les mots refusés dans `words` et **sans** `placements` (le plateau rejoué par `boardBefore` n'en contient donc rien), 0 point, `scoreless++` ; la partie peut se terminer par tours sans point comme avec des passes.
- Seule l'erreur `INVALID_WORD` est punie ; une règle enfreinte (mot hors de l'étoile, lettres non alignées…) reste refusée sans pénalité.
- Bluetooth : le champ final de `START` (5e champ, `1` ou `0`) porte le choix de l'hôte. Les versions 1.6 et 1.7 l'ignorent : face à elles, le mot reste simplement refusé. L'arbitre (`LinkReferee.receive(..., strict)`) applique la pénalité sur la partie de l'hôte ; l'invité envoie donc aussi un mot inexistant (il ne le bloque plus lui-même) quand la règle est active.
- Réglages : `strictWords` (dernier choix), `linkCoach` (conseil après son propre mot en Bluetooth, éteint au départ, propre à chaque téléphone ; l'invité retrouve le plateau et le chevalet d'avant son tour dans l'historique).
