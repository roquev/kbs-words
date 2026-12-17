package com.kbs.words.engine

import com.kbs.words.engine.TestSupport.lexicon
import com.kbs.words.engine.TestSupport.put
import com.kbs.words.engine.TestSupport.rack
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FeatureTest {
    private val fr = Language.FR
    private val lex get() = lexicon(fr)

    private fun autoPlay(game: Game, level: Int, maxTurns: Int = 200): Game {
        val l = lexicon(game.language)
        val ai = Ai(l, game.language)
        val random = Random(game.seed)
        var turns = 0
        while (!game.isOver && turns++ < maxTurns) {
            when (val d = ai.decide(game.viewFor(game.current), AiLevel.of(level), random)) {
                is AiDecision.Play -> assertTrue(game.play(d.move.placements(), l).ok)
                is AiDecision.Exchange -> assertTrue(game.exchange(d.tiles))
                AiDecision.Pass -> game.pass()
            }
        }
        return game
    }

    private fun conserved(game: Game) {
        var onBoard = 0
        for (c in 0 until SIZE * SIZE) if (!game.board.isEmpty(c)) onBoard++
        assertEquals(game.language.tileTotal, onBoard + game.bag.size + game.players.sumOf { it.rack.size })
    }

    @Test
    fun completeGamesWithTwoAndFourPlayersInEveryLanguage() {
        for (language in Language.entries) {
            for (count in listOf(2, 4)) {
                val players = List(count) { PlayerState("J$it", aiLevel = 5) }
                val game = autoPlay(Game.create(language, players, 5L * count), 5)
                assertTrue("$language à $count : partie inachevée", game.isOver)
                conserved(game)
                assertTrue(game.winners().isNotEmpty())
            }
        }
    }

    @Test
    fun saveAndResumeRestoresTheExactGame() {
        val game = autoPlay(
            Game.create(fr, listOf(PlayerState("Awa\tK", 0, 3), PlayerState("IA", 6)), 11), 6, maxTurns = 9,
        )
        val text = SaveCodec.encode(game)
        val back = requireNotNull(SaveCodec.decode(text))
        assertEquals(text, SaveCodec.encode(back))
        assertEquals(game.current, back.current)
        assertEquals(game.bag, back.bag)
        assertEquals(game.players[0].rack, back.players[0].rack)
        assertEquals("Awa K", back.players[0].name)
        assertEquals(game.history.size, back.history.size)
        // La partie reprise se poursuit jusqu'au bout.
        assertTrue(autoPlay(back, 6).isOver)
    }

    @Test
    fun corruptedSavesAreRejected() {
        val text = SaveCodec.encode(Game.create(fr, listOf(PlayerState("A"), PlayerState("B")), 1))
        assertNull(SaveCodec.decode(text.replaceFirst("P\t0", "P\t9")))
        assertNull(SaveCodec.decode(text.dropLast(30)))
        assertNull(SaveCodec.decode("n'importe quoi"))
    }

    @Test
    fun knockoutTournamentsReachAChampionForEveryFieldSize() {
        for (n in 2..16) {
            val players = List(n) { Competitor(it, "P$it") }
            val t = Tournament.knockout("Coupe", fr, players, n.toLong())
            var played = 0
            while (true) {
                val m = t.nextMatch ?: break
                assertFalse("un nul se rejoue", t.record(m.id, 100, 100))
                assertTrue(t.record(m.id, 200 + played, 100))
                played++
            }
            assertEquals("$n participants", n - 1, played)
            assertNotNull(t.champion)
        }
    }

    @Test
    fun groupTournamentsQualifyTwoPerGroupAndSurviveSaving() {
        for (n in listOf(6, 8, 11, 12, 16)) {
            var t = Tournament.withGroups("Ligue", fr, List(n) { Competitor(it, "P$it") }, 3)
            var guard = 0
            while (true) {
                val m = t.nextMatch ?: break
                assertTrue(t.record(m.id, 300 - m.a, 300 - m.b))
                t = requireNotNull(Tournament.decode(t.encode()))
                assertTrue(guard++ < 200)
            }
            assertNotNull("$n", t.champion)
            assertEquals(1, t.matches.count { it.stage == Stage.FINAL })
            assertEquals(2, t.matches.count { it.stage == Stage.SEMI })
        }
    }

    @Test
    fun dailyChallengesAreStableSolvableAndVaried() {
        val seen = HashSet<String>()
        for (language in Language.entries) {
            val l = lexicon(language)
            for (day in 20_800L until 20_806L) {
                val first = Challenges.daily(day, language, l)
                val again = Challenges.daily(day, language, l)
                assertEquals(3, first.size)
                for ((a, b) in first.zip(again)) {
                    assertEquals(a.rack, b.rack)
                    assertEquals(a.instruction, b.instruction)
                    if (a.type == ChallengeType.BEAT_AI) continue
                    val solved = MoveGenerator(l, language).allMoves(a.board, a.rack)
                        .any { Challenges.evaluate(a, it.placements(), l).success }
                    assertTrue("${a.id} ${a.type} insoluble", solved)
                    seen.add(a.rack.toString() + a.instruction)
                }
            }
        }
        assertTrue(seen.size >= 40)
    }

    @Test
    fun geniusGivesProgressiveHints() {
        val genius = Genius(lex, fr)
        val board = Board()
        put(board, fr, 7, 5, "MER")
        val hand = rack(fr, "AEINSTL")
        val light = genius.hint(board, hand, HintLevel.LIGHT)
        assertNull(light.move)
        assertTrue(light.cells.isEmpty())
        assertEquals(1, genius.hint(board, hand, HintLevel.ADVANCED).cells.size)
        val full = genius.hint(board, hand, HintLevel.SOLUTION)
        val move = requireNotNull(full.move)
        assertTrue(Rules.check(board, move.placements(), fr, lex).ok)
        assertTrue(full.text.contains("points"))
    }

    @Test
    fun analysisReplaysTheGameAndFindsMissedPoints() {
        val game = Game.create(fr, listOf(PlayerState("Humain"), PlayerState("IA", 7)), 21)
        val generator = MoveGenerator(lex, fr)
        val ai = Ai(lex, fr)
        var turns = 0
        while (!game.isOver && turns++ < 10) {
            if (!game.currentPlayer.isAi) {
                // Un joueur qui choisit toujours le plus petit coup.
                val worst = generator.allMoves(game.board, game.currentPlayer.rack).minByOrNull { it.score }
                if (worst == null) game.pass() else game.play(worst.placements(), lex)
            } else {
                val d = ai.decide(game.viewFor(game.current), AiLevel.of(7))
                if (d is AiDecision.Play) game.play(d.move.placements(), lex) else game.pass()
            }
        }
        val analysis = Analyzer.analyze(game, lex)
        assertTrue(analysis.turns.isNotEmpty())
        assertTrue(analysis.turns.all { it.player == 0 && it.bestScore >= it.score })
        assertTrue(analysis.players[0].possible > analysis.players[0].played)
        assertTrue(analysis.players[0].tips.isNotEmpty())
    }

    @Test
    fun geniusOnlyProposesAStrictlyBetterMove() {
        val game = Game.create(fr, listOf(PlayerState("Humain")), 21)
        val genius = Genius(lex, fr)
        val rack = game.currentPlayer.rack
        val all = MoveGenerator(lex, fr).allMoves(game.board, rack)
        val top = all.maxOf { it.score }
        val weakest = all.minOf { it.score }
        assertTrue(weakest < top)
        assertEquals(top, genius.better(game.board, rack, weakest)?.score)
        assertNull(genius.better(game.board, rack, top))
    }

    @Test
    fun anagramSearchHandlesBlanks() {
        val found = Anagram.find(lex, fr, rack(fr, "ARTES")).map { it.text(fr) }
        for (w in listOf("RATES", "STERA", "ASTRE", "RAT", "TA")) assertTrue(w, w in found)
        assertFalse("RASER" in found)
        val joker = Anagram.find(lex, fr, rack(fr, "ARTE?"), minLength = 5, maxLength = 5)
        assertTrue(joker.any { it.text(fr) == "RASTE" || it.text(fr) == "CARTE" })
        assertTrue(joker.all { it.tiles.size == 5 })
    }

    @Test
    fun statisticsAndTrophiesComeOnlyFromRealGames() {
        assertTrue(Progress.trophies(emptyList()).isEmpty())
        fun game(won: Boolean, level: Int, lang: String = "fr") =
            GameSummary(lang, "SOLO", level, 300, 250, won, false, listOf("MAISON", "SEL"), 1, 80, 0)
        val games = List(5) { game(true, 5) } + game(false, 10)
        val s = Progress.stats(games)
        assertEquals(6, s.played)
        assertEquals(5, s.wins)
        assertEquals(1, s.losses)
        assertEquals(83, s.winRate)
        assertEquals(0, s.currentStreak)
        assertEquals(5, s.bestStreak)
        assertEquals("MAISON", s.longestWord)
        val t = Progress.trophies(games)
        assertTrue(Trophy.FIRST_WORD in t && Trophy.FIRST_WIN in t && Trophy.STREAK in t)
        assertTrue(Trophy.STRATEGIST in t && Trophy.LETTER_MASTER in t)
        assertFalse(Trophy.GRAND_MASTER in t || Trophy.KBS_LEGEND in t || Trophy.POLYGLOT in t)
        assertEquals(1, Leitner.nextBox(0, true))
        assertEquals(0, Leitner.nextBox(4, false))
    }

    @Test
    fun quizzesHaveExactlyOneRightAnswer() {
        for (q in Quiz.twoLetterWords(lex, fr, 20, Random(1))) {
            assertEquals(4, q.choices.toSet().size)
            val valid = q.choices.filter { lex.contains(requireNotNull(fr.encode(it))) }
            assertEquals(listOf(q.choices[q.answer]), valid)
        }
    }

    // --- IA ------------------------------------------------------------------

    @Test
    fun aiNeverUsesInformationItCannotSee() {
        // Deux parties identiques sauf le chevalet adverse et l'ordre du sac : même décision.
        val a = Game.create(fr, listOf(PlayerState("A"), PlayerState("B")), 77)
        val b = Game.create(fr, listOf(PlayerState("A"), PlayerState("B")), 77)
        b.current = a.current
        val other = (a.current + 1) % 2
        val pool = (b.bag + b.players[other].rack).sorted()
        b.bag.clear()
        b.players[other].rack.clear()
        b.players[other].rack.addAll(pool.takeLast(7))
        b.bag.addAll(pool.dropLast(7))
        for (level in listOf(1, 5, 7, 8)) {
            val x = Ai(lex, fr).decide(a.viewFor(a.current), AiLevel.of(level), Random(3), clock = { 0L })
            val y = Ai(lex, fr).decide(b.viewFor(a.current), AiLevel.of(level), Random(3), clock = { 0L })
            assertEquals(describe(x), describe(y))
        }
    }

    private fun describe(d: AiDecision): String = when (d) {
        is AiDecision.Play -> d.move.cells.toList().toString() + d.move.tiles.toList()
        is AiDecision.Exchange -> "échange ${d.tiles}"
        AiDecision.Pass -> "passe"
    }

    @Test
    fun beginnerLevelsOnlyUseShortFamiliarWords() {
        val ai = Ai(lex, fr)
        var checked = 0
        for (seed in 0 until 25) {
            val game = Game.create(fr, listOf(PlayerState("A", 1), PlayerState("B", 1)), seed.toLong())
            val d = ai.decide(game.viewFor(game.current), AiLevel.of(1), Random(seed))
            if (d is AiDecision.Play) {
                val words = Rules.check(game.board, d.move.placements(), fr, lex).words
                assertTrue(words.all { it.letters.size <= 4 && lex.tier(it.letters.toIntArray()) <= 2 })
                checked++
            }
        }
        assertTrue(checked > 15)
    }

    private fun endgame(opponent: String): AiDecision {
        val game = Game(
            fr,
            listOf(PlayerState("IA", 10, rack = rack(fr, "LA").toMutableList()), PlayerState("B", rack = rack(fr, opponent).toMutableList())),
            Board(), mutableListOf(), 1,
        )
        put(game.board, fr, 7, 6, "MER")
        // Sac vide : les lettres non vues sont exactement celles de l'adversaire.
        val view = game.viewFor(0).let {
            val unseen = IntArray(32)
            for (t in game.players[1].rack) unseen[t]++
            it.copy(unseen = unseen)
        }
        return Ai(lex, fr).decide(view, AiLevel.of(10))
    }

    @Test
    fun endgameGoesOutAtOnceWhenTheOpponentIsAboutToFinish() {
        val d = endgame("ES")
        assertTrue(d is AiDecision.Play && d.move.size == 2)
    }

    @Test
    fun endgameTakesItsTimeAgainstAStuckOpponent() {
        // Deux Q injouables (Z et K le sont devenus avec KA, KI…) : poser une lettre à la fois rapporte plus avant de terminer.
        val d = endgame("QQ")
        assertTrue(d is AiDecision.Play && d.move.size == 1)
    }
}

