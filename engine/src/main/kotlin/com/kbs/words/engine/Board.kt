package com.kbs.words.engine

const val SIZE = 15
const val CENTER = 7

enum class Premium(val letterFactor: Int, val wordFactor: Int, val label: String) {
    NONE(1, 1, ""),
    DL(2, 1, "LD"),
    TL(3, 1, "LT"),
    DW(1, 2, "MD"),
    TW(1, 3, "MT"),
    START(1, 2, "★"),
}

/** Répartition classique des cases spéciales (symétrique, y compris par transposition). */
object Layout {
    private val PATTERN = listOf(
        "T..d...T...d..T",
        ".D...t...t...D.",
        "..D...d.d...D..",
        "d..D...d...D..d",
        "....D.....D....",
        ".t...t...t...t.",
        "..d...d.d...d..",
        "T..d...S...d..T",
        "..d...d.d...d..",
        ".t...t...t...t.",
        "....D.....D....",
        "d..D...d...D..d",
        "..D...d.d...D..",
        ".D...t...t...D.",
        "T..d...T...d..T",
    )

    private val premiums: Array<Premium> = Array(SIZE * SIZE) {
        when (PATTERN[it / SIZE][it % SIZE]) {
            'T' -> Premium.TW
            'D' -> Premium.DW
            't' -> Premium.TL
            'd' -> Premium.DL
            'S' -> Premium.START
            else -> Premium.NONE
        }
    }

    fun premium(cell: Int): Premium = premiums[cell]
    fun premium(row: Int, col: Int): Premium = premiums[row * SIZE + col]

    /** Notation d'une case : colonne A-O puis ligne 1-15 (le centre est H8). */
    fun name(cell: Int): String = "${'A' + cell % SIZE}${cell / SIZE + 1}"
}

/** Tuile posée : lettre 0..30, bit 6 = joker. */
object Tile {
    private const val BLANK_FLAG = 64
    fun of(letter: Int, blank: Boolean): Int = if (blank) letter or BLANK_FLAG else letter
    fun letter(tile: Int): Int = tile and 63
    fun isBlank(tile: Int): Boolean = tile and BLANK_FLAG != 0
}

data class Placement(val row: Int, val col: Int, val letter: Int, val blank: Boolean = false) {
    val cell: Int get() = row * SIZE + col
    /** Tuile prélevée dans le chevalet. */
    val rackTile: Int get() = if (blank) BLANK else letter
}

class Board(private val cells: IntArray = IntArray(SIZE * SIZE) { EMPTY }) {
    fun isEmpty(cell: Int): Boolean = cells[cell] == EMPTY
    fun isEmpty(row: Int, col: Int): Boolean = isEmpty(row * SIZE + col)
    fun tile(cell: Int): Int = cells[cell]
    fun tile(row: Int, col: Int): Int = cells[row * SIZE + col]
    fun put(cell: Int, tile: Int) {
        cells[cell] = tile
    }
    fun remove(cell: Int) {
        cells[cell] = EMPTY
    }
    fun apply(placements: List<Placement>) {
        for (p in placements) put(p.cell, Tile.of(p.letter, p.blank))
    }
    fun hasTiles(): Boolean = cells.any { it != EMPTY }
    fun copy(): Board = Board(cells.copyOf())
    fun occupied(row: Int, col: Int): Boolean =
        row in 0 until SIZE && col in 0 until SIZE && cells[row * SIZE + col] != EMPTY

    companion object {
        const val EMPTY = -1
    }
}
