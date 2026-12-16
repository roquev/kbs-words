package com.kbs.words.engine

data class TurnAnalysis(
    val turn: Int,
    val player: Int,
    val type: TurnType,
    val words: List<String>,
    val score: Int,
    val bestWords: List<String>,
    val bestScore: Int,
    val bestPlacements: List<Placement>,
    val advice: String,
) {
    val missed: Int get() = maxOf(0, bestScore - score)
}

data class PlayerAnalysis(
    val player: Int,
    val score: Int,
    val played: Int,
    /** Somme des meilleurs coups tour par tour (majorant indicatif, pas une partie optimale). */
    val possible: Int,
    val bestWord: String,
    val bestWordScore: Int,
    val longestWord: String,
    val tips: List<String>,
)

data class GameAnalysis(val turns: List<TurnAnalysis>, val players: List<PlayerAnalysis>)

object Analyzer {
    /** Rejoue la partie et compare chaque tour d'un joueur humain au meilleur coup disponible. */
    fun analyze(game: Game, lexicon: Lexicon, onProgress: (Int, Int) -> Unit = { _, _ -> }): GameAnalysis {
        val language = game.language
        val genius = Genius(lexicon, language)
        val turns = ArrayList<TurnAnalysis>()
        val board = Board()
        var bagLeft = language.tileTotal - game.players.size * RACK_SIZE
        for ((index, record) in game.history.withIndex()) {
            onProgress(index, game.history.size)
            if (!game.players[record.player].isAi) {
                val best = genius.bestMoves(board, record.rackBefore, 20).maxByOrNull { it.score }
                val bestWords = best?.let { genius.words(board, it).map { w -> w.text(language) } } ?: emptyList()
                val advice = advise(record, best, bagLeft)
                turns.add(
                    TurnAnalysis(
                        index + 1, record.player, record.type, record.words, record.score,
                        bestWords, best?.score ?: 0, best?.placements() ?: emptyList(), advice,
                    ),
                )
            }
            board.apply(record.placements)
            bagLeft = maxOf(0, bagLeft - record.placements.size)
        }
        val players = game.players.indices.map { p -> summarize(game, p, turns.filter { it.player == p }) }
        return GameAnalysis(turns, players)
    }

    private fun advise(record: TurnRecord, best: Move?, bagLeft: Int): String {
        if (best == null) {
            return if (record.type == TurnType.PASS && bagLeft >= RACK_SIZE) {
                "Aucun mot possible : un échange valait mieux qu'un tour passé."
            } else {
                "Aucun mot n'était possible."
            }
        }
        val missed = best.score - record.score
        val usedPremiums = record.placements.map { Layout.premium(it.cell) }.toSet()
        val bestPremiums = best.cells.map { Layout.premium(it) }.toSet()
        return when {
            missed <= 0 -> "Coup optimal."
            best.size == RACK_SIZE && record.placements.size < RACK_SIZE ->
                "Vos sept lettres formaient un mot : bonus de $BINGO_BONUS points manqué."
            Premium.TW in bestPremiums && Premium.TW !in usedPremiums -> "Une case mot compte triple était accessible."
            Premium.TL in bestPremiums && Premium.TL !in usedPremiums && missed >= 10 ->
                "Une lettre forte pouvait être placée sur une case lettre compte triple."
            Premium.DW in bestPremiums && Premium.DW !in usedPremiums && missed >= 8 ->
                "Une case mot compte double était à votre portée."
            record.type == TurnType.PASS -> "Un coup à ${best.score} points était possible."
            missed >= 15 -> "Cherchez les mots croisés : des lettres posées en parallèle comptent deux fois."
            else -> "Bon coup, à $missed points du maximum."
        }
    }

    private fun summarize(game: Game, player: Int, turns: List<TurnAnalysis>): PlayerAnalysis {
        val records = game.history.filter { it.player == player && it.type == TurnType.PLAY }
        val best = records.maxByOrNull { it.score }
        val longest = records.flatMap { it.words }.maxByOrNull { it.length } ?: ""
        val tips = ArrayList<String>()
        if (turns.isNotEmpty()) {
            val missedBingos = turns.count { it.bestPlacements.size == RACK_SIZE && it.missed > 0 }
            if (missedBingos > 0) tips.add("Sept lettres : $missedBingos occasion(s) manquée(s). Entraînez-vous aux anagrammes.")
            val average = turns.sumOf { it.missed } / turns.size
            if (average >= 15) {
                tips.add("Vous laissez en moyenne $average points par tour : comparez plusieurs emplacements avant de valider.")
            } else if (average <= 5) {
                tips.add("Excellente précision : moins de 6 points perdus par tour en moyenne.")
            }
            val passes = turns.count { it.type == TurnType.PASS }
            if (passes >= 2) tips.add("Préférez l'échange de lettres au tour passé quand le sac le permet.")
            val short = records.count { it.placements.size <= 2 }
            if (records.size >= 4 && short * 2 < records.size && average >= 10) {
                tips.add("Apprenez les mots de deux lettres : ils ouvrent des placements parallèles.")
            }
        }
        return PlayerAnalysis(
            player,
            game.players[player].score,
            records.sumOf { it.score },
            turns.sumOf { maxOf(it.bestScore, it.score) },
            best?.words?.firstOrNull() ?: "",
            best?.score ?: 0,
            longest,
            tips,
        )
    }
}
