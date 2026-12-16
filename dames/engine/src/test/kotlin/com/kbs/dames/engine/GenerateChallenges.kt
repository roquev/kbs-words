package com.kbs.dames.engine.tools

import com.kbs.dames.engine.ChallengeType
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Move
import com.kbs.dames.engine.MoveGenerator
import com.kbs.dames.engine.Position
import com.kbs.dames.engine.Searcher
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import java.io.File
import kotlin.random.Random

/**
 * Fabrique les défis à partir de parties du moteur et de finales tirées au sort, puis ne garde que
 * les positions où la solution est unique d'après le calcul. Usage : GenerateChallenges fichier minutes
 */
private class Maker(val variant: Variant, seed: Long, val sink: String) {
    val random = Random(seed)
    val generator = MoveGenerator(variant)
    val searcher = Searcher(variant)
    val found = ArrayList<Pair<ChallengeType, String>>()
    private val seen = HashSet<Long>()
    val wanted = HashMap<ChallengeType, Int>()

    fun need(type: ChallengeType) = (wanted[type] ?: 0) > found.count { it.first == type }

    fun material(p: Position, side: Side): Int {
        fun of(s: Side) = p.men(s).countOneBits() * 100 + p.kings(s).countOneBits() * 300
        return of(side) - of(side.other)
    }

    private fun scores(p: Position, depth: Int) = searcher.scoreMoves(p, depth, 1500)

    private fun unique(list: List<Pair<Move, Int>>, margin: Int): Boolean {
        if (list.size < 2) return true
        val best = list[0].second
        val second = list[1].second
        return if (Searcher.isWin(best)) !Searcher.isWin(second) else best - second >= margin
    }

    private fun add(type: ChallengeType, start: Position, line: List<Move>) {
        if (!seen.add(start.hash())) return
        File(sink).appendText("${type.name}|${variant.name}|${start.toFen()}|${line.joinToString(" ")}\n")
        found.add(type to "${type.name}|${variant.name}|${start.toFen()}|${line.joinToString(" ")}")
        System.err.println("$variant $type ${found.count { it.first == type }}")
    }

    /** Déroule la solution tant que le joueur n'a qu'un seul bon coup, jusqu'à ce que [done] soit vrai. */
    private fun line(start: Position, depth: Int, margin: Int, done: (Position, List<Move>) -> Boolean): List<Move>? {
        var p = start
        val moves = ArrayList<Move>()
        while (moves.size < 9) {
            val mine = scores(p, depth)
            if (mine.isEmpty() || !unique(mine, margin)) return null
            moves.add(mine[0].first)
            p = p.after(mine[0].first)
            if (done(p, moves)) return moves
            val replies = scores(p, depth - 1)
            if (replies.isEmpty()) return null
            moves.add(replies[0].first)
            p = p.after(replies[0].first)
        }
        return null
    }

