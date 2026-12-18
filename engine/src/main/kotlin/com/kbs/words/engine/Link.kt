package com.kbs.words.engine

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Place de chacun dans une partie à deux téléphones : l'hôte garde le sac et fait autorité. */
object LinkSeat {
    const val HOST = 0
    const val GUEST = 1
}

/** Messages échangés entre les deux téléphones : une ligne de texte par message. */
sealed class LinkMessage {
    data class Hello(val version: Int, val name: String) : LinkMessage()

    /** L'hôte ouvre la partie (neuve, ou reprise après une coupure) : [view] est la vue de l'invité. */
    data class Start(val turnSeconds: Int, val view: String) : LinkMessage()

    /** L'hôte envoie la partie après chaque tour : [view] est la vue de l'invité, jamais le sac ni le chevalet de l'hôte. */
    data class View(val view: String) : LinkMessage()

    /** L'invité demande à poser ces lettres au tour numéro [turn] (nombre de tours déjà joués). */
    data class Play(val turn: Int, val placements: List<Placement>) : LinkMessage()
    data class Exchange(val turn: Int, val tiles: List<Int>) : LinkMessage()
    data class Pass(val turn: Int) : LinkMessage()
    data class Resign(val turn: Int) : LinkMessage()

    /** L'hôte n'a pas accepté la demande de l'invité. */
    data class Refuse(val text: String) : LinkMessage()
    data object Rematch : LinkMessage()

    /** L'expéditeur quitte la partie. */
    data object Bye : LinkMessage()
}

object LinkCodec {
    const val VERSION = 1

    fun encode(message: LinkMessage): String = when (message) {
        is LinkMessage.Hello -> fields("HELLO", message.version, SaveCodec.clean(message.name))
        is LinkMessage.Start -> fields("START", message.turnSeconds, escape(message.view))
        is LinkMessage.View -> fields("VIEW", escape(message.view))
        is LinkMessage.Play -> fields("PLAY", message.turn, SaveCodec.placed(message.placements))
        is LinkMessage.Exchange -> fields("EXCHANGE", message.turn, SaveCodec.ints(message.tiles))
        is LinkMessage.Pass -> fields("PASS", message.turn)
        is LinkMessage.Resign -> fields("RESIGN", message.turn)
        is LinkMessage.Refuse -> fields("REFUSE", escape(message.text))
        LinkMessage.Rematch -> "REMATCH"
        LinkMessage.Bye -> "BYE"
    }

