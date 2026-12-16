package com.kbs.words.engine

import kotlin.random.Random

data class Competitor(val id: Int, val name: String, val profileId: Long = 0, val aiLevel: Int = 0)

enum class Stage(val label: String) {
    GROUP("Phase de groupes"),
    LAST16("Huitièmes de finale"),
    QUARTER("Quarts de finale"),
    SEMI("Demi-finales"),
    FINAL("Finale"),
}

data class TourMatch(
    val id: Int,
    val stage: Stage,
    /** Groupe (phase de groupes) ou position dans le tour (élimination directe). */
    val slot: Int,
    var a: Int = -1,
    var b: Int = -1,
    var scoreA: Int = 0,
    var scoreB: Int = 0,
    var played: Boolean = false,
) {
    val ready: Boolean get() = !played && a >= 0 && b >= 0
    val winner: Int get() = if (!played || scoreA == scoreB) -1 else if (scoreA > scoreB) a else b
}

data class Standing(val id: Int, val played: Int, val wins: Int, val draws: Int, val points: Int, val spread: Int, val scored: Int)

/**
 * Championnat local : élimination directe (2 à 16 participants, exemptions si besoin) ou groupes
 * puis élimination directe (6 à 16). Départage d'un groupe : points (victoire 2, nul 1), écart de
 * score, total marqué, confrontation directe, puis ordre du tirage. Un nul en élimination se rejoue.
 */
