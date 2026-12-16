package com.kbs.dames.engine

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val international = Variant.INTERNATIONAL

    private fun game(fen: String, variant: Variant = international) = Game(variant, Position.fromFen(fen, variant))

    private fun texts(fen: String, variant: Variant = international) =
        game(fen, variant).legalMoves().map { it.toString() }.toSet()

    private fun Game.playText(text: String) {
        val move = legalMoves(allPaths = true).firstOrNull { it.toString() == text }
        assertNotNull("coup attendu $text parmi ${legalMoves()}", move)
        assertTrue(play(move!!))
    }

    @Test
    fun initialSetup() {
        for (v in Variant.entries) {
            val p = Position.initial(v)
            assertEquals(v.menPerSide, p.count(Side.GOLD))
            assertEquals(v.menPerSide, p.count(Side.BLACK))
            assertEquals(0L, p.gold and p.black)
            assertEquals(v.first, p.turn)
        }
        assertEquals(20, Variant.INTERNATIONAL.menPerSide)
        assertEquals(12, Variant.ENGLISH.menPerSide)
        assertEquals(Side.BLACK, Variant.ENGLISH.first)
    }

    @Test
    fun boardOrientation() {
        // La case de gauche de la rangée la plus proche de chaque joueur est foncée et jouable.
        for (v in Variant.entries) {
            val g = v.geometry
            assertTrue(g.at(v.size - 1, 0) >= 0)
            assertTrue(g.at(0, v.size - 1) >= 0)
        }
    }

    @Test
    fun captureIsMandatory() {
        assertEquals(setOf("28x19"), texts("W:W28,45:B23,1"))
    }

    @Test
    fun menCaptureBackwardOnlyWhereAllowed() {
        assertEquals(setOf("19x28"), texts("W:W19:B23,1"))
        // En dames anglaises, le pion ne prend pas en arrière.
        assertTrue(texts("W:W15:B18,1", Variant.ENGLISH).none { "x" in it })
    }

    @Test
    fun majorityCaptureWhereRequired() {
        // Le pion 32 peut prendre une pièce (27) ou deux (28 puis 19).
        val fen = "W:W32:B27,28,19,1"
        assertEquals(setOf("32x23x14"), texts(fen))
        val english = texts("W:W22,30:B18,11,17", Variant.ENGLISH)
        assertTrue("$english", english.size >= 2)
    }

    @Test
    fun flyingKingMovesAndCapturesAtDistance() {
        val moves = texts("W:WK46:B28,1")
        assertEquals(setOf("46x23", "46x19", "46x14", "46x10", "46x5"), moves)
        assertTrue(texts("W:WK46:B1").size >= 9)
    }

    @Test
    fun englishKingDoesNotFly() {
        assertEquals(4, texts("W:WK18:B1", Variant.ENGLISH).size)
    }

    @Test
    fun manPassingTheLastRowStaysAMan() {
        // Prise 13x4x15 : le pion traverse la dernière rangée sans s'y arrêter.
        val g = game("W:W13:B9,10,41")
        g.playText("13x4x15")
        assertEquals(Piece.GOLD_MAN, g.position.at(14))
        val brazilian = game("W:W9:B6,7,29", Variant.BRAZILIAN)
        brazilian.playText("9x2x11")
        assertEquals(Piece.GOLD_MAN, brazilian.position.at(10))
    }

    @Test
    fun promotionEndsTheCaptureInEnglishDraughts() {
        val g = game("W:W9:B6,7,29", Variant.ENGLISH)
        assertEquals(listOf("9x2"), g.legalMoves().map { it.toString() })
        g.playText("9x2")
        assertEquals(Piece.GOLD_KING, g.position.at(1))
    }

    @Test
    fun promotionByQuietMove() {
        val g = game("W:W7:B20,21")
        g.playText("7-1")
        assertEquals(Piece.GOLD_KING, g.position.at(0))
    }

    @Test
    fun capturedPiecesStayUntilTheEndAndAreTakenOnce() {
        val generator = MoveGenerator(international)
        val p = Position.fromFen("W:WK47:B36,31,22,13,9,18,33,1", international)
        for (m in generator.moves(p, allPaths = true)) {
            assertEquals(m.captures, m.path.size - 1)
        }
    }

    @Test
    fun capturesOnTheEdgeAreImpossible() {
        // Une pièce sur le bord ne peut pas être prise : il n'y a pas de case derrière.
        assertTrue(texts("W:W11:B6,1").none { "x" in it })
        assertTrue(texts("W:W10:B5,1").none { "x" in it })
    }

    @Test
    fun noMoveLeftLoses() {
        val g = game("W:W28,45:B23")
        g.playText("28x19")
        assertEquals(Result(Side.GOLD, Reason.NO_PIECES), g.result)
        // Noir bloqué : son dernier pion ne peut ni avancer ni prendre.
        val blocked = game("W:W10,14,30:B5")
        blocked.playText("30-25")
        assertEquals(Reason.BLOCKED, blocked.result?.reason)
    }

    @Test
    fun threefoldRepetitionIsADraw() {
        val g = game("W:WK50,45:BK1,6")
        fun reversible(game: Game): List<Move> = game.legalMoves().filter {
            !it.isCapture && game.position.at(it.from)!!.king &&
                !MoveGenerator(international).hasCapture(game.position.after(it))
        }
        // Cherche un aller-retour des deux camps sans aucune prise possible.
        val generator = MoveGenerator(international)
        var cycle: List<Move>? = null
        for (a in reversible(g)) {
            val afterA = g.position.after(a)
            for (b in generator.moves(afterA)) {
                if (b.isCapture || !afterA.at(b.from)!!.king) continue
                val afterB = afterA.after(b)
                if (generator.hasCapture(afterB)) continue
                val backA = generator.moves(afterB).firstOrNull { it.from == a.to && it.to == a.from } ?: continue
                val afterBackA = afterB.after(backA)
                if (generator.hasCapture(afterBackA)) continue
                val backB = generator.moves(afterBackA).firstOrNull { it.from == b.to && it.to == b.from } ?: continue
                if (afterBackA.after(backB) == g.position) {
                    cycle = listOf(a, b, backA, backB)
                    break
                }
            }
            if (cycle != null) break
        }
        assertNotNull(cycle)
        for (move in cycle!!) assertTrue(g.play(move))
        assertNull(g.result)
        for (move in cycle) assertTrue(g.play(move))
        assertEquals(Reason.REPETITION, g.result?.reason)
        assertNull(g.result?.winner)
    }

    @Test
    fun kingMovesWithoutProgressEndTheGame() {
        for (v in Variant.entries) {
            val generator = MoveGenerator(v)
            var ended = false
            val random = Random(5)
            // Beaucoup de matériel pour éviter les finales limitées ; on ne joue que des dames.
            val fen = if (v == Variant.INTERNATIONAL) "W:WK46,K47,K48,K49,K50:BK1,K2,K3,K4,K5" else "W:WK29,K30,K31,K32:BK1,K2,K3,K4"
            var attempts = 0
            while (!ended && attempts++ < 400) {
                val g = game(fen, v)
                while (!g.over) {
                    val safe = g.legalMoves().filter { !it.isCapture && !generator.hasCapture(g.position.after(it)) }
                    if (safe.isEmpty()) break
                    g.play(safe.random(random))
                }
                if (g.result?.reason == Reason.QUIET_MOVES) {
                    assertEquals(v.quietLimit, g.moves.size)
                    ended = true
                }
            }
            assertTrue("$v", ended)
        }
    }

    @Test
    fun oneKingAgainstOneKingLastsFiveMovesEach() {
        val g = game("W:WK50:BK6")
        assertEquals(10, g.endgameLeft)
        var plies = 0
        val random = Random(4)
        while (!g.over && plies < 40) {
            val quiet = g.legalMoves().filter { m ->
                val next = g.position.after(m)
                !MoveGenerator(international).hasCapture(next)
            }
            g.play((quiet.ifEmpty { g.legalMoves() }).random(random))
            plies++
        }
        assertTrue(plies <= 10)
    }

    @Test
    fun threeKingsAgainstOneKingLastSixteenMovesEach() {
        assertEquals(32, game("W:WK50,K45,K40:BK6").endgameLeft)
        assertEquals(10, game("W:WK50,K45:BK6").endgameLeft)
        assertEquals(-1, game("W:WK50,K45,K40,K39:BK6").endgameLeft)
        // Dame isolée seule sur la grande diagonale : cinq coups chacun.
        assertEquals(10, game("W:WK50,K45,K40:BK28").endgameLeft)
    }

    @Test
    fun brazilianEndgameLimits() {
        val v = Variant.BRAZILIAN
        assertEquals(10, game("W:WK32,K31:BK1,K2", v).endgameLeft)
        assertEquals(10, game("W:WK32,K31:BK1,9", v).endgameLeft)
        assertEquals(10, game("W:WK32:BK1,9", v).endgameLeft)
        assertEquals(-1, game("W:WK32,K31,K30:BK1", v).endgameLeft)
    }

    @Test
    fun resignTimeAndAgreement() {
        val g = Game(international)
        g.resign(Side.GOLD)
        assertEquals(Result(Side.BLACK, Reason.RESIGN), g.result)
        assertTrue(g.legalMoves().isEmpty())
        val t = Game(international)
        t.timeout(Side.BLACK)
        assertEquals(Result(Side.GOLD, Reason.TIME), t.result)
        val a = Game(international)
        a.agreeDraw()
        assertNull(a.result?.winner)
    }

    @Test
    fun savedGameIsRestoredExactly() {
        val random = Random(11)
        for (v in Variant.entries) {
            repeat(20) {
                val g = Game(v)
                val length = random.nextInt(1, 90)
                while (!g.over && g.moves.size < length) g.play(g.legalMoves(allPaths = true).random(random))
                val text = SaveCodec.encode(g)
                val back = SaveCodec.decode(text)
                assertNotNull(text, back)
                assertEquals(g.position, back!!.position)
                assertEquals(g.moves, back.moves)
                assertEquals(g.result, back.result)
                assertEquals(g.quiet, back.quiet)
                assertEquals(g.endgameLeft, back.endgameLeft)
            }
        }
    }

    @Test
    fun damagedSaveIsRefused() {
        val g = Game(international)
        g.play(g.legalMoves().first())
        val text = SaveCodec.encode(g)
        assertNull(SaveCodec.decode(text.replace("M\t", "M\t1.")))
        assertNull(SaveCodec.decode("n'importe quoi"))
        assertNull(SaveCodec.decode(SaveCodec.seal("KBSD1\nV\tINTERNATIONAL\nS\tW:W31:B1\nM\t0.1/0")))
    }

    @Test
    fun engineAgreesWithAnIndependentGenerator() {
        var positions = 0
        var capturePositions = 0
        for (v in Variant.entries) {
            val generator = MoveGenerator(v)
            val reference = ReferenceGenerator(v)
            val random = Random(2026)
            repeat(250) { index ->
                var p = if (index % 2 == 0) Position.initial(v) else randomPosition(v, random)
                var plies = 0
                while (plies < 120) {
                    val mine = generator.moves(p, allPaths = true)
                    val got = mine.map { m ->
                        ReferenceGenerator.Ref(m.from, m.to, bits(m.captured), m.promotes)
                    }.toSet()
                    assertEquals("$v ${p.toFen()}", reference.moves(p), got)
                    assertEquals("$v ${p.toFen()}", mine.any { it.isCapture }, generator.hasCapture(p))
                    positions++
                    if (mine.any { it.isCapture }) capturePositions++
                    if (mine.isEmpty()) break
                    p = p.after(mine.random(random))
                    plies++
                }
            }
        }
        println("Recoupement : $positions positions, dont $capturePositions avec prise.")
    }

    private fun bits(mask: Long): Set<Int> = (0 until 64).filter { mask and (1L shl it) != 0L }.toSet()

    private fun randomPosition(v: Variant, random: Random): Position {
        var gm = 0L
        var gk = 0L
        var bm = 0L
        var bk = 0L
        val geo = v.geometry
        for (sq in 0 until v.squares) {
            val bit = 1L shl sq
            val king = random.nextInt(4) == 0
            when (random.nextInt(8)) {
                0, 1 -> if (king) gk = gk or bit else if (geo.row(sq) != 0) gm = gm or bit
                2, 3 -> if (king) bk = bk or bit else if (geo.row(sq) != v.size - 1) bm = bm or bit
                else -> {}
            }
        }
        return Position(gm, gk, bm, bk, if (random.nextBoolean()) Side.GOLD else Side.BLACK)
    }
}
