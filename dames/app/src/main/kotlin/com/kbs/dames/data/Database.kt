package com.kbs.dames.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val avatar: Int = 0,
    /** Camp préféré : GOLD ou BLACK. */
    val side: String = "GOLD",
    val variant: String = "INTERNATIONAL",
    val createdAt: Long = 0,
)

/** Partie terminée. Les statistiques sont recalculées à partir de ces lignes. */
@Entity(tableName = "records")
data class RecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val variant: String,
    /** SOLO, DUEL ou TOURNAMENT. */
    val mode: String,
    val goldName: String,
    val blackName: String,
    val goldProfile: Long,
    val blackProfile: Long,
    val aiLevel: Int,
    /** GOLD, BLACK ou vide pour une nulle. */
    val winner: String,
    val result: String,
    val durationMs: Long,
    val plies: Int,
    val game: String,
    val endedAt: Long,
    val favorite: Boolean = false,
)

/** Partie en cours (sauvegarde automatique). */
@Entity(tableName = "saved")
data class SavedEntity(
    @PrimaryKey val slot: String,
    val game: String,
    val context: String,
    val title: String,
    val updatedAt: Long,
)

@Entity(tableName = "trophies", primaryKeys = ["profileId", "trophy"])
data class TrophyEntity(val profileId: Long, val trophy: String, val unlockedAt: Long)

@Entity(tableName = "tournaments")
data class TournamentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val data: String,
    val champion: String,
    val championProfile: Long = 0,
    val createdAt: Long,
)

/** Défi résolu (kind = CHALLENGE) ou leçon terminée (kind = LESSON). */
@Entity(tableName = "progress", primaryKeys = ["profileId", "kind", "item"])
data class ProgressEntity(val profileId: Long, val kind: String, val item: String, val at: Long)

@Dao
interface DamesDao {
    @Query("SELECT * FROM profiles ORDER BY id")
    suspend fun profiles(): List<ProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProfile(profile: ProfileEntity): Long

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfile(id: Long)

    @Query("DELETE FROM trophies WHERE profileId = :id")
    suspend fun deleteTrophiesOf(id: Long)

    @Query("DELETE FROM progress WHERE profileId = :id")
    suspend fun deleteProgressOf(id: Long)

    @Query("SELECT * FROM records ORDER BY endedAt")
    suspend fun records(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE id = :id")
    suspend fun record(id: Long): RecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRecord(record: RecordEntity): Long

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun deleteRecord(id: Long)

    @Query("SELECT * FROM saved ORDER BY updatedAt DESC")
    suspend fun savedGames(): List<SavedEntity>

    @Query("SELECT * FROM saved WHERE slot = :slot")
    suspend fun savedGame(slot: String): SavedEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveGame(saved: SavedEntity)

    @Query("DELETE FROM saved WHERE slot = :slot")
    suspend fun deleteSaved(slot: String)

    @Query("SELECT * FROM trophies")
    suspend fun trophies(): List<TrophyEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrophy(trophy: TrophyEntity)

    @Query("SELECT * FROM tournaments ORDER BY createdAt DESC")
    suspend fun tournaments(): List<TournamentEntity>

    @Query("SELECT * FROM tournaments WHERE id = :id")
    suspend fun tournament(id: Long): TournamentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTournament(tournament: TournamentEntity): Long

    @Query("DELETE FROM tournaments WHERE id = :id")
    suspend fun deleteTournament(id: Long)

    @Query("SELECT * FROM progress")
    suspend fun progress(): List<ProgressEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addProgress(progress: ProgressEntity)

    @Query("DELETE FROM profiles")
    suspend fun clearProfiles()

    @Query("DELETE FROM records")
    suspend fun clearRecords()

    @Query("DELETE FROM saved")
    suspend fun clearSaved()

    @Query("DELETE FROM trophies")
    suspend fun clearTrophies()

    @Query("DELETE FROM tournaments")
    suspend fun clearTournaments()

    @Query("DELETE FROM progress")
    suspend fun clearProgress()
}

/** Schéma version 1. Toute évolution devra ajouter une Migration et son test. */
@Database(
    entities = [
        ProfileEntity::class, RecordEntity::class, SavedEntity::class,
        TrophyEntity::class, TournamentEntity::class, ProgressEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DamesDatabase : RoomDatabase() {
    abstract fun dao(): DamesDao

    companion object {
        fun open(context: Context): DamesDatabase =
            Room.databaseBuilder(context, DamesDatabase::class.java, "kbs_dames.db").build()
    }
}
