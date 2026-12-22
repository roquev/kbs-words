package com.kbs.words.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kbs.words.BuildConfig
import com.kbs.words.R
import com.kbs.words.data.Backup
import com.kbs.words.engine.Language
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.components.SwitchRow
import com.kbs.words.ui.theme.LocalPalette
import com.kbs.words.ui.theme.PALETTES
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = app.settings
    var notice by remember { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                notice = try {
                    val text = Backup.export(app.app.database)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                    }
                    "Sauvegarde enregistrée."
                } catch (e: IOException) {
                    "Impossible d'écrire le fichier."
                }
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }

    Page("Paramètres", { app.back() }) {
        SectionTitle("Plateau et lettres")
        FrameButton("Choisir le plateau et les lettres", { app.go(Screen.Looks) }, Modifier.fillMaxWidth())

        SectionTitle("Couleurs de l'application")
        ChipRow {
            for (p in PALETTES) Chip(p.label, p.id == s.theme, { app.update { it.copy(theme = p.id) } })
        }

        SectionTitle("Langue du jeu")
        LanguageChips(Language.of(s.language)) { l -> app.update { it.copy(language = l.code) } }
        Text("L'interface de cette version est en français.", color = palette.muted, style = MaterialTheme.typography.bodyMedium)

        SectionTitle("Niveau de l'IA")
        LevelChips(s.aiLevel) { level -> app.update { it.copy(aiLevel = level) } }

        SectionTitle("Temps par tour")
        ChipRow {
            for ((value, label) in TURN_CHOICES) Chip(label, s.turnSeconds == value, { app.update { it.copy(turnSeconds = value) } })
        }
        if (s.turnSeconds > 0) Text(TURN_RULE, color = palette.muted, style = MaterialTheme.typography.bodyMedium)

        SectionTitle("Jeu")
        Panel {
            SwitchRow("Sons", "", s.sound) { on -> app.update { it.copy(sound = on) } }
            SwitchRow("Vibrations", "Retour tactile discret.", s.vibration) { on -> app.update { it.copy(vibration = on) } }
            SwitchRow("Aides", "Génie KBS et validité affichée en solo et entraînement.", s.aids) { on -> app.update { it.copy(aids = on) } }
            SwitchRow("Conseil après chaque mot", "Montre s'il y avait mieux à jouer (avec les aides).", s.coach) { on ->
                app.update { it.copy(coach = on) }
            }
            SwitchRow("Fête des beaux coups", "Étincelles et capture à partir de 30 points ou avec vos 7 lettres.", s.celebrate) { on ->
                app.update { it.copy(celebrate = on) }
            }
        }

        SectionTitle("Animations et lisibilité")
        Panel {
            SwitchRow("Animations", "Désactivez pour réduire les mouvements.", s.animations) { on -> app.update { it.copy(animations = on) } }
            SwitchRow("Écran de lancement animé", "", s.splash) { on -> app.update { it.copy(splash = on) } }
            SwitchRow("Contraste élevé", "", s.highContrast) { on -> app.update { it.copy(highContrast = on) } }
            SwitchRow("Confort visuel", "Teintes chaudes et lumière adoucie.", s.comfort) { on -> app.update { it.copy(comfort = on) } }
            var speed by remember(s.animationSpeed) { mutableStateOf(s.animationSpeed) }
            Text("Vitesse des animations et de l'IA")
            Slider(speed, { speed = it }, valueRange = 0.5f..2f, onValueChangeFinished = { app.update { it.copy(animationSpeed = speed) } })
            var scale by remember(s.letterScale) { mutableStateOf(s.letterScale) }
            Text("Taille des lettres sur les tuiles")
            Slider(scale, { scale = it }, valueRange = 0.8f..1.2f, onValueChangeFinished = { app.update { it.copy(letterScale = scale) } })
        }

        SectionTitle("Profils et données")
        FrameButton("Gérer les profils", { app.go(Screen.Profiles) }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameButton("Exporter", { exporter.launch("kbs-words-sauvegarde.json") }, Modifier.weight(1f))
            FrameButton("Restaurer", { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.weight(1f))
        }
        if (notice.isNotEmpty()) Text(notice, color = palette.bright)

        SectionTitle("Informations")
        FrameButton("Règles", { app.go(Screen.Rules) }, Modifier.fillMaxWidth())
        FrameButton("Crédits et licences", { app.go(Screen.Licences) }, Modifier.fillMaxWidth())
        FrameButton("À propos", { app.go(Screen.About) }, Modifier.fillMaxWidth())
    }

    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Restaurer cette sauvegarde ?") },
            text = { Text("Toutes les données actuelles (profils, parties, mots, trophées) seront remplacées.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        val text = try {
                            withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    // Une sauvegarde légitime reste petite : on borne la lecture.
                                    val bytes = input.readNBytesCompat(20_000_000)
                                    bytes?.toString(Charsets.UTF_8)
                                }
                            }
                        } catch (e: IOException) {
                            null
                        }
                        val ok = text != null && Backup.restore(app.app.database, text)
                        notice = if (ok) "Données restaurées." else "Fichier refusé : sauvegarde absente, abîmée ou modifiée."
                        app.refresh()
                    }
                }) { Text("Remplacer") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Annuler") } },
        )
    }
}

/** Lit au plus [limit] octets ; null si le flux est plus long. */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > limit) return null
        out.write(buffer, 0, n)
    }
}

