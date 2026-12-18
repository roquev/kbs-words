package com.kbs.words.ui.game

import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kbs.words.data.BluetoothPort
import com.kbs.words.data.Peer
import com.kbs.words.engine.Language
import com.kbs.words.engine.LinkCodec
import com.kbs.words.engine.LinkMessage
import com.kbs.words.engine.LinkMirror
import com.kbs.words.engine.LinkOutcome
import com.kbs.words.engine.LinkSeat
import com.kbs.words.engine.LinkWire
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import kotlin.random.Random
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
data class HostOptions(val language: Language, val turnSeconds: Int)

/**
 * La liaison avec l'autre téléphone : attente, connexion, envoi et réception. L'hôte fait autorité : il garde
 * le sac et les deux chevalets, vérifie chaque demande de l'invité et lui renvoie la partie, sans jamais lui
 * montrer ce qu'il n'a pas le droit de savoir. Après une coupure, la partie de l'hôte fait foi.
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

    /** Augmente à chaque partie ouverte : l'écran de connexion (ou de résultat) passe alors au plateau. */
    var started by mutableIntStateOf(0)
        private set
    var rematchMine by mutableStateOf(false)
        private set
    var rematchTheirs by mutableStateOf(false)
        private set

    /** L'invité a envoyé sa demande et attend la réponse de l'hôte. */
    var awaiting by mutableStateOf(false)
        private set
    var hosting = false
        private set

    /** Une partie a été ouverte : une coupure ne la perd pas, on peut se reconnecter. */
    var inGame = false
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

    val canPlay: Boolean get() = state == LinkState.CONNECTED && !awaiting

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
        if (inGame) state = LinkState.LOST
    }

    /** Quitte pour de bon et prévient l'autre téléphone. */
    fun quit() {
        send(LinkMessage.Bye)
        reset()
    }

    private fun reset() {
        shutdown()
        inGame = false
        options = null
        error = ""
        peerName = ""
        peerLeft = false
        clearRematch()
    }

    private fun clearRematch() {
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
        state = if (inGame) LinkState.LOST else LinkState.IDLE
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
        clearRematch()
        awaiting = false
        if (inGame) {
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
        awaiting = false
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
        try {
            when (message) {
                is LinkMessage.Hello -> greeted(message)
                is LinkMessage.Start -> if (!hosting) gameOpened(message)
                is LinkMessage.View -> if (!hosting) viewed(message)
                is LinkMessage.Refuse -> if (!hosting && awaiting) {
                    awaiting = false
                    vm.linkedRefused(message.text)
                }
                LinkMessage.Bye -> {
                    shutdown()
                    clearRematch()
                    peerLeft = true
                    if (inGame) {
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
                is LinkMessage.Play, is LinkMessage.Exchange, is LinkMessage.Pass, is LinkMessage.Resign ->
                    if (hosting) requested(message)
            }
        } catch (e: RuntimeException) {
            // Un message que cette partie ne peut pas suivre : on se reconnecte, l'hôte renverra la partie.
            lost()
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
        if (!inGame) {
            val chosen = options ?: return
            newGame(chosen)
        } else {
            // Retour après une coupure : la partie de l'hôte fait foi.
            clearRematch()
            val view = vm.viewForGuest() ?: return
            send(LinkMessage.Start(vm.turnSecondsInGame, view))
            vm.linkedChanged()
            started++
        }
    }

    private fun newGame(chosen: HostOptions) {
        clearRematch()
        val game = LinkMirror.newGame(chosen.language, myName, myProfile, peerName, Random.nextLong())
        inGame = true
        val attempt = generation
        // La partie n'est annoncée à l'invité qu'une fois le dictionnaire de l'hôte prêt à juger ses coups.
        vm.startLinked(game, chosen.turnSeconds, LinkSeat.HOST) {
            if (attempt == generation) {
                vm.viewForGuest()?.let { send(LinkMessage.Start(chosen.turnSeconds, it)) }
                started++
            }
        }
    }

    /** Invité : l'hôte ouvre la partie, ou la rouvre après une coupure. */
    private fun gameOpened(start: LinkMessage.Start) {
        val game = LinkMirror.adopt(start.view, LinkSeat.GUEST, myProfile)
        if (game == null) {
            error = "La partie reçue est illisible."
            return
        }
        clearRematch()
        awaiting = false
        inGame = true
        vm.startLinked(game, start.turnSeconds, LinkSeat.GUEST) { started++ }
    }

    /** Invité : l'hôte a joué, ou répond à la demande de l'invité. */
    private fun viewed(view: LinkMessage.View) {
        val game = LinkMirror.adopt(view.view, LinkSeat.GUEST, myProfile)
        if (game == null) {
            lost()
            return
        }
        val mine = awaiting
        awaiting = false
        vm.linkedView(game, mine)
    }

    /** Hôte : l'invité demande un coup. */
    private fun requested(message: LinkMessage) {
        when (val outcome = vm.hostReceive(message)) {
            LinkOutcome.Applied, LinkOutcome.OutOfStep -> send(vm.viewForGuest()?.let { LinkMessage.View(it) })
            is LinkOutcome.Refused -> send(LinkMessage.Refuse(outcome.text))
            LinkOutcome.Ignored -> {}
        }
    }

    /** Hôte : un tour vient d'être joué sur ce téléphone, l'invité doit en être informé. */
    fun publish() {
        if (!hosting || state != LinkState.CONNECTED) return
        send(vm.viewForGuest()?.let { LinkMessage.View(it) })
    }

    /** Invité : demande à l'hôte de jouer ce coup ; faux si la demande ne peut pas partir. */
    fun ask(message: LinkMessage): Boolean {
        if (hosting || state != LinkState.CONNECTED || awaiting) return false
        awaiting = true
        send(message)
        return true
    }

    fun rematch() {
        if (state != LinkState.CONNECTED || !vm.over || rematchMine) return
        rematchMine = true
        send(LinkMessage.Rematch)
        rematchIfAgreed()
    }

    /** L'hôte lance la revanche dès que les deux la veulent. */
    private fun rematchIfAgreed() {
        if (!hosting || !rematchMine || !rematchTheirs) return
        newGame(options ?: return)
    }

    private companion object {
        const val NOT_OPENED = "Impossible d'ouvrir la partie. Vérifiez que le Bluetooth est activé."
        const val NOT_REACHED =
            "Connexion impossible. Sur l'autre téléphone, touchez d'abord « Créer la partie », puis réessayez."
    }
}
