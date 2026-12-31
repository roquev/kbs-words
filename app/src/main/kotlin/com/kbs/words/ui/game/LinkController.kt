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
import com.kbs.words.engine.LinkRoom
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

/** Mode enregistré pour les parties jouées entre téléphones. */
const val LINK_MODE = "BLUETOOTH"

enum class LinkState { IDLE, WAITING, CONNECTING, CONNECTED, LOST }

/** Ce que l'hôte a choisi pour la partie. */
data class HostOptions(val language: Language, val turnSeconds: Int, val strictWords: Boolean = false)

/** Une ligne de la salle d'attente : un joueur et s'il est là. */
data class RosterLine(val name: String, val presence: LinkRoom.Presence = LinkRoom.Presence.HERE)

/**
 * La liaison entre les téléphones : attente, connexion, envoi et réception. L'hôte fait autorité : il garde le sac
 * et tous les chevalets, accueille jusqu'à trois invités, vérifie chaque demande de chacun et envoie à chacun la
 * partie vue de sa place, sans jamais lui montrer ce qu'il n'a pas le droit de savoir. Chaque invité n'est relié
 * qu'à l'hôte. Après une coupure, la partie de l'hôte fait foi : l'invité qui revient avec son nom la retrouve.
 */
class LinkController(private val vm: GameViewModel, val port: BluetoothPort, private val scope: CoroutineScope) {
    var state by mutableStateOf(LinkState.IDLE)
        private set
    var error by mutableStateOf("")
        private set

    /** Invité : le nom de l'hôte. */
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

    /** Hôte : les invités et leur état. Invité : les joueurs de la salle d'attente. */
    var roster by mutableStateOf<List<RosterLine>>(emptyList())
        private set

    /** Information de l'hôte à montrer à tous (par exemple un joueur déconnecté) ; vide s'il n'y en a pas. */
    var notice by mutableStateOf("")
        private set

    /** Hôte : le joueur absent dont c'est le tour, que toute la table attend ; vide sinon. */
    var stalledOn by mutableStateOf("")
        private set

    /** Hôte : tous les invités sont partis pour de bon. */
    var deserted by mutableStateOf(false)
        private set

    /** Nombre de joueurs de la partie (2 à 4). */
    var players by mutableIntStateOf(2)
        private set

    /** Une prise ouverte. Côté invité, il n'y en a qu'une, vers l'hôte. */
    private inner class Wire(val socket: BluetoothSocket) {
        val queue = Channel<LinkMessage>(Channel.UNLIMITED)
        var member: LinkRoom.Member? = null
        var closed = false
        var rematch = false
    }

    private var options: HostOptions? = null
    private var address = ""
    private var myName = ""
    private var myProfile = 0L
    private var mySeat = LinkSeat.GUEST
    private var server: BluetoothServerSocket? = null
    private var pending: BluetoothSocket? = null
    private var room: LinkRoom? = null
    private val wires = mutableListOf<Wire>()

    /** Change à chaque fermeture générale : les réponses d'une ancienne liaison sont ignorées. */
    private var session = 0

    val canPlay: Boolean get() = state == LinkState.CONNECTED && !awaiting

    /** Vrai quand la partie ne peut pas avancer et que l'écran de coupure doit s'afficher. */
    val broken: Boolean
        get() = if (hosting) state != LinkState.CONNECTED || stalledOn.isNotEmpty() || deserted else state != LinkState.CONNECTED

    /** Les autres joueurs, pour les phrases d'avertissement. */
    val others: String
        get() = if (hosting) names(roster.map { it.name }) else peerName.ifEmpty { "l'hôte" }

    /** Hôte, partie ouverte : plus aucun invité n'est connecté. */
    val alone: Boolean
        get() = hosting && inGame && roster.none { it.presence == LinkRoom.Presence.HERE }

    /** Hôte : ce qui empêche de commencer, ou null. */
    val startProblem: String? get() = room?.problem()

    /** Hôte : les invités sont assez nombreux pour que la salle soit pleine. */
    val roomFull: Boolean get() = room?.full() == true

