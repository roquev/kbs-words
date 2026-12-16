package com.kbs.words.engine

data class FoundWord(val tiles: List<Int>, val points: Int) {
    fun text(language: Language): String = tiles.joinToString("") { language.symbol(it) }
}

/** Recherche des mots réalisables avec un ensemble de lettres (jokers compris). */
object Anagram {
    fun find(
        lexicon: Lexicon,
        language: Language,
        rack: List<Int>,
        minLength: Int = 2,
        maxLength: Int = 15,
        limit: Int = 500,
    ): List<FoundWord> {
        val counts = IntArray(32)
        for (t in rack) counts[t]++
        val word = IntArray(16)
        val found = HashMap<List<Int>, Int>()

        fun walk(node: Int, depth: Int, points: Int) {
            if (node == 0 || depth >= maxLength || depth >= 15 || found.size >= 20_000) return
            var e = node
            while (true) {
                val letter = lexicon.letterOf(e)
                for (tile in intArrayOf(letter, BLANK)) {
                    if (counts[tile] == 0) continue
                    counts[tile]--
                    word[depth] = letter
                    val total = points + if (tile == BLANK) 0 else language.value(letter)
                    if (lexicon.isWordEnd(e) && depth + 1 >= minLength) {
                        val key = word.copyOf(depth + 1).toList()
                        found[key] = maxOf(found[key] ?: 0, total)
                    }
                    walk(lexicon.childOf(e), depth + 1, total)
                    counts[tile]++
                }
                if (lexicon.isLast(e)) break
                e++
            }
        }

        walk(Lexicon.ROOT, 0, 0)
        return found.entries.map { FoundWord(it.key, it.value) }
            .sortedWith(compareByDescending<FoundWord> { it.tiles.size }.thenByDescending { it.points }.thenBy { it.text(language) })
            .take(limit)
    }

    /** Tous les mots d'une longueur donnée (exercices). */
    fun allOfLength(lexicon: Lexicon, length: Int, limit: Int = 2000): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        val word = IntArray(length)
        fun walk(node: Int, depth: Int) {
            if (node == 0 || out.size >= limit) return
            var e = node
            while (true) {
                word[depth] = lexicon.letterOf(e)
                if (depth == length - 1) {
                    if (lexicon.isWordEnd(e)) out.add(word.toList())
                } else {
                    walk(lexicon.childOf(e), depth + 1)
                }
                if (lexicon.isLast(e)) break
                e++
            }
        }
        walk(Lexicon.ROOT, 0)
        return out
    }
}
