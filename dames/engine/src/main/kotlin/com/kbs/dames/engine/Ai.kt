package com.kbs.dames.engine

import kotlin.random.Random

/**
 * Niveau du Grand Maître KBS. Les niveaux diffèrent par la profondeur ou le temps de recherche et par
 * la richesse de l'évaluation, jamais par des erreurs tirées au sort.
 */
data class Level(
    val number: Int,
    val label: String,
    val detail: String,
    val depth: Int,
    /** Limite de réflexion ; la profondeur [depth] reste le plafond. */
    val millis: Long,
    val eval: Int,
    /** Prolonge la recherche tant qu'une prise est obligatoire. */
    val quiescence: Boolean,
    /**
     * Réflexion maximale quand l'IA joue une partie, pendule ou non : plus courte que [millis], qui reste
     * la limite des conseils et des analyses, où la qualité compte plus que la rapidité.
     */
    val play: Long = millis,
) {
    /** Ce niveau tel qu'il joue une partie : réflexion plafonnée à [play]. */
    fun forPlay(): Level = if (play >= millis) this else copy(millis = play)

    companion object {
        val ALL: List<Level> = listOf(
            Level(1, "Débutant", "Ne voit que le coup qu'il joue.", 1, 800, 0, false, 300),
            Level(2, "Facile", "Regarde la réponse adverse.", 2, 800, 1, false, 300),
            Level(3, "Apprenti", "Suit les prises jusqu'au bout.", 2, 800, 1, true, 300),
            Level(4, "Intermédiaire", "Calcule quatre demi-coups.", 4, 800, 2, true, 500),
            Level(5, "Confirmé", "Jusqu'à six demi-coups, une demi-seconde au plus.", 6, 500, 2, true, 400),
            Level(6, "Avancé", "Jusqu'à huit demi-coups, une demi-seconde au plus.", 8, 1_000, 3, true, 500),
            Level(7, "Expert", "Jusqu'à dix demi-coups, une seconde au plus.", 10, 1_500, 3, true, 800),
            Level(8, "Maître", "Joue en une seconde environ.", 40, 3_000, 3, true, 1_000),
            Level(9, "Grand Maître", "Joue en une seconde et demie environ.", 40, 5_000, 3, true, 1_500),
            Level(10, "Légende KBS", "Joue en deux secondes et demie environ.", 40, 9_000, 3, true, 2_500),
        )

        fun of(number: Int): Level = ALL[number.coerceIn(1, ALL.size) - 1]
    }
}

/** Évaluation statique d'une position, du point de vue du camp au trait. Un pion vaut 100. */
class Evaluator(private val variant: Variant) {
    private val geo = variant.geometry
    private val size = variant.size
    private val kingValue = if (variant.flyingKings) 320 else 160

    /** Cases devant un pion, jusqu'à la rangée de promotion (cône d'avance). */
    private val cone: Array<LongArray> = Array(2) { s ->
        LongArray(geo.squares) { sq ->
            var mask = 0L
            val row = geo.row(sq)
            val col = geo.col(sq)
            for (other in 0 until geo.squares) {
                val ahead = if (s == Side.GOLD.ordinal) row - geo.row(other) else geo.row(other) - row
                if (ahead > 0 && kotlin.math.abs(geo.col(other) - col) <= ahead) mask = mask or (1L shl other)
            }
            mask
        }
    }
    private val center: Long = mask { row, col -> row in size / 2 - 2..size / 2 + 1 && col in 2..size - 3 }
    private val edge: Long = mask { _, col -> col == 0 || col == size - 1 }
    private val leftHalf: Long = mask { _, col -> col < size / 2 }
    private val goldBack: Long = mask { row, _ -> row == size - 1 }
    private val blackBack: Long = mask { row, _ -> row == 0 }

    private fun mask(test: (Int, Int) -> Boolean): Long {
        var m = 0L
        for (sq in 0 until geo.squares) if (test(geo.row(sq), geo.col(sq))) m = m or (1L shl sq)
        return m
    }

    fun evaluate(p: Position, features: Int): Int {
        val score = side(p, Side.GOLD, features) - side(p, Side.BLACK, features)
        return (if (p.turn == Side.GOLD) score else -score) + if (features >= 2) 3 else 0
    }

    private fun side(p: Position, side: Side, features: Int): Int {
        val men = p.men(side)
        val kings = p.kings(side)
        var score = men.countOneBits() * 100 + kings.countOneBits() * kingValue
        if (features == 0) return score
        var bits = men
        while (bits != 0L) {
            val sq = bits.countTrailingZeroBits()
            bits = bits and (bits - 1)
            val advance = if (side == Side.GOLD) size - 1 - geo.row(sq) else geo.row(sq)
            score += advance * 3
            if (features >= 3 && advance >= size / 2) {
                // Pion passé : aucune pièce adverse ne peut plus lui barrer la route.
                if (cone[side.ordinal][sq] and p.pieces(side.other) == 0L) score += 15 + advance * 5
            }
        }
        if (features < 2) return score
        score += (men and center).countOneBits() * 5 + (kings and center).countOneBits() * 4
        score -= (men and edge).countOneBits() * 2
        if (p.men(side.other) != 0L) {
            score += (men and if (side == Side.GOLD) goldBack else blackBack).countOneBits() * 9
        }
        if (features >= 3) {
            val all = p.pieces(side)
            val left = (all and leftHalf).countOneBits()
            score -= kotlin.math.abs(2 * left - all.countOneBits()) * 3
            score += mobility(p, side, men) * 2
            // Dame sur la grande diagonale : utile en finale.
            var k = kings
            while (k != 0L) {
                val sq = k.countTrailingZeroBits()
                k = k and (k - 1)
                if (geo.onLongDiagonal(sq)) score += 8
            }
        }
        return score
    }