    fun host(name: String, profile: Long, chosen: HostOptions) {
        reset()
        hosting = true
        options = chosen
        myName = name
        myProfile = profile
        room = LinkRoom(name)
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
        if (hosting) {
            if (server == null) listen()
        } else {
            connect()
        }
    }

    /** Renonce à l'attente ou à la connexion en cours. */
    fun cancel() {
        val r = room
        if (hosting && inGame && r != null) r.here.forEach { r.disconnected(it) }
        shutdown()
        if (inGame) state = LinkState.LOST
    }

    /** Quitte pour de bon et prévient les autres téléphones. */
    fun quit() {
        broadcast(LinkMessage.Bye)
        if (!hosting) post(wires.firstOrNull(), LinkMessage.Bye)
        reset()
    }

    private fun reset() {
        shutdown()
        inGame = false
        options = null
        room = null
        error = ""
        peerName = ""
        peerLeft = false
        roster = emptyList()
        notice = ""
        stalledOn = ""
        deserted = false
        players = 2
        clearRematch()
    }

    private fun clearRematch() {
        rematchMine = false
        rematchTheirs = false
        for (w in wires) w.rematch = false
    }

    // ---- Hôte : attendre, accueillir -----------------------------------------------------------------------

    private fun listen() {
        val attempt = session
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
        state = if (inGame) LinkState.CONNECTED else LinkState.WAITING
        refresh()
        scope.launch {
            // Une même prise d'écoute accueille les invités l'un après l'autre, puis ceux qui reviennent.
            while (server === listener) {
                val accepted = withContext(Dispatchers.IO) {
                    try {
                        listener.accept()
                    } catch (e: IOException) {
                        null
                    }
                } ?: break
                if (server !== listener || attempt != session) {
                    close(accepted)
                    break
                }
                open(accepted, attempt)
            }
            if (server === listener) {
                // L'attente s'est arrêtée sans qu'on l'ait demandée (Bluetooth éteint, par exemple).
                server = null
                close(listener)
                fail("L'attente a été interrompue.")
            }
        }
    }

    /** Hôte : un invité arrive, ou revient, avant ou pendant la partie. */
    private fun greeted(wire: Wire, hello: LinkMessage.Hello) {
        val r = room ?: return
        if (hello.version != LinkCodec.VERSION) {
            post(wire, LinkMessage.Refuse("Les téléphones n'ont pas la même version du jeu : mettez-les à jour."))
            post(wire, LinkMessage.Bye)
            release(wire)
            return
        }
        if (!r.started) {
            val member = r.admit(hello.name, hello.features)
            if (member == null) {
                post(wire, LinkMessage.Refuse("La partie est complète : 4 joueurs au plus."))
                post(wire, LinkMessage.Bye)
                release(wire)
                return
            }
            wire.member = member
            refresh()
            broadcast(LinkMessage.Room(r.names()))
        } else {
            val member = r.claim(hello.name)
            if (member == null) {
                post(wire, LinkMessage.Refuse("La partie a déjà commencé."))
                post(wire, LinkMessage.Bye)
                release(wire)
                return
            }
            // Retour après une coupure : la partie de l'hôte fait foi.
            wires.firstOrNull { it.member === member && it !== wire }?.let { release(it) }
            wire.member = member
            r.back(member)
            clearRematch()
            vm.viewFor(member.seat)?.let { post(wire, LinkMessage.Start(vm.turnSecondsInGame, it, member.seat, vm.strict)) }
            announce()
            refresh()
            vm.linkedChanged()
            started++
        }
    }

    /** Hôte : la salle est prête, on ouvre la partie. */
    fun start() {
        val r = room ?: return
        val chosen = options ?: return
        if (!hosting || inGame || r.problem() != null) return
        newGame(chosen, r.start())
    }

    /** Hôte : retire un invité de la salle d'attente. */
    fun remove(name: String) {
        val r = room ?: return
        if (inGame) return
        val wire = wires.firstOrNull { it.member?.name == name } ?: return
        val member = wire.member ?: return
        post(wire, LinkMessage.Refuse("L'hôte vous a retiré de la partie."))
        post(wire, LinkMessage.Bye)
        release(wire)
        r.leave(member)
        roomChanged()
    }

