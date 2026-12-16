package com.kbs.dames.engine

/** Critères publics de l'Analyseur : écart avec le meilleur coup trouvé, un pion valant 100. */
enum class Grade(val label: String, val criterion: String) {
    FORCED("Coup forcé", "Un seul coup était autorisé."),
    EXCELLENT("Excellent", "Meilleur coup, ou à 0,10 pion près."),
    GOOD("Bon", "Perte de 0,40 pion au plus."),
    INACCURACY("Imprécision", "Perte de plus de 0,40 à 1 pion."),
    MISTAKE("Erreur", "Perte de plus de 1 pion à 2,5 pions."),
    BLUNDER("Erreur décisive", "Perte de plus de 2,5 pions, gain forcé abandonné ou défaite forcée permise."),
}

data class MoveReview(
    val index: Int,
    val side: Side,
    val played: Move,
    val best: Move,
    /** Valeur de la position après le coup joué et après le meilleur coup, vue par le joueur. */
    val playedScore: Int,
    val bestScore: Int,
    val grade: Grade,
    /** Valeur vue par l'or après le coup joué : trace la courbe de la partie. */
    val goldScore: Int,
    /** Le meilleur coup prenait plus de pièces que le coup joué. */
    val missedCapture: Boolean,
)

class Analyzer(private val variant: Variant, private val depth: Int = 7, private val millisPerMove: Long = 1500) {
    private val searcher = Searcher(variant)

    fun cancel() = searcher.cancel()

    fun review(position: Position, move: Move, index: Int): MoveReview {
        val scored = searcher.scoreMoves(position, depth, millisPerMove)
        val best = scored.first()
        val mine = scored.firstOrNull { it.first.sameEffect(move) } ?: best
        val grade = if (scored.size == 1) Grade.FORCED else grade(mine.second, best.second)
        return MoveReview(
            index, position.turn, move, if (mine.second >= best.second) move else best.first, mine.second, best.second, grade,
            if (position.turn == Side.GOLD) mine.second else -mine.second,
            best.first.captures > move.captures && best.second > mine.second,
        )
    }

    /** Analyse toute la partie ; [progress] reçoit le nombre de coups traités. */
    fun analyse(game: Game, progress: (Int) -> Unit = {}, active: () -> Boolean = { true }): List<MoveReview> {
        val out = ArrayList<MoveReview>()
        for ((i, move) in game.moves.withIndex()) {
            if (!active()) break
            out.add(review(game.positions[i], move, i))
            progress(i + 1)
        }
        return out
    }

    companion object {
        fun grade(played: Int, best: Int): Grade {
            if (Searcher.isWin(best) && !Searcher.isWin(played)) return Grade.BLUNDER
            if (Searcher.isLoss(played) && !Searcher.isLoss(best)) return Grade.BLUNDER
            if (Searcher.isWin(best) || Searcher.isLoss(best)) return Grade.EXCELLENT
            val loss = best - played
            return when {
                loss <= 10 -> Grade.EXCELLENT
                loss <= 40 -> Grade.GOOD
                loss <= 100 -> Grade.INACCURACY
                loss <= 250 -> Grade.MISTAKE
                else -> Grade.BLUNDER
            }
        }
    }
}
