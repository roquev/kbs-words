package com.kbs.dames.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kbs.dames.audio.Sound
import com.kbs.dames.data.ProgressEntity
import com.kbs.dames.engine.Academy
import com.kbs.dames.engine.Analyzer
import com.kbs.dames.engine.Challenge
import com.kbs.dames.engine.ChallengeType
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Move
import com.kbs.dames.engine.MoveBuilder
import com.kbs.dames.engine.MoveGenerator
import com.kbs.dames.engine.Position
import com.kbs.dames.engine.Searcher
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.BoardModel
import com.kbs.dames.ui.components.BoardView
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.MoveAnimation
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Outcome { PLAYING, WRONG, SOLVED }

/** Un exercice sur le damier : leçon ou défi. */
private class Exercise(
    val variant: Variant,
    val start: Position,
    val line: List<String>,
    val also: List<String>,
    val free: Boolean,
) {
    private val generator = MoveGenerator(variant)
    var position by mutableStateOf(start)
    var ply by mutableIntStateOf(0)
    var outcome by mutableStateOf(Outcome.PLAYING)
    var feedback by mutableStateOf("")
    var hint by mutableStateOf<Move?>(null)
    var hints by mutableIntStateOf(0)
    var animation by mutableStateOf<MoveAnimation?>(null)
    var revision by mutableIntStateOf(0)
    var builder = MoveBuilder(generator.moves(start, allPaths = true))
    private var counter = 0

    val replyPending: Boolean get() = outcome == Outcome.PLAYING && ply % 2 == 1

    fun solution(at: Int = ply): Move? =
        line.getOrNull(at)?.let { text -> generator.moves(position, allPaths = true).firstOrNull { it.toString() == text } }

    fun move(m: Move) {
        animation = MoveAnimation(++counter, position, m)
        position = position.after(m)
        hint = null
        builder = MoveBuilder(generator.moves(position, allPaths = true))
        revision++
    }

    /** Vrai si le coup est une des réponses attendues. */
    fun correct(m: Move): Boolean {
        if (free) return true
        val expected = buildList {
            line.getOrNull(ply)?.let(::add)
            if (ply == 0) addAll(also)
        }
        val legal = generator.moves(position, allPaths = true)
        return expected.any { text -> legal.any { it.toString() == text && it.sameEffect(m) } }
    }

    fun reset() {
        position = start
        ply = 0
        outcome = Outcome.PLAYING
        feedback = ""
        hint = null
        hints = 0
        animation = null
        builder = MoveBuilder(generator.moves(start, allPaths = true))
        revision++
    }

    fun showHint() {
        val s = solution() ?: return
        hints++
        if (hints == 1) {
            feedback = "Indice : regardez la pièce en case ${s.from + 1}."
            if (s.from !in builder.path) builder.tap(s.from)
        } else {
            feedback = "Indice : $s."
            hint = s
        }
        revision++
    }

    fun model(flipped: Boolean): BoardModel {
        revision
        val mine = outcome == Outcome.PLAYING && !replyPending
        return BoardModel(
            variant = variant,
            position = position,
            flipped = flipped,
            path = if (mine) builder.path.toList() else emptyList(),
            steps = if (mine) builder.steps else emptySet(),
            destinations = if (mine) builder.destinations else emptySet(),
            movable = if (mine) builder.movable else emptySet(),
            mustCapture = mine && generator.hasCapture(position),
            taken = if (mine) builder.takenSoFar else 0,
            last = animation?.move,
            hint = hint,
            animation = animation,
        )
    }
}

