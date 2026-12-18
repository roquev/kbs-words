package com.kbs.words.engine

import com.kbs.words.engine.TestSupport.lexicon
import com.kbs.words.engine.TestSupport.placements
import com.kbs.words.engine.TestSupport.rack
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Partie à deux téléphones : messages, vue cachée de l'invité, arbitrage de l'hôte. */
class LinkTest {
    private val fr = Language.FR
    private val lex get() = lexicon(fr)
    private val host = LinkSeat.HOST
    private val guest = LinkSeat.GUEST

    private fun wire(message: LinkMessage): LinkMessage? = LinkCodec.decode(LinkCodec.encode(message))

    /** Une partie neuve où l'invité a la main, avec le chevalet voulu. */
    private fun guestToPlay(letters: String, seed: Long = 5L): Game {
        val game = LinkMirror.newGame(fr, "Hôte", 7L, "Invité", seed)
        game.current = guest
        game.players[guest].rack.clear()
        game.players[guest].rack.addAll(rack(fr, letters))
        return game
    }

    @Test
    fun everyMessageSurvivesTheWire() {
        val tricky = "ligne 1\nligne 2\ttabulée \\ fin"
        val messages = listOf(
            LinkMessage.Hello(1, "Awa"),
            LinkMessage.Start(120, tricky),
            LinkMessage.View(tricky),
            LinkMessage.Play(4, listOf(Placement(7, 7, 2), Placement(7, 8, 13, blank = true))),
            LinkMessage.Exchange(9, listOf(0, 5, BLANK)),
            LinkMessage.Pass(3),
            LinkMessage.Resign(12),
            LinkMessage.Refuse("Mot non reconnu : XYZ"),
            LinkMessage.Rematch,
            LinkMessage.Bye,
        )
        for (m in messages) assertEquals(m, wire(m))
        // Un nom ne peut pas casser la ligne.
        assertEquals(LinkMessage.Hello(1, "A B C"), wire(LinkMessage.Hello(1, "A\tB\nC")))
        assertNull(LinkCodec.decode("N'IMPORTE QUOI"))
        assertNull(LinkCodec.decode("PLAY\tpas un nombre\t"))
        assertNull(LinkCodec.decode(""))
    }

    @Test
    fun streamKeepsMessagesApartAndRefusesAnEndlessLine() {
        val out = ByteArrayOutputStream()
        LinkWire.write(out, LinkMessage.Hello(1, "Awa"))
        LinkWire.write(out, LinkMessage.View("a\nb"))
        LinkWire.write(out, LinkMessage.Bye)
        val input = ByteArrayInputStream(out.toByteArray())
        assertEquals(LinkMessage.Hello(1, "Awa"), LinkCodec.decode(LinkWire.readLine(input)!!))
        assertEquals(LinkMessage.View("a\nb"), LinkCodec.decode(LinkWire.readLine(input)!!))
        assertEquals(LinkMessage.Bye, LinkCodec.decode(LinkWire.readLine(input)!!))
        assertNull(LinkWire.readLine(input))
        assertNull(LinkWire.readLine(ByteArrayInputStream(ByteArray(LinkWire.MAX_LINE + 10) { 'x'.code.toByte() })))
    }