    /** Hôte : ne plus attendre ce joueur absent ; son tour est passé et la partie continue sans lui. */
    fun giveUp(name: String) {
        val r = room ?: return
        val member = r.away.firstOrNull { it.name == name } ?: return
        r.gone(member)
        roomChanged()
    }

    /** Hôte : vrai si le joueur à cette place n'est plus là pour de bon, donc que son tour est passé d'office. */
    fun skips(seat: Int): Boolean = hosting && room?.skips(seat) == true

    private fun newGame(chosen: HostOptions, guests: List<LinkRoom.Member>) {
        clearRematch()
        notice = ""
        val game = LinkMirror.newGame(chosen.language, myName, myProfile, guests.map { it.name }, Random.nextLong())
        inGame = true
        players = game.players.size
        state = LinkState.CONNECTED
        val attempt = session
        // La partie n'est annoncée aux invités qu'une fois le dictionnaire de l'hôte prêt à juger leurs coups.
        vm.startLinked(game, chosen.turnSeconds, LinkSeat.HOST, chosen.strictWords) {
            if (attempt == session) {
                for (w in wires.toList()) {
                    val m = w.member ?: continue
                    if (m.presence == LinkRoom.Presence.HERE) {
                        vm.viewFor(m.seat)?.let { post(w, LinkMessage.Start(chosen.turnSeconds, it, m.seat, chosen.strictWords)) }
                    }
                }
                announce()
                refresh()
                started++
            }
        }
    }

    /** Hôte : un tour vient d'être joué (ici ou chez un invité), chacun doit recevoir la partie vue de sa place. */
    fun publish() {
        if (!hosting) return
        for (w in wires.toList()) {
            val m = w.member ?: continue
            if (m.presence == LinkRoom.Presence.HERE && m.seat >= 0) {
                vm.viewFor(m.seat)?.let { post(w, LinkMessage.View(it)) }
            }
        }
        refresh()
    }

    /** Hôte : quelqu'un est arrivé, parti ou revenu. */
    private fun roomChanged() {
        val r = room ?: return
        if (!r.started) {
            refresh()
            broadcast(LinkMessage.Room(r.names()))
        } else {
            announce()
            refresh()
            vm.hostRecheck()
        }
    }

    /** Hôte : une prise s'est fermée sans que personne l'ait demandé. */
    private fun dropped(wire: Wire) {
        val member = wire.member
        release(wire)
        val r = room
        if (member != null && r != null) {
            if (r.started) r.disconnected(member) else r.leave(member)
        }
        roomChanged()
    }

    private fun farewell(wire: Wire, member: LinkRoom.Member) {
        release(wire)
        val r = room ?: return
        if (r.started) r.gone(member) else r.leave(member)
        roomChanged()
    }

    /** Hôte : les noms des absents et des partis, à montrer à tous. */
    private fun announce() {
        val text = noticeText()
        if (text == notice) return
        notice = text
        broadcast(LinkMessage.Notice(text))
    }

    private fun noticeText(): String {
        val r = room ?: return ""
        if (!r.started) return ""
        val parts = ArrayList<String>()
        val away = r.away.map { it.name }
        if (away.size == 1) parts.add("${away[0]} est déconnecté : on l'attend.")
        if (away.size > 1) parts.add("${names(away)} sont déconnectés : on les attend.")
        val gone = r.members.filter { it.presence == LinkRoom.Presence.GONE }.map { it.name }
        if (gone.size == 1) parts.add("${gone[0]} a quitté la partie : son tour est passé.")
        if (gone.size > 1) parts.add("${names(gone)} ont quitté la partie : leurs tours sont passés.")
        return parts.joinToString(" ")
    }

    private fun refresh() {
        val r = room
        if (!hosting || r == null) return
        roster = r.members.map { RosterLine(it.name, it.presence) }
        val seat = vm.turnSeat()
        val away = r.byseat(seat)?.takeIf { it.presence == LinkRoom.Presence.AWAY }
        stalledOn = away?.name.orEmpty()
        deserted = r.deserted()
    }

    private fun names(list: List<String>): String = when (list.size) {
        0 -> ""
        1 -> list[0]
        else -> list.dropLast(1).joinToString(", ") + " et " + list.last()
    }

