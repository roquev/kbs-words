package com.kbs.dames.engine

/** Les deux camps : l'or (les « blancs » des règles officielles) et le noir. */
enum class Side(val label: String) {
    GOLD("Or"),
    BLACK("Noir");

    val other: Side get() = if (this == GOLD) BLACK else GOLD
}

/**
 * Profil de règles d'une variante. Les règles ne sont jamais mélangées : chaque différence est un
 * champ de ce profil. Références dans docs/REGLES.md.
 */
enum class Variant(
    val label: String,
    val detail: String,
    val size: Int,
    val rowsPerSide: Int,
    val first: Side,
    val menCaptureBackward: Boolean,
    val flyingKings: Boolean,
    /** Obligation de prendre le plus grand nombre de pièces. */
    val majorityCapture: Boolean,
    /** Un pion qui atteint la dernière rangée pendant une rafle s'arrête et devient dame. */
    val promotionEndsCapture: Boolean,
    /** Demi-coups de dames sans prise ni pion avancé avant la nulle. */
    val quietLimit: Int,
) {
    INTERNATIONAL(
        "Dames internationales", "10 × 10 · règles FMJD", 10, 4, Side.GOLD,
        menCaptureBackward = true, flyingKings = true, majorityCapture = true,
        promotionEndsCapture = false, quietLimit = 50,
    ),
    ENGLISH(
        "Dames anglaises", "8 × 8 · règles WCDF (américaines)", 8, 3, Side.BLACK,
        menCaptureBackward = false, flyingKings = false, majorityCapture = false,
        promotionEndsCapture = true, quietLimit = 80,
    ),
    BRAZILIAN(
        "Dames brésiliennes", "8 × 8 · règles internationales", 8, 3, Side.GOLD,
        menCaptureBackward = true, flyingKings = true, majorityCapture = true,
        promotionEndsCapture = false, quietLimit = 40,
    );

    val geometry: Geometry by lazy { Geometry.of(size) }
    val squares: Int get() = size * size / 2
    val menPerSide: Int get() = rowsPerSide * size / 2
}

/** Directions : 0 haut-gauche, 1 haut-droite, 2 bas-gauche, 3 bas-droite (le noir est en haut). */
class Geometry private constructor(val size: Int) {
    val half = size / 2
    val squares = size * half
    private val rows = IntArray(squares) { it / half }
    private val cols = IntArray(squares) { 2 * (it % half) + if ((it / half) % 2 == 0) 1 else 0 }
    val neighbor: Array<IntArray> = Array(4) { d ->
        IntArray(squares) { sq -> at(row(sq) + DR[d], col(sq) + DC[d]) }
    }

    fun row(square: Int): Int = rows[square]
    fun col(square: Int): Int = cols[square]

    /** Case jouable à cette position, ou -1 (hors plateau ou case claire). */
    fun at(row: Int, col: Int): Int =
        if (row < 0 || col < 0 || row >= size || col >= size || (row + col) % 2 == 0) -1
        else row * half + col / 2

    /** Rangée de promotion du camp. */
    fun promotionRow(side: Side): Int = if (side == Side.GOLD) 0 else size - 1

    /** Vrai pour la grande diagonale (du coin bas-gauche au coin haut-droit). */
    fun onLongDiagonal(square: Int): Boolean = row(square) + col(square) == size - 1

    companion object {
        private val DR = intArrayOf(-1, -1, 1, 1)
        private val DC = intArrayOf(-1, 1, -1, 1)
        private val cache = HashMap<Int, Geometry>()

        @Synchronized
        fun of(size: Int): Geometry = cache.getOrPut(size) { Geometry(size) }
    }
}
