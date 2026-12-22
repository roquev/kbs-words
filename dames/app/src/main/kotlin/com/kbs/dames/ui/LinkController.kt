package com.kbs.dames.ui

import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kbs.dames.data.BluetoothPort
import com.kbs.dames.data.Peer
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.LinkCodec
import com.kbs.dames.engine.LinkMatch
import com.kbs.dames.engine.LinkMessage
import com.kbs.dames.engine.LinkWire
import com.kbs.dames.engine.Move
import com.kbs.dames.engine.SaveCodec
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mode enregistré pour les parties jouées à deux téléphones. */
const val LINK_MODE = "BLUETOOTH"

enum class LinkState { IDLE, WAITING, CONNECTING, CONNECTED, LOST }

/** Ce que l'hôte a choisi pour la partie. */
data class HostOptions(val variant: Variant, val side: Side, val minutes: Int, val moveSeconds: Int)

/**
 * La liaison avec l'autre téléphone : attente, connexion, envoi et réception. L'hôte fait autorité :
 * il choisit les réglages, envoie la partie, et la renvoie après une coupure.
 */
class LinkController(private val vm: GameViewModel, val port: BluetoothPort, private val scope: CoroutineScope) {
    var state by mutableStateOf(LinkState.IDLE)
        private set
    var error by mutableStateOf("")
        private set
    var peerName by mutableStateOf("")
        private set
    var peerLeft by mutableStateOf(false)
        private set

    /** Augmente à chaque partie ouverte : l'écran de connexion passe alors au damier. */
    var started by mutableIntStateOf(0)
        private set
    var drawOffered by mutableStateOf(false)
        private set
    var rematchMine by mutableStateOf(false)
        private set
    var rematchTheirs by mutableStateOf(false)
        private set
    var hosting = false
        private set
    var match: LinkMatch? = null
        private set

    private var options: HostOptions? = null
    private var address = ""
    private var myName = ""
    private var myProfile = 0L
    private var server: BluetoothServerSocket? = null
    private var socket: BluetoothSocket? = null
    private var outbox: Channel<LinkMessage>? = null

    /** Change à chaque nouvelle tentative : les réponses d'une ancienne liaison sont ignorées. */
    private var generation = 0

    val canPlay: Boolean get() = state == LinkState.CONNECTED && match?.canPlay == true

    fun host(name: String, profile: Long, chosen: HostOptions) {
        reset()
        hosting = true
        options = chosen
        myName = name
        myProfile = profile
        listen()
    }

    fun join(name: String, profile: Long, peer: Peer) {
        reset()
        hosting = false
        address = peer.address
        peerName = peer.name
        myName = name
        myProfile = profile
        connect()
    }

    /** Après une coupure : l'hôte attend de nouveau, l'invité rappelle. */
    fun reconnect() {
        if (hosting) listen() else connect()
    }

    /** Renonce à l'attente ou à la connexion en cours. */
    fun cancel() {
        shutdown()
        if (match != null) state = LinkState.LOST
    }

    /** Quitte pour de bon et prévient l'autre téléphone. */
    fun quit() {
        send(LinkMessage.Bye)
        reset()
    }

    private fun reset() {
        shutdown()
        match = null
        options = null
        error = ""
        peerName = ""
        peerLeft = false
        clearOffers()
    }

    private fun clearOffers() {
        drawOffered = false
        rematchMine = false
        rematchTheirs = false
    }

    private fun listen() {
        val attempt = ++generation
        error = ""
        val listener = try {
            port.listen()
        } catch (e: IOException) {
            fail(NOT_OPENED)
            return
        } catch (e: SecurityException) {
            fail(NOT_OPENED)
            return
        }
        server = listener
        state = LinkState.WAITING
        scope.launch {
            val accepted = withContext(Dispatchers.IO) {
                try {
                    listener.accept()
                } catch (e: IOException) {
                    null
                }
            }
            close(listener)
            if (attempt != generation) {
                close(accepted)
            } else if (accepted == null) {
                fail("L'attente a été interrompue.")
            } else {
                open(accepted, attempt)
            }
        }
    }

