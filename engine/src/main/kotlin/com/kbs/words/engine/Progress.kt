package com.kbs.words.engine

import kotlin.math.sqrt
import kotlin.random.Random

/** Résultat d'une partie terminée, du point de vue d'un profil. */
data class GameSummary(
    val language: String,
    /** SOLO, DUEL, MULTI, TRAINING, TOURNAMENT, CHALLENGE. */
    val mode: String,
    val aiLevel: Int,
    val score: Int,
    val opponentBest: Int,
    val won: Boolean,
    val draw: Boolean,
    val words: List<String>,
    val bingos: Int,
    val bestMoveScore: Int,
    val endedAt: Long,
)

data class Stats(
    val played: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val winRate: Int = 0,
    val averageScore: Int = 0,
    val bestScore: Int = 0,
    val longestWord: String = "",
    val bingos: Int = 0,
    val wordsPlayed: Int = 0,
    val distinctWords: Int = 0,
    val bestMoveScore: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val playedByLanguage: Map<String, Int> = emptyMap(),
    val winsByLanguage: Map<String, Int> = emptyMap(),
)

enum class Trophy(val title: String, val condition: String) {
    FIRST_WORD("Premier mot", "Jouer un premier mot."),
    FIRST_WIN("Première victoire", "Gagner une partie contre un adversaire."),
    STREAK("Série de victoires", "Gagner cinq parties d'affilée."),
    STRATEGIST("Stratège", "Battre l'IA de niveau 5 ou plus."),
    LETTER_MASTER("Maître des lettres", "Obtenir cinq fois le bonus des sept lettres."),
    VOCABULARY_KING("Roi du vocabulaire", "Jouer 300 mots différents."),
    POLYGLOT("Expert multilingue", "Gagner en français, en anglais et en espagnol."),
    GRAND_MASTER("Grand Maître", "Battre l'IA de niveau 9 ou plus."),
    KBS_LEGEND("Légende KBS", "Battre l'IA de niveau 10, Légende."),
}

object Progress {
    /** [games] dans l'ordre chronologique. */
    fun stats(games: List<GameSummary>): Stats {
        if (games.isEmpty()) return Stats()
        var streak = 0
        var bestStreak = 0
        for (g in games) {
            streak = if (g.won) streak + 1 else 0
            bestStreak = maxOf(bestStreak, streak)
        }
        val wins = games.count { it.won }
        val draws = games.count { it.draw }
        val words = games.flatMap { g -> g.words.map { "${g.language}:$it" } }
        return Stats(
            played = games.size,
            wins = wins,
            losses = games.size - wins - draws,
            draws = draws,
            winRate = (wins * 100 + games.size / 2) / games.size,
            averageScore = games.sumOf { it.score } / games.size,
            bestScore = games.maxOf { it.score },
            longestWord = words.maxByOrNull { it.length }?.substringAfter(':') ?: "",
            bingos = games.sumOf { it.bingos },
            wordsPlayed = words.size,
            distinctWords = words.toSet().size,
            bestMoveScore = games.maxOf { it.bestMoveScore },
            currentStreak = streak,
            bestStreak = bestStreak,
            playedByLanguage = games.groupingBy { it.language }.eachCount(),
            winsByLanguage = games.filter { it.won }.groupingBy { it.language }.eachCount(),
        )
    }

    fun trophies(games: List<GameSummary>): Set<Trophy> {
        val s = stats(games)
        fun beat(level: Int) = games.any { it.won && it.aiLevel >= level }
        return Trophy.entries.filter {
            when (it) {
                Trophy.FIRST_WORD -> s.wordsPlayed >= 1
                Trophy.FIRST_WIN -> s.wins >= 1
                Trophy.STREAK -> s.bestStreak >= 5
                Trophy.STRATEGIST -> beat(5)
                Trophy.LETTER_MASTER -> s.bingos >= 5
                Trophy.VOCABULARY_KING -> s.distinctWords >= 300
                Trophy.POLYGLOT -> listOf("fr", "en", "es").all { l -> (s.winsByLanguage[l] ?: 0) > 0 }
                Trophy.GRAND_MASTER -> beat(9)
                Trophy.KBS_LEGEND -> beat(10)
            }
        }.toSet()
    }

    /** Expérience : points marqués, plus une prime de victoire selon la difficulté. */
    fun experience(games: List<GameSummary>): Int =
        games.sumOf { maxOf(0, it.score) / 4 + 10 + if (it.won) 30 + it.aiLevel * 10 else 0 }

    fun level(experience: Int): Int = sqrt(experience / 100.0).toInt() + 1

    fun experienceFor(level: Int): Int = (level - 1) * (level - 1) * 100
}

/** Révision espacée de la Mémoire des mots (boîtes de Leitner). */
object Leitner {
    private val DAYS = intArrayOf(0, 1, 3, 7, 14, 30)
    const val MAX_BOX = 5

    fun nextBox(box: Int, success: Boolean): Int = if (success) minOf(MAX_BOX, box + 1) else 0

    fun dueAt(box: Int, now: Long): Long = now + DAYS[box.coerceIn(0, MAX_BOX)] * 86_400_000L
}

data class QuizQuestion(val prompt: String, val choices: List<String>, val answer: Int)

object Quiz {
    /** Questions « à quel mot correspond cet indice ? » à partir de couples (mot, indice). */
    fun fromClues(items: List<Pair<String, String>>, count: Int, random: Random = Random.Default): List<QuizQuestion> {
        val usable = items.filter { it.second.isNotBlank() }.distinctBy { it.first }
        if (usable.size < 4) return emptyList()
        return usable.shuffled(random).take(count).map { (word, clue) ->
            val others = usable.filter { it.first != word }.shuffled(random).take(3).map { it.first }
            val choices = (others + word).shuffled(random)
            QuizQuestion(clue, choices, choices.indexOf(word))
        }
    }

    /** « Lequel de ces groupes de deux lettres est un mot ? » */
    fun twoLetterWords(lexicon: Lexicon, language: Language, count: Int, random: Random = Random.Default): List<QuizQuestion> {
        val words = Anagram.allOfLength(lexicon, 2)
        val valid = words.map { language.decode(it.toIntArray()) }.toSet()
        val letters = (0 until language.size).filter { language.counts[it] > 0 }
        return words.shuffled(random).take(count).map { w ->
            val answer = language.decode(w.toIntArray())
            val wrong = LinkedHashSet<String>()
            while (wrong.size < 3) {
                val fake = language.symbol(letters[random.nextInt(letters.size)]) + language.symbol(letters[random.nextInt(letters.size)])
                if (fake !in valid) wrong.add(fake)
            }
            val choices = (wrong + answer).shuffled(random)
            QuizQuestion("Lequel est un mot valable ?", choices, choices.indexOf(answer))
        }
    }
}
