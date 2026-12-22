package com.kbs.words.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext

/** Un décor de plateau, fabriqué par tools/make_boards.py. */
data class BoardLook(val id: String, val label: String, val detail: String)

/** Un style de tuiles : son image et la couleur des lettres. */
data class TileLook(val id: String, val label: String, val ink: Color, val blankInk: Color)

/** Décor sans image : les cases sont peintes aux couleurs du thème, comme dans la première version. */
const val CLASSIC_BOARD = "CLASSIQUE"

val BOARD_LOOKS = listOf(
    BoardLook("ENCRE", "Encre & Or", "La signature KBS : laque noire et joints d'or."),
    BoardLook("MARBRE", "Marbre des lettres", "Marbre blanc, cases de marbres colorés."),
    BoardLook("CUIR", "Cuir de bibliothèque", "Cuir fauve et cadre en noyer."),
    BoardLook("EMERAUDE", "Salon émeraude", "Velours vert et acajou."),
    BoardLook("NUIT", "Nuit étoilée", "Bleu nuit, pierres précieuses, cadre d'argent."),
    BoardLook("ERABLE", "Érable & noyer", "Bois clair et teintures nobles."),
    BoardLook("JADE", "Jardin de jade", "Jade, corail et joints d'ivoire."),
    BoardLook("HERITAGE", "Héritage", "Bois doré, wengé et frise géométrique."),
    BoardLook(CLASSIC_BOARD, "Classique", "Les couleurs du thème de l'application."),
)

val TILE_LOOKS = listOf(
    TileLook("OR", "Or brossé", Color(0xFF181203), Color(0xFF962814)),
    TileLook("IVOIRE", "Ivoire", Color(0xFF1E180E), Color(0xFFAA281E)),
    TileLook("ERABLE", "Érable", Color(0xFF2E1B08), Color(0xFF8C1E14)),
    TileLook("ONYX", "Onyx", Color(0xFFECC460), Color(0xFFFF785A)),
    TileLook("NACRE", "Nacre", Color(0xFF182850), Color(0xFFAA283C)),
    TileLook("JADE", "Jade", Color(0xFFFAF4E0), Color(0xFFFFBE78)),
    TileLook("RUBIS", "Rubis", Color(0xFFFFECD6), Color(0xFFFFC878)),
    TileLook("SAPHIR", "Saphir", Color(0xFFF0F6FF), Color(0xFFFFC878)),
    TileLook("AMETHYSTE", "Améthyste", Color(0xFFFAF0FF), Color(0xFFFFC878)),
    TileLook("ARGENT", "Argent", Color(0xFF1A1E28), Color(0xFFA01E2A)),
    TileLook("ACAJOU", "Acajou", Color(0xFFFCE4C0), Color(0xFFFFC878)),
    TileLook("CORAIL", "Corail", Color(0xFF541A16), Color(0xFFA81030)),
)

fun boardLook(id: String): BoardLook = BOARD_LOOKS.firstOrNull { it.id == id } ?: BOARD_LOOKS[0]

fun tileLook(id: String): TileLook = TILE_LOOKS.firstOrNull { it.id == id } ?: TILE_LOOKS[0]

/** Apparence en cours. « flat » : contraste élevé, sans images de plateau ; « warm » : confort visuel. */
data class Appearance(val board: String = "ENCRE", val tiles: String = "OR", val flat: Boolean = false, val warm: Boolean = false)

val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** Largeur du cadre rapportée au côté : doit suivre tools/make_boards.py. */
const val BOARD_FRAME = 24f / 1080f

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

class BoardArt(val cells: ImageBitmap, val frame: ImageBitmap)

/** Images d'un décor, ou rien pour le plateau classique. */
@Composable
fun boardArt(id: String, sample: Int = 1): BoardArt? {
    val context = LocalContext.current
    val look = boardLook(id)
    return remember(look.id, sample) {
        if (look.id == CLASSIC_BOARD) {
            null
        } else {
            val name = look.id.lowercase()
            BoardArt(Images.load(context, "boards/$name.webp", sample), Images.load(context, "boards/${name}_cadre.webp", sample))
        }
    }
}

class TileArt(val image: ImageBitmap, val look: TileLook)

@Composable
fun tileArt(id: String): TileArt {
    val context = LocalContext.current
    val look = tileLook(id)
    return remember(look.id) { TileArt(Images.load(context, "tiles/${look.id.lowercase()}.webp"), look) }
}