    private fun connect() {
        val attempt = ++generation
        error = ""
        val pending = try {
            port.socketTo(address)
        } catch (e: IOException) {
            fail(NOT_REACHED)
            return
        } catch (e: RuntimeException) {
            fail(NOT_REACHED)
            return
        }
        socket = pending
        state = LinkState.CONNECTING
        scope.launch {
            val reached = withContext(Dispatchers.IO) {
                try {
                    pending.connect()
                    true
                } catch (e: IOException) {
                    false
                } catch (e: SecurityException) {
                    false
                }
            }
            if (attempt != generation) {
                close(pending)
            } else if (reached) {
                open(pending, attempt)
            } else {
                close(pending)
                socket = null
                fail(NOT_REACHED)
            }
        }
    }

    private fun fail(reason: String) {
        error = reason
        state = if (match != null) LinkState.LOST else LinkState.IDLE
    }

    private fun open(opened: BluetoothSocket, attempt: Int) {
        socket = opened
        val queue = Channel<LinkMessage>(Channel.UNLIMITED)
        outbox = queue
        state = LinkState.CONNECTED
        error = ""
        scope.launch(Dispatchers.IO) {
            try {
                for (message in queue) LinkWire.write(opened.outputStream, message)
            } catch (e: IOException) {
                // La lecture constatera la coupure.
            }
            close(opened)
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val input = BufferedInputStream(opened.inputStream)
                    while (true) {
                        val line = LinkWire.readLine(input) ?: break
                        val message = LinkCodec.decode(line) ?: continue
                        withContext(Dispatchers.Main) { if (attempt == generation) handle(message) }
                    }
                } catch (e: IOException) {
                    // Fin de la liaison.
                }
            }
            if (attempt == generation) lost()
        }
        send(LinkMessage.Hello(LinkCodec.VERSION, myName))
    }

    private fun lost() {
        shutdown()
        clearOffers()
        if (match != null) {
            state = LinkState.LOST
            vm.linkedChanged()
        } else {
            error = "La connexion a été coupée."
        }
    }

    /** Ferme tout. Les derniers messages en attente partent avant la fermeture. */
    private fun shutdown() {
        generation++
        close(server)
        server = null
        val opened = socket
        val queue = outbox
        socket = null
        outbox = null
        state = LinkState.IDLE
        if (queue == null) {
            close(opened)
        } else {
            queue.close()
            scope.launch {
                delay(1_500)
                close(opened)
            }
        }
    }

    private fun close(what: Closeable?) {
        try {
            what?.close()
        } catch (e: IOException) {
            // Déjà fermé.
        }
    }

    private fun send(message: LinkMessage?) {
        if (message != null) outbox?.trySend(message)
    }

    private fun handle(message: LinkMessage) {
        when (message) {
            is LinkMessage.Hello -> greeted(message)
            is LinkMessage.Start -> if (!hosting) received(message)
            LinkMessage.Bye -> {
                shutdown()
                clearOffers()
                peerLeft = true
                if (match != null) {
                    state = LinkState.LOST
                    vm.linkedChanged()
                } else {
                    error = "$peerName a quitté."
                }
            }
            LinkMessage.Rematch -> {
                rematchTheirs = true
                rematchIfAgreed()
            }
            else -> react(message)
        }
    }

    private fun greeted(hello: LinkMessage.Hello) {
        if (hello.version != LinkCodec.VERSION) {
            quit()
            error = "Les deux téléphones n'ont pas la même version du jeu : mettez-les à jour."
            return
        }
        // Deux noms identiques rendraient la partie illisible.
        peerName = if (hello.name == myName) "${hello.name} (2)" else hello.name
        if (!hosting) return
        val current = match
        if (current == null) {
            val chosen = options ?: return
            newGame(chosen.side, chosen.variant, chosen.minutes, chosen.moveSeconds)
        } else {
            // Retour après une coupure : la partie de l'hôte fait foi.
            clearOffers()
            match = LinkMatch(current.game, current.mine)
            send(vm.linkedStart(myName, peerName))
            vm.linkedChanged()
            started++
        }
    }

    private fun config(mine: Side, hostName: String, variant: Variant, minutes: Int, moveSeconds: Int): MatchConfig {
        val gold = mine == Side.GOLD
        return MatchConfig(
            LINK_MODE, variant, 0, null,
            if (gold) myName else hostName, if (gold) hostName else myName,
            if (gold) myProfile else 0, if (gold) 0 else myProfile,
            minutes, moveSeconds = moveSeconds, remoteSide = mine.other,
        )
    }

    private fun newGame(mine: Side, variant: Variant, minutes: Int, moveSeconds: Int) {
        clearOffers()
        val settings = config(mine, peerName, variant, minutes, moveSeconds)
        val game = Game(variant)
        match = LinkMatch(game, mine)
        vm.startLinked(settings, game, settings.timeMs, settings.timeMs, 0)
        send(vm.linkedStart(myName, peerName))
        started++
    }

    private fun received(start: LinkMessage.Start) {
        val game = SaveCodec.decode(start.save)
        if (game == null) {
            error = "La partie reçue est illisible."
            return
        }
        val mine = start.hostSide.other
        clearOffers()
        match = LinkMatch(game, mine)
        vm.startLinked(
            config(mine, peerName.ifEmpty { start.hostName }, game.variant, start.minutes, start.moveSeconds),
            game, start.goldMs, start.blackMs, start.elapsedMs,
        )
        started++
    }

    private fun react(message: LinkMessage) {
        val current = match ?: return
        val reaction = current.receive(message)
        send(reaction.reply)
        when (val outcome = reaction.outcome) {
            is LinkMatch.Outcome.Moved -> {
                drawOffered = false
                vm.remoteMove(outcome.move, outcome.goldMs, outcome.blackMs)
            }
            LinkMatch.Outcome.Passed -> {
                drawOffered = false
                vm.remotePass()
            }
            LinkMatch.Outcome.Ended -> {
                drawOffered = false
                vm.linkedChanged()
            }
            LinkMatch.Outcome.DrawOffered -> drawOffered = true
            LinkMatch.Outcome.DrawRefused -> vm.linkedNotice("$peerName refuse la nulle.")
            // La reconnexion renverra la partie de l'hôte aux deux téléphones.
            LinkMatch.Outcome.OutOfStep -> lost()
            LinkMatch.Outcome.Ignored -> {}
        }
    }

    fun moved(move: Move, goldMs: Long, blackMs: Long) {
        send(match?.sent(move, goldMs, blackMs))
    }

    fun resign() {
        send(match?.resign())
    }

    fun flagFell() {
        send(match?.flagFell())
    }

    /** Pendule par coup : le temps de ce téléphone est écoulé. Vrai si la main est passée à l'autre. */
    fun passTurn(): Boolean {
        val message = match?.passTurn() ?: return false
        drawOffered = false
        send(message)
        return true
    }

    /** Vrai si la proposition est partie. */
    fun offerDraw(): Boolean {
        if (state != LinkState.CONNECTED) return false
        val offer = match?.offerDraw() ?: return false
        send(offer)
        return true
    }

    fun answerDraw(accept: Boolean) {
        drawOffered = false
        send(match?.answerDraw(accept))
    }

    fun rematch() {
        if (state != LinkState.CONNECTED || match?.game?.over != true || rematchMine) return
        rematchMine = true
        send(LinkMessage.Rematch)
        rematchIfAgreed()
    }

    /** L'hôte lance la revanche dès que les deux la veulent ; les couleurs changent. */
    private fun rematchIfAgreed() {
        if (!hosting || !rematchMine || !rematchTheirs) return
        val current = vm.config ?: return
        val mine = current.remoteSide ?: return
        newGame(mine, current.variant, current.minutes, current.moveSeconds)
    }

    private companion object {
        const val NOT_OPENED = "Impossible d'ouvrir la partie. Vérifiez que le Bluetooth est activé."
        const val NOT_REACHED =
            "Connexion impossible. Sur l'autre téléphone, touchez d'abord « Créer la partie », puis réessayez."
    }
}
