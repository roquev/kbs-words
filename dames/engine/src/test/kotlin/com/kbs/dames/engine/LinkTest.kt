package com.kbs.dames.engine

import java.io.ByteArrayInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deux « téléphones » reliés par des tubes : chacun a sa partie et vérifie ce qu'il reçoit. */
class LinkTest {
    private class Phone(variant: Variant, mine: Side) {
        val match = LinkMatch(Game(variant), mine)
        val game get() = match.game
    }

    private class Wire {
        private val out = PipedOutputStream()
        private val input = PipedInputStream(out, 1 shl 16)
        fun carry(message: LinkMessage): LinkMessage {
            LinkWire.write(out, message)
            return LinkCodec.decode(LinkWire.readLine(input)!!)!!
        }
    }

    private fun deliver(to: Phone, message: LinkMessage): LinkMatch.Outcome {
        val reaction = to.match.receive(Wire().carry(message))
        val outcome = reaction.outcome
        if (outcome is LinkMatch.Outcome.Moved) assertTrue(to.game.play(outcome.move))
        return outcome
    }

    private fun playOne(from: Phone, to: Phone, random: Random) {
        assertTrue(from.match.canPlay)
        assertFalse(to.match.canPlay)
        val legal = from.game.legalMoves(allPaths = true)
        val move = legal[random.nextInt(legal.size)]
        assertTrue(from.game.play(move))
        assertTrue(deliver(to, from.match.sent(move, 1_000, 2_000)) is LinkMatch.Outcome.Moved)
    }

    private fun pair(variant: Variant = Variant.INTERNATIONAL): Pair<Phone, Phone> =
        Phone(variant, variant.first) to Phone(variant, variant.first.other)

    @Test
    fun wholeRandomGamesStayIdenticalOnBothPhones() {
        for (variant in Variant.entries) {
            for (seed in 0 until 30) {
                val (a, b) = pair(variant)
                val random = Random(seed)
                var plies = 0
                while (!a.game.over && plies < 400) {
                    if (a.game.turn == a.match.mine) playOne(a, b, random) else playOne(b, a, random)
                    plies++
                }
                assertEquals("$variant $seed", a.game.position.toFen(), b.game.position.toFen())
                assertEquals("$variant $seed", a.game.result, b.game.result)
                assertEquals(SaveCodec.encode(a.game), SaveCodec.encode(b.game))
            }
        }
    }

    @Test
    fun anIllegalOrOutOfOrderMoveIsRefused() {
        val (a, b) = pair()
        val move = a.game.legalMoves().first()
        a.game.play(move)
        val message = a.match.sent(move, 0, 0) as LinkMessage.Play
        assertEquals(LinkMatch.Outcome.OutOfStep, b.match.receive(message.copy(ply = 3)).outcome)
        assertEquals(LinkMatch.Outcome.OutOfStep, b.match.receive(message.copy(move = "0.1/0")).outcome)
        assertEquals(LinkMatch.Outcome.OutOfStep, b.match.receive(message.copy(move = "n'importe quoi")).outcome)
        assertEquals(0, b.game.moves.size)
        // Personne ne peut jouer à la place de l'autre.
        assertEquals(LinkMatch.Outcome.OutOfStep, a.match.receive(message.copy(ply = 1)).outcome)
    }

    @Test
    fun resignationAndFlagGiveTheSameResultOnBothSides() {
        val (a, b) = pair()
        assertEquals(LinkMatch.Outcome.Ended, deliver(a, b.match.resign()!!))
        assertEquals(a.game.result, b.game.result)
        assertEquals(a.match.mine, a.game.result!!.winner)
        assertNull(a.match.resign())

        val (c, d) = pair()
        assertEquals(LinkMatch.Outcome.Ended, deliver(d, c.match.flagFell()!!))
        assertEquals(c.game.result, d.game.result)
        assertEquals(Reason.TIME, d.game.result!!.reason)
        assertEquals(d.match.mine, d.game.result!!.winner)
    }

    @Test
    fun aDrawNeedsBothPlayers() {
        val (a, b) = pair()
        assertEquals(LinkMatch.Outcome.DrawOffered, deliver(b, a.match.offerDraw()!!))
        assertFalse(a.match.canPlay)
        assertEquals(LinkMatch.Outcome.DrawRefused, deliver(a, b.match.answerDraw(false)!!))
        assertTrue(a.match.canPlay)
        assertNull(a.game.result)

        deliver(b, a.match.offerDraw()!!)
        val answer = b.match.answerDraw(true)!!
        assertNull(b.game.result)
        val reaction = a.match.receive(answer)
        assertEquals(LinkMatch.Outcome.Ended, reaction.outcome)
        assertEquals(LinkMatch.Outcome.Ended, deliver(b, reaction.reply!!))
        assertEquals(Reason.AGREEMENT, a.game.result!!.reason)
        assertEquals(a.game.result, b.game.result)
    }

    @Test
    fun anOfferCrossingAMoveIsForgotten() {
        val (a, b) = pair()
        // b propose pendant que a joue : les deux messages se croisent.
        val offer = b.match.offerDraw()!!
        val move = a.game.legalMoves().first()
        a.game.play(move)
        val play = a.match.sent(move, 0, 0)
        assertEquals(LinkMatch.Outcome.Ignored, a.match.receive(offer).outcome)
        assertTrue(deliver(b, play) is LinkMatch.Outcome.Moved)
        assertEquals(-1, b.match.myOffer)
        assertTrue(b.match.canPlay)
    }

    @Test
    fun aGameInProgressSurvivesTheTripToTheOtherPhone() {
        val (a, b) = pair()
        val random = Random(7)
        repeat(20) { if (a.game.turn == a.match.mine) playOne(a, b, random) else playOne(b, a, random) }
        val start = LinkMessage.Start(Side.GOLD, "Awa\tK", "Jean\nP", 0, 30, 30_000, 12_000, 90_000, SaveCodec.encode(a.game))
        val received = Wire().carry(start) as LinkMessage.Start
        assertEquals("Awa K", received.hostName)
        assertEquals("Jean P", received.guestName)
        assertEquals(12_000, received.blackMs)
        val copy = SaveCodec.decode(received.save)!!
        assertEquals(a.game.position.toFen(), copy.position.toFen())
        assertEquals(20, copy.moves.size)
    }

    @Test
    fun everyMessageReadsBack() {
        val messages = listOf(
            LinkMessage.Hello(1, "Sylvestre é"), LinkMessage.Play(4, "31.26/0", 5, 6), LinkMessage.Resign,
            LinkMessage.Timeout, LinkMessage.DrawOffer(3), LinkMessage.DrawAnswer(3, true), LinkMessage.DrawDone,
            LinkMessage.Rematch, LinkMessage.Bye,
        )
        for (m in messages) assertEquals(m, Wire().carry(m))
        assertNull(LinkCodec.decode("PLAY\tx"))
        assertNull(LinkCodec.decode(""))
        assertNull(LinkWire.readLine(ByteArrayInputStream(ByteArray(LinkWire.MAX_LINE + 10) { 'a'.code.toByte() })))
        assertNull(LinkWire.readLine(ByteArrayInputStream("sans fin".toByteArray())))
    }
}
