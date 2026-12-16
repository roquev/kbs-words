# Rapport de tests — KBS DAMES 1.1.0

État au 16 décembre 2026. Seuls les essais réellement exécutés figurent ici.

## Moteur de jeu
- 47 tests automatisés sur 47 réussis (dont la pendule : durées proposées, temps de réflexion de l'IA).
- Comptage des positions (« perft ») depuis le départ : internationales jusqu'à la profondeur 8
  (6 483 961), anglaises jusqu'à la profondeur 8.
- Recoupement avec un second générateur de coups écrit séparément : 38 727 positions, dont 10 409 avec
  prise, aucun écart.
- 134 défis : chaque solution est légale et son premier coup est confirmé par une seconde recherche.

## Force de l'IA (le niveau le plus élevé contre le niveau inférieur, sur ordinateur)

| Variante | Duel | Parties | Score du plus élevé | Temps de réflexion |
|---|---|---|---|---|
| Internationales | 2 contre 1 | 40 | 100 % | réel |
| Internationales | 3 contre 2 | 40 | 92,5 % | réel |
| Internationales | 4 contre 3 | 40 | 96,3 % | réel |
| Internationales | 5 contre 4 | 40 | 88,8 % | réel |
| Internationales | 6 contre 5 | 40 | 95,0 % | réel |
| Internationales | 7 contre 6 | 10 | 50,0 % | divisé par 10 |
| Internationales | 8 contre 7 | 8 | 68,8 % | divisé par 10 |
| Internationales | 10 contre 8 | 6 | 41,7 % | divisé par 10 |
| Anglaises | 4 contre 2 | 20 | 97,5 % | réel |
| Brésiliennes | 4 contre 2 | 20 | 100 % | réel |

Les niveaux 1 à 6 sont nettement échelonnés. **Pour les niveaux 7 à 10, ces mesures courtes ne
démontrent pas que chacun est plus fort que le précédent** : ils reçoivent plus de temps de calcul,
mais l'écart reste à mesurer sur de longues séries. Le niveau 9 n'a pas été mesuré.

## Application Android
Construite par GitHub Actions (APK et AAB signés avec la clé d'essai, aucune permission demandée).
Parcours automatique sur émulateurs en mode avion (`tools/smoke_test.py`) : partie contre l'IA avec
glisser-déposer, conseil, pause, rotation, reprise après arrêt forcé, abandon, analyse, duel, leçon,
défi, tournoi entre IA, choix des plateaux et des pions, et ouverture des autres écrans.

| Émulateur | Captures | Problèmes |
|---|---|---|
| Android 7 (API 24) | 31 | 0 |
| Android 9 (API 28) | 31 | 0 |
| Android 11 (API 30) | 31 | 0 |
| Android 15 (API 35) | 31 | 0 |

Version concernée : `dames-v1.2.0-essai.9` (application 1.2.0). Sur les quatre versions : la pendule par
coup tourne, repart après un coup, fait perdre à zéro, et l'IA de niveau 10 joue à temps avec 10 s par coup. Lors d'un premier essai, l'émulateur
Android 7 n'avait pas démarré avec une mémoire agrandie ; il garde désormais les réglages par défaut.

Les captures d'écran ont été relues à l'œil. Cette relecture a révélé des textes noirs sur fond noir
(dont la signature dans « À propos »), corrigés ensuite.

## Non exécuté
- Essai sur un vrai téléphone, redémarrage de l'appareil, TalkBack, mesure de batterie.
- Android 8, 10, 12, 13, 14 et 16 ; tablettes.
- Temps de réflexion de l'IA sur un téléphone.
- Bluetooth et Wi-Fi : non développés.
