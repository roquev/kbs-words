package com.kbs.dames.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kbs.dames.data.RecordEntity
import com.kbs.dames.engine.Analyzer
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Grade
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.MoveReview
import com.kbs.dames.engine.SaveCodec
import com.kbs.dames.engine.Searcher
import com.kbs.dames.engine.Side
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.MatchConfig
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.BoardModel
import com.kbs.dames.ui.components.BoardView
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.Confirm
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.MoveAnimation
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.theme.LocalPalette
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun dateText(time: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.FRANCE).format(Date(time))

fun durationText(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d h %02d".format(s / 3600, s / 60 % 60) else "%d min %02d s".format(s / 60, s % 60)
}

private fun modeName(mode: String) = when (mode) {
    "SOLO" -> "Contre l'IA"
    "DUEL" -> "Duel local"
    "TOURNAMENT" -> "Tournoi"
    "BLUETOOTH" -> "Bluetooth"
    "SPECTATE" -> "Grands Maîtres"
    else -> mode
}

/** Bibliothèque des parties ; [analyser] n'affiche que les parties terminées, à analyser. */
@Composable
fun LibraryScreen(app: AppViewModel, vm: GameViewModel, analyser: Boolean) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var records by remember { mutableStateOf(emptyList<RecordEntity>()) }
    var filter by remember { mutableStateOf("Toutes") }
    var reload by remember { mutableIntStateOf(0) }
    var delete by remember { mutableStateOf<RecordEntity?>(null) }
    LaunchedEffect(reload) { records = app.app.repository.dao.records().reversed() }

    Page(if (analyser) "Analyseur KBS" else "Bibliothèque des parties", app::back) {
        if (analyser) {
            Text("Choisissez une partie terminée. Chaque coup est comparé au meilleur coup trouvé par le calcul.", color = p.muted)
            Panel {
                for (grade in Grade.entries) Text("${grade.label} : ${grade.criterion}", style = MaterialTheme.typography.bodyMedium)
            }
        } else if (app.saved.isNotEmpty()) {
            SectionTitle("Parties interrompues")
            for (saved in app.saved) {
                Panel {
                    Text(saved.title, style = MaterialTheme.typography.titleMedium)
                    Text(dateText(saved.updatedAt), color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoldButton("Reprendre", { if (vm.resume(saved)) app.go(Screen.Play) else app.refresh() }, Modifier.weight(1f))
                        FrameButton("Effacer", {
                            scope.launch {
                                app.app.repository.dao.deleteSaved(saved.slot)
                                app.refresh()
                            }
                        }, Modifier.weight(1f))
                    }
                }
            }
        }
        SectionTitle("Parties terminées")
        Choices { for (f in listOf("Toutes", "Favorites", "Contre l'IA", "Duel local", "Bluetooth", "Grands Maîtres", "Tournoi")) Chip(f, f == filter, { filter = f }) }
        val shown = records.filter {
            when (filter) {
                "Toutes" -> true
                "Favorites" -> it.favorite
                else -> modeName(it.mode) == filter
            }
        }
        if (shown.isEmpty()) Text("Aucune partie pour l'instant.", color = p.muted)
        for (r in shown.take(100)) {
            Panel(onClick = { app.go(Screen.Review(r.id)) }) {
                Text("${r.goldName} (or) — ${r.blackName} (noir)", style = MaterialTheme.typography.titleMedium)
                Text(r.result, color = p.champagne, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${com.kbs.dames.data.Repository.variantOf(r.variant).label} · ${modeName(r.mode)} · ${r.plies} coups · ${durationText(r.durationMs)} · ${dateText(r.endedAt)}",
                    color = p.muted, style = MaterialTheme.typography.bodyMedium,
                )
                if (!analyser) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FrameButton(if (r.favorite) "★ Favorite" else "☆ Favorite", {
                            scope.launch {
                                app.app.repository.dao.saveRecord(r.copy(favorite = !r.favorite))
                                reload++
                            }
                        }, Modifier.weight(1f))
                        FrameButton("Effacer", { delete = r }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
    delete?.let { r ->
        Confirm("Effacer cette partie ?", "Elle ne comptera plus dans les statistiques.", "Effacer", {
            delete = null
            scope.launch {
                app.app.repository.dao.deleteRecord(r.id)
                reload++
                app.refresh()
            }
        }, { delete = null })
    }
}

@Composable
fun ReviewScreen(app: AppViewModel, vm: GameViewModel, recordId: Long) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var record by remember(recordId) { mutableStateOf<RecordEntity?>(null) }
    var game by remember(recordId) { mutableStateOf<Game?>(null) }
    var index by remember(recordId) { mutableIntStateOf(0) }
    val reviews = remember(recordId) { mutableStateListOf<MoveReview>() }
    var running by remember(recordId) { mutableStateOf(false) }
    var analyzer by remember(recordId) { mutableStateOf<Analyzer?>(null) }
    var forward by remember(recordId) { mutableStateOf(false) }

    LaunchedEffect(recordId) {
        val r = app.app.repository.dao.record(recordId) ?: return@LaunchedEffect
        record = r
        game = withContext(Dispatchers.Default) { SaveCodec.decode(r.game) }
    }
    DisposableEffect(recordId) { onDispose { analyzer?.cancel(); running = false } }

    val r = record
    val g = game
    Page("Relecture de la partie", app::back) {
        if (r == null || g == null) {
            Text("Chargement…", color = p.muted)
            return@Page
        }
        Text("${r.goldName} (or) — ${r.blackName} (noir)", style = MaterialTheme.typography.titleMedium)
        Text(r.result, color = p.champagne)

        val review = reviews.getOrNull(index - 1)
        val animation = if (forward && index > 0) MoveAnimation(index, g.positions[index - 1], g.moves[index - 1]) else null
        BoardView(
            BoardModel(
                g.variant, g.positions[index], last = g.moves.getOrNull(index - 1), animation = animation,
            ),
            boardStyle(app), Modifier.fillMaxWidth().aspectRatio(1f),
        ) {}

        fun go(to: Int) {
            forward = to == index + 1
            index = to.coerceIn(0, g.moves.size)
        }
        Text(
            if (index == 0) "Position de départ" else "Coup $index sur ${g.moves.size} : ${g.moves[index - 1]}",
            style = MaterialTheme.typography.titleMedium,
        )
        if (g.moves.isNotEmpty()) {
            Slider(index.toFloat(), { go(it.toInt()) }, valueRange = 0f..g.moves.size.toFloat())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameButton("Début", { go(0) }, Modifier.weight(1f))
            FrameButton("◀", { go(index - 1) }, Modifier.weight(1f), index > 0)
            FrameButton("▶", { go(index + 1) }, Modifier.weight(1f), index < g.moves.size)
            FrameButton("Fin", { go(g.moves.size) }, Modifier.weight(1f))
        }

        if (review != null) {
            Panel {
                Text(review.grade.label, style = MaterialTheme.typography.titleLarge, color = gradeColor(review.grade))
                Text(review.grade.criterion, color = p.muted, style = MaterialTheme.typography.bodyMedium)
                if (!review.best.sameEffect(review.played)) {
                    Text("Meilleur coup trouvé : ${review.best}")
                    if (review.missedCapture) Text("Une prise plus forte a été manquée.", color = p.bright)
                }
                Text("Évaluation après le coup : ${evalText(review.goldScore)}", style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (index < g.moves.size) {
            val legal = remember(g, index) { com.kbs.dames.engine.MoveGenerator(g.variant).moves(g.positions[index]) }
            Text(
                "Coups autorisés dans cette position (${legal.size}) : " + legal.joinToString("  ") + if (legal.any { it.isCapture }) " — prise obligatoire" else "",
                color = p.muted, style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (reviews.size < g.moves.size) {
            GoldButton(
                if (running) "Analyse : ${reviews.size} / ${g.moves.size}" else "Analyser la partie",
                {
                    running = true
                    val a = Analyzer(g.variant)
                    analyzer = a
                    scope.launch {
                        var i = reviews.size
                        while (running && i < g.moves.size) {
                            val done = withContext(Dispatchers.Default) { a.review(g.positions[i], g.moves[i], i) }
                            reviews.add(done)
                            i++
                        }
                        running = false
                    }
                },
                Modifier.fillMaxWidth(), !running,
            )
        }
        if (reviews.isNotEmpty()) {
            SectionTitle("Courbe de la partie (avantage or en haut)")
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val step = size.width / maxOf(1, g.moves.size)
                drawLine(p.muted, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
                var previous = Offset(0f, size.height / 2)
                for (rev in reviews) {
                    val v = rev.goldScore.coerceIn(-500, 500) / 500f
                    val next = Offset((rev.index + 1) * step, size.height / 2 * (1 - v))
                    drawLine(p.bright, previous, next, 4f)
                    if (rev.grade >= Grade.MISTAKE) drawCircle(gradeColor(rev.grade), 7f, next)
                    previous = next
                }
                drawLine(p.champagne, Offset(index * step, 0f), Offset(index * step, size.height), 2f)
            }
            for (side in Side.entries) {
                val mine = reviews.filter { it.side == side }
                val counts = Grade.entries.map { grade -> grade to mine.count { it.grade == grade } }.filter { it.second > 0 }
                Text(
                    "${if (side == Side.GOLD) r.goldName else r.blackName} : " + counts.joinToString(", ") { "${it.first.label} ×${it.second}" },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            val errors = reviews.filter { it.grade >= Grade.MISTAKE }
            if (errors.isNotEmpty()) {
                SectionTitle("Moments à revoir")
                Choices { for (e in errors) Chip("${e.index + 1}. ${e.played}", index == e.index + 1, { forward = false; index = e.index + 1 }) }
                Text("Conseil : avant chaque coup, vérifiez toutes les prises qu'il offre à l'adversaire.", color = p.muted)
            }
        }

        FrameButton(
            "Rejouer depuis cette position",
            {
                // Partie d'étude : elle n'entre pas dans les statistiques.
                val position = g.positions[index]
                val profile = app.profile ?: return@FrameButton
                val level = app.settings.aiLevel
                val human = position.turn
                val ai = "Grand Maître KBS · niv. $level"
                val gold = human == Side.GOLD
                vm.start(
                    MatchConfig(
                        "PRACTICE", g.variant, level, human.other,
                        if (gold) profile.name else ai, if (gold) ai else profile.name,
                        if (gold) profile.id else 0, if (gold) 0 else profile.id, 0,
                    ),
                    position,
                )
                app.go(Screen.Play)
            },
            Modifier.fillMaxWidth(), index < g.moves.size,
        )
    }
}

private fun gradeColor(grade: Grade): Color = when (grade) {
    Grade.FORCED, Grade.GOOD -> Color(0xFFBFAF7A)
    Grade.EXCELLENT -> Color(0xFF6FCF8A)
    Grade.INACCURACY -> Color(0xFFF2C94C)
    Grade.MISTAKE -> Color(0xFFF2994A)
    Grade.BLUNDER -> Color(0xFFEB5757)
}

private fun evalText(gold: Int): String = when {
    Searcher.isWin(gold) -> "gain forcé pour l'or"
    Searcher.isLoss(gold) -> "gain forcé pour le noir"
    gold > 10 -> "avantage or %.1f".format(gold / 100.0)
    gold < -10 -> "avantage noir %.1f".format(-gold / 100.0)
    else -> "équilibre"
}
