package com.kbs.dames.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentTest {
    private fun play(variant: Variant, start: Position, line: List<String>, label: String): Position {
        val generator = MoveGenerator(variant)
        var p = start
        for (text in line) {
            val move = generator.moves(p, allPaths = true).firstOrNull { it.toString() == text }
            assertNotNull("$label : coup $text illégal en ${p.toFen()} (légaux : ${generator.moves(p)})", move)
            p = p.after(move!!)
        }
        return p
    }

    @Test
    fun everyLessonExerciseIsPlayable() {
        assertEquals(Academy.LESSONS.size, Academy.LESSONS.map { it.id }.distinct().size)
        assertTrue(Academy.LESSONS.size >= 12)
        for (lesson in Academy.LESSONS) {
            assertTrue(lesson.id, lesson.steps.isNotEmpty())
            for (step in lesson.steps) {
                val generator = MoveGenerator(step.variant)
                assertTrue(lesson.id, generator.moves(step.position).isNotEmpty())
                if (step.free) continue
                assertTrue(lesson.id, step.line.isNotEmpty())
                play(step.variant, step.position, step.line, lesson.id)
                for (other in step.also) play(step.variant, step.position, listOf(other), lesson.id)
            }
        }
    }

    @Test
    fun exercisesWithAForcedAnswerListEveryAcceptedMove() {
        // Pour les leçons sur les prises et la dame, les coups acceptés sont exactement les coups légaux.
        for (id in listOf("prise", "obligatoire", "rafle", "majorite")) {
            for (step in Academy.lesson(id)!!.steps) {
                val legal = MoveGenerator(step.variant).moves(step.position).map { it.toString() }
                assertEquals(id, listOf(step.line.first()), legal)
            }
        }
        val queen = Academy.lesson("volante")!!.steps[0]
        assertEquals(
            (queen.also + queen.line.first()).toSet(),
            MoveGenerator(queen.variant).moves(queen.position).map { it.toString() }.toSet(),
        )
    }

    @Test
    fun challengeSolutionsAreLegalAndReachTheirGoal() {
        val all = Challenge.ALL
        assertEquals(all.size, all.map { it.id }.distinct().size)
        for (c in all) {
            val end = play(c.variant, c.position, c.line, c.id)
            assertEquals("${c.id} finit sur un coup du joueur", 1, c.line.size % 2)
            when (c.type) {
                ChallengeType.WIN -> assertTrue(c.id, MoveGenerator(c.variant).moves(end).isEmpty())
                ChallengeType.PROMOTION -> assertTrue(c.id, end.kings(c.side).countOneBits() > c.position.kings(c.side).countOneBits())
                else -> {}
            }
        }
        for (type in ChallengeType.entries) {
            assertTrue("aucun défi $type", all.any { it.type == type && it.variant == Variant.INTERNATIONAL })
        }
    }

    @Test
    fun challengeFirstMovesAreConfirmedByASecondSearch() {
        for (c in Challenge.ALL) {
            val scored = Searcher(c.variant).scoreMoves(c.position, 7, 4000)
            val expected = c.line.first()
            val generator = MoveGenerator(c.variant)
            val move = generator.moves(c.position, allPaths = true).first { it.toString() == expected }
            val mine = scored.first { it.first.sameEffect(move) }.second
            // Une profondeur plus faible ne voit pas tout, mais ne doit pas préférer nettement un autre coup.
            if (c.type == ChallengeType.WIN || c.type == ChallengeType.ENDGAME || c.type == ChallengeType.DRAW) {
                assertTrue("${c.id} : le coup solution paraît perdant", !Searcher.isLoss(mine))
            } else {
                assertTrue("${c.id} : $mine contre ${scored.first().second}", scored.first().second - mine <= 120)
            }
        }
    }

    @Test
    fun moveBuilderPlaysSimpleMovesAndSequences() {
        val g = Game(Variant.INTERNATIONAL, Position.fromFen("W:W32,45:B28,19,9,1", Variant.INTERNATIONAL))
        val builder = MoveBuilder(g.legalMoves(allPaths = true))
        assertEquals(setOf(31), builder.movable)
        assertNull(builder.tap(44))
        assertNull(builder.tap(31))
        assertEquals(setOf(22), builder.steps)
        assertEquals(setOf(2), builder.destinations)
        assertNull(builder.tap(22))
        assertEquals(listOf(31, 22), builder.path)
        assertNull(builder.tap(13))
        assertEquals("32x23x14x3", builder.tap(2).toString())
        // Case finale directe, puis annulation d'une sélection.
        assertNull(builder.tap(31))
        assertNull(builder.tap(31))
        assertTrue(builder.path.isEmpty())
        builder.tap(31)
        assertEquals("32x23x14x3", builder.tap(2).toString())
    }

    @Test
    fun analysisGradesAndSpotsABlunder() {
        assertEquals(Grade.EXCELLENT, Analyzer.grade(95, 100))
        assertEquals(Grade.GOOD, Analyzer.grade(60, 100))
        assertEquals(Grade.INACCURACY, Analyzer.grade(0, 100))
        assertEquals(Grade.MISTAKE, Analyzer.grade(-100, 100))
        assertEquals(Grade.BLUNDER, Analyzer.grade(-200, 100))
        assertEquals(Grade.BLUNDER, Analyzer.grade(300, Searcher.WIN - 5))
        // Offrir un pion sans compensation est signalé.
        val g = Game(Variant.INTERNATIONAL, Position.fromFen("W:W33,38,39,43,44,49,50:B19,20,9,10,4,5,2", Variant.INTERNATIONAL))
        val analyzer = Analyzer(Variant.INTERNATIONAL, depth = 6)
        val scored = Searcher(Variant.INTERNATIONAL).scoreMoves(g.position, 6)
        val worst = scored.last()
        val review = analyzer.review(g.position, worst.first, 0)
        assertEquals(scored.first().second, review.bestScore)
        assertEquals(worst.second, review.playedScore)
    }

    @Test
    fun knockoutTournamentWithByesReachesAChampion() {
        for (count in 2..16) {
            val players = (0 until count).map { Competitor(it, "J$it") }
            val t = Tournament.knockout("T", Variant.INTERNATIONAL, players, count.toLong())
            var guard = 0
            while (t.champion == null && guard++ < 40) {
                val m = t.nextMatch!!
                assertTrue(t.record(m.id, m.a))
            }
            assertNotNull("$count joueurs", t.champion)
        }
    }

    @Test
    fun drawsAreReplayedThenDecided() {
        val t = Tournament.knockout("T", Variant.INTERNATIONAL, listOf(Competitor(0, "A"), Competitor(1, "B")), 1)
        val m = t.nextMatch!!
        val firstGold = m.goldPlayer
        assertTrue(t.record(m.id, -1))
        assertEquals("couleurs inversées", firstGold, m.blackPlayer)
        assertTrue(t.record(m.id, -1))
        assertEquals(firstGold, m.goldPlayer)
        assertTrue(t.record(m.id, -1))
        // Troisième nulle : le noir (second à jouer) est qualifié.
        assertEquals(m.blackPlayer.let { t.champion!!.id }, t.champion!!.id)
        assertTrue(t.champion!!.id != firstGold)
    }

    @Test
    fun groupTournamentRanksAndQualifies() {
        for (count in 6..16) {
            val players = (0 until count).map { Competitor(it, "J$it") }
            val t = Tournament.withGroups("T", Variant.BRAZILIAN, players, 7)
            var guard = 0
            while (t.champion == null && guard++ < 200) {
                val m = t.nextMatch!!
                assertTrue(t.record(m.id, if (guard % 7 == 0 && m.stage == Stage.GROUP) -1 else minOf(m.a, m.b)))
                val restored = Tournament.decode(t.encode())!!
                assertEquals(t.matches, restored.matches)
            }
            assertNotNull("$count joueurs", t.champion)
        }
    }

    @Test
    fun trophiesComeFromRealResults() {
        fun summary(won: Boolean, level: Int, plies: Int = 40, capture: Int = 1, promotions: Int = 0, left: Int = 20) =
            GameSummary(Variant.INTERNATIONAL, "SOLO", level, won, false, plies, 60_000, capture, promotions, left, 0)
        assertTrue(Progress.trophies(emptyList(), 0, 0).isEmpty())
        assertEquals(setOf(Trophy.FIRST_GAME), Progress.trophies(listOf(summary(true, 10, plies = 2)), 0, 0))
        val five = List(5) { summary(true, 5, capture = 3, promotions = 1, left = 5) }
        val got = Progress.trophies(five, 20, 1)
        assertTrue(got.containsAll(listOf(Trophy.FIRST_WIN, Trophy.FIRST_MULTI, Trophy.FIRST_PROMOTION, Trophy.STRATEGIST, Trophy.STREAK, Trophy.ENDGAME, Trophy.TACTICIAN, Trophy.CHAMPION)))
        assertTrue(Trophy.GRAND_MASTER !in got && Trophy.KBS_LEGEND !in got)
        assertEquals(100, Progress.stats(five).total.winRate)
        assertEquals(5, Progress.stats(five).bestStreak)
    }

    @Test
    fun summaryCountsTheRightSide() {
        val g = Game(Variant.INTERNATIONAL, Position.fromFen("W:W32,45:B28,19,9", Variant.INTERNATIONAL))
        g.play(g.legalMoves().single())
        val gold = GameSummary.of(g, Side.GOLD, "SOLO", 3, 1000, 5)
        assertTrue(gold.won)
        assertEquals(3, gold.bestCapture)
        assertEquals(0, GameSummary.of(g, Side.BLACK, "SOLO", 3, 1000, 5).bestCapture)
    }
}
