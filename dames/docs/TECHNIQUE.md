# Documentation technique

## Modules
| Module | Contenu | Dépendances |
|---|---|---|
| `engine` | Kotlin pur : règles, position (masques de bits), partie, sauvegarde, IA, analyse, leçons, défis, tournois, statistiques | aucune (JUnit pour les tests) |
| `app` | Android : Jetpack Compose, MVVM, Room, DataStore, SoundPool | `engine` |

L'interface ne contient aucune règle : elle demande les coups légaux au moteur.

## Flux d'une partie
`GameViewModel` tient la `Game`. Une touche passe par `MoveBuilder` (saisie pas à pas d'une rafle).
L'IA calcule hors du fil d'affichage (`Dispatchers.Default`) avec une `Searcher` annulable. Chaque
coup déclenche une sauvegarde automatique ; la sauvegarde est rejouée coup par coup à la lecture et
protégée par une somme de contrôle.

## IA « Grand Maître KBS »
Alpha-bêta (negamax) avec approfondissement itératif, table de transposition Zobrist, tri des coups
(table, prises, promotions, coups « tueurs », historique), prolongation des prises, extension des
coups forcés. Évaluation : matériel, avance des pions, centre, bords, dernière rangée, équilibre,
mobilité, pions passés, grande diagonale.

| Niveau | Nom | Recherche |
|---|---|---|
| 1 | Débutant | 1 demi-coup, matériel seul |
| 2 | Facile | 2 demi-coups |
| 3 | Apprenti | 2 demi-coups + prises jusqu'au bout |
| 4 | Intermédiaire | 4 demi-coups |
| 5 | Confirmé | jusqu'à 6, 0,4 s au plus |
| 6 | Avancé | jusqu'à 8, 0,5 s au plus |
| 7 | Expert | jusqu'à 10, 0,8 s au plus |
| 8 | Maître | ≈ 1 s |
| 9 | Grand Maître | ≈ 1,5 s |
| 10 | Légende KBS | ≈ 2,5 s |

Ces durées sont celles de l'IA qui joue une partie (champ `Level.play`, version 1.4.0) : elles ne dépendent pas du
temps par coup choisi. Les conseils, la nulle et l'explication gardent la réflexion complète (`Level.millis` :
1,5 s pour le niveau 7, 3 s pour le 8, 5 s pour le 9, 9 s pour le 10), car la qualité y compte plus que la vitesse.

Sur un téléphone lent, les niveaux 5 à 7 peuvent atteindre leur limite de temps avant la profondeur
annoncée.

Aucun niveau ne joue d'erreur volontaire. Le hasard ne sert qu'à départager des coups de même valeur.
La force mesurée entre niveaux est dans [RAPPORT_DE_TESTS.md](RAPPORT_DE_TESTS.md). Aucune
équivalence avec un classement humain n'a été mesurée.

## Pendule, main passée, retour en arrière (1.4.0)
- **Temps par coup écoulé** : `Game.pass()` donne la main à l'adversaire sans coup joué. La dernière position est
  remplacée par la même position avec l'autre camp au trait, de sorte que `positions[i].turn` reste toujours le camp
  qui joue le coup `i` et que `positions.size == moves.size + 1`. `Game.passes` garde, pour chaque passe, le nombre de
  coups déjà joués. La sauvegarde (`SaveCodec`) écrit une ligne `P` à sa place et la relecture rejoue la passe.
  Six passes de suite (chaque camp compris) sans coup joué donnent une partie nulle (`Reason.IDLE`). Une passe est
  refusée si l'adversaire n'aurait aucun coup : le joueur garde alors la main et la pendule repart. Avec un temps par
  partie, un temps écoulé fait toujours perdre.
- **Bluetooth** : message `PASS <nombre de passes déjà faites>`. Le téléphone dont le temps est écoulé le joue sur sa
  partie et l'envoie ; l'autre le vérifie (bon camp, bon numéro) avant de passer à son tour ; sinon la partie de l'hôte
  est renvoyée aux deux téléphones. La version du protocole passe de 1 à 2 : un téléphone en version 1.3 refuse la liaison.
- **Retour en arrière** : `Game.rewound(n)` rejoue les `n` premiers coups et les passes qui s'y rattachent dans une
  nouvelle partie, sans toucher à l'original (un calcul de l'IA encore en cours est donc ignoré). Contre l'IA, le retour
  annule le dernier coup du joueur et la réponse de l'IA ; en duel, un seul coup. Pas de retour à deux téléphones ni
  en tournoi. Une partie avec retour en arrière n'est pas enregistrée dans les statistiques.
- **Deux Grands Maîtres** : mode `SPECTATE`, la même recherche des deux côtés, partie enregistrée dans la bibliothèque
  (sans profil, donc hors statistiques) pour pouvoir l'analyser.

## Analyseur
Chaque position de la partie est recalculée à profondeur 7 (au plus 1,5 s par coup). Les catégories
viennent de l'écart avec le meilleur coup (pion = 100) : ≤ 10 Excellent, ≤ 40 Bon, ≤ 100 Imprécision,
≤ 250 Erreur, au-delà Erreur décisive. C'est le jugement de ce moteur à cette profondeur, pas une
vérité absolue.

## Défis
`GenerateChallenges.kt` (dans les tests du moteur) joue des parties et tire des finales, puis ne garde
que les positions où un seul coup convient d'après le calcul. Pour « Sauver la partie », les autres
coups perdent de force ; le coup solution, lui, est seulement non perdant à l'horizon du calcul.
Certaines finales ne demandent que le premier coup.

## Données locales
Room `kbs_dames.db` : profils, parties, parties en cours, trophées, tournois, progression.
DataStore : réglages. Sauvegarde/restauration manuelle en JSON. Aucune permission Android, aucun
accès réseau, aucune collecte.
