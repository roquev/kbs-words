package com.kbs.dames.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kbs.dames.data.Settings

data class Palette(
    val id: String,
    val label: String,
    val background: Color,
    /** Halo de la pierre au centre du fond. */
    val glow: Color,
    val surface: Color,
    val primary: Color,
    val bright: Color,
    val champagne: Color,
    val text: Color,
    val muted: Color,
    val frame: Color,
    val lightSquare: Color,
    val darkSquare: Color,
    val light: Boolean = false,
)

val PALETTES: List<Palette> = listOf(
    Palette(
        "OBSIDIENNE", "Obsidienne & Or", Color(0xFF050505), Color(0xFF1B1812), Color(0xFF121110), Color(0xFFD4AF37),
        Color(0xFFFFC94A), Color(0xFFF5D78E), Color(0xFFF5F2E9), Color(0xFFA8A08F), Color(0xFF17120A),
        Color(0xFFBFB29A), Color(0xFF3A352E),
    ),
    Palette(
        "DIAMANT", "Noir diamant", Color(0xFF040507), Color(0xFF151C25), Color(0xFF0F131A), Color(0xFFBDD0E4),
        Color(0xFF9EDCFF), Color(0xFFDDEBF7), Color(0xFFF2F6FA), Color(0xFF93A1AF), Color(0xFF0D1219),
        Color(0xFFB7C6D6), Color(0xFF2F3B49),
    ),
    Palette(
        "CHAMPAGNE", "Or champagne", Color(0xFF14100A), Color(0xFF2C2414), Color(0xFF211B10), Color(0xFFF5D78E),
        Color(0xFFFFE7AE), Color(0xFFFFF0C8), Color(0xFFFBF6E9), Color(0xFFBDB092), Color(0xFF3B3018),
        Color(0xFFE8D9B2), Color(0xFF5A4C30),
    ),
    Palette(
        "BOIS", "Bois noble", Color(0xFF160D07), Color(0xFF34200F), Color(0xFF26170C), Color(0xFFE0AE6B),
        Color(0xFFFFC97E), Color(0xFFF2D3A5), Color(0xFFFBF0E0), Color(0xFFC2A98C), Color(0xFF3A2010),
        Color(0xFFD9B98B), Color(0xFF6B4527),
    ),
    Palette(
        "IVOIRE", "Ivoire classique", Color(0xFFF5F2E9), Color(0xFFFFFDF5), Color(0xFFFFFDF7), Color(0xFF7A600B),
        Color(0xFF94760F), Color(0xFF665008), Color(0xFF1A1712), Color(0xFF665F50), Color(0xFF8C7A4E),
        Color(0xFFF1E9D2), Color(0xFF8F8268), light = true,
    ),
)

fun paletteFor(settings: Settings): Palette {
    var p = PALETTES.firstOrNull { it.id == settings.theme } ?: PALETTES[0]
    if (settings.highContrast) {
        val ink = if (p.light) Color.Black else Color.White
        p = p.copy(
            text = ink,
            muted = lerp(p.muted, ink, 0.6f),
            lightSquare = Color(0xFFF5F2E9),
            darkSquare = Color(0xFF6A6256),
        )
    }
    return p
}

val LocalPalette = staticCompositionLocalOf { PALETTES[0] }

private val serif = FontFamily.Serif

private val type = Typography(
    displaySmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Light, fontSize = 34.sp, letterSpacing = 6.sp),
    headlineSmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 22.sp, letterSpacing = 2.sp),
    titleLarge = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 20.sp, letterSpacing = 2.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.5.sp),
)

@Composable
fun DamesTheme(settings: Settings, content: @Composable () -> Unit) {
    val p = paletteFor(settings)
    val scheme = if (p.light) {
        lightColorScheme(
            primary = p.primary, onPrimary = p.surface, background = p.background, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surface, onSurfaceVariant = p.muted,
            surfaceContainerHigh = p.surface, outline = p.primary, secondary = p.bright,
        )
    } else {
        darkColorScheme(
            primary = p.primary, onPrimary = p.background, background = p.background, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surface, onSurfaceVariant = p.muted,
            surfaceContainerHigh = p.surface, outline = p.primary, secondary = p.bright,
        )
    }
    // Sans surface à la racine, un texte sans couleur explicite serait noir : on fixe celle du thème.
    CompositionLocalProvider(LocalPalette provides p, LocalContentColor provides p.text) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
