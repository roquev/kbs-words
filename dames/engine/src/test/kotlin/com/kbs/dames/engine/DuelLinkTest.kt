package com.kbs.dames.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.Random

class DuelLinkTest {
    private fun roundTrip(message: LinkMessage) = LinkMessage.decode(message.encode())

    private fun copy(game: Game): Game = SaveCodec.decode(SaveCodec.encode(game))!!

    private fun playFirst(game: Game, times: Int = 1) = repeat(times) { game.play(game.legalMoves().first()) }

    @Test
    fun everyMessageSurvivesTheTrip() {
        val game = Game(Variant.INTERNATIONAL)
        playFirst(game, 4)
        val saved = SaveCodec.encode(game)
        val all = listOf(
            LinkMessage.Hello(1, "Awa", "m1", saved),
            LinkMessage.Hello(1, "Awa"),
            LinkMessage.Start("m1", "K.B.SYLVESTRE", Side.BLACK, 5, 0, 300_000, 290_000, saved),
            LinkMessage.Played(3, "30.25/0", 12_000),
            LinkMessage.Resign, LinkMessage.Timeout, LinkMessage.DrawOffer, LinkMessage.DrawReply(true),
            LinkMessage.RematchOffer, LinkMessage.RematchReply(false), LinkMessage.Leave,
        )
        for (message in all) assertEquals(message, roundTrip(message))
    }

    @Test
    fun unreadableMessagesAreIgnored() {
        for (text in listOf("", "BONJOUR", "MOVE", "START\u0001m", "MOVE\u0001x\u0001y\u0001z")) {
            assertNull(text, LinkMessage.decode(text))
        }
    }

    @Test
    fun namesAreCleaned() {
        assertEquals("Adversaire", LinkMessage.cleanName("\u0001\n  "))
        assertEquals(20, LinkMessage.cleanName("x".repeat(80)).length)
    }

    @Test
    fun twoPhonesStayIdenticalThroughWholeGames() {
        for (variant in Variant.entries) {
            val random = Random(7)
            val gold = Game(variant)
            val black = Game(variant)
            var plies = 0
            while (!gold.over && plies < 400) {
                val mover = if (gold.turn == Side.GOLD) gold else black
                val other = if (mover === gold) black else gold
                val side = mover.turn
                val legal = mover.legalMoves(allPaths = true)
                val move = legal[random.nextInt(legal.size)]
                val wire = LinkMessage.Played(mover.moves.size, SaveCodec.encodeMove(move), 1_000).encode()
                mover.play(move)
                val received = LinkMessage.decode(wire) as LinkMessage.Played
                val accepted = RemoteRules.move(other, side, received)
                assertNotNull("$variant coup $plies", accepted)
                other.play(accepted!!)
                assertEquals("$variant coup $plies", gold.position, black.position)
                plies++
            }
            assertEquals(gold.result, black.result)
        }
    }

    @Test
    fun refusesMovesThatAreOutOfTurnRepeatedOrIllegal() {
        val game = Game(Variant.INTERNATIONAL)
        val first = game.legalMoves().first()
        val good = LinkMessage.Played(0, SaveCodec.encodeMove(first), 0)
        assertNull(RemoteRules.move(game, Side.BLACK, good))
        assertNull(RemoteRules.move(game, Side.GOLD, good.copy(ply = 1)))
        assertNull(RemoteRules.move(game, Side.GOLD, good.copy(move = "0.49/0")))
        assertNotNull(RemoteRules.move(game, Side.GOLD, good))
    }

    @Test
    fun afterACutTheLostMoveIsRecovered() {
        val mine = Game(Variant.BRAZILIAN)
        playFirst(mine, 3)
        val theirs = copy(mine)
        playFirst(theirs)
        assertSame(theirs, RemoteRules.merge(mine, theirs))
        assertSame(theirs, RemoteRules.merge(theirs, mine))
    }

    @Test
    fun afterACutADifferentGameIsNotAccepted() {
        val mine = Game(Variant.INTERNATIONAL)
        playFirst(mine, 2)
        val other = Game(Variant.INTERNATIONAL)
        other.play(other.legalMoves().last())
        playFirst(other, 3)
        assertSame(mine, RemoteRules.merge(mine, other))
        assertSame(mine, RemoteRules.merge(mine, Game(Variant.ENGLISH)))
    }

    @Test
    fun afterACutAResignationIsRecovered() {
        val mine = Game(Variant.ENGLISH)
        playFirst(mine, 2)
        val theirs = copy(mine)
        theirs.resign(theirs.turn)
        assertSame(theirs, RemoteRules.merge(mine, theirs))
        assertEquals(theirs.result, copy(theirs).result)
    }
}
