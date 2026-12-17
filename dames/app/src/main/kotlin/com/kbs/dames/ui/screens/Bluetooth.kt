package com.kbs.dames.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kbs.dames.data.BluetoothPort
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.HostOptions
import com.kbs.dames.ui.LinkController
import com.kbs.dames.ui.LinkState
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.theme.LocalPalette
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
    // Une nouvelle partie vient de s'ouvrir : on passe au damier.
    val seen = remember { link.started }
    LaunchedEffect(link.started) {
        if (link.started != seen) app.replace(Screen.Play)
    }
    // En quittant l'écran sans partie, on cesse d'attendre.
    DisposableEffect(Unit) {
        onDispose { if (link.match == null) link.quit() }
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
                Text("Pour relier deux téléphones, autorisez le Bluetooth (« Appareils à proximité »). Le jeu ne cherche pas votre position.")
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
            else -> Waiting(link) { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        }
    }
}

@Composable
private fun Waiting(link: LinkController, settings: () -> Unit) {
    val p = LocalPalette.current
    Panel {
        when (link.state) {
            LinkState.WAITING -> {
                Text("En attente de votre adversaire…", style = MaterialTheme.typography.titleLarge, color = p.champagne)
                val name = link.port.myName.ifEmpty { "ce téléphone" }
                Text("Sur l'autre téléphone : Jouer par Bluetooth → Rejoindre, puis touchez « $name ».")
                Text("Les deux téléphones doivent d'abord être associés.", color = p.muted)
                FrameButton("Réglages Bluetooth", settings, Modifier.fillMaxWidth())
            }
            LinkState.CONNECTING -> Text("Connexion à « ${link.peerName} »…", style = MaterialTheme.typography.titleLarge, color = p.champagne)
            else -> Text("Connecté. La partie arrive…", style = MaterialTheme.typography.titleLarge, color = p.champagne)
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
    var variant by rememberSaveable { mutableStateOf(app.settings.variant) }
    var side by rememberSaveable { mutableStateOf(profile.side) }
    var minutes by rememberSaveable { mutableStateOf(app.settings.minutes) }
    var moveSeconds by rememberSaveable { mutableStateOf(app.settings.moveSeconds) }
    val shownName = name.trim().ifEmpty { profile.name }

    if (link.error.isNotEmpty()) Panel { Text(link.error, color = p.bright) }

    Panel {
        Text("La première fois, associez les deux téléphones dans les réglages Bluetooth.")
        FrameButton("Ouvrir les réglages Bluetooth", settings, Modifier.fillMaxWidth())
    }
    Text("Ensuite, l'un crée la partie et l'autre la rejoint.", color = p.muted)
    Choices {
        Chip("Créer une partie", !join, { join = false })
        Chip("Rejoindre", join, { join = true })
    }
    OutlinedTextField(
        name, { name = it.take(20) }, label = { Text("Votre nom") }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
    )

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
                app.update { it.copy(variant = variant, minutes = minutes, moveSeconds = moveSeconds) }
                link.host(shownName, profile.id, HostOptions(Variant.valueOf(variant), Side.valueOf(side), minutes, moveSeconds))
            },
            Modifier.fillMaxWidth(),
        )
        SectionTitle("Variante")
        VariantPicker(Variant.valueOf(variant)) { variant = it.name }
        SectionTitle("Votre couleur")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PieceIcon(Piece.GOLD_MAN)
            Chip("Or", side == "GOLD", { side = "GOLD" })
            PieceIcon(Piece.BLACK_MAN)
            Chip("Noir", side == "BLACK", { side = "BLACK" })
        }
        SectionTitle("Pendule")
        ClockPicker(minutes, moveSeconds) { m, s ->
            minutes = m
            moveSeconds = s
        }
    }
}
