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
import com.kbs.words.data.BluetoothPort
import com.kbs.words.data.ChallengeEntity
import com.kbs.words.data.SavedEntity
import com.kbs.words.data.Settings
import com.kbs.words.data.TournamentEntity
import com.kbs.words.engine.Ai
import com.kbs.words.engine.AiDecision
import com.kbs.words.engine.AiLevel
import com.kbs.words.engine.AiReason
import com.kbs.words.engine.Board
import com.kbs.words.engine.EndReason
import com.kbs.words.engine.Game
import com.kbs.words.engine.Genius
import com.kbs.words.engine.Hint
import com.kbs.words.engine.HintLevel
import com.kbs.words.engine.Language
import com.kbs.words.engine.Layout
import com.kbs.words.engine.Lexicon
import com.kbs.words.engine.LinkMessage
import com.kbs.words.engine.LinkOutcome
import com.kbs.words.engine.LinkReferee
import com.kbs.words.engine.LinkSeat
import com.kbs.words.engine.MoveCheck
import com.kbs.words.engine.PlayerState
import com.kbs.words.engine.RACK_SIZE
import com.kbs.words.engine.RuleError
import com.kbs.words.engine.SaveCodec
import com.kbs.words.engine.Tournament
import com.kbs.words.engine.Trophy
import com.kbs.words.engine.TurnRecord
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
    /** Règle « mot inexistant = tour perdu » (0 point) ; sinon le mot est simplement refusé et on rejoue. */
    val strictWords: Boolean = false,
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

const val SPECTATE_MODE = "SPECTATE"

/** Pause visible entre deux coups de l'ordinateur en jeu normal (divisée par la vitesse des animations). */
const val MOVE_PAUSE_MS = 500L

