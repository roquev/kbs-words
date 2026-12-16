package com.kbs.words.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbs.words.KbsApp
import com.kbs.words.audio.Sound
import com.kbs.words.data.ChallengeEntity
import com.kbs.words.engine.Challenge
import com.kbs.words.engine.ChallengeType
import com.kbs.words.engine.ChallengeVerdict
import com.kbs.words.engine.Challenges
import com.kbs.words.engine.Genius
import com.kbs.words.engine.Language
import com.kbs.words.engine.Layout
import com.kbs.words.engine.PlayerState
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.BoardView
import com.kbs.words.ui.components.BoardViewport
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.game.BlankDialog
import com.kbs.words.ui.game.DragOverlay
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.game.MatchSetup
import com.kbs.words.ui.game.Placer
import com.kbs.words.ui.game.RackView
import com.kbs.words.ui.theme.LocalPalette
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Défis du jour et position de puzzle en cours. */
class PuzzleViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as KbsApp
    val placer = Placer()
    val viewport = BoardViewport()

    var challenges by mutableStateOf(emptyList<Challenge>())
        private set
    var done by mutableStateOf(emptySet<String>())
        private set
    var loading by mutableStateOf(false)
        private set
    var current by mutableStateOf<Challenge?>(null)
        private set
    var verdict by mutableStateOf<ChallengeVerdict?>(null)
        private set
    var solution by mutableStateOf("")
        private set
    var solutionCells by mutableStateOf(emptySet<Int>())
        private set

    private var loadedKey = ""

    fun loadDaily(language: Language, profileId: Long) {
        val now = System.currentTimeMillis()
        val day = (now + TimeZone.getDefault().getOffset(now)) / 86_400_000L
        val key = "$day-${language.code}"
        viewModelScope.launch {
            done = app.repository.dao.challengesDone(profileId).map { it.challengeId }.toSet()
            if (key == loadedKey || loading) return@launch
            loading = true
            val lexicon = app.lexicons.get(language)
            challenges = withContext(Dispatchers.Default) { Challenges.daily(day, language, lexicon) }
            loadedKey = key
            loading = false
        }
    }

    fun open(challenge: Challenge) {
        current = challenge
        verdict = null
        solution = ""
        solutionCells = emptySet()
        viewport.scale = 1f
        viewport.offset = androidx.compose.ui.geometry.Offset.Zero
        placer.load(challenge.board, challenge.rack.toMutableList())
        placer.enabled = true
    }

    fun check(profileId: Long) {
        val challenge = current ?: return
        viewModelScope.launch {
            val lexicon = app.lexicons.get(challenge.language)
            val outcome = Challenges.evaluate(challenge, placer.placements(), lexicon)
            verdict = outcome
            app.sounds.play(if (outcome.success) Sound.SPECIAL else Sound.INVALID)
            if (outcome.success && solution.isEmpty()) {
                app.repository.dao.addChallenge(
                    ChallengeEntity(profileId, challenge.id, challenge.type.name, outcome.score, System.currentTimeMillis()),
                )
                done = done + challenge.id
            }
        }
    }

    /** Montre la solution ; le défi ne pourra plus être validé à cette ouverture. */
    fun showSolution() {
        val challenge = current ?: return
        viewModelScope.launch {
            val lexicon = app.lexicons.get(challenge.language)
            val (text, cells) = withContext(Dispatchers.Default) {
                val genius = Genius(lexicon, challenge.language)
                val candidates = genius.bestMoves(challenge.board, challenge.rack, 200)
                val move = candidates.firstOrNull { m ->
                    when (challenge.type) {
                        ChallengeType.LONG_WORD -> m.wordLength >= challenge.target
                        ChallengeType.RARE_LETTER -> m.placements().any { !it.blank && it.letter == challenge.letter }
                        else -> m.score >= challenge.target
                    }
                } ?: candidates.firstOrNull()
                if (move == null) {
                    "Aucune solution trouvée." to emptySet<Int>()
                } else {
                    val word = challenge.language.decode(move.mainWord(challenge.board))
                    "$word en ${Layout.name(move.wordStart)}, ${if (move.vertical) "verticalement" else "horizontalement"} (${move.score} points)." to
                        move.placements().map { it.cell }.toSet()
                }
            }
            placer.recallAll()
            solution = text
            solutionCells = cells
        }
    }
}

