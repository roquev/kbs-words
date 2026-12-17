package com.kbs.dames.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import com.kbs.dames.engine.Move
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Position
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.theme.LocalPalette
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlin.math.floor
import kotlin.math.min

/** Coup à animer : la position d'avant et un identifiant qui change à chaque coup. */
data class MoveAnimation(val id: Int, val before: Position, val move: Move)

/** Tout ce que le damier montre. */
data class BoardModel(
    val variant: Variant,
    val position: Position,
    val flipped: Boolean = false,
    /** Sélection en cours : la pièce puis les étapes d'une rafle. */
    val path: List<Int> = emptyList(),
    val steps: Set<Int> = emptySet(),
    val destinations: Set<Int> = emptySet(),
    /** Pièces qui peuvent jouer (mises en évidence en cas de prise obligatoire). */
    val movable: Set<Int> = emptySet(),
    val mustCapture: Boolean = false,
    /** Pièces déjà prises dans la rafle en cours de saisie. */
    val taken: Long = 0,
    val last: Move? = null,
    val hint: Move? = null,
    val animation: MoveAnimation? = null,
)

data class BoardStyle(
    val coordinates: Boolean = false,
    val pieceScale: Float = 0.84f,
    val animations: Boolean = true,
    val aids: Boolean = true,
)

private fun pieceName(piece: Piece?): String = when (piece) {
    Piece.GOLD_MAN -> "pion or"
    Piece.GOLD_KING -> "dame or"
    Piece.BLACK_MAN -> "pion noir"
    Piece.BLACK_KING -> "dame noire"
    null -> "vide"
}

/** Les deux plaques du créateur : le nom en entier sur le haut du cadre, abrégé sur le bas. */
private fun DrawScope.drawSignatures(side: Float, frame: Float) {
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        textSize = frame * 0.74f
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        letterSpacing = 0.14f
        color = android.graphics.Color.rgb(250, 226, 150)
    }
    val metrics = paint.fontMetrics
    fun plaque(name: String, middle: Float) {
        val width = paint.measureText(name) + frame * 1.4f
        val height = frame * 0.96f
        val corner = Offset((side - width) / 2, middle - height / 2)
        val round = CornerRadius(height * 0.28f)
        drawRoundRect(Color(0xF5120E08), corner, Size(width, height), round)
        drawRoundRect(Color(0xFFCBA646), corner, Size(width, height), round, style = Stroke(frame * 0.07f))
        drawContext.canvas.nativeCanvas.drawText(name, side / 2, middle - (metrics.ascent + metrics.descent) / 2, paint)
    }
    plaque(FULL_NAME, frame / 2)
    plaque(SIGNATURE, side - frame / 2)
}

private const val SIGNATURE = "K.B.SYLVESTRE"
private const val FULL_NAME = "KOFFI BROU SYLVESTRE"

