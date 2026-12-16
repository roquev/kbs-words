package com.kbs.dames.engine

enum class Reason(val label: String) {
    NO_PIECES("plus aucune pièce adverse"),
    BLOCKED("adversaire bloqué"),
    RESIGN("abandon"),
    TIME("temps écoulé"),
    REPETITION("position répétée trois fois"),
    QUIET_MOVES("trop de coups de dames sans prise ni pion avancé"),
    ENDGAME("finale limitée par le règlement"),
    AGREEMENT("accord des joueurs"),
}

/** Résultat : [winner] nul signifie partie nulle. */
data class Result(val winner: Side?, val reason: Reason) {
    val label: String
        get() = if (winner == null) "Partie nulle — ${reason.label}" else "Victoire ${winner.label} — ${reason.label}"
}

/** Partie en cours : positions successives, coups joués et règles de fin. */
class Game(val variant: Variant, val start: Position = Position.initial(variant)) {
    private val generator = MoveGenerator(variant)
    private val geo = variant.geometry
    private val played = ArrayList<Move>()
    private val history = arrayListOf(start)
    private val seen = HashMap<Long, Int>().apply { put(start.hash(), 1) }

    /** Demi-coups consécutifs de dames sans prise. */
    var quiet = 0
        private set

    /** Demi-coups restants d'une finale limitée, ou -1. */
    var endgameLeft = -1
        private set

    var result: Result? = null
        private set

    val moves: List<Move> get() = played
    val positions: List<Position> get() = history
    val position: Position get() = history.last()
    val turn: Side get() = position.turn
    val over: Boolean get() = result != null

    init {
        endgameLeft = endgameLimit(start) ?: -1
        if (generator.moves(start).isEmpty()) result = lossFor(start)
    }

    fun legalMoves(allPaths: Boolean = false): List<Move> =
        if (over) emptyList() else generator.moves(position, allPaths)

    /** Joue un coup légal (n'importe quel trajet d'une prise). Faux si le coup est illégal. */
    fun play(move: Move): Boolean {
        if (over) return false
        val legal = generator.moves(position, allPaths = true).firstOrNull { it == move } ?: return false
        val before = position
        val next = before.after(legal)
        val kingMove = before.at(legal.from)?.king == true
        quiet = if (legal.isCapture || !kingMove) 0 else quiet + 1
        played.add(legal)
        history.add(next)
        val key = next.hash()
        seen[key] = (seen[key] ?: 0) + 1
        endgameLeft = nextEndgame(endgameLeft, next)

        // Une victoire sur le dernier coup prime sur toute limite de nulle.
        result = when {
            generator.moves(next).isEmpty() -> lossFor(next)
            seen.getValue(key) >= 3 -> Result(null, Reason.REPETITION)
            quiet >= variant.quietLimit -> Result(null, Reason.QUIET_MOVES)
            endgameLeft == 0 -> Result(null, Reason.ENDGAME)
            else -> null
        }
        return true
    }

    private fun lossFor(p: Position): Result =
        Result(p.turn.other, if (p.pieces(p.turn) == 0L) Reason.NO_PIECES else Reason.BLOCKED)

    fun resign(side: Side) {
        if (!over) result = Result(side.other, Reason.RESIGN)
    }

    fun timeout(side: Side) {
        if (!over) result = Result(side.other, Reason.TIME)
    }

    fun agreeDraw() {
        if (!over) result = Result(null, Reason.AGREEMENT)
    }

    /** Empreintes des positions déjà vues : l'IA s'en sert pour juger les répétitions. */
    fun hashes(): LongArray = LongArray(history.size) { history[it].hash() }

    /**
     * Le décompte commence quand le matériel entre dans une finale limitée. Il se poursuit après une
     * prise (16 coups restent 16 coups) et se réduit à 5 coups chacun si la dame isolée prend
     * seule la grande diagonale.
     */
    private fun nextEndgame(current: Int, p: Position): Int {
        val limit = endgameLimit(p) ?: return -1
        if (current < 0) return limit
        val left = (current - 1).coerceAtLeast(0)
        return if (loneKingHoldsDiagonal(p)) minOf(left, FIVE_EACH_AS_PLIES) else left
    }

    /**
     * Nombre de demi-coups accordés pour une finale à matériel réduit, ou null si aucune limite.
     * FMJD art. 6.3 et 6.4 ; règlement brésilien pour la variante 8 × 8.
     */
    private fun endgameLimit(p: Position): Int? {
        if (variant == Variant.ENGLISH) return null
        for (strong in Side.entries) {
            val lone = strong.other
            val n = p.count(strong)
            val k = p.kings(strong).countOneBits()
            val m = p.count(lone)
            val mk = p.kings(lone).countOneBits()
            if (variant == Variant.INTERNATIONAL) {
                if (m != 1 || mk != 1) continue
                if (n == 3 && k >= 1) return if (loneKingHoldsDiagonal(p)) FIVE_EACH_AS_PLIES else SIXTEEN_EACH_AS_PLIES
                if (n == 2 && k >= 1 || n == 1 && k == 1) return FIVE_EACH_AS_PLIES
            } else {
                // Règlement brésilien : 2D-2D, 2D-1D, 2D-(D+pion), 1D-1D et 1D-(D+pion).
                val kingAndMan = n == 2 && k == 1
                val twoKings = n == 2 && k == 2
                val oneKing = n == 1 && k == 1
                if (m == 2 && mk == 2 && (twoKings || oneKing || kingAndMan)) return FIVE_EACH_AS_PLIES
                if (m == 1 && mk == 1 && (oneKing || kingAndMan)) return FIVE_EACH_AS_PLIES
            }
        }
        return null
    }

    /** Une dame isolée est seule sur la grande diagonale (cas particulier de l'art. 6.3). */
    private fun loneKingHoldsDiagonal(p: Position): Boolean {
        if (variant != Variant.INTERNATIONAL) return false
        for (side in Side.entries) {
            if (p.count(side) != 1 || p.kings(side) == 0L || p.count(side.other) != 3) continue
            val king = p.kings(side).countTrailingZeroBits()
            if (!geo.onLongDiagonal(king)) return false
            var others = p.pieces(side.other)
            while (others != 0L) {
                val sq = others.countTrailingZeroBits()
                others = others and (others - 1)
                if (geo.onLongDiagonal(sq)) return false
            }
            return true
        }
        return false
    }

    companion object {
        const val SIXTEEN_EACH_AS_PLIES = 32
        const val FIVE_EACH_AS_PLIES = 10
    }
}
