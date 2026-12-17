package com.kbs.dames.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kbs.dames.engine.Piece
import kotlin.math.roundToInt

/** Un décor de plateau ou un modèle de pions, fabriqué par tools/make_boards.py. */
data class Look(val id: String, val label: String, val detail: String)

val BOARD_LOOKS = listOf(
    Look("OBSIDIENNE", "Obsidienne & Or", "La signature KBS : pierre noire et or brossé."),
    Look("MARBRE", "Marbre royal", "Marbre blanc et marbre noir veinés d'or."),
    Look("EBENE", "Ébène & érable", "Marqueterie au fil croisé, cadre en noyer."),
    Look("ACAJOU", "Acajou impérial", "Bois rouge verni et buis doré."),
    Look("JADE", "Jade impérial", "Jade profond et ivoire."),
    Look("LAPIS", "Lapis-lazuli", "Bleu royal pailleté d'or et nacre."),
    Look("RUBIS", "Velours rubis", "Velours grenat et cuir crème."),
    Look("HERITAGE", "Héritage", "Bois doré, wengé et frise géométrique."),
    Look("DIAMANT", "Diamant bleu", "Acier givré, marbre nuit, cadre d'argent."),
    Look("TOURNOI", "Grand tournoi", "Vert de compétition, reposant pour les longues parties."),
)

val PIECE_LOOKS = listOf(
    Look("SCEAU", "Sceau KBS", "Le monogramme gravé sur chaque pion."),
    Look("CLASSIQUE", "Grand classique", "Pions tournés à cercles concentriques."),
    Look("ETOILE", "Étoile royale", "Étoile à huit branches en relief."),
    Look("LAURIER", "Laurier", "Couronne de laurier des champions."),
    Look("JOYAU", "Joyau", "Une pierre taillée au centre : ambre ou saphir."),
)

fun boardLook(id: String): Look = BOARD_LOOKS.firstOrNull { it.id == id } ?: BOARD_LOOKS[0]

fun pieceLook(id: String): Look = PIECE_LOOKS.firstOrNull { it.id == id } ?: PIECE_LOOKS[0]

/** Apparence en cours : lue par tous les damiers. « flat » : cases unies (contraste renforcé). */
data class Appearance(val board: String = "OBSIDIENNE", val pieces: String = "SCEAU", val flat: Boolean = false)

val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** Proportions des images : doivent suivre tools/make_boards.py. */
const val BOARD_FRAME = 45f / 1080f
private const val SPRITE_HALF = 128f
private const val SPRITE_CENTRE_Y = 130f
private const val SPRITE_RADIUS = 104f

private object Images {
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun load(context: Context, path: String, sample: Int = 1): ImageBitmap {
        val key = "$path/$sample"
        cache.get(key)?.let { return it }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.assets.open(path).use { BitmapFactory.decodeStream(it, null, options)!! }
        bitmap.setHasMipMap(true)
        return bitmap.asImageBitmap().also { cache.put(key, it) }
    }
}

@Composable
fun boardImage(id: String, squares: Int, sample: Int = 1): ImageBitmap {
    val context = LocalContext.current
    val name = boardLook(id).id.lowercase()
    val size = if (squares == 10) 10 else 8
    return remember(name, size, sample) { Images.load(context, "boards/${name}_$size.webp", sample) }
}

class PieceArt(
    private val goldMan: ImageBitmap,
    private val goldKing: ImageBitmap,
    private val blackMan: ImageBitmap,
    private val blackKing: ImageBitmap,
) {
    fun of(piece: Piece): ImageBitmap = when (piece) {
        Piece.GOLD_MAN -> goldMan
        Piece.GOLD_KING -> goldKing
        Piece.BLACK_MAN -> blackMan
        Piece.BLACK_KING -> blackKing
    }
}

@Composable
fun pieceArt(id: String): PieceArt {
    val context = LocalContext.current
    val name = pieceLook(id).id.lowercase()
    return remember(name) {
        fun load(kind: String) = Images.load(context, "pieces/${name}_$kind.webp")
        PieceArt(load("or_pion"), load("or_dame"), load("noir_pion"), load("noir_dame"))
    }
}

const val BOARD_SIGNATURE = "K.B.SYLVESTRE"

/** Plaque au nom du créateur, au milieu du bord inférieur de tous les damiers. */
fun DrawScope.drawSignature(side: Float, frame: Float) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = frame * 0.70f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textAlign = android.graphics.Paint.Align.CENTER
        letterSpacing = 0.08f
        color = 0xFFF8E3A3.toInt()
    }
    val width = paint.measureText(BOARD_SIGNATURE) + frame * 1.2f
    val height = frame * 0.94f
    val corner = CornerRadius(height * 0.3f)
    val topLeft = Offset((side - width) / 2, side - frame + (frame - height) / 2)
    drawRoundRect(Color(0xF2100C06), topLeft, Size(width, height), corner)
    drawRoundRect(Color(0xFFD4AF37), topLeft, Size(width, height), corner, style = Stroke(frame * 0.07f))
    val baseline = topLeft.y + height / 2 - (paint.ascent() + paint.descent()) / 2
    drawContext.canvas.nativeCanvas.drawText(BOARD_SIGNATURE, side / 2, baseline, paint)
}

/** Dessine un pion dont le disque a le rayon voulu. */
fun DrawScope.drawPiece(art: PieceArt, piece: Piece, center: Offset, radius: Float, alpha: Float) {
    val scale = radius / SPRITE_RADIUS
    val side = (2 * SPRITE_HALF * scale).roundToInt()
    drawImage(
        art.of(piece),
        dstOffset = IntOffset((center.x - SPRITE_HALF * scale).roundToInt(), (center.y - SPRITE_CENTRE_Y * scale).roundToInt()),
        dstSize = IntSize(side, side),
        alpha = alpha,
        filterQuality = FilterQuality.Medium,
    )
}
