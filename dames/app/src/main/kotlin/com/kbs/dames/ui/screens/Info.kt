package com.kbs.dames.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kbs.dames.BuildConfig
import com.kbs.dames.R
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.components.SwitchRow
import com.kbs.dames.ui.theme.LocalPalette
import com.kbs.dames.ui.theme.PALETTES

@Composable
fun SettingsScreen(app: AppViewModel) {
    val p = LocalPalette.current
    val s = app.settings
    Page("Paramètres", app::back) {
        SectionTitle("Couleurs de l'application")
        Choices { for (theme in PALETTES) Chip(theme.label, theme.id == s.theme, { app.update { it.copy(theme = theme.id) } }) }
        SectionTitle("Variante par défaut")
        VariantPicker(Variant.valueOf(s.variant)) { v -> app.update { it.copy(variant = v.name) } }
        SectionTitle("Niveau de l'IA par défaut")
        Choices { for (l in Level.ALL) Chip("${l.number}", l.number == s.aiLevel, { app.update { it.copy(aiLevel = l.number) } }) }
        SectionTitle("Pendule par défaut")
        ClockPicker(s.minutes, s.moveSeconds) { m, seconds -> app.update { it.copy(minutes = m, moveSeconds = seconds) } }
        Panel {
            SwitchRow("Sons", "Coups, prises, promotion, résultat.", s.sound) { on -> app.update { it.copy(sound = on) } }
            SwitchRow("Vibrations", "Lors des prises.", s.vibration) { on -> app.update { it.copy(vibration = on) } }
            SwitchRow("Animations", "Désactivez pour réduire les mouvements.", s.animations) { on -> app.update { it.copy(animations = on) } }
            SwitchRow("Écran de lancement", "Le logo à l'ouverture.", s.splash) { on -> app.update { it.copy(splash = on) } }
        }
        SectionTitle("Plateau")
        FrameButton("Choisir le plateau et les pions", { app.go(Screen.Looks) }, Modifier.fillMaxWidth())
        Panel {
            SwitchRow("Grand plateau", "Jusqu'aux bords de l'écran.", s.largeBoard) { on -> app.update { it.copy(largeBoard = on) } }
            SwitchRow("Numéros des cases", "Notation officielle.", s.coordinates) { on -> app.update { it.copy(coordinates = on) } }
            SwitchRow("Aides pédagogiques", "Coups possibles, prises obligatoires, conseils.", s.aids) { on -> app.update { it.copy(aids = on) } }
            SwitchRow("Contraste renforcé", "Cases et textes plus marqués.", s.highContrast) { on -> app.update { it.copy(highContrast = on) } }
            SwitchRow("Duel : retourner le plateau", "Vers le joueur au trait.", s.flipDuel) { on -> app.update { it.copy(flipDuel = on) } }
            SwitchRow("Duel : écran de passage", "Entre deux coups.", s.handoff) { on -> app.update { it.copy(handoff = on) } }
            var scale by remember(s.pieceScale) { mutableStateOf(s.pieceScale) }
            Text("Taille des pièces")
            Slider(scale, { scale = it }, valueRange = 0.7f..0.95f, onValueChangeFinished = { app.update { it.copy(pieceScale = scale) } })
        }
        Text("Langue : français (seule langue de cette version).", color = p.muted)
        FrameButton("Profils et sauvegarde", { app.go(Screen.Profile) }, Modifier.fillMaxWidth())
        FrameButton("Licences et ressources", { app.go(Screen.Licences) }, Modifier.fillMaxWidth())
    }
}

private val RULES: List<Pair<String, List<String>>> = listOf(
    "Dames internationales (10 × 10)" to listOf(
        "20 pions par camp sur les cases foncées ; la case de gauche de chaque joueur est foncée. L'or (les blancs) commence.",
        "Le pion avance d'une case en diagonale. Il prend vers l'avant et vers l'arrière.",
        "La dame avance et prend à distance, et se pose sur n'importe quelle case libre au-delà de la pièce prise.",
        "La prise est obligatoire. Il faut prendre le plus grand nombre de pièces (une dame compte pour une). À nombre égal, le choix est libre.",
        "Les pièces prises ne sont retirées qu'à la fin de la rafle et ne peuvent pas être sautées deux fois.",
        "Un pion devient dame s'il termine son coup sur la dernière rangée ; s'il la traverse pendant une rafle, il reste pion.",
        "Gagné quand l'adversaire n'a plus de pièce ou ne peut plus jouer.",
        "Nulle : même position trois fois ; 25 coups de chaque camp avec seulement des dames et sans prise ; trois dames (ou deux dames et un pion, ou une dame et deux pions) contre une dame : 16 coups chacun, 5 si la dame seule tient la grande diagonale ; deux dames, dame et pion, ou une dame contre une dame : 5 coups chacun.",
    ),
    "Dames anglaises / américaines (8 × 8)" to listOf(
        "12 pions par camp. Le noir commence.",
        "Le pion avance et prend uniquement vers l'avant. La dame se déplace et prend d'une seule case, dans les quatre directions.",
        "La prise est obligatoire, mais on choisit librement parmi les prises ; une rafle commencée doit être terminée.",
        "Un pion qui atteint la dernière rangée devient dame et son coup s'arrête.",
        "Nulle : même position trois fois, ou 40 coups de chaque camp sans pion avancé ni prise.",
    ),
    "Dames brésiliennes (8 × 8)" to listOf(
        "12 pions par camp. L'or commence.",
        "Mêmes règles de déplacement, de prise et de promotion que les dames internationales.",
        "Nulle : même position trois fois ; 20 coups de chaque camp avec seulement des dames et sans prise ; finales 2 dames contre 2 dames, 1 dame ou dame et pion, et 1 dame contre 1 dame ou dame et pion : 5 coups chacun.",
    ),
)

@Composable
fun RulesScreen(app: AppViewModel) {
    val p = LocalPalette.current
    Page("Règles des variantes", app::back) {
        for ((title, rules) in RULES) {
            SectionTitle(title)
            Panel { for (rule in rules) Text("• $rule", style = MaterialTheme.typography.bodyMedium) }
        }
        Text("Références : règlement officiel FMJD (annexe 1), règles WCDF, règlement brésilien (CBD).", color = p.muted)
    }
}

@Composable
fun LicencesScreen(app: AppViewModel) {
    val context = LocalContext.current
    val text = remember { context.assets.open("LICENCES.txt").use { it.readBytes().toString(Charsets.UTF_8) } }
    Page("Licences et ressources", app::back) { Text(text, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun AboutScreen(app: AppViewModel) {
    val p = LocalPalette.current
    Page("À propos", app::back) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(R.drawable.kbs_logo_full), contentDescription = "Logo KBS", modifier = Modifier.size(260.dp))
            Text("KBS DAMES", style = MaterialTheme.typography.displaySmall, color = p.champagne)
            Text("L’EMPIRE DES STRATÈGES", style = MaterialTheme.typography.titleLarge, color = p.primary, textAlign = TextAlign.Center)
            Text("Une création originale de", textAlign = TextAlign.Center)
            Text("K.B.SYLVESTRE", style = MaterialTheme.typography.headlineSmall, color = p.bright)
            Text("Conception et direction du projet : K.B.SYLVESTRE.", textAlign = TextAlign.Center)
            Text("« $MOTTO »", color = p.champagne, textAlign = TextAlign.Center)
            Text(BRAND_LINE, color = p.primary, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            Text("Version ${BuildConfig.VERSION_NAME} · fonctionne sans Internet · aucune publicité, aucun compte.", color = p.muted, textAlign = TextAlign.Center)
        }
    }
}
