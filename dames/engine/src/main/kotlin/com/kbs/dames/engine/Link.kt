package com.kbs.dames.engine

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Messages échangés entre les deux téléphones : une ligne de texte par message. */
sealed class LinkMessage {
    data class Hello(val version: Int, val name: String) : LinkMessage()

    /** L'hôte envoie la partie entière : neuve, ou à reprendre après une coupure. */
    data class Start(
        val hostSide: Side,
        val hostName: String,
        val guestName: String,
        val minutes: Int,
        val moveSeconds: Int,
        val goldMs: Long,
        val blackMs: Long,
        val elapsedMs: Long,
        /** Partie au format de [SaveCodec] : elle est rejouée et vérifiée à la réception. */
        val save: String,
    ) : LinkMessage()

    /** Coup numéro [ply] (à partir de 0) et temps restant après ce coup. */
    data class Play(val ply: Int, val move: String, val goldMs: Long, val blackMs: Long) : LinkMessage()

    /** L'expéditeur abandonne. */
    data object Resign : LinkMessage()

    /** Le temps de l'expéditeur est écoulé. */
    data object Timeout : LinkMessage()

    /**
     * Pendule par coup : le temps de l'expéditeur est écoulé, la main passe à l'adversaire.
     * [count] est le nombre de mains déjà passées dans la partie avant celle-ci.
     */
    data class Pass(val count: Int) : LinkMessage()
    data class DrawOffer(val ply: Int) : LinkMessage()
    data class DrawAnswer(val ply: Int, val accept: Boolean) : LinkMessage()

    /** Celui qui a proposé la nulle confirme qu'elle est conclue. */
    data object DrawDone : LinkMessage()
    data object Rematch : LinkMessage()

    /** L'expéditeur quitte la partie. */
    data object Bye : LinkMessage()
}

object LinkCodec {
    const val VERSION = 2

    fun encode(message: LinkMessage): String = when (message) {
        is LinkMessage.Hello -> fields("HELLO", message.version, SaveCodec.clean(message.name))
        is LinkMessage.Start -> fields(
            "START", message.hostSide.name, SaveCodec.clean(message.hostName), SaveCodec.clean(message.guestName),
            message.minutes, message.moveSeconds, message.goldMs, message.blackMs, message.elapsedMs, escape(message.save),
        )
        is LinkMessage.Play -> fields("PLAY", message.ply, message.move, message.goldMs, message.blackMs)
        LinkMessage.Resign -> "RESIGN"
        LinkMessage.Timeout -> "TIMEOUT"
        is LinkMessage.Pass -> fields("PASS", message.count)
        is LinkMessage.DrawOffer -> fields("DRAW?", message.ply)
        is LinkMessage.DrawAnswer -> fields("DRAW=", message.ply, if (message.accept) 1 else 0)
        LinkMessage.DrawDone -> "DRAW!"
        LinkMessage.Rematch -> "REMATCH"
        LinkMessage.Bye -> "BYE"
    }

    /** Une ligne incompréhensible donne null : elle est ignorée. */
    fun decode(line: String): LinkMessage? = try {
        val f = line.split("\t")
        when (f[0]) {
            "HELLO" -> LinkMessage.Hello(f[1].toInt(), f[2])
            "START" -> LinkMessage.Start(
                Side.valueOf(f[1]), f[2], f[3], f[4].toInt(), f[5].toInt(), f[6].toLong(), f[7].toLong(), f[8].toLong(),
                unescape(f[9]),
            )
            "PLAY" -> LinkMessage.Play(f[1].toInt(), f[2], f[3].toLong(), f[4].toLong())
            "RESIGN" -> LinkMessage.Resign
            "TIMEOUT" -> LinkMessage.Timeout
            "PASS" -> LinkMessage.Pass(f[1].toInt())
            "DRAW?" -> LinkMessage.DrawOffer(f[1].toInt())
            "DRAW=" -> LinkMessage.DrawAnswer(f[1].toInt(), f[2] == "1")
            "DRAW!" -> LinkMessage.DrawDone
            "REMATCH" -> LinkMessage.Rematch
            "BYE" -> LinkMessage.Bye
            else -> null
        }
    } catch (e: RuntimeException) {
        null
    }

    private fun fields(vararg values: Any): String = values.joinToString("\t")

    private fun escape(text: String): String = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

    private fun unescape(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                out.append(
                    when (text[i + 1]) {
                        'n' -> '\n'
                        't' -> '\t'
                        else -> text[i + 1]
                    },
                )
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}

/** Lecture et écriture des messages sur un flux : prise Bluetooth, ou tube pendant les essais. */
object LinkWire {
    /** Une partie de plusieurs centaines de coups tient largement dans cette limite. */
    const val MAX_LINE = 65_536

    fun write(output: OutputStream, message: LinkMessage) {
        output.write((LinkCodec.encode(message) + "\n").toByteArray(Charsets.UTF_8))
        output.flush()
    }

    /** Ligne suivante, ou null à la fin du flux ou si la ligne est démesurée. */
    fun readLine(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b == '\n'.code) return buffer.toString("UTF-8")
            if (buffer.size() >= MAX_LINE) return null
            buffer.write(b)
        }
    }
}