    fun middleGame(p: Position, depth: Int) {
        val moves = generator.moves(p)
        if (moves.size < 2) return
        val side = p.turn
        val base = material(p, side)
        // Tri rapide avant la vérification plus profonde.
        val quick = searcher.scoreMoves(p, 4, 500)
        if (quick.size < 2) return
        val spread = quick[0].second - quick[1].second
        val capture = moves[0].isCapture
        val deepWorth = spread >= 80 || Searcher.isWin(quick[0].second) || capture
        if (!deepWorth && !need(ChallengeType.COMBINATION)) return
        val deep = scores(p, depth)
        if (deep.size < 2 || !unique(deep, 100)) return
        val best = deep[0].first
        val bestScore = deep[0].second
        val after = p.after(best)
        val quietWin = { q: Position, _: List<Move> -> generator.moves(q).isEmpty() }
        val gained = { q: Position, _: List<Move> ->
            generator.moves(q).isEmpty() || (material(q, side) - base >= 100 && !generator.hasCapture(q))
        }
        val promoted = { _: Position, l: List<Move> -> l.last().promotes }

        if (capture && need(ChallengeType.CAPTURE) && unique(deep, 150)) {
            line(p, depth, 100, { q, _ -> !generator.hasCapture(q) || generator.moves(q).isEmpty() })
                ?.let { add(ChallengeType.CAPTURE, p, it); return }
        }
        // Combinaison : un coup calme qui donne une prise obligatoire à l'adversaire et rapporte.
        if (!capture && need(ChallengeType.COMBINATION) && generator.hasCapture(after) &&
            (Searcher.isWin(bestScore) || bestScore - base >= 90)
        ) {
            line(p, depth, 100, gained)?.let { if (it.size >= 3) { add(ChallengeType.COMBINATION, p, it); return } }
        }
        if (!capture && need(ChallengeType.WIN) && Searcher.isWin(bestScore) && unique(deep, 100) && p.count(side) >= 3) {
            line(p, depth, 100, quietWin)?.let { if (it.size >= 3) { add(ChallengeType.WIN, p, it); return } }
        }
        if (need(ChallengeType.PROMOTION) && p.men(side) != 0L && !Searcher.isLoss(bestScore) && bestScore >= base - 30) {
            line(p, depth, 80, promoted)?.let { if (it.size in 1..5) { add(ChallengeType.PROMOTION, p, it); return } }
        }
        if (!capture && need(ChallengeType.TRAP) && deep.size >= 5 && !Searcher.isWin(bestScore) &&
            unique(deep, 140) && bestScore >= base - 40 && bestScore <= base + 60
        ) {
            add(ChallengeType.TRAP, p, listOf(best))
        }
    }

    /** Finale au hasard : [strong] a au moins autant de pièces que l'autre camp. */
    fun randomEnding(mine: IntArray, theirs: IntArray): Position? {
        val geo = variant.geometry
        val side = if (random.nextBoolean()) Side.GOLD else Side.BLACK
        val free = (0 until variant.squares).shuffled(random).iterator()
        var goldMen = 0L
        var goldKings = 0L
        var blackMen = 0L
        var blackKings = 0L
        fun place(s: Side, king: Boolean) {
            var sq = free.next()
            while (!king && (geo.row(sq) == geo.promotionRow(s) || geo.row(sq) == geo.promotionRow(s.other))) sq = free.next()
            val bit = 1L shl sq
            if (s == Side.GOLD) {
                if (king) goldKings = goldKings or bit else goldMen = goldMen or bit
            } else {
                if (king) blackKings = blackKings or bit else blackMen = blackMen or bit
            }
        }
        repeat(mine[0]) { place(side, false) }
        repeat(mine[1]) { place(side, true) }
        repeat(theirs[0]) { place(side.other, false) }
        repeat(theirs[1]) { place(side.other, true) }
        val p = Position(goldMen, goldKings, blackMen, blackKings, side)
        // Position calme : personne n'a de prise immédiate.
        if (generator.hasCapture(p) || generator.hasCapture(p.copy(turn = side.other))) return null
        return p
    }

    fun winningEnding(depth: Int) {
        if (!need(ChallengeType.ENDGAME)) return
        val shapes = listOf(
            intArrayOf(0, 2) to intArrayOf(1, 0), intArrayOf(2, 1) to intArrayOf(2, 0), intArrayOf(1, 1) to intArrayOf(1, 0),
            intArrayOf(3, 0) to intArrayOf(2, 0), intArrayOf(2, 1) to intArrayOf(0, 1), intArrayOf(4, 0) to intArrayOf(3, 0),
        )
        val (a, b) = shapes[random.nextInt(shapes.size)]
        val p = randomEnding(a, b) ?: return
        val quick = searcher.scoreMoves(p, depth, 1200)
        if (quick.size < 3 || !Searcher.isWin(quick[0].second) || Searcher.isWin(quick[1].second)) return
        if (Searcher.WIN - quick[0].second < 5) return
        line(p, depth, 100, { q, _ -> generator.moves(q).isEmpty() })
            ?.let { add(ChallengeType.ENDGAME, p, it) }
            ?: run {
                // Gain long : on valide le premier coup, le reste se joue contre le moteur.
                add(ChallengeType.ENDGAME, p, listOf(quick[0].first))
            }
    }

