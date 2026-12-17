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
| 5 | Confirmé | jusqu'à 6, 0,5 s au plus |
| 6 | Avancé | jusqu'à 8, 1 s au plus |
| 7 | Expert | jusqu'à 10, 1,5 s au plus |
| 8 | Maître | ≈ 3 s |
| 9 | Grand Maître | ≈ 5 s |
| 10 | Légende KBS | ≈ 9 s |

Sur un téléphone lent, les niveaux 5 à 7 peuvent atteindre leur limite de temps avant la profondeur
annoncée.

Aucun niveau ne joue d'erreur volontaire. Le hasard ne sert qu'à départager des coups de même valeur.
La force mesurée entre niveaux est dans [RAPPORT_DE_TESTS.md](RAPPORT_DE_TESTS.md). Aucune
équivalence avec un classement humain n'a été mesurée.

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
DataStore : réglages. Sauvegarde/restauration manuelle en JSON. Seules permissions : Bluetooth
(« Appareils à proximité » à partir d'Android 12). Aucun accès à Internet ni à la position, aucune collecte.

## Jeu par Bluetooth
Liaison RFCOMM sécurisée entre deux appareils déjà associés (`net/BluetoothLink.kt`). Les messages
(`engine/DuelLink.kt`) sont courts : un coup porte son rang et il n'est accepté que s'il est légal et
au bon tour. Celui qui crée la partie fait foi ; après une coupure, la version la plus avancée qui
prolonge la sienne est reprise. Chaque téléphone ne fait tomber que sa propre pendule.