/** Durée d'un coup à regarder, de la pose du précédent à la suivante : lente, normale, rapide. */
val SPECTATE_PAUSE_MS = longArrayOf(5000, 3000, 900)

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

    /** Liaison Bluetooth avec l'autre téléphone ; l'hôte garde le sac, l'invité ne voit que son chevalet. */
    val link = LinkController(this, BluetoothPort(application), viewModelScope)

    /** Place de ce téléphone dans une partie Bluetooth (0 hôte, 1 à 3 invités), ou -1 hors partie Bluetooth. */
    var seat by mutableIntStateOf(-1)
        private set
    val linked: Boolean get() = seat >= 0
    val over: Boolean get() = game?.isOver == true
    val turnSecondsInGame: Int get() = turnSeconds

    /** Règle de cette partie : un mot qui n'existe pas fait perdre le tour et marque 0 point. */
    var strict = false
        private set

    /** Partie Bluetooth déjà enregistrée : elle ne l'est pas deux fois après une coupure. */
    private var recordedLink = ""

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

    /** Partie de deux ordinateurs que l'on regarde jouer. */
    val spectating: Boolean get() = mode == SPECTATE_MODE

    /** Spectateur : la partie attend ; le coup choisi n'est joué qu'à la reprise. */
    var paused by mutableStateOf(false)
        private set

    /** Allure des deux ordinateurs : 0 lente, 1 normale, 2 rapide. Seule la pause entre deux coups change. */
    var pace by mutableIntStateOf(1)
        private set

    /** Texte « Temps écoulé » gardé jusqu'au coup de l'adversaire, que son annonce aurait sinon effacé. */
    private var timeoutNote = ""

    private val humans: List<Int>
        get() = game?.players?.indices?.filter { !game!!.players[it].isAi } ?: emptyList()

    /** Le Génie ne s'exprime jamais dans les parties disputées entre joueurs. */
    val hintsAllowed: Boolean get() = settings.aids && (mode == "SOLO" || mode == "TRAINING")

    /**
     * Conseil « il y avait mieux » après son propre mot. Hors Bluetooth, il suit les aides et le réglage habituel.
     * Entre téléphones, il n'existe que si le joueur l'a demandé pour son téléphone (éteint au départ) : les autres
     * joueurs n'en voient rien.
     */
    private val coachWanted: Boolean get() = if (linked) settings.linkCoach else settings.coach && hintsAllowed

    val canAct: Boolean
        get() {
            val g = game ?: return false
            if (linked && (g.current != seat || !link.canPlay)) return false
            return !loading && !thinking && !coaching && feat == null && !handoff && !g.isOver && !g.currentPlayer.isAi
        }

    val rackVisible: Boolean
        get() {
            val g = game ?: return false
            return !handoff && (humans.size == 1 || !g.currentPlayer.isAi || spectating)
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
        paused = false
        timeoutNote = ""
        canReview = false
        lastHumanMove = null
        viewer = -1
        viewport.scale = 1f
        viewport.offset = androidx.compose.ui.geometry.Offset.Zero
    }

    fun start(setup: MatchSetup) {
        leaveLink()
        reset()
        loading = true
        mode = setup.mode
        turnSeconds = setup.turnSeconds
        strict = setup.strictWords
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
        leaveLink()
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
            strict = context.optBoolean("strict", false)
            tournamentId = context.optLong("tournamentId", 0)
            matchId = context.optInt("matchId", -1)
            challengeId = context.optString("challengeId", "")
            lastSetup = if (mode == "TOURNAMENT") {
                null
            } else {
                MatchSetup(mode, g.language, g.players.map { PlayerState(it.name, it.aiLevel, it.profileId) }, turnSeconds, challengeId = challengeId, strictWords = strict)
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
            // Un conseil encore à l'écran ne survit pas à la fin de la partie.
            coachJob?.cancel()
            coaching = false
            coach = null
            finish(g)
            return
        }
        if (linked) {
            if (seat == LinkSeat.HOST && link.skips(g.current)) {
                skipAbsent(g)
                return
            }
            // Chaque téléphone ne montre que son propre chevalet, sans passage d'appareil.
            viewer = seat
            handoff = false
            placer.load(g.board, g.players[seat].rack)
            placer.enabled = g.current == seat
            remaining = turnSeconds
            return
        }
        val current = g.current
        if (!g.players[current].isAi) {
            if (humans.size > 1 && viewer != current) handoff = true
            viewer = current
        } else if (humans.size == 1) {
            viewer = humans[0]
        } else if (spectating) {
            // Le spectateur voit le chevalet de l'ordinateur qui va jouer : rien n'est caché à celui qui regarde.
            viewer = current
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
            // Version 1.7.0 : l'ordinateur réfléchit moins longtemps, quel que soit le temps par tour.
            val level = AiLevel.of(g.players[index].aiLevel).forPlay()
            val view = g.viewFor(index)
            val started = System.currentTimeMillis()
            val decision = withContext(Dispatchers.Default) { Ai(lex, g.language).decide(view, level) }
            val wanted = if (spectating) SPECTATE_PAUSE_MS[pace.coerceIn(0, 2)] else (MOVE_PAUSE_MS / settings.animationSpeed).toLong()
            val pause = wanted - (System.currentTimeMillis() - started)
            if (pause > 0) delay(pause)
            // Spectateur en pause : le coup choisi attend la reprise.
            while (paused && game === g) delay(150)
            if (game !== g || g.isOver || g.current != index) return@launch
            val name = g.players[index].name
            aiExplanation = null
            when (decision) {
                is AiDecision.Play -> {
                    val check = g.play(decision.move.placements(), lex)
                    if (check.ok) {
                        lastCells = decision.move.placements().map { it.cell }.toSet()
                        lastEvent = timeoutNote + "$name joue ${words(check, g.language)} (+${check.score})"
                        timeoutNote = ""
                        aiExplanation = explain(name, decision.reason, g.language, words(check, g.language))
                        app.sounds.play(if (check.bingo) Sound.SPECIAL else Sound.PLACE)
                    } else {
                        g.pass()
                        lastEvent = timeoutNote + "$name passe son tour."
                        timeoutNote = ""
                    }
                }
                is AiDecision.Exchange -> {
                    if (g.exchange(decision.tiles)) {
                        lastEvent = timeoutNote + "$name échange ${decision.tiles.size} lettre(s)."
                    } else {
                        g.pass()
                        lastEvent = timeoutNote + "$name passe son tour."
                    }
                    timeoutNote = ""
                    lastCells = emptySet()
                }
                AiDecision.Pass -> {
                    g.pass()
                    lastEvent = timeoutNote + "$name passe son tour."
                    timeoutNote = ""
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

    private fun explain(name: String, reason: AiReason, language: Language, played: String): String {
        val out = StringBuilder("$name joue $played et marque ${reason.score} points.\n")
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
        if (linked && seat != LinkSeat.HOST) {
            // L'invité vérifie d'abord avec son dictionnaire, puis demande à l'hôte, qui joue et répond.
            val local = g.check(placements, lex)
            // Règle stricte : un mot inexistant est quand même envoyé, l'hôte fait perdre le tour.
            if (!local.ok && !(strict && local.error == RuleError.INVALID_WORD)) {
                val invalid = local.words.filter { !it.valid }.joinToString(", ") { it.text(g.language) }
                message = if (local.error == RuleError.INVALID_WORD) "Mot non reconnu : $invalid" else local.error.message
                app.sounds.play(Sound.INVALID)
            } else if (link.ask(LinkMessage.Play(g.history.size, placements))) {
                message = ""
                placer.enabled = false
            } else {
                message = "La connexion est coupée : le mot n'est pas parti."
            }
            return
        }
        val before = g.board.copy()
        val rack = g.currentPlayer.rack.toList()
        val name = g.currentPlayer.name
        val check = g.play(placements, lex)
        if (!check.ok) {
            val invalid = check.words.filter { !it.valid }.joinToString(", ") { it.text(g.language) }
            if (strict && check.error == RuleError.INVALID_WORD) {
                loseTurn(g, name, check.words.filter { !it.valid }.map { it.text(g.language) })
                return
            }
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
        if (linked) link.publish()
        val next: () -> Unit = {
            if (coachWanted && !g.isOver) propose(g, lex, before, rack, check.words.firstOrNull()?.text(g.language) ?: "", check.score) else beginTurn()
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
    private fun propose(g: Game, lex: Lexicon, before: Board, rack: List<Int>, played: String, playedScore: Int) {
        coaching = true
        freeze(g)
        coachJob = viewModelScope.launch {
            val found = withContext(Dispatchers.Default) {
                val genius = Genius(lex, g.language)
                val best = genius.better(before, rack, playedScore) ?: return@withContext Coach(played, playedScore)
                val main = g.language.decode(best.mainWord(before))
                Coach(
                    played = played,
                    playedScore = playedScore,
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
        if (linked && seat != LinkSeat.HOST) {
            askHost(LinkMessage.Exchange(g.history.size, tiles))
            return
        }
        if (!g.exchange(tiles)) {
            message = "Échange impossible : il faut au moins 7 lettres dans le sac."
            return
        }
        lastEvent = "$name échange ${tiles.size} lettre(s)."
        lastCells = emptySet()
        app.sounds.play(Sound.SHUFFLE)
        save()
        if (linked) link.publish()
        beginTurn()
    }

    /** Règle stricte : le mot n'existe pas, le tour est perdu et la main passe, sans aucun point. */
    private fun loseTurn(g: Game, name: String, rejected: List<String>) {
        placer.recallAll()
        g.penalize(rejected)
        lastEvent = "$name a proposé ${rejected.joinToString(", ")} : ce mot n'existe pas, tour perdu (0 point)."
        lastCells = emptySet()
        app.sounds.play(Sound.INVALID)
        save()
        if (linked) link.publish()
        beginTurn()
    }

    fun pass() {
        val g = game ?: return
        if (!canAct) return
        val name = g.currentPlayer.name
        placer.recallAll()
        if (linked && seat != LinkSeat.HOST) {
            askHost(LinkMessage.Pass(g.history.size))
            return
        }
        g.pass()
        lastEvent = "$name passe son tour."
        lastCells = emptySet()
        save()
        if (linked) link.publish()
        beginTurn()
    }

    fun resign() {
        val g = game ?: return
        if (!canAct) return
        placer.recallAll()
        if (linked && seat != LinkSeat.HOST) {
            askHost(LinkMessage.Resign(g.history.size))
            return
        }
        lastEvent = "${g.currentPlayer.name} abandonne."
        g.resign()
        if (linked) link.publish()
        beginTurn()
    }

    /** Appelé chaque seconde par l'écran de jeu visible. */
    fun tick() {
        if (turnSeconds <= 0 || !canAct) return
        remaining--
        if (remaining <= 0) {
            // Le temps par tour écoulé ne fait pas perdre : le tour est passé et la main va à l'adversaire.
            val name = game?.currentPlayer?.name ?: return
            val note = "Temps écoulé : $name passe son tour. "
            pass()
            // Si c'est l'ordinateur qui joue ensuite, son annonce reprendra ce texte au lieu de l'effacer.
            timeoutNote = if (game?.isOver == false && game?.currentPlayer?.isAi == true) note else ""
            lastEvent = note.trim()
        }
    }

    fun togglePause() {
        if (!spectating) return
        paused = !paused
        version++
    }

    fun choosePace(value: Int) {
        pace = value.coerceIn(0, 2)
    }

    /** Quitte la partie des deux ordinateurs : elle s'arrête, rien n'est gardé pour plus tard. */
    fun stopSpectate() {
        if (!spectating) return
        reset()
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

    // ---- Partie entre téléphones (Bluetooth, 2 à 4 joueurs) -------------------------------------------------------------

    /**
     * Ouvre (ou rouvre après une coupure) une partie entre téléphones. [ready] est appelé quand le dictionnaire
     * est chargé, donc quand ce téléphone sait juger un mot.
     */
    fun startLinked(g: Game, turnSeconds: Int, mine: Int, strictWords: Boolean, ready: () -> Unit) {
        // Une partie finie et déjà enregistrée n'est pas rouverte après une coupure.
        if (g.isOver && linked && game != null && recordedLink == linkKey(g)) {
            ready()
            return
        }
        reset()
        mode = LINK_MODE
        this.turnSeconds = turnSeconds
        strict = strictWords
        tournamentId = 0
        matchId = -1
        challengeId = ""
        lastSetup = null
        seat = mine
        game = g
        loading = true
        loadJob = viewModelScope.launch {
            lexicon = app.lexicons.get(g.language)
            loading = false
            beginTurn()
            ready()
        }
    }

    /** La partie telle que le joueur à cette place a le droit de la voir (jamais le sac ni les chevalets des autres). */
    fun viewFor(player: Int): String? = game?.let { SaveCodec.encodeFor(it, player) }

    /** Place du joueur qui a la main, ou -1 si la partie est finie ou absente. */
    fun turnSeat(): Int = game?.takeIf { !it.isOver }?.current ?: -1

    /** Hôte : un invité est parti ou n'est plus attendu ; si c'est à lui de jouer, son tour est passé. */
    fun hostRecheck() {
        val g = game ?: return
        if (linked && seat == LinkSeat.HOST && !g.isOver && feat == null && link.skips(g.current)) beginTurn() else version++
    }

    /** Hôte : le joueur qui a la main a quitté la partie pour de bon : son tour est passé, au suivant. */
    private fun skipAbsent(g: Game) {
        val name = g.currentPlayer.name
        g.pass()
        lastEvent = "$name a quitté la partie : son tour est passé."
        lastCells = emptySet()
        link.publish()
        beginTurn()
    }

    /**
     * Hôte : l'invité qui a la place [from] demande un coup. L'arbitre le vérifie avec les règles et le dictionnaire
     * de l'hôte, puis le joue. La place est celle de la connexion, jamais celle que le message prétendrait.
     */
    fun hostReceive(from: Int, message: LinkMessage): LinkOutcome {
        val g = game
        val lex = lexicon
        if (!linked || seat != LinkSeat.HOST || g == null || lex == null) return LinkOutcome.OutOfStep
        val turns = g.history.size
        val outcome = try {
            LinkReferee.receive(g, lex, from, message, strict)
        } catch (e: RuntimeException) {
            LinkOutcome.OutOfStep
        }
        if (outcome == LinkOutcome.Applied) {
            val last = g.history.getOrNull(turns)
            if (last != null) {
                note(g, last, own = false)
            } else if (g.isOver && g.resigned in g.players.indices) {
                lastEvent = "${g.players[g.resigned].name} abandonne."
            }
            // Pendant la fête d'un beau coup de l'hôte, le tour suivant s'ouvre à la fermeture de la fête.
            if (feat == null) beginTurn() else version++
        }
        return outcome
    }

    /** Invité : l'hôte a joué, ou répond à la demande de l'invité ([answer]). */
    fun linkedView(fresh: Game, answer: Boolean) {
        val old = game
        game = fresh
        if (loading) {
            // Le tour s'ouvrira quand le dictionnaire sera prêt.
            version++
            return
        }
        val last = fresh.history.lastOrNull()
        val grew = last != null && fresh.history.size > (old?.history?.size ?: 0)
        if (grew && last != null) {
            note(fresh, last, own = answer)
        } else if (fresh.isOver && old?.isOver != true && fresh.endReason == EndReason.RESIGNED && fresh.resigned in fresh.players.indices) {
            lastEvent = "${fresh.players[fresh.resigned].name} abandonne."
        }
        val mine = answer && grew && last != null && last.player == seat && last.type == TurnType.PLAY
        val lex = lexicon
        // Conseil demandé sur ce téléphone : le plateau et le chevalet d'avant ce tour se retrouvent dans l'historique.
        val advise: () -> Unit = {
            if (mine && last != null && lex != null && settings.linkCoach && !fresh.isOver) {
                propose(fresh, lex, fresh.boardBefore(fresh.history.size - 1), last.rackBefore, last.words.firstOrNull() ?: "", last.score)
            } else {
                beginTurn()
            }
        }
        if (mine && last != null && isGreat(last) && settings.celebrate) {
            celebrate(fresh, last, advise)
        } else if (mine && last != null && settings.linkCoach && lex != null && !fresh.isOver) {
            advise()
        } else if (feat != null) {
            version++
        } else {
            beginTurn()
        }
    }

    /** Invité : l'hôte n'a pas accepté la demande ; les lettres restent posées sur le plateau. */
    fun linkedRefused(text: String) {
        message = text
        placer.enabled = game?.current == seat
        app.sounds.play(Sound.INVALID)
        version++
    }

    /** La liaison a changé sans qu'un tour soit joué : redessiner. */
    fun linkedChanged() {
        version++
    }

    private fun askHost(request: LinkMessage) {
        if (link.ask(request)) placer.enabled = false else message = "La connexion est coupée : la demande n'est pas partie."
    }

    /** Quitte la partie Bluetooth pour de bon : l'autre téléphone est prévenu. */
    fun leaveLink() {
        link.quit()
        if (seat >= 0) {
            seat = -1
            reset()
        }
    }

    private fun isGreat(turn: TurnRecord): Boolean = turn.placements.size == RACK_SIZE || turn.score >= FEAT_SCORE

    /** Annonce le tour qui vient d'être joué par l'autre (ou par moi, vu de l'invité). */
    private fun note(g: Game, turn: TurnRecord, own: Boolean) {
        val name = g.players[turn.player].name
        when (turn.type) {
            TurnType.PLAY -> {
                lastCells = turn.placements.map { it.cell }.toSet()
                lastEvent = "$name joue ${turn.words.joinToString(", ")} (+${turn.score})"
                app.sounds.play(if (isGreat(turn)) Sound.SPECIAL else if (own) Sound.VALID else Sound.PLACE)
            }
            TurnType.EXCHANGE -> {
                lastCells = emptySet()
                lastEvent = "$name échange ${turn.exchanged} lettre(s)."
                app.sounds.play(Sound.SHUFFLE)
            }
            TurnType.PASS -> {
                lastCells = emptySet()
                if (turn.words.isEmpty()) {
                    lastEvent = "$name passe son tour."
                } else {
                    lastEvent = "$name a proposé ${turn.words.joinToString(", ")} : ce mot n'existe pas, tour perdu (0 point)."
                    app.sounds.play(Sound.INVALID)
                }
            }
        }
    }

    /** La fête d'un beau coup de l'invité, une fois que l'hôte a confirmé le mot. */
    private fun celebrate(g: Game, turn: TurnRecord, then: () -> Unit) {
        freeze(g)
        viewport.scale = 1f
        viewport.offset = androidx.compose.ui.geometry.Offset.Zero
        afterFeat = then
        feat = Feat(g.players[turn.player].name, turn.words.firstOrNull() ?: "", turn.score, turn.placements.size == RACK_SIZE)
    }

    private fun linkKey(g: Game): String =
        "${g.language.code}:${g.history.size}:${g.players.joinToString(",") { "${it.name}=${it.score}" }}"

    override fun onCleared() {
        link.quit()
    }

    private fun save() {
        val g = game ?: return
        // Une partie entre téléphones ne se reprend pas seule : elle n'est pas sauvegardée.
        if (g.isOver || linked || spectating) return
        val context = JSONObject()
            .put("mode", mode)
            .put("turnSeconds", turnSeconds)
            .put("strict", strict)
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
        if (linked) recordedLink = linkKey(g)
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
