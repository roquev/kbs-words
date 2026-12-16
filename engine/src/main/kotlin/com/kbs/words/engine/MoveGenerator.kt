package com.kbs.words.engine

/** Coup généré : cases et tuiles posées, score, et mot principal. */
class Move(
    val cells: IntArray,
    val tiles: IntArray,
    val vertical: Boolean,
    val score: Int,
    /** Première case et longueur du mot principal. */
    val wordStart: Int,
    val wordLength: Int,
) {
    val size: Int get() = cells.size

    fun placements(): List<Placement> = cells.indices.map {
        Placement(cells[it] / SIZE, cells[it] % SIZE, Tile.letter(tiles[it]), Tile.isBlank(tiles[it]))
    }

    fun wordCells(): IntArray = IntArray(wordLength) { wordStart + it * if (vertical) SIZE else 1 }

    /** Lettres du mot principal une fois le coup posé sur [board]. */
    fun mainWord(board: Board): IntArray {
        val cellsOfWord = wordCells()
        return IntArray(wordLength) { i ->
            val cell = cellsOfWord[i]
            if (!board.isEmpty(cell)) {
                Tile.letter(board.tile(cell))
            } else {
                Tile.letter(tiles[cells.indexOf(cell)])
            }
        }
    }

    fun rackAfter(rack: List<Int>): List<Int> {
        val rest = rack.toMutableList()
        for (t in tiles) rest.remove(if (Tile.isBlank(t)) BLANK else Tile.letter(t))
        return rest
    }
}

fun interface MoveSink {
    /** Les tableaux sont réutilisés : copier ce qui doit être conservé. */
    fun accept(line: Int, vertical: Boolean, start: Int, end: Int, positions: IntArray, tiles: IntArray, count: Int, score: Int)
}

/**
 * Génération exhaustive des coups légaux (algorithme d'Appel et Jacobson : cases d'ancrage et
 * contrôles croisés sur le DAWG). Instance non partageable entre fils d'exécution.
 */
class MoveGenerator(private val lexicon: Lexicon, private val language: Language) {
    private val letters = IntArray(SIZE)
    private val blankCell = BooleanArray(SIZE)
    private val cellIndex = IntArray(SIZE)
    private val masks = Array(SIZE) { IntArray(SIZE) }
    private val sums = Array(SIZE) { IntArray(SIZE) }
    private val counts = IntArray(32)

    private val leftTiles = IntArray(SIZE)
    private var leftSize = 0
    private val rightPos = IntArray(SIZE)
    private val rightTiles = IntArray(SIZE)
    private var rightSize = 0
    private val outPos = IntArray(SIZE)
    private val outTiles = IntArray(SIZE)

    private var line = 0
    private var vertical = false
    private var anchor = 0
    private var wordStart = 0
    private lateinit var sink: MoveSink

    fun generate(board: Board, rack: List<Int>, sink: MoveSink) {
        this.sink = sink
        counts.fill(0)
        for (t in rack) counts[t]++
        val first = !board.hasTiles()
        // Au premier coup, les deux orientations sont équivalentes.
        val orientations = if (first) 1 else 2
        for (o in 0 until orientations) {
            vertical = o == 1
            computeCrossChecks(board)
            for (l in 0 until SIZE) {
                if (first && l != CENTER) continue
                line = l
                loadLine(board, l)
                for (p in 0 until SIZE) {
                    if (!isAnchor(board, l, p, first)) continue
                    anchor = p
                    leftSize = 0
                    rightSize = 0
                    if (p > 0 && letters[p - 1] >= 0) {
                        var s = p - 1
                        while (s > 0 && letters[s - 1] >= 0) s--
                        wordStart = s
                        var node = Lexicon.ROOT
                        var ok = true
                        for (i in s until p) {
                            val e = lexicon.edge(node, letters[i])
                            if (e < 0) {
                                ok = false
                                break
                            }
                            node = lexicon.childOf(e)
                        }
                        if (ok) extend(p, node, false)
                    } else {
                        var limit = 0
                        var q = p - 1
                        while (q >= 0 && letters[q] < 0 && !isAnchor(board, l, q, first)) {
                            limit++
                            q--
                        }
                        wordStart = -1
                        leftPart(Lexicon.ROOT, limit)
                    }
                }
            }
        }
    }

    fun allMoves(board: Board, rack: List<Int>): ArrayList<Move> {
        val out = ArrayList<Move>(256)
        generate(board, rack) { line, vertical, start, end, pos, tiles, count, score ->
            out.add(
                Move(
                    IntArray(count) { cellOf(line, pos[it], vertical) },
                    tiles.copyOf(count),
                    vertical,
                    score,
                    cellOf(line, start, vertical),
                    end - start,
                ),
            )
        }
        return out
    }

    /** Meilleur score accessible, sans allouer de coups (simulation). */
    fun bestScore(board: Board, rack: List<Int>): Int {
        var best = 0
        generate(board, rack) { _, _, _, _, _, _, _, score -> if (score > best) best = score }
        return best
    }

    /** Premier coup de score maximal, ou null. */
    fun bestMove(board: Board, rack: List<Int>): Move? {
        var best: Move? = null
        generate(board, rack) { line, vertical, start, end, pos, tiles, count, score ->
            if (best == null || score > best!!.score) {
                best = Move(
                    IntArray(count) { cellOf(line, pos[it], vertical) },
                    tiles.copyOf(count),
                    vertical,
                    score,
                    cellOf(line, start, vertical),
                    end - start,
                )
            }
        }
        return best
    }

