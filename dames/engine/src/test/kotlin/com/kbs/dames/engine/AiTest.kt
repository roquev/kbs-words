package com.kbs.dames.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTest {
    @Test
    fun tenLevelsPlayLegalMovesInEveryVariant() {
        assertEquals(10, Level.ALL.size)
        assertEquals(10, Level.ALL.map { it.label }.distinct().size)
        for (v in Variant.entries) {
            val searcher = Searcher(v)
            for (level in Level.ALL) {
                val game = Game(v)
                val quick = level.copy(millis = minOf(level.millis, 300L))
                repeat(4) {
                    val r = searcher.search(game.position, quick, game.hashes())
                    assertNotNull(r)
                    assertTrue("$v niveau ${level.number}", game.play(r!!.move))
                }
            }
        }
    }

    @Test
    fun noMoveMeansNoResult() {
        val p = Position.fromFen("B:W28:B", Variant.INTERNATIONAL)
        assertNull(Searcher(Variant.INTERNATIONAL).search(p, Level.of(5)))
    }

    @Test
    fun thinkingTimeIsRespected() {
        val searcher = Searcher(Variant.INTERNATIONAL)
        val start = System.currentTimeMillis()
        searcher.search(Position.initial(Variant.INTERNATIONAL), Level.of(8))
        val spent = System.currentTimeMillis() - start
        assertTrue("niveau 8 : $spent ms", spent < 4500)
    }

    @Test
    fun strongerLevelsGetAtLeastAsMuchDepthAndTime() {
        val strong = Level.ALL.drop(3)
        for ((a, b) in strong.zipWithNext()) {
            assertTrue("${b.number}", b.depth >= a.depth && b.eval >= a.eval)
            if (a.number >= 4 && b.number > 5) assertTrue("${b.number}", b.millis >= a.millis)
        }
    }

    @Test
    fun findsTheWinningCapture() {
        val p = Position.fromFen("W:W32,45:B27,28,19", Variant.INTERNATIONAL)
        val r = Searcher(Variant.INTERNATIONAL).search(p, Level.of(6))!!
        assertTrue(r.move.isCapture)
        val scores = Searcher(Variant.INTERNATIONAL).scoreMoves(p, 4)
        assertEquals(r.move.captures, scores.first().first.captures)
    }

    @Test
    fun announcesAForcedWin() {
        // Dame or et pion contre un pion noir bloqué dans le coin : gain forcé.
        val p = Position.fromFen("W:WK28,K33:B6", Variant.INTERNATIONAL)
        val r = Searcher(Variant.INTERNATIONAL).search(p, Level.of(8))!!
        assertTrue("score ${r.score}", r.score > 0)
    }
}
