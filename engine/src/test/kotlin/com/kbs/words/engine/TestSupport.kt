package com.kbs.words.engine

import java.io.File

object TestSupport {
    private val cache = HashMap<Language, Lexicon>()

    fun assets(): File {
        val env = System.getProperty("kbs.assets") ?: System.getenv("KBS_ASSETS")
        if (env != null) return File(env)
        return listOf("../app/src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }
    }

    fun lexicon(language: Language): Lexicon = cache.getOrPut(language) {
        File(assets(), "lex/${language.code}.kbslex").inputStream().use { Lexicon.load(it) }
    }

    fun tiles(language: Language, word: String): IntArray = requireNotNull(language.encode(language.fold(word)))

    /** Pose un mot (majuscules ; minuscules = joker) sur le plateau, sans contrôle. */
    fun put(board: Board, language: Language, row: Int, col: Int, word: String, vertical: Boolean = false) {
        for ((i, ch) in word.withIndex()) {
            val letter = language.encode(ch.uppercaseChar().toString())!![0]
            val r = if (vertical) row + i else row
            val c = if (vertical) col else col + i
            board.put(r * SIZE + c, Tile.of(letter, ch.isLowerCase()))
        }
    }

    /** Placements d'un mot à partir d'une case, en sautant les lettres déjà posées. */
    fun placements(board: Board, language: Language, row: Int, col: Int, word: String, vertical: Boolean = false): List<Placement> {
        val out = ArrayList<Placement>()
        for ((i, ch) in word.withIndex()) {
            val letter = language.encode(ch.uppercaseChar().toString())!![0]
            val r = if (vertical) row + i else row
            val c = if (vertical) col else col + i
            if (board.isEmpty(r, c)) out.add(Placement(r, c, letter, ch.isLowerCase()))
        }
        return out
    }

    fun rack(language: Language, letters: String): List<Int> =
        letters.map { if (it == '?') BLANK else language.encode(it.toString())!![0] }
}
