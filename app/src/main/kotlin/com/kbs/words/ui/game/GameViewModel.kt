package com.kbs.words.ui.game

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbs.words.KbsApp
import com.kbs.words.audio.Sound
import com.kbs.words.data.ChallengeEntity
import com.kbs.words.data.SavedEntity
import com.kbs.words.data.Settings
import com.kbs.words.data.TournamentEntity
import com.kbs.words.engine.Ai
import com.kbs.words.engine.AiDecision
import com.kbs.words.engine.AiLevel
import com.kbs.words.engine.AiReason
import com.kbs.words.engine.Board
import com.kbs.words.engine.Game
import com.kbs.words.engine.Genius
import com.kbs.words.engine.Hint
import com.kbs.words.engine.HintLevel
import com.kbs.words.engine.Language
import com.kbs.words.engine.Layout
import com.kbs.words.engine.Lexicon
import com.kbs.words.engine.MoveCheck
import com.kbs.words.engine.PlayerState
import com.kbs.words.engine.RACK_SIZE
import com.kbs.words.engine.RuleError
import com.kbs.words.engine.SaveCodec
import com.kbs.words.engine.Tournament
import com.kbs.words.engine.Trophy
import com.kbs.words.engine.TurnType
import com.kbs.words.ui.components.BoardViewport
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class MatchSetup(
    val mode: String,
    val language: Language,
    val players: List<PlayerState>,
    val turnSeconds: Int = 0,
    val tournamentId: Long = 0,
    val matchId: Int = -1,
    val challengeId: String = "",
)

data class MatchResult(
    val game: Game,
    val mode: String,
    val recordId: Long,
    val trophies: List<Trophy>,
    val note: String,
    val setup: MatchSetup?,
)

/**
 * Proposition affichée après un mot validé. [word] est null quand le joueur a trouvé le meilleur
 * coup ; sinon [board] est le plateau d'avant son coup et [tiles] les lettres à y poser.
 */
class Coach(
    val played: String,
    val playedScore: Int,
    val word: String? = null,
    val score: Int = 0,
    val board: Board? = null,
    val tiles: Map<Int, Int> = emptyMap(),
    val place: String = "",
    val others: List<String> = emptyList(),
)

/** Un beau coup : au moins [FEAT_SCORE] points, ou les sept lettres du chevalet. */
class Feat(val player: String, val word: String, val score: Int, val sevenLetters: Boolean)

const val FEAT_SCORE = 30

