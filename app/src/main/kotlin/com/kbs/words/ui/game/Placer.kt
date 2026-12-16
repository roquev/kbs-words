package com.kbs.words.ui.game

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.kbs.words.engine.BLANK
import com.kbs.words.engine.Board
import com.kbs.words.engine.Placement
import com.kbs.words.engine.SIZE
import com.kbs.words.engine.Tile
import com.kbs.words.ui.components.BoardViewport

data class RackItem(val id: Int, val tile: Int)
data class Pending(val cell: Int, val itemId: Int, val letter: Int, val blank: Boolean)
data class Drag(val itemId: Int, val fromCell: Int)
data class BlankRequest(val cell: Int, val itemId: Int)

/** Lettres en cours de placement : toucher ou glisser-déposer, avant validation. */
@Stable
class Placer {
    private var nextId = 0
    private var board = Board()
    private var rack: MutableList<Int> = mutableListOf()

    val items = mutableStateListOf<RackItem>()
    val pending = mutableStateListOf<Pending>()
    var selected by mutableStateOf<Int?>(null)
        private set
    var cursor by mutableStateOf<Int?>(null)
        private set
    var drag by mutableStateOf<Drag?>(null)
        private set
    var dragPosition by mutableStateOf(Offset.Zero)
    var blankRequest by mutableStateOf<BlankRequest?>(null)
        private set
    var enabled by mutableStateOf(true)

    /** Zone du chevalet à l'écran et hauteur de la tuile tenue au-dessus du doigt. */
    var rackRect = Rect.Zero
    var lift = 0f

    fun load(board: Board, rack: MutableList<Int>) {
        this.board = board
        this.rack = rack
        recallAll()
        items.clear()
        for (tile in rack) items.add(RackItem(nextId++, tile))
    }

    fun placements(): List<Placement> =
        pending.map { Placement(it.cell / SIZE, it.cell % SIZE, it.letter, it.blank) }

    /** Tuiles en attente à dessiner sur le plateau (hors tuile en cours de glissement). */
    fun boardTiles(): Map<Int, Int> =
        pending.filter { it.cell != drag?.fromCell }.associate { it.cell to Tile.of(it.letter, it.blank) }

    fun isUsed(id: Int): Boolean = pending.any { it.itemId == id }

    private fun free(cell: Int): Boolean = board.isEmpty(cell) && pending.none { it.cell == cell }

    fun tapItem(id: Int) {
        if (!enabled || isUsed(id)) return
        val target = cursor
        if (target != null && free(target)) {
            place(id, target)
        } else {
            selected = if (selected == id) null else id
        }
    }

    fun tapCell(cell: Int): Boolean {
        if (!enabled) return false
        val existing = pending.firstOrNull { it.cell == cell }
        if (existing != null) {
            pending.remove(existing)
            selected = null
            cursor = null
            return true
        }
        if (!board.isEmpty(cell)) return false
        val id = selected
        if (id != null) {
            place(id, cell)
            return true
        }
        cursor = if (cursor == cell) null else cell
        return false
    }

    private fun place(id: Int, cell: Int) {
        val item = items.firstOrNull { it.id == id } ?: return
        if (!free(cell) || isUsed(id)) return
        selected = null
        cursor = null
        if (item.tile == BLANK) {
            blankRequest = BlankRequest(cell, id)
        } else {
            pending.add(Pending(cell, id, item.tile, false))
        }
    }

    fun chooseBlank(letter: Int) {
        val request = blankRequest ?: return
        blankRequest = null
        if (free(request.cell) && !isUsed(request.itemId)) {
            pending.add(Pending(request.cell, request.itemId, letter, true))
        }
    }

    fun cancelBlank() {
        blankRequest = null
    }

    fun recallAll() {
        pending.clear()
        selected = null
        cursor = null
        blankRequest = null
        drag = null
    }

    fun shuffle() {
        if (!enabled) return
        recallAll()
        val shuffled = items.shuffled()
        items.clear()
        items.addAll(shuffled)
        writeBack()
    }

    fun startDragItem(id: Int, position: Offset): Boolean {
        if (!enabled || isUsed(id)) return false
        selected = null
        cursor = null
        dragPosition = position
        drag = Drag(id, -1)
        return true
    }

    fun startDragCell(cell: Int, position: Offset): Boolean {
        if (!enabled) return false
        val p = pending.firstOrNull { it.cell == cell } ?: return false
        selected = null
        cursor = null
        dragPosition = position
        drag = Drag(p.itemId, cell)
        return true
    }

    /** Dépose : sur le chevalet (réordonne ou reprend), sinon sur la case visée. */
    fun drop(viewport: BoardViewport) {
        val d = drag ?: return
        drag = null
        val finger = dragPosition
        if (rackRect.contains(finger)) {
            if (d.fromCell >= 0) pending.removeAll { it.cell == d.fromCell }
            val from = items.indexOfFirst { it.id == d.itemId }
            if (from >= 0) {
                val to = ((finger.x - rackRect.left) / (rackRect.width / 7f)).toInt()
                val item = items.removeAt(from)
                items.add(to.coerceIn(0, items.size), item)
                writeBack()
            }
            return
        }
        val aim = Offset(finger.x, finger.y - lift)
        if (!viewport.containsRoot(aim)) return
        val cell = viewport.cellAtRoot(aim)
        if (cell < 0) return
        if (d.fromCell >= 0) {
            val i = pending.indexOfFirst { it.cell == d.fromCell }
            if (i >= 0 && free(cell)) pending[i] = pending[i].copy(cell = cell)
        } else {
            place(d.itemId, cell)
        }
    }

    private fun writeBack() {
        rack.clear()
        for (item in items) rack.add(item.tile)
    }
}
