package com.kbs.dames.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kbs.dames.R
import com.kbs.dames.engine.Clock
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Progress
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.MatchConfig
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.components.SwitchRow
import com.kbs.dames.ui.components.drawPiece
import com.kbs.dames.ui.components.LocalAppearance
import com.kbs.dames.ui.components.pieceArt
import com.kbs.dames.ui.components.boardLook
import com.kbs.dames.ui.components.pieceColors
import com.kbs.dames.ui.components.pieceLook
import com.kbs.dames.ui.components.stoneBackground
import com.kbs.dames.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val BRAND_LINE = "KBS — UNE SIGNATURE. DEUX EMPIRES."
const val MOTTO = "Le génie ne se devine pas. Il se construit coup après coup."

private val AVATARS = listOf("♔", "♕", "★", "◆", "♞", "✦", "☀", "♜")

fun avatarSymbol(index: Int): String = AVATARS[Math.floorMod(index, AVATARS.size)]
val AVATAR_COUNT: Int get() = AVATARS.size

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
        launch { fade.animateTo(1f, tween(700)) }
        delay(400)
        sweep.animateTo(1f, tween(1000, easing = LinearEasing))
        delay(600)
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
                .size(230.dp)
                .alpha(fade.value)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Le reflet doré n'éclaire que les pixels du logo.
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
            Text("KBS DAMES", color = Color(0xFFF5D78E), style = MaterialTheme.typography.displaySmall)
            Text("L'EMPIRE DES STRATÈGES", color = gold, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Text("Une création de K.B.SYLVESTRE", color = Color(0xFFF5F2E9), textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(BRAND_LINE, color = gold, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

fun startSolo(
    app: AppViewModel, vm: GameViewModel, variant: Variant, level: Int, human: Side, minutes: Int, moveSeconds: Int,
) {
    val profile = app.profile ?: return
    val ai = "Grand Maître KBS · niv. $level"
    val gold = human == Side.GOLD
    vm.start(
        MatchConfig(
            "SOLO", variant, level, human.other,
            if (gold) profile.name else ai, if (gold) ai else profile.name,
            if (gold) profile.id else 0, if (gold) 0 else profile.id, minutes, moveSeconds = moveSeconds,
        ),
    )
}

@Composable
fun HomeScreen(app: AppViewModel, vm: GameViewModel) {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxSize().stoneBackground(p).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(6.dp))
            Image(painterResource(R.drawable.kbs_monogram), contentDescription = "Logo KBS", modifier = Modifier.size(76.dp))
            Text("KBS DAMES", color = p.champagne, style = MaterialTheme.typography.headlineSmall)
            Text("L'EMPIRE DES STRATÈGES", color = p.primary, style = MaterialTheme.typography.labelLarge)

            val profile = app.profile
            if (profile != null) {
                Panel(onClick = { app.go(Screen.Profile) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(avatarSymbol(profile.avatar), style = MaterialTheme.typography.displaySmall, color = p.bright)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium)
                            Text("Rang : ${Progress.rank(app.experience)}", color = p.champagne)
                            Text(
                                "${app.stats.total.wins} victoire(s) · ${app.trophies.size} trophée(s)",
                                color = p.muted, style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            GoldButton(
                "JOUER MAINTENANT",
                {
                    startSolo(app, vm, Variant.valueOf(app.settings.variant), app.settings.aiLevel, Side.GOLD, app.settings.minutes, app.settings.moveSeconds)
                    app.go(Screen.Play)
                },
                Modifier.fillMaxWidth().heightIn(min = 68.dp),
            )
            Text(
                "${Variant.valueOf(app.settings.variant).label} · niveau ${app.settings.aiLevel} (${Level.of(app.settings.aiLevel).label})",
                color = p.muted, style = MaterialTheme.typography.bodyMedium,
            )
            FrameButton("JOUER PAR BLUETOOTH", { app.go(Screen.Bluetooth) }, Modifier.fillMaxWidth().heightIn(min = 56.dp))
            FrameButton(
                "REGARDER DEUX GRANDS MAÎTRES JOUER",
                { app.go(Screen.Setup("SPECTATE")) },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )

            for (saved in app.saved.take(3)) {
                Panel(onClick = { if (vm.resume(saved)) app.go(Screen.Play) else app.refresh() }) {
                    Text("Reprendre la partie", color = p.bright, style = MaterialTheme.typography.labelLarge)
                    Text(saved.title, style = MaterialTheme.typography.bodyMedium)
                }
            }

            Panel(onClick = { app.go(Screen.Looks) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Plateaux & pions", color = p.champagne, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${boardLook(app.settings.board).label} · ${pieceLook(app.settings.pieces).label} · ${pieceColors(app.settings.pieceColors).label}",
                            color = p.muted, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    PieceIcon(Piece.GOLD_KING, 40)
                    PieceIcon(Piece.BLACK_KING, 40)
                }
            }

            val halls = listOf(
                Triple("Contre l'IA", "Grand Maître KBS") { app.go(Screen.Setup("SOLO")) },
                Triple("Duel", "Même téléphone") { app.go(Screen.Setup("DUEL")) },
                Triple("Académie", "Leçons interactives") { app.go(Screen.Academy) },
                Triple("Défis tactiques", "Positions vérifiées") { app.go(Screen.Challenges) },
                Triple("Arène KBS", "Tournois") { app.go(Screen.Tournaments) },
                Triple("Analyseur KBS", "Revoir ses coups") { app.go(Screen.Analyser) },
                Triple("Bibliothèque", "Toutes les parties") { app.go(Screen.Library) },
                Triple("Panthéon", "Trophées et classement") { app.go(Screen.Pantheon) },
                Triple("Profil", "Statistiques") { app.go(Screen.Profile) },
                Triple("Paramètres", "Thèmes, sons, plateau") { app.go(Screen.Settings) },
                Triple("Règles", "Les trois variantes") { app.go(Screen.Rules) },
                Triple("À propos", "K.B.SYLVESTRE") { app.go(Screen.About) },
            )
            for (row in halls.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((title, detail, open) in row) {
                        Panel(Modifier.weight(1f).heightIn(min = 86.dp), onClick = open) {
                            Text(title, color = p.champagne, style = MaterialTheme.typography.titleMedium)
                            Text(detail, color = p.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Text(BRAND_LINE, color = p.primary, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Petit pion illustratif. */
@Composable
fun PieceIcon(piece: Piece, size: Int = 36) {
    val art = pieceArt(LocalAppearance.current.pieces)
    Canvas(Modifier.size(size.dp)) { drawPiece(art, piece, center, this.size.minDimension * 0.42f, 1f) }
}

@Composable
fun VariantPicker(selected: Variant, onPick: (Variant) -> Unit) {
    val p = LocalPalette.current
    Choices { for (v in Variant.entries) Chip(v.label, v == selected, { onPick(v) }) }
    Text(selected.detail, color = p.muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun SetupScreen(app: AppViewModel, vm: GameViewModel, mode: String) {
    val p = LocalPalette.current
    val profile = app.profile ?: return
    val solo = mode == "SOLO"
    val spectate = mode == "SPECTATE"
    var variant by rememberSaveable { mutableStateOf(app.settings.variant) }
    var level by rememberSaveable { mutableStateOf(if (spectate) 9 else app.settings.aiLevel) }
    var side by rememberSaveable { mutableStateOf(profile.side) }
    var minutes by rememberSaveable { mutableStateOf(app.settings.minutes) }
    var moveSeconds by rememberSaveable { mutableStateOf(app.settings.moveSeconds) }
    var opponent by rememberSaveable { mutableStateOf(app.profiles.firstOrNull { it.id != profile.id }?.id ?: 0L) }
    var guest by rememberSaveable { mutableStateOf("Invité") }

    Page(
        when {
            spectate -> "Deux Grands Maîtres"
            solo -> "Contre le Grand Maître KBS"
            else -> "Duel sur le même téléphone"
        },
        app::back,
    ) {
        SectionTitle("Variante")
        VariantPicker(Variant.valueOf(variant)) { variant = it.name }

        if (spectate) {
            SectionTitle("Niveau des deux joueurs")
            Choices { for (l in Level.ALL.filter { it.number >= 8 }) Chip(l.label, l.number == level, { level = l.number }) }
            val chosen = Level.of(level)
            Text("${chosen.label} — ${chosen.detail}", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Les deux joueurs ont la même force : la partie peut finir par une nulle. À chaque coup, « Pourquoi ? » " +
                    "montre ce que le calcul a trouvé (profondeur, évaluation, suite envisagée).",
                color = p.muted, style = MaterialTheme.typography.bodyMedium,
            )
        } else if (solo) {
            SectionTitle("Niveau")
            Choices { for (l in Level.ALL) Chip("${l.number}", l.number == level, { level = l.number }) }
            val chosen = Level.of(level)
            Text("${chosen.label} — ${chosen.detail}", style = MaterialTheme.typography.bodyLarge)
        } else {
            SectionTitle("Adversaire")
            Choices {
                for (other in app.profiles.filter { it.id != profile.id }) {
                    Chip(other.name, opponent == other.id, { opponent = other.id })
                }
                Chip("Invité", opponent == 0L, { opponent = 0L })
            }
            if (opponent == 0L) {
                OutlinedTextField(
                    guest, { guest = it.take(20) }, label = { Text("Nom de l'invité") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (!spectate) {
        SectionTitle(if (solo) "Votre couleur" else "Couleur de ${profile.name}")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PieceIcon(Piece.GOLD_MAN)
            Chip("Or", side == "GOLD", { side = "GOLD" })
            PieceIcon(Piece.BLACK_MAN)
            Chip("Noir", side == "BLACK", { side = "BLACK" })
        }
        val first = Variant.valueOf(variant).first
        Text("Dans cette variante, le ${first.label.lowercase()} commence.", color = p.muted, style = MaterialTheme.typography.bodyMedium)

        SectionTitle("Pendule")
        ClockPicker(minutes, moveSeconds) { m, s ->
            minutes = m
            moveSeconds = s
        }

        }

        if (!solo && !spectate) {
            Panel {
                SwitchRow("Retourner le plateau", "Vers le joueur qui doit jouer.", app.settings.flipDuel) { on -> app.update { it.copy(flipDuel = on) } }
                SwitchRow("Écran de passage", "Attendre que le joueur suivant soit prêt.", app.settings.handoff) { on -> app.update { it.copy(handoff = on) } }
            }
        }

        GoldButton(
            "Commencer",
            {
                if (spectate) {
                    app.update { it.copy(variant = variant) }
                } else {
                    app.update { it.copy(variant = variant, aiLevel = level, minutes = minutes, moveSeconds = moveSeconds) }
                }
                val human = Side.valueOf(side)
                if (spectate) {
                    vm.start(
                        MatchConfig("SPECTATE", Variant.valueOf(variant), level, null, "Grand Maître · Or", "Grand Maître · Noir", 0, 0, 0),
                    )
                } else if (solo) {
                    startSolo(app, vm, Variant.valueOf(variant), level, human, minutes, moveSeconds)
                } else {
                    val other = app.profiles.firstOrNull { it.id == opponent }
                    val name = other?.name ?: guest.ifBlank { "Invité" }
                    val gold = human == Side.GOLD
                    vm.start(
                        MatchConfig(
                            "DUEL", Variant.valueOf(variant), 0, null,
                            if (gold) profile.name else name, if (gold) name else profile.name,
                            if (gold) profile.id else other?.id ?: 0, if (gold) other?.id ?: 0 else profile.id, minutes,
                            moveSeconds = moveSeconds,
                        ),
                    )
                }
                app.replace(Screen.Play)
            },
            Modifier.fillMaxWidth(),
        )
        if (app.saved.any { it.slot == mode }) {
            Text(
                "Commencer une nouvelle partie remplacera la partie en cours de ce mode.",
                color = p.muted, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Sans pendule, temps par coup, ou temps par partie : un seul choix à la fois. */
@Composable
fun ClockPicker(minutes: Int, moveSeconds: Int, onPick: (minutes: Int, moveSeconds: Int) -> Unit) {
    val p = LocalPalette.current
    Choices { Chip("Sans pendule", minutes == 0 && moveSeconds == 0, { onPick(0, 0) }) }
    Text("Temps par coup : s'il s'écoule, la main passe à l'adversaire", color = p.muted, style = MaterialTheme.typography.bodyMedium)
    Choices { for (s in Clock.PER_MOVE) Chip(Clock.perMoveLabel(s), moveSeconds == s, { onPick(0, s) }) }
    Text("Temps par partie, pour chaque joueur : s'il s'écoule, la partie est perdue", color = p.muted, style = MaterialTheme.typography.bodyMedium)
    Choices { for (m in Clock.PER_GAME) Chip("$m min", moveSeconds == 0 && minutes == m, { onPick(m, 0) }) }
}
