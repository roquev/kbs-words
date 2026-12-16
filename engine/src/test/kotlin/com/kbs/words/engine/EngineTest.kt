package com.kbs.words.engine

import com.kbs.words.engine.TestSupport.lexicon
import com.kbs.words.engine.TestSupport.placements
import com.kbs.words.engine.TestSupport.put
import com.kbs.words.engine.TestSupport.rack
import com.kbs.words.engine.TestSupport.tiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EngineTest {
    private val fr = Language.FR
    private val lex get() = lexicon(fr)

    // --- Distribution et sac -------------------------------------------------

    @Test
    fun tileDistributionsMatchTheOfficialTotals() {
        assertEquals(102, Language.FR.tileTotal)
        assertEquals(100, Language.EN.tileTotal)
        assertEquals(100, Language.ES.tileTotal)
    }

    @Test
    fun drawIsReproducibleAndConservesEveryTile() {
        val a = Game.create(fr, listOf(PlayerState("A"), PlayerState("B")), 42)
        val b = Game.create(fr, listOf(PlayerState("A"), PlayerState("B")), 42)
        assertEquals(a.players[0].rack, b.players[0].rack)
        assertEquals(a.bag, b.bag)
        assertEquals(RACK_SIZE, a.players[1].rack.size)
        assertEquals(102, a.bag.size + a.players.sumOf { it.rack.size })
    }

    @Test
    fun drawIsFairOverManySeeds() {
        val seen = IntArray(32)
        val games = 4000
        for (seed in 0 until games) {
            for (t in Game.create(fr, listOf(PlayerState("A")), seed.toLong()).players[0].rack) seen[t]++
        }
        // Espérance d'une lettre : 7 * nombre / 102 par partie.
        for (letter in 0 until fr.size) {
            val expected = games * 7.0 * fr.counts[letter] / 102
            assertTrue("lettre ${fr.symbol(letter)} : ${seen[letter]} / $expected", kotlin.math.abs(seen[letter] - expected) < expected * 0.2 + 30)
        }
    }

    // --- Dictionnaires -------------------------------------------------------

    @Test
    fun frenchLexiconHandlesConjugationsPluralsAndAccents() {
        for (w in listOf("maison", "maisons", "chevaux", "aimerions", "finissaient", "élève", "cœur", "garçon", "yeux", "je", "de", "xi", "qi")) {
            assertTrue(w, lex.contains(tiles(fr, w)))
        }
        for (w in listOf("zzz", "maisonz", "kbs", "a", "etc", "chevals")) assertFalse(w, lex.contains(tiles(fr, w)))
        assertEquals("COEUR", fr.fold("cœur"))
        assertEquals("NINO", fr.fold("Niño"))
        assertEquals("NIÑO", Language.ES.fold("Niño"))
    }

    @Test
    fun englishAndSpanishLexicons() {
        val en = lexicon(Language.EN)
        for (w in listOf("house", "houses", "running", "colour", "color", "quiz", "za".let { "ox" })) {
            assertTrue(w, en.contains(tiles(Language.EN, w)))
        }
        assertFalse(en.contains(tiles(Language.EN, "houzes")))
        val es = lexicon(Language.ES)
        for (w in listOf("casa", "perro", "niño", "chico", "llave", "comiéramos", "corazón")) {
            assertTrue(w, es.contains(tiles(Language.ES, w)))
        }
        // CH, LL et RR sont une seule tuile.
        assertEquals(4, tiles(Language.ES, "chico").size)
        assertEquals(4, tiles(Language.ES, "perro").size)
        assertFalse(es.contains(tiles(Language.ES, "xqzt")))
    }

    @Test
    fun wordRanksAreUniqueAndTiersValid() {
        val a = lex.indexOf(tiles(fr, "maison"))
        val b = lex.indexOf(tiles(fr, "maisons"))
        assertTrue(a >= 0 && b > a)
        assertTrue(lex.tier(tiles(fr, "maison")) in 1..3)
        assertTrue(lex.tier(tiles(fr, "finissaient")) >= lex.tier(tiles(fr, "maison")))
        assertEquals(0, lex.tier(tiles(fr, "zzzz")))
    }

    // --- Règles et scores ----------------------------------------------------

    @Test
    fun firstWordMustCoverTheCentreAndCountsDouble() {
        val board = Board()
        assertEquals(RuleError.MUST_COVER_CENTER, Rules.check(board, placements(board, fr, 0, 0, "MAISON"), fr, lex).error)
        val r = Rules.check(board, placements(board, fr, 7, 4, "MAISON"), fr, lex)
        assertTrue(r.ok)
        // M2+A1+I1+S1+O1+N1 = 7, aucune case lettre sur D-I, centre double.
        assertEquals(14, r.score)
    }

    @Test
    fun alignmentGapsAndConnectionAreChecked() {
        val board = Board()
        put(board, fr, 7, 5, "MER")
        val diagonal = listOf(Placement(8, 8, 0), Placement(9, 9, 1))
        assertEquals(RuleError.NOT_ALIGNED, Rules.check(board, diagonal, fr, lex).error)
        assertEquals(RuleError.NOT_CONNECTED, Rules.check(board, placements(board, fr, 0, 0, "MER"), fr, lex).error)
        val gap = listOf(Placement(8, 5, 0), Placement(10, 5, 19))
        assertEquals(RuleError.GAP, Rules.check(board, gap, fr, lex).error)
        assertEquals(RuleError.NO_TILES, Rules.check(board, emptyList(), fr, lex).error)
        assertEquals(RuleError.OCCUPIED, Rules.check(board, listOf(Placement(7, 5, 0)), fr, lex).error)
    }

    @Test
    fun crossWordsAreValidatedAndScored() {
        val board = Board()
        put(board, fr, 7, 6, "AS")
        // NI sous AS crée les mots verticaux AN et SI.
        val r = Rules.check(board, placements(board, fr, 8, 6, "NI"), fr, lex)
        assertEquals(3, r.words.size)
        assertEquals(setOf("NI", "AN", "SI"), r.words.map { it.text(fr) }.toSet())
        assertTrue(r.ok)
        // (8,6) et (8,8) comptent double lettre ; (8,7) rien.
        val ni = r.words.first { it.text(fr) == "NI" }
        assertEquals(1 * 2 + 1, ni.score)
        val bad = Rules.check(board, placements(board, fr, 8, 6, "ZW"), fr, lex)
        assertEquals(RuleError.INVALID_WORD, bad.error)
    }

    @Test
    fun premiumSquaresApplyOnlyToNewTiles() {
        val board = Board()
        put(board, fr, 7, 7, "ON")
        // Prolonger jusqu'à la colonne O (mot triple) : ONDES puis rien au-delà.
        val r = Rules.check(board, placements(board, fr, 7, 7, "ONDES"), fr, lex)
        assertTrue(r.ok)
        // O1+N1 (déjà posées, centre ignoré) + D2 + E1 (x2 sur L8) + S1
        assertEquals(1 + 1 + 2 + 2 + 1, r.score)
    }

    @Test
    fun jokerScoresZeroAndSevenTilesEarnTheBonus() {
        val board = Board()
        val word = "MAISONS"
        val normal = Rules.check(board, placements(board, fr, 7, 3, word), fr, lex)
        assertTrue(normal.ok)
        assertTrue(normal.bingo)
        // M2 A1 I1 S1(x1) O1 N1 S1 ; D8 = lettre double sur le M ; centre double.
        assertEquals((2 * 2 + 1 + 1 + 1 + 1 + 1 + 1) * 2 + BINGO_BONUS, normal.score)
        val joker = Rules.check(board, placements(board, fr, 7, 3, "mAISONS"), fr, lex)
        assertEquals((0 + 6) * 2 + BINGO_BONUS, joker.score)
    }

    // --- Déroulement d'une partie -------------------------------------------

    private fun fixedGame(rackA: String, rackB: String, bag: String): Game {
        val a = PlayerState("A", rack = rack(fr, rackA).toMutableList())
        val b = PlayerState("B", rack = rack(fr, rackB).toMutableList())
        return Game(fr, listOf(a, b), Board(), rack(fr, bag).toMutableList(), 1)
    }

    @Test
    fun playingRemovesTilesDrawsAndPassesTheTurn() {
        val g = fixedGame("MAISONZ", "EEEEEEE", "ABCD")
        val r = g.play(placements(g.board, fr, 7, 4, "MAISON"), lex)
        assertTrue(r.ok)
        assertEquals(14, g.players[0].score)
        assertEquals(5, g.players[0].rack.size) // Z + 4 tirées, sac vide
        assertEquals(0, g.bag.size)
        assertEquals(1, g.current)
        assertEquals(listOf("MAISON"), g.history[0].words)
    }

    @Test
    fun invalidMoveLeavesTheGameUntouched() {
        val g = fixedGame("MAISONZ", "EEEEEEE", "ABCD")
        val r = g.play(placements(g.board, fr, 7, 6, "ZN"), lex)
        assertFalse(r.ok)
        assertEquals(0, g.current)
        assertEquals(7, g.players[0].rack.size)
        assertFalse(g.board.hasTiles())
    }

    @Test
    fun exchangeNeedsSevenTilesInTheBag() {
        val g = fixedGame("WWKKQJX", "EEEEEEE", "ABCDEF")
        assertFalse(g.exchange(rack(fr, "WW")))
        g.bag.add(0)
        val total = g.bag.size + 7
        assertTrue(g.exchange(rack(fr, "WW")))
        assertEquals(7, g.players[0].rack.size)
        assertEquals(total, g.bag.size + g.players[0].rack.size)
        assertEquals(1, g.current)
    }

    @Test
    fun emptyingTheRackEndsTheGameWithTheFinalCount() {
        val g = fixedGame("LA", "ZK", "")
        g.play(placements(g.board, fr, 7, 6, "LA"), lex)
        assertEquals(EndReason.RACK_EMPTIED, g.endReason)
        // LA = 2x2 = 4, plus les 20 points restés chez l'adversaire (Z10 + K10).
        assertEquals(24, g.players[0].score)
        assertEquals(-20, g.players[1].score)
        assertEquals(listOf(0), g.winners())
    }

    @Test
    fun sixScorelessTurnsEndTheGame() {
        val g = fixedGame("AE", "Z", "")
        repeat(6) { g.pass() }
        assertEquals(EndReason.SCORELESS, g.endReason)
        assertEquals(-2, g.players[0].score)
        assertEquals(-10, g.players[1].score)
        assertEquals(listOf(0), g.winners())
    }

    @Test
    fun resigningNeverWins() {
        val g = fixedGame("AE", "Z", "")
        g.players[0].score = 100
        g.resign()
        assertEquals(listOf(1), g.winners())
    }

    @Test
    fun viewNeverExposesTheOpponentRack() {
        val g = fixedGame("MAISONZ", "WWWKKQX", "ABCD")
        val v = g.viewFor(0)
        assertEquals(g.players[0].rack, v.rack)
        assertEquals(4, v.bagSize)
        assertEquals(listOf(7), v.opponentRackSizes)
        assertEquals(102 - 7, v.unseen.sum())
    }

    // --- Génération des coups -----------------------------------------------

    /** Chaque coup généré doit être accepté par l'arbitre avec le même score. */
    private fun assertMovesAgree(language: Language, board: Board, rack: List<Int>): Int {
        val lexicon = lexicon(language)
        val moves = MoveGenerator(lexicon, language).allMoves(board, rack)
        val keys = HashSet<String>()
        for (m in moves) {
            val check = Rules.check(board, m.placements(), language, lexicon)
            assertTrue("coup illégal ${check.error}", check.ok)
            assertEquals("score " + check.words.joinToString { it.text(language) }, check.score, m.score)
            assertTrue("doublon", keys.add(m.cells.indices.map { "${m.cells[it]}:${m.tiles[it]}" }.sorted().joinToString()))
        }
        return moves.size
    }

    @Test
    fun generatedMovesAreLegalAndCorrectlyScoredInEveryLanguage() {
        for (language in Language.entries) {
            val lexicon = lexicon(language)
            val generator = MoveGenerator(lexicon, language)
            var checked = 0
            for (seed in 0 until 4) {
                val game = Game.create(language, listOf(PlayerState("A"), PlayerState("B")), seed.toLong())
                val random = Random(seed)
                repeat(14) {
                    if (game.isOver) return@repeat
                    checked += assertMovesAgree(language, game.board, game.currentPlayer.rack)
                    val moves = generator.allMoves(game.board, game.currentPlayer.rack)
                    if (moves.isEmpty()) game.pass() else assertTrue(game.play(moves[random.nextInt(moves.size)].placements(), lexicon).ok)
                }
            }
            assertTrue("$language : $checked coups", checked > 2000)
        }
    }

    @Test
    fun generatorFindsEveryMoveAnExhaustiveSearchFinds() {
        // Recherche brute de tous les coups de 1 ou 2 tuiles et comparaison.
        val board = Board()
        put(board, fr, 7, 5, "MER")
        put(board, fr, 6, 7, "A")
        put(board, fr, 8, 7, "T")
        val hand = rack(fr, "SEA")
        val brute = HashSet<String>()
        fun key(p: List<Placement>) = p.map { "${it.cell}:${it.letter}" }.sorted().joinToString()
        for (a in 0 until SIZE * SIZE) for (i in hand.indices) {
            val one = listOf(Placement(a / SIZE, a % SIZE, hand[i]))
            if (Rules.check(board, one, fr, lex).ok) brute.add(key(one))
            for (b in 0 until SIZE * SIZE) for (j in hand.indices) {
                if (i == j || a == b) continue
                val two = one + Placement(b / SIZE, b % SIZE, hand[j])
                if (Rules.check(board, two, fr, lex).ok) brute.add(key(two))
            }
        }
        val generated = MoveGenerator(lex, fr).allMoves(board, hand)
            .filter { it.size <= 2 }.map { key(it.placements()) }.toSet()
        assertTrue(brute.size > 10)
        assertEquals(brute, generated)
    }

    @Test
    fun generatorUsesBlanks() {
        val moves = MoveGenerator(lex, fr).allMoves(Board(), rack(fr, "MAISO?"))
        assertTrue(moves.any { it.size == 6 && it.tiles.any { t -> Tile.isBlank(t) } })
    }
}
