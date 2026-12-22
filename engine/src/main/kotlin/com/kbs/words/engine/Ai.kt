package com.kbs.words.engine

import kotlin.math.abs
import kotlin.random.Random

/** Profil d'un niveau : ce qui change est la connaissance et la stratégie, jamais le tirage. */
data class AiLevel(
    val number: Int,
    val title: String,
    val description: String,
    /** Classe de fréquence maximale du vocabulaire connu (8 = tout). */
    val maxTier: Int,
    val maxLength: Int,
    /** Faux : juge un coup à la valeur de ses lettres, sans voir les cases spéciales. */
    val premiumAware: Boolean,
    /** Choisit au hasard parmi les n meilleurs coups selon son propre jugement. */
    val choice: Int,
    val leaveWeight: Double,
    val defenseWeight: Double,
    val exchanges: Boolean,
    /** Coups départagés par simulation de la réponse adverse (0 = aucun). */
    val candidates: Int = 0,
    val samples: Int = 0,
    val endgameDepth: Int = 0,
    val timeBudgetMs: Long = 0,
    /** Part (en %) des mots rares (classe 8) que le niveau connaît en plus de [maxTier]. */
    val rarePercent: Int = 0,
    /** 1 : réponse adverse ; 2 : réponse adverse puis propre coup suivant. */
    val plies: Int = 1,
    /**
     * Temps de réflexion (ms) quand l'ordinateur joue une partie, version 1.7.0. Il ne dépend pas du temps par tour
     * choisi. [timeBudgetMs] reste le temps de réflexion complet, gardé pour les mesures.
     */
    val playBudgetMs: Long = timeBudgetMs,
) {
    /** Le même niveau avec le temps de réflexion d'une partie. */
    fun forPlay(): AiLevel = if (playBudgetMs == timeBudgetMs) this else copy(timeBudgetMs = playBudgetMs)

    companion object {
        val ALL: List<AiLevel> = listOf(
            AiLevel(1, "Débutant", "Mots très courants de 4 lettres au plus, sans viser les cases bonus.", 2, 4, false, 6, 0.0, 0.0, false),
            AiLevel(2, "Facile", "Vocabulaire courant, mots courts, choix hésitant.", 3, 5, true, 10, 0.0, 0.0, false),
            AiLevel(3, "Apprenti", "Commence à exploiter les bonus.", 4, 6, true, 6, 0.0, 0.0, false),
            AiLevel(4, "Intermédiaire", "Cherche de bons scores avec un vocabulaire étendu.", 5, 7, true, 3, 0.0, 0.0, false),
            AiLevel(5, "Confirmé", "Tous les longueurs de mots, commence à ménager son chevalet.", 6, 15, true, 2, 0.4, 0.0, false),
            AiLevel(6, "Avancé", "Meilleur coup, gestion du reliquat et échanges.", 7, 15, true, 1, 0.8, 0.0, true),
            AiLevel(7, "Expert", "Connaît une partie des mots rares et joue la défense.", 7, 15, true, 1, 1.0, 0.7, true, rarePercent = 30),
            AiLevel(8, "Maître", "Vocabulaire rare étendu, simule la réponse adverse, calcule la fin.", 7, 15, true, 1, 1.0, 0.7, true, 6, 12, 2, 1200, rarePercent = 65, playBudgetMs = 500),
            AiLevel(9, "Grand Maître", "Dictionnaire complet, simulations et fins de partie approfondies.", 8, 15, true, 1, 1.0, 0.7, true, 10, 30, 3, 2200, playBudgetMs = 800),
            AiLevel(10, "Légende", "Dictionnaire complet, anticipe la réponse adverse puis son propre coup suivant.", 8, 15, true, 1, 1.0, 0.7, true, 14, 60, 4, 3800, plies = 2, playBudgetMs = 1300),
        )

        fun of(number: Int): AiLevel = ALL[number.coerceIn(1, 10) - 1]
    }
}

data class AiReason(
    val score: Int,
    val kept: List<Int>,
    val leaveValue: Double,
    val risk: Double,
    val movesExamined: Int,
    val simulations: Int,
    val expectedReply: Double,
)

