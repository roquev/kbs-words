package com.kbs.words.data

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
    val language: String = "fr",
    val createdAt: Long = 0,
)

/** Partie terminée, vue par un profil. */
@Entity(tableName = "records")
data class RecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val language: String,
    val mode: String,
    val aiLevel: Int,
    val score: Int,
    val opponentBest: Int,
    val won: Boolean,
    val draw: Boolean,
    /** Mots joués, séparés par des virgules. */
    val words: String,
    val bingos: Int,
    val bestMoveScore: Int,
    val opponents: String,
    val endedAt: Long,
    /** Partie finale encodée, pour la relecture. */
    val game: String,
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

@Entity(tableName = "words", primaryKeys = ["profileId", "language", "word"])
data class WordEntity(
    val profileId: Long,
    val language: String,
    val word: String,
    val addedAt: Long,
    val box: Int = 0,
    val dueAt: Long = 0,
    val favorite: Boolean = false,
    val successes: Int = 0,
    val attempts: Int = 0,
)

@Entity(tableName = "trophies", primaryKeys = ["profileId", "trophy"])
data class TrophyEntity(val profileId: Long, val trophy: String, val unlockedAt: Long)

@Entity(tableName = "tournaments")
data class TournamentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val data: String,
    val champion: String,
    val createdAt: Long,
)

@Entity(tableName = "searches", primaryKeys = ["language", "term"])
data class SearchEntity(val language: String, val term: String, val at: Long, val favorite: Boolean = false)

@Entity(tableName = "challenges", primaryKeys = ["profileId", "challengeId"])
data class ChallengeEntity(val profileId: Long, val challengeId: String, val type: String, val score: Int, val at: Long)

@Dao
interface KbsDao {
    @Query("SELECT * FROM profiles ORDER BY id")
    suspend fun profiles(): List<ProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProfile(profile: ProfileEntity): Long

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfile(id: Long)

    @Query("DELETE FROM records WHERE profileId = :id")
    suspend fun deleteRecordsOf(id: Long)

    @Query("DELETE FROM words WHERE profileId = :id")
    suspend fun deleteWordsOf(id: Long)

    @Query("DELETE FROM trophies WHERE profileId = :id")
    suspend fun deleteTrophiesOf(id: Long)

    @Query("DELETE FROM challenges WHERE profileId = :id")
    suspend fun deleteChallengesOf(id: Long)

    @Query("SELECT * FROM records WHERE profileId = :profileId ORDER BY endedAt")
    suspend fun records(profileId: Long): List<RecordEntity>

    @Query("SELECT * FROM records ORDER BY endedAt")
    suspend fun allRecords(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE id = :id")
    suspend fun record(id: Long): RecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRecord(record: RecordEntity): Long

    @Query("SELECT * FROM saved ORDER BY updatedAt DESC")
    suspend fun savedGames(): List<SavedEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveGame(saved: SavedEntity)

    @Query("DELETE FROM saved WHERE slot = :slot")
    suspend fun deleteSaved(slot: String)

    @Query("SELECT * FROM words WHERE profileId = :profileId AND language = :language ORDER BY addedAt DESC")
    suspend fun words(profileId: Long, language: String): List<WordEntity>

    @Query("SELECT * FROM words")
    suspend fun allWords(): List<WordEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addWord(word: WordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateWord(word: WordEntity)

    @Query("DELETE FROM words WHERE profileId = :profileId AND language = :language AND word = :word")
    suspend fun deleteWord(profileId: Long, language: String, word: String)

    @Query("SELECT * FROM trophies WHERE profileId = :profileId")
    suspend fun trophies(profileId: Long): List<TrophyEntity>

    @Query("SELECT * FROM trophies")
    suspend fun allTrophies(): List<TrophyEntity>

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

    @Query("SELECT * FROM searches WHERE language = :language ORDER BY favorite DESC, at DESC LIMIT 60")
    suspend fun searches(language: String): List<SearchEntity>

    @Query("SELECT * FROM searches")
    suspend fun allSearches(): List<SearchEntity>

    @Query("SELECT favorite FROM searches WHERE language = :language AND term = :term")
    suspend fun isFavorite(language: String, term: String): Boolean?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSearch(search: SearchEntity)

    @Query("SELECT * FROM challenges WHERE profileId = :profileId")
    suspend fun challengesDone(profileId: Long): List<ChallengeEntity>

    @Query("SELECT * FROM challenges")
    suspend fun allChallenges(): List<ChallengeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addChallenge(challenge: ChallengeEntity)

    @Query("DELETE FROM profiles")
    suspend fun clearProfiles()

    @Query("DELETE FROM records")
    suspend fun clearRecords()

    @Query("DELETE FROM saved")
    suspend fun clearSaved()

    @Query("DELETE FROM words")
    suspend fun clearWords()

    @Query("DELETE FROM trophies")
    suspend fun clearTrophies()

    @Query("DELETE FROM tournaments")
    suspend fun clearTournaments()

    @Query("DELETE FROM searches")
    suspend fun clearSearches()

    @Query("DELETE FROM challenges")
    suspend fun clearChallenges()
}

/** Schéma version 1. Toute évolution devra ajouter une Migration et son test. */
@Database(
    entities = [
        ProfileEntity::class, RecordEntity::class, SavedEntity::class, WordEntity::class,
        TrophyEntity::class, TournamentEntity::class, SearchEntity::class, ChallengeEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class KbsDatabase : RoomDatabase() {
    abstract fun dao(): KbsDao

    companion object {
        fun open(context: Context): KbsDatabase =
            Room.databaseBuilder(context, KbsDatabase::class.java, "kbs_words.db").build()
    }
}
