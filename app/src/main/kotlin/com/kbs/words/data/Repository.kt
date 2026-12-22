package com.kbs.words.data

import com.kbs.words.engine.Game
import com.kbs.words.engine.GameSummary
import com.kbs.words.engine.Leitner
import com.kbs.words.engine.Progress
import com.kbs.words.engine.RACK_SIZE
import com.kbs.words.engine.SaveCodec
import com.kbs.words.engine.Trophy
import com.kbs.words.engine.TurnType

fun RecordEntity.summary(): GameSummary = GameSummary(
    language, mode, aiLevel, score, opponentBest, won, draw,
    if (words.isEmpty()) emptyList() else words.split(","), bingos, bestMoveScore, endedAt,
)

class Repository(val database: KbsDatabase) {
    val dao: KbsDao = database.dao()

    /** Au premier lancement, un profil modifiable est créé pour que rien ne soit bloqué. */
    suspend fun profiles(): List<ProfileEntity> {
        val existing = dao.profiles()
        if (existing.isNotEmpty()) return existing
        dao.saveProfile(ProfileEntity(name = "Joueur", createdAt = System.currentTimeMillis()))
        return dao.profiles()
    }

    suspend fun deleteProfile(id: Long) {
        dao.deleteProfile(id)
        dao.deleteRecordsOf(id)
        dao.deleteWordsOf(id)
        dao.deleteTrophiesOf(id)
        dao.deleteChallengesOf(id)
    }

    suspend fun summaries(profileId: Long): List<GameSummary> = dao.records(profileId).map { it.summary() }

    /**
     * Enregistre une partie terminée pour chaque profil présent et renvoie les trophées
     * nouvellement débloqués. Une partie d'entraînement ne compte pas comme une victoire.
     */
    suspend fun recordGame(game: Game, mode: String): Pair<Long, List<Trophy>> {
        val now = System.currentTimeMillis()
        val winners = game.winners()
        val encoded = SaveCodec.encode(game)
        if (mode == "SPECTATE") {
            // Deux ordinateurs : gardée sous le profil 0, qu'aucune statistique ni aucun trophée ne lit, pour la revoir.
            val id = dao.saveRecord(
                RecordEntity(
                    profileId = 0,
                    language = game.language.code,
                    mode = mode,
                    aiLevel = game.players.maxOf { it.aiLevel },
                    score = game.players.maxOf { it.score },
                    opponentBest = game.players.minOf { it.score },
                    won = false,
                    draw = false,
                    words = "",
                    bingos = 0,
                    bestMoveScore = game.history.maxOfOrNull { it.score } ?: 0,
                    opponents = game.players.joinToString(", ") { it.name },
                    endedAt = now,
                    game = encoded,
                ),
            )
            return id to emptyList()
        }
        val unlocked = ArrayList<Trophy>()
        var firstRecord = 0L
        for ((index, player) in game.players.withIndex()) {
            if (player.isAi || player.profileId == 0L) continue
            val turns = game.history.filter { it.player == index && it.type == TurnType.PLAY }
            val others = game.players.indices.filter { it != index }
            val competitive = mode != "TRAINING" && others.isNotEmpty()
            val id = dao.saveRecord(
                RecordEntity(
                    profileId = player.profileId,
                    language = game.language.code,
                    mode = mode,
                    aiLevel = others.maxOfOrNull { game.players[it].aiLevel } ?: 0,
                    score = player.score,
                    opponentBest = others.maxOfOrNull { game.players[it].score } ?: 0,
                    won = competitive && winners == listOf(index),
                    draw = competitive && winners.size > 1 && index in winners,
                    words = turns.flatMap { it.words }.joinToString(","),
                    bingos = turns.count { it.placements.size == RACK_SIZE },
                    bestMoveScore = turns.maxOfOrNull { it.score } ?: 0,
                    opponents = others.joinToString(", ") { game.players[it].name },
                    endedAt = now,
                    game = encoded,
                ),
            )
            if (firstRecord == 0L) firstRecord = id
            unlocked.addAll(refreshTrophies(player.profileId))
        }
        return firstRecord to unlocked
    }

    suspend fun refreshTrophies(profileId: Long): List<Trophy> {
        val had = dao.trophies(profileId).map { it.trophy }.toSet()
        val now = System.currentTimeMillis()
        val fresh = Progress.trophies(summaries(profileId)).filter { it.name !in had }
        for (t in fresh) dao.addTrophy(TrophyEntity(profileId, t.name, now))
        return fresh
    }

    suspend fun learn(profileId: Long, language: String, word: String) {
        dao.addWord(WordEntity(profileId, language, word, System.currentTimeMillis()))
    }

    suspend fun review(entity: WordEntity, success: Boolean) {
        val box = Leitner.nextBox(entity.box, success)
        dao.updateWord(
            entity.copy(
                box = box,
                dueAt = Leitner.dueAt(box, System.currentTimeMillis()),
                successes = entity.successes + if (success) 1 else 0,
                attempts = entity.attempts + 1,
            ),
        )
    }
}