    private fun mobility(p: Position, side: Side, men: Long): Int {
        val occupied = p.occupied
        val first = if (side == Side.GOLD) 0 else 2
        var total = 0
        var bits = men
        while (bits != 0L) {
            val sq = bits.countTrailingZeroBits()
            bits = bits and (bits - 1)
            for (d in first..first + 1) {
                val to = geo.neighbor[d][sq]
                if (to >= 0 && occupied and (1L shl to) == 0L) total++
            }
        }
        return total
    }
}

/** Résultat d'une recherche. Le score est vu par le camp au trait ; voir [Searcher.isWin]. */
data class SearchResult(val move: Move, val score: Int, val depth: Int, val line: List<Move>, val nodes: Long)

/** Alpha-bêta itératif avec table de transposition. Une instance par réflexion à la fois. */
class Searcher(private val variant: Variant) {
    private val generator = MoveGenerator(variant)
    private val evaluator = Evaluator(variant)

    private class Entry(val key: Long, val depth: Int, val score: Int, val flag: Int, val move: Move?)

    private val table = arrayOfNulls<Entry>(TABLE_SIZE)
    private val path = LongArray(MAX_PLY + 1)
    private val killers = arrayOfNulls<Move>(MAX_PLY + 1)
    private val history = IntArray(64 * 64)
    private var played = HashSet<Long>()
    private var deadline = 0L
    private var nodes = 0L
    private var stopped = false
    private var features = 3
    private var quiescence = true

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    /**
     * Meilleur coup pour le niveau donné. [seen] : positions déjà apparues dans la partie, pour ne pas
     * répéter une position quand on gagne. Null s'il n'y a aucun coup.
     */
    fun search(position: Position, level: Level, seen: LongArray = LongArray(0), seed: Long = 0): SearchResult? {
        features = level.eval
        quiescence = level.quiescence
        deadline = System.currentTimeMillis() + level.millis
        nodes = 0
        stopped = false
        cancelled = false
        table.fill(null)
        killers.fill(null)
        history.fill(0)
        played = seen.toHashSet()
        val random = Random(seed)
        val root = generator.moves(position).shuffled(random).toMutableList()
        if (root.isEmpty()) return null
        if (root.size == 1 && level.depth >= 8) {
            return SearchResult(root[0], evaluator.evaluate(position, features), 0, listOf(root[0]), 1)
        }
        var best = root[0]
        var bestScore = 0
        var reached = 0
        path[0] = position.hash()
        for (depth in 1..level.depth) {
            var alpha = -INFINITY
            var iterationBest: Move? = null
            var index = 0
            while (index < root.size) {
                val move = root[index]
                val child = position.after(move)
                var score: Int
                if (index == 0) {
                    score = -negamax(child, depth - 1, -INFINITY, -alpha, 1)
                } else {
                    score = -negamax(child, depth - 1, -alpha - 1, -alpha, 1)
                    if (!stopped && score > alpha) score = -negamax(child, depth - 1, -INFINITY, -alpha, 1)
                }
                if (stopped) break
                if (score > alpha) {
                    alpha = score
                    iterationBest = move
                }
                index++
            }
            if (iterationBest != null) {
                // Même interrompue, l'itération a examiné en premier le meilleur coup précédent.
                best = iterationBest
                bestScore = alpha
                root.remove(best)
                root.add(0, best)
            }
            if (stopped) break
            reached = depth
            if (isWin(bestScore) || isLoss(bestScore)) break
            // Inutile de commencer une profondeur qui ne finira pas.
            if (level.millis - (deadline - System.currentTimeMillis()) > level.millis * 6 / 10) break
        }
        return SearchResult(best, bestScore, reached, line(position, best), nodes)
    }

    /** Score exact de chaque coup à profondeur fixe : analyse, défis et conseils. */
    fun scoreMoves(position: Position, depth: Int, millis: Long = 60_000, seen: LongArray = LongArray(0)): List<Pair<Move, Int>> {
        features = 3
        quiescence = true
        deadline = System.currentTimeMillis() + millis
        nodes = 0
        stopped = false
        cancelled = false
        table.fill(null)
        killers.fill(null)
        history.fill(0)
        played = seen.toHashSet()
        path[0] = position.hash()
        var result = generator.moves(position).map { it to 0 }
        for (d in 1..depth) {
            val next = ArrayList<Pair<Move, Int>>(result.size)
            for ((move, _) in result) {
                val score = -negamax(position.after(move), d - 1, -INFINITY, INFINITY, 1)
                if (stopped) break
                next.add(move to score)
            }
            if (stopped) break
            result = next.sortedByDescending { it.second }
        }
        return result
    }

