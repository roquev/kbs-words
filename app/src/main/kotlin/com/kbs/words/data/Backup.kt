package com.kbs.words.data

import androidx.room.withTransaction
import java.util.zip.CRC32
import org.json.JSONArray
import org.json.JSONObject

/** Export et restauration locale de toutes les données, avec contrôle d'intégrité. */
object Backup {
    private const val FORMAT = "kbswords-backup"

    private fun crc(text: String): String {
        val c = CRC32()
        c.update(text.toByteArray(Charsets.UTF_8))
        return java.lang.Long.toHexString(c.value)
    }

    private fun <T> array(items: List<T>, map: (T) -> JSONObject): JSONArray {
        val a = JSONArray()
        for (i in items) a.put(map(i))
        return a
    }

    private fun <T> JSONObject.list(name: String, map: (JSONObject) -> T): List<T> {
        val a = getJSONArray(name)
        return (0 until a.length()).map { map(a.getJSONObject(it)) }
    }

    suspend fun export(db: KbsDatabase): String {
        val dao = db.dao()
        val data = JSONObject()
        data.put("profiles", array(dao.profiles()) {
            JSONObject().put("id", it.id).put("name", it.name).put("avatar", it.avatar)
                .put("language", it.language).put("createdAt", it.createdAt)
        })
        data.put("records", array(dao.allRecords()) {
            JSONObject().put("id", it.id).put("profileId", it.profileId).put("language", it.language)
                .put("mode", it.mode).put("aiLevel", it.aiLevel).put("score", it.score)
                .put("opponentBest", it.opponentBest).put("won", it.won).put("draw", it.draw)
                .put("words", it.words).put("bingos", it.bingos).put("bestMoveScore", it.bestMoveScore)
                .put("opponents", it.opponents).put("endedAt", it.endedAt).put("game", it.game)
        })
        data.put("saved", array(dao.savedGames()) {
            JSONObject().put("slot", it.slot).put("game", it.game).put("context", it.context)
                .put("title", it.title).put("updatedAt", it.updatedAt)
        })
        data.put("words", array(dao.allWords()) {
            JSONObject().put("profileId", it.profileId).put("language", it.language).put("word", it.word)
                .put("addedAt", it.addedAt).put("box", it.box).put("dueAt", it.dueAt)
                .put("favorite", it.favorite).put("successes", it.successes).put("attempts", it.attempts)
        })
        data.put("trophies", array(dao.allTrophies()) {
            JSONObject().put("profileId", it.profileId).put("trophy", it.trophy).put("unlockedAt", it.unlockedAt)
        })
        data.put("tournaments", array(dao.tournaments()) {
            JSONObject().put("id", it.id).put("name", it.name).put("data", it.data)
                .put("champion", it.champion).put("createdAt", it.createdAt)
        })
        data.put("searches", array(dao.allSearches()) {
            JSONObject().put("language", it.language).put("term", it.term).put("at", it.at).put("favorite", it.favorite)
        })
        data.put("challenges", array(dao.allChallenges()) {
            JSONObject().put("profileId", it.profileId).put("challengeId", it.challengeId)
                .put("type", it.type).put("score", it.score).put("at", it.at)
        })
        val payload = data.toString()
        return JSONObject().put("format", FORMAT).put("version", 1).put("checksum", crc(payload))
            .put("data", payload).toString()
    }

    /** Remplace toutes les données, seulement si le fichier est entièrement valide. */
    suspend fun restore(db: KbsDatabase, text: String): Boolean {
        return try {
            val root = JSONObject(text)
            if (root.getString("format") != FORMAT || root.getInt("version") != 1) return false
            val payload = root.getString("data")
            if (root.getString("checksum") != crc(payload)) return false
            val data = JSONObject(payload)
            // Tout est lu avant la moindre suppression.
            val profiles = data.list("profiles") {
                ProfileEntity(it.getLong("id"), it.getString("name"), it.getInt("avatar"), it.getString("language"), it.getLong("createdAt"))
            }
            val records = data.list("records") {
                RecordEntity(
                    it.getLong("id"), it.getLong("profileId"), it.getString("language"), it.getString("mode"),
                    it.getInt("aiLevel"), it.getInt("score"), it.getInt("opponentBest"), it.getBoolean("won"),
                    it.getBoolean("draw"), it.getString("words"), it.getInt("bingos"), it.getInt("bestMoveScore"),
                    it.getString("opponents"), it.getLong("endedAt"), it.getString("game"),
                )
            }
            val saved = data.list("saved") {
                SavedEntity(it.getString("slot"), it.getString("game"), it.getString("context"), it.getString("title"), it.getLong("updatedAt"))
            }
            val words = data.list("words") {
                WordEntity(
                    it.getLong("profileId"), it.getString("language"), it.getString("word"), it.getLong("addedAt"),
                    it.getInt("box"), it.getLong("dueAt"), it.getBoolean("favorite"), it.getInt("successes"), it.getInt("attempts"),
                )
            }
            val trophies = data.list("trophies") { TrophyEntity(it.getLong("profileId"), it.getString("trophy"), it.getLong("unlockedAt")) }
            val tournaments = data.list("tournaments") {
                TournamentEntity(it.getLong("id"), it.getString("name"), it.getString("data"), it.getString("champion"), it.getLong("createdAt"))
            }
            val searches = data.list("searches") {
                SearchEntity(it.getString("language"), it.getString("term"), it.getLong("at"), it.getBoolean("favorite"))
            }
            val challenges = data.list("challenges") {
                ChallengeEntity(it.getLong("profileId"), it.getString("challengeId"), it.getString("type"), it.getInt("score"), it.getLong("at"))
            }
            db.withTransaction {
                val dao = db.dao()
                dao.clearProfiles()
                dao.clearRecords()
                dao.clearSaved()
                dao.clearWords()
                dao.clearTrophies()
                dao.clearTournaments()
                dao.clearSearches()
                dao.clearChallenges()
                profiles.forEach { dao.saveProfile(it) }
                records.forEach { dao.saveRecord(it) }
                saved.forEach { dao.saveGame(it) }
                words.forEach { dao.updateWord(it) }
                trophies.forEach { dao.addTrophy(it) }
                tournaments.forEach { dao.saveTournament(it) }
                searches.forEach { dao.saveSearch(it) }
                challenges.forEach { dao.addChallenge(it) }
            }
            true
        } catch (e: org.json.JSONException) {
            false
        }
    }
}
