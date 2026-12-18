# Rapport de tests

État au 16 décembre 2026. Version publiée : `v1.3.0-provisoire.3`, application 1.3.0
(construction GitHub 49916969882, commit c5abc21).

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
