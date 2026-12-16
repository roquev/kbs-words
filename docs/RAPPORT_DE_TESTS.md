# Rapport de tests

État au 16 décembre 2026. Version publiée : `v1.0.0-essai.11`, application 1.1.0 (construction GitHub 49884012495).

## Réussi (exécuté)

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

## Construction Android (exécutée sur GitHub)

- APK et AAB construits. Contrôle `NewApi` réussi (aucun appel absent d'Android 7).
- Signature vérifiée (clé d'essai). Aucune permission demandée à l'utilisateur, pas d'accès Internet.

## Émulateurs, réseau coupé (`tools/smoke_test.py`)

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

## Défauts trouvés par ces essais et corrigés

- Une lettre glissée rapidement pouvait tomber sur la case voisine.
- La signature changeait à chaque construction, ce qui aurait bloqué les mises à jour.
- Certains textes s'affichaient en noir sur fond noir (signature du créateur, notamment).

## Non exécuté

- Essai sur un vrai téléphone, redémarrage de l'appareil, TalkBack, batterie.
- Android 8, 10, 12, 13, 14 et 16.
- Relecture visuelle de toutes les captures : les essais vérifient les textes et le comportement, pas
  l'apparence.
- Temps de réflexion de l'IA sur téléphone (sur ordinateur, le niveau 10 peut atteindre environ 4 s).
