# KBS DAMES — L'Empire des Stratèges

Application Android de dames, entièrement hors connexion. Une création originale de **K.B.SYLVESTRE**.
*KBS — une signature. Deux empires.*

## Ce qui est terminé
- Dames internationales 10 × 10, anglaises 8 × 8, brésiliennes 8 × 8, chacune avec ses règles
  ([docs/REGLES.md](docs/REGLES.md)).
- IA « Grand Maître KBS » à 10 niveaux, conseils, explication du dernier coup.
- Contre l'IA, duel sur le même téléphone (retournement du plateau, écran de passage, pendule).
- Partie entre deux téléphones par **Bluetooth** (les deux associés au préalable) : variante, couleur et pendule, nulle, abandon, revanche, reprise après une coupure.
- Plaque au nom de **K.B.SYLVESTRE** sur tous les damiers.
- Pendule : temps par coup (10, 15, 20, 30, 45 s, 1 ou 2 min) ou temps par partie (3, 5, 10, 20 min) ; un temps dépassé fait perdre.
- Toucher ou glisser-déposer, rafles pas à pas, sauvegarde automatique et reprise.
- Académie (leçons interactives), 134 défis tactiques, tournois (élimination ou groupes, IA comprises).
- Analyseur, bibliothèque, relecture, reprise d'une position en partie d'étude.
- 10 plateaux et 5 modèles de pions au choix, images originales calculées par `tools/make_boards.py`.
- Profils, statistiques, 11 trophées, classement local, 5 thèmes de couleurs, sauvegarde et restauration.

## Ce qui n'existe pas (et n'a donc aucun bouton)
- Multijoueur par Wi-Fi ou Internet.
- Traduction : l'application est en français.
- Classement en ligne, comptes, synchronisation.

## Limites connues
- La force de l'IA n'a été mesurée qu'entre ses propres niveaux, pas contre des joueurs ou d'autres
  programmes. Au-delà du niveau 6, la progression d'un niveau à l'autre n'est pas démontrée. Elle n'utilise ni bibliothèque d'ouvertures ni tables de finales.
- Les leçons de stratégie sont courtes.
- Le jeu par Bluetooth n'a pas été essayé entre deux vrais téléphones. Une partie Bluetooth n'est pas sauvegardée si l'application est fermée.
- Aucun essai sur un vrai téléphone avant livraison : voir [docs/RAPPORT_DE_TESTS.md](docs/RAPPORT_DE_TESTS.md).

## Documents
[Installation](docs/INSTALLATION.md) · [Compilation](docs/COMPILATION.md) ·
[Signature](docs/SIGNATURE.md) · [Technique](docs/TECHNIQUE.md) · [Règles](docs/REGLES.md)