@Composable
private fun ExerciseBoard(app: AppViewModel, exercise: Exercise, onSolved: () -> Unit) {
    // Réponse de l'adversaire, après un court temps de lecture.
    LaunchedEffect(exercise, exercise.ply, exercise.outcome) {
        if (exercise.replyPending) {
            delay(700)
            exercise.solution()?.let {
                app.app.sounds.play(if (it.isCapture) Sound.CAPTURE else Sound.MOVE)
                exercise.move(it)
                exercise.ply++
                exercise.feedback = "À vous de continuer."
            }
        }
    }

    fun tap(square: Int) {
        if (exercise.outcome != Outcome.PLAYING || exercise.replyPending) return
        val move = exercise.builder.tap(square)
        if (move == null) {
            exercise.revision++
            return
        }
        val right = exercise.correct(move)
        val before = exercise.position
        app.app.sounds.play(if (!right) Sound.INVALID else if (move.promotes) Sound.PROMOTE else if (move.isCapture) Sound.CAPTURE else Sound.MOVE)
        exercise.move(move)
        if (!right) {
            exercise.outcome = Outcome.WRONG
            exercise.feedback = "Ce n'est pas la solution."
            app.app.scope.launch {
                val reply = withContext(Dispatchers.Default) { Searcher(exercise.variant).search(exercise.position, Level.of(7)) }
                if (exercise.outcome == Outcome.WRONG && reply != null) {
                    exercise.hint = reply.move
                    exercise.feedback = "Ce n'est pas la solution. Réponse adverse : ${reply.move}."
                }
            }
            return
        }
        exercise.ply++
        if (exercise.free) {
            exercise.outcome = Outcome.SOLVED
            exercise.feedback = "Le Grand Maître évalue votre coup…"
            onSolved()
            app.app.scope.launch {
                val r = withContext(Dispatchers.Default) { Analyzer(exercise.variant).review(before, move, 0) }
                exercise.feedback = "${r.grade.label} — ${r.grade.criterion}" +
                    if (r.best.sameEffect(move)) "" else " Coup préféré : ${r.best}."
            }
        } else if (exercise.ply >= exercise.line.size) {
            exercise.outcome = Outcome.SOLVED
            exercise.feedback = ""
            onSolved()
        } else {
            exercise.feedback = "Bien joué. L'adversaire répond…"
        }
    }

    val flipped = exercise.start.turn == Side.BLACK
    BoardView(exercise.model(flipped), boardStyle(app), Modifier.fillMaxWidth().aspectRatio(1f), ::tap)
}

private fun sideToPlay(position: Position): String = if (position.turn == Side.GOLD) "Les pions or jouent." else "Les pions noirs jouent."

private fun saveProgress(app: AppViewModel, kind: String, item: String) {
    val profile = app.profile ?: return
    app.app.scope.launch {
        app.app.repository.dao.addProgress(ProgressEntity(profile.id, kind, item, System.currentTimeMillis()))
        if (app.app.repository.refreshTrophies(profile.id).isNotEmpty()) app.app.sounds.play(Sound.TROPHY)
        app.refresh()
    }
}

