package com.kbs.words.engine.tools

import com.kbs.words.engine.Ai
import com.kbs.words.engine.AiDecision
import com.kbs.words.engine.AiLevel
import com.kbs.words.engine.Game
import com.kbs.words.engine.Language
import com.kbs.words.engine.PlayerState
import com.kbs.words.engine.TestSupport
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Matchs entre niveaux, chaque tirage joué deux fois en échangeant les places.
 * Arguments : paires « a-b:tirages » (ex. 1-2:100 9-10:10), langue via -Dkbs.lang.
 * Un « f » après un niveau lui donne le temps de réflexion d'une partie (AiLevel.forPlay) : « 9f-9:10 ».
 * -Dkbs.slow=4 compte le temps quatre fois plus vite : les limites de réflexion se heurtent alors comme sur un
 * téléphone quatre fois plus lent que cet ordinateur (les durées affichées sont celles de ce téléphone).
 */
private class Tally {
    var wins = 0.0
    var games = 0
    val score = LongArray(2)
    var spread = 0L
    val time = LongArray(2)
    val worst = LongArray(2)
    val decisions = IntArray(2)
}

fun main(args: Array<String>) {
    val language = Language.of(System.getProperty("kbs.lang") ?: "fr")
    val lexicon = TestSupport.lexicon(language)
    val slow = (System.getProperty("kbs.slow") ?: "1").toLong()
    val clock = { System.nanoTime() / 1_000_000 * slow }
    for (spec in args) {
        val (pair, count) = spec.split(":")
        val names = pair.split("-")
        val fast = names.map { it.endsWith("f") }
        val (a, b) = names.map { it.removeSuffix("f").toInt() }
        val levels = intArrayOf(a, b)
        val tally = Tally()
        val pool = Executors.newFixedThreadPool(2)
        for (seed in 0 until count.toInt()) for (swap in 0..1) {
            pool.execute {
                val seats = if (swap == 0) intArrayOf(0, 1) else intArrayOf(1, 0)
                val players = seats.map { PlayerState("L${levels[it]}", levels[it]) }
                val game = Game.create(language, players, 1000L + seed)
                val ai = Ai(lexicon, language)
                val random = Random(seed * 2 + swap)
                val time = LongArray(2)
                val worst = LongArray(2)
                val decisions = IntArray(2)
                while (!game.isOver) {
                    val who = seats[game.current]
                    val start = System.nanoTime()
                    val d = ai.decide(game.viewFor(game.current), AiLevel.of(levels[who]).let { if (fast[who]) it.forPlay() else it }, random, clock)
                    val ms = (System.nanoTime() - start) / 1_000_000 * slow
                    time[who] += ms
                    worst[who] = maxOf(worst[who], ms)
                    decisions[who]++
                    when (d) {
                        is AiDecision.Play -> check(game.play(d.move.placements(), lexicon).ok)
                        is AiDecision.Exchange -> check(game.exchange(d.tiles))
                        AiDecision.Pass -> game.pass()
                    }
                }
                val sa = game.players[seats.indexOf(0)].score
                val sb = game.players[seats.indexOf(1)].score
                synchronized(tally) {
                    tally.games++
                    tally.wins += if (sb > sa) 1.0 else if (sb == sa) 0.5 else 0.0
                    tally.score[0] += sa.toLong()
                    tally.score[1] += sb.toLong()
                    tally.spread += (sb - sa).toLong()
                    for (i in 0..1) {
                        tally.time[i] += time[i]
                        tally.worst[i] = maxOf(tally.worst[i], worst[i])
                        tally.decisions[i] += decisions[i]
                    }
                }
            }
        }
        pool.shutdown()
        pool.awaitTermination(3, TimeUnit.HOURS)
        println(
            "RESULT ${language.code} ${names[0]} vs ${names[1]} games=${tally.games} " +
                "winRateOfSecond=${"%.1f".format(100 * tally.wins / tally.games)}% " +
                "avg=${tally.score[0] / tally.games}/${tally.score[1] / tally.games} " +
                "spread=${"%.1f".format(tally.spread.toDouble() / tally.games)} " +
                "msPerMove=${tally.time[0] / maxOf(1, tally.decisions[0])}/${tally.time[1] / maxOf(1, tally.decisions[1])} " +
                "worstMs=${tally.worst[0]}/${tally.worst[1]}",
        )
    }
}
