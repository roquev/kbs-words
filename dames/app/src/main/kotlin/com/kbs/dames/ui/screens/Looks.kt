package com.kbs.dames.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.components.BOARD_FRAME
import com.kbs.dames.ui.components.BOARD_LOOKS
import com.kbs.dames.ui.components.PIECE_COLORS
import com.kbs.dames.ui.components.PIECE_LOOKS
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.components.boardImage
import com.kbs.dames.ui.components.boardLook
import com.kbs.dames.ui.components.drawPiece
import com.kbs.dames.ui.components.pieceArt
import com.kbs.dames.ui.components.pieceColors
import com.kbs.dames.ui.components.pieceLook
import com.kbs.dames.ui.theme.LocalPalette
import kotlin.math.roundToInt

/** Plateau garni de sa position de départ, avec une dame de chaque camp pour la montrer. */
@Composable
private fun Preview(board: String, pieces: String, squares: Int, modifier: Modifier, sample: Int = 1) {
    val image = boardImage(board, squares, sample)
    val art = pieceArt(pieces)
    Canvas(modifier.aspectRatio(1f)) {
        val side = size.width
        drawImage(image, dstSize = IntSize(side.roundToInt(), side.roundToInt()), filterQuality = FilterQuality.Medium)
        val frame = side * BOARD_FRAME
        val cell = (side - 2 * frame) / squares
        val rows = if (squares == 10) 4 else 3
        for (r in 0 until squares) for (c in 0 until squares) {
            if ((r + c) % 2 == 0) continue
            val piece = when {
                r == 0 && c == 1 -> Piece.BLACK_KING
                r == squares - 1 && c == 0 -> Piece.GOLD_KING
                r < rows -> Piece.BLACK_MAN
                r >= squares - rows -> Piece.GOLD_MAN
                else -> continue
            }
            drawPiece(art, piece, Offset(frame + (c + 0.5f) * cell, frame + (r + 0.5f) * cell), cell * 0.42f, 1f)
        }
    }
}

@Composable
fun LooksScreen(app: AppViewModel) {
    val p = LocalPalette.current
    val s = app.settings
    val squares = Variant.valueOf(s.variant).size
    val shape = CutCornerShape(10.dp)
    Page("Plateaux et pions", app::back) {
        Preview(s.board, s.pieces, squares, Modifier.fillMaxWidth())
        Text(
            "${boardLook(s.board).label} · ${pieceLook(s.pieces).label} · ${pieceColors(s.pieceColors).label}",
            color = p.champagne, style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        if (s.highContrast) {
            Text("Le contraste renforcé est activé : en partie, les cases restent unies (réglable dans Paramètres).", color = p.muted)
        }

        SectionTitle("Modèles de pions")
        for (look in PIECE_LOOKS) {
            val chosen = look.id == pieceLook(s.pieces).id
            val art = pieceArt(look.id)
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(if (chosen) 2.dp else 1.dp, p.primary.copy(alpha = if (chosen) 1f else 0.3f), shape)
                    .clickable { app.update { it.copy(pieces = look.id) } }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(52.dp)) { drawPiece(art, Piece.GOLD_MAN, center, size.width * 0.44f, 1f) }
                Canvas(Modifier.size(52.dp)) { drawPiece(art, Piece.BLACK_MAN, center, size.width * 0.44f, 1f) }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(look.label, color = p.champagne, style = MaterialTheme.typography.titleMedium)
                    Text(if (chosen) "✓ Choisi" else look.detail, color = p.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        SectionTitle("Couleurs des pions")
        for (look in PIECE_COLORS) {
            val chosen = look.id == pieceColors(s.pieceColors).id
            val art = pieceArt(s.pieces, look.id)
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(if (chosen) 2.dp else 1.dp, p.primary.copy(alpha = if (chosen) 1f else 0.3f), shape)
                    .clickable { app.update { it.copy(pieceColors = look.id) } }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(52.dp)) { drawPiece(art, Piece.GOLD_MAN, center, size.width * 0.44f, 1f) }
                Canvas(Modifier.size(52.dp)) { drawPiece(art, Piece.BLACK_MAN, center, size.width * 0.44f, 1f) }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(look.label, color = p.champagne, style = MaterialTheme.typography.titleMedium)
                    Text(if (chosen) "✓ Choisi" else look.detail, color = p.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text(
            "Les deux camps s'appellent toujours « Or » et « Noir » dans les textes du jeu, quelle que soit la couleur des pions.",
            color = p.muted, style = MaterialTheme.typography.bodyMedium,
        )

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
                        Preview(look.id, s.pieces, squares, Modifier.fillMaxWidth(), sample = 2)
                        Spacer(Modifier.size(4.dp))
                        Text(look.label, color = p.champagne, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        Text(
                            if (chosen) "✓ Choisi" else look.detail,
                            color = p.muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
