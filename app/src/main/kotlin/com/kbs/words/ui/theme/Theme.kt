package com.kbs.words.ui.theme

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
import com.kbs.words.data.Settings

data class Palette(
    val id: String,
    val label: String,
    val background: Color,
    val surface: Color,
    val primary: Color,
    val bright: Color,
    val champagne: Color,
    val text: Color,
    val muted: Color,
    val boardFrame: Color,
    val cell: Color,
    val doubleLetter: Color,
    val tripleLetter: Color,
    val doubleWord: Color,
    val tripleWord: Color,
    val premiumText: Color,
    val tileTop: Color,
    val tileBottom: Color,
    val tileEdge: Color,
    val tileText: Color,
    val light: Boolean = false,
)

val PALETTES: List<Palette> = listOf(
    Palette(
        "OR_ROYAL", "Or royal", Color(0xFF050505), Color(0xFF121110), Color(0xFFD4AF37), Color(0xFFFFC94A),
        Color(0xFFF5D78E), Color(0xFFF5F2E9), Color(0xFFA9A291), Color(0xFF2A230F), Color(0xFF151412),
        Color(0xFF1E3A4C), Color(0xFF21547A), Color(0xFF5A2A2A), Color(0xFF8A2B22), Color(0xFFF5E7BF),
        Color(0xFFFFE9A8), Color(0xFFD4A52C), Color(0xFF80601A), Color(0xFF181203),
    ),
    Palette(
        "NOIR_DIAMANT", "Noir diamant", Color(0xFF050608), Color(0xFF10141A), Color(0xFFC3D3E3), Color(0xFF9EDCFF),
        Color(0xFFDCE9F5), Color(0xFFF2F6FA), Color(0xFF93A0AD), Color(0xFF202A35), Color(0xFF11161D),
        Color(0xFF1C3D4D), Color(0xFF1E5670), Color(0xFF3B2F55), Color(0xFF5C2D5E), Color(0xFFE6F1FA),
        Color(0xFFFAFDFF), Color(0xFFB9CBDB), Color(0xFF66788A), Color(0xFF0C1218),
    ),
    Palette(
        "CHAMPAGNE", "Or champagne", Color(0xFF15110A), Color(0xFF221C11), Color(0xFFF5D78E), Color(0xFFFFE7AE),
        Color(0xFFFFF0C8), Color(0xFFFBF6E9), Color(0xFFBCAF90), Color(0xFF4A3D1F), Color(0xFF2A2316),
        Color(0xFF3C5258), Color(0xFF356574), Color(0xFF75492F), Color(0xFF954029), Color(0xFFFFF1CC),
        Color(0xFFFFF7DF), Color(0xFFEDD28D), Color(0xFFA6894A), Color(0xFF2B210B),
    ),
    Palette(
        "BOIS", "Bois classique", Color(0xFF1D120A), Color(0xFF2E1D11), Color(0xFFE0AE6B), Color(0xFFFFC97E),
        Color(0xFFF2D3A5), Color(0xFFFBF0E0), Color(0xFFC0A88B), Color(0xFF5B3A1E), Color(0xFF8A643F),
        Color(0xFF5E8796), Color(0xFF2F6178), Color(0xFFB0674C), Color(0xFF8E2F20), Color(0xFFFFF3DF),
        Color(0xFFFBE6BF), Color(0xFFE2BC82), Color(0xFF8C683A), Color(0xFF2E1B08),
    ),
    Palette(
        "IVOIRE", "Mode ivoire", Color(0xFFF5F2E9), Color(0xFFFFFDF7), Color(0xFF80640C), Color(0xFF9A7A10),
        Color(0xFF6E560A), Color(0xFF1A1712), Color(0xFF6B6455), Color(0xFFCBBE98), Color(0xFFEDE7D6),
        Color(0xFFBFDCE6), Color(0xFF7FB6CF), Color(0xFFEBC0B4), Color(0xFFDB8673), Color(0xFF231C10),
        Color(0xFF2B2418), Color(0xFF100D07), Color(0xFF000000), Color(0xFFF8DF96), light = true,
    ),
)

fun paletteFor(settings: Settings): Palette {
    var p = PALETTES.firstOrNull { it.id == settings.theme } ?: PALETTES[0]
    if (settings.comfort) {
        // Confort visuel : teintes chaudes et lumière adoucie.
        val warm = Color(0xFFFFB86B)
        p = p.copy(
            text = lerp(p.text, warm, 0.18f),
            bright = lerp(p.bright, warm, 0.25f),
            tileTop = lerp(p.tileTop, warm, 0.18f),
            tileBottom = lerp(p.tileBottom, p.background, 0.12f),
        )
    }
    if (settings.highContrast) {
        val ink = if (p.light) Color.Black else Color.White
        p = p.copy(
            text = ink,
            muted = lerp(p.muted, ink, 0.6f),
            boardFrame = lerp(p.boardFrame, ink, 0.4f),
            premiumText = ink,
        )
    }
    return p
}

val LocalPalette = staticCompositionLocalOf { PALETTES[0] }

private val serif = FontFamily.Serif

private val type = Typography(
    displaySmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = 3.sp),
    headlineSmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, letterSpacing = 1.sp),
    titleLarge = TextStyle(fontFamily = serif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = 1.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.5.sp),
)

@Composable
fun KbsTheme(settings: Settings, content: @Composable () -> Unit) {
    val p = paletteFor(settings)
    val scheme = if (p.light) {
        lightColorScheme(
            primary = p.primary, onPrimary = p.surface, background = p.background, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surface, onSurfaceVariant = p.muted,
            outline = p.boardFrame, secondary = p.bright,
        )
    } else {
        darkColorScheme(
            primary = p.primary, onPrimary = p.background, background = p.background, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surface, onSurfaceVariant = p.muted,
            outline = p.boardFrame, secondary = p.bright,
        )
    }
    // Sans surface à la racine, un texte sans couleur explicite serait noir : on fixe celle du thème.
    CompositionLocalProvider(LocalPalette provides p, LocalContentColor provides p.text) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
