package com.kbs.dames.data

import androidx.room.withTransaction
import java.util.zip.CRC32
import org.json.JSONArray
import org.json.JSONObject

/** Export et restauration locale de toutes les données, avec contrôle d'intégrité. */
object Backup {
    private const val FORMAT = "kbsdames-backup"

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

    suspend fun export(db: DamesDatabase): String {
        val dao = db.dao()
        val data = JSONObject()
        data.put("profiles", array(dao.profiles()) {
            JSONObject().put("id", it.id).put("name", it.name).put("avatar", it.avatar)
                .put("side", it.side).put("variant", it.variant).put("createdAt", it.createdAt)
        })
        data.put("records", array(dao.records()) {
            JSONObject().put("id", it.id).put("variant", it.variant).put("mode", it.mode)
                .put("goldName", it.goldName).put("blackName", it.blackName)
                .put("goldProfile", it.goldProfile).put("blackProfile", it.blackProfile)
                .put("aiLevel", it.aiLevel).put("winner", it.winner).put("result", it.result)
                .put("durationMs", it.durationMs).put("plies", it.plies).put("game", it.game)
                .put("endedAt", it.endedAt).put("favorite", it.favorite)
        })
        data.put("saved", array(dao.savedGames()) {
            JSONObject().put("slot", it.slot).put("game", it.game).put("context", it.context)
                .put("title", it.title).put("updatedAt", it.updatedAt)
        })
        data.put("trophies", array(dao.trophies()) {
            JSONObject().put("profileId", it.profileId).put("trophy", it.trophy).put("unlockedAt", it.unlockedAt)
        })
        data.put("tournaments", array(dao.tournaments()) {
            JSONObject().put("id", it.id).put("name", it.name).put("data", it.data)
                .put("champion", it.champion).put("championProfile", it.championProfile).put("createdAt", it.createdAt)
        })
        data.put("progress", array(dao.progress()) {
            JSONObject().put("profileId", it.profileId).put("kind", it.kind).put("item", it.item).put("at", it.at)
        })
        val payload = data.toString()
        return JSONObject().put("format", FORMAT).put("version", 1).put("checksum", crc(payload))
            .put("data", payload).toString()
    }

    /** Remplace toutes les données, seulement si le fichier est entièrement valide. */
    suspend fun restore(db: DamesDatabase, text: String): Boolean {
        return try {
            val root = JSONObject(text)
            if (root.getString("format") != FORMAT || root.getInt("version") != 1) return false
            val payload = root.getString("data")
            if (root.getString("checksum") != crc(payload)) return false
            val data = JSONObject(payload)
            // Tout est lu avant la moindre suppression.
            val profiles = data.list("profiles") {
                ProfileEntity(it.getLong("id"), it.getString("name"), it.getInt("avatar"), it.getString("side"), it.getString("variant"), it.getLong("createdAt"))
            }
            val records = data.list("records") {
                RecordEntity(
                    it.getLong("id"), it.getString("variant"), it.getString("mode"), it.getString("goldName"),
                    it.getString("blackName"), it.getLong("goldProfile"), it.getLong("blackProfile"), it.getInt("aiLevel"),
                    it.getString("winner"), it.getString("result"), it.getLong("durationMs"), it.getInt("plies"),
                    it.getString("game"), it.getLong("endedAt"), it.getBoolean("favorite"),
                )
            }
            val saved = data.list("saved") {
                SavedEntity(it.getString("slot"), it.getString("game"), it.getString("context"), it.getString("title"), it.getLong("updatedAt"))
            }
            val trophies = data.list("trophies") { TrophyEntity(it.getLong("profileId"), it.getString("trophy"), it.getLong("unlockedAt")) }
            val tournaments = data.list("tournaments") {
                TournamentEntity(
                    it.getLong("id"), it.getString("name"), it.getString("data"), it.getString("champion"),
                    it.getLong("championProfile"), it.getLong("createdAt"),
                )
            }
            val progress = data.list("progress") {
                ProgressEntity(it.getLong("profileId"), it.getString("kind"), it.getString("item"), it.getLong("at"))
            }
            db.withTransaction {
                val dao = db.dao()
                dao.clearProfiles()
                dao.clearRecords()
                dao.clearSaved()
                dao.clearTrophies()
                dao.clearTournaments()
                dao.clearProgress()
                profiles.forEach { dao.saveProfile(it) }
                records.forEach { dao.saveRecord(it) }
                saved.forEach { dao.saveGame(it) }
                trophies.forEach { dao.addTrophy(it) }
                tournaments.forEach { dao.saveTournament(it) }
                progress.forEach { dao.addProgress(it) }
            }
            true
        } catch (e: org.json.JSONException) {
            false
        }
    }
}