    fun savingEnding(depth: Int) {
        if (!need(ChallengeType.DRAW)) return
        val shapes = listOf(
            intArrayOf(0, 1) to intArrayOf(2, 0), intArrayOf(0, 1) to intArrayOf(1, 1), intArrayOf(1, 0) to intArrayOf(0, 1),
            intArrayOf(2, 0) to intArrayOf(3, 0), intArrayOf(1, 1) to intArrayOf(2, 1), intArrayOf(2, 0) to intArrayOf(2, 0),
        )
        val (a, b) = shapes[random.nextInt(shapes.size)]
        val p = randomEnding(a, b) ?: return
        val moves = searcher.scoreMoves(p, depth, 1200)
        if (moves.size < 3 || Searcher.isLoss(moves[0].second) || Searcher.isWin(moves[0].second)) return
        if (!Searcher.isLoss(moves[1].second)) return
        // La défaite des autres coups ne doit pas être visible au premier regard.
        if (moves.drop(1).all { Searcher.WIN + it.second <= 3 }) return
        val deeper = searcher.scoreMoves(p, depth + 4, 2500)
        if (deeper.isEmpty() || deeper[0].first != moves[0].first || Searcher.isLoss(deeper[0].second)) return
        add(ChallengeType.DRAW, p, listOf(moves[0].first))
    }

    fun selfPlay(depth: Int, seed: Int, active: () -> Boolean) {
        val game = Game(variant)
        val players = Searcher(variant)
        val strength = 3 + random.nextInt(2)
        var plies = 0
        while (!game.over && plies < 120 && active()) {
            val legal = game.legalMoves()
            val move = if (random.nextInt(100) < 16) legal.random(random)
            else players.search(game.position, Level.of(strength).copy(millis = 300), game.hashes(), seed * 1000L + plies)!!.move
            game.play(move)
            plies++
            if (plies > 8 && !game.over) middleGame(game.position, depth - 1)
        }
    }
}

fun main(args: Array<String>) {
    val out = File(args[0])
    val minutes = args[1].toDouble()
    val seed = args.getOrNull(2)?.toLong() ?: 20261216L
    val start = System.currentTimeMillis()
    val lines = ArrayList<String>()
    val plan = listOf(Variant.INTERNATIONAL to 0.6, Variant.BRAZILIAN to 0.2, Variant.ENGLISH to 0.2)
    var spent = 0.0
    for ((variant, share) in plan) {
        spent += share
        val deadline = start + (minutes * 60_000 * spent).toLong()
        val maker = Maker(variant, seed + variant.ordinal, args[0] + ".live")
        val each = if (variant == Variant.INTERNATIONAL) 12 else 4
        ChallengeType.entries.forEach { maker.wanted[it] = each }
        // Une variante sans règle majoritaire ni dame volante offre d'autres occasions.
        var game = 0
        val active = { System.currentTimeMillis() < deadline && ChallengeType.entries.any { maker.need(it) } }
        while (active()) {
            maker.selfPlay(if (variant == Variant.INTERNATIONAL) 8 else 9, game++, active)
            repeat(25) {
                if (active()) {
                    maker.winningEnding(11)
                    maker.savingEnding(11)
                }
            }
            out.writeText((lines + maker.found.map { it.second }).joinToString("\n"))
        }
        lines.addAll(maker.found.map { it.second })
        out.writeText(lines.joinToString("\n"))
    }
    println("${lines.size} défis en ${(System.currentTimeMillis() - start) / 1000} s")
}
