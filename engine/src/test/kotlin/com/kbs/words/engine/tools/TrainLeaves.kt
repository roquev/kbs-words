package com.kbs.words.engine.tools

import com.kbs.words.engine.BLANK
import com.kbs.words.engine.Game
import com.kbs.words.engine.Language
import com.kbs.words.engine.LeaveModel
import com.kbs.words.engine.MoveGenerator
import com.kbs.words.engine.PlayerState
import com.kbs.words.engine.TestSupport
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Apprentissage du reliquat : parties gloutonnes (score + reliquat courant), puis moindres carrés
 * régularisés entre les lettres conservées et le score du tour suivant du même joueur.
 * Deux itérations. Imprime le code Kotlin de LeaveData.
 */
private const val FEATURES = 34 // 32 tuiles + doublons + déséquilibre

private class Sample(val x: DoubleArray, val y: Double)

private fun features(language: Language, leave: List<Int>): DoubleArray {
    val x = DoubleArray(FEATURES)
    var vowels = 0
    var letters = 0
    for (t in leave) {
        if (x[t] > 0) x[32] += 1.0
        x[t] += 1.0
        if (t != BLANK) {
            letters++
            if (language.isVowel(t)) vowels++
        }
    }
    if (letters >= 2) x[33] = kotlin.math.abs(vowels - letters * 0.45)
    return x
}

private fun play(language: Language, model: LeaveModel?, seed: Long, out: MutableList<Sample>) {
    val lexicon = TestSupport.lexicon(language)
    val generator = MoveGenerator(lexicon, language)
    val game = Game.create(language, listOf(PlayerState("A"), PlayerState("B")), seed)
    val pending = arrayOfNulls<DoubleArray>(2)
    while (!game.isOver && game.bag.size > 0) {
        val player = game.current
        val rack = game.currentPlayer.rack.toList()
        val best = generator.allMoves(game.board, rack)
            .maxByOrNull { it.score + (model?.value(it.rackAfter(rack)) ?: 0.0) }
        val previous = pending[player]
        if (previous != null) out.add(Sample(previous, (best?.score ?: 0).toDouble()))
        if (best == null) {
            pending[player] = null
            if (!game.exchange(rack)) game.pass()
        } else {
            pending[player] = features(language, best.rackAfter(rack))
            game.play(best.placements(), lexicon)
        }
    }
}

private fun solve(samples: List<Sample>, prior: DoubleArray): DoubleArray {
    val n = FEATURES + 1 // + constante
    val a = Array(n) { DoubleArray(n) }
    val b = DoubleArray(n)
    val row = DoubleArray(n)
    for (s in samples) {
        s.x.copyInto(row)
        row[FEATURES] = 1.0
        for (i in 0 until n) {
            if (row[i] == 0.0) continue
            b[i] += row[i] * s.y
            for (j in 0 until n) a[i][j] += row[i] * row[j]
        }
    }
    // Régularisation vers un a priori raisonnable ; les données dominent dès qu'elles abondent.
    for (i in 0 until FEATURES) {
        a[i][i] += 40.0
        b[i] += 40.0 * prior[i]
    }
    a[FEATURES][FEATURES] += 1e-6
    for (i in 0 until n) {
        val pivot = a[i][i]
        if (kotlin.math.abs(pivot) < 1e-9) continue
        for (j in i until n) a[i][j] /= pivot
        b[i] /= pivot
        for (r in 0 until n) {
            if (r == i) continue
            val f = a[r][i]
            if (f == 0.0) continue
            for (j in i until n) a[r][j] -= f * a[i][j]
            b[r] -= f * b[i]
        }
    }
    return b
}

fun main(args: Array<String>) {
    val games = args.getOrNull(0)?.toInt() ?: 600
    for (language in Language.entries) {
        TestSupport.lexicon(language)
        val prior = DoubleArray(FEATURES)
        prior[BLANK] = 22.0
        language.encode("S")?.let { prior[it[0]] = 6.0 }
        prior[32] = -3.0
        prior[33] = -1.5
        var model: LeaveModel? = LeaveModel(language, DoubleArray(32) { prior[it] }, prior[32], prior[33])
        lateinit var w: DoubleArray
        var count = 0
        var mean = DoubleArray(32)
        for (round in 0 until 3) {
            val samples = java.util.Collections.synchronizedList(ArrayList<Sample>())
            val pool = Executors.newFixedThreadPool(2)
            val current = model
            for (g in 0 until games) {
                pool.execute {
                    val local = ArrayList<Sample>()
                    play(language, current, round * 100_000L + g, local)
                    samples.addAll(local)
                }
            }
            pool.shutdown()
            pool.awaitTermination(1, TimeUnit.HOURS)
            w = solve(samples, prior)
            count = samples.size
            // On centre sur la lettre moyenne tirée du sac : garder 0 lettre vaut 0.
            var average = 0.0
            for (i in 0 until language.size) average += w[i] * language.counts[i]
            average += w[BLANK] * language.blanks
            average /= language.tileTotal
            mean = DoubleArray(32) { if (it < language.size || it == BLANK) w[it] - average else 0.0 }
            val tile = mean
            model = LeaveModel(language, tile, w[32], w[33])
        }
        val letters = (0 until language.size).joinToString(", ") { String.format(java.util.Locale.US, "%.2f", mean[it]) }
        println("LEAVE ${language.name} samples=$count")
        println(
            "CODE Language.${language.name} -> LeaveData(doubleArrayOf($letters), " +
                String.format(java.util.Locale.US, "%.2f, %.2f, %.2f)", mean[BLANK], w[32], w[33]),
        )
        println("TOP " + (0 until language.size).sortedByDescending { mean[it] }.joinToString(" ") { "${language.symbol(it)}=%.1f".format(mean[it]) })
    }
}
