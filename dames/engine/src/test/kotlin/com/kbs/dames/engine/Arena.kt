package com.kbs.dames.engine.tools

import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Searcher
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import kotlin.random.Random

/**
 * Mesure la force relative de deux niveaux : mêmes ouvertures tirées au sort, couleurs échangées.
 * Usage : Arena variante niveauA niveauB ouvertures [diviseur de temps]
 */
fun main(args: Array<String>) {
    val variant = Variant.valueOf(args[0])
    val divisor = args.getOrNull(4)?.toLong() ?: 1L
    fun level(n: Int) = Level.of(n).let { it.copy(millis = it.millis / divisor) }
    val a = level(args[1].toInt())
    val b = level(args[2].toInt())
    var wins = 0
    var draws = 0
    var losses = 0
    val searchers = arrayOf(Searcher(variant), Searcher(variant))
    var slowest = 0L
    for (opening in 0 until args[3].toInt()) {
        for (aSide in Side.entries) {
            val game = Game(variant)
            val random = Random(1000L + opening)
            repeat(4) { if (!game.over) game.play(game.legalMoves().random(random)) }
            var plies = 0
            while (!game.over && plies < 200) {
                val isA = game.turn == aSide
                val start = System.currentTimeMillis()
                val r = searchers[if (isA) 0 else 1].search(game.position, if (isA) a else b, game.hashes(), opening * 977L + plies)!!
                slowest = maxOf(slowest, System.currentTimeMillis() - start)
                check(game.play(r.move))
                plies++
            }
            // Une partie interminable est jugée au matériel : deux pions d'avance ou plus gagnent.
            val winner = game.result?.winner ?: run {
                val p = game.position
                val diff = Side.entries.map { p.count(it) + 2 * p.kings(it).countOneBits() }
                when {
                    game.over -> null
                    diff[0] - diff[1] >= 2 -> Side.GOLD
                    diff[1] - diff[0] >= 2 -> Side.BLACK
                    else -> null
                }
            }
            when (winner) {
                null -> draws++
                aSide -> wins++
                else -> losses++
            }
        }
    }
    val total = wins + draws + losses
    println(
        "$variant niveau ${a.number} contre ${b.number} : $total parties, $wins victoires, $draws nulles, $losses défaites" +
            " — score %.1f %%, coup le plus long $slowest ms".format(100.0 * (wins + draws / 2.0) / total),
    )
}
