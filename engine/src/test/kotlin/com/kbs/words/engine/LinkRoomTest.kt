package com.kbs.words.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** La salle de l'hôte : arrivées, noms, places, absents, partis, revanche. */
class LinkRoomTest {
    private val new = LinkCodec.FEATURES

    private fun room(vararg guests: String, features: Int = new): LinkRoom {
        val room = LinkRoom("Hôte")
        for (g in guests) assertNotNull(room.admit(g, features))
        return room
    }

    @Test
    fun namesAreMadeUniqueAndSafe() {
        val room = LinkRoom("Awa")
        assertEquals("Awa (2)", room.admit("Awa", new)!!.name)
        assertEquals("awa (3)", room.admit("awa", new)!!.name)
        assertEquals("Koffi", room.admit("  Koffi  ", new)!!.name)
        assertEquals("Joueur", LinkRoom("Hôte").uniqueName("   "))
        assertEquals("Joueur", LinkRoom("Hôte").uniqueName("\t\n"))
        assertEquals(20, LinkRoom("Hôte").uniqueName("x".repeat(60)).length)
        assertEquals("A B", LinkRoom("Hôte").uniqueName("A\tB"))
    }

    @Test
    fun theRoomHoldsThreeGuestsAndNoMore() {
        val room = room("A", "B", "C")
        assertTrue(room.full())
        assertNull(room.admit("D", new))
        assertEquals(4, room.players)
        assertEquals(listOf("Hôte", "A", "B", "C"), room.names())
    }

    @Test
    fun aGuestWhoLeavesBeforeTheStartFreesHisPlace() {
        val room = room("A", "B", "C")
        room.leave(room.members[1])
        assertFalse(room.full())
        assertEquals(listOf("Hôte", "A", "C"), room.names())
        val d = room.admit("D", new)
        assertNotNull(d)
        assertEquals(listOf("A", "C", "D"), room.members.map { it.name })
        // Une fois la partie ouverte, on ne retire plus personne et on n'accueille plus personne.
        room.start()
        room.leave(room.members[0])
        assertEquals(3, room.members.size)
        assertNull(room.admit("E", new))
    }

    @Test
    fun placesFollowTheOrderOfArrival() {
        val room = room("A", "B", "C")
        val seated = room.start()
        assertEquals(listOf(1, 2, 3), seated.map { it.seat })
        assertEquals(listOf("A", "B", "C"), seated.map { it.name })
        assertSame(seated[1], room.byseat(2))
        assertNull(room.byseat(0))
        assertNull(room.byseat(4))
    }

    @Test
    fun startNeedsSomeoneAndOldVersionsOnlyPlayHeadToHead() {
        assertEquals("Il faut au moins un autre joueur.", LinkRoom("Hôte").problem())
        assertNull(room("A").problem())
        // Une 1.6 ou 1.7 seule avec l'hôte : permis.
        val old = LinkRoom("Hôte")
        old.admit("Vieux", 0)
        assertNull(old.problem())
        // Avec un deuxième invité : refusé tant qu'elle est là.
        old.admit("Neuf", new)
        assertTrue(old.problem()!!.contains("Vieux"))
        assertTrue(runCatching { old.start() }.isFailure)
        old.leave(old.members[0])
        assertNull(old.problem())
        assertEquals(listOf(1), old.start().map { it.seat })
    }

    @Test
    fun anAbsentGuestComesBackByHisName() {
        val room = room("Awa", "Awa", "Koffi")
        val (a, b, k) = room.start()
        assertEquals("Awa (2)", b.name)
        room.disconnected(b)
        assertEquals(LinkRoom.Presence.AWAY, b.presence)
        assertEquals(listOf(b), room.away)
        // Il revient avec le nom que l'hôte lui a donné, ou avec celui qu'il avait annoncé.
        assertSame(b, room.returning("Awa (2)"))
        assertSame(b, room.returning(" Awa (2) "))
        // « Awa » est le nom de A, qui est présent : seul un absent peut revenir.
        assertEquals(LinkRoom.Presence.HERE, a.presence)
        assertNull(room.returning("Koffi"))
        assertNull(room.returning("Inconnu"))
        room.back(b)
        assertEquals(LinkRoom.Presence.HERE, b.presence)
        assertTrue(room.away.isEmpty())
        // Seul absent, B (annoncé « Awa », reçu « Awa (2) ») revient aussi par le nom qu'il avait annoncé.
        room.disconnected(b)
        assertSame(b, room.returning("Awa"))
        // Si les deux Awa sont absents, le nom exact passe d'abord.
        room.disconnected(a)
        assertSame(a, room.returning("Awa"))
        assertSame(b, room.returning("Awa (2)"))
        assertEquals(LinkRoom.Presence.HERE, k.presence)
    }

    @Test
    fun aGuestWhoseLinkDiedUnnoticedCanTakeHisPlaceBack() {
        val room = room("Awa", "Koffi")
        val (a, k) = room.start()
        // L'hôte croit Awa présente : elle revient avec son nom et reprend sa place.
        assertSame(a, room.claim("Awa"))
        assertSame(k, room.claim("Koffi"))
        // Un inconnu n'a aucune place.
        assertNull(room.claim("Inconnu"))
        room.disconnected(a)
        assertSame(a, room.claim("Awa"))
        // Un parti pour de bon ne revient pas.
        room.gone(k)
        assertNull(room.claim("Koffi"))
    }

    @Test
    fun aGuestWhoLeftForGoodNeverComesBackAndHisTurnIsSkipped() {
        val room = room("A", "B")
        val (a, b) = room.start()
        room.gone(a)
        assertTrue(room.skips(1))
        assertFalse(room.skips(2))
        assertFalse(room.skips(0))
        assertNull(room.returning("A"))
        room.back(a)
        assertEquals(LinkRoom.Presence.GONE, a.presence)
        assertFalse(room.deserted())
        room.gone(b)
        assertTrue(room.deserted())
        // Avant le début, personne n'est « parti » : on s'en va, c'est tout.
        val lobby = room("X")
        lobby.gone(lobby.members[0])
        assertEquals(LinkRoom.Presence.HERE, lobby.members[0].presence)
        lobby.disconnected(lobby.members[0])
        assertEquals(LinkRoom.Presence.HERE, lobby.members[0].presence)
    }

    @Test
    fun rematchKeepsOnlyThoseWhoAreStillThere() {
        val room = room("A", "B", "C")
        val (a, b, c) = room.start()
        room.disconnected(a)
        room.gone(c)
        val again = room.restart()!!
        assertEquals(listOf("B"), again.map { it.name })
        assertEquals(listOf(1), again.map { it.seat })
        assertSame(b, again[0])
        assertEquals(2, room.players)
        room.disconnected(b)
        assertNull(room.restart())
    }

    @Test
    fun reopeningEmptiesTheRoom() {
        val room = room("A", "B")
        room.start()
        room.reopen()
        assertFalse(room.started)
        assertTrue(room.members.isEmpty())
        assertNotNull(room.admit("C", new))
    }
}
