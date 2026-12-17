package com.kbs.dames.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.LinkMessage
import com.kbs.dames.engine.Move
import com.kbs.dames.engine.RemoteRules
import com.kbs.dames.engine.SaveCodec
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import com.kbs.dames.net.BluetoothLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * OFF : pas de liaison. WAITING : partie créée, en attente. CONNECTING : on rejoint.
 * CONNECTED : on joue. LOST : liaison coupée pendant une partie, qui est gardée.
 */
enum class LinkPhase { OFF, WAITING, CONNECTING, CONNECTED, LOST }

/** Réglages choisis par celui qui crée la partie. */
data class HostSetup(val variant: Variant, val side: Side, val minutes: Int, val moveSeconds: Int)

/** Conduit une partie entre deux téléphones. Celui qui crée la partie fait foi. */
class BluetoothMatch(private val vm: GameViewModel, private val scope: CoroutineScope) : BluetoothLink.Events {
    var phase by mutableStateOf(LinkPhase.OFF)
        private set
    var opponent by mutableStateOf("")
        private set
    var notice by mutableStateOf("")
        private set
    /** Vrai quand le damier doit s'afficher ; remis à faux par [boardShown]. */
    var openBoard by mutableStateOf(false)
        private set
    var drawReceived by mutableStateOf(false)
        private set
    var drawSent by mutableStateOf(false)
        private set
    var rematchReceived by mutableStateOf(false)
        private set
    var rematchSent by mutableStateOf(false)
        private set

    var isHost = false
        private set
    private var link: BluetoothLink? = null
    private var adapter: BluetoothAdapter? = null
    private var device: BluetoothDevice? = null
    private var setup: HostSetup? = null
    private var myName = "Joueur"
    private var myProfile = 0L
    private var matchId = ""

    val connected: Boolean get() = phase == LinkPhase.CONNECTED

    /** Une partie avec l'autre téléphone existe, même si la liaison est coupée. */
    private val inMatch: Boolean get() = matchId.isNotEmpty()

    fun host(adapter: BluetoothAdapter, setup: HostSetup, name: String, profile: Long) {
        quit()
        isHost = true
        this.adapter = adapter
        this.setup = setup
        myName = LinkMessage.cleanName(name)
        myProfile = profile
        listen()
    }

    fun join(device: BluetoothDevice, name: String, profile: Long) {
        quit()
        isHost = false
        this.device = device
        myName = LinkMessage.cleanName(name)
        myProfile = profile
        dial()
    }

    fun reconnect() {
        if (phase != LinkPhase.LOST) return
        if (isHost) listen() else dial()
    }

    private fun listen() {
        link?.close()
        val a = adapter ?: return
        notice = ""
        if (!inMatch) phase = LinkPhase.WAITING
        link = BluetoothLink(scope, this).also { it.host(a) }
    }

    private fun dial() {
        link?.close()
        val d = device ?: return
        notice = if (inMatch) "Reconnexion…" else ""
        if (!inMatch) phase = LinkPhase.CONNECTING
        link = BluetoothLink(scope, this).also { it.join(d) }
    }

    /** Quitte la partie et ferme la liaison. */
    fun quit() {
        link?.close(if (inMatch) LinkMessage.Leave.encode() else null)
        link = null
        matchId = ""
        phase = LinkPhase.OFF
        notice = ""
        openBoard = false
        clearOffers()
    }

    /** L'application se ferme. */
    fun abort() {
        link?.abort()
        link = null
    }

    fun boardShown() {
        openBoard = false
    }

    private fun clearOffers() {
        drawReceived = false
        drawSent = false
        rematchReceived = false
        rematchSent = false
    }

    private fun send(message: LinkMessage) {
        if (connected) link?.send(message.encode())
    }

    fun sendMove(ply: Int, move: Move, moverMs: Long) {
        // Jouer au lieu de répondre à une proposition de nulle, c'est la refuser.
        if (drawReceived) answerDraw(false)
        send(LinkMessage.Played(ply, SaveCodec.encodeMove(move), moverMs))
    }

    fun sendResign() = send(LinkMessage.Resign)

    fun sendTimeout() = send(LinkMessage.Timeout)

    fun offerDraw() {
        if (!connected || vm.game?.over != false) return
        if (drawReceived) {
            answerDraw(true)
        } else if (!drawSent) {
            drawSent = true
            send(LinkMessage.DrawOffer)
        }
    }

    fun answerDraw(accept: Boolean) {
        drawReceived = false
        if (vm.game?.over != false) return
        send(LinkMessage.DrawReply(accept))
        if (accept) vm.endRemote { it.agreeDraw() }
    }

    fun offerRematch() {
        if (!connected || vm.game?.over != true) return
        if (rematchReceived) {
            answerRematch(true)
        } else if (!rematchSent) {
            rematchSent = true
            send(LinkMessage.RematchOffer)
        }
    }

    fun answerRematch(accept: Boolean) {
        rematchReceived = false
        send(LinkMessage.RematchReply(accept))
        if (accept && isHost && connected) newGame()
    }

    override fun connected(link: BluetoothLink) {
        if (link !== this.link || isHost) return
        val game = vm.game?.takeIf { inMatch }
        link.send(LinkMessage.Hello(LinkMessage.VERSION, myName, matchId, game?.let(SaveCodec::encode) ?: "").encode())
    }

    override fun received(link: BluetoothLink, text: String) {
        if (link !== this.link) return
        val message = LinkMessage.decode(text) ?: return
        when (message) {
            is LinkMessage.Hello -> if (isHost) welcome(message)
            is LinkMessage.Start -> if (!isHost) adopt(message)
            LinkMessage.Leave -> opponentLeft()
            else -> if (connected) during(message)
        }
    }

