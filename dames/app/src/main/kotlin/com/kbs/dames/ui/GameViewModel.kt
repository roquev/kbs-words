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
import com.kbs.dames.data.BluetoothPort
import com.kbs.dames.data.SavedEntity
import com.kbs.dames.data.Seats
import com.kbs.dames.data.Settings
import com.kbs.dames.data.TournamentEntity
import com.kbs.dames.engine.Clock
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.LinkMessage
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
    /** Camp joué sur l'autre téléphone (Bluetooth) ; nul sinon. */
    val remoteSide: Side? = null,
    /** La partie a connu un retour en arrière : elle n'entre plus dans les statistiques. */
    val undone: Boolean = false,
) {
    val linked: Boolean get() = remoteSide != null

    /** Deux Grands Maîtres jouent l'un contre l'autre ; la personne regarde. */
    val spectate: Boolean get() = mode == "SPECTATE"
    val timed: Boolean get() = minutes > 0 || moveSeconds > 0
    val timeMs: Long get() = if (moveSeconds > 0) moveSeconds * 1_000L else minutes * 60_000L

    val slot: String get() = if (mode == "TOURNAMENT") "TOUR-$tournamentId-$matchId" else mode
    val title: String get() = "$goldName contre $blackName"
    fun name(side: Side): String = if (side == Side.GOLD) goldName else blackName

    fun encode(goldMs: Long, blackMs: Long, elapsedMs: Long): String = listOf(
        mode, variant.name, aiLevel, aiSide?.name ?: "-", clean(goldName), clean(blackName), goldProfile, blackProfile,
        minutes, tournamentId, matchId, goldMs, blackMs, elapsedMs, moveSeconds, if (undone) 1 else 0,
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

    /** Partie de deux Grands Maîtres : 0 lent, 1 normal, 2 rapide (réflexion plus courte). */
    var pace by mutableIntStateOf(1)
        private set

    private var builder: MoveBuilder? = null
    private var animation: MoveAnimation? = null
    private var animationId = 0
    private var elapsedMs = 0L
    private var aiJob: Job? = null
    private var clockJob: Job? = null
    private var searcher: Searcher? = null
    private var aiPlan: List<Move> = emptyList()
    private var aiDepth = 0
    private var aiScore = 0
    private var aiMover = Side.GOLD
    private var finished = false

    val active: Boolean get() = game != null && !finished

    val link = LinkController(this, BluetoothPort(application), viewModelScope)

    fun start(config: MatchConfig, position: Position? = null) {
        link.quit()
        stopWork()
        this.config = config.copy(undone = false)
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
        link.quit()
        stopWork()
        config = MatchConfig(
            f[0], Variant.valueOf(f[1]), f[2].toInt(), Side.entries.firstOrNull { it.name == f[3] }, f[4], f[5],
            f[6].toLong(), f[7].toLong(), f[8].toInt(), f[9].toLong(), f[10].toInt(), f.getOrNull(14)?.toInt() ?: 0,
            undone = f.getOrNull(15) == "1",
        )
        goldMs = f[11].toLong()
        blackMs = f[12].toLong()
        elapsedMs = f[13].toLong()
        begin(restored)
        return true
    }

    /** Ouvre (ou rouvre après une coupure) la partie jouée à deux téléphones. */
    fun startLinked(config: MatchConfig, game: Game, gold: Long, black: Long, elapsed: Long) {
        // Une partie déjà enregistrée ne doit pas l'être une seconde fois après une coupure.
        val recorded = finished && this.config?.linked == true && this.game?.let { SaveCodec.encode(it) } == SaveCodec.encode(game)
        stopWork()
        this.config = config
        goldMs = gold
        blackMs = black
        elapsedMs = elapsed
        begin(game, recorded)
    }

    /** La partie telle qu'elle est, à envoyer à l'autre téléphone. */
    fun linkedStart(hostName: String, guestName: String): LinkMessage? {
        val g = game ?: return null
        val c = config ?: return null
        val remote = c.remoteSide ?: return null
        return LinkMessage.Start(
            remote.other, hostName, guestName, c.minutes, c.moveSeconds, goldMs, blackMs, elapsedMs, SaveCodec.encode(g),
        )
    }

    /** Coup reçu de l'autre téléphone, déjà vérifié. */
    fun remoteMove(move: Move, gold: Long, black: Long) {
        val side = config?.remoteSide ?: return
        apply(move, human = false)
        // Le temps de l'adversaire est celui que son téléphone annonce.
        if (side == Side.GOLD) goldMs = gold else blackMs = black
    }

    /** Pendule par coup : l'autre téléphone a laissé passer son temps, la main est à ce téléphone. */
    fun remotePass() {
        val c = config ?: return
        goldMs = c.timeMs
        blackMs = c.timeMs
        message = "Temps écoulé : ${link.peerName} passe son tour. À vous de jouer."
        app.sounds.play(Sound.INVALID)
        prepare()
    }

    /** La liaison ou la partie a changé sans coup joué : redessiner, et conclure si c'est fini. */
    fun linkedChanged() {
        revision++
        if (game?.over == true) finish()
    }

    fun linkedNotice(text: String) {
        message = text
        revision++
    }

    fun answerDraw(accept: Boolean) {
        link.answerDraw(accept)
        linkedChanged()
    }

    private fun begin(g: Game, recorded: Boolean = false) {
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
        aiDepth = 0
        prepare()
        startClock()
        when {
            !g.over -> maybeAi()
            recorded -> finished = true
            else -> finish()
        }
    }

    private fun prepare() {
        builder = game?.let { MoveBuilder(it.legalMoves(allPaths = true)) }
        revision++
    }

    val aiTurn: Boolean get() = game?.let { !it.over && (config?.spectate == true || config?.aiSide == it.turn) } ?: false

    /** Bluetooth : ce n'est pas à ce téléphone de jouer (tour de l'autre, coupure ou nulle en attente). */
    private val waiting: Boolean get() = config?.linked == true && !link.canPlay

    /** Le plateau est vu du côté du joueur humain, ou du joueur au trait en duel si demandé. */
    private fun flipped(g: Game): Boolean {
        val c = config ?: return false
        return when {
            c.remoteSide != null -> c.remoteSide == Side.GOLD
            c.aiSide != null -> c.aiSide == Side.GOLD
            settings.flipDuel -> g.turn == Side.BLACK
            else -> false
        }
    }

    fun board(): BoardModel? {
        val g = game ?: return null
        val b = builder
        val mine = b != null && !aiTurn && !waiting && !g.over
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
        if (g.over || paused || handoff || aiTurn || waiting) return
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
        explanation = null
        message = ""
        app.sounds.play(
            when {
                move.promotes -> Sound.PROMOTE
                move.isCapture -> Sound.CAPTURE
                else -> Sound.MOVE
            },
        )
        val c = config ?: return
        // Temps par coup : la pendule repart pour le coup suivant.
        if (c.moveSeconds > 0 && !g.over) {
            goldMs = c.timeMs
            blackMs = c.timeMs
        }
        if (human && c.linked) link.moved(move, goldMs, blackMs)
        if (human && !g.over && c.aiSide == null && !c.linked && settings.handoff) handoff = true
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
        // L'IA joue vite : sa réflexion est plafonnée, même quand la pendule lui laisse beaucoup de temps.
        var level = Level.of(c.aiLevel).forPlay().let { if (c.timed) it.withClock(remaining, c.moveSeconds > 0) else it }
        if (c.spectate && pace == PACE_FAST) level = level.copy(millis = minOf(level.millis, FAST_THINK_MS))
        val minimum = when {
            c.spectate -> PACE_PAUSE_MS[pace.coerceIn(0, PACE_PAUSE_MS.size - 1)]
            c.timed -> Clock.aiPause(remaining)
            else -> Clock.AI_PAUSE_MS
        }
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
                aiDepth = result.depth
                aiScore = result.score
                aiMover = position.turn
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
        if (aiDepth > 0 && aiPlan.firstOrNull() == move) {
            val gold = if (aiMover == Side.GOLD) aiScore else -aiScore
            parts.add("Calcul : profondeur $aiDepth, ${evalText(gold)}.")
        }
        explanation = "$move — " + parts.joinToString(" ")
    }

    fun askHint() {
        val g = game ?: return
        if (g.over || aiTurn || hint != null || config?.linked == true) return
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

    fun choosePace(value: Int) {
        pace = value.coerceIn(0, PACE_PAUSE_MS.size - 1)
        revision++
    }

    /**
     * Demi-coup où revenir : contre l'IA, la dernière position où c'est au joueur de jouer (son coup et la
     * réponse de l'IA sont annulés) ; en duel et en spectacle, le coup précédent. -1 si rien à reprendre.
     */
    private fun undoTarget(): Int {
        val g = game ?: return -1
        val c = config ?: return -1
        if (g.over || c.linked || c.mode == "TOURNAMENT") return -1
        val human = c.aiSide?.other
        for (n in g.moves.size - 1 downTo 0) {
            if (human == null || g.positions[n].turn == human) return n
        }
        return -1
    }

    /** Lu pendant la composition : relit aussi [revision]. */
    val canUndo: Boolean get() = revision >= 0 && undoTarget() >= 0

    /** Retour en arrière : la partie reprend avant le coup choisi, sans toucher à l'original. */
    fun undo() {
        val g = game ?: return
        val c = config ?: return
        val n = undoTarget()
        if (n < 0) return
        searcher?.cancel()
        aiJob?.cancel()
        thinking = false
        game = g.rewound(n)
        // Un retour en arrière sort la partie des statistiques ; le spectacle n'en a pas.
        if (!c.undone && !c.spectate) config = c.copy(undone = true)
        if (c.moveSeconds > 0) {
            goldMs = c.timeMs
            blackMs = c.timeMs
        }
        hint = null
        explanation = null
        animation = null
        handoff = false
        aiPlan = emptyList()
        aiDepth = 0
        val left = "$n coup${if (n > 1) "s" else ""} joué${if (n > 1) "s" else ""}"
        message = if (c.spectate) {
            "Retour en arrière : $left."
        } else {
            "Retour en arrière : $left. Jouez autrement, ou touchez « Conseil » pour voir le meilleur coup."
        }
        prepare()
        save()
        maybeAi()
    }

    fun pause() {
        // À deux téléphones, l'un ne peut pas figer la partie de l'autre.
        if (game?.over != false || config?.linked == true) return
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
        if (config?.linked == true) {
            link.resign()
            linkedChanged()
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
        if (c.linked) {
            if (link.offerDraw()) linkedNotice("Nulle proposée : attendez la réponse.")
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
            val r = withContext(Dispatchers.Default) { Searcher(g.variant).search(position, Level.of(8).forPlay()) }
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
                val remote = config?.remoteSide
                // Liaison coupée : les pendules attendent.
                if (remote != null && link.state != LinkState.CONNECTED) continue
                elapsedMs += spent
                if (config?.timed != true) continue
                if (g.turn == Side.GOLD) goldMs = (goldMs - spent).coerceAtLeast(0) else blackMs = (blackMs - spent).coerceAtLeast(0)
                val c = config ?: continue
                if (remote != null) {
                    // Chaque téléphone ne déclare que la fin de son propre temps.
                    val local = remote.other
                    if (g.turn == local && (if (local == Side.GOLD) goldMs else blackMs) == 0L) {
                        if (c.moveSeconds > 0) {
                            // Temps par coup : la main passe à l'adversaire.
                            val passed = link.passTurn()
                            goldMs = c.timeMs
                            blackMs = c.timeMs
                            if (passed) {
                                message = "Temps écoulé : vous passez votre tour."
                                app.sounds.play(Sound.INVALID)
                                prepare()
                            }
                        } else {
                            link.flagFell()
                        }
                        linkedChanged()
                    }
                } else if (goldMs == 0L || blackMs == 0L) {
                    if (c.moveSeconds > 0) {
                        timeRanOut(g, c)
                    } else {
                        searcher?.cancel()
                        aiJob?.cancel()
                        thinking = false
                        g.timeout(if (goldMs == 0L) Side.GOLD else Side.BLACK)
                        revision++
                        finish()
                    }
                }
            }
        }
    }

    /** Temps par coup écoulé : la main passe à l'adversaire, qui joue à la place du joueur en retard. */
    private fun timeRanOut(g: Game, c: MatchConfig) {
        val late = g.turn
        searcher?.cancel()
        aiJob?.cancel()
        thinking = false
        hint = null
        explanation = null
        val passed = g.pass()
        goldMs = c.timeMs
        blackMs = c.timeMs
        if (!passed) {
            // L'adversaire n'aurait aucun coup : lui donner la main le ferait perdre sans avoir joué.
            message = "Temps écoulé, mais ${c.name(late.other)} n'a aucun coup à jouer : le chrono repart."
            revision++
            maybeAi()
            return
        }
        message = "Temps écoulé : ${c.name(late)} passe son tour. ${c.name(late.other)} joue."
        app.sounds.play(Sound.INVALID)
        if (!g.over && c.aiSide == null && !c.spectate && settings.handoff) handoff = true
        prepare()
        save()
        if (g.over) finish() else maybeAi()
    }

    /** Sauvegarde automatique après chaque coup et à la mise en veille. */
    fun save() {
        val g = game ?: return
        val c = config ?: return
        if (g.over || finished || c.linked) return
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
        val lost = result.winner != null && (c.aiSide == result.winner || c.remoteSide == result.winner)
        app.sounds.play(if (lost) Sound.LOSE else Sound.WIN)
        app.scope.launch {
            app.repository.dao.deleteSaved(c.slot)
            // Une partie rejouée depuis l'analyseur est un exercice : elle n'est pas enregistrée.
            if (c.mode == "PRACTICE" || c.undone) return@launch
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
            val seats = Seats(
                c.goldName, c.blackName, c.goldProfile, c.blackProfile,
                if (c.aiSide == null && !c.spectate) 0 else c.aiLevel, c.aiSide,
            )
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
        // Bluetooth : changer d'écran n'arrête ni la partie ni les pendules.
        if (config?.linked == true) return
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
        link.quit()
        stopWork()
    }

    private companion object {
        const val PACE_FAST = 2

        /** Durée minimale d'un coup quand deux Grands Maîtres jouent : lent, normal, rapide. */
        val PACE_PAUSE_MS = longArrayOf(3_000L, 1_500L, 400L)

        /** Réflexion maximale en allure rapide. */
        const val FAST_THINK_MS = 500L
    }
}

private fun evalText(gold: Int): String = when {
    Searcher.isWin(gold) -> "gain forcé trouvé pour l'or"
    Searcher.isLoss(gold) -> "gain forcé trouvé pour le noir"
    gold > 10 -> "évaluation : avantage or %.1f".format(gold / 100.0)
    gold < -10 -> "évaluation : avantage noir %.1f".format(-gold / 100.0)
    else -> "évaluation : équilibre"
}
