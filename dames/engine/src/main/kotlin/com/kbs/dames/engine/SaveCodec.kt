package com.kbs.dames.engine

/**
 * Sauvegarde textuelle d'une partie. Elle est rejouée coup par coup à la lecture : un fichier
 * modifié ou abîmé est refusé au lieu de produire une position impossible.
 */
object SaveCodec {
    private const val HEADER = "KBSD1"

    fun clean(text: String): String = text.replace('\t', ' ').replace('\n', ' ').take(60)

    fun seal(body: String): String = body + "\n#" + checksum(body)

    /** Lignes du contenu si la somme de contrôle est juste, sinon null. */
    fun open(text: String): List<String>? {
        val cut = text.lastIndexOf("\n#")
        if (cut < 0) return null
        val body = text.substring(0, cut)
        return if (text.substring(cut + 2).trim() == checksum(body)) body.split("\n") else null
    }

    private fun checksum(body: String): String {
        var h = -3750763034362895579L
        for (c in body) h = (h xor c.code.toLong()) * 1099511628211L
        return java.lang.Long.toHexString(h)
    }

    fun encodeMove(move: Move): String = move.path.joinToString(".") { it.toString() } + "/" + java.lang.Long.toHexString(move.captured)

    /** Retrouve un coup encodé parmi les coups légaux d'une position. */
    fun decodeMove(text: String, legal: List<Move>): Move? {
        val path = text.substringBefore("/").split(".").map { it.toIntOrNull() ?: return null }.toIntArray()
        val captured = text.substringAfter("/").toLongOrNull(16) ?: return null
        return legal.firstOrNull { it.path.contentEquals(path) && it.captured == captured }
    }

    fun encode(game: Game): String {
        val out = StringBuilder("$HEADER\nV\t${game.variant.name}\nS\t${game.start.toFen()}")
        // Chaque main passée est écrite (P) à sa place parmi les coups.
        var next = 0
        for (i in 0..game.moves.size) {
            while (next < game.passes.size && game.passes[next] == i) {
                out.append("\nP")
                next++
            }
            if (i < game.moves.size) out.append("\nM\t").append(encodeMove(game.moves[i]))
        }
        val r = game.result
        // Seules les fins qui ne découlent pas des coups sont enregistrées.
        if (r != null && (r.reason == Reason.RESIGN || r.reason == Reason.TIME || r.reason == Reason.AGREEMENT)) {
            out.append("\nR\t${r.reason.name}\t${r.winner?.name ?: "-"}")
        }
        return seal(out.toString())
    }

    fun decode(text: String): Game? = try {
        val lines = open(text)
        if (lines == null || lines.firstOrNull() != HEADER) {
            null
        } else {
            val variant = Variant.valueOf(lines[1].split("\t")[1])
            val game = Game(variant, Position.fromFen(lines[2].split("\t")[1], variant))
            var ok = true
            for (line in lines.drop(3)) {
                val f = line.split("\t")
                when (f[0]) {
                    "M" -> {
                        val move = decodeMove(f[1], game.legalMoves(allPaths = true))
                        ok = ok && move != null && game.play(move)
                    }
                    "P" -> ok = ok && game.pass()
                    "R" -> when (Reason.valueOf(f[1])) {
                        Reason.RESIGN -> game.resign(Side.valueOf(f[2]).other)
                        Reason.TIME -> game.timeout(Side.valueOf(f[2]).other)
                        Reason.AGREEMENT -> game.agreeDraw()
                        else -> ok = false
                    }
                    else -> ok = false
                }
            }
            if (ok) game else null
        }
    } catch (e: RuntimeException) {
        null
    }
}
