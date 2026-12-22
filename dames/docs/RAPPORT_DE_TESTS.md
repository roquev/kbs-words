# Rapport de tests — KBS DAMES 1.4.0

État au 22 décembre 2026. Seuls les essais réellement exécutés figurent ici. Les parties « version 1.4.0 »
décrivent ce qui a changé ; le reste du rapport (moteur, force de l'IA, parcours général) date de la version 1.2.0
et n'a pas été remesuré, sauf mention contraire.

## Version 1.4.0 — ce qui a été exécuté

### Moteur de jeu (sur ordinateur)
- 65 tests automatisés sur 65 réussis, dont 11 nouveaux (`PassTest`) : temps par coup de 2, 3 et 5 s proposés ;
  la main passe à l'adversaire sans fin de partie ; sauvegarde et relecture d'une partie avec des mains passées
  (3 variantes × 20 parties tirées au sort) ; six temps écoulés de suite donnent une partie nulle ; une passe est
  refusée si l'adversaire n'aurait aucun coup ; retour en arrière identique à la position d'origine à chaque coup
  (3 variantes) ; passe transmise par Bluetooth (message vérifié, refusé si rejoué ou hors de son tour) ; réflexion de
  l'IA en partie plafonnée, réflexion des conseils inchangée.
- Les mêmes 65 tests ont été rejoués par GitHub Actions (`gradle :engine:test`) avant la construction de l'APK.

### Vitesse et force de l'IA (mesures sur ordinateur, dames internationales)
Réflexion en partie plafonnée : niveau 8 à 1 s, niveau 9 à 1,5 s (avant : 5 s), niveau 10 à 2,5 s (avant : 9 s), niveau 7 à
0,8 s, niveau 6 à 0,5 s, niveau 5 à 0,4 s, niveaux 1 à 4 de 0,3 à 0,5 s. Elle ne dépend plus du temps par coup choisi
(avec 1 ou 2 minutes par coup, l'IA joue aussi vite). Pause minimale avant d'afficher un coup : 0,4 s (avant : 0,65 s).
Ce que cela coûte, mesuré :

| Mesure | Ancien réglage | Nouveau réglage |
|---|---|---|
| Niveau 9, profondeur de calcul moyenne (12 positions de milieu de partie) | 10,1 | 9,3 |
| Niveau 9, temps moyen par coup (mêmes positions) | 4 679 ms | 1 364 ms |
| Niveau 9, même coup choisi dans les deux réglages | — | 10 positions sur 12 |
| Niveau 10, profondeur moyenne (8 positions) | 10,1 | 9,3 |
| Niveau 10, temps moyen par coup (mêmes positions) | 8 626 ms | 2 381 ms |
| Niveau 10, même coup choisi dans les deux réglages | — | 6 positions sur 8 |

Parties niveau 9 rapide (1,5 s) contre niveau 9 ancien (5 s), 4 ouvertures tirées au sort, couleurs échangées :
8 parties, 1 victoire, 4 nulles, 3 défaites du joueur rapide, soit 37,5 %. **Ce n'est pas assez de parties pour conclure**,
mais tout va dans le même sens : l'IA rapide calcule un peu moins loin et est probablement un peu moins forte que
l'ancienne. C'est le prix demandé de la rapidité ; les « Conseils » et l'analyse gardent leur réflexion complète.

### Application Android
Compilation, tests du moteur (65 réussis en local), analyse statique `lintRelease`, APK et AAB signés : réussis sur
GitHub Actions. Permissions de l'APK : `BLUETOOTH` (Android 11 et moins) et `BLUETOOTH_CONNECT` seulement, pas d'accès
réseau. Certificat de signature : essai partagé avec KBS WORDS (SHA-256 commençant par `53a78b683ab1b177`).

Parcours automatique (`tools/smoke_test.py`) sur émulateurs, application en mode avion, **construction finale
(commit 54d8498)** :

| Android | API | Captures | Problèmes |
|---|---|---|---|
| 7.0 | 24 | 36 | 0 |
| 9 | 28 | 36 | 0 |
| 11 | 30 | 37 | 0 |
| 15 | 35 | 40 | 0 |

Le parcours couvre notamment : retour en arrière contre l'IA (6 → 4 coups), rejouer autrement, retour jusqu'au premier
coup, partie des deux Grands Maîtres (coups joués seuls, pause, explication, « Arrière » en pause), temps par coup de
10 s et de 2 s (la main passe, la partie continue, aucune victoire au temps), niveau 10 contre l'IA dans le temps
imparti, choix du coloris « Ivoire & Rubis ».

**Échecs d'essai avant cette construction (honnêtement relevés)** — aucun n'était un défaut de l'application :
- API 35 : le lanceur de l'émulateur (« Pixel Launcher ») ne répondait pas, l'application n'a jamais été ouverte.
- API 28 : le test attendait un bouton « Pause » alors que l'allure « Rapide » avait déjà terminé toute la partie
  (146 demi-coups) ; test corrigé (allure normale).
- API 24 : le titre du choix d'aspect n'était pas encore visible parce que la page n'était pas remontée ; test
  corrigé (`expect_at_top`).
- API 30 : le test exigeait le texte « Calcul : profondeur » alors que le dernier coup était un coup forcé (un seul
  coup légal). L'application affichait correctement « C'était le seul coup autorisé » ; test corrigé pour accepter
  cette explication.
Ces corrections ne touchent que les tests ; le code de l'application n'a pas changé entre ces essais.

### Ce qui a été vérifié à l'œil sur les captures des émulateurs
Écran « Plateaux et pions » avec les nouvelles couleurs, bouton « Arrière » et message après un retour, partie des
deux Grands Maîtres en pause avec l'explication d'un coup (profondeur et évaluation calculées).

### Non exécuté en 1.4.0
- Aucun essai sur un vrai téléphone. Le Bluetooth de la version 1.4.0 (message de main passée) n'a été testé qu'en
  simulation sur ordinateur (tubes entre deux joueurs) : pas sur deux téléphones, pas sur deux émulateurs. Les
  deux téléphones doivent avoir la même version (la liaison passe en version 2 et refuse l'ancienne).
- Pendule sur Bluetooth avec 2 ou 3 s par coup : le temps de transmission compte ; non mesuré.
- Force relative des deux Grands Maîtres : ils ont la même force, les parties finissent souvent par une nulle.

---

# Rapport de tests — version 1.2.0 (état au 16 décembre 2026)

Seuls les essais réellement exécutés figurent ici.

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
