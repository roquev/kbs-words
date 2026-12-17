package com.kbs.words.ui.components

import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.kbs.words.engine.Board
import com.kbs.words.engine.CENTER
import com.kbs.words.engine.Language
import com.kbs.words.engine.Layout
import com.kbs.words.engine.Premium
import com.kbs.words.engine.SIZE
import com.kbs.words.engine.Tile
import com.kbs.words.ui.theme.LocalPalette
import com.kbs.words.ui.theme.Palette

/** Zoom, déplacement et position à l'écran du plateau (partagés avec le glisser-déposer). */
@Stable
class BoardViewport {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var origin = Offset.Zero
    var side = 0f

    fun transform(zoom: Float, pan: Offset, focus: Offset) {
        val next = (scale * zoom).coerceIn(1f, 2.6f)
        val applied = next / scale
        offset = clamp(focus - (focus - offset) * applied + pan, next)
        scale = next
    }

    fun toggle(focus: Offset) {
        if (scale > 1.05f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            transform(2f, Offset.Zero, focus)
        }
    }

    private fun clamp(o: Offset, s: Float): Offset {
        val min = side - side * s
        return Offset(o.x.coerceIn(min, 0f), o.y.coerceIn(min, 0f))
    }

    fun cellAtLocal(local: Offset): Int {
        if (side <= 0f || local.x < 0 || local.y < 0 || local.x >= side || local.y >= side) return -1
        val x = (local.x - offset.x) / scale
        val y = (local.y - offset.y) / scale
        val cell = side / SIZE
        val col = (x / cell).toInt()
        val row = (y / cell).toInt()
        return if (row in 0 until SIZE && col in 0 until SIZE) row * SIZE + col else -1
    }

    fun cellAtRoot(position: Offset): Int = cellAtLocal(position - origin)

    fun containsRoot(position: Offset): Boolean = Rect(origin, Size(side, side)).contains(position)
}

private fun DrawScope.centred(measurer: TextMeasurer, text: String, style: TextStyle, center: Offset) {
    val layout = measurer.measure(text, style)
    drawText(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f))
}

/** Tuile en relief : tranche, face dégradée, reflet, lettre et valeur. */
fun DrawScope.drawTile(
    measurer: TextMeasurer,
    palette: Palette,
    topLeft: Offset,
    side: Float,
    letter: String,
    value: Int,
    blank: Boolean,
    letterScale: Float = 1f,
    glow: Color? = null,
    skin: TileArt? = null,
) {
    val radius = CornerRadius(side * 0.16f)
    val depth = side * 0.09f
    val ink: Color
    if (skin != null) {
        // L'image déborde du carré pour l'ombre : le carré de la tuile y mesure 236 sur 256, placé en (10, 8).
        val full = (side * 256f / 236f).roundToInt()
        drawImage(
            skin.image,
            dstOffset = IntOffset((topLeft.x - side * 10f / 236f).roundToInt(), (topLeft.y - side * 8f / 236f).roundToInt()),
            dstSize = IntSize(full, full),
            filterQuality = FilterQuality.Medium,
        )
        if (glow != null) {
            drawRoundRect(glow, topLeft, Size(side, side), radius, style = Stroke(side * 0.08f))
        }
        ink = if (blank) skin.look.blankInk else skin.look.ink
    } else {
        drawRoundRect(Color.Black.copy(alpha = 0.45f), topLeft + Offset(depth * 0.6f, depth), Size(side, side), radius)
        drawRoundRect(palette.tileEdge, topLeft, Size(side, side), radius)
        val face = Size(side, side - depth)
        drawRoundRect(
            Brush.linearGradient(
                listOf(palette.tileTop, lerp(palette.tileTop, palette.tileBottom, 0.6f), palette.tileBottom),
                start = topLeft,
                end = topLeft + Offset(side, side),
            ),
            topLeft,
            face,
            radius,
        )
        drawRoundRect(
            Color.White.copy(alpha = 0.35f),
            topLeft + Offset(side * 0.08f, side * 0.05f),
            Size(side * 0.84f, side * 0.07f),
            CornerRadius(side * 0.04f),
        )
        if (glow != null) {
            drawRoundRect(glow, topLeft, Size(side, side), radius, style = Stroke(side * 0.08f))
        }
        ink = if (blank) lerp(palette.tileText, palette.tripleWord, 0.85f) else palette.tileText
    }
    val big = side * (if (letter.length > 1) 0.42f else 0.56f) * letterScale.coerceIn(0.8f, 1.2f)
    centred(
        measurer,
        letter,
        TextStyle(color = ink, fontSize = big.toSp(), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif),
        topLeft + Offset(side * 0.45f, (side - depth) * 0.48f),
    )
    if (!blank && side > 14f) {
        centred(
            measurer,
            value.toString(),
            TextStyle(color = ink, fontSize = (side * 0.22f).toSp(), fontWeight = FontWeight.SemiBold),
            topLeft + Offset(side * 0.81f, (side - depth) * 0.8f),
        )
    }
}

