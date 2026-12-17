package com.kbs.dames.engine

/** Messages échangés entre deux téléphones pendant une partie par Bluetooth. */
sealed class LinkMessage {
    /** Envoyé par celui qui rejoint ; [matchId] et [game] servent à reprendre après une coupure. */
    data class Hello(val version: Int, val name: String, val matchId: String = "", val game: String = "") : LinkMessage()

    /** Envoyé par celui qui a créé la partie : il fait foi sur les réglages et la position. */
    data class Start(
        val matchId: String,
        val hostName: String,
        val hostSide: Side,
        val minutes: Int,
        val moveSeconds: Int,
        val goldMs: Long,
        val blackMs: Long,
        val game: String,
    ) : LinkMessage()

    /** Un coup : [ply] est son rang, [moverMs] le temps qui reste à celui qui l'a joué. */
    data class Played(val ply: Int, val move: String, val moverMs: Long) : LinkMessage()

    data object Resign : LinkMessage()
    data object Timeout : LinkMessage()
    data object DrawOffer : LinkMessage()
    data class DrawReply(val accepted: Boolean) : LinkMessage()
    data object RematchOffer : LinkMessage()
    data class RematchReply(val accepted: Boolean) : LinkMessage()
    data object Leave : LinkMessage()

    fun encode(): String = when (this) {
        is Hello -> pack("HELLO", version, name, matchId, game)
        is Start -> pack("START", matchId, hostName, hostSide.name, minutes, moveSeconds, goldMs, blackMs, game)
        is Played -> pack("MOVE", ply, move, moverMs)
        Resign -> "RESIGN"
        Timeout -> "TIMEOUT"
        DrawOffer -> "DRAW"
        is DrawReply -> pack("DRAWREPLY", accepted)
        RematchOffer -> "REMATCH"
        is RematchReply -> pack("REMATCHREPLY", accepted)
        Leave -> "LEAVE"
    }

    companion object {
        const val VERSION = 1

        /** Caractère de contrôle absent des noms et des sauvegardes. */
        private const val SEPARATOR = "\u0001"

        private fun pack(vararg fields: Any): String = fields.joinToString(SEPARATOR)

        fun cleanName(name: String): String = name.filter { !it.isISOControl() }.trim().take(20).ifBlank { "Adversaire" }

        /** Message reçu, ou null s'il est illisible. */
        fun decode(text: String): LinkMessage? = try {
            val f = text.split(SEPARATOR)
            when (f[0]) {
                "HELLO" -> Hello(f[1].toInt(), cleanName(f[2]), f[3], f[4])
                "START" -> Start(
                    f[1], cleanName(f[2]), Side.valueOf(f[3]), f[4].toInt().coerceIn(0, 180), f[5].toInt().coerceIn(0, 600),
                    f[6].toLong().coerceAtLeast(0), f[7].toLong().coerceAtLeast(0), f[8],
                )
                "MOVE" -> Played(f[1].toInt(), f[2], f[3].toLong().coerceAtLeast(0))
                "RESIGN" -> Resign
                "TIMEOUT" -> Timeout
                "DRAW" -> DrawOffer
                "DRAWREPLY" -> DrawReply(f[1].toBoolean())
                "REMATCH" -> RematchOffer
                "REMATCHREPLY" -> RematchReply(f[1].toBoolean())
                "LEAVE" -> Leave
                else -> null
            }
        } catch (e: RuntimeException) {
            null
        }
    }
}

object RemoteRules {
    /** Coup reçu, seulement si c'est bien au tour de l'adversaire, au bon rang et légal ; sinon null. */
    fun move(game: Game, remote: Side, played: LinkMessage.Played): Move? {
        if (game.over || game.turn != remote || played.ply != game.moves.size) return null
        return SaveCodec.decodeMove(played.move, game.legalMoves(allPaths = true))
    }

    /**
     * Après une coupure, un coup ou une fin de partie a pu ne pas arriver : la version la plus avancée
     * est retenue, seulement si elle prolonge exactement la nôtre.
     */
    fun merge(mine: Game, theirs: Game): Game {
        if (mine.over || theirs.variant != mine.variant || theirs.start != mine.start) return mine
        if (theirs.moves.size < mine.moves.size || theirs.moves.subList(0, mine.moves.size) != mine.moves) return mine
        return if (theirs.moves.size > mine.moves.size || theirs.over) theirs else mine
    }
}
