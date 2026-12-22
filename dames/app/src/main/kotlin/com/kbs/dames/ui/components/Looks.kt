package com.kbs.dames.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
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

/** Couleurs des deux camps. Le premier camp s'appelle toujours « Or » et le second « Noir » dans le jeu. */
val PIECE_COLORS = listOf(
    Look("OR_NOIR", "Or & Noir", "La signature KBS."),
    Look("IVOIRE_EBENE", "Ivoire & Ébène", "Le duo classique, en blanc cassé et noir."),
    Look("ARGENT_SAPHIR", "Argent & Saphir", "Métal argenté contre bleu royal."),
    Look("IVOIRE_RUBIS", "Ivoire & Rubis", "Blanc cassé contre rouge profond."),
    Look("OR_EMERAUDE", "Or & Émeraude", "Or poli contre vert foncé."),
    Look("ARGENT_AMETHYSTE", "Argent & Améthyste", "Argent contre violet impérial."),
)

fun pieceColors(id: String): Look = PIECE_COLORS.firstOrNull { it.id == id } ?: PIECE_COLORS[0]

fun boardLook(id: String): Look = BOARD_LOOKS.firstOrNull { it.id == id } ?: BOARD_LOOKS[0]

fun pieceLook(id: String): Look = PIECE_LOOKS.firstOrNull { it.id == id } ?: PIECE_LOOKS[0]

/** Apparence en cours : lue par tous les damiers. « flat » : cases unies (contraste renforcé). */
data class Appearance(
    val board: String = "OBSIDIENNE",
    val pieces: String = "SCEAU",
    val flat: Boolean = false,
    val colors: String = "OR_NOIR",
)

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
fun pieceArt(id: String, colors: String = LocalAppearance.current.colors): PieceArt {
    val context = LocalContext.current
    val style = pieceLook(id).id.lowercase()
    val colorway = pieceColors(colors).id
    // Les fichiers du coloris d'origine n'ont pas de mention de coloris dans leur nom.
    val name = if (colorway == PIECE_COLORS[0].id) style else "${style}_${colorway.lowercase()}"
    return remember(name) {
        fun load(kind: String) = Images.load(context, "pieces/${name}_$kind.webp")
        PieceArt(load("or_pion"), load("or_dame"), load("noir_pion"), load("noir_dame"))
    }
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
