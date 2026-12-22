package com.kbs.dames.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockTest {
    @Test
    fun offersTheRequestedTimesPerMove() {
        assertEquals(
            listOf("2 s", "3 s", "5 s", "10 s", "15 s", "20 s", "30 s", "45 s", "1 min", "2 min"),
            Clock.PER_MOVE.map(Clock::perMoveLabel),
        )
    }

    @Test
    fun strongestLevelLeavesAMarginWithTenSecondsPerMove() {
        assertEquals(7_000L, Level.of(10).withClock(10_000, perMove = true).millis)
        assertEquals(9_000L, Level.of(10).withClock(15_000, perMove = true).millis)
        assertEquals(Level.of(5), Level.of(5).withClock(10_000, perMove = true))
    }

    @Test
    fun gameClockNeverRunsOutThroughThinkingAlone() {
        var remaining = 180_000L
        // Cent coups de l'IA (200 demi-coups) : une partie déjà très longue.
        repeat(100) {
            val millis = Level.of(10).withClock(remaining, perMove = false).millis
            remaining -= maxOf(millis, Clock.aiPause(remaining))
        }
        assertTrue("reste $remaining ms", remaining > 0)
    }

    @Test
    fun searchReturnsAMoveWithinTheShortenedTime() {
        for (v in Variant.entries) {
            val level = Level.of(10).withClock(2_000, perMove = true)
            val started = System.currentTimeMillis()
            assertNotNull(Searcher(v).search(Game(v).position, level))
            val spent = System.currentTimeMillis() - started
            assertTrue("$v : $spent ms", spent < 2_000)
        }
    }
}
