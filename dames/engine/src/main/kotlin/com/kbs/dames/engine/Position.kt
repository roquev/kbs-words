package com.kbs.dames.engine

/** Pièce sur une case. */
enum class Piece(val side: Side, val king: Boolean) {
    GOLD_MAN(Side.GOLD, false),
    GOLD_KING(Side.GOLD, true),
    BLACK_MAN(Side.BLACK, false),
    BLACK_KING(Side.BLACK, true),
}

/**
 * Position immuable : un masque de bits par type de pièce (bit n = case n+1 de la notation
 * officielle) et le camp au trait.
 */
data class Position(
    val goldMen: Long,
    val goldKings: Long,
    val blackMen: Long,
    val blackKings: Long,
    val turn: Side,
) {
    val gold: Long get() = goldMen or goldKings
    val black: Long get() = blackMen or blackKings
    val occupied: Long get() = gold or black
    val kings: Long get() = goldKings or blackKings

    fun pieces(side: Side): Long = if (side == Side.GOLD) gold else black
    fun men(side: Side): Long = if (side == Side.GOLD) goldMen else blackMen
    fun kings(side: Side): Long = if (side == Side.GOLD) goldKings else blackKings
    fun count(side: Side): Int = pieces(side).countOneBits()

    fun at(square: Int): Piece? {
        val bit = 1L shl square
        return when {
            goldMen and bit != 0L -> Piece.GOLD_MAN
            goldKings and bit != 0L -> Piece.GOLD_KING
            blackMen and bit != 0L -> Piece.BLACK_MAN
            blackKings and bit != 0L -> Piece.BLACK_KING
            else -> null
        }
    }

    /** Position après un coup supposé légal. */
    fun after(move: Move): Position {
        val from = 1L shl move.from
        val to = 1L shl move.to
        val keep = move.captured.inv()
        var gm = goldMen
        var gk = goldKings
        var bm = blackMen
        var bk = blackKings
        if (turn == Side.GOLD) {
            val king = gk and from != 0L
            gm = gm and from.inv()
            gk = gk and from.inv()
            if (king || move.promotes) gk = gk or to else gm = gm or to
            bm = bm and keep
            bk = bk and keep
        } else {
            val king = bk and from != 0L
            bm = bm and from.inv()
            bk = bk and from.inv()
            if (king || move.promotes) bk = bk or to else bm = bm or to
            gm = gm and keep
            gk = gk and keep
        }
        return Position(gm, gk, bm, bk, turn.other)
    }

    /** Empreinte 64 bits (Zobrist). */
    fun hash(): Long {
        var h = if (turn == Side.BLACK) TURN_KEY else 0L
        h = mix(h, goldMen, 0)
        h = mix(h, goldKings, 1)
        h = mix(h, blackMen, 2)
        return mix(h, blackKings, 3)
    }

    private fun mix(start: Long, bits: Long, kind: Int): Long {
        var h = start
        var b = bits
        while (b != 0L) {
            h = h xor KEYS[kind * 64 + b.countTrailingZeroBits()]
            b = b and (b - 1)
        }
        return h
    }

    /** Notation « W:W31,K40:B1,2 » : trait, pièces or (W), pièces noires (B), K = dame. */
    fun toFen(): String {
        fun list(men: Long, kings: Long): String = (0 until 64).mapNotNull {
            val bit = 1L shl it
            when {
                kings and bit != 0L -> "K${it + 1}"
                men and bit != 0L -> "${it + 1}"
                else -> null
            }
        }.joinToString(",")
        val t = if (turn == Side.GOLD) "W" else "B"
        return "$t:W${list(goldMen, goldKings)}:B${list(blackMen, blackKings)}"
    }

    companion object {
        private val KEYS: LongArray = java.util.Random(0x4B4253L).let { r -> LongArray(256) { r.nextLong() } }
        private val TURN_KEY: Long = java.util.Random(0x44414D4553L).nextLong()

        fun initial(variant: Variant): Position {
            val n = variant.menPerSide
            val black = (1L shl n) - 1
            val gold = black shl (variant.squares - n)
            return Position(gold, 0, black, 0, variant.first)
        }

        fun fromFen(text: String, variant: Variant): Position {
            val parts = text.trim().split(":")
            require(parts.size == 3) { "Position illisible : $text" }
            var gm = 0L
            var gk = 0L
            var bm = 0L
            var bk = 0L
            for (part in parts.drop(1)) {
                val isGold = part.startsWith("W")
                require(isGold || part.startsWith("B")) { "Camp illisible : $part" }
                for (token in part.drop(1).split(",").filter { it.isNotBlank() }) {
                    val king = token.startsWith("K")
                    val square = token.removePrefix("K").toInt() - 1
                    require(square in 0 until variant.squares) { "Case hors plateau : $token" }
                    val bit = 1L shl square
                    require((gm or gk or bm or bk) and bit == 0L) { "Case occupée deux fois : $token" }
                    if (isGold) {
                        if (king) gk = gk or bit else gm = gm or bit
                    } else {
                        if (king) bk = bk or bit else bm = bm or bit
                    }
                }
            }
            return Position(gm, gk, bm, bk, if (parts[0] == "B") Side.BLACK else Side.GOLD)
        }
    }
}
