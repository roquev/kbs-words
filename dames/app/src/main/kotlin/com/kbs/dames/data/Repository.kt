package com.kbs.dames.data

import com.kbs.dames.engine.Game
import com.kbs.dames.engine.GameSummary
import com.kbs.dames.engine.Progress
import com.kbs.dames.engine.SaveCodec
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Trophy
import com.kbs.dames.engine.Variant

/** Qui jouait : utilisé pour enregistrer une partie terminée. */
data class Seats(
    val goldName: String,
    val blackName: String,
    val goldProfile: Long,
    val blackProfile: Long,
    val aiLevel: Int,
    val aiSide: Side?,
)

class Repository(val database: DamesDatabase) {
    val dao: DamesDao = database.dao()

    /** Au premier lancement, un profil modifiable est créé pour que rien ne soit bloqué. */
    suspend fun profiles(): List<ProfileEntity> {
        val existing = dao.profiles()
        if (existing.isNotEmpty()) return existing
        dao.saveProfile(ProfileEntity(name = "Joueur", createdAt = System.currentTimeMillis()))
        return dao.profiles()
    }

    suspend fun deleteProfile(id: Long) {
        dao.deleteProfile(id)
        dao.deleteTrophiesOf(id)
        dao.deleteProgressOf(id)
    }

    /** Résumés des parties d'un profil, dans l'ordre chronologique. */
    suspend fun summaries(profileId: Long): List<GameSummary> = dao.records().mapNotNull { r ->
        val side = when (profileId) {
            r.goldProfile -> Side.GOLD
            r.blackProfile -> Side.BLACK
            else -> return@mapNotNull null
        }
        val game = SaveCodec.decode(r.game) ?: return@mapNotNull null
        GameSummary.of(game, side, r.mode, r.aiLevel, r.durationMs, r.endedAt)
    }

    suspend fun solved(profileId: Long, kind: String): Set<String> =
        dao.progress().filter { it.profileId == profileId && it.kind == kind }.mapTo(HashSet()) { it.item }

    suspend fun tournamentsWon(profileId: Long): Int = dao.tournaments().count { it.championProfile == profileId }

    /** Enregistre une partie terminée et renvoie les trophées nouvellement obtenus. */
    suspend fun recordGame(game: Game, mode: String, seats: Seats, durationMs: Long): Pair<Long, List<Trophy>> {
        val result = game.result ?: return 0L to emptyList()
        val id = dao.saveRecord(
            RecordEntity(
                variant = game.variant.name,
                mode = mode,
                goldName = seats.goldName,
                blackName = seats.blackName,
                goldProfile = seats.goldProfile,
                blackProfile = seats.blackProfile,
                aiLevel = seats.aiLevel,
                winner = result.winner?.name ?: "",
                result = result.label,
                durationMs = durationMs,
                plies = game.moves.size,
                game = SaveCodec.encode(game),
                endedAt = System.currentTimeMillis(),
            ),
        )
        val unlocked = ArrayList<Trophy>()
        for (profile in setOf(seats.goldProfile, seats.blackProfile)) {
            if (profile != 0L) unlocked.addAll(refreshTrophies(profile))
        }
        return id to unlocked
    }

    suspend fun refreshTrophies(profileId: Long): List<Trophy> {
        val had = dao.trophies().filter { it.profileId == profileId }.map { it.trophy }.toSet()
        val now = System.currentTimeMillis()
        val fresh = Progress.trophies(
            summaries(profileId), solved(profileId, "CHALLENGE").size, tournamentsWon(profileId),
        ).filter { it.name !in had }
        for (t in fresh) dao.addTrophy(TrophyEntity(profileId, t.name, now))
        return fresh
    }

    companion object {
        fun variantOf(name: String): Variant = Variant.entries.firstOrNull { it.name == name } ?: Variant.INTERNATIONAL
    }
}