class Tournament(
    val name: String,
    val language: Language,
    val competitors: List<Competitor>,
    val groups: List<List<Int>>,
    val matches: MutableList<TourMatch>,
) {
    val nextMatch: TourMatch? get() = matches.firstOrNull { it.ready }
    val champion: Competitor?
        get() = matches.firstOrNull { it.stage == Stage.FINAL }?.winner?.takeIf { it >= 0 }?.let(::competitor)

    fun competitor(id: Int): Competitor = competitors.first { it.id == id }

    /** Enregistre un résultat ; faux si le match n'est pas jouable ou si un nul doit être rejoué. */
    fun record(matchId: Int, scoreA: Int, scoreB: Int): Boolean {
        val m = matches.firstOrNull { it.id == matchId } ?: return false
        if (!m.ready) return false
        if (m.stage != Stage.GROUP && scoreA == scoreB) return false
        m.scoreA = scoreA
        m.scoreB = scoreB
        m.played = true
        advance()
        return true
    }

    fun standings(group: Int): List<Standing> {
        val members = groups[group]
        val games = matches.filter { it.stage == Stage.GROUP && it.slot == group && it.played }
        val table = members.map { id ->
            var played = 0
            var wins = 0
            var draws = 0
            var spread = 0
            var scored = 0
            for (m in games) {
                if (m.a != id && m.b != id) continue
                val mine = if (m.a == id) m.scoreA else m.scoreB
                val other = if (m.a == id) m.scoreB else m.scoreA
                played++
                if (mine > other) wins++
                if (mine == other) draws++
                spread += mine - other
                scored += mine
            }
            Standing(id, played, wins, draws, wins * 2 + draws, spread, scored)
        }
        return table.sortedWith { x, y ->
            var c = y.points - x.points
            if (c == 0) c = y.spread - x.spread
            if (c == 0) c = y.scored - x.scored
            if (c == 0) {
                val direct = games.firstOrNull { (it.a == x.id && it.b == y.id) || (it.a == y.id && it.b == x.id) }
                if (direct != null && direct.winner >= 0) c = if (direct.winner == x.id) -1 else 1
            }
            if (c == 0) c = members.indexOf(x.id) - members.indexOf(y.id)
            c
        }
    }

    private fun knockout(): List<List<TourMatch>> =
        matches.filter { it.stage != Stage.GROUP }.groupBy { it.stage }
            .toSortedMap().values.map { round -> round.sortedBy { it.slot } }

    private fun advance() {
        val rounds = knockout()
        if (rounds.isEmpty()) return
        if (groups.isNotEmpty() && matches.filter { it.stage == Stage.GROUP }.all { it.played }) {
            val first = rounds[0]
            if (first.all { it.a < 0 && it.b < 0 }) {
                val top = groups.indices.map { standings(it).take(2).map(Standing::id) }
                // A1-B2, C1-D2, puis B1-A2, D1-C2 : deux joueurs d'un groupe ne se retrouvent qu'en finale.
                val pairs = ArrayList<Pair<Int, Int>>()
                for (g in top.indices step 2) pairs.add(top[g][0] to top[g + 1][1])
                for (g in top.indices step 2) pairs.add(top[g + 1][0] to top[g][1])
                for ((i, pair) in pairs.withIndex()) {
                    first[i].a = pair.first
                    first[i].b = pair.second
                }
            }
        }
        for (r in 0 until rounds.size - 1) {
            for (m in rounds[r]) {
                val w = m.winner
                if (w < 0) continue
                val next = rounds[r + 1].first { it.slot == m.slot / 2 }
                if (m.slot % 2 == 0) next.a = w else next.b = w
            }
        }
    }

    fun encode(): String {
        val out = StringBuilder("KBST1\nT\t${language.code}\t${SaveCodec.clean(name)}")
        for (c in competitors) out.append("\nP\t${c.id}\t${c.profileId}\t${c.aiLevel}\t${SaveCodec.clean(c.name)}")
        for (g in groups) out.append("\nG\t${g.joinToString(",")}")
        for (m in matches) {
            out.append("\nM\t${m.id}\t${m.stage.name}\t${m.slot}\t${m.a}\t${m.b}\t${m.scoreA}\t${m.scoreB}\t${m.played}")
        }
        return SaveCodec.seal(out.toString())
    }

    companion object {
        fun decode(text: String): Tournament? = try {
            val lines = SaveCodec.open(text)
            if (lines == null || lines.firstOrNull() != "KBST1") {
                null
            } else {
                val head = lines[1].split("\t")
                val competitors = ArrayList<Competitor>()
                val groups = ArrayList<List<Int>>()
                val matches = ArrayList<TourMatch>()
                for (line in lines.drop(2)) {
                    val f = line.split("\t")
                    when (f[0]) {
                        "P" -> competitors.add(Competitor(f[1].toInt(), f[4], f[2].toLong(), f[3].toInt()))
                        "G" -> groups.add(f[1].split(",").map(String::toInt))
                        "M" -> matches.add(
                            TourMatch(
                                f[1].toInt(), Stage.valueOf(f[2]), f[3].toInt(), f[4].toInt(), f[5].toInt(),
                                f[6].toInt(), f[7].toInt(), f[8].toBoolean(),
                            ),
                        )
                    }
                }
                Tournament(head[2], Language.of(head[1]), competitors, groups, matches)
            }
        } catch (e: RuntimeException) {
            null
        }

        private fun stageFor(matchesInRound: Int): Stage = when (matchesInRound) {
            1 -> Stage.FINAL
            2 -> Stage.SEMI
            4 -> Stage.QUARTER
            else -> Stage.LAST16
        }

        fun knockout(name: String, language: Language, players: List<Competitor>, seed: Long): Tournament {
            require(players.size in 2..16) { "De 2 à 16 participants" }
            val order = players.map { it.id }.shuffled(Random(seed))
            var size = 2
            while (size < order.size) size *= 2
            val byes = size - order.size
            val matches = ArrayList<TourMatch>()
            var id = 0
            var count = size / 2
            val firstRound = ArrayList<TourMatch>()
            var next = 0
            for (slot in 0 until count) {
                val m = TourMatch(id++, stageFor(count), slot)
                m.a = order[next++]
                if (slot >= byes) m.b = order[next++]
                firstRound.add(m)
            }
            matches.addAll(firstRound)
            count /= 2
            while (count >= 1) {
                for (slot in 0 until count) matches.add(TourMatch(id++, stageFor(count), slot))
                count /= 2
            }
            // Les exemptés passent directement au tour suivant.
            val rounds = matches.groupBy { it.stage }
            for (m in firstRound.filter { it.b < 0 }) {
                val following = rounds.getValue(stageFor(size / 4)).first { it.slot == m.slot / 2 }
                if (m.slot % 2 == 0) following.a = m.a else following.b = m.a
                matches.remove(m)
            }
            return Tournament(name, language, players, emptyList(), matches)
        }

        fun withGroups(name: String, language: Language, players: List<Competitor>, seed: Long): Tournament {
            require(players.size in 6..16) { "De 6 à 16 participants pour des groupes" }
            val groupCount = if (players.size >= 12) 4 else 2
            val order = players.map { it.id }.shuffled(Random(seed))
            val groups = List(groupCount) { g -> order.filterIndexed { i, _ -> i % groupCount == g } }
            val matches = ArrayList<TourMatch>()
            var id = 0
            for ((g, members) in groups.withIndex()) {
                for (i in members.indices) for (j in i + 1 until members.size) {
                    matches.add(TourMatch(id++, Stage.GROUP, g, members[i], members[j]))
                }
            }
            var count = groupCount
            while (count >= 1) {
                for (slot in 0 until count) matches.add(TourMatch(id++, stageFor(count), slot))
                count /= 2
            }
            return Tournament(name, language, players, groups, matches)
        }
    }
}
