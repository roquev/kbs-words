# Rapport de tests

État au 31 décembre 2026. Version publiée : `v1.8.0-essai.36`, application 1.8.0
(construction GitHub 53020409603, commit ae9e974). Empreinte SHA-256 de l'APK :
`123835c2cdb2428ddaa08f52d80ee849f90bfddfeb646206a73ce28d07da74cb`.

## Version 1.8.0 : Bluetooth de 2 à 4 joueurs, mot inexistant = tour perdu

Ce qui a été ajouté : partie par Bluetooth de 2 à 4 téléphones (l'hôte crée la partie, jusqu'à trois invités la
rejoignent, salle d'attente avec « Commencer la partie à N », « Retirer » un invité, joueur déconnecté marqué
absent et attendu, « Ne plus attendre » son tour, revanche avec les joueurs encore là) ; règle au choix « mot
inexistant : tour perdu, 0 point » (réglage de l'hôte en Bluetooth) ; conseil « il y avait mieux » après son mot,
désactivé par défaut en Bluetooth et réglable téléphone par téléphone.
Compatibilité : les versions 1.6 et 1.7 ne jouent qu'à deux avec une 1.8 (jamais à 3 ou 4) ; elles ignorent la règle
du mot inexistant.

### Réussi (exécuté)

- Moteur sur ordinateur : 74 tests réussis sur 74 (`tools/run_engine_tests.sh`), dont des parties complètes
  simulées à 3 et à 4 téléphones (chevalets cachés, place de chaque joueur, tour sauté d'un joueur parti), la
  salle d'attente, la compatibilité des messages avec 1.6 et 1.7, et la règle du mot inexistant (tour noté sans
  lettre posée, 0 point, mot de l'hôte refusé sans pénalité s'il enfreint une autre règle).
- Construction GitHub : l'application compile et `lintRelease` réussit ; signature identique aux versions
  précédentes (certificat 53a78b68…ab706f, vérifiée sur le fichier publié) ; permissions : Bluetooth (BLUETOOTH
  jusqu'à Android 11, BLUETOOTH_CONNECT), pas d'accès Internet.
- Parcours sur téléphones virtuels (`tools/smoke_test.py`), construction publiée 53020409603 :

| Émulateur | Captures | Problèmes |
|---|---|---|
| Android 7 (API 24) | 68 | 0 |
| Android 9 (API 28) | 66 | 0 |
| Android 11 (API 30) | 68 | 0 |
| Android 15 (API 35) | 68 | 0 (3e réussite sur 12 tentatives, voir plus bas) |

- Bluetooth à 3 téléphones virtuels (`tools/table_test.py`, build 52994211894) : association, salle d'attente,
  « Commencer la partie à 3 », 6 tours à tour de rôle avec mêmes scores et même sac sur les trois téléphones, un
  invité tué puis revenu (absence vue par les deux autres, retour, partie reprise), départ de l'hôte vu par les deux
  invités : 18 captures, 0 problème.
- Bluetooth à 2 téléphones virtuels (`tools/duo_test.py`, même build) : association, salle, mots, passe, échange,
  abandon, revanche, départ signalé : 23 captures, 0 problème. La coupure brutale puis le retour de l'invité ont été
  réussis à deux téléphones sur une première exécution.

### Ce qui n'a pas marché du premier coup (à connaître)

- Essai à 3 téléphones, 1re exécution : un téléphone qui n'était pas le suivant ne voyait pas ce que le joueur
  précédent avait fait (« passe son tour ») ; l'écran affichait seulement « X réfléchit… ». Corrigé (commit
  ae9e974). Les exécutions suivantes n'ont pas eu de tour passé : cette correction a été compilée mais pas revue
  par un essai d'émulateur avec un tour passé.
- Essai à 3 téléphones, 2e exécution, et essai à 2 téléphones, 1re et 2e exécutions : un des téléphones virtuels s'est
  figé (captures vides, journal arrêté, sans plantage de l'application). Même nature de défaut que celui d'Android 15
  ci-dessous ; ils ont réussi à l'exécution suivante avec les mêmes fichiers.
- Android 15 : l'émulateur s'est figé dans 9 tentatives sur 12 ce jour-là (3 réussites : deux constructions de la
  branche en début d'après-midi et la construction publiée). Le gel survient à des étapes variées, le plus souvent au
  dictionnaire (ouverture du clavier) : les étapes suivantes échouent alors toutes (« élément absent ») et la
  commande de journal ne répond plus. Le journal ne montre ni plantage ni « ANR » de l'application, et un code
  identique, déjà passé plus tôt, a ensuite échoué aussi. C'est le même défaut que sur 1.3.0, 1.6.0 et 1.7.0 ; il
  n'est pas corrigé. Pour passer la barrière « 4 émulateurs verts », trois constructions identiques ont été lancées
  en parallèle : une seule a eu les 4 verts et a publié l'APK.
- Android 9 : une exécution a eu 1 problème (« l'explication du coup est incomplète » à l'étape des Grands
  Maîtres, la fenêtre d'analyse n'était pas encore affichée à la capture) ; cette exécution n'a pas été retenue.

### Non exécuté

- Aucun vrai téléphone : le Bluetooth réel (portée, trois liaisons simultanées entre téléphones de marques
  différentes) n'a pas été essayé. Les essais Bluetooth sont faits entre émulateurs (Bluetooth virtuel).
- Aucun essai à 4 téléphones sur émulateurs (3 au maximum) : le jeu à 4 n'est vérifié que par les parties simulées du
  moteur.
- Les interrupteurs « Tour perdu (0 point) » et « Conseil après mon mot » sont affichés par les essais d'émulateur
  mais n'ont jamais été activés dans un essai : la règle est vérifiée par les tests du moteur, pas par une partie jouée
  sur téléphone virtuel. Idem pour « Ne plus attendre », « Retirer » et la revanche à 3 téléphones.
- Clé de signature : clé temporaire d'essai (voir `docs/SIGNATURE.md`), pas une clé de publication.

## Version 1.7.0 : temps par tour courts, deux Grands Maîtres à regarder, IA plus rapide, six coloris de lettres

Ce qui a été ajouté (équivalent des nouveautés de KBS DAMES 1.4.0, sans le bouton « arrière », non demandé) :
temps par tour de 2, 3 et 5 s (et 10, 20, 30 s), annonce « Temps écoulé : X passe son tour » (le tour passait
déjà à l'adversaire sans perte de la partie : seule l'annonce est nouvelle), mode « Regarder deux Grands
Maîtres » (niveaux 8 à 10, pause, allure lente/normale/rapide, « Pourquoi ? », revoir la partie avec les
chevalets), IA qui joue plus vite, six coloris de lettres (Rubis, Saphir, Améthyste, Argent, Acajou, Corail).

### Réussi (exécuté)

- Moteur sur ordinateur : 53 tests réussis sur 53 (`tools/run_engine_tests.sh`).
- Construction GitHub : l'application compile, `lintRelease` réussi, signature identique à celle des versions
  précédentes (certificat 53a78b68…ab706f), seules permissions demandées : Bluetooth (BLUETOOTH jusqu'à
  Android 11, BLUETOOTH_CONNECT), pas d'accès Internet. Les 6 nouveaux coloris sont dans l'APK.
- Parcours sur téléphones virtuels (`tools/smoke_test.py`), APK publié, construction 51007210147 :

| Émulateur | Captures | Problèmes |
|---|---|---|
| Android 7 (API 24) | 68 | 0 |
| Android 9 (API 28) | 68 | 0 |
| Android 11 (API 30) | 69 | 0 |
| Android 15 (API 35) | 68 | 0 (au 2e essai, voir plus bas) |

  Nouveaux pas du parcours, réussis : coloris Rubis et Argent appliqués ; partie avec 2 s par tour (le
  tour est passé, l'annonce s'affiche, la partie continue) ; partie « Regarder deux Grands Maîtres » (au
  moins 3 coups vus, pause : les scores ne bougent plus, « Pourquoi ? » explique le dernier coup, reprise,
  allure rapide, fin de partie, « Revoir la partie » avec le chevalet de chaque tour).
- Captures relues à l'œil (Android 11) : partie à 2 s par tour (compte à rebours en secondes, annonce du
  temps écoulé), écran des deux Grands Maîtres (scores, dernier coup, chevalet, Pause / Pourquoi ? / Allure).

### Ce qui n'a pas marché du premier coup (à connaître)

- 1re construction de la branche : erreur de compilation (paramètre facultatif placé après la fonction de
  rappel) ; corrigée.
- 2e construction : 3 émulateurs sur 4 avec 1 ou 2 problèmes, tous des défauts du test et non de
  l'application : la relecture cherchait le chevalet à l'étape « Début de partie » ; le test regardait
  l'écran pendant que l'IA réfléchissait et ratait l'annonce « Temps écoulé ». Les deux ont été corrigés
  (le test, et l'écran qui garde l'annonce visible pendant la réflexion de l'IA).
- Android 15 : le téléphone virtuel s'est figé à l'étape du dictionnaire (quand le clavier s'ouvre) à 3
  reprises sur 4 (2 constructions de la branche, puis la construction principale 1re tentative) ; il a
  réussi la 4e fois, relancé seul, avec les mêmes fichiers. Le journal ne montre ni plantage ni « ANR » de
  l'application : l'émulateur lui-même s'arrête de répondre. C'est le même défaut que sur 1.3.0 et 1.6.0
  (voir plus bas). Il n'a pas été corrigé : on ne sait pas s'il touche aussi de vrais téléphones Android 15.

### Vitesse de l'IA : mesures réelles (simulateur de parties du moteur, ordinateur)

Budgets de réflexion pour jouer (anciens → nouveaux) : niveau 8 : 1,2 s → 0,5 s ; niveau 9 : 2,2 s → 0,8 s ;
niveau 10 : 3,8 s → 1,3 s. La pause avant chaque coup de l'IA passe de 0,9 s à 0,5 s. Les indices et
l'analyse (Génie) gardent leur budget d'origine. Chaque série : mêmes tirages joués deux fois, couleurs
échangées, français.

| Essai | Parties | Rapide gagne | Points moyens (rapide / ancien) | Temps par coup (rapide / ancien) |
|---|---|---|---|---|
| Niveau 9, ordinateur normal | 30 | 46,7 % | 422 / 418 | 291 ms / 301 ms |
| Niveau 9, téléphone simulé 4× plus lent | 30 | 53,3 % | 431 / 416 | 712 ms / 1 201 ms |
| Niveau 10, téléphone simulé 4× plus lent | 16 | 37,5 % | 417 / 457 | 1 209 ms / 3 323 ms |
| Niveau 8, téléphone simulé 4× plus lent | 20 | 37,5 % | 408 / 423 | 255 ms / 288 ms |

Lecture honnête : le gain de vitesse est net au niveau 10, moyen au niveau 9, faible au niveau 8. Au niveau 9
aucune perte de force n'a été mesurée ; aux niveaux 8 et 10 l'IA rapide semble un peu plus faible (environ
40 points de moins par partie au niveau 10), mais avec si peu de parties la mesure n'est pas concluante.
Sur un ordinateur rapide, les budgets ne limitent presque jamais le calcul : aucune différence. La partie
« génération des coups » n'est pas bornée par le budget et fixe le pire cas. Aucune mesure sur un vrai
téléphone. Le « téléphone 4× plus lent » est une simulation (horloge ralentie), pas un appareil.

### Non exécuté

- Essai sur un vrai téléphone ; Bluetooth entre deux appareils avec les nouveaux temps courts (le protocole
  n'a pas changé, donc une 1.6.0 et une 1.7.0 restent compatibles, mais ce n'a pas été essayé à deux).
- Un temps de 2 s est pratiquement injouable pour un humain au Scrabble (il sert surtout à tester).
- Android 8, 10, 12, 13, 14 et 16.


## Version 1.3.0 : vocabulaire français élargi et « Mes mots »

- Moteur : 40 tests automatisés sur 40, dont mots rares acceptés (« éwé », « baoulé »…), sigles et
  injures retirées refusés, mots du joueur acceptés mais jamais proposés.
- Lexique français : 1 379 960 formes (401 276 auparavant).
- APK publié : empreinte vérifiée, même certificat d'essai que les versions précédentes, lexique et
  dictionnaire identiques à ceux du dépôt.

| Émulateur | Captures | Résultat |
|---|---|---|
| Android 7, 9, 11 | 42 | 1 écart chacun : le test cherchait la définition de « éwé » sous le clavier (test corrigé ensuite, non relancé) |
| Android 15 | 1 | Non vérifié : le lanceur de l'émulateur ne répondait plus et masquait l'écran ; le journal ne montre ni arrêt ni « ANR » de l'application |

Captures relues à l'œil (Android 11) : dictionnaire avec « chat », « ewe », ajout d'un mot, partie.

- Niveau 10 de l'IA avec le nouveau lexique, sur ordinateur : 1,8 s par coup en moyenne, 4,0 s au pire
  (0,8 s et 2,7 s avant). Non mesuré sur téléphone.
- Le dictionnaire installé occupe environ 70 Mo en français (30 Mo auparavant).
- La liste n'est pas l'Officiel du Scrabble : des mots de l'un peuvent manquer à l'autre.

## Versions précédentes (1.1.0, construction 49884012495)

### Réussi (exécuté)

- Moteur de jeu : 36 tests automatisés sur 36 (règles, scores, fin de partie, sauvegarde,
  championnat, défis, IA, dictionnaires embarqués).
- Force de l'IA, parties en français sur ordinateur, part de victoires du niveau le plus élevé :

| Duel | Parties | Victoires |
|---|---|---|
| 1 contre 2 | 200 | 85,5 % |
| 2 contre 3 | 200 | 88,5 % |
| 3 contre 4 | 200 | 91,5 % |
| 4 contre 5 | 200 | 84,5 % |
| 5 contre 6 | 200 | 75,8 % |
| 6 contre 7 | 200 | 63,5 % |
| 7 contre 8 | 120 | 62,5 % |
| 8 contre 9 | 80 | 56,3 % |
| 9 contre 10 | 80 | 56,3 % |
| 7 contre 10 | 60 | 68,3 % |

  Les écarts entre les niveaux 8, 9 et 10 sont faibles et mesurés sur peu de parties : ils ne sont
  pas statistiquement établis. L'anglais et l'espagnol n'ont pas été mesurés.

### Construction Android (exécutée sur GitHub)

- APK et AAB construits. Contrôle `NewApi` réussi (aucun appel absent d'Android 7).
- Signature vérifiée (clé d'essai). Pas d'accès Internet. Depuis la version 1.6.0, l'application déclare
  la permission Bluetooth (« Appareils à proximité » à demander sous Android 12 et plus) pour la partie
  à deux téléphones ; les mesures ci-dessous qui précèdent cette version ont été faites sans elle.

### Émulateurs, réseau coupé (`tools/smoke_test.py`)

| Version | Captures | Problèmes |
|---|---|---|
| Android 7 (API 24) | 38 | 0 |
| Android 9 (API 28) | 38 | 0 |
| Android 11 (API 30) | 38 | 0 |
| Android 15 (API 35) | 38 | 0 |

Le parcours : lancement, partie contre l'IA, indice du Génie, pose d'un mot (glisser puis toucher),
validation et score, passe, menu, rotation, reprise après fermeture, dictionnaire, ouverture des autres
écrans, duel, anagrammes, défi, championnat jusqu'au champion, thème ivoire, choix des plateaux et des
lettres (conservé après fermeture, puis appliqué en partie).

Une partie des captures (Android 15 : plateaux, accueil, À propos, pose d'un mot) a été relue à l'œil.
Sur les versions précédentes, l'émulateur Android 15 s'était arrêté de répondre plusieurs fois ; avec
plus de mémoire et de processeurs, le parcours est allé au bout cette fois.

### Défauts trouvés par ces essais et corrigés

- Une lettre glissée rapidement pouvait tomber sur la case voisine.
- La signature changeait à chaque construction, ce qui aurait bloqué les mises à jour.
- Certains textes s'affichaient en noir sur fond noir (signature du créateur, notamment).

### Non exécuté

- Essai sur un vrai téléphone, redémarrage de l'appareil, TalkBack, batterie.
- Android 8, 10, 12, 13, 14 et 16.
- Relecture visuelle de toutes les captures : les essais vérifient les textes et le comportement, pas
  l'apparence.
- Temps de réflexion de l'IA sur téléphone (sur ordinateur, le niveau 10 peut atteindre environ 4 s).

### Partie à deux par Bluetooth (version 1.6.0)

Résultats réels, obtenus sur GitHub avec l'APK livré (construction n° 50246969612) :

- Moteur : 53 tests réussis sur ordinateur, dont 12 pour la liaison (messages, arbitrage par l'hôte,
  information cachée, trois parties complètes simulées sans aucun écart entre l'hôte et l'invité).
- Construction : l'application compile, le contrôle `NewApi` est réussi.
- Parcours sur un téléphone virtuel (`tools/smoke_test.py`, écran Bluetooth ouvert sans l'autre appareil
  compris) : Android 7, 9 et 11, 0 problème. Android 15 : le téléphone virtuel s'est arrêté de répondre à
  l'étape du dictionnaire (défaut déjà observé avant le Bluetooth) ; les étapes précédentes (partie,
  conseil, beau coup, partage) sont passées.
- Deux téléphones virtuels Android 14 reliés par Bluetooth (`tools/duo_test.py`, lancé à la main) :
  association, création et jonction de la partie, mots posés à la main à tour de rôle, passe, échange,
  abandon, écran de résultat des deux côtés, revanche, nouveau mot, départ de l'adversaire. Après chaque
  tour, scores, sac et plateau sont identiques sur les deux écrans (plateau comparé pixel par pixel).
  Parcours sans coupure : réussi 2 fois (0 problème) ; 2 autres fois, un des téléphones virtuels s'est
  arrêté de lui-même pendant l'abandon. Ces essais ont été faits sur deux constructions du même code.
- Coupure puis retour (appli de l'invité arrêtée brutalement puis relancée, l'invité rejoint la partie de
  l'hôte), 4 essais avec l'APK livré : 2 réussis de bout en bout (scores, sac et plateau retrouvés à
  l'identique, partie poursuivie, abandon, revanche, départ) ; 1 où la reconnexion a réussi puis un
  téléphone virtuel s'est arrêté plus tard, à l'étape de l'abandon ; 1 où un téléphone virtuel s'est arrêté
  dès la coupure.
- Limite de l'essai : les téléphones virtuels s'arrêtent parfois d'eux-mêmes pendant les échanges
  Bluetooth (observé aussi sans coupure), et dans les 5 essais où la radio Bluetooth d'un téléphone virtuel
  a été éteinte, l'émulateur s'est arrêté. La reconnexion après extinction du Bluetooth n'a donc pas pu
  être vérifiée ; seule la reconnexion après arrêt de l'application l'a été.
- Le droit Bluetooth a été accordé par commande pendant l'essai : la demande d'autorisation affichée à
  l'utilisateur sous Android 12 et plus n'a pas été exécutée.
- Essai sur deux vrais téléphones : non exécuté.
