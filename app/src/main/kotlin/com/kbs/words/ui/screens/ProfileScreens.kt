package com.kbs.words.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kbs.words.data.ProfileEntity
import com.kbs.words.data.TrophyEntity
import com.kbs.words.engine.Language
import com.kbs.words.engine.Progress
import com.kbs.words.engine.Stats
import com.kbs.words.engine.Trophy
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.theme.LocalPalette
import java.text.DateFormat
import java.util.Date
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

private class ProfileLine(val profile: ProfileEntity, val stats: Stats, val experience: Int)

@Composable
fun ProfilesScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val repository = app.app.repository
    var lines by remember { mutableStateOf(emptyList<ProfileLine>()) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<ProfileEntity?>(null) }
    var deleting by remember { mutableStateOf<ProfileEntity?>(null) }

    LaunchedEffect(reload) {
        lines = repository.profiles().map {
            val games = repository.summaries(it.id)
            ProfileLine(it, Progress.stats(games), Progress.experience(games))
        }
        app.refresh()
    }

    val active = app.profile

    Page("Profil et statistiques", { app.back() }) {
        val mine = lines.firstOrNull { it.profile.id == active?.id }
        if (mine != null) {
            val s = mine.stats
            val level = Progress.level(mine.experience)
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(avatarSymbol(mine.profile.avatar), color = palette.bright, style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(mine.profile.name, color = palette.champagne, style = MaterialTheme.typography.headlineSmall)
                        Text("Niveau $level · ${mine.experience} XP (niveau suivant : ${Progress.experienceFor(level + 1)})", color = palette.muted)
                    }
                }
                FrameButton("Modifier", { editing = mine.profile }, Modifier.fillMaxWidth())
            }
            Panel {
                Text("Parties : ${s.played} · Victoires : ${s.wins} · Défaites : ${s.losses} · Nuls : ${s.draws}")
                Text("Taux de victoire : ${s.winRate} %")
                Text("Score moyen : ${s.averageScore} · Meilleur score : ${s.bestScore}")
                Text("Meilleur coup : ${s.bestMoveScore} points")
                Text("Plus long mot : ${s.longestWord.ifEmpty { "—" }}")
                Text("Mots joués : ${s.wordsPlayed} (différents : ${s.distinctWords}) · Bonus 7 lettres : ${s.bingos}")
                Text("Série en cours : ${s.currentStreak} · Meilleure série : ${s.bestStreak}")
                for ((code, count) in s.playedByLanguage) {
                    Text("${Language.of(code).displayName} : $count partie(s), ${s.winsByLanguage[code] ?: 0} victoire(s)", color = palette.muted)
                }
            }
        }

        SectionTitle("Profils")
        for (line in lines) {
            Panel(onClick = { app.update { it.copy(activeProfile = line.profile.id) } }) {
                Text(
                    "${avatarSymbol(line.profile.avatar)}  ${line.profile.name}" + if (line.profile.id == active?.id) "  ✓ actif" else "",
                    color = palette.champagne,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (lines.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FrameButton("Modifier", { editing = line.profile }, Modifier.weight(1f))
                        FrameButton("Supprimer", { deleting = line.profile }, Modifier.weight(1f))
                    }
                }
            }
        }
        GoldButton("Ajouter un profil", { editing = ProfileEntity(name = "", createdAt = System.currentTimeMillis()) }, Modifier.fillMaxWidth())

        SectionTitle("Classement local")
        Panel {
            val ranking = lines.sortedWith(compareByDescending<ProfileLine> { it.stats.wins }.thenByDescending { it.stats.bestScore })
            for ((i, line) in ranking.withIndex()) {
                Text("${i + 1}. ${line.profile.name} — ${line.stats.wins} victoire(s), record ${line.stats.bestScore}")
            }
        }
    }

    editing?.let { original ->
        var name by remember(original) { mutableStateOf(original.name) }
        var avatar by remember(original) { mutableIntStateOf(original.avatar) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (original.id == 0L) "Nouveau profil" else "Modifier le profil") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(20) }, label = { Text("Nom") }, singleLine = true)
                    ChipRow {
                        for (i in 0 until AVATAR_COUNT) Chip(avatarSymbol(i), i == avatar, { avatar = i })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    editing = null
                    scope.launch {
                        val id = repository.dao.saveProfile(original.copy(name = name.trim(), avatar = avatar))
                        if (original.id == 0L) app.update { it.copy(activeProfile = id) }
                        reload++
                    }
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Annuler") } },
        )
    }

    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer ${profile.name} ?") },
            text = { Text("Ses parties, mots mémorisés et trophées seront effacés définitivement.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        repository.deleteProfile(profile.id)
                        reload++
                    }
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}

