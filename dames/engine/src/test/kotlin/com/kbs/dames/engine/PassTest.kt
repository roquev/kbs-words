package com.kbs.dames.engine

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Main passée quand le temps par coup s'écoule, retour arrière et vitesse de l'IA. */
class PassTest {
    private fun playRandom(game: Game, plies: Int, random: Random) {
        repeat(plies) {
            if (!game.over) {
                val legal = game.legalMoves(allPaths = true)
                game.play(legal[random.nextInt(legal.size)])
            }
        }
    }

    @Test
    fun clockOffersTwoThreeAndFiveSeconds() {
        assertEquals(
            listOf("2 s", "3 s", "5 s", "10 s", "15 s", "20 s", "30 s", "45 s", "1 min", "2 min"),
            Clock.PER_MOVE.map(Clock::perMoveLabel),
        )
    }

    @Test
    fun passGivesTheMoveToTheOpponentInsteadOfEndingTheGame() {
        for (v in Variant.entries) {
            val g = Game(v)
            val first = g.turn
            assertTrue(g.pass())
            assertFalse(g.over)
            assertEquals(first.other, g.turn)
            assertEquals(1, g.positions.size)
            assertEquals(listOf(0), g.passes)
            val move = g.legalMoves().first()
            assertTrue(g.play(move))
            // positions[i].turn est toujours le camp qui joue le coup i.
            assertEquals(first.other, g.positions[0].turn)
            assertEquals(first, g.turn)
            assertEquals(0, g.idlePasses)
        }
    }

    @Test
    fun passesSurviveSaveAndLoad() {
        for (v in Variant.entries) {
            for (seed in 0 until 20) {
                val random = Random(seed)
                val g = Game(v)
                var plies = 0
                while (!g.over && plies < 120) {
                    if (random.nextInt(5) == 0) g.pass()
                    if (!g.over) playRandom(g, 1, random)
                    plies++
                }
                val back = SaveCodec.decode(SaveCodec.encode(g))
                assertNotNull("$v $seed", back)
                assertEquals("$v $seed", g.passes, back!!.passes)
                assertEquals("$v $seed", g.position, back.position)
                assertEquals("$v $seed", g.positions, back.positions)
                assertEquals("$v $seed", g.result, back.result)
                assertEquals("$v $seed", SaveCodec.encode(g), SaveCodec.encode(back))
            }
        }
    }

    @Test
    fun sixIdlePassesInARowMakeADraw() {
        val g = Game(Variant.INTERNATIONAL)
        repeat(Game.MAX_IDLE_PASSES - 1) { assertTrue(g.pass()) }
        assertFalse(g.over)
        assertTrue(g.pass())
        assertEquals(Result(null, Reason.IDLE), g.result)
        assertFalse(g.pass())
        // Un coup joué remet le compteur à zéro.
        val h = Game(Variant.INTERNATIONAL)
        repeat(Game.MAX_IDLE_PASSES - 1) { h.pass() }
        assertTrue(h.play(h.legalMoves().first()))
        assertEquals(0, h.idlePasses)
        repeat(Game.MAX_IDLE_PASSES - 1) { assertTrue(h.pass()) }
        assertFalse(h.over)
        assertEquals(Result(null, Reason.IDLE), SaveCodec.decode(SaveCodec.encode(g))!!.result)
    }

    @Test
    fun passIsRefusedWhenTheOpponentHasNoMove() {
        // Le noir n'a plus de pièce : lui donner la main le ferait perdre sans avoir joué.
        val g = Game(Variant.INTERNATIONAL, Position.fromFen("W:W28:B", Variant.INTERNATIONAL))
        assertFalse(g.over)
        val before = g.position
        assertFalse(g.pass())
        assertEquals(before, g.position)
        assertEquals(emptyList<Int>(), g.passes)
        // Une partie terminée n'accepte plus de passe.
        val done = Game(Variant.INTERNATIONAL)
        done.resign(Side.GOLD)
        assertFalse(done.pass())
    }

