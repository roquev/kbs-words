package com.kbs.dames.engine

/**
 * Coup complet : la case de départ, chaque case d'arrêt d'une rafle, et les pièces prises.
 * [promotes] indique qu'un pion devient dame à la fin du coup.
 */
class Move(val path: IntArray, val captured: Long, val promotes: Boolean) {
    val from: Int get() = path[0]
    val to: Int get() = path[path.size - 1]
    val captures: Int get() = captured.countOneBits()
    val isCapture: Boolean get() = captured != 0L

    /** « 32-28 » pour un déplacement, « 28x19x10 » pour une prise. */
    override fun toString(): String = path.joinToString(if (isCapture) "x" else "-") { "${it + 1}" }

    /** Deux chemins qui mènent au même résultat sont le même coup. */
    fun sameEffect(other: Move): Boolean = from == other.from && to == other.to && captured == other.captured

    override fun equals(other: Any?): Boolean =
        other is Move && path.contentEquals(other.path) && captured == other.captured

    override fun hashCode(): Int = path.contentHashCode() * 31 + captured.hashCode()
}

/** Génération des coups légaux d'une variante. Sans état partagé modifiable : utilisable partout. */
class MoveGenerator(val variant: Variant) {
    private val geo = variant.geometry
    private val nb = geo.neighbor

    /**
     * Tous les coups légaux. La prise est obligatoire ; avec la règle majoritaire, seules les rafles
     * les plus longues restent. Avec [allPaths], les différents trajets d'une même prise sont tous
     * donnés (pour que le joueur puisse choisir le sien), sinon un seul par résultat.
     */
    fun moves(position: Position, allPaths: Boolean = false): List<Move> {
        val captures = captureMoves(position)
        if (captures.isEmpty()) return quietMoves(position)
        var kept: List<Move> = captures
        if (variant.majorityCapture) {
            var max = 0
            for (m in captures) if (m.captures > max) max = m.captures
            kept = captures.filter { it.captures == max }
        }
        if (allPaths || kept.size < 2) return kept
        val seen = HashSet<Triple<Int, Int, Long>>()
        return kept.filter { seen.add(Triple(it.from, it.to, it.captured)) }
    }

    /** Vrai si le camp au trait a une prise (donc obligatoire). */
    fun hasCapture(position: Position): Boolean {
        val side = position.turn
        val enemies = position.pieces(side.other)
        val occupied = position.occupied
        var mine = position.pieces(side)
        val kings = position.kings(side)
        while (mine != 0L) {
            val sq = mine.countTrailingZeroBits()
            mine = mine and (mine - 1)
            val king = kings and (1L shl sq) != 0L
            for (d in 0 until 4) {
                if (!king && !variant.menCaptureBackward && !forward(side, d)) continue
                var e = nb[d][sq]
                if (king && variant.flyingKings) {
                    while (e >= 0 && occupied and (1L shl e) == 0L) e = nb[d][e]
                }
                if (e < 0 || enemies and (1L shl e) == 0L) continue
                val l = nb[d][e]
                if (l >= 0 && occupied and (1L shl l) == 0L) return true
            }
        }
        return false
    }

    private fun forward(side: Side, direction: Int): Boolean =
        if (side == Side.GOLD) direction < 2 else direction >= 2

    private fun quietMoves(position: Position): List<Move> {
        val out = ArrayList<Move>(24)
        val side = position.turn
        val occupied = position.occupied
        val kings = position.kings(side)
        val promotion = geo.promotionRow(side)
        var mine = position.pieces(side)
        while (mine != 0L) {
            val sq = mine.countTrailingZeroBits()
            mine = mine and (mine - 1)
            val king = kings and (1L shl sq) != 0L
            for (d in 0 until 4) {
                if (!king && !forward(side, d)) continue
                var to = nb[d][sq]
                while (to >= 0 && occupied and (1L shl to) == 0L) {
                    out.add(Move(intArrayOf(sq, to), 0L, !king && geo.row(to) == promotion))
                    if (!king || !variant.flyingKings) break
                    to = nb[d][to]
                }
            }
        }
        return out
    }

    private fun captureMoves(position: Position): List<Move> {
        val out = ArrayList<Move>()
        val side = position.turn
        val enemies = position.pieces(side.other)
        val occupied = position.occupied
        val kings = position.kings(side)
        var mine = position.pieces(side)
        val path = IntArray(64)
        while (mine != 0L) {
            val sq = mine.countTrailingZeroBits()
            mine = mine and (mine - 1)
            path[0] = sq
            // La pièce qui joue quitte sa case : elle peut y repasser pendant la rafle.
            val board = occupied and (1L shl sq).inv()
            jump(side, kings and (1L shl sq) != 0L, sq, 0L, path, 1, board, enemies, out)
        }
        return out
    }

    /**
     * Explore une rafle depuis [sq]. Les pièces prises restent sur le plateau jusqu'à la fin du coup :
     * elles bloquent le passage et ne peuvent pas être prises deux fois.
     */
    private fun jump(
        side: Side, king: Boolean, sq: Int, captured: Long, path: IntArray, length: Int,
        board: Long, enemies: Long, out: MutableList<Move>,
    ) {
        var extended = false
        val flying = king && variant.flyingKings
        val promotion = geo.promotionRow(side)
        for (d in 0 until 4) {
            if (!king && !variant.menCaptureBackward && !forward(side, d)) continue
            var e = nb[d][sq]
            if (flying) while (e >= 0 && board and (1L shl e) == 0L) e = nb[d][e]
            if (e < 0) continue
            val bit = 1L shl e
            if (enemies and bit == 0L || captured and bit != 0L) continue
            var land = nb[d][e]
            while (land >= 0 && board and (1L shl land) == 0L) {
                extended = true
                path[length] = land
                if (!king && variant.promotionEndsCapture && geo.row(land) == promotion) {
                    out.add(Move(path.copyOf(length + 1), captured or bit, true))
                } else {
                    jump(side, king, land, captured or bit, path, length + 1, board, enemies, out)
                }
                if (!flying) break
                land = nb[d][land]
            }
        }
        if (!extended && captured != 0L) {
            out.add(Move(path.copyOf(length), captured, !king && geo.row(sq) == promotion))
        }
    }

    /** Nombre de parties possibles à une profondeur donnée : sert à vérifier le moteur. */
    fun perft(position: Position, depth: Int): Long {
        if (depth == 0) return 1
        val list = moves(position)
        if (depth == 1) return list.size.toLong()
        var total = 0L
        for (m in list) total += perft(position.after(m), depth - 1)
        return total
    }
}