@Composable
fun BoardView(model: BoardModel, style: BoardStyle, modifier: Modifier = Modifier, onSquare: (Int) -> Unit) {
    val palette = LocalPalette.current
    val look = LocalAppearance.current
    val art = pieceArt(look.pieces)
    val wood = if (look.flat) null else boardImage(look.board, model.variant.size)
    val variant = model.variant
    val n = variant.size
    val geo = variant.geometry
    val current by rememberUpdatedState(model)
    val tap by rememberUpdatedState(onSquare)
    var drag by remember { mutableStateOf<Offset?>(null) }
    var dragFrom by remember { mutableStateOf(-1) }

    val progress = remember { Animatable(1f) }
    var shown by remember { mutableStateOf(model.animation?.id ?: 0) }
    val animation = model.animation
    LaunchedEffect(animation?.id) {
        if (animation != null && animation.id != shown) {
            shown = animation.id
            if (style.animations) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(220 * (animation.move.path.size - 1).coerceIn(1, 6), easing = FastOutSlowInEasing))
            }
        }
    }
    val animating = animation != null && (animation.id != shown && style.animations || progress.value < 1f)

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val side = min(constraints.maxWidth, constraints.maxHeight).toFloat()
        val frame = side * BOARD_FRAME
        val cell = (side - 2 * frame) / n

        fun origin(square: Int): Offset {
            var r = geo.row(square)
            var c = geo.col(square)
            if (current.flipped) {
                r = n - 1 - r
                c = n - 1 - c
            }
            return Offset(frame + c * cell, frame + r * cell)
        }

        fun squareAt(point: Offset): Int {
            var c = floor((point.x - frame) / cell).toInt()
            var r = floor((point.y - frame) / cell).toInt()
            if (r !in 0 until n || c !in 0 until n) return -1
            if (current.flipped) {
                r = n - 1 - r
                c = n - 1 - c
            }
            return geo.at(r, c)
        }

        Box(Modifier.size(with(density) { side.toDp() })) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(side, n) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val from = squareAt(down.position)
                        var last = down.position
                        var dragging = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            last = change.position
                            val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            val grabbed = from >= 0 && (from in current.movable || from == current.path.lastOrNull())
                            if (!dragging && moved && grabbed) {
                                dragging = true
                                if (from !in current.path) tap(from)
                                dragFrom = from
                            }
                            if (dragging) drag = change.position
                            // Une pièce saisie ne doit pas faire défiler l'écran à la place.
                            if (grabbed) change.consume()
                            if (!change.pressed) break
                        }
                        val to = squareAt(last)
                        drag = null
                        dragFrom = -1
                        if (dragging) {
                            if (to >= 0 && to != from) tap(to)
                        } else if (to >= 0 && to == from) {
                            tap(to)
                        }
                    }
                },
            ) {
                if (wood != null) {
                    drawImage(wood, dstSize = IntSize(side.roundToInt(), side.roundToInt()), filterQuality = FilterQuality.Medium)
                } else {
                    // Cadre de bois précieux à filet d'or.
                    drawRoundRect(
                        Brush.linearGradient(listOf(palette.frame, palette.darkSquare, palette.frame)),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(frame),
                    )
                    drawRoundRect(
                        palette.primary,
                        topLeft = Offset(frame * 0.45f, frame * 0.45f),
                        size = Size(side - frame * 0.9f, side - frame * 0.9f),
                        cornerRadius = CornerRadius(frame * 0.4f),
                        style = Stroke(frame * 0.18f),
                    )
                    for (r in 0 until n) for (c in 0 until n) {
                        val top = Offset(frame + c * cell, frame + r * cell)
                        val dark = (r + c) % 2 == 1
                        val base = if (dark) palette.darkSquare else palette.lightSquare
                        drawRect(base, top, Size(cell + 0.5f, cell + 0.5f))
                        // Reflet de pierre polie.
                        drawRect(
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = if (dark) 0.07f else 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.10f)),
                                start = top,
                                end = top + Offset(cell, cell),
                            ),
                            top, Size(cell, cell),
                        )
                    }
                }
                drawSignatures(side, frame)

                fun mark(square: Int, color: Color) = drawRect(color, origin(square), Size(cell, cell))
                fun center(square: Int) = origin(square) + Offset(cell / 2, cell / 2)

                model.last?.let { m ->
                    mark(m.from, palette.bright.copy(alpha = 0.22f))
                    mark(m.to, palette.bright.copy(alpha = 0.34f))
                }
                model.path.forEach { mark(it, palette.bright.copy(alpha = 0.45f)) }
                model.hint?.let { m ->
                    for (i in 1 until m.path.size) {
                        drawLine(Color(0xCC55C7E8), center(m.path[i - 1]), center(m.path[i]), strokeWidth = cell * 0.14f)
                    }
                    drawCircle(Color(0xCC55C7E8), cell * 0.18f, center(m.to))
                }

                if (style.coordinates) {
                    val paint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        textSize = cell * 0.24f
                        setShadowLayer(cell * 0.05f, 0f, cell * 0.02f, android.graphics.Color.BLACK)
                    }
                    for (sq in 0 until variant.squares) {
                        paint.color = Color(0xFFFFF0C8).toArgb()
                        val o = origin(sq)
                        drawContext.canvas.nativeCanvas.drawText("${sq + 1}", o.x + cell * 0.05f, o.y + cell * 0.26f, paint)
                    }
                }

                val radius = cell * style.pieceScale / 2
                val moving = if (animating) animation else null
                val position = moving?.before ?: model.position
                val ghost = model.path.size > 1
                for (sq in 0 until variant.squares) {
                    val piece = position.at(sq) ?: continue
                    if (moving != null && sq == moving.move.from) continue
                    if (ghost && sq == model.path.first()) continue
                    if (sq == dragFrom && drag != null) continue
                    var alpha = 1f
                    if (model.taken and (1L shl sq) != 0L) alpha = 0.35f
                    if (moving != null && moving.move.captured and (1L shl sq) != 0L) alpha = 1f - progress.value * 0.8f
                    drawPiece(art, piece, center(sq), radius, alpha)
                    if (moving == null && model.mustCapture && style.aids && sq in model.movable && model.path.isEmpty()) {
                        drawCircle(Color(0xFFE8613C), radius * 1.08f, center(sq), style = Stroke(cell * 0.06f))
                    }
                }
                if (ghost) {
                    val piece = position.at(model.path.first())
                    if (piece != null && !(drag != null && dragFrom == model.path.last())) {
                        drawPiece(art, piece, center(model.path.last()), radius, 1f)
                    }
                }
                if (style.aids) {
                    for (sq in if (model.path.isEmpty()) emptySet() else model.destinations) {
                        drawCircle(palette.bright, cell * 0.16f, center(sq))
                        drawCircle(Color.Black.copy(alpha = 0.5f), cell * 0.16f, center(sq), style = Stroke(cell * 0.03f))
                    }
                    for (sq in model.steps) {
                        if (sq !in model.destinations) drawCircle(palette.bright, cell * 0.14f, center(sq), style = Stroke(cell * 0.05f))
                    }
                }
                if (moving != null) {
                    val piece = moving.before.at(moving.move.from)
                    if (piece != null) {
                        val segments = moving.move.path.size - 1
                        val t = (if (animation?.id != shown) 0f else progress.value) * segments
                        val i = t.toInt().coerceAtMost(segments - 1)
                        val a = center(moving.move.path[i])
                        val b = center(moving.move.path[i + 1])
                        drawPiece(art, piece, a + (b - a) * (t - i), radius * 1.06f, 1f)
                    }
                }
                val finger = drag
                if (finger != null && dragFrom >= 0) {
                    val source = if (ghost && dragFrom == model.path.last()) model.path.first() else dragFrom
                    model.position.at(source)?.let { drawPiece(art, it, finger - Offset(0f, cell * 0.35f), radius * 1.18f, 0.95f) }
                }
            }
            // Chaque case jouable est décrite pour les lecteurs d'écran (et les essais automatiques).
            val half = with(density) { cell.toDp() }
            for (sq in 0 until variant.squares) {
                val at = origin(sq)
                val piece = model.position.at(sq)
                val extra = when {
                    sq in model.destinations && model.path.isNotEmpty() -> ", destination"
                    sq in model.path -> ", choisie"
                    sq in model.movable -> ", jouable"
                    else -> ""
                }
                Box(
                    Modifier
                        .offset(with(density) { at.x.toDp() }, with(density) { at.y.toDp() })
                        .size(half)
                        .semantics {
                            contentDescription = "Case ${sq + 1}, ${pieceName(piece)}$extra"
                            onClick { tap(sq); true }
                        },
                )
            }
        }
    }
}