/** Ombre des mentions LD, LT… pour qu'elles restent lisibles sur toutes les matières. */
private val labelShadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1.5f), 4f)

private fun premiumColor(p: Palette, premium: Premium): Color = when (premium) {
    Premium.DL -> p.doubleLetter
    Premium.TL -> p.tripleLetter
    Premium.DW, Premium.START -> p.doubleWord
    Premium.TW -> p.tripleWord
    Premium.NONE -> p.cell
}

/** Hauteur de la bande signée, rapportée à la largeur du plateau. */
private const val SIGNATURE_BAND = 0.042f

/**
 * Plateau 15 × 15. Touche : sélection ; double touche : zoom ; pincement : zoom libre ;
 * glisser une lettre non validée la déplace.
 */
@Composable
fun BoardView(
    board: Board,
    language: Language,
    viewport: BoardViewport,
    modifier: Modifier = Modifier,
    pending: Map<Int, Int> = emptyMap(),
    last: Set<Int> = emptySet(),
    hint: Set<Int> = emptySet(),
    letterScale: Float = 1f,
    animate: Boolean = true,
    onTap: (Int) -> Unit = {},
    onDragStart: (Int, Offset) -> Boolean = { _, _ -> false },
    onDrag: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
) {
    val palette = LocalPalette.current
    val appearance = LocalAppearance.current
    val art = if (appearance.flat) null else boardArt(appearance.board)
    val skin = tileArt(appearance.tiles)
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val tap by rememberUpdatedState(onTap)
    val dragStart by rememberUpdatedState(onDragStart)
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)

    val pop = remember { Animatable(1f) }
    val fresh = pending.keys + last
    LaunchedEffect(fresh) {
        if (animate && fresh.isNotEmpty()) {
            pop.snapTo(1.28f)
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }

    // Deux bandes du cadre portent le nom du créateur : en entier au-dessus des cases, abrégé dessous.
    BoxWithConstraints(modifier.aspectRatio(1f / (1f + 2 * SIGNATURE_BAND))) {
    val density = LocalDensity.current
    val border = if (art == null) 0.dp else with(density) { (constraints.maxWidth * BOARD_FRAME).toDp() }
    val band = with(density) { (constraints.maxWidth * SIGNATURE_BAND).toDp() }
    if (art != null) Image(BitmapPainter(art.frame), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
    val signature: @Composable (String, Modifier) -> Unit = { name, place ->
        Box(
            place
                .fillMaxWidth()
                .padding(vertical = border)
                .height(band)
                .then(if (art == null) Modifier.background(palette.boardFrame) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name,
                color = Color(0xFFFAE296),
                fontSize = with(density) { (band * 0.72f).toSp() },
                lineHeight = with(density) { band.toSp() },
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.18.em,
                maxLines = 1,
            )
        }
    }
    signature("KOFFI BROU SYLVESTRE", Modifier.align(Alignment.TopCenter))
    signature("K.B.SYLVESTRE", Modifier.align(Alignment.BottomCenter))
    Canvas(
        Modifier
            .matchParentSize()
            .padding(start = border, top = border + band, end = border, bottom = border + band)
            .clipToBounds()
            .semantics { contentDescription = "Plateau de jeu 15 par 15" }
            .onGloballyPositioned {
                viewport.origin = it.positionInRoot()
                viewport.side = it.size.width.toFloat()
            }
            .pointerInput(viewport) {
                var lastTap = 0L
                var lastCell = -1
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = Offset.Zero
                    var transforming = false
                    var dragging = false
                    var panning = false
                    val startCell = viewport.cellAtLocal(down.position)
                    var upTime = down.uptimeMillis
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        upTime = event.changes.firstOrNull()?.uptimeMillis ?: upTime
                        if (pressed.isEmpty()) {
                            // La tuile tombe là où le doigt se lève, pas au dernier mouvement reçu.
                            if (dragging) event.changes.firstOrNull()?.let { drag(viewport.origin + it.position) }
                            break
                        }
                        if (pressed.size >= 2) {
                            if (dragging) {
                                dragEnd()
                                dragging = false
                            }
                            transforming = true
                            val focus = pressed.fold(Offset.Zero) { a, c -> a + c.position } / pressed.size.toFloat()
                            viewport.transform(event.calculateZoom(), event.calculatePan(), focus)
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        if (transforming) continue
                        val change = pressed[0]
                        moved += change.positionChange()
                        if (!dragging && !panning && moved.getDistance() > viewConfiguration.touchSlop) {
                            if (startCell >= 0 && dragStart(startCell, viewport.origin + change.position)) {
                                dragging = true
                            } else if (viewport.scale > 1.01f) {
                                panning = true
                            }
                        }
                        if (dragging) {
                            drag(viewport.origin + change.position)
                            change.consume()
                        } else if (panning) {
                            viewport.transform(1f, change.positionChange(), change.position)
                            change.consume()
                        }
                    }
                    if (dragging) {
                        dragEnd()
                    } else if (!transforming && !panning && moved.getDistance() <= viewConfiguration.touchSlop && startCell >= 0) {
                        if (startCell == lastCell && upTime - lastTap < 300L && startCell !in pending) {
                            viewport.toggle(down.position)
                            lastTap = 0L
                        } else {
                            lastTap = upTime
                            lastCell = startCell
                            tap(startCell)
                        }
                    }
                }
            },
    ) {
        val cell = size.width / SIZE
        drawRect(palette.boardFrame)
        withTransform({
            translate(viewport.offset.x, viewport.offset.y)
            scale(viewport.scale, viewport.scale, Offset.Zero)
        }) {
            val gap = cell * 0.05f
            if (art != null) {
                val whole = size.width.roundToInt()
                drawImage(art.cells, dstSize = IntSize(whole, whole), filterQuality = FilterQuality.Medium)
            }
            for (index in 0 until SIZE * SIZE) {
                val row = index / SIZE
                val col = index % SIZE
                val topLeft = Offset(col * cell + gap, row * cell + gap)
                val side = cell - 2 * gap
                val premium = Layout.premium(index)
                val color = premiumColor(palette, premium)
                if (art == null) {
                    drawRoundRect(
                        Brush.verticalGradient(
                            listOf(lerp(color, Color.White, 0.07f), color, lerp(color, Color.Black, 0.18f)),
                            startY = topLeft.y,
                            endY = topLeft.y + side,
                        ),
                        topLeft,
                        Size(side, side),
                        CornerRadius(cell * 0.12f),
                    )
                }
                val stored = if (board.isEmpty(index)) null else board.tile(index)
                val waiting = pending[index]
                val tile = waiting ?: stored
                val center = Offset(topLeft.x + side / 2, topLeft.y + side / 2)
                if (tile == null) {
                    if (premium == Premium.START && row == CENTER) {
                        val star = if (art == null) palette.primary else Color(0xFFFFE9A8)
                        centred(measurer, "★", TextStyle(color = star, fontSize = (cell * 0.6f).toSp(), shadow = if (art == null) null else labelShadow), center)
                    } else if (premium != Premium.NONE) {
                        centred(
                            measurer,
                            premium.label,
                            TextStyle(
                                color = if (art == null) palette.premiumText.copy(alpha = 0.9f) else Color(0xFFFAF0D0),
                                fontSize = (cell * 0.34f).toSp(), fontWeight = FontWeight.Bold,
                                shadow = if (art == null) null else labelShadow,
                            ),
                            center,
                        )
                    }
                } else {
                    val letter = Tile.letter(tile)
                    val factor = if (index in fresh) pop.value else 1f
                    val s = side * factor
                    drawTile(
                        measurer,
                        palette,
                        Offset(center.x - s / 2, center.y - s / 2),
                        s,
                        language.symbol(letter),
                        language.value(letter),
                        Tile.isBlank(tile),
                        letterScale,
                        when {
                            waiting != null -> palette.bright
                            index in last -> palette.champagne.copy(alpha = 0.75f)
                            else -> null
                        },
                        skin,
                    )
                }
                if (index in hint) {
                    drawRoundRect(
                        palette.bright,
                        topLeft,
                        Size(side, side),
                        CornerRadius(cell * 0.12f),
                        style = Stroke(cell * 0.12f),
                    )
                }
            }
            if (art != null && appearance.warm) drawRect(Color(0x1AFFA040))
        }
    }
    }
}