@Composable
fun AcademyScreen(app: AppViewModel) {
    val p = LocalPalette.current
    Page("Académie des dames", app::back) {
        Text("${app.lessonsDone.size} leçon(s) terminée(s) sur ${Academy.LESSONS.size}", color = p.muted)
        for ((chapter, lessons) in Academy.LESSONS.groupBy { it.chapter }) {
            SectionTitle(chapter)
            for (lesson in lessons) {
                Panel(onClick = { app.go(Screen.Lesson(lesson.id)) }) {
                    Text((if (lesson.id in app.lessonsDone) "✓  " else "") + lesson.title, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun LessonScreen(app: AppViewModel, id: String) {
    val p = LocalPalette.current
    val lesson = Academy.lesson(id) ?: return
    var index by remember(id) { mutableIntStateOf(0) }
    val step = lesson.steps[index]
    val exercise = remember(id, index) { Exercise(step.variant, step.position, step.line, step.also, step.free) }
    Page(lesson.title, app::back) {
        for (paragraph in lesson.text) Text(paragraph, style = MaterialTheme.typography.bodyLarge)
        SectionTitle("Exercice ${index + 1} sur ${lesson.steps.size}")
        Text("${step.instruction} ${sideToPlay(step.position)}", color = p.champagne)
        ExerciseBoard(app, exercise) {
            if (index == lesson.steps.lastIndex) saveProgress(app, "LESSON", lesson.id)
        }
        if (exercise.feedback.isNotEmpty()) Text(exercise.feedback, color = p.bright)
        if (exercise.outcome == Outcome.SOLVED) {
            Panel {
                Text("Réussi. ${step.success}", style = MaterialTheme.typography.titleMedium, color = p.champagne)
                if (index < lesson.steps.lastIndex) {
                    GoldButton("Exercice suivant", { index++ }, Modifier.fillMaxWidth())
                } else {
                    val next = Academy.LESSONS.getOrNull(Academy.LESSONS.indexOf(lesson) + 1)
                    if (next != null) GoldButton("Leçon suivante", { app.replace(Screen.Lesson(next.id)) }, Modifier.fillMaxWidth())
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!step.free) FrameButton("Indice", { exercise.showHint() }, Modifier.weight(1f), exercise.outcome == Outcome.PLAYING)
            FrameButton("Recommencer", { exercise.reset() }, Modifier.weight(1f))
        }
    }
}

private fun title(challenge: Challenge): String {
    val number = Challenge.ALL.filter { it.type == challenge.type && it.variant == challenge.variant }.indexOf(challenge) + 1
    return "${challenge.type.label} n° $number"
}

@Composable
fun ChallengesScreen(app: AppViewModel) {
    val p = LocalPalette.current
    var variant by remember { mutableStateOf(Variant.INTERNATIONAL) }
    Page("Défis tactiques", app::back) {
        Text("${app.solved.size} défi(s) réussi(s) sur ${Challenge.ALL.size}", color = p.muted)
        VariantPicker(variant) { variant = it }
        val mine = Challenge.ALL.filter { it.variant == variant }
        for (type in ChallengeType.entries) {
            val list = mine.filter { it.type == type }
            if (list.isEmpty()) continue
            SectionTitle("${type.label} — ${list.count { it.id in app.solved }}/${list.size}")
            Text(type.goal, color = p.muted, style = MaterialTheme.typography.bodyMedium)
            Choices {
                list.forEachIndexed { i, c ->
                    Chip(if (c.id in app.solved) "✓ ${i + 1}" else "${i + 1}", c.id in app.solved, { app.go(Screen.Puzzle(c.id)) })
                }
            }
        }
    }
}

@Composable
fun PuzzleScreen(app: AppViewModel, id: String) {
    val p = LocalPalette.current
    val challenge = Challenge.ALL.firstOrNull { it.id == id } ?: return
    val exercise = remember(id) { Exercise(challenge.variant, challenge.position, challenge.line, emptyList(), false) }
    Page(title(challenge), app::back) {
        Text("${challenge.type.goal} ${sideToPlay(challenge.position)}", color = p.champagne)
        Text(
            "${challenge.variant.label} · ${challenge.playerMoves} coup(s) à trouver" + if (id in app.solved) " · déjà réussi" else "",
            color = p.muted, style = MaterialTheme.typography.bodyMedium,
        )
        ExerciseBoard(app, exercise) { saveProgress(app, "CHALLENGE", challenge.id) }
        if (exercise.feedback.isNotEmpty()) Text(exercise.feedback, color = p.bright)
        if (exercise.outcome == Outcome.SOLVED) {
            Panel {
                Text("Défi réussi.", style = MaterialTheme.typography.titleLarge, color = p.champagne)
                Text("Solution : " + challenge.line.joinToString("  "))
                Text(explanation(challenge), color = p.muted)
                val same = Challenge.ALL.filter { it.variant == challenge.variant && it.type == challenge.type }
                val next = same.getOrNull(same.indexOf(challenge) + 1) ?: Challenge.ALL.firstOrNull { it.id !in app.solved && it.id != id }
                if (next != null) GoldButton("Défi suivant", { app.replace(Screen.Puzzle(next.id)) }, Modifier.fillMaxWidth())
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameButton("Indice", { exercise.showHint() }, Modifier.weight(1f), exercise.outcome == Outcome.PLAYING)
            FrameButton(if (exercise.outcome == Outcome.WRONG) "Réessayer" else "Recommencer", { exercise.reset() }, Modifier.weight(1f))
        }
    }
}

/** Bilan de la solution, calculé à partir des coups eux-mêmes. */
private fun explanation(challenge: Challenge): String {
    var p = challenge.position
    var taken = 0
    var given = 0
    var promoted = false
    for (ply in challenge.line.indices) {
        val move = challenge.move(p, ply) ?: break
        if (ply % 2 == 0) {
            taken += move.captures
            promoted = promoted || move.promotes
        } else {
            given += move.captures
        }
        p = p.after(move)
    }
    val parts = ArrayList<String>()
    if (given > 0) parts.add("vous cédez $given pièce(s)")
    if (taken > 0) parts.add("vous en prenez $taken")
    if (promoted) parts.add("vous obtenez une dame")
    if (MoveGenerator(challenge.variant).moves(p).isEmpty()) parts.add("l'adversaire n'a plus aucun coup")
    return when (challenge.type) {
        ChallengeType.TRAP -> "Les autres coups perdent du matériel : essayez-les pour voir la réfutation."
        ChallengeType.DRAW -> "D'après le calcul, tous les autres coups perdent de force."
        ChallengeType.ENDGAME, ChallengeType.WIN -> "Ce coup force le gain contre toute défense, d'après le calcul." +
            if (parts.isEmpty()) "" else " Dans la ligne : " + parts.joinToString(", ") + "."
        else -> if (parts.isEmpty()) "C'est le seul coup qui garde l'avantage." else "Bilan : " + parts.joinToString(", ") + "."
    }
}