    @Test
    fun guestViewHidesTheBagTheHostRackAndTheSeed() {
        val seed = 987654321987L
        val real = LinkMirror.newGame(fr, "Hôte", 7L, "Invité", seed)
        val text = SaveCodec.encodeFor(real, guest)
        assertFalse("le numéro de tirage ne doit pas partir", text.contains(seed.toString()))
        val view = requireNotNull(LinkMirror.adopt(text, guest, 42L))
        // Ce que l'invité a le droit de voir est exact.
        assertEquals(real.players[guest].rack, view.players[guest].rack)
        assertEquals(real.current, view.current)
        assertEquals(real.bag.size, view.bag.size)
        assertEquals(real.players[host].rack.size, view.players[host].rack.size)
        // Ce qu'il n'a pas le droit de voir est vide.
        assertTrue(view.bag.all { it == 0 })
        assertTrue(view.players[host].rack.all { it == 0 })
        assertEquals(0L, view.seed)
        assertEquals(0L, view.players[host].profileId)
        assertEquals(42L, view.players[guest].profileId)
        // Le texte lui-même ne contient pas le sac : seulement des zéros.
        val bagLine = text.lines().first { it.startsWith("S\t") }
        assertTrue(bagLine.drop(2).all { it == '0' || it == ',' })
        // La vue ne laisse pas deviner non plus les chevalets passés de l'hôte.
        if (real.current != host) real.pass()
        when (val decision = Ai(lex, fr).decide(real.viewFor(host), AiLevel.of(3), Random(1))) {
            is AiDecision.Play -> assertTrue(real.play(decision.move.placements(), lex).ok)
            is AiDecision.Exchange -> assertTrue(real.exchange(decision.tiles))
            AiDecision.Pass -> real.pass()
        }
        assertTrue(real.history.filter { it.player == host }.all { it.rackBefore.isNotEmpty() })
        val seen = requireNotNull(LinkMirror.adopt(SaveCodec.encodeFor(real, guest), guest, 0L))
        assertTrue(seen.history.any { it.player == host })
        assertTrue(seen.history.filter { it.player == host }.all { it.rackBefore.isEmpty() })
        assertTrue(seen.history.filter { it.player == guest }.all { it.rackBefore.isNotEmpty() })
    }

    @Test
    fun finishedGameIsSentWholeToBothPhones() {
        val real = guestToPlay("CHIEN??")
        assertEquals(LinkOutcome.Applied, LinkReferee.receive(real, lex, guest, LinkMessage.Resign(0)))
        assertTrue(real.isOver)
        val view = requireNotNull(LinkMirror.adopt(SaveCodec.encodeFor(real, guest), guest, 3L))
        assertTrue(view.isOver)
        assertEquals(real.bag, view.bag)
        assertEquals(real.players[host].rack, view.players[host].rack)
        assertEquals(real.seed, view.seed)
        assertEquals(real.winners(), view.winners())
        assertEquals(listOf(host), view.winners())
    }

    @Test
    fun adoptRejectsDamagedOrOddViews() {
        val real = LinkMirror.newGame(fr, "Hôte", 7L, "Invité", 3L)
        val text = SaveCodec.encodeFor(real, guest)
        assertNull(LinkMirror.adopt(text.replace("Invité", "Intrus"), guest, 0L))
        assertNull(LinkMirror.adopt("n'importe quoi", guest, 0L))
        assertNull(LinkMirror.adopt(text, 5, 0L))
        val three = Game.create(fr, List(3) { PlayerState("J$it") }, 1L)
        assertNull(LinkMirror.adopt(SaveCodec.encodeFor(three, 1), 1, 0L))
        assertNotNull(LinkMirror.adopt(text, guest, 0L))
    }

    @Test
    fun hostAppliesAGuestWordAndRefillsItsRack() {
        val real = guestToPlay("CHIENXX")
        val play = placements(real.board, fr, 7, 5, "CHIEN")
        val outcome = LinkReferee.receive(real, lex, guest, wire(LinkMessage.Play(0, play)) as LinkMessage)
        assertEquals(LinkOutcome.Applied, outcome)
        assertEquals(1, real.history.size)
        assertEquals(host, real.current)
        assertEquals(RACK_SIZE, real.players[guest].rack.size)
        assertTrue(real.players[guest].score > 0)
        assertFalse(real.board.isEmpty(7 * SIZE + 7))
    }

