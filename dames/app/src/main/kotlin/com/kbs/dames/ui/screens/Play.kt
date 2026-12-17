package com.kbs.dames.ui.screens

import android.view.HapticFeedbackConstants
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Side
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.LinkPhase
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

fun clockText(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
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
                Text(config.name(side), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                val state = when {
                    turn && vm.thinking -> "Réfléchit…"
                    turn -> "Au trait"
                    else -> "${game.position.count(side)} pièces"
                }
                Text("$state · prises : $taken", color = if (turn) p.bright else p.muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (config.timed) {
                val left = if (side == Side.GOLD) vm.goldMs else vm.blackMs
                Text(
                    clockText(left),
                    style = MaterialTheme.typography.headlineSmall,
                    color = when {
                        turn && left <= 5_000 -> Color(0xFFE0483A)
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

    val bluetooth = vm.bluetooth
    /** Partie par Bluetooth : le camp de ce téléphone. */
    val mine = config.localSide
    if (mine != null) {
        // L'écran reste allumé pendant qu'on attend le coup de l'adversaire.
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        LaunchedEffect(bluetooth.openBoard) { if (bluetooth.openBoard) bluetooth.boardShown() }
    }

    val bottom = if (vm.board()?.flipped == true) Side.BLACK else Side.GOLD

    @Composable
    fun boardArea(modifier: Modifier) {
        vm.revision
        val board = vm.board() ?: return
        Box(modifier, contentAlignment = Alignment.Center) {
            when {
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
        if (mine != null) LinkStatus(app, vm)
        if (result != null) {
            Panel {
                Text(result.label, style = MaterialTheme.typography.titleLarge, color = p.champagne)
                for (t in vm.newTrophies) Text("Nouveau trophée : ${t.title}", color = p.bright)
                if (vm.recordId > 0) GoldButton("Analyser la partie", { app.replace(Screen.Review(vm.recordId)) }, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mine != null) {
                        FrameButton(
                            if (bluetooth.rematchSent) "Revanche proposée…" else "Revanche",
                            { bluetooth.offerRematch() }, Modifier.weight(1f), bluetooth.connected && !bluetooth.rematchSent,
                        )
                    } else if (config.mode != "TOURNAMENT") {
                        FrameButton("Revanche", { vm.start(config, if (config.mode == "PRACTICE") game.start else null) }, Modifier.weight(1f))
                    } else {
                        FrameButton("Voir le tournoi", { app.back() }, Modifier.weight(1f))
                    }
                    FrameButton(
                        if (mine != null) "Quitter" else "Accueil",
                        {
                            if (mine != null) bluetooth.quit()
                            app.home()
                        },
                        Modifier.weight(1f),
                    )
                }
            }
        } else if (mine != null) {
            if (vm.message.isNotEmpty()) Text(vm.message, color = p.bright)
            if (bluetooth.drawSent) Text("Nulle proposée, en attente de la réponse…", color = p.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (board.path.isNotEmpty()) FrameButton("Annuler", { vm.cancelSelection() }, Modifier.weight(1f))
                FrameButton("Nulle", { confirm = "draw" }, Modifier.weight(1f), bluetooth.connected && !bluetooth.drawSent)
                FrameButton("Abandon", { confirm = "resign" }, Modifier.weight(1f), bluetooth.connected)
                FrameButton("Quitter", { confirm = "quit" }, Modifier.weight(1f))
            }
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
        }
        FrameButton(if (history) "Masquer les coups" else "Coups joués ($moves)", { history = !history }, Modifier.fillMaxWidth())
        if (history) {
            val lines = game.moves.chunked(2).mapIndexed { i, pair -> "${i + 1}. " + pair.joinToString("    ") }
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
                    Header(game.variant.label, app::back) { FrameButton("Décor", { app.go(Screen.Looks) }) }
                    PlayerBar(vm, game, bottom.other)
                    PlayerBar(vm, game, bottom)
                    controls()
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Header(game.variant.label, app::back) { FrameButton("Décor", { app.go(Screen.Looks) }) }
                Column(Modifier.padding(horizontal = 10.dp)) { PlayerBar(vm, game, bottom.other) }
                boardArea(Modifier.fillMaxWidth().padding(horizontal = edge, vertical = 6.dp).aspectRatio(1f))
                Column(Modifier.padding(horizontal = 10.dp).heightIn(min = 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerBar(vm, game, bottom)
                    controls()
                }
            }
        }
    }

    when (confirm) {
        "resign" -> Confirm(
            "Abandonner ?", "${config.name(mine ?: game.turn)} perd la partie.", "Abandonner",
            { confirm = ""; vm.resign(mine ?: game.turn) }, { confirm = "" },
        )
        "quit" -> Confirm(
            "Quitter la partie ?", "Elle s'arrête sans vainqueur. Pour concéder, utilisez « Abandon ».", "Quitter",
            { confirm = ""; bluetooth.quit(); app.home() }, { confirm = "" },
        )
        "restart" -> Confirm(
            "Recommencer ?", "La partie en cours sera effacée.", "Recommencer",
            { confirm = ""; vm.start(config, if (config.mode == "PRACTICE") game.start else null) }, { confirm = "" },
        )
        "draw" -> Confirm(
            "Proposer la nulle ?",
            when {
                mine != null -> "${config.name(mine.other)} devra accepter."
                config.aiSide == null -> "Les deux joueurs sont d'accord pour la nulle ?"
                else -> "Le Grand Maître décidera selon la position."
            },
            "Oui", { confirm = ""; vm.offerDraw() }, { confirm = "" },
        )
    }

    if (mine != null) {
        if (bluetooth.drawReceived && !game.over) {
            Confirm(
                "Partie nulle ?", "${config.name(mine.other)} propose la nulle.", "Accepter",
                { bluetooth.answerDraw(true) }, { bluetooth.answerDraw(false) }, no = "Refuser",
            )
        }
        if (bluetooth.rematchReceived && game.over) {
            Confirm(
                "Revanche ?", "${config.name(mine.other)} propose une revanche.", "Accepter",
                { bluetooth.answerRematch(true) }, { bluetooth.answerRematch(false) }, no = "Refuser",
            )
        }
    }
}

/** État de la liaison avec l'autre téléphone. */
@Composable
private fun LinkStatus(app: AppViewModel, vm: GameViewModel) {
    val p = LocalPalette.current
    val bluetooth = vm.bluetooth
    when (bluetooth.phase) {
        LinkPhase.LOST -> Panel {
            Text("Connexion perdue. La partie est gardée et les pendules attendent.", color = p.bright)
            if (bluetooth.notice.isNotEmpty()) Text(bluetooth.notice, color = p.muted)
            Text(
                if (bluetooth.isHost) "En attente du retour de l'adversaire…" else "Rapprochez les deux téléphones.",
                color = p.muted,
            )
            FrameButton("Se reconnecter", { bluetooth.reconnect() }, Modifier.fillMaxWidth())
        }
        LinkPhase.OFF -> Panel {
            Text(bluetooth.notice.ifEmpty { "La liaison Bluetooth est fermée." }, color = p.bright)
            FrameButton("Retour à l'accueil", { app.home() }, Modifier.fillMaxWidth())
        }
        else -> if (bluetooth.notice.isNotEmpty()) Text(bluetooth.notice, color = p.muted)
    }
}