    private fun line(position: Position, first: Move): List<Move> {
        val out = arrayListOf(first)
        var p = position.after(first)
        val visited = HashSet<Long>()
        while (out.size < 12) {
            val key = p.hash()
            if (!visited.add(key)) break
            val entry = table[index(key)] ?: break
            if (entry.key != key) break
            val move = entry.move ?: break
            if (generator.moves(p).none { it == move }) break
            out.add(move)
            p = p.after(move)
        }
        return out
    }

    private fun index(key: Long): Int = (key ushr 40).toInt() and (TABLE_SIZE - 1)

    private fun negamax(p: Position, depth: Int, alphaIn: Int, beta: Int, ply: Int): Int {
        if (stopped) return 0
        if (++nodes and 1023L == 0L && (cancelled || System.currentTimeMillis() > deadline)) {
            stopped = true
            return 0
        }
        val key = p.hash()
        // Répétition dans la ligne calculée ou dans la partie : valeur d'une nulle.
        var i = ply - 2
        while (i >= 0) {
            if (path[i] == key) return 0
            i -= 2
        }
        if (ply <= 2 && key in played) return 0

        val capture = generator.hasCapture(p)
        if (ply >= MAX_PLY || (depth <= 0 && !(quiescence && capture))) {
            val moves = if (capture) null else generator.moves(p)
            return if (moves != null && moves.isEmpty()) -WIN + ply else evaluator.evaluate(p, features)
        }

        var alpha = alphaIn
        val entry = table[index(key)]
        var hashMove: Move? = null
        if (entry != null && entry.key == key) {
            hashMove = entry.move
            if (entry.depth >= depth) {
                val score = fromTable(entry.score, ply)
                when {
                    entry.flag == EXACT -> return score
                    entry.flag == LOWER && score >= beta -> return score
                    entry.flag == UPPER && score <= alpha -> return score
                }
            }
        }

        val moves = generator.moves(p)
        if (moves.isEmpty()) return -WIN + ply
        // Un coup forcé ne coûte pas de profondeur (sauf aux premiers niveaux).
        val nextDepth = if (moves.size == 1 && features >= 2 && depth > 0 && ply < 2 * MAX_PLY / 3) depth else depth - 1
        val ordered = order(moves, hashMove, ply)
        path[ply] = key
        var best = -INFINITY
        var bestMove: Move? = null
        for ((index, move) in ordered.withIndex()) {
            val child = p.after(move)
            var score: Int
            if (index == 0) {
                score = -negamax(child, nextDepth, -beta, -alpha, ply + 1)
            } else {
                score = -negamax(child, nextDepth, -alpha - 1, -alpha, ply + 1)
                if (score > alpha && score < beta) score = -negamax(child, nextDepth, -beta, -alpha, ply + 1)
            }
            if (stopped) return 0
            if (score > best) {
                best = score
                bestMove = move
            }
            if (score > alpha) alpha = score
            if (alpha >= beta) {
                if (!move.isCapture) {
                    killers[ply] = move
                    history[move.from * 64 + move.to] += depth * depth
                }
                break
            }
        }
        val flag = if (best <= alphaIn) UPPER else if (best >= beta) LOWER else EXACT
        table[index(key)] = Entry(key, depth, toTable(best, ply), flag, bestMove)
        return best
    }

    private fun order(moves: List<Move>, hashMove: Move?, ply: Int): List<Move> {
        if (moves.size < 2) return moves
        val killer = killers[ply]
        val keys = IntArray(moves.size) {
            val m = moves[it]
            when {
                hashMove != null && m == hashMove -> 1_000_000_000
                m.isCapture -> 1_000_000 + m.captures * 1000 + if (m.promotes) 500 else 0
                m.promotes -> 900_000
                killer != null && m == killer -> 800_000
                else -> history[m.from * 64 + m.to].coerceAtMost(700_000)
            }
        }
        return moves.indices.sortedByDescending { keys[it] }.map { moves[it] }
    }

    private fun toTable(score: Int, ply: Int): Int =
        if (isWin(score)) score + ply else if (isLoss(score)) score - ply else score

    private fun fromTable(score: Int, ply: Int): Int =
        if (isWin(score)) score - ply else if (isLoss(score)) score + ply else score

    companion object {
        const val WIN = 100_000
        private const val INFINITY = 1_000_000
        private const val MAX_PLY = 60
        private const val TABLE_SIZE = 1 shl 17
        private const val EXACT = 0
        private const val LOWER = 1
        private const val UPPER = 2

        /** Victoire forcée trouvée par le calcul. */
        fun isWin(score: Int): Boolean = score > WIN - 1000
        fun isLoss(score: Int): Boolean = score < -WIN + 1000
    }
}