/**
 * Arbitre d'une partie à deux téléphones, vu de celui qui joue [mine]. Chaque téléphone tient sa
 * propre partie : tout ce qui arrive de l'autre est vérifié avec les règles avant d'être accepté.
 */
class LinkMatch(val game: Game, val mine: Side) {
    val theirs: Side get() = mine.other

    /** Demi-coup auquel j'ai proposé la nulle, ou -1. */
    var myOffer = -1
        private set

    /** Demi-coup auquel l'adversaire propose la nulle, ou -1. */
    var theirOffer = -1
        private set

    /** J'ai accepté la nulle : j'attends la confirmation. */
    var awaitingDraw = false
        private set

    val canPlay: Boolean
        get() = !game.over && game.turn == mine && myOffer < 0 && theirOffer < 0 && !awaitingDraw

    /** À appeler après avoir joué [move] sur la partie. */
    fun sent(move: Move, goldMs: Long, blackMs: Long): LinkMessage =
        LinkMessage.Play(game.moves.size - 1, SaveCodec.encodeMove(move), goldMs, blackMs)

    fun resign(): LinkMessage? {
        if (game.over) return null
        game.resign(mine)
        return LinkMessage.Resign
    }

    fun flagFell(): LinkMessage? {
        if (game.over) return null
        game.timeout(mine)
        return LinkMessage.Timeout
    }

    /** Pendule par coup : mon temps est écoulé, l'adversaire joue à ma place. Null si la main reste à moi. */
    fun passTurn(): LinkMessage? {
        if (game.over || game.turn != mine) return null
        val count = game.passes.size
        if (!game.pass()) return null
        clearOffers()
        return LinkMessage.Pass(count)
    }

    private fun clearOffers() {
        myOffer = -1
        theirOffer = -1
        awaitingDraw = false
    }

    fun offerDraw(): LinkMessage? {
        if (game.over || myOffer >= 0 || theirOffer >= 0 || awaitingDraw) return null
        myOffer = game.moves.size
        return LinkMessage.DrawOffer(myOffer)
    }

    fun answerDraw(accept: Boolean): LinkMessage? {
        val ply = theirOffer
        theirOffer = -1
        if (ply < 0 || game.over) return null
        if (accept) awaitingDraw = true
        return LinkMessage.DrawAnswer(ply, accept)
    }

    sealed class Outcome {
        /** Coup vérifié, à jouer sur la partie par l'appelant. */
        data class Moved(val move: Move, val goldMs: Long, val blackMs: Long) : Outcome()

        /** L'adversaire a passé sa main : c'est à moi de jouer. */
        data object Passed : Outcome()

        /** La partie vient de se terminer. */
        data object Ended : Outcome()
        data object DrawOffered : Outcome()
        data object DrawRefused : Outcome()
        data object Ignored : Outcome()

        /** Les deux téléphones ne sont plus d'accord : il faut renvoyer la partie. */
        data object OutOfStep : Outcome()
    }

    data class Reaction(val outcome: Outcome, val reply: LinkMessage? = null)

    private val ignored = Reaction(Outcome.Ignored)

    fun receive(message: LinkMessage): Reaction = when (message) {
        is LinkMessage.Play -> received(message)
        LinkMessage.Resign -> ending { game.resign(theirs) }
        LinkMessage.Timeout -> ending { game.timeout(theirs) }
        is LinkMessage.Pass -> passed(message)
        is LinkMessage.DrawOffer -> if (game.over || message.ply != game.moves.size) {
            ignored
        } else {
            theirOffer = message.ply
            Reaction(Outcome.DrawOffered)
        }
        is LinkMessage.DrawAnswer -> if (myOffer < 0 || message.ply != myOffer) {
            ignored
        } else {
            myOffer = -1
            when {
                game.over -> ignored
                message.accept -> {
                    game.agreeDraw()
                    Reaction(Outcome.Ended, LinkMessage.DrawDone)
                }
                else -> Reaction(Outcome.DrawRefused)
            }
        }
        LinkMessage.DrawDone -> {
            awaitingDraw = false
            ending { game.agreeDraw() }
        }
        else -> ignored
    }

    private fun passed(message: LinkMessage.Pass): Reaction {
        if (game.over) return ignored
        if (message.count != game.passes.size || game.turn != theirs) return Reaction(Outcome.OutOfStep)
        if (!game.pass()) return Reaction(Outcome.OutOfStep)
        clearOffers()
        return Reaction(if (game.over) Outcome.Ended else Outcome.Passed)
    }

    private fun ending(end: () -> Unit): Reaction {
        if (game.over) return ignored
        end()
        return Reaction(Outcome.Ended)
    }

    private fun received(message: LinkMessage.Play): Reaction {
        if (game.over) return ignored
        if (message.ply != game.moves.size || game.turn != theirs) return Reaction(Outcome.OutOfStep)
        val move = SaveCodec.decodeMove(message.move, game.legalMoves(allPaths = true)) ?: return Reaction(Outcome.OutOfStep)
        // Un coup joué annule les propositions de nulle en attente.
        myOffer = -1
        theirOffer = -1
        awaitingDraw = false
        return Reaction(Outcome.Moved(move, message.goldMs, message.blackMs))
    }
}