    // ---- Invité : se connecter -------------------------------------------------------------------------------

    private fun connect() {
        val attempt = session
        error = ""
        val target = try {
            port.socketTo(address)
        } catch (e: IOException) {
            fail(NOT_REACHED)
            return
        } catch (e: RuntimeException) {
            fail(NOT_REACHED)
            return
        }
        pending = target
        state = LinkState.CONNECTING
        scope.launch {
            val reached = withContext(Dispatchers.IO) {
                try {
                    target.connect()
                    true
                } catch (e: IOException) {
                    false
                } catch (e: SecurityException) {
                    false
                }
            }
            if (attempt != session) {
                close(target)
            } else if (reached) {
                pending = null
                state = LinkState.CONNECTED
                error = ""
                open(target, attempt)
            } else {
                close(target)
                pending = null
                fail(NOT_REACHED)
            }
        }
    }

    private fun fail(reason: String) {
        // Avant la partie, tout s'arrête (les invités déjà arrivés sont renvoyés) ; pendant la partie, on peut revenir.
        if (!inGame) shutdown()
        error = reason
        state = if (inGame) LinkState.LOST else LinkState.IDLE
    }

    // ---- Les prises ------------------------------------------------------------------------------------------

    private fun open(opened: BluetoothSocket, attempt: Int) {
        val wire = Wire(opened)
        wires.add(wire)
        scope.launch(Dispatchers.IO) {
            try {
                for (message in wire.queue) LinkWire.write(opened.outputStream, message)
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
                        withContext(Dispatchers.Main) { if (!wire.closed && attempt == session) handle(wire, message) }
                    }
                } catch (e: IOException) {
                    // Fin de la liaison.
                }
            }
            if (!wire.closed && attempt == session) {
                if (hosting) dropped(wire) else lost()
            }
        }
        post(wire, LinkMessage.Hello(LinkCodec.VERSION, myName, LinkCodec.FEATURES))
    }

    /** Ferme une prise ; les derniers messages en attente partent avant la fermeture. */
    private fun release(wire: Wire) {
        if (wire.closed) return
        wire.closed = true
        wire.queue.close()
        wires.remove(wire)
        scope.launch {
            delay(1_500)
            close(wire.socket)
        }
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

    /** Ferme tout. */
    private fun shutdown() {
        session++
        val listener = server
        server = null
        close(listener)
        close(pending)
        pending = null
        for (w in wires.toList()) release(w)
        state = LinkState.IDLE
        awaiting = false
    }

    private fun close(what: Closeable?) {
        try {
            what?.close()
        } catch (e: IOException) {
            // Déjà fermé.
        }
    }

    private fun post(wire: Wire?, message: LinkMessage) {
        if (wire != null && !wire.closed) wire.queue.trySend(message)
    }

    /** À tous ceux qui sont connectés et reconnus. */
    private fun broadcast(message: LinkMessage) {
        for (w in wires.toList()) {
            if (w.member?.presence == LinkRoom.Presence.HERE) post(w, message)
        }
    }

    // ---- Messages reçus --------------------------------------------------------------------------------------

    private fun handle(wire: Wire, message: LinkMessage) {
        try {
            if (hosting) hostHandle(wire, message) else guestHandle(message)
        } catch (e: RuntimeException) {
            // Un message que cette partie ne peut pas suivre : cette prise est coupée, l'invité peut revenir.
            if (hosting) dropped(wire) else lost()
        }
    }

    private fun hostHandle(wire: Wire, message: LinkMessage) {
        val member = wire.member
        if (message is LinkMessage.Hello) {
            if (member == null) greeted(wire, message)
            return
        }
        if (member == null) return
        when (message) {
            is LinkMessage.Play, is LinkMessage.Exchange, is LinkMessage.Pass, is LinkMessage.Resign -> requested(wire, member, message)
            LinkMessage.Rematch -> {
                wire.rematch = true
                rematchTheirs = true
                rematchIfAgreed()
            }
            LinkMessage.Bye -> farewell(wire, member)
            else -> {}
        }
    }

    private fun guestHandle(message: LinkMessage) {
        when (message) {
            is LinkMessage.Hello -> greetedByHost(message)
            is LinkMessage.Start -> gameOpened(message)
            is LinkMessage.View -> viewed(message)
            is LinkMessage.Room -> roster = message.names.map { RosterLine(it) }
            is LinkMessage.Notice -> notice = message.text
            is LinkMessage.Refuse -> if (awaiting) {
                awaiting = false
                vm.linkedRefused(message.text)
            } else {
                error = message.text
            }
            LinkMessage.Bye -> {
                shutdown()
                clearRematch()
                peerLeft = true
                if (inGame) {
                    state = LinkState.LOST
                    vm.linkedChanged()
                } else if (error.isEmpty()) {
                    error = "$peerName a quitté."
                }
            }
            LinkMessage.Rematch -> rematchTheirs = true
            else -> {}
        }
    }

    private fun greetedByHost(hello: LinkMessage.Hello) {
        if (hello.version != LinkCodec.VERSION) {
            quit()
            error = "Les téléphones n'ont pas la même version du jeu : mettez-les à jour."
            return
        }
        // Deux noms identiques rendraient la partie illisible.
        peerName = if (hello.name == myName) "${hello.name} (2)" else hello.name
    }

    /** Invité : l'hôte ouvre la partie, ou la rouvre après une coupure. */
    private fun gameOpened(start: LinkMessage.Start) {
        val game = LinkMirror.adopt(start.view, start.seat, myProfile)
        if (game == null) {
            error = "La partie reçue est illisible."
            return
        }
        mySeat = start.seat
        // Le nom que l'hôte m'a donné : c'est lui qu'il reconnaîtra si je dois revenir.
        myName = game.players[mySeat].name
        players = game.players.size
        clearRematch()
        awaiting = false
        inGame = true
        notice = ""
        roster = emptyList()
        vm.startLinked(game, start.turnSeconds, mySeat, start.strict) { started++ }
    }

    /** Invité : l'hôte a joué, ou répond à la demande de l'invité. */
    private fun viewed(view: LinkMessage.View) {
        val game = LinkMirror.adopt(view.view, mySeat, myProfile)
        if (game == null) {
            lost()
            return
        }
        players = game.players.size
        val mine = awaiting
        awaiting = false
        vm.linkedView(game, mine)
    }

    /** Hôte : un invité demande un coup. */
    private fun requested(wire: Wire, member: LinkRoom.Member, message: LinkMessage) {
        when (val outcome = vm.hostReceive(member.seat, message)) {
            LinkOutcome.Applied -> publish()
            LinkOutcome.OutOfStep -> vm.viewFor(member.seat)?.let { post(wire, LinkMessage.View(it)) }
            is LinkOutcome.Refused -> post(wire, LinkMessage.Refuse(outcome.text))
            LinkOutcome.Ignored -> {}
        }
    }

    /** Invité : demande à l'hôte de jouer ce coup ; faux si la demande ne peut pas partir. */
    fun ask(message: LinkMessage): Boolean {
        if (hosting || state != LinkState.CONNECTED || awaiting) return false
        awaiting = true
        post(wires.firstOrNull(), message)
        return true
    }

    fun rematch() {
        if (state != LinkState.CONNECTED || !vm.over || rematchMine) return
        rematchMine = true
        if (hosting) broadcast(LinkMessage.Rematch) else post(wires.firstOrNull(), LinkMessage.Rematch)
        rematchIfAgreed()
    }

    /** L'hôte lance la revanche dès que lui-même et tous ceux qui sont encore connectés la veulent. */
    private fun rematchIfAgreed() {
        if (!hosting || !rematchMine) return
        val r = room ?: return
        val ready = wires.filter { it.member?.presence == LinkRoom.Presence.HERE }
        if (ready.isEmpty() || !ready.all { it.rematch }) return
        val chosen = options ?: return
        val members = r.restart() ?: return
        newGame(chosen, members)
    }

    private companion object {
        const val NOT_OPENED = "Impossible d'ouvrir la partie. Vérifiez que le Bluetooth est activé."
        const val NOT_REACHED =
            "Connexion impossible. Sur l'autre téléphone, touchez d'abord « Créer la partie », puis réessayez."
    }
}