private data class HumanMove(val board: Board, val rack: List<Int>, val score: Int)

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as KbsApp
    val placer = Placer()
    val viewport = BoardViewport()
    var settings = Settings()

    var game by mutableStateOf<Game?>(null)
        private set
    private var lexicon: Lexicon? = null
    var mode = "SOLO"
        private set
    private var turnSeconds = 0
    private var tournamentId = 0L
    private var matchId = -1
    private var challengeId = ""
    private var lastSetup: MatchSetup? = null

    /** Incrémenté à chaque changement de la partie pour rafraîchir l'affichage. */
    var version by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var thinking by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
    var lastEvent by mutableStateOf("")
        private set
    var handoff by mutableStateOf(false)
        private set
    var viewer by mutableIntStateOf(0)
        private set
    var lastCells by mutableStateOf(emptySet<Int>())
        private set
    var hint by mutableStateOf<Hint?>(null)
        private set
    var hintBusy by mutableStateOf(false)
        private set
    var aiExplanation by mutableStateOf<String?>(null)
        private set
    var moveReview by mutableStateOf<String?>(null)
    /** La partie attend : le Génie compare le mot validé, puis montre [coach]. */
    var coaching by mutableStateOf(false)
        private set
    var coach by mutableStateOf<Coach?>(null)
        private set
    /** La partie attend aussi pendant la fête d'un beau coup. */
    var feat by mutableStateOf<Feat?>(null)
        private set
    private var afterFeat: (() -> Unit)? = null
    var canReview by mutableStateOf(false)
        private set
    var remaining by mutableIntStateOf(0)
        private set
    var result by mutableStateOf<MatchResult?>(null)
        private set

    private var lastHumanMove: HumanMove? = null
    private var aiJob: Job? = null
    private var coachJob: Job? = null
    private var loadJob: Job? = null
    private val writes = Mutex()

    val timed: Boolean get() = turnSeconds > 0

    private val humans: List<Int>
        get() = game?.players?.indices?.filter { !game!!.players[it].isAi } ?: emptyList()

    /** Le Génie ne s'exprime jamais dans les parties disputées entre joueurs. */
    val hintsAllowed: Boolean get() = settings.aids && (mode == "SOLO" || mode == "TRAINING")

    val canAct: Boolean
        get() {
            val g = game ?: return false
            return !loading && !thinking && !coaching && feat == null && !handoff && !g.isOver && !g.currentPlayer.isAi
        }

    val rackVisible: Boolean
        get() {
            val g = game ?: return false
            return !handoff && (humans.size == 1 || !g.currentPlayer.isAi)
        }

    private val slot: String get() = if (mode == "TOURNAMENT") "TOURNAMENT-$tournamentId" else mode

    private fun reset() {
        aiJob?.cancel()
        coachJob?.cancel()
        coaching = false
        coach = null
        feat = null
        afterFeat = null
        loadJob?.cancel()
        game = null
        result = null
        thinking = false
        handoff = false
        message = ""
        lastEvent = ""
        lastCells = emptySet()
        hint = null
        hintBusy = false
        aiExplanation = null
        moveReview = null
        canReview = false
        lastHumanMove = null
        viewer = -1
        viewport.scale = 1f
        viewport.offset = androidx.compose.ui.geometry.Offset.Zero
    }

    fun start(setup: MatchSetup) {
        reset()
        loading = true
        mode = setup.mode
        turnSeconds = setup.turnSeconds
        tournamentId = setup.tournamentId
        matchId = setup.matchId
        challengeId = setup.challengeId
        lastSetup = setup
        loadJob = viewModelScope.launch {
            val lex = app.lexicons.get(setup.language)
            // Copie des participants : une revanche repart avec des chevalets neufs.
            val players = setup.players.map { PlayerState(it.name, it.aiLevel, it.profileId) }
            val g = Game.create(setup.language, players, System.nanoTime() xor Random.nextLong())
            lexicon = lex
            game = g
            loading = false
            save()
            beginTurn()
        }
    }

    fun resume(saved: SavedEntity, onFailure: () -> Unit) {
        reset()
        loading = true
        loadJob = viewModelScope.launch {
            val g = SaveCodec.decode(saved.game)
            val context = try {
                JSONObject(saved.context)
            } catch (e: org.json.JSONException) {
                null
            }
            if (g == null || context == null) {
                app.repository.dao.deleteSaved(saved.slot)
                loading = false
                onFailure()
                return@launch
            }
            mode = context.optString("mode", "SOLO")
            turnSeconds = context.optInt("turnSeconds", 0)
            tournamentId = context.optLong("tournamentId", 0)
            matchId = context.optInt("matchId", -1)
            challengeId = context.optString("challengeId", "")
            lastSetup = if (mode == "TOURNAMENT") {
                null
            } else {
                MatchSetup(mode, g.language, g.players.map { PlayerState(it.name, it.aiLevel, it.profileId) }, turnSeconds, challengeId = challengeId)
            }
            lexicon = app.lexicons.get(g.language)
            lastCells = g.history.lastOrNull { it.type == TurnType.PLAY }?.placements?.map { it.cell }?.toSet() ?: emptySet()
            game = g
            loading = false
            beginTurn()
        }
    }

    fun rematch() {
        lastSetup?.let { start(it) }
    }

    private fun beginTurn() {
        val g = game ?: return
        message = ""
        hint = null
        hintBusy = false
        version++
        if (g.isOver) {
            finish(g)
            return
        }
        val current = g.current
        if (!g.players[current].isAi) {
            if (humans.size > 1 && viewer != current) handoff = true
            viewer = current
        } else if (humans.size == 1) {
            viewer = humans[0]
        } else if (viewer < 0) {
            viewer = humans.firstOrNull() ?: 0
        }
        placer.load(g.board, g.players[viewer].rack)
        placer.enabled = !g.players[current].isAi && !handoff
        remaining = turnSeconds
        if (g.players[current].isAi) runAi(g)
    }

    fun reveal() {
        handoff = false
        remaining = turnSeconds
        placer.enabled = game?.currentPlayer?.isAi == false
    }

    private fun runAi(g: Game) {
        val lex = lexicon ?: return
        thinking = true
        aiJob = viewModelScope.launch {
            val index = g.current
            val level = AiLevel.of(g.players[index].aiLevel)
            val view = g.viewFor(index)
            val started = System.currentTimeMillis()
            val decision = withContext(Dispatchers.Default) { Ai(lex, g.language).decide(view, level) }
            val pause = (900 / settings.animationSpeed).toLong() - (System.currentTimeMillis() - started)
            if (pause > 0) delay(pause)
            if (game !== g || g.isOver || g.current != index) return@launch
            val name = g.players[index].name
            aiExplanation = null
            when (decision) {
                is AiDecision.Play -> {
                    val check = g.play(decision.move.placements(), lex)
                    if (check.ok) {
                        lastCells = decision.move.placements().map { it.cell }.toSet()
                        lastEvent = "$name joue ${words(check, g.language)} (+${check.score})"
                        aiExplanation = explain(name, decision.reason, g.language)
                        app.sounds.play(if (check.bingo) Sound.SPECIAL else Sound.PLACE)
                    } else {
                        g.pass()
                        lastEvent = "$name passe son tour."
                    }
                }
                is AiDecision.Exchange -> {
                    if (g.exchange(decision.tiles)) {
                        lastEvent = "$name échange ${decision.tiles.size} lettre(s)."
                    } else {
                        g.pass()
                        lastEvent = "$name passe son tour."
                    }
                    lastCells = emptySet()
                }
                AiDecision.Pass -> {
                    g.pass()
                    lastEvent = "$name passe son tour."
                    lastCells = emptySet()
                }
            }
            thinking = false
            save()
            beginTurn()
        }
    }

    private fun words(check: MoveCheck, language: Language): String =
        check.words.joinToString(", ") { it.text(language) }

    private fun explain(name: String, reason: AiReason, language: Language): String {
        val out = StringBuilder("$name a marqué ${reason.score} points.\n")
        out.append("Coups légaux examinés : ${reason.movesExamined}.\n")
        if (reason.kept.isNotEmpty()) {
            out.append("Lettres conservées : ${reason.kept.joinToString(" ") { language.symbol(it) }}")
            out.append(String.format(Locale.FRANCE, " (valeur de reliquat %.1f).\n", reason.leaveValue))
        }
        if (reason.risk > 0) out.append(String.format(Locale.FRANCE, "Risque laissé à l'adversaire : %.1f.\n", reason.risk))
        if (reason.simulations > 0) {
            out.append(
                String.format(Locale.FRANCE, "Simulations : %d ; réponse adverse moyenne estimée : %.0f points.", reason.simulations, reason.expectedReply),
            )
        }
        return out.toString().trim()
    }

    /** Aperçu du coup en préparation, ou null si aucune lettre n'est posée. */
    fun preview(): MoveCheck? {
        val g = game ?: return null
        val lex = lexicon ?: return null
        if (placer.pending.isEmpty() || !canAct) return null
        return g.check(placer.placements(), lex)
    }

    fun validate() {
        val g = game ?: return
        val lex = lexicon ?: return
        if (!canAct) return
        val placements = placer.placements()
        if (placements.isEmpty()) {
            message = RuleError.NO_TILES.message
            return
        }
        val before = g.board.copy()
        val rack = g.currentPlayer.rack.toList()
        val name = g.currentPlayer.name
        val check = g.play(placements, lex)
        if (!check.ok) {
            val invalid = check.words.filter { !it.valid }.joinToString(", ") { it.text(g.language) }
            message = if (check.error == RuleError.INVALID_WORD) "Mot non reconnu : $invalid" else check.error.message
            app.sounds.play(Sound.INVALID)
            return
        }
        lastCells = placements.map { it.cell }.toSet()
        lastEvent = "$name joue ${words(check, g.language)} (+${check.score})"
        lastHumanMove = HumanMove(before, rack, check.score)
        canReview = true
        aiExplanation = null
        val sevenLetters = placements.size == RACK_SIZE
        val great = sevenLetters || check.score >= FEAT_SCORE
        app.sounds.play(if (great) Sound.SPECIAL else Sound.VALID)
        save()
        val next: () -> Unit = {
            if (settings.coach && hintsAllowed && !g.isOver) propose(g, lex, before, rack, check) else beginTurn()
        }
        if (great && settings.celebrate) {
            freeze(g)
            // La capture montre tout le plateau, même si le joueur avait zoomé.
            viewport.scale = 1f
            viewport.offset = androidx.compose.ui.geometry.Offset.Zero
            afterFeat = next
            feat = Feat(name, check.words.firstOrNull()?.text(g.language) ?: "", check.score, sevenLetters)
        } else {
            next()
        }
    }

    /** Montre le plateau après le mot validé sans encore passer au tour suivant. */
    private fun freeze(g: Game) {
        message = ""
        hint = null
        version++
        placer.load(g.board, g.players[viewer].rack)
        placer.enabled = false
    }

    fun closeFeat() {
        if (feat == null) return
        feat = null
        val next = afterFeat
        afterFeat = null
        next?.invoke()
    }

    /** Cherche s'il y avait mieux que le mot validé ; l'adversaire attend la fermeture. */
    private fun propose(g: Game, lex: Lexicon, before: Board, rack: List<Int>, check: MoveCheck) {
        coaching = true
        freeze(g)
        coachJob = viewModelScope.launch {
            val found = withContext(Dispatchers.Default) {
                val genius = Genius(lex, g.language)
                val played = check.words.firstOrNull()?.text(g.language) ?: ""
                val best = genius.better(before, rack, check.score) ?: return@withContext Coach(played, check.score)
                val main = g.language.decode(best.mainWord(before))
                Coach(
                    played = played,
                    playedScore = check.score,
                    word = main,
                    score = best.score,
                    board = before,
                    tiles = best.cells.indices.associate { best.cells[it] to best.tiles[it] },
                    place = Layout.name(best.wordStart) + if (best.vertical) ", de haut en bas" else ", de gauche à droite",
                    others = genius.words(before, best).map { it.text(g.language) }.filter { it != main },
                )
            }
            if (game === g) coach = found
        }
    }

    fun closeCoach() {
        if (!coaching) return
        coachJob?.cancel()
        coaching = false
        coach = null
        beginTurn()
    }

    fun exchange(itemIds: Set<Int>) {
        val g = game ?: return
        if (!canAct) return
        val tiles = placer.items.filter { it.id in itemIds }.map { it.tile }
        val name = g.currentPlayer.name
        placer.recallAll()
        if (!g.exchange(tiles)) {
            message = "Échange impossible : il faut au moins 7 lettres dans le sac."
            return
        }
        lastEvent = "$name échange ${tiles.size} lettre(s)."
        lastCells = emptySet()
        app.sounds.play(Sound.SHUFFLE)
        save()
        beginTurn()
    }

    fun pass() {
        val g = game ?: return
        if (!canAct) return
        val name = g.currentPlayer.name
        placer.recallAll()
        g.pass()
        lastEvent = "$name passe son tour."
        lastCells = emptySet()
        save()
        beginTurn()
    }

    fun resign() {
        val g = game ?: return
        if (!canAct) return
        placer.recallAll()
        lastEvent = "${g.currentPlayer.name} abandonne."
        g.resign()
        beginTurn()
    }

    /** Appelé chaque seconde par l'écran de jeu visible. */
    fun tick() {
        if (turnSeconds <= 0 || !canAct) return
        remaining--
        if (remaining <= 0) {
            pass()
            lastEvent = "Temps écoulé : tour passé."
        }
    }

    fun askHint(level: HintLevel) {
        val g = game ?: return
        val lex = lexicon ?: return
        if (!hintsAllowed || !canAct || hintBusy) return
        val board = g.board.copy()
        val rack = g.currentPlayer.rack.toList()
        val turn = version
        hintBusy = true
        viewModelScope.launch {
            val found = withContext(Dispatchers.Default) { Genius(lex, g.language).hint(board, rack, level) }
            if (turn == version && game === g) {
                hint = found
                hintBusy = false
            }
        }
    }

    fun closeHint() {
        hint = null
    }

    /** Compare le dernier coup humain au meilleur coup qui était disponible. */
    fun reviewLast() {
        val g = game ?: return
        val lex = lexicon ?: return
        val move = lastHumanMove ?: return
        viewModelScope.launch {
            moveReview = withContext(Dispatchers.Default) {
                val genius = Genius(lex, g.language)
                val best = genius.bestMoves(move.board, move.rack, 20).maxByOrNull { it.score }
                if (best == null || best.score <= move.score) {
                    "Excellent : avec ${move.score} points, vous avez trouvé le meilleur score possible."
                } else {
                    val word = g.language.decode(best.mainWord(move.board))
                    "Vous avez marqué ${move.score} points.\nIl était possible de jouer $word en ${Layout.name(best.wordStart)}.\n" +
                        genius.explain(move.board, move.rack, best)
                }
            }
        }
    }

    private fun save() {
        val g = game ?: return
        if (g.isOver) return
        val context = JSONObject()
            .put("mode", mode)
            .put("turnSeconds", turnSeconds)
            .put("tournamentId", tournamentId)
            .put("matchId", matchId)
            .put("challengeId", challengeId)
            .toString()
        val title = g.players.joinToString(" — ") { "${it.name} ${it.score}" } + " (${g.language.displayName})"
        val entity = SavedEntity(slot, SaveCodec.encode(g), context, title, System.currentTimeMillis())
        app.scope.launch { writes.withLock { app.repository.dao.saveGame(entity) } }
    }

    private fun finish(g: Game) {
        thinking = false
        handoff = false
        val finishedMode = mode
        val finishedSlot = slot
        val setup = lastSetup
        app.scope.launch {
            val outcome = writes.withLock {
                app.repository.dao.deleteSaved(finishedSlot)
                val (recordId, trophies) = app.repository.recordGame(g, finishedMode)
                var note = ""
                if (finishedMode == "TOURNAMENT") note = recordTournament(g)
                if (finishedMode == "CHALLENGE") note = recordChallenge(g)
                MatchResult(g, finishedMode, recordId, trophies, note, setup)
            }
            if (game === g) {
                result = outcome
                val winners = g.winners()
                val humanWon = winners.any { !g.players[it].isAi }
                app.sounds.play(if (humanWon) Sound.WIN else Sound.LOSE)
                if (outcome.trophies.isNotEmpty()) app.sounds.play(Sound.TROPHY)
            }
        }
    }

    private suspend fun recordTournament(g: Game): String {
        val entity = app.repository.dao.tournament(tournamentId) ?: return ""
        val tournament = Tournament.decode(entity.data) ?: return "Championnat illisible."
        var a = g.players[0].score
        var b = g.players[1].score
        if (g.resigned == 0) b = maxOf(b, a + 1)
        if (g.resigned == 1) a = maxOf(a, b + 1)
        if (!tournament.record(matchId, a, b)) return "Égalité : ce match à élimination doit être rejoué."
        val champion = tournament.champion?.name ?: ""
        app.repository.dao.saveTournament(
            TournamentEntity(entity.id, entity.name, tournament.encode(), champion, entity.createdAt),
        )
        return if (champion.isNotEmpty()) "$champion remporte le championnat !" else "Résultat ajouté au championnat."
    }

    private suspend fun recordChallenge(g: Game): String {
        val human = g.players.indices.firstOrNull { !g.players[it].isAi } ?: return ""
        if (g.winners() != listOf(human)) return "Défi non réussi : vous pouvez retenter."
        val player = g.players[human]
        app.repository.dao.addChallenge(
            ChallengeEntity(player.profileId, challengeId, "BEAT_AI", player.score, System.currentTimeMillis()),
        )
        return "Défi réussi !"
    }
}
