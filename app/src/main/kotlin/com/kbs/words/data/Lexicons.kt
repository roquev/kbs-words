package com.kbs.words.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.kbs.words.engine.Language
import com.kbs.words.engine.Lexicon
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Graphes de mots embarqués, chargés à la demande puis gardés en mémoire. */
class Lexicons(private val context: Context) {
    private val cache = ConcurrentHashMap<Language, Lexicon>()
    private val mutex = Mutex()

    @Volatile
    private var myWords: Set<String> = emptySet()

    suspend fun get(language: Language): Lexicon = mutex.withLock {
        cache[language] ?: withContext(Dispatchers.IO) {
            context.assets.open("lex/${language.code}.kbslex").use { Lexicon.load(it) }
        }.also {
            cache[language] = it
            it.extra = extraFor(language)
        }
    }

    /** [words] : « langue:CLÉ », tels que gardés dans les réglages. */
    fun setMyWords(words: Set<String>) {
        myWords = words
        for ((language, lexicon) in cache) lexicon.extra = extraFor(language)
    }

    private fun extraFor(language: Language): Set<String> = myWords
        .filter { it.startsWith("${language.code}:") }
        .mapNotNull { language.encode(it.substringAfter(':')) }
        .map { Lexicon.extraKey(it) }
        .toSet()
}

data class DictionaryEntry(
    val form: String,
    val lemma: String,
    val lemmaId: Long,
    val pos: String?,
    val definition: String?,
    val synonyms: String?,
    val example: String?,
)

/**
 * Dictionnaire consultable (SQLite embarqué, décompressé au premier usage).
 * Les informations absentes des sources restent absentes : rien n'est inventé.
 */
class Dictionaries(private val context: Context) {
    private val open = HashMap<Language, SQLiteDatabase>()
    private val mutex = Mutex()

    /** À incrémenter quand les fichiers .dbz changent. */
    private val version = 2

    private suspend fun database(language: Language): SQLiteDatabase = mutex.withLock {
        open[language] ?: withContext(Dispatchers.IO) {
            val target = File(context.noBackupFilesDir, "dico_${language.code}_v$version.db")
            if (!target.exists()) {
                // les dictionnaires des versions précédentes libèrent leur place
                for (old in 1 until version) File(context.noBackupFilesDir, "dico_${language.code}_v$old.db").delete()
                val temp = File(target.path + ".tmp")
                GZIPInputStream(context.assets.open("dico/${language.code}.dbz")).use { input ->
                    temp.outputStream().use { input.copyTo(it, 64 * 1024) }
                }
                check(temp.renameTo(target)) { "Impossible d'installer le dictionnaire" }
            }
            SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY)
        }.also { open[language] = it }
    }

    private suspend fun query(language: Language, where: String, argument: String, limit: Int): List<DictionaryEntry> {
        val db = database(language)
        return withContext(Dispatchers.IO) {
            val out = ArrayList<DictionaryEntry>()
            db.rawQuery(
                "SELECT COALESCE(NULLIF(f.f, ''), lower(f.k)), l.w, l.id, l.pos, l.def, l.syn, l.ex " +
                    "FROM forms f JOIN lemmas l ON l.id = f.l " +
                    "WHERE $where = ? LIMIT $limit",
                arrayOf(argument),
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        DictionaryEntry(
                            c.getString(0), c.getString(1), c.getLong(2),
                            c.getString(3), c.getString(4), c.getString(5), c.getString(6),
                        ),
                    )
                }
            }
            out
        }
    }

    /** [key] : lettres du plateau (majuscules sans accents). */
    suspend fun lookup(language: Language, key: String): List<DictionaryEntry> =
        query(language, "f.k", key, 12)

    /** Toutes les formes d'un même mot (pluriels, conjugaisons, variantes). */
    suspend fun family(language: Language, lemmaId: Long): List<String> =
        query(language, "f.l", lemmaId.toString(), 300).map { it.form }.distinct().sorted()

    /** Indice pour les révisions : définition si elle existe, sinon synonymes. */
    suspend fun clue(language: Language, key: String): String {
        val entries = lookup(language, key)
        val definition = entries.firstNotNullOfOrNull { it.definition }?.lineSequence()?.firstOrNull()
        if (definition != null) return definition
        val synonyms = entries.firstNotNullOfOrNull { it.synonyms } ?: return ""
        return "Synonymes : " + synonyms.split(", ").take(4).joinToString(", ")
    }
}
