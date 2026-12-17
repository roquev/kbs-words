package com.kbs.dames.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kbs.dames.engine.Piece
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.HostSetup
import com.kbs.dames.ui.LinkPhase
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.theme.LocalPalette

/** Android 12 et plus demandent l'autorisation « Appareils à proximité ». */
private fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

/** Téléphones et tablettes déjà associés ; à défaut, tous les appareils associés. */
@SuppressLint("MissingPermission")
private fun paired(adapter: BluetoothAdapter): List<Pair<String, BluetoothDevice>> {
    val all = adapter.bondedDevices.orEmpty()
    val phones = all.filter {
        val major = it.bluetoothClass?.majorDeviceClass
        major == null || major == BluetoothClass.Device.Major.PHONE ||
            major == BluetoothClass.Device.Major.COMPUTER || major == BluetoothClass.Device.Major.UNCATEGORIZED
    }
    return (phones.ifEmpty { all }).map { (it.name ?: it.address) to it }.sortedBy { it.first.lowercase() }
}

@SuppressLint("MissingPermission")
@Composable
fun BluetoothScreen(app: AppViewModel, vm: GameViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val bluetooth = vm.bluetooth
    val profile = app.profile ?: return
    val adapter = remember { context.getSystemService(BluetoothManager::class.java)?.adapter }

    // Relit l'état du Bluetooth au retour des réglages ou d'une demande d'autorisation.
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            // Quitter cet écran annule une attente qui n'a pas abouti.
            if (bluetooth.phase == LinkPhase.WAITING || bluetooth.phase == LinkPhase.CONNECTING) bluetooth.quit()
        }
    }
    var refused by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        refresh++
    }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) refresh++
    }

    LaunchedEffect(bluetooth.openBoard) {
        if (bluetooth.openBoard) {
            bluetooth.boardShown()
            app.replace(Screen.Play)
        }
    }

    var hosting by rememberSaveable { mutableStateOf(true) }
    var variant by rememberSaveable { mutableStateOf(app.settings.variant) }
    var side by rememberSaveable { mutableStateOf(profile.side) }
    var minutes by rememberSaveable { mutableStateOf(app.settings.minutes) }
    var moveSeconds by rememberSaveable { mutableStateOf(app.settings.moveSeconds) }

    Page("Jouer par Bluetooth", app::back) {
        Panel {
            Text("Deux téléphones avec KBS DAMES, sans Internet.", color = p.champagne)
            Text("1. Associez les deux téléphones dans les réglages Bluetooth (une seule fois).")
            Text("2. L'un touche « Créer la partie », puis l'autre « Rejoindre ».")
        }
        FrameButton(
            "Réglages Bluetooth du téléphone",
            { runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) } },
            Modifier.fillMaxWidth(),
        )

        // La lecture de refresh fait réévaluer l'autorisation et l'état du Bluetooth.
        val granted = remember(refresh) { allowed(context) }
        val enabled = remember(refresh, granted) { granted && adapter?.isEnabled == true }
        when {
            bluetooth.phase == LinkPhase.CONNECTED || bluetooth.phase == LinkPhase.LOST -> {
                Text("Une partie avec ${bluetooth.opponent} est en cours.", color = p.champagne)
                GoldButton("Revenir à la partie", { app.replace(Screen.Play) }, Modifier.fillMaxWidth())
                FrameButton("Quitter cette partie", { bluetooth.quit() }, Modifier.fillMaxWidth())
            }
            adapter == null -> Text("Ce téléphone n'a pas le Bluetooth.", color = p.bright)
            !granted -> {
                Text("KBS DAMES a besoin de l'autorisation « Appareils à proximité » pour joindre l'autre téléphone. Votre position n'est pas utilisée.")
                GoldButton("Autoriser le Bluetooth", { permission.launch(Manifest.permission.BLUETOOTH_CONNECT) }, Modifier.fillMaxWidth())
                if (refused) Text("Autorisation refusée : accordez-la dans les réglages de l'application.", color = p.bright)
            }
            !enabled -> {
                Text("Le Bluetooth est désactivé.", color = p.bright)
                GoldButton(
                    "Activer le Bluetooth",
                    { runCatching { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } },
                    Modifier.fillMaxWidth(),
                )
            }
            bluetooth.phase == LinkPhase.WAITING -> {
                Text("En attente de l'adversaire…", style = MaterialTheme.typography.titleLarge, color = p.champagne)
                Text("Sur son téléphone : « Jouer par Bluetooth », puis « Rejoindre », puis le nom de votre téléphone.")
                FrameButton("Annuler", { bluetooth.quit() }, Modifier.fillMaxWidth())
            }
            bluetooth.phase == LinkPhase.CONNECTING -> {
                Text("Connexion en cours…", style = MaterialTheme.typography.titleLarge, color = p.champagne)
                FrameButton("Annuler", { bluetooth.quit() }, Modifier.fillMaxWidth())
            }
            else -> {
                Choices {
                    Chip("Créer la partie", hosting, { hosting = true })
                    Chip("Rejoindre", !hosting, { hosting = false })
                }
                if (hosting) {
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
                    GoldButton(
                        "Créer la partie",
                        {
                            bluetooth.host(
                                adapter, HostSetup(Variant.valueOf(variant), Side.valueOf(side), minutes, moveSeconds),
                                profile.name, profile.id,
                            )
                        },
                        Modifier.fillMaxWidth(),
                    )
                } else {
                    SectionTitle("Téléphone de l'adversaire")
                    val devices = remember(refresh) { runCatching { paired(adapter) }.getOrDefault(emptyList()) }
                    if (devices.isEmpty()) {
                        Text("Aucun appareil associé. Touchez « Réglages Bluetooth du téléphone » ci-dessus.", color = p.muted)
                    }
                    for ((name, device) in devices) {
                        Panel(onClick = { bluetooth.join(device, profile.name, profile.id) }) {
                            Text("Rejoindre $name", color = p.champagne, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
        if (bluetooth.notice.isNotEmpty()) Text(bluetooth.notice, color = p.bright)
    }
}