sealed class AiDecision {
    data class Play(val move: Move, val reason: AiReason) : AiDecision()
    data class Exchange(val tiles: List<Int>) : AiDecision()
    data object Pass : AiDecision()
}

/**
 * Intelligence artificielle locale. Elle ne reçoit qu'une [PlayerView] : le chevalet adverse
 * et l'ordre du sac lui sont structurellement inaccessibles.
 */
class Ai(
    private val lexicon: Lexicon,
    private val language: Language,
    private val leaves: LeaveModel = LeaveModel.of(language),
) {
    private val generator = MoveGenerator(lexicon, language)

    private class Rated(val move: Move, var equity: Double, val leave: Double, var risk: Double)

    fun decide(
        view: PlayerView,
        level: AiLevel,
        random: Random = Random.Default,
        clock: () -> Long = { System.nanoTime() / 1_000_000 },
    ): AiDecision {
        val started = clock()
        val moves = generator.allMoves(view.board, view.rack)
        val bagOpen = view.bagSize > 0
        val rated = moves.map { m ->
            val base = if (level.premiumAware) m.score.toDouble() else rawValue(m).toDouble()
            val leave = if (bagOpen && level.leaveWeight > 0) leaves.value(m.rackAfter(view.rack)) else 0.0
            Rated(m, base + level.leaveWeight * leave, leave, 0.0)
        }.sortedByDescending { it.equity }.toMutableList()

        var defense = level.defenseWeight
        if (level.number >= 9) defense *= if (view.scoreLead > 40) 1.5 else if (view.scoreLead < -40) 0.5 else 1.0
        var pool: List<Rated> = rated
        if (defense > 0) {
            val head = rated.take(80)
            for (r in head) {
                r.risk = risk(view.board, r.move)
                r.equity -= defense * r.risk
            }
            pool = head.sortedByDescending { it.equity } + rated.drop(80)
        }

        val endgame = !bagOpen && level.endgameDepth > 0 && view.opponentRackSizes.size == 1
        val wanted = when {
            endgame -> 14
            level.candidates > 0 -> level.candidates
            else -> level.choice
        }
        val known = ArrayList<Rated>(wanted)
        for (r in pool) {
            if (knows(view.board, r.move, level)) known.add(r)
            if (known.size >= wanted) break
        }

        if (level.exchanges && view.bagSize >= RACK_SIZE) {
            val best = known.firstOrNull()
            val (keepValue, give) = bestExchange(view.rack)
            if (best == null || (best.move.score < 22 && level.leaveWeight * keepValue > best.equity + 3)) {
                if (give.isNotEmpty()) return AiDecision.Exchange(give)
            }
        }
        if (known.isEmpty()) {
            return if (view.bagSize >= RACK_SIZE && view.rack.isNotEmpty()) {
                AiDecision.Exchange(view.rack.toList())
            } else {
                AiDecision.Pass
            }
        }

        var simulations = 0
        var reply = 0.0
        val chosen: Rated = when {
            endgame -> solveEndgame(view, level, known, started, clock)
            level.candidates > 0 && known.size > 1 -> {
                val result = simulate(view, level, known, random, started, clock)
                simulations = result.second
                reply = result.third
                result.first
            }
            level.choice > 1 -> known[random.nextInt(known.size)]
            else -> known[0]
        }
        val m = chosen.move
        return AiDecision.Play(
            m,
            AiReason(m.score, m.rackAfter(view.rack), chosen.leave, chosen.risk, moves.size, simulations, reply),
        )
    }

    private fun rawValue(m: Move): Int =
        m.tiles.sumOf { if (Tile.isBlank(it)) 0 else language.value(Tile.letter(it)) } * 2 + m.wordLength

    /** Le niveau connaît-il tous les mots formés par ce coup ? */
    private fun knows(board: Board, m: Move, level: AiLevel): Boolean {
        if (m.wordLength > level.maxLength) return false
        return formedWords(board, m).all { word ->
            val tier = lexicon.tier(word)
            tier in 1..level.maxTier || (tier == 8 && rareKnown(word) < level.rarePercent)
        }
    }

    /** Tirage fixe par mot : un niveau donné connaît toujours les mêmes mots rares. */
    private fun rareKnown(word: IntArray): Int = Math.floorMod((word.contentHashCode() * -1640531535) ushr 7, 100)

    private fun formedWords(board: Board, m: Move): List<IntArray> {
        val next = board.copy()
        for (i in m.cells.indices) next.put(m.cells[i], m.tiles[i])
        val out = ArrayList<IntArray>()
        out.add(IntArray(m.wordLength) { Tile.letter(next.tile(m.wordCells()[it])) })
        val step = if (m.vertical) 1 else SIZE
        for (cell in m.cells) {
            val fixed = if (m.vertical) cell / SIZE else cell % SIZE
            var pos = if (m.vertical) cell % SIZE else cell / SIZE
            fun at(p: Int) = if (m.vertical) fixed * SIZE + p else p * SIZE + fixed
            while (pos > 0 && !next.isEmpty(at(pos - 1))) pos--
            var c = at(pos)
            val letters = ArrayList<Int>()
            while (pos < SIZE && !next.isEmpty(c)) {
                letters.add(Tile.letter(next.tile(c)))
                pos++
                c += step
            }
            if (letters.size > 1) out.add(letters.toIntArray())
        }
        return out
    }

    /** Valeur des cases spéciales que le coup met nouvellement à portée de l'adversaire. */
    fun risk(board: Board, m: Move): Double {
        val placed = m.cells.toHashSet()
        var total = 0.0
        for (p in 0 until SIZE * SIZE) {
            val premium = Layout.premium(p)
            val weight = when (premium) {
                Premium.TW -> 9.0
                Premium.DW -> 3.5
                Premium.TL -> 2.5
                else -> continue
            }
            if (!board.isEmpty(p) || p in placed) continue
            val row = p / SIZE
            val col = p % SIZE
            if (board.occupied(row - 1, col) || board.occupied(row + 1, col) ||
                board.occupied(row, col - 1) || board.occupied(row, col + 1)
            ) {
                continue // déjà exposée avant ce coup
            }
            var nearest = 99
            for (cell in m.cells) {
                val r = cell / SIZE
                val c = cell % SIZE
                val distance = when {
                    r == row -> abs(c - col)
                    c == col -> abs(r - row)
                    abs(r - row) == 1 && abs(c - col) <= 4 -> abs(c - col) + 1
                    abs(c - col) == 1 && abs(r - row) <= 4 -> abs(r - row) + 1
                    else -> 99
                }
                if (distance < nearest) nearest = distance
            }
            if (nearest <= 5) total += weight / (1.0 + 0.35 * (nearest - 1))
        }
        return total
    }

    /** Meilleur reliquat à conserver et tuiles à remettre dans le sac. */
    fun bestExchange(rack: List<Int>): Pair<Double, List<Int>> {
        var bestValue = Double.NEGATIVE_INFINITY
        var give: List<Int> = emptyList()
        for (mask in 1 until (1 shl rack.size)) {
            val keep = rack.filterIndexed { i, _ -> mask and (1 shl i) == 0 }
            val value = leaves.value(keep) - 0.15 * (rack.size - keep.size)
            if (value > bestValue) {
                bestValue = value
                give = rack.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            }
        }
        return bestValue to give
    }

    private fun unseenTiles(view: PlayerView): MutableList<Int> {
        val out = ArrayList<Int>()
        for (t in view.unseen.indices) repeat(maxOf(0, view.unseen[t])) { out.add(t) }
        return out
    }

    /** Tirages hypothétiques, identiques pour tous les candidats (variance réduite). */
    private fun simulate(
        view: PlayerView,
        level: AiLevel,
        candidates: List<Rated>,
        random: Random,
        started: Long,
        clock: () -> Long,
    ): Triple<Rated, Int, Double> {
        val pool = unseenTiles(view)
        val replies = DoubleArray(candidates.size)
        val followUps = DoubleArray(candidates.size)
        val board = view.board.copy()
        val opponentSize = view.opponentRackSizes.firstOrNull() ?: 0
        var done = 0
        while (done < level.samples) {
            if (done >= 4 && clock() - started > level.timeBudgetMs) break
            pool.shuffle(random)
            val opponent = pool.take(minOf(opponentSize, pool.size))
            val draws = pool.drop(opponent.size).take(minOf(RACK_SIZE, view.bagSize))
            for ((i, c) in candidates.withIndex()) {
                val m = c.move
                for (k in m.cells.indices) board.put(m.cells[k], m.tiles[k])
                if (level.plies < 2) {
                    replies[i] += generator.bestScore(board, opponent)
                } else {
                    val answer = generator.bestMove(board, opponent)
                    if (answer != null) {
                        replies[i] += answer.score
                        for (k in answer.cells.indices) board.put(answer.cells[k], answer.tiles[k])
                    }
                    val next = m.rackAfter(view.rack).let { it + draws.take(RACK_SIZE - it.size) }
                    followUps[i] += generator.bestScore(board, next)
                    if (answer != null) for (cell in answer.cells) board.remove(cell)
                }
                for (cell in m.cells) board.remove(cell)
            }
            done++
        }
        if (done == 0) return Triple(candidates[0], 0, 0.0)
        var best = 0
        var bestValue = Double.NEGATIVE_INFINITY
        for (i in candidates.indices) {
            val c = candidates[i]
            var value = c.move.score - 0.8 * replies[i] / done - 0.3 * level.defenseWeight * c.risk
            value += if (level.plies < 2) {
                level.leaveWeight * c.leave
            } else {
                // Le coup suivant mesure déjà une partie de la valeur du reliquat.
                0.7 * level.leaveWeight * c.leave + 0.3 * followUps[i] / done
            }
            if (value > bestValue) {
                bestValue = value
                best = i
            }
        }
        return Triple(candidates[best], done * candidates.size, replies[best] / done)
    }

    // --- Fin de partie (sac vide : le chevalet adverse se déduit du décompte) ----------

    private fun value(rack: List<Int>): Int = rack.sumOf { language.value(it) }

    private fun solveEndgame(
        view: PlayerView,
        level: AiLevel,
        candidates: List<Rated>,
        started: Long,
        clock: () -> Long,
    ): Rated {
        val opponent = unseenTiles(view)
        val board = view.board.copy()
        var best = candidates[0]
        var alpha = -100_000
        for (c in candidates) {
            val m = c.move
            val rest = m.rackAfter(view.rack)
            val result = if (rest.isEmpty()) {
                m.score + 2 * value(opponent)
            } else {
                for (k in m.cells.indices) board.put(m.cells[k], m.tiles[k])
                val reply = negamax(board, opponent, rest, level.endgameDepth - 1, -100_000, m.score - alpha, started + level.timeBudgetMs, clock)
                for (cell in m.cells) board.remove(cell)
                m.score - reply
            }
            if (result > alpha) {
                alpha = result
                best = c
            }
            if (clock() - started > level.timeBudgetMs) break
        }
        return best
    }

    private fun negamax(
        board: Board,
        mine: List<Int>,
        theirs: List<Int>,
        depth: Int,
        alphaIn: Int,
        beta: Int,
        deadline: Long,
        clock: () -> Long,
    ): Int {
        if (depth <= 0 || clock() > deadline) return value(theirs) - value(mine)
        val moves = generator.allMoves(board, mine)
        moves.sortByDescending { it.score + if (it.size == mine.size) 2 * value(theirs) else 2 * it.tiles.size }
        var alpha = alphaIn
        var best = -100_000
        for (m in moves.take(if (depth >= 2) 7 else 10)) {
            val rest = m.rackAfter(mine)
            val result = if (rest.isEmpty()) {
                m.score + 2 * value(theirs)
            } else {
                for (k in m.cells.indices) board.put(m.cells[k], m.tiles[k])
                val reply = negamax(board, theirs, rest, depth - 1, m.score - beta, m.score - alpha, deadline, clock)
                for (cell in m.cells) board.remove(cell)
                m.score - reply
            }
            if (result > best) best = result
            if (best > alpha) alpha = best
            if (alpha >= beta) return best
        }
        // Passer reste toujours possible.
        val pass = if (moves.isEmpty()) {
            -negamax(board, theirs, mine, depth - 1, -beta, -alpha, deadline, clock)
        } else {
            -100_000
        }
        return maxOf(best, pass)
    }
}