@Composable
fun ChallengesScreen(app: AppViewModel, game: GameViewModel, puzzle: PuzzleViewModel) {
    val palette = LocalPalette.current
    var language by remember { mutableStateOf(Language.of(app.settings.language)) }
    val profile = app.profile
    LaunchedEffect(language, profile?.id) {
        if (profile != null) puzzle.loadDaily(language, profile.id)
    }

    Page("Défis quotidiens", { app.back() }) {
        LanguageChips(language) { language = it }
        Panel { Text("Trois nouveaux défis chaque jour, calculés sur votre téléphone, sans connexion.") }
        if (puzzle.loading) {
            CircularProgressIndicator(color = palette.primary)
            Text("Préparation des défis…")
        }
        for (challenge in puzzle.challenges.filter { it.language == language }) {
            val solved = challenge.id in puzzle.done
            Panel {
                Text(
                    (if (solved) "✓ " else "") + challenge.type.title,
                    color = if (solved) palette.bright else palette.champagne,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(challenge.instruction)
                if (challenge.type == ChallengeType.BEAT_AI) {
                    GoldButton("Affronter l'IA", {
                        if (profile != null) {
                            game.start(
                                MatchSetup(
                                    "CHALLENGE",
                                    language,
                                    listOf(
                                        PlayerState(profile.name, profileId = profile.id),
                                        PlayerState("IA niveau ${challenge.target}", challenge.target),
                                    ),
                                    challengeId = challenge.id,
                                ),
                            )
                            app.go(Screen.Play)
                        }
                    }, Modifier.fillMaxWidth())
                } else {
                    GoldButton(if (solved) "Rejouer" else "Relever le défi", {
                        puzzle.open(challenge)
                        app.go(Screen.Puzzle)
                    }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
fun PuzzleScreen(app: AppViewModel, puzzle: PuzzleViewModel) {
    val palette = LocalPalette.current
    val challenge = puzzle.current
    if (challenge == null) {
        Page("Défi", { app.back() }) { Text("Aucun défi ouvert.") }
        return
    }
    val placer = puzzle.placer
    val profile = app.profile

    androidx.compose.foundation.layout.Box {
        Page(challenge.type.title, { app.back() }) {
            Text(challenge.instruction, color = palette.champagne, style = MaterialTheme.typography.titleMedium)
            BoardView(
                board = challenge.board,
                language = challenge.language,
                viewport = puzzle.viewport,
                modifier = Modifier.fillMaxWidth(),
                pending = placer.boardTiles(),
                hint = puzzle.solutionCells,
                letterScale = app.settings.letterScale,
                animate = app.settings.animations,
                onTap = { if (placer.tapCell(it)) app.app.sounds.play(Sound.TAP) },
                onDragStart = { cell, position -> placer.startDragCell(cell, position) },
                onDrag = { placer.dragTo(it, puzzle.viewport) },
                onDragEnd = { placer.drop(puzzle.viewport) },
            )
            RackView(placer, challenge.language, puzzle.viewport, true, app.settings.letterScale)
            puzzle.verdict?.let {
                Panel { Text(it.message, color = if (it.success) palette.bright else palette.text) }
            }
            if (puzzle.solution.isNotEmpty()) Panel { Text("Solution : ${puzzle.solution}") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameButton("Reprendre", { placer.recallAll() }, Modifier.weight(1f))
                GoldButton("Vérifier", { if (profile != null) puzzle.check(profile.id) }, Modifier.weight(1.3f), placer.pending.isNotEmpty())
                FrameButton("Solution", { puzzle.showSolution() }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(4.dp))
        }
        DragOverlay(placer, challenge.language, app.settings.letterScale)
    }
    BlankDialog(placer, challenge.language)
}
