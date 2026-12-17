package com.kbs.words.engine

enum class HintLevel(val label: String) {
    LIGHT("Indice léger"),
    ADVANCED("Indice avancé"),
    SOLUTION("Solution complète"),
}

data class Hint(val text: String, val cells: List<Int> = emptyList(), val move: Move? = null)

/** Le Génie KBS : indices progressifs et explications, calculés sur la position réelle. */
class Genius(private val lexicon: Lexicon, private val language: Language) {
    private val generator = MoveGenerator(lexicon, language)
    private val leaves = LeaveModel.of(language)

    fun words(board: Board, move: Move): List<FormedWord> =
        Rules.check(board, move.placements(), language, lexicon).words

    private fun common(board: Board, move: Move): Boolean =
        words(board, move).all { lexicon.tier(it.letters.toIntArray()) in 1..7 }

    /** Meilleurs coups, mots courants d'abord s'ils valent presque autant. */
    fun bestMoves(board: Board, rack: List<Int>, count: Int = 5): List<Move> {
        val all = generator.allMoves(board, rack)
        all.sortByDescending { it.score }
        val top = all.firstOrNull() ?: return emptyList()
        val familiar = all.asSequence().take(150)
            .filter { it.score >= top.score * 8 / 10 && common(board, it) }
            .take(count).toList()
        return (familiar + all.take(count)).distinct().take(count)
    }

    /** Le coup le plus rentable qui dépasse [score], ou null si le joueur a fait aussi bien. */
    fun better(board: Board, rack: List<Int>, score: Int): Move? =
        bestMoves(board, rack, 20).maxByOrNull { it.score }?.takeIf { it.score > score }

    fun hint(board: Board, rack: List<Int>, level: HintLevel): Hint {
        val best = bestMoves(board, rack, 1).firstOrNull()
            ?: return Hint("Aucun mot n'est possible avec ce chevalet. Échangez des lettres ou passez.")
        val direction = if (best.vertical) "verticalement" else "horizontalement"
        val main = language.decode(best.mainWord(board))
        return when (level) {
            HintLevel.LIGHT -> Hint(
                "Un coup à ${best.score} points existe : un mot de ${best.wordLength} lettres, " +
                    "près de la ${if (best.vertical) "colonne ${'A' + best.wordStart % SIZE}" else "ligne ${best.wordStart / SIZE + 1}"}.",
            )
            HintLevel.ADVANCED -> {
                val tile = best.tiles.maxByOrNull { language.value(Tile.letter(it)) } ?: best.tiles[0]
                Hint(
                    "Commencez en ${Layout.name(best.wordStart)}, $direction. " +
                        "Le mot débute par « ${language.symbol(best.mainWord(board)[0])} » et utilise votre " +
                        "« ${if (Tile.isBlank(tile)) "joker" else language.symbol(Tile.letter(tile))} ».",
                    listOf(best.wordStart),
                )
            }
            HintLevel.SOLUTION -> Hint(
                "$main en ${Layout.name(best.wordStart)}, $direction. " + explain(board, rack, best),
                best.cells.toList(),
                best,
            )
        }
    }

    /** Explication d'un coup : points, cases utilisées, reliquat et risque. */
    fun explain(board: Board, rack: List<Int>, move: Move): String {
        val formed = words(board, move)
        val out = StringBuilder("${move.score} points : ")
        out.append(formed.joinToString(", ") { "${it.text(language)} (${it.score})" })
        if (move.size == RACK_SIZE) out.append(", dont $BINGO_BONUS de bonus pour les sept lettres")
        out.append(". ")
        val used = move.cells.map { Layout.premium(it) }.filter { it != Premium.NONE }.map {
            when (it) {
                Premium.DL -> "lettre compte double"
                Premium.TL -> "lettre compte triple"
                Premium.DW -> "mot compte double"
                Premium.TW -> "mot compte triple"
                else -> "centre (mot double)"
            }
        }
        if (used.isNotEmpty()) out.append("Cases exploitées : ${used.joinToString(", ")}. ")
        val kept = move.rackAfter(rack)
        if (kept.isNotEmpty()) {
            val value = leaves.value(kept)
            val judgement = when {
                value > 6 -> "excellent reliquat"
                value > 0 -> "bon reliquat"
                value > -8 -> "reliquat moyen"
                else -> "reliquat difficile"
            }
            out.append("Vous gardez ${kept.joinToString(" ") { language.symbol(it) }} : $judgement. ")
        }
        val risk = Ai(lexicon, language).risk(board, move)
        if (risk >= 6) out.append("Attention : ce placement ouvre une case très rentable à l'adversaire.")
        return out.toString().trim()
    }
}