    /** Une ligne incompréhensible donne null : elle est ignorée. */
    fun decode(line: String): LinkMessage? = try {
        val f = line.split("\t")
        when (f[0]) {
            "HELLO" -> LinkMessage.Hello(f[1].toInt(), f[2])
            "START" -> LinkMessage.Start(f[1].toInt(), unescape(f[2]))
            "VIEW" -> LinkMessage.View(unescape(f[1]))
            "PLAY" -> LinkMessage.Play(f[1].toInt(), SaveCodec.parsePlaced(f[2]))
            "EXCHANGE" -> LinkMessage.Exchange(f[1].toInt(), SaveCodec.parseInts(f[2]))
            "PASS" -> LinkMessage.Pass(f[1].toInt())
            "RESIGN" -> LinkMessage.Resign(f[1].toInt())
            "REFUSE" -> LinkMessage.Refuse(unescape(f[1]))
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
    /** Une partie entière de plusieurs dizaines de tours tient très largement dans cette limite. */
    const val MAX_LINE = 262_144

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

/** Ce que l'hôte a fait d'une demande de l'invité. */
sealed class LinkOutcome {
    /** La demande était légale : elle est jouée sur la partie de l'hôte. */
    data object Applied : LinkOutcome()

    /** Le coup est refusé (mot inconnu de l'hôte, échange impossible…) : la partie n'a pas changé. */
    data class Refused(val text: String) : LinkOutcome()

    /** Les deux téléphones ne sont plus d'accord sur le tour : il faut renvoyer la partie à l'invité. */
    data object OutOfStep : LinkOutcome()
    data object Ignored : LinkOutcome()
}

/**
 * Arbitre de l'hôte. L'invité propose, l'hôte vérifie avec les règles et son dictionnaire, puis joue.
 * Rien venu de l'autre téléphone n'est cru sur parole.
 */
object LinkReferee {
    fun receive(game: Game, lexicon: Lexicon, guest: Int, message: LinkMessage): LinkOutcome {
        val turn = when (message) {
            is LinkMessage.Play -> message.turn
            is LinkMessage.Exchange -> message.turn
            is LinkMessage.Pass -> message.turn
            is LinkMessage.Resign -> message.turn
            else -> return LinkOutcome.Ignored
        }
        if (game.isOver || game.current != guest || turn != game.history.size) return LinkOutcome.OutOfStep
        return when (message) {
            is LinkMessage.Play -> play(game, lexicon, message.placements)
            is LinkMessage.Exchange -> {
                if (message.tiles.isEmpty() || !game.holds(message.tiles)) {
                    LinkOutcome.OutOfStep
                } else if (game.exchange(message.tiles)) {
                    LinkOutcome.Applied
                } else {
                    LinkOutcome.Refused("Échange impossible : il faut au moins $RACK_SIZE lettres dans le sac.")
                }
            }
            is LinkMessage.Pass -> {
                game.pass()
                LinkOutcome.Applied
            }
            is LinkMessage.Resign -> {
                game.resign()
                LinkOutcome.Applied
            }
            else -> LinkOutcome.Ignored
        }
    }

    private fun play(game: Game, lexicon: Lexicon, placements: List<Placement>): LinkOutcome {
        val language = game.language
        if (placements.isEmpty() || placements.size > RACK_SIZE) return LinkOutcome.OutOfStep
        if (placements.any { it.letter !in 0 until language.size || it.row !in 0 until SIZE || it.col !in 0 until SIZE }) {
            return LinkOutcome.OutOfStep
        }
        if (!game.holds(placements.map { it.rackTile })) return LinkOutcome.OutOfStep
        val check = game.play(placements, lexicon)
        if (check.ok) return LinkOutcome.Applied
        val invalid = check.words.filter { !it.valid }.joinToString(", ") { it.text(language) }
        return LinkOutcome.Refused(if (check.error == RuleError.INVALID_WORD) "Mot non reconnu : $invalid" else check.error.message)
    }
}

/** Côté invité : la partie reçue de l'hôte, qui ne contient que ce que l'invité a le droit de savoir. */
object LinkMirror {
    /**
     * Lit la vue envoyée par l'hôte. Le profil de ce téléphone est rattaché au joueur [mine] ; les autres
     * joueurs n'ont aucun profil ici. Une vue illisible ou incohérente donne null.
     */
    fun adopt(view: String, mine: Int, profileId: Long): Game? {
        val game = SaveCodec.decode(view) ?: return null
        if (game.players.size != 2 || mine !in game.players.indices) return null
        if (game.players.any { it.rack.size > RACK_SIZE } || game.current !in game.players.indices) return null
        val players = game.players.mapIndexed { i, p ->
            PlayerState(p.name, p.aiLevel, if (i == mine) profileId else 0L, p.rack, p.score)
        }
        return Game(
            game.language, players, game.board, game.bag, game.seed, game.current, game.scoreless,
            game.endReason, game.history, game.resigned,
        )
    }

    /** Début d'une partie à deux : l'hôte est le joueur 0, l'invité le joueur 1. */
    fun newGame(language: Language, hostName: String, hostProfile: Long, guestName: String, seed: Long): Game =
        Game.create(language, listOf(PlayerState(hostName, 0, hostProfile), PlayerState(guestName)), seed)
}
