package com.kbs.words.engine

const val BINGO_BONUS = 50

enum class RuleError(val message: String) {
    NONE(""),
    NO_TILES("Posez au moins une lettre."),
    OCCUPIED("Une case est déjà occupée."),
    NOT_ALIGNED("Les lettres doivent être sur une même ligne ou une même colonne."),
    GAP("Il y a un trou dans le mot."),
    MUST_COVER_CENTER("Le premier mot doit passer par la case centrale."),
    TOO_SHORT("Un mot doit comporter au moins deux lettres."),
    NOT_CONNECTED("Le mot doit toucher les lettres déjà posées."),
    INVALID_WORD("Mot non reconnu par le dictionnaire."),
}

data class FormedWord(
    val cells: List<Int>,
    val letters: List<Int>,
    val score: Int,
    val valid: Boolean,
) {
    fun text(language: Language): String = letters.joinToString("") { language.symbol(it) }
}

data class MoveCheck(
    val error: RuleError,
    val words: List<FormedWord> = emptyList(),
    val score: Int = 0,
    val bingo: Boolean = false,
) {
    val ok: Boolean get() = error == RuleError.NONE
}

object Rules {
    /** Vérifie un placement et calcule son score sans modifier le plateau. */
    fun check(board: Board, placements: List<Placement>, language: Language, lexicon: Lexicon): MoveCheck {
        if (placements.isEmpty()) return MoveCheck(RuleError.NO_TILES)
        val cells = HashSet<Int>()
        for (p in placements) {
            if (p.row !in 0 until SIZE || p.col !in 0 until SIZE || !board.isEmpty(p.cell) || !cells.add(p.cell)) {
                return MoveCheck(RuleError.OCCUPIED)
            }
        }
        val sameRow = placements.all { it.row == placements[0].row }
        val sameCol = placements.all { it.col == placements[0].col }
        if (!sameRow && !sameCol) return MoveCheck(RuleError.NOT_ALIGNED)

        val next = board.copy().also { it.apply(placements) }
        val first = !board.hasTiles()
        val vertical = if (placements.size > 1) {
            sameCol
        } else {
            val p = placements[0]
            val horizontal = next.occupied(p.row, p.col - 1) || next.occupied(p.row, p.col + 1)
            !horizontal
        }

        val main = line(next, placements[0].cell, vertical)
        if (placements.any { it.cell !in main }) return MoveCheck(RuleError.GAP)

        if (first) {
            if (placements.none { it.row == CENTER && it.col == CENTER }) return MoveCheck(RuleError.MUST_COVER_CENTER)
            if (placements.size < 2) return MoveCheck(RuleError.TOO_SHORT)
        } else {
            val touches = placements.any { p ->
                board.occupied(p.row - 1, p.col) || board.occupied(p.row + 1, p.col) ||
                    board.occupied(p.row, p.col - 1) || board.occupied(p.row, p.col + 1)
            }
            if (!touches) return MoveCheck(RuleError.NOT_CONNECTED)
        }

        val lines = ArrayList<List<Int>>()
        if (main.size > 1) lines.add(main)
        for (p in placements) {
            val cross = line(next, p.cell, !vertical)
            if (cross.size > 1) lines.add(cross)
        }
        if (lines.isEmpty()) return MoveCheck(RuleError.TOO_SHORT)

        val words = lines.map { word(next, it, cells, language, lexicon) }
        val bingo = placements.size == RACK_SIZE
        val score = words.sumOf { it.score } + if (bingo) BINGO_BONUS else 0
        val error = if (words.all { it.valid }) RuleError.NONE else RuleError.INVALID_WORD
        return MoveCheck(error, words, score, bingo)
    }

    private fun line(board: Board, cell: Int, vertical: Boolean): List<Int> {
        val step = if (vertical) SIZE else 1
        var row = cell / SIZE
        var col = cell % SIZE
        val dr = if (vertical) 1 else 0
        val dc = 1 - dr
        var start = cell
        while (board.occupied(row - dr, col - dc)) {
            row -= dr
            col -= dc
            start -= step
        }
        val out = ArrayList<Int>()
        var c = start
        while (board.occupied(row, col)) {
            out.add(c)
            row += dr
            col += dc
            c += step
        }
        return out
    }

    private fun word(board: Board, cells: List<Int>, fresh: Set<Int>, language: Language, lexicon: Lexicon): FormedWord {
        var sum = 0
        var factor = 1
        val letters = ArrayList<Int>(cells.size)
        for (cell in cells) {
            val tile = board.tile(cell)
            val letter = Tile.letter(tile)
            letters.add(letter)
            var value = if (Tile.isBlank(tile)) 0 else language.value(letter)
            if (cell in fresh) {
                val premium = Layout.premium(cell)
                value *= premium.letterFactor
                factor *= premium.wordFactor
            }
            sum += value
        }
        return FormedWord(cells, letters, sum * factor, lexicon.contains(letters.toIntArray()))
    }
}
