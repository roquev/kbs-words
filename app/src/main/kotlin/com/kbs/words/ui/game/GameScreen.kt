package com.kbs.words.ui.game

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kbs.words.audio.Sound
import com.kbs.words.data.Capture
import com.kbs.words.data.Exploit
import com.kbs.words.engine.Board
import com.kbs.words.engine.HintLevel
import com.kbs.words.engine.RuleError
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.BoardView
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Header
import com.kbs.words.ui.components.Monogram
import com.kbs.words.ui.components.Sparkles
import com.kbs.words.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class PlayerRow(val name: String, val score: Int, val current: Boolean, val tiles: Int)

private enum class Dialog { NONE, EXCHANGE, PASS, RESIGN, HINT, MORE, BAG, LEAVE }

@Composable
fun GameScreen(app: AppViewModel, vm: GameViewModel) {
    val palette = LocalPalette.current
    val game = vm.game
    val view = LocalView.current
    val settings = app.settings
    vm.settings = settings

    LaunchedEffect(vm.result) {
        if (vm.result != null) app.replace(Screen.Result)
    }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(vm.version, lifecycle) {
        if (vm.timed) {
            lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(1000)
                    vm.tick()
                }
            }
        }
    }

    if (game == null) {
        Box(Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (vm.loading) {
                    CircularProgressIndicator(color = palette.primary)
                    Spacer(Modifier.height(12.dp))
                    Text("Préparation de la partie…", color = palette.text)
                } else {
                    Text("Aucune partie en cours.", color = palette.text)
                    Spacer(Modifier.height(12.dp))
                    GoldButton("Accueil", { app.home() })
                }
            }
        }
        return
    }

    val version = vm.version
    var dialog by remember(version) { mutableStateOf(Dialog.NONE) }
    val language = game.language
    // Copies immuables : l'écran se redessine à chaque version de la partie.
    val board: Board = remember(game, version) { game.board.copy() }
    val rows = remember(game, version) {
        game.players.mapIndexed { i, p -> PlayerRow(p.name, p.score, i == game.current, p.rack.size) }
    }
    val bagSize = remember(game, version) { game.bag.size }
    val placer = vm.placer
    val preview = vm.preview()
    // Partie Bluetooth : le retour ne quitte jamais sans confirmation, l'autre téléphone attend.
    BackHandler(enabled = vm.linked) { dialog = Dialog.LEAVE }
    // Deux ordinateurs à regarder : quitter arrête la partie, sinon elle continuerait à jouer en coulisses.
    fun leaveSpectate() {
        vm.stopSpectate()
        app.home()
    }
    BackHandler(enabled = vm.spectating) { leaveSpectate() }
    fun leave() {
        if (vm.linked) dialog = Dialog.LEAVE else if (vm.spectating) leaveSpectate() else app.home()
    }
    // La proposition du Génie se montre sur le plateau tel qu'il était avant le mot du joueur.
    val coach = vm.coach
    val proposal = coach?.takeIf { it.word != null }
    BackHandler(enabled = vm.coaching) { vm.closeCoach() }

    // Après un beau coup, le plateau est photographié puis rangé, prêt à être partagé.
    val feat = vm.feat
    BackHandler(enabled = feat != null) { vm.closeFeat() }
    val context = LocalContext.current
    val shot = rememberGraphicsLayer()
    var capture by remember(feat) { mutableStateOf<Capture?>(null) }
    LaunchedEffect(feat) {
        if (feat == null) return@LaunchedEffect
        // Les dernières lettres posées finissent leur petit rebond avant la photo.
        delay(900)
        val image = shot.toImageBitmap().asAndroidBitmap()
        capture = withContext(Dispatchers.IO) {
            val board = image.copy(Bitmap.Config.ARGB_8888, false)
            val detail = feat.player + if (feat.sevenLetters) " a posé ses sept lettres !" else " signe un beau coup !"
            Exploit.save(context, board, "${feat.word} · ${feat.score} points", detail)
        }
    }

    fun tap() {
        app.app.sounds.play(Sound.TAP)
        if (settings.vibration) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    val boardView: @Composable (Modifier) -> Unit = { modifier ->
        BoardView(
            board = proposal?.board ?: board,
            language = language,
            viewport = vm.viewport,
            modifier = modifier.drawWithContent {
                shot.record { this@drawWithContent.drawContent() }
                drawLayer(shot)
            },
            pending = proposal?.tiles ?: placer.boardTiles(),
            last = if (proposal == null) vm.lastCells else emptySet(),
            hint = vm.hint?.cells?.toSet() ?: emptySet(),
            letterScale = settings.letterScale,
            animate = settings.animations,
            onTap = { if (placer.tapCell(it)) tap() },
            onDragStart = { cell, position -> placer.startDragCell(cell, position) },
            onDrag = { placer.dragTo(it, vm.viewport) },
            onDragEnd = {
                placer.drop(vm.viewport)
                tap()
            },
        )
    }

    val scores: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in rows) {
                val shape = RoundedCornerShape(12.dp)
                Column(
                    Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(palette.surface)
                        .border(if (row.current) 2.dp else 1.dp, if (row.current) palette.bright else palette.boardFrame, shape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(row.name, color = palette.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(row.score.toString(), color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }

    val status: @Composable () -> Unit = {
        val text = when {
            feat != null && feat.sevenLetters -> "Sept lettres ! ${feat.score} points, magnifique !"
            feat != null -> "Magnifique ! ${feat.score} points avec ${feat.word}."
            proposal != null -> "Il y avait mieux : ${proposal.word} · ${proposal.score} pts (+${proposal.score - proposal.playedScore})"
            coach != null -> "Bravo ! ${coach.playedScore} points : c'était le meilleur coup possible."
            vm.coaching -> "Le Génie compare votre mot…"
            vm.message.isNotEmpty() -> vm.message
            vm.linked && vm.link.awaiting -> "Envoi à ${vm.link.others}…"
            // À 3 ou 4 téléphones, celui qui n'est pas le suivant doit quand même savoir ce que le précédent a fait.
            vm.linked && !game.isOver && game.current != vm.seat ->
                if (game.players.size > 2 && vm.lastEvent.isNotEmpty()) "${vm.lastEvent}\n${game.currentPlayer.name} réfléchit…"
                else "${game.currentPlayer.name} réfléchit…"
            // Le temps écoulé reste lisible pendant que l'ordinateur réfléchit à sa réponse.
            vm.thinking && vm.lastEvent.startsWith("Temps écoulé") -> vm.lastEvent
            vm.spectating && vm.paused -> "En pause. « Pourquoi ? » explique le dernier coup."
            vm.spectating && vm.thinking && vm.lastEvent.isNotEmpty() -> "${vm.lastEvent}\n${game.currentPlayer.name} réfléchit…"
            vm.thinking -> "${game.currentPlayer.name} réfléchit…"
            placer.selected != null -> "Touchez une case, ou une autre lettre pour échanger."
            preview != null && preview.words.isNotEmpty() -> {
                val words = preview.words.joinToString(", ") { it.text(language) }
                val validity = when {
                    !settings.aids || !vm.hintsAllowed -> ""
                    preview.ok -> " ✓"
                    preview.error == RuleError.INVALID_WORD -> " ✗ mot non reconnu"
                    else -> " — ${preview.error.message}"
                }
                "$words · ${preview.score} pts$validity"
            }
            preview != null && !preview.ok -> preview.error.message
            vm.lastEvent.isNotEmpty() -> vm.lastEvent
            game.history.isEmpty() -> "Le premier mot passe par l'étoile centrale."
            else -> "À vous de jouer."
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text,
                color = if (vm.message.isNotEmpty() || coach != null || feat != null) palette.bright else palette.text,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            )
            // Partie à plusieurs téléphones : qui est déconnecté ou parti, visible par tous.
            if (vm.linked && !game.isOver && vm.link.notice.isNotEmpty()) {
                Text(
                    vm.link.notice,
                    color = palette.muted,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    val advice: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (proposal != null) {
                Text(
                    "Le plateau montre ce coup, en ${proposal.place}. Vous avez joué ${proposal.played} " +
                        "pour ${proposal.playedScore} points." +
                        if (proposal.others.isEmpty()) "" else " Il formait aussi : ${proposal.others.joinToString(", ")}.",
                    color = palette.text,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            GoldButton("Continuer", { vm.closeCoach(); tap() }, Modifier.fillMaxWidth(), coach != null)
            if (proposal != null) {
                FrameButton(
                    "Ne plus proposer",
                    { app.update { if (vm.linked) it.copy(linkCoach = false) else it.copy(coach = false) }; vm.closeCoach() },
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }

    val celebration: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val ready = capture
            Text(
                when {
                    ready == null -> "Capture du plateau…"
                    ready.inPhotos -> "Capture enregistrée dans vos photos (dossier KBS WORDS)."
                    else -> "Capture prête : partagez-la pour la conserver."
                },
                color = palette.text,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            GoldButton(
                "Partager la capture",
                {
                    if (ready != null && feat != null) {
                        Exploit.share(context, ready, "${feat.word} : ${feat.score} points sur KBS WORDS !")
                    }
                },
                Modifier.fillMaxWidth(),
                ready != null,
            )
            FrameButton("Continuer", { vm.closeFeat(); tap() }, Modifier.fillMaxWidth())
        }
    }

    val controls: @Composable () -> Unit = {
        RackView(placer, language, vm.viewport, vm.rackVisible, settings.letterScale, onSound = { tap() })
        Spacer(Modifier.height(6.dp))
        val can = vm.canAct
        val spacing = Arrangement.spacedBy(6.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            FrameButton("Reprendre", { placer.recallAll(); vm.message = ""; tap() }, Modifier.weight(1f), can && placer.pending.isNotEmpty())
            GoldButton("Valider", { vm.validate() }, Modifier.weight(1.3f), can && placer.pending.isNotEmpty())
            FrameButton("Mélanger", { placer.shuffle(); app.app.sounds.play(Sound.SHUFFLE) }, Modifier.weight(1f), can)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            FrameButton("Échanger", { dialog = Dialog.EXCHANGE }, Modifier.weight(1f), can && bagSize >= 7)
            FrameButton("Passer", { dialog = Dialog.PASS }, Modifier.weight(1f), can)
            if (vm.hintsAllowed) {
                FrameButton("Génie", { dialog = Dialog.HINT }, Modifier.weight(1f), can && !vm.hintBusy)
            }
            FrameButton("Plus", { dialog = Dialog.MORE }, Modifier.weight(0.8f))
        }
    }

    val spectate: @Composable () -> Unit = {
        RackView(placer, language, vm.viewport, true, settings.letterScale, onSound = {})
        Spacer(Modifier.height(6.dp))
        val spacing = Arrangement.spacedBy(6.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            GoldButton(if (vm.paused) "Reprendre" else "Pause", { vm.togglePause(); tap() }, Modifier.weight(1.2f))
            FrameButton("Pourquoi ?", { vm.moveReview = vm.aiExplanation }, Modifier.weight(1f), vm.aiExplanation != null)
            FrameButton("Plus", { dialog = Dialog.MORE }, Modifier.weight(0.8f))
        }
        Spacer(Modifier.height(6.dp))
        Text("Allure", color = palette.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            for ((i, label) in listOf("Lent", "Normal", "Rapide").withIndex()) {
                if (vm.pace == i) {
                    GoldButton(label, { vm.choosePace(i) }, Modifier.weight(1f))
                } else {
                    FrameButton(label, { vm.choosePace(i); tap() }, Modifier.weight(1f))
                }
            }
        }
    }

    val bottom: @Composable () -> Unit = {
        when {
            vm.spectating && feat == null -> spectate()
            feat != null -> celebration()
            vm.coaching -> advice()
            vm.linked && !game.isOver && vm.link.broken -> LinkBreak(vm) { dialog = Dialog.LEAVE }
            else -> controls()
        }
    }

    val timer = when {
        !vm.timed || (vm.linked && !vm.canAct) -> ""
        vm.remaining < 60 -> "${vm.remaining} s"
        else -> String.format("%d:%02d", vm.remaining / 60, vm.remaining % 60)
    }

    Box(Modifier.fillMaxSize().background(palette.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight
            if (landscape) {
                Row(Modifier.fillMaxSize().padding(6.dp)) {
                    Box(Modifier.fillMaxHeight().weight(1f), contentAlignment = Alignment.Center) { boardView(Modifier) }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        Header(if (timer.isEmpty()) "Sac : $bagSize" else "Sac : $bagSize · $timer", { leave() })
                        scores()
                        status()
                        bottom()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
                    Header(if (timer.isEmpty()) "Sac : $bagSize lettres" else "Sac : $bagSize · $timer", { leave() }) {
                        Monogram(36.dp)
                    }
                    scores()
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                        boardView(Modifier)
                    }
                    status()
                    bottom()
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        if (vm.handoff) {
            Column(
                Modifier.fillMaxSize().background(palette.background).clickable(enabled = false) {}.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Monogram(160.dp)
                Spacer(Modifier.height(20.dp))
                Text("Passez l'appareil à", color = palette.muted, style = MaterialTheme.typography.bodyLarge)
                Text(game.currentPlayer.name, color = palette.champagne, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                if (vm.lastEvent.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(vm.lastEvent, color = palette.text, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(28.dp))
                GoldButton("Montrer mes lettres", { vm.reveal() }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                FrameButton("Quitter (partie sauvegardée)", { app.home() }, Modifier.fillMaxWidth())
            }
        }

        DragOverlay(placer, language, settings.letterScale)

        if (feat != null && settings.animations) Sparkles(feat, Modifier.fillMaxSize())
    }

    BlankDialog(placer, language)

    when (dialog) {
        Dialog.EXCHANGE -> ExchangeDialog(vm, placer, language) { dialog = Dialog.NONE }
        Dialog.PASS -> Confirm("Passer votre tour ?", "Vous ne marquez aucun point ce tour.", "Passer", { dialog = Dialog.NONE }) {
            vm.pass()
        }
        Dialog.RESIGN -> Confirm(
            "Abandonner la partie ?",
            if (vm.linked && vm.link.players > 2) "La partie sera terminée pour tous les joueurs et comptée comme perdue pour vous." else "La partie sera terminée et comptée comme perdue.",
            "Abandonner",
            { dialog = Dialog.NONE },
        ) {
            vm.resign()
        }
        Dialog.LEAVE -> Confirm(
            "Quitter la partie ?",
            when {
                !vm.linked || vm.link.players <= 2 ->
                    "${vm.link.others.ifEmpty { "Votre adversaire" }} sera prévenu. Une partie Bluetooth ne peut pas être reprise plus tard."
                vm.link.hosting ->
                    "Les autres joueurs seront prévenus et la partie s'arrêtera pour tous. Une partie Bluetooth ne peut pas être reprise plus tard."
                else ->
                    "L'hôte et les autres joueurs seront prévenus : la partie continue sans vous, votre tour sera passé. Une partie Bluetooth ne peut pas être reprise plus tard."
            },
            "Quitter",
            { dialog = Dialog.NONE },
        ) {
            vm.leaveLink()
            app.home()
        }
        Dialog.HINT -> AlertDialog(
            onDismissRequest = { dialog = Dialog.NONE },
            title = { Text("Génie KBS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choisissez la force de l'indice.")
                    for (level in HintLevel.entries) {
                        FrameButton(level.label, { dialog = Dialog.NONE; vm.askHint(level) }, Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Fermer") } },
        )
        Dialog.MORE -> AlertDialog(
            onDismissRequest = { dialog = Dialog.NONE },
            title = { Text("Partie") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val wide = Modifier.fillMaxWidth()
                    FrameButton("Lettres restantes", { dialog = Dialog.BAG }, wide)
                    if (vm.aiExplanation != null) {
                        FrameButton("Pourquoi ce coup de l'IA ?", { vm.moveReview = vm.aiExplanation; dialog = Dialog.NONE }, wide)
                    }
                    if (vm.canReview && vm.hintsAllowed) {
                        FrameButton("Analyser mon dernier coup", { vm.reviewLast(); dialog = Dialog.NONE }, wide)
                    }
                    FrameButton("Plateau et lettres", { dialog = Dialog.NONE; app.go(Screen.Looks) }, wide)
                    FrameButton("Règles", { dialog = Dialog.NONE; app.go(Screen.Rules) }, wide)
                    if (vm.linked) {
                        FrameButton("Quitter la partie", { dialog = Dialog.LEAVE }, wide)
                    } else if (vm.spectating) {
                        FrameButton("Quitter la partie des deux Grands Maîtres", { dialog = Dialog.NONE; leaveSpectate() }, wide)
                    } else {
                        FrameButton("Quitter (partie sauvegardée)", { dialog = Dialog.NONE; app.home() }, wide)
                    }
                    if (!vm.spectating) FrameButton("Abandonner", { dialog = Dialog.RESIGN }, wide, vm.canAct)
                }
            },
            confirmButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Fermer") } },
        )
        Dialog.BAG -> {
            val viewer = game.viewFor(vm.viewer)
            AlertDialog(
                onDismissRequest = { dialog = Dialog.NONE },
                title = { Text("Lettres non vues") },
                text = {
                    val lines = (0 until language.size).filter { viewer.unseen[it] > 0 }
                        .joinToString("   ") { "${language.symbol(it)} ${viewer.unseen[it]}" }
                    val where = if (vm.spectating) "sur le chevalet de l'autre ordinateur" else "chez vos adversaires"
                    Text("$lines\nJokers : ${viewer.unseen[31]}\n\nCes lettres sont dans le sac (${viewer.bagSize}) ou $where.")
                },
                confirmButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Fermer") } },
            )
        }
        Dialog.NONE -> {}
    }

    vm.hint?.let { hint ->
        AlertDialog(
            onDismissRequest = { vm.closeHint() },
            title = { Text("Génie KBS") },
            text = { Text(hint.text) },
            confirmButton = { TextButton(onClick = { vm.closeHint() }) { Text("Compris") } },
        )
    }
    vm.moveReview?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.moveReview = null },
            title = { Text("Analyse") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { vm.moveReview = null }) { Text("Fermer") } },
        )
    }
}

@Composable
private fun Confirm(title: String, text: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { dismiss(); confirm() }) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annuler") } },
    )
}

@Composable
private fun ExchangeDialog(
    vm: GameViewModel,
    placer: Placer,
    language: com.kbs.words.engine.Language,
    dismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(emptySet<Int>()) }
    val palette = LocalPalette.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Échanger des lettres") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Touchez les lettres à remettre dans le sac. L'échange remplace votre tour.")
                for (row in placer.items.toList().chunked(4)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (item in row) {
                            val on = item.id in chosen
                            val shape = RoundedCornerShape(10.dp)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .clip(shape)
                                    .background(if (on) palette.primary else palette.surface)
                                    .border(1.dp, palette.primary, shape)
                                    .clickable { chosen = if (on) chosen - item.id else chosen + item.id },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    language.symbol(item.tile),
                                    color = if (on) palette.background else palette.champagne,
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                        }
                        repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { dismiss(); vm.exchange(chosen) }) {
                Text("Échanger ${chosen.size}")
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annuler") } },
    )
}

/** Bluetooth : la partie attend que la liaison revienne, ou que l'autre revienne. */
@Composable
private fun LinkBreak(vm: GameViewModel, quit: () -> Unit) {
    val p = LocalPalette.current
    val link = vm.link
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (link.hosting && link.state == LinkState.CONNECTED) {
            // L'hôte garde la partie : elle attend un joueur déconnecté, ou plus personne n'est là.
            if (link.deserted) {
                Text("Tous les invités ont quitté la partie.", style = MaterialTheme.typography.titleLarge, color = p.champagne, textAlign = TextAlign.Center)
            } else {
                Text("En attente de ${link.stalledOn}…", style = MaterialTheme.typography.titleLarge, color = p.champagne, textAlign = TextAlign.Center)
                Text(
                    "Son téléphone doit toucher « Reconnecter » : la partie reprend là où elle en était. Vous pouvez aussi ne plus l'attendre : son tour sera passé et la partie continue sans lui.",
                    color = p.muted,
                    textAlign = TextAlign.Center,
                )
                GoldButton("Ne plus attendre ${link.stalledOn}", { link.giveUp(link.stalledOn) }, Modifier.fillMaxWidth())
            }
        } else {
            val name = link.others.ifEmpty { "l'autre joueur" }
            val title = when {
                link.peerLeft -> "$name a quitté la partie."
                link.state == LinkState.WAITING -> "En attente de $name…"
                link.state == LinkState.CONNECTING -> "Reconnexion…"
                else -> "Connexion perdue"
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = p.champagne, textAlign = TextAlign.Center)
            if (!link.peerLeft) {
                if (link.error.isNotEmpty()) Text(link.error, color = p.bright, textAlign = TextAlign.Center)
                if (link.state == LinkState.LOST) {
                    Text(
                        if (link.hosting) "Touchez « Reconnecter » : les invités reviennent en touchant « Reconnecter » sur leur téléphone."
                        else "Touchez « Reconnecter » : la partie reprend là où elle en était.",
                        color = p.muted,
                        textAlign = TextAlign.Center,
                    )
                    GoldButton("Reconnecter", { link.reconnect() }, Modifier.fillMaxWidth())
                } else {
                    FrameButton("Annuler", { link.cancel() }, Modifier.fillMaxWidth())
                }
            }
        }
        FrameButton("Quitter la partie", quit, Modifier.fillMaxWidth())
    }
}
