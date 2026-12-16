package com.kbs.words.ui.game

import com.kbs.words.ui.components.tileArt
import com.kbs.words.ui.components.LocalAppearance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kbs.words.engine.BLANK
import com.kbs.words.engine.Language
import com.kbs.words.ui.components.BoardViewport
import com.kbs.words.ui.components.drawTile
import com.kbs.words.ui.theme.LocalPalette
import kotlin.math.roundToInt

/**
 * Chevalet : glisser une lettre le long de la rangée pour la ranger, ou vers le plateau pour la poser ;
 * toucher deux lettres les échange.
 */
@Composable
fun RackView(
    placer: Placer,
    language: Language,
    viewport: BoardViewport,
    visible: Boolean,
    letterScale: Float,
    modifier: Modifier = Modifier,
    onSound: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    placer.lift = with(density) { 56.dp.toPx() }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.boardFrame)
            .border(1.dp, palette.primary.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(4.dp)
            .onGloballyPositioned {
                placer.rackRect = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }
            .pointerInput(placer, visible) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!visible) return@awaitEachGesture
                    val slot = (down.position.x / (size.width / 7f)).toInt()
                    val item = placer.items.getOrNull(slot) ?: return@awaitEachGesture
                    if (placer.isUsed(item.id)) return@awaitEachGesture
                    down.consume()
                    var moved = Offset.Zero
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val position = placer.rackRect.topLeft + change.position
                        if (!change.pressed) {
                            // La tuile tombe là où le doigt se lève, pas au dernier mouvement reçu.
                            if (dragging) placer.dragTo(position, viewport)
                            break
                        }
                        moved += change.positionChange()
                        if (!dragging && moved.getDistance() > viewConfiguration.touchSlop) {
                            dragging = placer.startDragItem(item.id, position)
                        }
                        if (dragging) {
                            placer.dragTo(position, viewport)
                            change.consume()
                        }
                    }
                    if (dragging) {
                        placer.drop(viewport)
                        onSound()
                    } else if (moved.getDistance() <= viewConfiguration.touchSlop) {
                        placer.tapItem(item.id)
                        onSound()
                    }
                }
            },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (slot in 0 until 7) {
            val item = placer.items.getOrNull(slot)
            Box(Modifier.weight(1f).aspectRatio(0.95f)) {
                if (item != null && visible && !placer.isUsed(item.id)) {
                    key(item.id) {
                        RackTileView(placer, language, item, letterScale)
                    }
                } else if (item != null && !visible) {
                    // Dos de tuile : les lettres restent secrètes.
                    Box(
                        Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(8.dp)).background(palette.tileEdge),
                        contentAlignment = Alignment.Center,
                    ) { Text("KBS", color = palette.tileTop, style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
}

@Composable
private fun RackTileView(placer: Placer, language: Language, item: RackItem, letterScale: Float) {
    val palette = LocalPalette.current
    val skin = tileArt(LocalAppearance.current.tiles)
    val measurer = rememberTextMeasurer()
    val selected = placer.selected == item.id
    val dragged = placer.drag?.itemId == item.id
    val name = if (item.tile == BLANK) "joker" else "${language.symbol(item.tile)}, ${language.value(item.tile)} points"
    Canvas(
        Modifier
            .fillMaxSize()
            .padding(2.dp)
            .alpha(if (dragged) 0.25f else 1f)
            .semantics { contentDescription = "Lettre $name" },
    ) {
        val side = minOf(size.width, size.height) * if (selected) 1f else 0.93f
        drawTile(
            measurer,
            palette,
            Offset((size.width - side) / 2, if (selected) 0f else (size.height - side) / 2),
            side,
            if (item.tile == BLANK) "?" else language.symbol(item.tile),
            language.value(item.tile),
            item.tile == BLANK,
            letterScale,
            if (selected) palette.bright else null,
            skin,
        )
    }
}

/** Tuile tenue au-dessus du doigt ; à placer en dernier, sur tout l'écran. */
@Composable
fun DragOverlay(placer: Placer, language: Language, letterScale: Float) {
    val palette = LocalPalette.current
    val skin = tileArt(LocalAppearance.current.tiles)
    val measurer = rememberTextMeasurer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val drag = placer.drag
        val item = if (drag == null) null else placer.items.firstOrNull { it.id == drag.itemId }
        if (drag != null && item != null) {
            val blankLetter = placer.pending.firstOrNull { it.itemId == item.id }?.letter
            val side = 52.dp
            Canvas(
                Modifier
                    .offset {
                        val p = placer.dragPosition - origin
                        // Au-dessus du chevalet, la tuile glisse le long de la rangée.
                        val top = if (placer.hovering) {
                            placer.rackRect.top - origin.y - side.toPx() * 3 / 4
                        } else {
                            p.y - placer.lift - side.toPx() / 2
                        }
                        IntOffset((p.x - side.toPx() / 2).roundToInt(), top.roundToInt())
                    }
                    .size(side),
            ) {
                val symbol = when {
                    blankLetter != null && item.tile == BLANK -> language.symbol(blankLetter)
                    item.tile == BLANK -> "?"
                    else -> language.symbol(item.tile)
                }
                drawTile(measurer, palette, Offset.Zero, size.width, symbol, language.value(item.tile), item.tile == BLANK, letterScale, palette.bright, skin)
            }
        }
    }
}

/** Choix de la lettre représentée par un joker. */
@Composable
fun BlankDialog(placer: Placer, language: Language) {
    if (placer.blankRequest == null) return
    val palette = LocalPalette.current
    AlertDialog(
        onDismissRequest = { placer.cancelBlank() },
        title = { Text("Lettre du joker") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in (0 until language.size).chunked(6)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (letter in row) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surface)
                                    .border(1.dp, palette.primary, RoundedCornerShape(8.dp))
                                    .clickable { placer.chooseBlank(letter) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(language.symbol(letter), color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        repeat(6 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { placer.cancelBlank() }) { Text("Annuler") } },
    )
}
