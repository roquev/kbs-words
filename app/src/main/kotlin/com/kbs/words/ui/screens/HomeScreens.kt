package com.kbs.words.ui.screens

import com.kbs.words.ui.components.FrameButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kbs.words.R
import com.kbs.words.data.SavedEntity
import com.kbs.words.engine.AiLevel
import com.kbs.words.engine.Language
import com.kbs.words.engine.PlayerState
import com.kbs.words.engine.Progress
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Monogram
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.game.MatchSetup
import com.kbs.words.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Fondu du logo puis balayage de lumière dorée. Toucher pour passer. */
@Composable
fun SplashScreen(app: AppViewModel) {
    val fade = remember { Animatable(0f) }
    val sweep = remember { Animatable(0f) }
    fun leave() {
        if (app.screen == Screen.Splash) app.home()
    }
    LaunchedEffect(Unit) {
        if (!app.settings.splash || !app.settings.animations) {
            leave()
            return@LaunchedEffect
        }
        launch { fade.animateTo(1f, tween(800)) }
        delay(500)
        sweep.animateTo(1f, tween(1100, easing = LinearEasing))
        delay(700)
        leave()
    }
    val gold = Color(0xFFD4AF37)
    Column(
        Modifier.fillMaxSize().background(Color(0xFF050505)).clickable { leave() }.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.kbs_monogram),
            contentDescription = "Logo KBS",
            modifier = Modifier
                .size(240.dp)
                .alpha(fade.value)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Le reflet n'éclaire que les pixels du logo.
                    val x = size.width * (sweep.value * 2.4f - 0.7f)
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color(0xCCFFF4C8), Color.Transparent),
                            start = Offset(x - size.width * 0.25f, 0f),
                            end = Offset(x + size.width * 0.25f, size.height * 0.35f),
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                },
        )
        Spacer(Modifier.height(20.dp))
        Column(Modifier.alpha(fade.value), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("KBS WORDS", color = Color(0xFFF5D78E), style = MaterialTheme.typography.displaySmall)
            Text("L'EMPIRE DES MOTS", color = gold, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(28.dp))
            Text("Une création originale de K.B.SYLVESTRE", color = Color(0xFFF5F2E9), textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("KBS — UNE SIGNATURE. DEUX EMPIRES.", color = gold, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

private val AVATARS = listOf("♔", "♕", "★", "◆", "♞", "✦", "☀", "♜")

fun avatarSymbol(index: Int): String = AVATARS[Math.floorMod(index, AVATARS.size)]
val AVATAR_COUNT: Int get() = AVATARS.size

private fun quickGame(app: AppViewModel, vm: GameViewModel) {
    val profile = app.profile ?: return
    val level = AiLevel.of(app.settings.aiLevel)
    vm.start(
        MatchSetup(
            "SOLO",
            Language.of(app.settings.language),
            listOf(PlayerState(profile.name, profileId = profile.id), PlayerState("IA ${level.title}", level.number)),
            app.settings.turnSeconds,
        ),
    )
    app.go(Screen.Play)
}

@Composable
fun HomeScreen(app: AppViewModel, vm: GameViewModel) {
    val palette = LocalPalette.current
    var replaceAsk by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { app.refresh() }

    fun resume(saved: SavedEntity) {
        vm.resume(saved) { app.home() }
        app.go(Screen.Play)
    }

    Page("KBS WORDS", null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Monogram(96.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("L'EMPIRE DES MOTS", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                Text("Plus qu'un jeu de lettres. L'intelligence a son empire.", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }

        val profile = app.profile
        if (profile != null) {
            Panel(onClick = { app.go(Screen.Profiles) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(avatarSymbol(profile.avatar), color = palette.bright, style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(profile.name, style = MaterialTheme.typography.titleLarge, color = palette.champagne)
                        Text("Niveau ${Progress.level(app.experience)} · ${app.experience} XP", color = palette.muted)
                    }
                }
                val s = app.stats
                Text(
                    "Victoires : ${s.wins}   Parties : ${s.played}   Meilleur score : ${s.bestScore}   Série : ${s.currentStreak}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        for (saved in app.saved) {
            val tournament = saved.slot.startsWith("TOURNAMENT")
            Panel(onClick = { resume(saved) }) {
                Text(if (tournament) "Reprendre le match de championnat" else "Reprendre la partie", color = palette.bright, style = MaterialTheme.typography.titleMedium)
                Text(saved.title, color = palette.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }

        GoldButton(
            "JOUER MAINTENANT",
            { if (app.saved.any { it.slot == "SOLO" }) replaceAsk = true else quickGame(app, vm) },
            Modifier.fillMaxWidth().height(60.dp),
        )
        Text(
            "Solo, niveau ${app.settings.aiLevel} (${AiLevel.of(app.settings.aiLevel).title}), ${Language.of(app.settings.language).displayName}",
            color = palette.muted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )

        FrameButton("Plateaux & lettres", { app.go(Screen.Looks) }, Modifier.fillMaxWidth())

        SectionTitle("Jouer")
        Menu(
            listOf(
                "Solo IA" to { app.go(Screen.Setup("SOLO")) },
                "Duel même appareil" to { app.go(Screen.Setup("DUEL")) },
                "Multijoueur local" to { app.go(Screen.Setup("MULTI")) },
                "Jouer par Bluetooth" to { app.go(Screen.Bluetooth) },
                "Regarder deux Grands Maîtres" to { app.go(Screen.Setup("SPECTATE")) },
                "Entraînement" to { app.go(Screen.Training) },
                "Défis quotidiens" to { app.go(Screen.Challenges) },
                "Championnat" to { app.go(Screen.Tournaments) },
            ),
        )
        SectionTitle("Savoir")
        Menu(
            listOf(
                "Dictionnaire" to { app.go(Screen.Dictionary()) },
                "Génie KBS" to { app.go(Screen.Genius) },
                "Mémoire des mots" to { app.go(Screen.Memory) },
                "Règles" to { app.go(Screen.Rules) },
            ),
        )
        SectionTitle("Mon empire")
        Menu(
            listOf(
                "Profil et statistiques" to { app.go(Screen.Profiles) },
                "Panthéon KBS" to { app.go(Screen.Pantheon) },
                "Historique" to { app.go(Screen.History) },
                "Paramètres" to { app.go(Screen.Settings) },
                "À propos" to { app.go(Screen.About) },
            ),
        )
    }

    if (replaceAsk) {
        AlertDialog(
            onDismissRequest = { replaceAsk = false },
            title = { Text("Une partie solo est en cours") },
            text = { Text("Voulez-vous la reprendre ou la remplacer par une nouvelle ?") },
            confirmButton = {
                TextButton(onClick = { replaceAsk = false; app.saved.firstOrNull { it.slot == "SOLO" }?.let { resume(it) } }) {
                    Text("Reprendre")
                }
            },
            dismissButton = { TextButton(onClick = { replaceAsk = false; quickGame(app, vm) }) { Text("Nouvelle partie") } },
        )
    }
}

@Composable
private fun Menu(entries: List<Pair<String, () -> Unit>>) {
    val palette = LocalPalette.current
    for (row in entries.chunked(2)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((label, action) in row) {
                Box(Modifier.weight(1f)) {
                    Panel(onClick = action) {
                        Text(label, color = palette.champagne, style = MaterialTheme.typography.titleMedium, maxLines = 2, minLines = 2)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
