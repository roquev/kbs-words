# Règles appliquées par le moteur

Chaque variante a son profil dans `engine/.../Variant.kt` : les règles ne sont jamais mélangées.

## Notation
Cases foncées numérotées de 1 à N (50 en 10 × 10, 32 en 8 × 8), de haut en bas ; le noir occupe les
premiers numéros, l'or les derniers. Déplacement `32-28`, prise `28x19` (rafle : `32x23x14`).

## Dames internationales (10 × 10) — règlement FMJD, annexe 1
- 20 pions par camp ; l'or (blancs) commence.
- Pion : avance d'une case en diagonale, prend vers l'avant et l'arrière.
- Dame « volante » : se déplace et prend à distance, se pose sur toute case libre au-delà.
- Prise obligatoire et majoritaire (une dame compte pour une pièce).
- Pièces prises retirées à la fin du coup ; aucune ne peut être sautée deux fois.
- Promotion seulement si le coup s'achève sur la dernière rangée.
- Nulle : triple répétition ; 25 coups de chaque camp avec des coups de dames seulement et sans prise ;
  finales contre une dame seule : (3 pièces dont une dame) 16 coups chacun, réduits à 5 si la dame
  seule occupe la grande diagonale ; (2 pièces dont une dame, ou 1 dame) 5 coups chacun. Le décompte
  n'est pas remis à zéro par une prise. Un gain obtenu sur le dernier coup prime sur la nulle.

Référence : https://fmjd.org/downloads/FMJD_Annexes_2024.pdf

## Dames anglaises / américaines (8 × 8) — règles WCDF
- 12 pions par camp ; le noir commence.
- Pion : avance et prend vers l'avant seulement. Dame : une case, dans les quatre directions.
- Prise obligatoire, choix libre entre les prises.
- La promotion termine le coup.
- Nulle : triple répétition, ou 40 coups de chaque camp sans pion avancé ni prise.

## Dames brésiliennes (8 × 8) — règlement CBD
- 12 pions par camp ; l'or commence. Déplacements, prises et promotion comme en international.
- Nulle : triple répétition ; 20 coups de chaque camp avec des coups de dames seulement ;
  2D-2D, 2D-1D, 2D-(D+pion), 1D-1D, 1D-(D+pion) : 5 coups chacun.

## Ce qui n'est pas géré
Les règles de tournoi liées à l'arbitrage (pièce touchée, réclamation de nulle, pendule à incrément)
ne sont pas simulées. La nulle par accord est possible ; contre l'IA, elle n'est acceptée qu'après
30 demi-coups dans une position équilibrée.
