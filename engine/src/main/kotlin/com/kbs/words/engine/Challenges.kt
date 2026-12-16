package com.kbs.words.engine

import kotlin.random.Random

enum class ChallengeType(val title: String) {
    LONG_WORD("Mot long"),
    TARGET_SCORE("Score à atteindre"),
    RARE_LETTER("Lettre difficile"),
    BEST_MOVE("Le meilleur placement"),
    BEAT_AI("Battre l'IA"),
}

/** Position de puzzle : plateau et chevalet fixes, entièrement calculés sur l'appareil. */
class Challenge(
    val id: String,
    val type: ChallengeType,
    val language: Language,
    val instruction: String,
    val board: Board,
    val rack: List<Int>,
    /** Longueur, score ou niveau d'IA selon le type. */
    val target: Int,
    val letter: Int = -1,
    /** Meilleur score possible sur la position (0 pour BEAT_AI). */
    val bestScore: Int = 0,
)

data class ChallengeVerdict(val success: Boolean, val message: String, val score: Int)

object Challenges {
    /** Trois défis par jour et par langue, identiques à chaque ouverture, sans aucun serveur. */
    fun daily(epochDay: Long, language: Language, lexicon: Lexicon): List<Challenge> {
        val rotating = listOf(ChallengeType.RARE_LETTER, ChallengeType.BEST_MOVE, ChallengeType.BEAT_AI)
        val types = listOf(ChallengeType.LONG_WORD, ChallengeType.TARGET_SCORE, rotating[Math.floorMod(epochDay, 3L).toInt()])
        return types.mapIndexed { i, type ->
            create("d$epochDay-$i-${language.code}", epochDay * 1009 + i * 31 + language.ordinal, type, language, lexicon)
        }
    }

    fun create(id: String, seed: Long, type: ChallengeType, language: Language, lexicon: Lexicon): Challenge {
        val generator = MoveGenerator(lexicon, language)
        val random = Random(seed)
        if (type == ChallengeType.BEAT_AI) {
            val level = 2 + random.nextInt(7)
            return Challenge(
                id, type, language, "Gagnez une partie contre l'IA de niveau $level (${AiLevel.of(level).title}).",
                Board(), emptyList(), level,
            )
        }
        var attempt = 0
        while (true) {
            val game = Game.create(language, listOf(PlayerState("A"), PlayerState("B")), seed + attempt * 7919L)
            val turns = 3 + random.nextInt(9)
            var turn = 0
            while (turn < turns && !game.isOver) {
                val moves = generator.allMoves(game.board, game.currentPlayer.rack)
                    .sortedByDescending { it.score }
                    .asSequence()
                    .filter { m -> Rules.check(game.board, m.placements(), language, lexicon).words.all { w -> lexicon.tier(w.letters.toIntArray()) in 1..5 } }
                    .take(5).toList()
                if (moves.isEmpty()) game.pass() else game.play(moves[random.nextInt(moves.size)].placements(), lexicon)
                turn++
            }
            attempt++
            if (game.isOver) continue
            val rack = game.currentPlayer.rack.toMutableList()
            var rare = -1
            if (type == ChallengeType.RARE_LETTER) {
                val wanted = game.bag.filter { it != BLANK && language.value(it) >= 8 }
                if (wanted.isEmpty()) continue
                rare = wanted[random.nextInt(wanted.size)]
                rack[0] = rare
            }
            val board = game.board.copy()
            val moves = generator.allMoves(board, rack)
            if (moves.isEmpty()) continue
            // La solution doit exister avec des mots raisonnablement courants.
            val common = moves.filter { m ->
                Rules.check(board, m.placements(), language, lexicon).words.all { lexicon.tier(it.letters.toIntArray()) in 1..6 }
            }
            val best = moves.maxOf { it.score }
            when (type) {
                ChallengeType.LONG_WORD -> {
                    val longest = common.maxOfOrNull { it.wordLength } ?: 0
                    if (longest < 5) continue
                    val length = minOf(longest, 5 + random.nextInt(3))
                    return Challenge(id, type, language, "Formez un mot d'au moins $length lettres.", board, rack, length, bestScore = best)
                }
                ChallengeType.TARGET_SCORE -> {
                    val top = common.maxOfOrNull { it.score } ?: 0
                    if (top < 14) continue
                    val target = (top * 7 / 10).coerceAtLeast(12)
                    return Challenge(id, type, language, "Marquez au moins $target points en un coup.", board, rack, target, bestScore = best)
                }
                ChallengeType.RARE_LETTER -> {
                    if (common.none { m -> m.tiles.any { Tile.letter(it) == rare && !Tile.isBlank(it) } }) continue
                    return Challenge(
                        id, type, language, "Jouez un mot qui utilise votre ${language.symbol(rare)}.",
                        board, rack, 0, rare, best,
                    )
                }
                else -> {
                    if (best < 16) continue
                    val target = (best * 9 + 9) / 10
                    return Challenge(
                        id, type, language, "Trouvez l'un des meilleurs placements : au moins $target points.",
                        board, rack, target, bestScore = best,
                    )
                }
            }
        }
    }

    fun evaluate(challenge: Challenge, placements: List<Placement>, lexicon: Lexicon): ChallengeVerdict {
        val check = Rules.check(challenge.board, placements, challenge.language, lexicon)
        if (!check.ok) return ChallengeVerdict(false, check.error.message, 0)
        val success = when (challenge.type) {
            ChallengeType.LONG_WORD -> check.words.any { it.letters.size >= challenge.target }
            ChallengeType.TARGET_SCORE, ChallengeType.BEST_MOVE -> check.score >= challenge.target
            ChallengeType.RARE_LETTER -> placements.any { !it.blank && it.letter == challenge.letter }
            ChallengeType.BEAT_AI -> false
        }
        val message = when {
            !success -> "Coup valide, mais l'objectif n'est pas atteint."
            check.score >= challenge.bestScore -> "Parfait : c'est le meilleur score possible !"
            else -> "Défi réussi ! Le maximum était de ${challenge.bestScore} points."
        }
        return ChallengeVerdict(success, message, check.score)
    }
}
