package com.kbs.words.engine

import kotlin.random.Random

/** Participant : [aiLevel] = 0 pour un humain, 1..10 pour l'ordinateur. */
class PlayerState(
    val name: String,
    val aiLevel: Int = 0,
    val profileId: Long = 0,
    val rack: MutableList<Int> = mutableListOf(),
    var score: Int = 0,
) {
    val isAi: Boolean get() = aiLevel > 0
}

enum class TurnType { PLAY, EXCHANGE, PASS }

data class TurnRecord(
    val player: Int,
    val type: TurnType,
    val rackBefore: List<Int>,
    val placements: List<Placement> = emptyList(),
    val words: List<String> = emptyList(),
    val score: Int = 0,
    val exchanged: Int = 0,
)

enum class EndReason { NONE, RACK_EMPTIED, SCORELESS, RESIGNED }

class Game(
    val language: Language,
    val players: List<PlayerState>,
    val board: Board,
    val bag: MutableList<Int>,
    val seed: Long,
    var current: Int = 0,
    var scoreless: Int = 0,
    var endReason: EndReason = EndReason.NONE,
    val history: MutableList<TurnRecord> = mutableListOf(),
    var resigned: Int = -1,
) {
    val isOver: Boolean get() = endReason != EndReason.NONE
    val currentPlayer: PlayerState get() = players[current]

    /** Tours sans points consécutifs qui terminent la partie. */
    val scorelessLimit: Int get() = maxOf(6, players.size * 2)

    val canExchange: Boolean get() = !isOver && bag.size >= RACK_SIZE

    fun check(placements: List<Placement>, lexicon: Lexicon): MoveCheck =
        Rules.check(board, placements, language, lexicon)

    fun holds(tiles: List<Int>): Boolean {
        val rest = currentPlayer.rack.toMutableList()
        return tiles.all { rest.remove(it) }
    }

    /** Joue le coup s'il est légal ; sinon la partie reste inchangée. */
    fun play(placements: List<Placement>, lexicon: Lexicon): MoveCheck {
        check(!isOver) { "La partie est terminée" }
        val tiles = placements.map { it.rackTile }
        require(holds(tiles)) { "Lettres absentes du chevalet" }
        val result = check(placements, lexicon)
        if (!result.ok) return result
        val player = currentPlayer
        val before = player.rack.toList()
        board.apply(placements)
        for (t in tiles) player.rack.remove(t)
        player.score += result.score
        history.add(
            TurnRecord(current, TurnType.PLAY, before, placements.toList(), result.words.map { it.text(language) }, result.score),
        )
        draw(player)
        scoreless = if (result.score > 0) 0 else scoreless + 1
        if (player.rack.isEmpty() && bag.isEmpty()) finishByEmptyRack(current) else afterTurn()
        return result
    }

    fun exchange(tiles: List<Int>): Boolean {
        if (!canExchange || tiles.isEmpty() || !holds(tiles)) return false
        val player = currentPlayer
        val before = player.rack.toList()
        for (t in tiles) player.rack.remove(t)
        draw(player)
        bag.addAll(tiles)
        bag.shuffle(Random(seed * 31 + history.size))
        history.add(TurnRecord(current, TurnType.EXCHANGE, before, exchanged = tiles.size))
        scoreless++
        afterTurn()
        return true
    }

    fun pass() {
        check(!isOver) { "La partie est terminée" }
        history.add(TurnRecord(current, TurnType.PASS, currentPlayer.rack.toList()))
        scoreless++
        afterTurn()
    }

    /**
     * Règle « mot inexistant = tour perdu » : le joueur qui a la main a proposé un mot qui n'existe pas. Rien n'est
     * posé, ses lettres restent au chevalet, il marque 0 point et la main passe. Le tour est noté comme un tour
     * passé, avec les mots refusés pour que tout le monde puisse le raconter.
     */
    fun penalize(rejected: List<String>) {
        check(!isOver) { "La partie est terminée" }
        history.add(TurnRecord(current, TurnType.PASS, currentPlayer.rack.toList(), words = rejected))
        scoreless++
        afterTurn()
    }

    /** Abandon : la partie s'arrête et le joueur courant ne peut pas la gagner. */
    fun resign() {
        if (isOver) return
        resigned = current
        endReason = EndReason.RESIGNED
    }

    private fun afterTurn() {
        if (scoreless >= scorelessLimit) {
            for (p in players) p.score -= rackValue(p.rack)
            endReason = EndReason.SCORELESS
        } else {
            current = (current + 1) % players.size
        }
    }

    private fun finishByEmptyRack(winner: Int) {
        var total = 0
        for ((i, p) in players.withIndex()) {
            if (i == winner) continue
            val value = rackValue(p.rack)
            p.score -= value
            total += value
        }
        players[winner].score += total
        endReason = EndReason.RACK_EMPTIED
    }

    fun rackValue(rack: List<Int>): Int = rack.sumOf { language.value(it) }

    fun draw(player: PlayerState) {
        while (player.rack.size < RACK_SIZE && bag.isNotEmpty()) player.rack.add(bag.removeAt(bag.lastIndex))
    }

    /** Indices des vainqueurs (plusieurs en cas d'égalité). Vide tant que la partie continue. */
    fun winners(): List<Int> {
        if (!isOver) return emptyList()
        val eligible = players.indices.filter { it != resigned }
        val best = eligible.maxOf { players[it].score }
        return eligible.filter { players[it].score == best }
    }

    /** Plateau tel qu'il était avant le tour [turn] de l'historique. */
    fun boardBefore(turn: Int): Board {
        val b = Board()
        for (i in 0 until turn) b.apply(history[i].placements)
        return b
    }

    /** Ce que le joueur [index] peut légitimement savoir : jamais les chevalets adverses. */
    fun viewFor(index: Int): PlayerView {
        val unseen = IntArray(32)
        for (i in 0 until language.size) unseen[i] = language.counts[i]
        unseen[BLANK] = language.blanks
        for (cell in 0 until SIZE * SIZE) {
            if (!board.isEmpty(cell)) {
                val t = board.tile(cell)
                unseen[if (Tile.isBlank(t)) BLANK else Tile.letter(t)]--
            }
        }
        for (t in players[index].rack) unseen[t]--
        return PlayerView(
            language = language,
            board = board.copy(),
            rack = players[index].rack.toList(),
            unseen = unseen,
            bagSize = bag.size,
            opponentRackSizes = players.indices.filter { it != index }.map { players[it].rack.size },
            scoreLead = players[index].score -
                (players.indices.filter { it != index }.maxOfOrNull { players[it].score } ?: 0),
        )
    }

    companion object {
        fun create(language: Language, players: List<PlayerState>, seed: Long): Game {
            require(players.size in 1..4) { "De 1 à 4 joueurs" }
            val bag = ArrayList<Int>(language.tileTotal)
            for (i in 0 until language.size) repeat(language.counts[i]) { bag.add(i) }
            repeat(language.blanks) { bag.add(BLANK) }
            val random = Random(seed)
            bag.shuffle(random)
            val game = Game(language, players, Board(), bag, seed)
            for (p in players) {
                p.rack.clear()
                p.score = 0
                game.draw(p)
            }
            game.current = random.nextInt(players.size)
            return game
        }
    }
}

/** Vue d'un joueur, seule entrée de l'IA et du Génie KBS. */
data class PlayerView(
    val language: Language,
    val board: Board,
    val rack: List<Int>,
    /** Nombre de tuiles de chaque type non visibles (sac + chevalets adverses). */
    val unseen: IntArray,
    val bagSize: Int,
    val opponentRackSizes: List<Int>,
    val scoreLead: Int,
)