private fun DrawScope.star(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val angle = Math.PI * i / 5 - Math.PI / 2
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

private fun DrawScope.polygon(points: List<Pair<Float, Float>>, color: Color) {
    val path = Path()
    for ((i, p) in points.withIndex()) {
        val x = p.first * size.width
        val y = p.second * size.height
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

/** Emblème original de chaque trophée, dessiné au trait. */
private fun DrawScope.emblem(trophy: Trophy, ink: Color) {
    val w = size.width
    val c = Offset(w / 2, size.height / 2)
    val line = Stroke(w * 0.035f)
    when (trophy) {
        Trophy.FIRST_WORD -> {
            drawRect(ink, Offset(w * 0.36f, w * 0.36f), Size(w * 0.28f, w * 0.28f), style = line)
            polygon(listOf(0.43f to 0.59f, 0.50f to 0.41f, 0.57f to 0.59f, 0.53f to 0.59f, 0.50f to 0.50f, 0.47f to 0.59f), ink)
        }
        Trophy.FIRST_WIN -> star(c, w * 0.2f, ink)
        Trophy.STREAK -> polygon(
            listOf(0.50f to 0.28f, 0.60f to 0.42f, 0.66f to 0.54f, 0.60f to 0.68f, 0.50f to 0.71f, 0.40f to 0.68f, 0.34f to 0.55f, 0.43f to 0.46f, 0.45f to 0.55f),
            ink,
        )
        Trophy.STRATEGIST -> {
            drawCircle(ink, w * 0.18f, c, style = line)
            drawCircle(ink, w * 0.08f, c, style = line)
            drawLine(ink, Offset(c.x, w * 0.27f), Offset(c.x, w * 0.73f), w * 0.025f)
            drawLine(ink, Offset(w * 0.27f, c.y), Offset(w * 0.73f, c.y), w * 0.025f)
        }
        Trophy.LETTER_MASTER -> polygon(
            listOf(0.37f to 0.32f, 0.65f to 0.32f, 0.65f to 0.38f, 0.51f to 0.70f, 0.42f to 0.70f, 0.55f to 0.40f, 0.37f to 0.40f),
            ink,
        )
        Trophy.VOCABULARY_KING -> {
            polygon(listOf(0.30f to 0.38f, 0.48f to 0.43f, 0.48f to 0.66f, 0.30f to 0.61f), ink)
            polygon(listOf(0.70f to 0.38f, 0.52f to 0.43f, 0.52f to 0.66f, 0.70f to 0.61f), ink)
        }
        Trophy.POLYGLOT -> {
            drawCircle(ink, w * 0.19f, c, style = line)
            drawOval(ink, Offset(w * 0.42f, w * 0.31f), Size(w * 0.16f, w * 0.38f), style = line)
            drawLine(ink, Offset(w * 0.31f, c.y), Offset(w * 0.69f, c.y), w * 0.025f)
        }
        Trophy.GRAND_MASTER -> polygon(
            listOf(0.30f to 0.40f, 0.40f to 0.52f, 0.50f to 0.32f, 0.60f to 0.52f, 0.70f to 0.40f, 0.65f to 0.66f, 0.35f to 0.66f),
            ink,
        )
        Trophy.KBS_LEGEND -> {
            polygon(
                listOf(0.32f to 0.42f, 0.41f to 0.52f, 0.50f to 0.36f, 0.59f to 0.52f, 0.68f to 0.42f, 0.64f to 0.64f, 0.36f to 0.64f),
                ink,
            )
            star(Offset(c.x, w * 0.27f), w * 0.07f, ink)
            drawLine(ink, Offset(w * 0.36f, w * 0.70f), Offset(w * 0.64f, w * 0.70f), w * 0.04f)
        }
    }
}

@Composable
fun TrophyArt(trophy: Trophy, unlocked: Boolean, animate: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val entry = remember { Animatable(if (animate && unlocked) 0f else 1f) }
    val shine = remember { Animatable(0f) }
    LaunchedEffect(trophy, unlocked) {
        if (animate && unlocked) {
            entry.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
            shine.animateTo(1f, tween(1200))
        }
    }
    Canvas(modifier.semantics { contentDescription = "Trophée ${trophy.title}" }) {
        val w = size.width
        val c = Offset(w / 2, size.height / 2)
        val metal = if (unlocked) {
            listOf(palette.champagne, palette.primary, Color(0xFF7A5A12))
        } else {
            listOf(Color(0xFF6A6A6A), Color(0xFF3C3C3C), Color(0xFF222222))
        }
        val grow = 0.4f + 0.6f * entry.value
        scale(grow, grow, c) {
            rotate((1f - entry.value) * -90f, c) {
                // Couronne de laurier.
                for (i in 0 until 18) {
                    val angle = 360f * i / 18
                    rotate(angle, c) {
                        drawOval(metal[1], Offset(c.x - w * 0.035f, w * 0.015f), Size(w * 0.07f, w * 0.13f))
                    }
                }
                drawCircle(Brush.linearGradient(metal, Offset(w * 0.15f, w * 0.15f), Offset(w * 0.85f, w * 0.85f)), w * 0.36f, c)
                drawCircle(metal[0], w * 0.31f, c, style = Stroke(w * 0.015f))
                emblem(trophy, if (unlocked) Color(0xFF1A1205) else Color(0xFF9A9A9A))
            }
        }
        val s = shine.value
        if (s > 0f && s < 1f) {
            for (i in 0 until 8) {
                val angle = Math.PI * i / 4
                val r = w * (0.36f + 0.16f * s)
                star(Offset(c.x + (r * cos(angle)).toFloat(), c.y + (r * sin(angle)).toFloat()), w * 0.05f * (1f - s), palette.bright)
            }
        }
    }
}

@Composable
fun TrophyCard(trophy: Trophy, unlockedAt: Long?, animate: Boolean) {
    val palette = LocalPalette.current
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrophyArt(trophy, unlockedAt != null, animate, Modifier.size(84.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.fillMaxWidth()) {
                Text(trophy.title, color = if (unlockedAt != null) palette.champagne else palette.muted, style = MaterialTheme.typography.titleLarge)
                Text(trophy.condition, style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (unlockedAt != null) "Obtenu le ${DateFormat.getDateInstance(DateFormat.LONG).format(Date(unlockedAt))}" else "Non débloqué",
                    color = palette.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
fun PantheonScreen(app: AppViewModel) {
    var unlocked by remember { mutableStateOf(emptyList<TrophyEntity>()) }
    val profile = app.profile
    LaunchedEffect(profile?.id) {
        unlocked = if (profile == null) emptyList() else app.app.repository.dao.trophies(profile.id)
    }
    Page("Panthéon KBS", { app.back() }) {
        Text("${unlocked.size} trophée(s) sur ${Trophy.entries.size}", color = LocalPalette.current.champagne)
        for (trophy in Trophy.entries) {
            TrophyCard(trophy, unlocked.firstOrNull { it.trophy == trophy.name }?.unlockedAt, app.settings.animations)
        }
    }
}