class VocabularyTest {
    private val fr = Language.FR
    private fun tiles(word: String) = TestSupport.tiles(fr, word)

    @Test
    fun rareAndAfricanWordsAreAccepted() {
        val lexicon = TestSupport.lexicon(fr)
        val words = "EWE EWEE BAOULE DIOULA SENOUFO GOURO FON TWI AY BA BE BI DA KA KI OM TO UD VS WU ZEK " +
            "FAC PERM CINE ATTIEKE ALLOCO FOUTOU ABIDJANAIS TSS MMH DEBETONNAIT"
        assertEquals(emptyList<String>(), words.split(" ").filterNot { lexicon.contains(tiles(it)) })
    }

    @Test
    fun acronymsAndRemovedSlursAreRefused() {
        val lexicon = TestSupport.lexicon(fr)
        val words = "SNCF BBC BJR SLT CV NEGRE NEGRO BOUGNOULE YOUPIN GOUINE PEDE BOCHE TRAVELO NABOT"
        assertEquals(emptyList<String>(), words.split(" ").filter { lexicon.contains(tiles(it)) })
    }

    @Test
    fun addedRareWordsAreNeverProposed() {
        assertEquals(Lexicon.NEVER_PROPOSED, TestSupport.lexicon(fr).tier(tiles("EWE")))
    }

    @Test
    fun playerWordsAreAcceptedButNeverProposed() {
        // lexique neuf : l'ajout ne doit pas déborder sur les autres tests
        val lexicon = File(TestSupport.assets(), "lex/fr.kbslex").inputStream().use { Lexicon.load(it) }
        val word = tiles("KBSOUX")
        assertFalse(lexicon.contains(word))
        lexicon.extra = setOf(Lexicon.extraKey(word))
        assertTrue(lexicon.contains(word))
        assertTrue(lexicon.contains(word.copyOf(15), word.size))
        assertFalse(lexicon.contains(word, word.size - 1))
        assertEquals(Lexicon.NEVER_PROPOSED, lexicon.tier(word))
        lexicon.extra = emptySet()
        assertEquals(0, lexicon.tier(word))
    }
}
