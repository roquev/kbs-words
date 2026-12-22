# KBS DAMES — L'Empire des Stratèges

Application Android de dames, entièrement hors connexion. Une création originale de **K.B.SYLVESTRE**.
*KBS — une signature. Deux empires.*

## Ce qui est terminé
- Dames internationales 10 × 10, anglaises 8 × 8, brésiliennes 8 × 8, chacune avec ses règles
  ([docs/REGLES.md](docs/REGLES.md)).
- IA « Grand Maître KBS » à 10 niveaux, conseils, explication du dernier coup.
- Contre l'IA, duel sur le même téléphone (retournement du plateau, écran de passage, pendule).
- Pendule : temps par coup (2, 3, 5, 10, 15, 20, 30, 45 s, 1 ou 2 min) ou temps par partie (3, 5, 10, 20 min).
  Quand le temps d'un coup s'écoule, la main passe à l'adversaire et la partie continue (six temps écoulés de suite
  sans coup joué : partie nulle) ; quand le temps total d'une partie s'écoule, la partie est perdue.
- Bouton « Arrière » : revenir coup après coup jusqu'au premier coup pour rejouer autrement, avec le « Conseil » du
  Grand Maître. Une partie avec retour en arrière n'est pas comptée dans les statistiques.
- Deux Grands Maîtres jouent l'un contre l'autre pendant qu'on regarde (pause, allure, « Pourquoi ? », retour d'un coup).
- L'IA joue plus vite : sa réflexion en partie est plafonnée (au plus 0,3 s aux niveaux 1 à 3, jusqu'à 2,5 s au niveau 10),
  même avec un temps par coup de 1 ou 2 minutes. Les conseils gardent leur réflexion complète.
- Jouer à deux téléphones par Bluetooth (téléphones déjà appairés, sans Internet).
- Toucher ou glisser-déposer, rafles pas à pas, sauvegarde automatique et reprise.
- Académie (leçons interactives), 134 défis tactiques, tournois (élimination ou groupes, IA comprises).
- Analyseur, bibliothèque, relecture, reprise d'une position en partie d'étude.
- 10 plateaux, 5 modèles de pions et 6 couleurs de pions (or & noir, ivoire & ébène, argent & saphir, ivoire & rubis,
  or & émeraude, argent & améthyste), images originales calculées par `tools/make_boards.py`.
- Profils, statistiques, 11 trophées, classement local, 5 thèmes de couleurs, sauvegarde et restauration.

## Ce qui n'existe pas (et n'a donc aucun bouton)
- Multijoueur Wi-Fi ou par Internet.
- Traduction : l'application est en français.
- Classement en ligne, comptes, synchronisation.

## Limites connues
- La force de l'IA n'a été mesurée qu'entre ses propres niveaux, pas contre des joueurs ou d'autres
  programmes. Au-delà du niveau 6, la progression d'un niveau à l'autre n'est pas démontrée. Elle n'utilise ni bibliothèque d'ouvertures ni tables de finales.
- Les leçons de stratégie sont courtes.
- Aucun essai sur un vrai téléphone avant livraison : voir [docs/RAPPORT_DE_TESTS.md](docs/RAPPORT_DE_TESTS.md).

## Documents
[Installation](docs/INSTALLATION.md) · [Compilation](docs/COMPILATION.md) ·
[Signature](docs/SIGNATURE.md) · [Technique](docs/TECHNIQUE.md) · [Règles](docs/REGLES.md)
