package com.kbs.words.engine

/**
 * Valeurs apprises par auto-jeu (tools/TrainLeaves.kt, 2 500 parties par itération et par langue,
 * 3 itérations ; échantillons de la dernière itération : FR 41510, EN 44678, ES 40125).
 * Ordre : celui de Language.symbols, puis joker, doublon, déséquilibre voyelles/consonnes.
 */
class LeaveData(val letters: DoubleArray, val blank: Double, val duplicate: Double, val imbalance: Double) {
    companion object {
        fun of(language: Language): LeaveData = when (language) {
            Language.FR -> LeaveData(
                doubleArrayOf(1.72, -4.03, 0.16, -3.32, 2.68, -3.06, -5.54, -4.43, 0.55, -3.77, -1.31, -2.51, -3.95, -0.71, -2.37, -2.18, -7.64, 1.30, 2.99, 0.70, -2.06, -3.62, -6.98, 3.79, 0.44, 3.49),
                16.25, -6.30, -3.58,
            )
            Language.EN -> LeaveData(
                doubleArrayOf(-0.23, -1.87, 0.77, 0.34, 1.13, -1.61, -1.82, 0.99, -0.72, -2.12, -1.28, -1.45, 0.39, -0.22, -1.26, 0.01, -4.25, 0.22, 3.70, 0.35, -3.28, -3.08, -1.96, 2.16, -0.13, 1.77),
                13.92, -4.70, -2.25,
            )
            Language.ES -> LeaveData(
                doubleArrayOf(4.76, -3.06, -0.41, -1.54, 1.92, -3.27, -5.68, -6.27, -0.39, 5.42, -0.31, -3.14, 0.04, 0.48, -3.45, -0.92, -2.39, -12.47, 1.42, 3.21, -3.05, -4.42, -3.78, -0.31, -4.09, -12.25, 6.59, -3.91, -2.15, -2.20),
                14.07, -6.64, -4.92,
            )
        }
    }
}
