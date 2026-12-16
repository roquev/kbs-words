package com.kbs.words.engine

/**
 * Valeur stratégique des lettres conservées (« reliquat »), en points attendus au tour suivant.
 * Les coefficients sont ajustés par régression sur des parties jouées par le moteur contre
 * lui-même (engine/src/test/kotlin/.../tools/TrainLeaves.kt).
 */
class LeaveModel(
    private val language: Language,
    private val tile: DoubleArray,
    private val duplicate: Double,
    private val imbalance: Double,
) {
    fun value(rack: List<Int>): Double {
        if (rack.isEmpty()) return 0.0
        var total = 0.0
        var vowels = 0
        var letters = 0
        val seen = IntArray(32)
        for (t in rack) {
            total += tile[t]
            if (seen[t]++ > 0) total += duplicate
            if (t != BLANK) {
                letters++
                if (language.isVowel(t)) vowels++
            }
        }
        if (letters >= 2) total += imbalance * kotlin.math.abs(vowels - letters * 0.45)
        return total
    }

    companion object {
        fun of(language: Language): LeaveModel {
            val data = LeaveData.of(language)
            val tile = DoubleArray(32)
            for (i in 0 until language.size) tile[i] = data.letters[i]
            tile[BLANK] = data.blank
            return LeaveModel(language, tile, data.duplicate, data.imbalance)
        }
    }
}
