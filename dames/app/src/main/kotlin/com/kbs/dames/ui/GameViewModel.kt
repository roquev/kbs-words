package com.kbs.dames.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbs.dames.DamesApp
import com.kbs.dames.audio.Sound
import com.kbs.dames.data.SavedEntity
import com.kbs.dames.data.Seats
import com.kbs.dames.data.Settings
import com.kbs.dames.data.TournamentEntity
import com.kbs.dames.engine.Clock
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.withClock
import com.kbs.dames.engine.Move
import com.kbs.dames.engine.MoveBuilder
import com.kbs.dames.engine.MoveGenerator
import com.kbs.dames.engine.Position
import com.kbs.dames.engine.SaveCodec
import com.kbs.dames.engine.Searcher
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Tournament
import com.kbs.dames.engine.Trophy
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.components.BoardModel
import com.kbs.dames.ui.components.MoveAnimation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Réglages d'une partie ; [aiSide] est nul en duel. */
data class MatchConfig(
    val mode: String,
    val variant: Variant,
    val aiLevel: Int,
    val aiSide: Side?,
    val goldName: String,
    val blackName: String,
    val goldProfile: Long,
    val blackProfile: Long,
    val minutes: Int,
    val tournamentId: Long = 0,
    val matchId: Int = -1,
    /** Secondes par coup ; 0 si la pendule compte par partie ou s'il n'y en a pas. */
    val moveSeconds: Int = 0,
    /** Partie par Bluetooth : le camp de ce téléphone, sinon null. */
    val localSide: Side? = null,
    /** Partie par Bluetooth : identifiant partagé avec l'autre téléphone. */
    val linkId: String = "",
) {
    val timed: Boolean get() = minutes > 0 || moveSeconds > 0
    val timeMs: Long get() = if (moveSeconds > 0) moveSeconds * 1_000L else minutes * 60_000L

    val slot: String get() = if (mode == "TOURNAMENT") "TOUR-$tournamentId-$matchId" else mode
    val title: String get() = "$goldName contre $blackName"
    fun name(side: Side): String = if (side == Side.GOLD) goldName else blackName

    fun encode(goldMs: Long, blackMs: Long, elapsedMs: Long): String = listOf(
        mode, variant.name, aiLevel, aiSide?.name ?: "-", clean(goldName), clean(blackName), goldProfile, blackProfile,
        minutes, tournamentId, matchId, goldMs, blackMs, elapsedMs, moveSeconds,
    ).joinToString("\t")

    private fun clean(s: String) = SaveCodec.clean(s)
}

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DamesApp
    var settings = Settings()

    var game: Game? = null
        private set
    var config: MatchConfig? = null
        private set

    /** Change à chaque évènement de la partie : la partie elle-même n'est pas observable. */
    var revision by mutableIntStateOf(0)
        private set
    var thinking by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var goldMs by mutableLongStateOf(0L)
        private set
    var blackMs by mutableLongStateOf(0L)
        private set
    var hint by mutableStateOf<Move?>(null)
        private set
    var message by mutableStateOf("")
        private set
    var explanation by mutableStateOf<String?>(null)
        private set
    var newTrophies by mutableStateOf(emptyList<Trophy>())
        private set
    var recordId by mutableLongStateOf(0L)
        private set
    /** Duel : le plateau attend que le joueur suivant confirme. */
    var handoff by mutableStateOf(false)
        private set

    private var builder: MoveBuilder? = null
    private var animation: MoveAnimation? = null
    private var animationId = 0
    private var elapsedMs = 0L
    private var aiJob: Job? = null
    private var clockJob: Job? = null
    private var searcher: Searcher? = null
    private var aiPlan: List<Move> = emptyList()
    private var finished = false
    private var recordedLink = ""

    val bluetooth = BluetoothMatch(this, viewModelScope)

    val active: Boolean get() = game != null && !finished

    /** En Bluetooth, on ne joue que ses propres pièces, liaison établie. */
    private fun mayPlay(g: Game): Boolean {
        val mine = config?.localSide ?: return true
        return g.turn == mine && bluetooth.connected
    }

    fun start(config: MatchConfig, position: Position? = null) {
        bluetooth.quit()
        stopWork()
        this.config = config
        goldMs = config.timeMs
        blackMs = config.timeMs
        elapsedMs = 0
        begin(if (position == null) Game(config.variant) else Game(config.variant, position))
        save()
    }

    /** Reprend une partie sauvegardée ; faux si la sauvegarde est illisible. */
    fun resume(saved: SavedEntity): Boolean {
        val f = saved.context.split("\t")
        val restored = SaveCodec.decode(saved.game)
        if (restored == null || f.size < 14) {
            app.scope.launch { app.repository.dao.deleteSaved(saved.slot) }
            return false
        }
        bluetooth.quit()
        stopWork()
        config = MatchConfig(
            f[0], Variant.valueOf(f[1]), f[2].toInt(), Side.entries.firstOrNull { it.name == f[3] }, f[4], f[5],
            f[6].toLong(), f[7].toLong(), f[8].toInt(), f[9].toLong(), f[10].toInt(), f.getOrNull(14)?.toInt() ?: 0,
        )
        goldMs = f[11].toLong()
        blackMs = f[12].toLong()
        elapsedMs = f[13].toLong()
        begin(restored)
        return true
    }

    /** Affiche la partie partagée avec l'autre téléphone (début, reprise ou revanche). */
    internal fun startRemote(config: MatchConfig, shared: Game, gold: Long, black: Long) {
        stopWork()
        val sameMatch = this.config?.linkId == config.linkId
        this.config = config
        goldMs = gold
        blackMs = black
        if (!sameMatch) elapsedMs = 0
        begin(shared)
    }

    /** Coup reçu de l'adversaire ; [moverMs] est le temps qui lui restait. */
    internal fun applyRemote(move: Move, moverMs: Long) {
        val g = game ?: return
        val c = config ?: return
        if (c.minutes > 0) {
            if (g.turn == Side.GOLD) goldMs = moverMs else blackMs = moverMs
        }
        builder?.clear()
        apply(move, human = false)
    }

    /** Fin de partie décidée avec l'adversaire : abandon, temps écoulé ou nulle. */
    internal fun endRemote(end: (Game) -> Unit) {
        val g = game ?: return
        if (g.over) return
        end(g)
        revision++
        finish()
    }

    internal fun tell(text: String) {
        message = text
        revision++
    }

    private fun begin(g: Game) {
        game = g
        finished = false
        paused = false
        hint = null
        explanation = null
        message = ""
        newTrophies = emptyList()
        recordId = 0
        handoff = false
        animation = null
        aiPlan = emptyList()
        prepare()
        startClock()
        if (g.over) finish() else maybeAi()
    }

    private fun prepare() {
        builder = game?.let { MoveBuilder(it.legalMoves(allPaths = true)) }
        revision++
    }

    val aiTurn: Boolean get() = game?.let { !it.over && config?.aiSide == it.turn } ?: false

    /** Le plateau est vu du côté du joueur humain, ou du joueur au trait en duel si demandé. */
    private fun flipped(g: Game): Boolean {
        val c = config ?: return false
        return when {
            c.localSide != null -> c.localSide == Side.BLACK
            c.aiSide != null -> c.aiSide == Side.GOLD
            settings.flipDuel -> g.turn == Side.BLACK
            else -> false
        }
    }

    fun board(): BoardModel? {
        val g = game ?: return null
        val b = builder
        val mine = b != null && !aiTurn && !g.over && mayPlay(g)
        return BoardModel(
            variant = g.variant,
            position = g.position,
            flipped = flipped(g),
            path = if (mine) b!!.path.toList() else emptyList(),
            steps = if (mine) b!!.steps else emptySet(),
            destinations = if (mine) b!!.destinations else emptySet(),
            movable = if (mine) b!!.movable else emptySet(),
            mustCapture = mine && g.legalMoves().any { it.isCapture },
            taken = if (mine) b!!.takenSoFar else 0,
            last = g.moves.lastOrNull(),
            hint = hint,
            animation = animation,
        )
    }

    fun tap(square: Int) {
        val g = game ?: return
        val b = builder ?: return
        if (g.over || paused || handoff || aiTurn) return
        if (!mayPlay(g)) {
            message = if (bluetooth.connected) "Ce n'est pas votre tour." else "La liaison Bluetooth est coupée."
            revision++
            return
        }
        val before = b.path.toList()
        val move = b.tap(square)
        explanation = null
        if (move != null) {
            apply(move, human = true)
        } else {
            val after = b.path
            message = when {
                after.isNotEmpty() && after != before -> {
                    app.sounds.play(Sound.SELECT)
                    if (after.size > 1) "Continuez la rafle." else ""
                }
                after.isEmpty() && g.position.pieces(g.turn) and (1L shl square) != 0L && square !in b.movable -> {
                    app.sounds.play(Sound.INVALID)
                    if (g.legalMoves().any { it.isCapture }) {
                        if (g.variant.majorityCapture) "Prise obligatoire : il faut prendre le plus grand nombre de pièces."
                        else "Prise obligatoire."
                    } else "Cette pièce ne peut pas bouger."
                }
                else -> ""
            }
            revision++
        }
    }

    fun cancelSelection() {
        builder?.clear()
        message = ""
        revision++
    }

    private fun apply(move: Move, human: Boolean) {
        val g = game ?: return
        val before = g.position
        if (!g.play(move)) return
        animation = MoveAnimation(++animationId, before, move)
        hint = null
        message = ""
        app.sounds.play(
            when {
                move.promotes -> Sound.PROMOTE
                move.isCapture -> Sound.CAPTURE
                else -> Sound.MOVE
            },
        )
        val c = config ?: return
        if (human && c.localSide != null) {
            bluetooth.sendMove(g.moves.size - 1, move, if (c.localSide == Side.GOLD) goldMs else blackMs)
        }
        // Temps par coup : la pendule repart pour le coup suivant.
        if (c.moveSeconds > 0 && !g.over) {
            goldMs = c.timeMs
            blackMs = c.timeMs
        }
        if (human && !g.over && c.aiSide == null && c.localSide == null && settings.handoff) handoff = true
        prepare()
        save()
        if (g.over) finish() else maybeAi()
    }

    fun acceptHandoff() {
        handoff = false
        revision++
    }

    private fun maybeAi() {
        val g = game ?: return
        val c = config ?: return
        if (!aiTurn || paused) return
        aiJob?.cancel()
        val remaining = if (g.turn == Side.GOLD) goldMs else blackMs
        val level = Level.of(c.aiLevel).let { if (c.timed) it.withClock(remaining, c.moveSeconds > 0) else it }
        val minimum = if (c.timed) Clock.aiPause(remaining) else 650L
        val s = Searcher(g.variant)
        searcher = s
        thinking = true
        val position = g.position
        val seen = g.hashes()
        aiJob = viewModelScope.launch {
            val started = System.currentTimeMillis()
            val result = withContext(Dispatchers.Default) { s.search(position, level, seen, System.nanoTime()) }
            // Un coup instantané serait illisible : on laisse voir le plateau.
            delay((minimum - (System.currentTimeMillis() - started)).coerceAtLeast(0))
            thinking = false
            if (result != null && game === g && g.position == position && !paused) {
                aiPlan = result.line
                apply(result.move, human = false)
            }
        }
    }

    /** Explique le dernier coup de l'IA à partir de faits calculés (aucune phrase inventée). */
    fun explain() {
        val g = game ?: return
        val move = g.moves.lastOrNull() ?: return
        val before = g.positions[g.positions.size - 2]
        val after = g.position
        val generator = MoveGenerator(g.variant)
        val parts = ArrayList<String>()
        val legal = generator.moves(before)
        if (legal.size == 1) parts.add("C'était le seul coup autorisé.")
        if (move.isCapture) parts.add("Il prend ${move.captures} pièce${if (move.captures > 1) "s" else ""}.")
        if (move.promotes) parts.add("Il obtient une dame.")
        val replies = generator.moves(after)
        val offered = replies.firstOrNull()?.takeIf { it.isCapture }
        if (offered != null) parts.add("Il vous oblige à prendre (${offered}).")
        if (aiPlan.size > 1 && aiPlan.first() == move) {
            parts.add("Suite envisagée par le Grand Maître : " + aiPlan.drop(1).take(5).joinToString("  ") + ".")
        }
        if (parts.isEmpty()) parts.add("Coup calme qui améliore la position selon le calcul du niveau ${config?.aiLevel}.")
        explanation = "$move — " + parts.joinToString(" ")
    }

    fun askHint() {
        val g = game ?: return
        // Pas de conseil de l'IA contre un adversaire humain à distance.
        if (g.over || aiTurn || hint != null || config?.localSide != null) return
        val position = g.position
        val seen = g.hashes()
        message = "Le Grand Maître réfléchit…"
        viewModelScope.launch {
            val level = Level.of(8)
            val r = withContext(Dispatchers.Default) { Searcher(g.variant).search(position, level, seen) }
            if (game === g && g.position == position && r != null) {
                hint = r.move
                message = "Conseil : ${r.move}"
                revision++
            }
        }
    }

    fun pause() {
        // On ne peut pas arrêter la pendule de l'autre téléphone.
        if (game?.over != false || config?.localSide != null) return
        paused = true
        searcher?.cancel()
        aiJob?.cancel()
        thinking = false
        save()
    }

    fun unpause() {
        paused = false
        maybeAi()
    }

    fun resign(side: Side) {
        val g = game ?: return
        val mine = config?.localSide
        if (mine != null) {
            if (!g.over && bluetooth.connected) {
                bluetooth.sendResign()
                endRemote { it.resign(mine) }
            }
            return
        }
        g.resign(side)
        revision++
        finish()
    }

    /** Nulle par accord ; contre l'IA, elle n'est acceptée que si la position est équilibrée. */
    fun offerDraw() {
        val g = game ?: return
        val c = config ?: return
        if (g.over) return
        if (c.localSide != null) {
            bluetooth.offerDraw()
            return
        }
        if (c.aiSide == null) {
            g.agreeDraw()
            revision++
            finish()
            return
        }
        val position = g.position
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { Searcher(g.variant).search(position, Level.of(8)) }
            if (game !== g || g.position != position || r == null) return@launch
            val forAi = if (position.turn == c.aiSide) r.score else -r.score
            if (g.moves.size >= 30 && forAi <= 20) {
                g.agreeDraw()
                revision++
                finish()
            } else {
                message = "Le Grand Maître refuse la nulle."
            }
        }
    }

    private fun startClock() {
        clockJob?.cancel()
        clockJob = viewModelScope.launch {
            var last = System.currentTimeMillis()
            while (true) {
                delay(200)
                val now = System.currentTimeMillis()
                val spent = now - last
                last = now
                val g = game ?: break
                if (g.over || paused || handoff) continue
                val mine = config?.localSide
                // Liaison coupée : les pendules attendent.
                if (mine != null && !bluetooth.connected) continue
                elapsedMs += spent
                if (config?.timed != true) continue
                if (g.turn == Side.GOLD) goldMs = (goldMs - spent).coerceAtLeast(0) else blackMs = (blackMs - spent).coerceAtLeast(0)
                // En Bluetooth, chaque téléphone ne fait tomber que sa propre pendule.
                val fallen = when (mine) {
                    null -> goldMs == 0L || blackMs == 0L
                    Side.GOLD -> goldMs == 0L
                    Side.BLACK -> blackMs == 0L
                }
                if (fallen) {
                    if (mine != null) bluetooth.sendTimeout()
                    searcher?.cancel()
                    aiJob?.cancel()
                    thinking = false
                    g.timeout(mine ?: if (goldMs == 0L) Side.GOLD else Side.BLACK)
                    revision++
                    finish()
                }
            }
        }
    }

    /** Sauvegarde automatique après chaque coup et à la mise en veille. */
    fun save() {
        val g = game ?: return
        val c = config ?: return
        // Une partie par Bluetooth ne se reprend pas seul : elle n'est pas sauvegardée.
        if (g.over || finished || c.localSide != null) return
        val entity = SavedEntity(c.slot, SaveCodec.encode(g), c.encode(goldMs, blackMs, elapsedMs), c.title, System.currentTimeMillis())
        app.scope.launch { app.repository.dao.saveGame(entity) }
    }

    private fun finish() {
        val g = game ?: return
        val c = config ?: return
        val result = g.result ?: return
        if (finished) return
        finished = true
        thinking = false
        if (c.localSide != null) {
            // Après une reconnexion, une partie déjà finie n'est pas enregistrée deux fois.
            if (c.linkId == recordedLink) return
            recordedLink = c.linkId
        }
        val victor = result.winner
        val lost = victor != null && (c.aiSide == victor || c.localSide == victor.other)
        app.sounds.play(if (lost) Sound.LOSE else Sound.WIN)
        app.scope.launch {
            app.repository.dao.deleteSaved(c.slot)
            // Une partie rejouée depuis l'analyseur est un exercice : elle n'est pas enregistrée.
            if (c.mode == "PRACTICE") return@launch
            var tournament: Tournament? = null
            var entity: TournamentEntity? = null
            if (c.mode == "TOURNAMENT") {
                entity = app.repository.dao.tournament(c.tournamentId)
                tournament = entity?.let { Tournament.decode(it.data) }
                val match = tournament?.matches?.firstOrNull { it.id == c.matchId }
                if (tournament != null && match != null) {
                    val winner = when (result.winner) {
                        Side.GOLD -> match.goldPlayer
                        Side.BLACK -> match.blackPlayer
                        null -> -1
                    }
                    tournament.record(match.id, winner)
                    val champion = tournament.champion
                    app.repository.dao.saveTournament(
                        entity!!.copy(data = tournament.encode(), champion = champion?.name ?: "", championProfile = champion?.profileId ?: 0),
                    )
                }
            }
            val seats = Seats(c.goldName, c.blackName, c.goldProfile, c.blackProfile, if (c.aiSide == null) 0 else c.aiLevel, c.aiSide)
            val (id, unlocked) = app.repository.recordGame(g, c.mode, seats, elapsedMs)
            recordId = id
            val champion = tournament?.champion
            val extra = if (champion != null && champion.profileId != 0L) app.repository.refreshTrophies(champion.profileId) else emptyList()
            newTrophies = (unlocked + extra).distinct()
            if (newTrophies.isNotEmpty()) app.sounds.play(Sound.TROPHY)
        }
    }

    /** Quitte l'écran : la partie reste sauvegardée. */
    fun leave() {
        // La partie par Bluetooth continue pendant qu'on visite un autre écran.
        if (config?.localSide != null) return
        searcher?.cancel()
        aiJob?.cancel()
        clockJob?.cancel()
        thinking = false
        save()
    }

    /** Reprise après être revenu sur l'écran de jeu. */
    fun enter() {
        if (game?.over == false) {
            startClock()
            if (!thinking) maybeAi()
        }
    }

    private fun stopWork() {
        searcher?.cancel()
        aiJob?.cancel()
        clockJob?.cancel()
        thinking = false
    }

    override fun onCleared() {
        bluetooth.abort()
        stopWork()
    }
}