    private fun cellOf(line: Int, pos: Int, vertical: Boolean): Int =
        if (vertical) pos * SIZE + line else line * SIZE + pos

    private fun loadLine(board: Board, l: Int) {
        for (p in 0 until SIZE) {
            val cell = cellOf(l, p, vertical)
            cellIndex[p] = cell
            if (board.isEmpty(cell)) {
                letters[p] = -1
                blankCell[p] = false
            } else {
                letters[p] = Tile.letter(board.tile(cell))
                blankCell[p] = Tile.isBlank(board.tile(cell))
            }
        }
    }

    private fun isAnchor(board: Board, l: Int, p: Int, first: Boolean): Boolean {
        val cell = cellOf(l, p, vertical)
        if (!board.isEmpty(cell)) return false
        if (first) return l == CENTER && p == CENTER
        val r = cell / SIZE
        val c = cell % SIZE
        return board.occupied(r - 1, c) || board.occupied(r + 1, c) ||
            board.occupied(r, c - 1) || board.occupied(r, c + 1)
    }

    private fun computeCrossChecks(board: Board) {
        val word = IntArray(SIZE)
        val all = (1 shl language.size) - 1
        for (l in 0 until SIZE) {
            for (p in 0 until SIZE) {
                masks[l][p] = all
                sums[l][p] = -1
                if (!board.isEmpty(cellOf(l, p, vertical))) continue
                var first = l
                while (first > 0 && !board.isEmpty(cellOf(first - 1, p, vertical))) first--
                var last = l
                while (last < SIZE - 1 && !board.isEmpty(cellOf(last + 1, p, vertical))) last++
                if (first == last) continue
                var sum = 0
                for (i in first..last) {
                    if (i == l) continue
                    val t = board.tile(cellOf(i, p, vertical))
                    word[i - first] = Tile.letter(t)
                    if (!Tile.isBlank(t)) sum += language.value(Tile.letter(t))
                }
                var mask = 0
                for (letter in 0 until language.size) {
                    word[l - first] = letter
                    if (lexicon.contains(word, last - first + 1)) mask = mask or (1 shl letter)
                }
                masks[l][p] = mask
                sums[l][p] = sum
            }
        }
    }

    private fun leftPart(node: Int, limit: Int) {
        extend(anchor, node, false)
        if (limit == 0 || node == 0) return
        var e = node
        while (true) {
            val letter = lexicon.letterOf(e)
            val child = lexicon.childOf(e)
            if (child != 0) {
                if (counts[letter] > 0) pushLeft(letter, letter, child, limit)
                if (counts[BLANK] > 0) pushLeft(BLANK, Tile.of(letter, true), child, limit)
            }
            if (lexicon.isLast(e)) break
            e++
        }
    }

    private fun pushLeft(rackTile: Int, tile: Int, child: Int, limit: Int) {
        counts[rackTile]--
        leftTiles[leftSize++] = tile
        leftPart(child, limit - 1)
        leftSize--
        counts[rackTile]++
    }

    private fun extend(pos: Int, node: Int, wordEnd: Boolean) {
        if (pos < SIZE && letters[pos] >= 0) {
            val e = lexicon.edge(node, letters[pos])
            if (e >= 0) extend(pos + 1, lexicon.childOf(e), lexicon.isWordEnd(e))
            return
        }
        if (wordEnd && pos > anchor) record(pos)
        if (pos >= SIZE || node == 0) return
        val mask = masks[line][pos]
        var e = node
        while (true) {
            val letter = lexicon.letterOf(e)
            if (mask and (1 shl letter) != 0) {
                if (counts[letter] > 0) place(pos, letter, letter, e)
                if (counts[BLANK] > 0) place(pos, BLANK, Tile.of(letter, true), e)
            }
            if (lexicon.isLast(e)) break
            e++
        }
    }

    private fun place(pos: Int, rackTile: Int, tile: Int, e: Int) {
        counts[rackTile]--
        rightPos[rightSize] = pos
        rightTiles[rightSize] = tile
        rightSize++
        extend(pos + 1, lexicon.childOf(e), lexicon.isWordEnd(e))
        rightSize--
        counts[rackTile]++
    }

    private fun record(end: Int) {
        val count = leftSize + rightSize
        for (i in 0 until leftSize) {
            outPos[i] = anchor - leftSize + i
            outTiles[i] = leftTiles[i]
        }
        for (i in 0 until rightSize) {
            outPos[leftSize + i] = rightPos[i]
            outTiles[leftSize + i] = rightTiles[i]
        }
        // Une tuile isolée formant deux mots a déjà été trouvée à l'horizontale.
        if (vertical && count == 1 && sums[line][outPos[0]] >= 0) return

        val start = if (wordStart >= 0) wordStart else anchor - leftSize
        var main = 0
        var factor = 1
        var crosses = 0
        var next = 0
        for (p in start until end) {
            if (letters[p] >= 0) {
                if (!blankCell[p]) main += language.value(letters[p])
                continue
            }
            val tile = outTiles[next++]
            val value = if (Tile.isBlank(tile)) 0 else language.value(Tile.letter(tile))
            val premium = Layout.premium(cellIndex[p])
            main += value * premium.letterFactor
            factor *= premium.wordFactor
            if (sums[line][p] >= 0) {
                crosses += (sums[line][p] + value * premium.letterFactor) * premium.wordFactor
            }
        }
        val score = main * factor + crosses + if (count == RACK_SIZE) BINGO_BONUS else 0
        sink.accept(line, vertical, start, end, outPos, outTiles, count, score)
    }
}
