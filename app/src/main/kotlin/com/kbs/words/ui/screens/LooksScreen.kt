package com.kbs.words.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kbs.words.engine.Board
import com.kbs.words.engine.Language
import com.kbs.words.engine.SIZE
import com.kbs.words.engine.Tile
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.components.Appearance
import com.kbs.words.ui.components.BOARD_LOOKS
import com.kbs.words.ui.components.BoardView
import com.kbs.words.ui.components.BoardViewport
import com.kbs.words.ui.components.LocalAppearance
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.components.TILE_LOOKS
import com.kbs.words.ui.components.boardArt
import com.kbs.words.ui.components.boardLook
import com.kbs.words.ui.components.drawTile
import com.kbs.words.ui.components.tileArt
import com.kbs.words.ui.components.tileLook
import com.kbs.words.ui.theme.LocalPalette
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale

/** « EMPIRE » en travers du centre et « MOTS » en descendant, pour montrer les tuiles. */
private fun sampleBoard(language: Language): Board {
    val board = Board()
    fun place(row: Int, col: Int, letter: Char) {
        val index = (0 until language.size).first { language.symbol(it) == letter.toString() }
        board.put(row * SIZE + col, Tile.of(index, false))
    }
    "EMPIRE".forEachIndexed { i, c -> place(7, 4 + i, c) }
    "OTS".forEachIndexed { i, c -> place(8 + i, 5, c) }
    return board
}

/** Vignette d'un décor : cadre et cases, sans les mentions trop petites pour être lues. */
@Composable
private fun Thumbnail(id: String, modifier: Modifier) {
    val art = boardArt(id, sample = 4)
    val p = LocalPalette.current
    Box(modifier.aspectRatio(1f)) {
        if (art == null) {
            Canvas(Modifier.matchParentSize()) {
                val cell = size.width / SIZE
                drawRect(p.boardFrame)
                for (r in 0 until SIZE) for (c in 0 until SIZE) {
                    val color = when {
                        (r % 7 == 0) && (c % 7 == 0) -> p.tripleWord
                        r == c || r + c == SIZE - 1 -> p.doubleWord
                        (r + c) % 4 == 0 -> p.doubleLetter
                        else -> p.cell
                    }
                    drawRect(color, Offset(c * cell + 1f, r * cell + 1f), androidx.compose.ui.geometry.Size(cell - 2f, cell - 2f))
                }
            }
        } else {
            Image(BitmapPainter(art.frame), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Image(BitmapPainter(art.cells), null, Modifier.matchParentSize().padding(3.dp), contentScale = ContentScale.FillBounds)
        }
    }
}

@Composable
fun LooksScreen(app: AppViewModel) {
    val p = LocalPalette.current
    val s = app.settings
    val language = Language.of("fr")
    val board = remember { sampleBoard(language) }
    val viewport = remember { BoardViewport() }
    val shape = RoundedCornerShape(12.dp)
    val measurer = rememberTextMeasurer()
    Page("Plateaux et lettres", { app.back() }) {
        CompositionLocalProvider(LocalAppearance provides Appearance(s.board, s.tiles, warm = s.comfort)) {
            BoardView(board, language, viewport, Modifier.fillMaxWidth(), animate = false)
        }
        Text(
            "${boardLook(s.board).label} · ${tileLook(s.tiles).label}",
            color = p.champagne, style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        if (s.highContrast) {
            Text("Le contraste élevé est activé : en partie, le plateau reste uni (réglable dans Paramètres).", color = p.muted)
        }

        SectionTitle("Lettres")
        for (row in TILE_LOOKS.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (look in row) {
                    val chosen = look.id == tileLook(s.tiles).id
                    val art = tileArt(look.id)
                    Column(
                        Modifier
                            .weight(1f)
                            .border(if (chosen) 2.dp else 1.dp, p.primary.copy(alpha = if (chosen) 1f else 0.3f), shape)
                            .clickable { app.update { it.copy(tiles = look.id) } }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.size(52.dp)) {
                            drawTile(measurer, p, Offset.Zero, size.width * 0.94f, "K", 10, false, skin = art)
                        }
                        Text(look.label, color = p.champagne, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        Text(if (chosen) "✓ Choisi" else " ", color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        SectionTitle("Plateaux")
        for (row in BOARD_LOOKS.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (look in row) {
                    val chosen = look.id == boardLook(s.board).id
                    Column(
                        Modifier
                            .weight(1f)
                            .border(if (chosen) 2.dp else 1.dp, p.primary.copy(alpha = if (chosen) 1f else 0.3f), shape)
                            .clickable { app.update { it.copy(board = look.id) } }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Thumbnail(look.id, Modifier.fillMaxWidth())
                        Spacer(Modifier.size(4.dp))
                        Text(look.label, color = p.champagne, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        Text(
                            if (chosen) "✓ Choisi" else look.detail,
                            color = p.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
