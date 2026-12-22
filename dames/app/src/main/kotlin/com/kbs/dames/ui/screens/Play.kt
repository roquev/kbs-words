package com.kbs.dames.ui.screens

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Side
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.LinkState
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.BoardStyle
import com.kbs.dames.ui.components.BoardView
import com.kbs.dames.ui.components.Confirm
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.Header
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.stoneBackground
import com.kbs.dames.ui.theme.LocalPalette

fun boardStyle(app: AppViewModel) = BoardStyle(
    coordinates = app.settings.coordinates,
    pieceScale = app.settings.pieceScale,
    animations = app.settings.animations,
    aids = app.settings.aids,
)

fun clockText(ms: Long, tenths: Boolean = false): String {
    if (tenths) {
        // Pendule très courte : les dixièmes de seconde comptent.
        val t = (ms + 99) / 100
        return "${t / 10},${t % 10} s"
    }
    val seconds = (ms + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** Liste des coups par ligne ; une main passée (temps par coup écoulé) est signalée. */
private fun moveRows(game: Game): List<String> {
    val tokens = ArrayList<Pair<Side?, String>>()
    var next = 0
    for (i in 0..game.moves.size) {
        while (next < game.passes.size && game.passes[next] == i) {
            tokens.add(null to "(temps écoulé)")
            next++
        }
        // positions[i].turn est le camp qui a joué le coup i, même après une main passée.
        if (i < game.moves.size) tokens.add(game.positions[i].turn to game.moves[i].toString())
    }
    val rows = ArrayList<String>()
    val row = StringBuilder()
    var number = 0
    fun flush() {
        if (row.isNotEmpty()) rows.add(row.toString())
        row.setLength(0)
    }
    for ((side, text) in tokens) {
        if (side == game.variant.first || row.isEmpty()) {
            flush()
            number++
            row.append("$number. ")
        } else {
            row.append("    ")
        }
        row.append(text)
    }
    flush()
    return rows
}

@Composable
private fun PlayerBar(vm: GameViewModel, game: Game, side: Side) {
    val p = LocalPalette.current
    // La partie est modifiable : lire le compteur d'évènements force la mise à jour de ce bloc.
    vm.revision
    val config = vm.config ?: return
    val turn = !game.over && game.turn == side
    val taken = game.start.count(side.other) - game.position.count(side.other)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PieceIcon(if (side == Side.GOLD) Piece.GOLD_MAN else Piece.BLACK_MAN, 30)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val name = if (config.linked && side != config.remoteSide) "${config.name(side)} (vous)" else config.name(side)
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                val state = when {
                    turn && vm.thinking -> "Réfléchit…"
                    turn -> "Au trait"
                    else -> "${game.position.count(side)} pièces"
                }
                Text("$state · prises : $taken", color = if (turn) p.bright else p.muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (config.timed) {
                val left = if (side == Side.GOLD) vm.goldMs else vm.blackMs
                val shortClock = config.moveSeconds in 1..10
                val alarm = if (config.moveSeconds > 0) minOf(5_000L, config.timeMs / 3) else 5_000L
                Text(
                    clockText(left, shortClock),
                    style = MaterialTheme.typography.headlineSmall,
                    color = when {
                        turn && left <= alarm -> Color(0xFFE0483A)
                        turn -> p.champagne
                        else -> p.muted
                    },
                )
            }
        }
    }
}

@Composable
fun PlayScreen(app: AppViewModel, vm: GameViewModel) {
    val p = LocalPalette.current
    val revision = vm.revision
    val game = vm.game
    val config = vm.config
    if (game == null || config == null) {
        LaunchedEffect(Unit) { app.home() }
        return
    }
    val view = LocalView.current
    val moves = game.moves.size
    LaunchedEffect(moves) {
        if (app.settings.vibration && game.moves.lastOrNull()?.isCapture == true) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        vm.enter()
        // Mise en veille ou appel : la partie est mise en pause et sauvegardée.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            vm.leave()
        }
    }

    var confirm by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(false) }

    val link = vm.link
    val linked = config.linked
    // L'écran reste allumé pendant qu'on attend le coup de l'autre téléphone.
    DisposableEffect(linked) {
        view.keepScreenOn = linked
        onDispose { view.keepScreenOn = false }
    }
    fun quitLink() {
        link.quit()
        app.home()
    }
    fun leaveScreen() {
        when {
            !linked -> app.back()
            game.over || link.peerLeft -> quitLink()
            else -> confirm = "quit"
        }
    }
    BackHandler(enabled = linked) { leaveScreen() }

    val bottom = if (vm.board()?.flipped == true) Side.BLACK else Side.GOLD

    @Composable
    fun boardArea(modifier: Modifier) {
        vm.revision
        val board = vm.board() ?: return
        Box(modifier, contentAlignment = Alignment.Center) {
            when {
                linked && game.result == null && link.state != LinkState.CONNECTED -> LinkBreak(vm) { quitLink() }
                vm.paused -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Partie en pause", style = MaterialTheme.typography.headlineSmall, color = p.champagne)
                    GoldButton("Reprendre", { vm.unpause() })
                }
                vm.handoff -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Passez le téléphone à ${config.name(game.turn)}", style = MaterialTheme.typography.titleLarge, color = p.champagne)
                    GoldButton("Je suis prêt", { vm.acceptHandoff() })
                }
                else -> BoardView(board, boardStyle(app), Modifier.fillMaxSize(), vm::tap)
            }
        }
    }

    @Composable
    fun controls() {
        vm.revision
        val board = vm.board() ?: return
        val moves = game.moves.size
        val result = game.result
        if (result != null) {
            Panel {
                Text(result.label, style = MaterialTheme.typography.titleLarge, color = p.champagne)
                for (t in vm.newTrophies) Text("Nouveau trophée : ${t.title}", color = p.bright)
                if (config.undone) {
                    Text("Partie avec retour en arrière : elle n'est pas comptée dans les statistiques.", color = p.muted)
                }
                if (vm.recordId > 0 && !linked) {
                    GoldButton("Analyser la partie", { app.replace(Screen.Review(vm.recordId)) }, Modifier.fillMaxWidth())
                }
                if (linked) {
                    when {
                        link.peerLeft -> Text("${link.peerName} a quitté la partie.", color = p.muted)
                        link.state == LinkState.WAITING -> Text("En attente de ${link.peerName}…", color = p.muted)
                        link.state == LinkState.CONNECTING -> Text("Reconnexion…", color = p.muted)
                        link.state != LinkState.CONNECTED -> FrameButton("Reconnecter", { link.reconnect() }, Modifier.fillMaxWidth())
                        link.rematchMine -> Text("Revanche proposée : attendez la réponse.", color = p.muted)
                        link.rematchTheirs -> {
                            Text("${link.peerName} propose une revanche.", color = p.bright)
                            GoldButton("Accepter la revanche", { link.rematch() }, Modifier.fillMaxWidth())
                        }
                        else -> GoldButton("Revanche", { link.rematch() }, Modifier.fillMaxWidth())
                    }
                    FrameButton("Quitter", { quitLink() }, Modifier.fillMaxWidth())
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (config.mode != "TOURNAMENT") {
                        FrameButton("Revanche", { vm.start(config, if (config.mode == "PRACTICE") game.start else null) }, Modifier.weight(1f))
                    } else {
                        FrameButton("Voir le tournoi", { app.back() }, Modifier.weight(1f))
                    }
                    FrameButton("Accueil", { app.home() }, Modifier.weight(1f))
                }
            }
        } else if (linked) {
            val connected = link.state == LinkState.CONNECTED
            val status = vm.message.ifEmpty {
                when {
                    !connected -> ""
                    game.turn == config.remoteSide -> "Au tour de ${link.peerName}…"
                    else -> "À vous de jouer."
                }
            }
            if (status.isNotEmpty()) Text(status, color = p.bright)
            if (board.path.isNotEmpty()) FrameButton("Annuler", { vm.cancelSelection() }, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameButton("Nulle", { confirm = "draw" }, Modifier.weight(1f), connected && (link.match?.myOffer ?: -1) < 0)
                FrameButton("Abandon", { confirm = "resign" }, Modifier.weight(1f), connected)
            }
        } else if (config.spectate) {
            Text(
                vm.message.ifEmpty {
                    if (vm.paused) "En pause." else "Deux Grands Maîtres jouent l'un contre l'autre. Touchez « Pourquoi ? » après un coup."
                },
                color = if (vm.message.isNotEmpty()) p.bright else p.muted,
            )
            vm.explanation?.let { Panel { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            Text("Allure (« Rapide » raccourcit la réflexion)", color = p.muted, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((i, label) in listOf("Lent", "Normal", "Rapide").withIndex()) {
                    if (vm.pace == i) GoldButton(label, { vm.choosePace(i) }, Modifier.weight(1f))
                    else FrameButton(label, { vm.choosePace(i) }, Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameButton(if (vm.paused) "Reprendre" else "Pause", { if (vm.paused) vm.unpause() else vm.pause() }, Modifier.weight(1f))
                FrameButton("Arrière", { vm.undo() }, Modifier.weight(1f), vm.paused && vm.canUndo)
                FrameButton("Pourquoi ?", { vm.explain() }, Modifier.weight(1f), moves > 0)
            }
            Text("« Arrière » est possible pendant la pause : la partie reprend ensuite depuis cette position.", color = p.muted, style = MaterialTheme.typography.bodyMedium)
        } else {
            if (vm.message.isNotEmpty()) Text(vm.message, color = p.bright)
            vm.explanation?.let { Panel { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (board.path.isNotEmpty()) FrameButton("Annuler", { vm.cancelSelection() }, Modifier.weight(1f))
                if (app.settings.aids && config.mode != "TOURNAMENT") FrameButton("Conseil", { vm.askHint() }, Modifier.weight(1f), !vm.aiTurn)
                if (config.aiSide != null && app.settings.aids && moves > 0 && game.positions[moves - 1].turn == config.aiSide) {
                    FrameButton("Pourquoi ?", { vm.explain() }, Modifier.weight(1f))
                }
                FrameButton("Pause", { vm.pause() }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameButton("Nulle", { confirm = "draw" }, Modifier.weight(1f))
                FrameButton("Abandon", { confirm = "resign" }, Modifier.weight(1f), !vm.aiTurn)
                if (config.mode != "TOURNAMENT") FrameButton("Rejouer", { confirm = "restart" }, Modifier.weight(1f))
            }
            if (config.mode != "TOURNAMENT") {
                FrameButton(
                    "◀ Arrière : revenir au coup précédent",
                    { if (config.undone) vm.undo() else confirm = "undo" },
                    Modifier.fillMaxWidth(), vm.canUndo,
                )
            }
        }
        FrameButton(if (history) "Masquer les coups" else "Coups joués ($moves)", { history = !history }, Modifier.fillMaxWidth())
        if (history) {
            val lines = moveRows(game)
            Text(if (lines.isEmpty()) "Aucun coup pour l'instant." else lines.joinToString("\n"), color = p.muted)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().stoneBackground(p).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth > maxHeight
        val edge = if (app.settings.largeBoard) 4.dp else 18.dp
        if (wide) {
            Row(Modifier.fillMaxSize().padding(edge)) {
                boardArea(Modifier.fillMaxHeight().aspectRatio(1f))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Header(game.variant.label, ::leaveScreen) { FrameButton("Décor", { app.go(Screen.Looks) }) }
                    PlayerBar(vm, game, bottom.other)
                    PlayerBar(vm, game, bottom)
                    controls()
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Header(game.variant.label, ::leaveScreen) { FrameButton("Décor", { app.go(Screen.Looks) }) }
                Column(Modifier.padding(horizontal = 10.dp)) { PlayerBar(vm, game, bottom.other) }
                boardArea(Modifier.fillMaxWidth().padding(horizontal = edge, vertical = 6.dp).aspectRatio(1f))
                Column(Modifier.padding(horizontal = 10.dp).heightIn(min = 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerBar(vm, game, bottom)
                    controls()
                }
            }
        }
    }

    if (link.drawOffered && linked && !game.over) {
        Confirm(
            "Partie nulle ?", "${link.peerName} propose la nulle.", "Accepter",
            { vm.answerDraw(true) }, { vm.answerDraw(false) }, no = "Refuser",
        )
    }

    when (confirm) {
        "quit" -> Confirm(
            "Quitter la partie ?", "La liaison sera coupée et la partie ne sera pas enregistrée.", "Quitter",
            { confirm = ""; quitLink() }, { confirm = "" },
        )
        "resign" -> Confirm(
            "Abandonner ?",
            if (linked) "Vous perdez la partie." else "${config.name(game.turn)} perd la partie.", "Abandonner",
            { confirm = ""; vm.resign(game.turn) }, { confirm = "" },
        )
        "undo" -> Confirm(
            "Revenir en arrière ?",
            "Vous pourrez rejouer autrement, autant de fois que vous voulez, jusqu'au premier coup. " +
                "Une partie avec retour en arrière n'est pas comptée dans les statistiques.",
            "Revenir", { confirm = ""; vm.undo() }, { confirm = "" },
        )
        "restart" -> Confirm(
            "Recommencer ?", "La partie en cours sera effacée.", "Recommencer",
            { confirm = ""; vm.start(config, if (config.mode == "PRACTICE") game.start else null) }, { confirm = "" },
        )
        "draw" -> Confirm(
            "Proposer la nulle ?",
            when {
                linked -> "${link.peerName} devra accepter."
                config.aiSide == null -> "Les deux joueurs sont d'accord pour la nulle ?"
                else -> "Le Grand Maître décidera selon la position."
            },
            "Oui", { confirm = ""; vm.offerDraw() }, { confirm = "" },
        )
    }
}

/** Bluetooth : la partie attend que la liaison revienne. */
@Composable
private fun LinkBreak(vm: GameViewModel, quit: () -> Unit) {
    val p = LocalPalette.current
    val link = vm.link
    Column(
        Modifier.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val title = when {
            link.peerLeft -> "${link.peerName} a quitté la partie."
            link.state == LinkState.WAITING -> "En attente de ${link.peerName}…"
            link.state == LinkState.CONNECTING -> "Reconnexion…"
            else -> "Connexion perdue"
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = p.champagne, textAlign = TextAlign.Center)
        if (!link.peerLeft) {
            if (link.error.isNotEmpty()) Text(link.error, color = p.bright, textAlign = TextAlign.Center)
            if (link.state == LinkState.LOST) {
                Text("Touchez « Reconnecter » sur les deux téléphones.", color = p.muted, textAlign = TextAlign.Center)
                GoldButton("Reconnecter", { link.reconnect() })
            } else {
                FrameButton("Annuler", { link.cancel() })
            }
        }
        FrameButton("Quitter la partie", quit)
    }
}