    @Test
    fun hostRefusesAnUnknownWordAndNothingMoves() {
        val real = guestToPlay("CHEINXX")
        val before = SaveCodec.encode(real)
        val outcome = LinkReferee.receive(real, lex, guest, LinkMessage.Play(0, placements(real.board, fr, 7, 5, "CHEIN")))
        assertEquals(LinkOutcome.Refused("Mot non reconnu : CHEIN"), outcome)
        assertEquals(before, SaveCodec.encode(real))
        // Une règle enfreinte donne son message.
        val away = LinkReferee.receive(real, lex, guest, LinkMessage.Play(0, placements(real.board, fr, 1, 1, "CHEIN")))
        assertEquals(LinkOutcome.Refused(RuleError.MUST_COVER_CENTER.message), away)
        assertEquals(before, SaveCodec.encode(real))
    }

    @Test
    fun hostAcceptsABlankForTheMissingLetter() {
        val real = guestToPlay("CHIE?XX")
        val play = placements(real.board, fr, 7, 5, "CHIEn")
        assertTrue(play.last().blank)
        assertEquals(LinkOutcome.Applied, LinkReferee.receive(real, lex, guest, wire(LinkMessage.Play(0, play)) as LinkMessage))
        assertTrue(Tile.isBlank(real.board.tile(7 * SIZE + 9)))
        assertFalse(real.players[guest].rack.count { it == BLANK } > 1)
    }

