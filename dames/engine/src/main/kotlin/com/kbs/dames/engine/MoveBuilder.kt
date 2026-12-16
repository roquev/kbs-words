package com.kbs.dames.engine

/**
 * Saisie d'un coup case par case : on touche la pièce, puis chaque case d'arrivée d'une rafle ou
 * directement la case finale quand elle ne laisse pas d'ambiguïté.
 */
class MoveBuilder(private val legal: List<Move>) {
    private val chosen = ArrayList<Int>()

    /** Cases déjà choisies : la pièce, puis les étapes de la rafle. */
    val path: List<Int> get() = chosen

    /** Pièces qui peuvent jouer. */
    val movable: Set<Int> get() = legal.mapTo(HashSet()) { it.from }

    private fun matching(): List<Move> =
        if (chosen.isEmpty()) legal else legal.filter { m -> m.path.size > chosen.size && chosen.indices.all { m.path[it] == chosen[it] } }

    /** Prochaine étape possible. */
    val steps: Set<Int>
        get() = if (chosen.isEmpty()) emptySet() else matching().mapTo(HashSet()) { it.path[chosen.size] }

    /** Cases finales atteignables depuis la sélection. */
    val destinations: Set<Int>
        get() = if (chosen.isEmpty()) emptySet() else matching().mapTo(HashSet()) { it.to }

    /** Pièces prises par les étapes déjà choisies. */
    val takenSoFar: Long
        get() {
            val moves = matching()
            if (chosen.size < 2 || moves.isEmpty()) return 0
            var common = -1L
            for (m in moves) common = common and m.captured
            return common
        }

    fun clear() {
        chosen.clear()
    }

    /** Touche une case. Renvoie le coup quand il est complet, sinon null. */
    fun tap(square: Int): Move? {
        if (chosen.isNotEmpty()) {
            val moves = matching()
            val next = moves.filter { it.path[chosen.size] == square }
            val final = moves.filter { it.to == square }
            // Case finale sans ambiguïté : le coup est joué d'un seul geste.
            if (final.isNotEmpty() && final.all { it.sameEffect(final[0]) } && (next.isEmpty() || next.all { it.path.size == chosen.size + 1 })) {
                return done(final[0])
            }
            if (next.isNotEmpty()) {
                chosen.add(square)
                val complete = next.filter { it.path.size == chosen.size }
                if (complete.size == next.size) return done(complete[0])
                return null
            }
            if (final.isNotEmpty() && final.all { it.sameEffect(final[0]) }) return done(final[0])
        }
        // Nouvelle sélection, ou annulation de la sélection en cours.
        val same = chosen.firstOrNull() == square && chosen.size == 1
        chosen.clear()
        if (!same && square in movable) chosen.add(square)
        return null
    }

    private fun done(move: Move): Move {
        chosen.clear()
        return move
    }
}