    private fun during(message: LinkMessage) {
        val game = vm.game ?: return
        val remote = vm.config?.localSide?.other ?: return
        when (message) {
            is LinkMessage.Played -> {
                if (game.over) return
                val move = RemoteRules.move(game, remote, message)
                if (move != null) {
                    drawSent = false
                    vm.applyRemote(move, message.moverMs)
                } else if (message.ply >= game.moves.size) {
                    resynchronise()
                }
            }
            LinkMessage.Resign -> vm.endRemote { it.resign(remote) }
            LinkMessage.Timeout -> vm.endRemote { it.timeout(remote) }
            LinkMessage.DrawOffer -> if (!game.over) {
                if (drawSent) answerDraw(true) else drawReceived = true
            }
            is LinkMessage.DrawReply -> if (drawSent) {
                drawSent = false
                if (message.accepted) vm.endRemote { it.agreeDraw() } else vm.tell("$opponent refuse la nulle.")
            }
            LinkMessage.RematchOffer -> if (game.over) {
                if (!rematchSent) rematchReceived = true else if (isHost) newGame()
            }
            is LinkMessage.RematchReply -> {
                rematchSent = false
                if (!message.accepted) vm.tell("$opponent ne veut pas de revanche.") else if (isHost && game.over) newGame()
            }
            else -> Unit
        }
    }

    private fun welcome(hello: LinkMessage.Hello) {
        if (hello.version != LinkMessage.VERSION) {
            fail("Les deux téléphones n'ont pas la même version de KBS DAMES.")
            return
        }
        opponent = hello.name
        val current = vm.game
        val config = vm.config
        if (inMatch && current != null && config != null) {
            // Reprise après une coupure.
            var game: Game = current
            if (hello.matchId == matchId) SaveCodec.decode(hello.game)?.let { game = RemoteRules.merge(current, it) }
            vm.startRemote(
                config.copy(
                    goldName = if (config.localSide == Side.GOLD) config.goldName else opponent,
                    blackName = if (config.localSide == Side.BLACK) config.blackName else opponent,
                ),
                game, vm.goldMs, vm.blackMs,
            )
            sendStart()
            began()
        } else {
            newGame()
        }
    }

    private fun newGame() {
        val s = setup ?: return
        matchId = UUID.randomUUID().toString()
        val config = configFor(s.variant, s.side, s.minutes, s.moveSeconds, myName, opponent, s.side)
        vm.startRemote(config, Game(s.variant), config.timeMs, config.timeMs)
        sendStart()
        began()
    }

    private fun sendStart() {
        val config = vm.config ?: return
        val game = vm.game ?: return
        val hostSide = config.localSide ?: return
        link?.send(
            LinkMessage.Start(
                matchId, myName, hostSide, config.minutes, config.moveSeconds, vm.goldMs, vm.blackMs, SaveCodec.encode(game),
            ).encode(),
        )
    }

    private fun adopt(start: LinkMessage.Start) {
        val game = SaveCodec.decode(start.game)
        if (game == null) {
            fail("La partie reçue est illisible.")
            return
        }
        matchId = start.matchId
        opponent = start.hostName
        val config = configFor(
            game.variant, start.hostSide, start.minutes, start.moveSeconds, start.hostName, myName, start.hostSide.other,
        )
        vm.startRemote(config, game, start.goldMs, start.blackMs)
        began()
    }

    private fun configFor(
        variant: Variant, hostSide: Side, minutes: Int, moveSeconds: Int, hostName: String, guestName: String, local: Side,
    ) = MatchConfig(
        "BLUETOOTH", variant, 0, null,
        if (hostSide == Side.GOLD) hostName else guestName,
        if (hostSide == Side.BLACK) hostName else guestName,
        if (local == Side.GOLD) myProfile else 0,
        if (local == Side.BLACK) myProfile else 0,
        minutes, moveSeconds = moveSeconds, localSide = local, linkId = matchId,
    )

    private fun began() {
        phase = LinkPhase.CONNECTED
        notice = ""
        clearOffers()
        openBoard = true
    }

    /** Les deux damiers ne correspondent plus : on se reconnecte pour repartir de la même position. */
    private fun resynchronise() {
        link?.close()
        link = null
        clearOffers()
        phase = LinkPhase.LOST
        if (isHost) listen() else retrySoon()
    }

    private fun retrySoon() {
        scope.launch {
            delay(2_500)
            if (phase == LinkPhase.LOST && link == null) dial()
        }
    }

    private fun opponentLeft() {
        val name = opponent
        link?.close()
        link = null
        matchId = ""
        phase = LinkPhase.OFF
        clearOffers()
        notice = "$name a quitté la partie."
    }

    private fun fail(reason: String) {
        link?.close()
        link = null
        matchId = ""
        phase = LinkPhase.OFF
        clearOffers()
        notice = reason
    }

    override fun lost(link: BluetoothLink, wasConnected: Boolean) {
        if (link !== this.link) return
        this.link = null
        clearOffers()
        if (inMatch) {
            phase = LinkPhase.LOST
            when {
                !wasConnected -> notice = "Reconnexion impossible. Rapprochez les téléphones, puis réessayez."
                // Celui qui a créé la partie attend le retour ; l'autre tente une fois tout seul.
                isHost -> listen()
                else -> {
                    notice = ""
                    retrySoon()
                }
            }
        } else {
            phase = LinkPhase.OFF
            notice = if (isHost) {
                "La partie n'a pas pu être ouverte. Vérifiez que le Bluetooth est activé."
            } else {
                "Connexion impossible : l'adversaire doit d'abord toucher « Créer la partie »."
            }
        }
    }
}
