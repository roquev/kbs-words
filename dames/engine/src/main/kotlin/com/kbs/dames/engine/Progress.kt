package com.kbs.dames.engine

/** Résumé d'une partie terminée, du point de vue d'un profil. */
data class GameSummary(
    val variant: Variant,
    /** SOLO, DUEL ou TOURNAMENT. */
    val mode: String,
    val aiLevel: Int,
    val won: Boolean,
    val draw: Boolean,
    val plies: Int,
    val durationMs: Long,
    /** Plus grande prise réalisée par le profil en un coup. */
    val bestCapture: Int,
    val promotions: Int,
    /** Pièces restant sur le damier à la fin. */
    val piecesLeft: Int,
    val endedAt: Long,
) {
    /** Une partie très courte (abandon immédiat) ne compte pas pour les trophées de victoire. */
    val counts: Boolean get() = plies >= 10

    companion object {
        /** Construit le résumé du camp [side] à partir de la partie terminée. */
        fun of(game: Game, side: Side, mode: String, aiLevel: Int, durationMs: Long, endedAt: Long): GameSummary {
            var best = 0
            var promotions = 0
            game.moves.forEachIndexed { i, m ->
                if (game.positions[i].turn == side) {
                    best = maxOf(best, m.captures)
                    if (m.promotes) promotions++
                }
            }
            val r = game.result
            return GameSummary(
                game.variant, mode, aiLevel, r?.winner == side, r != null && r.winner == null, game.moves.size, durationMs,
                best, promotions, game.position.count(Side.GOLD) + game.position.count(Side.BLACK), endedAt,
            )
        }
    }
}

data class Record(val played: Int, val wins: Int, val draws: Int, val losses: Int) {
    val winRate: Int get() = if (played == 0) 0 else (wins * 100 + played / 2) / played
}

data class Stats(
    val total: Record = Record(0, 0, 0, 0),
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val averageDurationMs: Long = 0,
    val byVariant: Map<Variant, Record> = emptyMap(),
    val byLevel: Map<Int, Record> = emptyMap(),
    val bestCapture: Int = 0,
    val promotions: Int = 0,
)

enum class Trophy(val title: String, val condition: String) {
    FIRST_GAME("Première partie", "Terminer une partie."),
    FIRST_WIN("Première victoire", "Gagner une partie d'au moins dix coups."),
    FIRST_MULTI("Première prise multiple", "Prendre au moins deux pièces en un seul coup."),
    FIRST_PROMOTION("Première promotion", "Obtenir une dame."),
    STRATEGIST("Stratège", "Battre l'IA de niveau 5 ou plus."),
    TACTICIAN("Maître tacticien", "Réussir vingt défis tactiques."),
    CHAMPION("Vainqueur de tournoi", "Remporter un tournoi."),
    STREAK("Série de victoires", "Gagner cinq parties d'affilée."),
    ENDGAME("Expert des finales", "Gagner cinq parties terminées avec six pièces ou moins."),
    GRAND_MASTER("Grand Maître KBS", "Battre l'IA de niveau 9 ou plus."),
    KBS_LEGEND("Légende KBS", "Battre l'IA de niveau 10, Légende KBS."),
}

object Progress {
    private fun record(games: List<GameSummary>) = Record(
        games.size, games.count { it.won }, games.count { it.draw }, games.count { !it.won && !it.draw },
    )

    /** [games] dans l'ordre chronologique. */
    fun stats(games: List<GameSummary>): Stats {
        if (games.isEmpty()) return Stats()
        var streak = 0
        var best = 0
        for (g in games) {
            streak = if (g.won && g.counts) streak + 1 else if (g.won) streak else 0
            best = maxOf(best, streak)
        }
        return Stats(
            total = record(games),
            currentStreak = streak,
            bestStreak = best,
            averageDurationMs = games.sumOf { it.durationMs } / games.size,
            byVariant = games.groupBy { it.variant }.mapValues { record(it.value) },
            byLevel = games.filter { it.aiLevel > 0 }.groupBy { it.aiLevel }.mapValues { record(it.value) },
            bestCapture = games.maxOf { it.bestCapture },
            promotions = games.sumOf { it.promotions },
        )
    }

    fun trophies(games: List<GameSummary>, challengesSolved: Int, tournamentsWon: Int): Set<Trophy> {
        val s = stats(games)
        fun beat(level: Int) = games.any { it.won && it.counts && it.aiLevel >= level }
        return Trophy.entries.filter {
            when (it) {
                Trophy.FIRST_GAME -> games.isNotEmpty()
                Trophy.FIRST_WIN -> games.any { g -> g.won && g.counts }
                Trophy.FIRST_MULTI -> s.bestCapture >= 2
                Trophy.FIRST_PROMOTION -> s.promotions >= 1
                Trophy.STRATEGIST -> beat(5)
                Trophy.TACTICIAN -> challengesSolved >= 20
                Trophy.CHAMPION -> tournamentsWon >= 1
                Trophy.STREAK -> s.bestStreak >= 5
                Trophy.ENDGAME -> games.count { g -> g.won && g.counts && g.piecesLeft <= 6 } >= 5
                Trophy.GRAND_MASTER -> beat(9)
                Trophy.KBS_LEGEND -> beat(10)
            }
        }.toSet()
    }

    /** Rang affiché : expérience tirée des parties et des défis réellement terminés. */
    fun experience(games: List<GameSummary>, challengesSolved: Int): Int =
        games.sumOf { 10 + if (it.won && it.counts) 20 + it.aiLevel * 10 else if (it.draw) 10 else 0 } + challengesSolved * 15

    private val RANKS = listOf(
        0 to "Novice", 100 to "Pion d'or", 300 to "Tacticien", 700 to "Stratège",
        1500 to "Maître", 3000 to "Grand Maître", 6000 to "Légende",
    )

    fun rank(experience: Int): String = RANKS.last { experience >= it.first }.second

    fun nextRankAt(experience: Int): Int? = RANKS.firstOrNull { it.first > experience }?.first
}
