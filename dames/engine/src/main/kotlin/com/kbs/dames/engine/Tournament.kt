package com.kbs.dames.engine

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
    /** Parties nulles déjà jouées (élimination directe : la rencontre se rejoue). */
    var draws: Int = 0,
    var winner: Int = -1,
    var played: Boolean = false,
) {
    val ready: Boolean get() = !played && a >= 0 && b >= 0

    /** Joueur qui a les pions or : on inverse les couleurs à chaque partie rejouée. */
    val goldPlayer: Int get() = if (draws % 2 == 0) a else b
    val blackPlayer: Int get() = if (draws % 2 == 0) b else a
}

data class Standing(val id: Int, val played: Int, val wins: Int, val draws: Int, val points: Int, val sonneborn: Int)

/**
 * Tournoi local : élimination directe (2 à 16, exemptions si besoin) ou groupes puis élimination
 * (6 à 16). Règles de départage, affichées dans l'application :
 * - groupe : points (victoire 2, nulle 1), puis nombre de victoires, confrontation directe,
 *   Sonneborn-Berger (points des adversaires battus, moitié pour les nulles), puis ordre du tirage ;
 * - élimination : une nulle se rejoue couleurs inversées ; si la troisième partie est encore nulle,
 *   le joueur qui avait le camp ne commençant pas est qualifié.
 */
class Tournament(
    val name: String,
    val variant: Variant,
    val competitors: List<Competitor>,
    val groups: List<List<Int>>,
    val matches: MutableList<TourMatch>,
) {
    val nextMatch: TourMatch? get() = matches.firstOrNull { it.ready }
    val champion: Competitor?
        get() = matches.firstOrNull { it.stage == Stage.FINAL }?.winner?.takeIf { it >= 0 }?.let(::competitor)

    fun competitor(id: Int): Competitor = competitors.first { it.id == id }

    /** Enregistre le résultat d'une partie ; [winner] = -1 pour une nulle. */
    fun record(matchId: Int, winner: Int): Boolean {
        val m = matches.firstOrNull { it.id == matchId } ?: return false
        if (!m.ready || (winner != -1 && winner != m.a && winner != m.b)) return false
        if (winner >= 0) {
            m.winner = winner
            m.played = true
        } else if (m.stage == Stage.GROUP) {
            m.draws++
            m.played = true
        } else if (m.draws >= 2) {
            // Troisième nulle : le camp qui ne commençait pas est qualifié.
            val second = if (variant.first == Side.GOLD) m.blackPlayer else m.goldPlayer
            m.draws++
            m.winner = second
            m.played = true
        } else {
            m.draws++
        }
        advance()
        return true
    }

    fun standings(group: Int): List<Standing> {
        val members = groups[group]
        val games = matches.filter { it.stage == Stage.GROUP && it.slot == group && it.played }
        fun of(id: Int) = games.filter { it.a == id || it.b == id }
        val points = members.associateWith { id -> of(id).sumOf { if (it.winner == id) 2 else if (it.winner < 0) 1 else 0 as Int } }
        val table = members.map { id ->
            val mine = of(id)
            val wins = mine.count { it.winner == id }
            val draws = mine.count { it.winner < 0 }
            val sb = mine.sumOf { m ->
                val other = if (m.a == id) m.b else m.a
                when {
                    m.winner == id -> 2 * points.getValue(other)
                    m.winner < 0 -> points.getValue(other)
                    else -> 0
                }
            }
            Standing(id, mine.size, wins, draws, points.getValue(id), sb)
        }
        return table.sortedWith { x, y ->
            var c = y.points - x.points
            if (c == 0) c = y.wins - x.wins
            if (c == 0) {
                val direct = games.firstOrNull { (it.a == x.id && it.b == y.id) || (it.a == y.id && it.b == x.id) }
                if (direct != null && direct.winner >= 0) c = if (direct.winner == x.id) -1 else 1
            }
            if (c == 0) c = y.sonneborn - x.sonneborn
            if (c == 0) c = members.indexOf(x.id) - members.indexOf(y.id)
            c
        }
    }

    private fun knockoutRounds(): List<List<TourMatch>> =
        matches.filter { it.stage != Stage.GROUP }.groupBy { it.stage }
            .toSortedMap().values.map { round -> round.sortedBy { it.slot } }

    private fun advance() {
        val rounds = knockoutRounds()
        if (rounds.isEmpty()) return
        if (groups.isNotEmpty() && matches.filter { it.stage == Stage.GROUP }.all { it.played }) {
            val first = rounds[0]
            if (first.all { it.a < 0 && it.b < 0 }) {
                val top = groups.indices.map { standings(it).take(2).map(Standing::id) }
                // A1-B2, C1-D2, puis B1-A2, D1-C2.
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
                if (!m.played || m.winner < 0) continue
                val next = rounds[r + 1].first { it.slot == m.slot / 2 }
                if (m.slot % 2 == 0) next.a = m.winner else next.b = m.winner
            }
        }
    }

    fun encode(): String {
        val out = StringBuilder("KBSDT1\nT\t${variant.name}\t${SaveCodec.clean(name)}")
        for (c in competitors) out.append("\nP\t${c.id}\t${c.profileId}\t${c.aiLevel}\t${SaveCodec.clean(c.name)}")
        for (g in groups) out.append("\nG\t${g.joinToString(",")}")
        for (m in matches) out.append("\nM\t${m.id}\t${m.stage.name}\t${m.slot}\t${m.a}\t${m.b}\t${m.draws}\t${m.winner}\t${m.played}")
        return SaveCodec.seal(out.toString())
    }

    companion object {
        fun decode(text: String): Tournament? = try {
            val lines = SaveCodec.open(text)
            if (lines == null || lines.firstOrNull() != "KBSDT1") {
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
                Tournament(head[2], Variant.valueOf(head[1]), competitors, groups, matches)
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

        fun knockout(name: String, variant: Variant, players: List<Competitor>, seed: Long): Tournament {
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
            for (m in firstRound.filter { it.b < 0 }) {
                val following = matches.first { it.stage == stageFor(size / 4) && it.slot == m.slot / 2 }
                if (m.slot % 2 == 0) following.a = m.a else following.b = m.a
                matches.remove(m)
            }
            return Tournament(name, variant, players, emptyList(), matches)
        }

        fun withGroups(name: String, variant: Variant, players: List<Competitor>, seed: Long): Tournament {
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
            return Tournament(name, variant, players, groups, matches)
        }
    }
}
