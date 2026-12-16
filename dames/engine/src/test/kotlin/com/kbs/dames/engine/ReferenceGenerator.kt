package com.kbs.dames.engine

/**
 * Second générateur, écrit volontairement d'une autre façon (grille à deux dimensions, sans masques de
 * bits) : sert à recouper le moteur sur des milliers de positions, surtout pour la variante
 * brésilienne, faute de comptages publiés fiables.
 */
class ReferenceGenerator(private val variant: Variant) {
    data class Ref(val from: Int, val to: Int, val captured: Set<Int>, val promotes: Boolean)

    private val n = variant.size

    fun moves(position: Position): Set<Ref> {
        val board = Array(n) { CharArray(n) { '.' } }
        for (sq in 0 until variant.squares) {
            val (r, c) = cell(sq)
            board[r][c] = when (position.at(sq)) {
                Piece.GOLD_MAN -> 'g'
                Piece.GOLD_KING -> 'G'
                Piece.BLACK_MAN -> 'b'
                Piece.BLACK_KING -> 'B'
                null -> '.'
            }
        }
        val me = if (position.turn == Side.GOLD) 'g' else 'b'
        val captures = ArrayList<Ref>()
        val quiet = ArrayList<Ref>()
        val forward = if (position.turn == Side.GOLD) -1 else 1
        val lastRow = if (position.turn == Side.GOLD) 0 else n - 1
        for (r in 0 until n) for (c in 0 until n) {
            val piece = board[r][c]
            if (piece.lowercaseChar() != me) continue
            val king = piece.isUpperCase()
            board[r][c] = '.'
            explore(board, me, king, forward, lastRow, r, c, square(r, c), emptySet(), captures)
            board[r][c] = piece
            for (dr in listOf(-1, 1)) for (dc in listOf(-1, 1)) {
                if (!king && dr != forward) continue
                var step = 1
                while (empty(board, r + dr * step, c + dc * step)) {
                    val tr = r + dr * step
                    quiet.add(Ref(square(r, c), square(tr, c + dc * step), emptySet(), !king && tr == lastRow))
                    if (!king || !variant.flyingKings) break
                    step++
                }
            }
        }
        if (captures.isEmpty()) return quiet.toSet()
        if (!variant.majorityCapture) return captures.toSet()
        val max = captures.maxOf { it.captured.size }
        return captures.filter { it.captured.size == max }.toSet()
    }

    private fun explore(
        board: Array<CharArray>, me: Char, king: Boolean, forward: Int, lastRow: Int,
        r: Int, c: Int, origin: Int, taken: Set<Int>, out: MutableList<Ref>,
    ) {
        var continued = false
        for (dr in listOf(-1, 1)) for (dc in listOf(-1, 1)) {
            if (!king && !variant.menCaptureBackward && dr != forward) continue
            var distance = 1
            if (king && variant.flyingKings) while (empty(board, r + dr * distance, c + dc * distance)) distance++
            val er = r + dr * distance
            val ec = c + dc * distance
            if (!inside(er, ec) || board[er][ec] == '.' || board[er][ec].lowercaseChar() == me) continue
            if (square(er, ec) in taken) continue
            var beyond = 1
            while (empty(board, er + dr * beyond, ec + dc * beyond)) {
                continued = true
                val lr = er + dr * beyond
                val lc = ec + dc * beyond
                val now = taken + square(er, ec)
                if (!king && variant.promotionEndsCapture && lr == lastRow) {
                    out.add(Ref(origin, square(lr, lc), now, true))
                } else {
                    explore(board, me, king, forward, lastRow, lr, lc, origin, now, out)
                }
                if (!king || !variant.flyingKings) break
                beyond++
            }
        }
        if (!continued && taken.isNotEmpty()) {
            out.add(Ref(origin, square(r, c), taken, !king && r == lastRow))
        }
    }

    private fun inside(r: Int, c: Int) = r in 0 until n && c in 0 until n
    private fun empty(board: Array<CharArray>, r: Int, c: Int) = inside(r, c) && board[r][c] == '.'
    private fun cell(square: Int): Pair<Int, Int> {
        val row = square / (n / 2)
        return row to 2 * (square % (n / 2)) + if (row % 2 == 0) 1 else 0
    }
    private fun square(r: Int, c: Int) = r * (n / 2) + c / 2
}
