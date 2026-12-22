package com.kbs.dames.engine

/** Durées proposées pour la pendule. */
object Clock {
    /** Temps par coup, en secondes : le temps repart à chaque coup. */
    val PER_MOVE: List<Int> = listOf(2, 3, 5, 10, 15, 20, 30, 45, 60, 120)

    /** Temps par partie et par joueur, en minutes. */
    val PER_GAME: List<Int> = listOf(3, 5, 10, 20)

    fun perMoveLabel(seconds: Int): String = if (seconds < 60) "$seconds s" else "${seconds / 60} min"

    /** Pause minimale avant de montrer le coup de l'IA, raccourcie quand le temps manque. */
    fun aiPause(remainingMs: Long): Long = minOf(AI_PAUSE_MS, remainingMs / 20)

    /** Pause minimale sans pendule : assez pour voir le coup de l'IA, pas plus. */
    const val AI_PAUSE_MS = 400L
}

/**
 * Niveau ajusté au temps restant, pour que l'IA ne perde pas à la pendule : au plus 70 % du temps du
 * coup, ou un vingt-cinquième du temps restant pour toute la partie.
 */
fun Level.withClock(remainingMs: Long, perMove: Boolean): Level {
    val cap = if (perMove) remainingMs * 7 / 10 else remainingMs / 25
    return if (cap >= millis) this else copy(millis = cap.coerceAtLeast(20))
}