    @Test
    fun rewoundGameMatchesTheEarlierPosition() {
        for (v in Variant.entries) {
            val random = Random(7)
            val g = Game(v)
            var plies = 0
            while (!g.over && plies < 80) {
                if (random.nextInt(6) == 0) g.pass()
                if (!g.over) playRandom(g, 1, random)
                plies++
            }
            for (kept in 0..g.moves.size) {
                val r = g.rewound(kept)
                assertEquals("$v $kept", kept, r.moves.size)
                assertEquals("$v $kept", g.positions[kept], r.position)
                assertEquals("$v $kept", g.positions.subList(0, kept + 1), r.positions)
                assertEquals("$v $kept", g.passes.filter { it <= kept }, r.passes)
                if (kept < g.moves.size) assertFalse("$v $kept", r.over)
            }
            // La partie d'origine n'a pas bougé.
            assertEquals(SaveCodec.encode(g), SaveCodec.encode(SaveCodec.decode(SaveCodec.encode(g))!!))
        }
    }

    @Test
    fun rewoundGameCanBePlayedDifferently() {
        val g = Game(Variant.INTERNATIONAL)
        val moves = g.legalMoves()
        g.play(moves[0])
        g.play(g.legalMoves()[0])
        val r = g.rewound(1)
        val other = r.legalMoves().last()
        assertTrue(r.play(other))
        assertEquals(2, r.moves.size)
        assertEquals(2, g.moves.size)
    }

    @Test
    fun linkedPassReachesTheOtherPhone() {
        val variant = Variant.INTERNATIONAL
        val a = LinkMatch(Game(variant), variant.first)
        val b = LinkMatch(Game(variant), variant.first.other)
        val message = a.passTurn()!!
        val wire = LinkCodec.decode(LinkCodec.encode(message))!!
        assertEquals(LinkMessage.Pass(0), wire)
        assertEquals(LinkMatch.Outcome.Passed, b.receive(wire).outcome)
        assertEquals(a.game.position, b.game.position)
        assertTrue(b.canPlay)
        assertFalse(a.canPlay)
        // Une passe rejouée ou hors de son tour est refusée.
        assertEquals(LinkMatch.Outcome.OutOfStep, b.receive(wire).outcome)
        // Celui qui n'a pas la main ne peut pas passer.
        assertNull(a.passTurn())
    }

    @Test
    fun linkedIdlePassesEndTheGameOnBothPhones() {
        val variant = Variant.INTERNATIONAL
        val a = LinkMatch(Game(variant), variant.first)
        val b = LinkMatch(Game(variant), variant.first.other)
        var last = LinkMatch.Outcome.Ignored as LinkMatch.Outcome
        repeat(Game.MAX_IDLE_PASSES) { i ->
            val (from, to) = if (i % 2 == 0) a to b else b to a
            last = to.receive(from.passTurn()!!).outcome
        }
        assertEquals(LinkMatch.Outcome.Ended, last)
        assertEquals(a.game.result, b.game.result)
        assertEquals(Reason.IDLE, a.game.result!!.reason)
    }

    @Test
    fun aiPlaysFasterButKeepsItsAnalysisBudget() {
        for (level in Level.ALL) {
            assertTrue("${level.number}", level.play <= level.millis)
            assertEquals(level.play.coerceAtMost(level.millis), level.forPlay().millis)
        }
        assertTrue(Level.of(9).forPlay().millis <= 1_500)
        assertTrue(Level.of(10).forPlay().millis <= 2_500)
        // Les conseils gardent leur temps de réflexion.
        assertEquals(3_000L, Level.of(8).millis)
        assertTrue(Clock.aiPause(60_000) <= 400)
    }

    @Test
    fun forcedPlayMoveStaysWithinTheShortBudget() {
        for (v in Variant.entries) {
            val level = Level.of(10).forPlay()
            val started = System.currentTimeMillis()
            assertNotNull(Searcher(v).search(Game(v).position, level))
            val spent = System.currentTimeMillis() - started
            assertTrue("$v : $spent ms", spent < 2_600)
        }
    }
}
