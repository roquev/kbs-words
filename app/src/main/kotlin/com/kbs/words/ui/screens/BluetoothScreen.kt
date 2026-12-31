package com.kbs.words.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.kbs.words.data.BluetoothPort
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
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.game.HostOptions
import com.kbs.words.ui.game.LinkController
import com.kbs.words.ui.game.LinkState
import com.kbs.words.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** Ce que le téléphone permet en ce moment ; relu chaque seconde, car les réglages changent ailleurs. */
private data class Radio(val available: Boolean, val allowed: Boolean, val enabled: Boolean)

private fun read(port: BluetoothPort) = Radio(port.available, port.allowed, port.enabled)

@Composable
fun BluetoothScreen(app: AppViewModel, vm: GameViewModel) {
    val link = vm.link
    val port = link.port
    var radio by remember { mutableStateOf(read(port)) }
    var refused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            radio = read(port)
            delay(1_000)
        }
    }
    // Une nouvelle partie vient de s'ouvrir : on passe au plateau.
    val seen = remember { link.started }
    LaunchedEffect(link.started) {
        if (link.started != seen) app.replace(Screen.Play)
    }
    // En quittant l'écran sans partie, on cesse d'attendre.
    DisposableEffect(Unit) {
        onDispose { if (!link.inGame) link.quit() }
    }
    BackHandler {
        link.quit()
        app.back()
    }

    Page("Jouer par Bluetooth", { link.quit(); app.back() }) {
        val p = LocalPalette.current
        val context = LocalContext.current
        val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refused = !granted
            radio = read(port)
        }
        val askEnable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            radio = read(port)
        }
        fun open(intent: Intent) {
            try {
                context.startActivity(intent)
            } catch (e: RuntimeException) {
                // Ce téléphone n'a pas cet écran de réglages : rien à ouvrir.
            }
        }

        when {
            !radio.available -> Panel { Text("Ce téléphone n'a pas le Bluetooth.") }
            !radio.allowed -> Panel {
                Text("Pour relier les téléphones, autorisez le Bluetooth (« Appareils à proximité »). Le jeu ne cherche pas votre position.")
                GoldButton("Autoriser le Bluetooth", { port.permission?.let { askPermission.launch(it) } }, Modifier.fillMaxWidth())
                if (refused) {
                    Text("Autorisation refusée. Vous pouvez l'accorder dans les réglages de l'application.", color = p.bright)
                    FrameButton(
                        "Réglages de l'application",
                        { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            !radio.enabled -> Panel {
                Text("Le Bluetooth est éteint.")
                GoldButton(
                    "Activer le Bluetooth",
                    {
                        try {
                            askEnable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        } catch (e: RuntimeException) {
                            open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        }
                    },
                    Modifier.fillMaxWidth(),
                )
            }
            link.state == LinkState.IDLE || link.state == LinkState.LOST -> Lobby(app, link) {
                open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            link.hosting && link.state == LinkState.WAITING -> HostRoom(link) { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            else -> Waiting(link)
        }
    }
}

/** Hôte : la salle d'attente. Les invités arrivent un à un ; l'hôte commence quand tout le monde est là. */
@Composable
private fun HostRoom(link: LinkController, settings: () -> Unit) {
    val p = LocalPalette.current
    Panel {
        Text("Salle d'attente", style = MaterialTheme.typography.titleLarge, color = p.champagne)
        val name = link.port.myName.ifEmpty { "ce téléphone" }
        Text("Sur chaque autre téléphone : Jouer par Bluetooth → Rejoindre, puis touchez « $name ». Jusqu'à 3 joueurs peuvent vous rejoindre.")
        Text("Tous les téléphones doivent d'abord être associés.", color = p.muted)
        FrameButton("Réglages Bluetooth", settings, Modifier.fillMaxWidth())
    }
    val count = 1 + link.roster.size
    SectionTitle("Joueurs : $count sur 4")
    Panel {
        Text("Vous, l'hôte", style = MaterialTheme.typography.titleMedium, color = p.champagne)
    }
    for (line in link.roster) {
        Panel {
            Text(line.name, style = MaterialTheme.typography.titleMedium, color = p.champagne)
            FrameButton("Retirer ${line.name}", { link.remove(line.name) }, Modifier.fillMaxWidth())
        }
    }
    if (link.roster.isEmpty()) Text("En attente d'au moins un autre joueur…", color = p.muted)
    link.startProblem?.let { if (link.roster.isNotEmpty()) Text(it, color = p.bright) }
    GoldButton(
        if (link.roster.isEmpty()) "Commencer la partie" else "Commencer la partie à $count",
        { link.start() },
        Modifier.fillMaxWidth(),
        link.startProblem == null,
    )
    FrameButton("Annuler", { link.cancel() }, Modifier.fillMaxWidth())
}

@Composable
private fun Waiting(link: LinkController) {
    val p = LocalPalette.current
    Panel {
        when (link.state) {
            LinkState.CONNECTING -> Text("Connexion à « ${link.peerName} »…", style = MaterialTheme.typography.titleLarge, color = p.champagne)
            else -> {
                Text("Connecté à « ${link.peerName} ».", style = MaterialTheme.typography.titleLarge, color = p.champagne)
                Text("En attente du début de la partie…")
                if (link.roster.isNotEmpty()) {
                    Text("Joueurs présents :", color = p.muted)
                    for (line in link.roster) Text("• ${line.name}")
                }
            }
        }
        FrameButton("Annuler", { link.cancel() }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Lobby(app: AppViewModel, link: LinkController, settings: () -> Unit) {
    val p = LocalPalette.current
    val profile = app.profile ?: return
    var join by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var language by rememberSaveable { mutableStateOf(app.settings.language) }
    var seconds by rememberSaveable { mutableStateOf(app.settings.turnSeconds) }
    var strict by rememberSaveable { mutableStateOf(app.settings.strictWords) }
    val shownName = name.trim().ifEmpty { profile.name }

    if (link.error.isNotEmpty()) Panel { Text(link.error, color = p.bright) }

    Panel {
        Text("La première fois, associez les téléphones dans les réglages Bluetooth.")
        FrameButton("Ouvrir les réglages Bluetooth", settings, Modifier.fillMaxWidth())
    }
    Text("Ensuite, l'un crée la partie et les autres (jusqu'à trois) la rejoignent. De 2 à 4 joueurs, chacun ne voit que ses propres lettres.", color = p.muted)
    ChipRow {
        Chip("Créer une partie", !join, { join = false })
        Chip("Rejoindre", join, { join = true })
    }
    OutlinedTextField(
        name, { name = it.take(20) }, label = { Text("Votre nom") }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
    )

    // Réglage de ce téléphone seulement : les autres joueurs n'en voient rien.
    SwitchRow(
        "Conseil après mon mot",
        "Montre s'il y avait mieux à jouer, sur ce téléphone seulement. Éteint au départ.",
        app.settings.linkCoach,
    ) { on -> app.update { it.copy(linkCoach = on) } }

    if (join) {
        SectionTitle("Téléphones associés")
        val peers = link.port.paired()
        if (peers.isEmpty()) Text("Aucun appareil associé pour l'instant.", color = p.muted)
        for (peer in peers) {
            Panel(onClick = { link.join(shownName, profile.id, peer) }) {
                Text(peer.name, style = MaterialTheme.typography.titleMedium, color = p.champagne)
                Text(if (peer.phone) "Téléphone · touchez pour rejoindre" else "Autre appareil", color = p.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
    } else {
        GoldButton(
            "Créer la partie",
            {
                app.update { it.copy(language = language, turnSeconds = seconds, strictWords = strict) }
                link.host(shownName, profile.id, HostOptions(Language.of(language), seconds, strict))
            },
            Modifier.fillMaxWidth(),
        )
        SectionTitle("Langue du jeu")
        LanguageChips(Language.of(language)) { language = it.code }
        SectionTitle("Temps par tour")
        ChipRow {
            for ((value, label) in TURN_CHOICES) Chip(label, seconds == value, { seconds = value })
        }
        if (seconds > 0) Text(TURN_RULE, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodyMedium)
        SectionTitle("Mot inexistant")
        SwitchRow("Tour perdu (0 point)", STRICT_RULE + " Choix de l'hôte, valable pour tous.", strict) { strict = it }
    }
}