@Composable
fun GeniusScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    Page("Génie KBS", { app.back() }) {
        Panel {
            Text("Votre maître de jeu, sur votre téléphone", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
            Text(
                "Le Génie calcule tous les coups réellement possibles avec votre chevalet et le plateau. " +
                    "Il ne voit ni les lettres adverses ni l'ordre du sac.",
            )
        }
        Panel {
            Text("Trois forces d'indice", color = palette.champagne, style = MaterialTheme.typography.titleMedium)
            Text("• Léger : le score possible et la zone à regarder.")
            Text("• Avancé : la case de départ, la première lettre et une lettre à utiliser.")
            Text("• Solution : le mot, son emplacement et pourquoi il est bon.")
        }
        Panel {
            Text("Après votre coup", color = palette.champagne, style = MaterialTheme.typography.titleMedium)
            Text("En solo et en entraînement, dès qu'un mot est validé, le Génie montre sur le plateau s'il y avait mieux à jouer (réglable dans les Paramètres).")
            Text("Aussi dans le menu « Plus » d'une partie : « Analyser mon dernier coup ». En fin de partie : « Analyser la partie ».")
        }
        Panel {
            SwitchRow("Activer le Génie", "Jamais disponible dans les duels, parties à plusieurs, championnats ni défis.", app.settings.aids) { on ->
                app.update { it.copy(aids = on) }
            }
        }
        FrameButton("Leçons et exercices", { app.go(Screen.Training) }, Modifier.fillMaxWidth())
        GoldButton("Règles du jeu", { app.go(Screen.Rules) }, Modifier.fillMaxWidth())
    }
}

private val RULES = listOf(
    "But" to "Former des mots sur le plateau de 15 × 15 cases et marquer le plus de points.",
    "Tirage" to "Chaque joueur dispose de 7 lettres, tirées d'un sac commun. Après un coup, le chevalet est complété. " +
        "Le premier joueur est désigné au hasard.",
    "Premier mot" to "Il compte au moins deux lettres et passe par la case centrale ★, qui double le mot.",
    "Placer" to "Les lettres d'un coup sont sur une même ligne ou colonne, sans trou, et touchent les lettres déjà posées. " +
        "Tous les mots formés doivent être valables.",
    "Points" to "Valeur des lettres, multipliée par les cases LD (lettre double) et LT (lettre triple), puis par MD " +
        "(mot double) et MT (mot triple). Une case bonus ne sert qu'au coup qui la couvre. Poser ses 7 lettres " +
        "rapporte 50 points de plus.",
    "Joker" to "Il remplace n'importe quelle lettre et vaut 0 point. La lettre choisie reste fixée.",
    "Échanger, passer" to "On peut échanger des lettres s'il en reste au moins 7 dans le sac ; cela remplace le tour. " +
        "Un coup refusé par le dictionnaire ne fait pas perdre le tour.",
    "Fin" to "La partie finit quand le sac est vide et qu'un joueur a posé toutes ses lettres : il reçoit la valeur " +
        "des lettres restantes chez les autres, qui la perdent. Elle finit aussi après six tours sans points " +
        "(deux tours par joueur à quatre) : chacun perd alors la valeur de ses lettres.",
    "Abandon" to "Un joueur qui abandonne ne peut pas gagner.",
    "Accents" to "Les accents ne comptent pas (É = E, Ç = C, Œ = OE). En espagnol, Ñ est une lettre distincte et " +
        "CH, LL, RR sont des tuiles.",
    "Mots acceptés" to "Ceux des dictionnaires libres embarqués. Ce ne sont pas les listes officielles de compétition : " +
        "certains mots peuvent différer. Les noms propres et abréviations sont exclus.",
)

@Composable
fun RulesScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    Page("Règles", { app.back() }) {
        for ((title, body) in RULES) {
            Panel {
                Text(title, color = palette.champagne, style = MaterialTheme.typography.titleMedium)
                Text(body)
            }
        }
    }
}

@Composable
fun LicencesScreen(app: AppViewModel) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        text = withContext(Dispatchers.IO) {
            try {
                context.assets.open("LICENCES.txt").use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (e: IOException) {
                "Fichier des licences introuvable."
            }
        }
    }
    Page("Crédits et licences", { app.back() }) {
        for (block in text.split("\n\n")) {
            if (block.isNotBlank()) Panel { Text(block.trim(), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
fun AboutScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    Page("À propos", { app.back() }) {
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(painterResource(R.drawable.kbs_logo_full), contentDescription = "Logo KBS", modifier = Modifier.size(280.dp))
            Text("KBS WORDS", color = palette.champagne, style = MaterialTheme.typography.displaySmall)
            Text("L'EMPIRE DES MOTS", color = palette.primary, style = MaterialTheme.typography.titleLarge)
            Text("Une création originale de", color = palette.muted)
            Text("K.B.SYLVESTRE", color = palette.bright, style = MaterialTheme.typography.headlineSmall)
            Text("Conception et direction du projet : K.B.SYLVESTRE.", textAlign = TextAlign.Center)
            Text("KBS — UNE SIGNATURE. DEUX EMPIRES.", color = palette.primary, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            Text("« Plus qu'un jeu de lettres. L'intelligence a son empire. »", color = palette.champagne, textAlign = TextAlign.Center)
            Text("Version ${BuildConfig.VERSION_NAME} · fonctionne hors connexion", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
        }
        FrameButton("Crédits et licences", { app.go(Screen.Licences) }, Modifier.fillMaxWidth())
    }
}