    @Test
    fun hostOnlyBelievesWhatIsPossible() {
        val real = guestToPlay("CHIENXX")
        val before = SaveCodec.encode(real)
        val word = placements(real.board, fr, 7, 5, "CHIEN")
        // Pas son tour : l'hôte a la main.
        real.current = host
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Pass(0)))
        real.current = guest
        // Numéro de tour périmé.
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Play(3, word)))
        // Lettres que l'invité n'a pas.
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Play(0, placements(real.board, fr, 7, 5, "ZWIEBK"))))
        // Lettre ou case hors du jeu.
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Play(0, listOf(Placement(7, 7, 77)))))
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Play(0, listOf(Placement(99, 7, 2)))))
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Play(0, emptyList())))
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Exchange(0, listOf(30, 30))))
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Exchange(0, emptyList())))
        assertEquals(LinkOutcome.Ignored, LinkReferee.receive(real, lex, guest, LinkMessage.Bye))
        assertEquals(LinkOutcome.Ignored, LinkReferee.receive(real, lex, guest, LinkMessage.View("x")))
        assertEquals(before, SaveCodec.encode(real))
    }

    @Test
    fun exchangeNeedsEnoughLettersInTheBag() {
        val real = guestToPlay("CHIENXX")
        val tiles = real.players[guest].rack.take(3)
        assertEquals(LinkOutcome.Applied, LinkReferee.receive(real, lex, guest, LinkMessage.Exchange(0, tiles)))
        assertEquals(RACK_SIZE, real.players[guest].rack.size)
        assertEquals(1, real.history.size)
        assertEquals(TurnType.EXCHANGE, real.history[0].type)

        val poor = guestToPlay("CHIENXX")
        poor.bag.subList(3, poor.bag.size).clear()
        val refused = LinkReferee.receive(poor, lex, guest, LinkMessage.Exchange(0, poor.players[guest].rack.take(2)))
        assertTrue(refused is LinkOutcome.Refused)
        assertEquals(0, poor.history.size)
    }

    @Test
    fun passAndResignPassThroughTheReferee() {
        val real = guestToPlay("CHIENXX")
        assertEquals(LinkOutcome.Applied, LinkReferee.receive(real, lex, guest, LinkMessage.Pass(0)))
        assertEquals(host, real.current)
        assertEquals(TurnType.PASS, real.history[0].type)
        // Au tour de l'hôte, l'invité ne peut pas abandonner.
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Resign(1)))
        real.current = guest
        assertEquals(LinkOutcome.Applied, LinkReferee.receive(real, lex, guest, LinkMessage.Resign(1)))
        assertTrue(real.isOver)
        assertEquals(guest, real.resigned)
        // Plus rien n'est accepté une fois la partie finie.
        assertEquals(LinkOutcome.OutOfStep, LinkReferee.receive(real, lex, guest, LinkMessage.Pass(1)))
    }

    private fun sameBoard(a: Game, b: Game): Boolean = (0 until SIZE * SIZE).all { a.board.tile(it) == b.board.tile(it) }

    private fun duel(language: Language, seed: Long, hostLevel: Int, guestLevel: Int) {
        val l = lexicon(language)
        val ai = Ai(l, language)
        val random = Random(seed)
        val real = LinkMirror.newGame(language, "Hôte", 7L, "Invité", seed)
        var mirror = requireNotNull(LinkMirror.adopt(SaveCodec.encodeFor(real, guest), guest, 9L))
        var turns = 0
        while (!real.isOver && turns++ < 400) {
            // Chacun décide avec sa propre vue : l'invité ne voit que son miroir.
            val ownView = if (real.current == host) real.viewFor(host) else mirror.viewFor(guest)
            if (real.current == guest) {
                val remote = real.viewFor(guest)
                assertArrayEquals(remote.unseen, ownView.unseen)
                assertEquals(remote.rack, ownView.rack)
                assertEquals(remote.bagSize, ownView.bagSize)
                assertEquals(remote.opponentRackSizes, ownView.opponentRackSizes)
                assertEquals(remote.scoreLead, ownView.scoreLead)
            }
            val decision = ai.decide(ownView, AiLevel.of(if (real.current == host) hostLevel else guestLevel), random)
            if (real.current == host) {
                when (decision) {
                    is AiDecision.Play -> assertTrue(real.play(decision.move.placements(), l).ok)
                    is AiDecision.Exchange -> assertTrue(real.exchange(decision.tiles))
                    AiDecision.Pass -> real.pass()
                }
            } else {
                val request = when (decision) {
                    is AiDecision.Play -> LinkMessage.Play(mirror.history.size, decision.move.placements())
                    is AiDecision.Exchange -> LinkMessage.Exchange(mirror.history.size, decision.tiles)
                    AiDecision.Pass -> LinkMessage.Pass(mirror.history.size)
                }
                val outcome = LinkReferee.receive(real, l, guest, requireNotNull(wire(request)))
                assertEquals("$language $seed tour $turns : $request", LinkOutcome.Applied, outcome)
            }
            val sent = wire(LinkMessage.View(SaveCodec.encodeFor(real, guest))) as LinkMessage.View
            mirror = requireNotNull(LinkMirror.adopt(sent.view, guest, 9L))

            assertTrue("plateaux différents", sameBoard(real, mirror))
            assertEquals(real.players.map { it.score }, mirror.players.map { it.score })
            assertEquals(real.current, mirror.current)
            assertEquals(real.scoreless, mirror.scoreless)
            assertEquals(real.endReason, mirror.endReason)
            assertEquals(real.resigned, mirror.resigned)
            assertEquals(real.history.size, mirror.history.size)
            assertEquals(real.bag.size, mirror.bag.size)
            assertEquals(real.players.map { it.rack.size }, mirror.players.map { it.rack.size })
            assertEquals(real.players[guest].rack, mirror.players[guest].rack)
            if (!real.isOver) {
                assertTrue(mirror.bag.all { it == 0 })
                assertTrue(mirror.players[host].rack.all { it == 0 })
                assertEquals(0L, mirror.seed)
            }
        }
        assertTrue("$language $seed : partie inachevée", real.isOver)
        // La fin de partie met tout le monde d'accord, y compris sur l'historique complet.
        assertEquals(real.history, mirror.history)
        assertEquals(real.winners(), mirror.winners())
        assertEquals(real.players.map { it.rack }, mirror.players.map { it.rack })
        assertEquals(language.tileTotal, mirror.board.let { b -> (0 until SIZE * SIZE).count { !b.isEmpty(it) } } + mirror.bag.size + mirror.players.sumOf { it.rack.size })
    }

    @Test
    fun twoPhonesPlayWholeGamesAndNeverDrift() {
        duel(Language.FR, 11L, 5, 3)
        duel(Language.FR, 12L, 2, 6)
        duel(Language.EN, 13L, 4, 4)
    }
}
