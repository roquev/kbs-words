package com.kbs.words.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import com.kbs.words.data.RecordEntity
import com.kbs.words.engine.Analyzer
import com.kbs.words.engine.Game
import com.kbs.words.engine.GameAnalysis
import com.kbs.words.engine.SaveCodec
import com.kbs.words.engine.TurnType
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.BoardView
import com.kbs.words.ui.components.BoardViewport
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.game.LinkState
import com.kbs.words.ui.theme.LocalPalette
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ResultScreen(app: AppViewModel, vm: GameViewModel) {
    val palette = LocalPalette.current
    // Partie Bluetooth : la revanche relance le plateau sur les deux téléphones. Placé avant tout retour anticipé :
    // pendant que la nouvelle partie s'ouvre, le résultat est un instant vide et cet effet doit rester actif.
    val link = vm.link
    val seenStart = remember { link.started }
    LaunchedEffect(link.started) {
        if (vm.linked && link.started != seenStart) app.replace(Screen.Play)
    }
    fun home() {
        if (vm.linked) vm.leaveLink()
        app.home()
    }

    val result = vm.result
    if (result == null) {
        Page("Résultat", { home() }) { Text("Calcul du résultat…") }
        return
    }
    val game = result.game
    val winners = game.winners()
    val solo = game.players.size == 1
    val headline = when {
        solo -> "Entraînement terminé"
        winners.size > 1 -> "Égalité !"
        else -> "${game.players[winners[0]].name} l'emporte !"
    }

    Page("Fin de partie", { home() }) {
        Text(headline, color = palette.bright, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (result.note.isNotEmpty()) Panel { Text(result.note, color = palette.champagne) }
        Panel {
            for ((i, p) in game.players.withIndex()) {
                val words = game.history.filter { it.player == i && it.type == TurnType.PLAY }
                val best = words.maxByOrNull { it.score }
                val longest = words.flatMap { it.words }.maxByOrNull { it.length }
                Text("${p.name} — ${p.score} points", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                Text(
                    "Mots : ${words.sumOf { it.words.size }}" +
                        (best?.let { " · Meilleur coup : ${it.words.firstOrNull() ?: ""} (${it.score})" } ?: "") +
                        (longest?.let { " · Plus long : $it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
            }
        }
        if (result.trophies.isNotEmpty()) {
            SectionTitle("Panthéon KBS : nouveau trophée")
            for (t in result.trophies) TrophyCard(t, unlockedAt = System.currentTimeMillis(), animate = app.settings.animations)
        }
        if (result.recordId > 0 && result.mode == "SPECTATE") {
            // L'analyse compare les coups des joueurs humains ; ici il n'y en a pas : on peut seulement revoir.
            GoldButton("Revoir la partie", { app.go(Screen.Replay(result.recordId)) }, Modifier.fillMaxWidth())
        } else if (result.recordId > 0) {
            GoldButton("Analyser la partie", { app.go(Screen.Analysis(result.recordId)) }, Modifier.fillMaxWidth())
            FrameButton("Revoir la partie", { app.go(Screen.Replay(result.recordId)) }, Modifier.fillMaxWidth())
        }
        if (result.mode == "TOURNAMENT") {
            FrameButton("Retour au championnat", { app.home(); app.go(Screen.Tournaments) }, Modifier.fillMaxWidth())
        } else if (result.setup != null) {
            FrameButton("Rejouer", { vm.rematch(); app.replace(Screen.Play) }, Modifier.fillMaxWidth())
        } else if (vm.linked) {
            val name = link.others.ifEmpty { "Votre adversaire" }
            val table = link.hosting && link.players > 2
            when {
                link.peerLeft -> Panel { Text("$name a quitté la partie.", color = palette.muted) }
                link.state == LinkState.LOST || link.state == LinkState.IDLE -> {
                    Panel { Text("La connexion est coupée. Pour une revanche, touchez « Reconnecter » sur tous les téléphones.", color = palette.muted) }
                    FrameButton("Reconnecter", { link.reconnect() }, Modifier.fillMaxWidth())
                }
                link.state != LinkState.CONNECTED -> Panel { Text("Reconnexion…", color = palette.muted) }
                link.alone -> Panel { Text("Plus personne n'est connecté pour la revanche.", color = palette.muted) }
                link.rematchMine -> Panel {
                    Text(
                        if (table) "Revanche proposée : la partie recommence dès que tous les joueurs connectés l'ont acceptée."
                        else "Revanche proposée : en attente de $name…",
                        color = palette.champagne,
                    )
                }
                link.rematchTheirs -> GoldButton(
                    if (table) "Un joueur propose la revanche : jouer" else "$name propose la revanche : jouer",
                    { link.rematch() },
                    Modifier.fillMaxWidth(),
                )
                else -> GoldButton("Proposer la revanche", { link.rematch() }, Modifier.fillMaxWidth())
            }
        }
        FrameButton("Accueil", { home() }, Modifier.fillMaxWidth())
    }
}

private class Loaded(val record: RecordEntity, val game: Game)

@Composable
private fun rememberRecord(app: AppViewModel, recordId: Long): Pair<Boolean, Loaded?> {
    var done by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    LaunchedEffect(recordId) {
        val record = app.app.repository.dao.record(recordId)
        val game = record?.let { SaveCodec.decode(it.game) }
        loaded = if (record != null && game != null) Loaded(record, game) else null
        done = true
    }
    return done to loaded
}

@Composable
fun AnalysisScreen(app: AppViewModel, recordId: Long) {
    val palette = LocalPalette.current
    val (done, loaded) = rememberRecord(app, recordId)
    var progress by remember { mutableFloatStateOf(0f) }
    var analysis by remember { mutableStateOf<GameAnalysis?>(null) }
    var added by remember { mutableStateOf(emptySet<String>()) }
    var known by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(loaded) {
        val l = loaded ?: return@LaunchedEffect
        known = app.app.repository.dao.words(l.record.profileId, l.record.language).map { it.word }.toSet()
        val lexicon = app.app.lexicons.get(l.game.language)
        analysis = withContext(Dispatchers.Default) {
            Analyzer.analyze(l.game, lexicon) { i, n -> progress = if (n == 0) 1f else i.toFloat() / n }
        }
    }

    Page("Analyse de la partie", { app.back() }) {
        if (done && loaded == null) Text("Cette partie ne peut pas être relue.")
        val game = loaded?.game
        val result = analysis
        if (game != null && result == null) {
            Text("Recherche des meilleurs coups…")
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        if (game != null && result != null) {
            for (p in result.players) {
                Panel {
                    Text("${game.players[p.player].name} — ${p.score} points", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    if (p.bestWord.isNotEmpty()) Text("Meilleur mot : ${p.bestWord} (${p.bestWordScore} pts)")
                    if (p.longestWord.isNotEmpty()) Text("Mot le plus long : ${p.longestWord}")
                    if (p.possible > 0) Text("Points marqués en coups : ${p.played} sur ${p.possible} possibles tour par tour")
                    for (tip in p.tips) Text("• $tip", color = palette.bright)
                }
            }

            val words = game.history.filter { it.player in result.turns.map { t -> t.player } }
                .flatMap { it.words }.distinct().filter { it !in known }
            if (words.isNotEmpty() && loaded != null) {
                SectionTitle("Nouveaux mots pour votre mémoire")
                Text("Touchez un mot pour l'ajouter.", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                for (row in words.chunked(3)) {
                    ChipRow {
                        for (w in row) {
                            Chip(if (w in added) "✓ $w" else w, w in added, {
                                scope.launch { app.app.repository.learn(loaded.record.profileId, loaded.record.language, w) }
                                added = added + w
                            })
                        }
                    }
                }
            }

            SectionTitle("Tour par tour")
            for (t in result.turns) {
                Panel {
                    val played = when (t.type) {
                        TurnType.PLAY -> "${t.words.joinToString(", ")} — ${t.score} pts"
                        TurnType.EXCHANGE -> "Échange de lettres"
                        TurnType.PASS ->
                            if (t.words.isEmpty()) "Tour passé" else "${t.words.joinToString(", ")} n'existe pas : tour perdu, 0 point"
                    }
                    Text("Tour ${t.turn} · ${game.players[t.player].name}", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                    Text(played, color = palette.champagne)
                    if (t.missed > 0) Text("Possible : ${t.bestWords.joinToString(", ")} — ${t.bestScore} pts")
                    Text(t.advice, color = palette.bright, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (game != null) {
            FrameButton("Revoir la partie", { app.go(Screen.Replay(recordId)) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun ReplayScreen(app: AppViewModel, recordId: Long) {
    val palette = LocalPalette.current
    val (done, loaded) = rememberRecord(app, recordId)
    var step by remember { mutableIntStateOf(0) }
    val viewport = remember { BoardViewport() }

    Page("Revoir la partie", { app.back() }) {
        val game = loaded?.game
        if (done && game == null) Text("Cette partie ne peut pas être relue.")
        if (game != null) {
            val total = game.history.size
            val board = remember(step, game) { game.boardBefore(step) }
            val last = if (step > 0) game.history[step - 1].placements.map { it.cell }.toSet() else emptySet()
            val totals = remember(step, game) {
                val sums = IntArray(game.players.size)
                for (t in game.history.take(step)) sums[t.player] += t.score
                sums
            }
            Text(game.players.indices.joinToString("   ") { "${game.players[it].name} : ${totals[it]}" }, color = palette.champagne)
            BoardView(board, game.language, viewport, Modifier.fillMaxWidth(), last = last, letterScale = app.settings.letterScale, animate = app.settings.animations)
            val caption = if (step == 0) {
                "Début de partie"
            } else {
                val t = game.history[step - 1]
                val name = game.players[t.player].name
                when (t.type) {
                    TurnType.PLAY -> "Tour $step : $name joue ${t.words.joinToString(", ")} (+${t.score})"
                    TurnType.EXCHANGE -> "Tour $step : $name échange ${t.exchanged} lettre(s)"
                    TurnType.PASS ->
                        if (t.words.isEmpty()) "Tour $step : $name passe"
                        else "Tour $step : $name propose ${t.words.joinToString(", ")}, qui n'existe pas : tour perdu, 0 point"
                } + "\nChevalet avant ce tour : " + t.rackBefore.joinToString(" ") { game.language.symbol(it) }
            }
            Text(caption)
            if (step == total && total > 0) Text("Les bonus et pénalités de fin de partie s'ajoutent aux scores affichés.", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameButton("Début", { step = 0 }, Modifier.weight(1f), step > 0)
                FrameButton("Précédent", { step-- }, Modifier.weight(1f), step > 0)
                GoldButton("Suivant", { step++ }, Modifier.weight(1f), step < total)
            }
        }
    }
}

@Composable
fun HistoryScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    val records = remember { mutableStateListOf<RecordEntity>() }
    var loaded by remember { mutableStateOf(false) }
    val profile = app.profile
    LaunchedEffect(profile?.id) {
        records.clear()
        if (profile != null) records.addAll(app.app.repository.dao.records(profile.id).reversed())
        loaded = true
    }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    Page("Historique", { app.back() }) {
        if (loaded && records.isEmpty()) Panel { Text("Aucune partie terminée pour le moment.") }
        for (r in records.take(100)) {
            Panel {
                val outcome = when {
                    r.mode == "TRAINING" -> "Entraînement"
                    r.won -> "Victoire"
                    r.draw -> "Égalité"
                    else -> "Défaite"
                }
                Text("$outcome · ${r.score}" + if (r.opponents.isNotEmpty()) " à ${r.opponentBest} contre ${r.opponents}" else "", color = palette.champagne)
                Text("${format.format(Date(r.endedAt))} · ${r.language.uppercase()}", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameButton("Revoir", { app.go(Screen.Replay(r.id)) }, Modifier.weight(1f))
                    FrameButton("Analyser", { app.go(Screen.Analysis(r.id)) }, Modifier.weight(1f))
                }
            }
        }
    }
}
