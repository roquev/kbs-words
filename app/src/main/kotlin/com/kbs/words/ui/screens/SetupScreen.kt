package com.kbs.words.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kbs.words.data.ProfileEntity
import com.kbs.words.engine.AiLevel
import com.kbs.words.engine.Language
import com.kbs.words.engine.PlayerState
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.components.SwitchRow
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.game.MatchSetup
import com.kbs.words.ui.game.SPECTATE_MODE
import com.kbs.words.ui.theme.LocalPalette

@Composable
fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
fun LanguageChips(selected: Language, onSelect: (Language) -> Unit) {
    ChipRow {
        for (l in Language.entries) Chip(l.displayName, l == selected, { onSelect(l) })
    }
}

@Composable
fun LevelChips(level: Int, from: Int = 1, onSelect: (Int) -> Unit) {
    val palette = LocalPalette.current
    ChipRow {
        for (a in AiLevel.ALL.filter { it.number >= from }) Chip("${a.number}. ${a.title}", a.number == level, { onSelect(a.number) })
    }
    Text(AiLevel.of(level).description, color = palette.muted, style = MaterialTheme.typography.bodyMedium)
}

val TURN_CHOICES = listOf(
    0 to "Sans chrono", 2 to "2 s", 3 to "3 s", 5 to "5 s", 10 to "10 s", 20 to "20 s", 30 to "30 s",
    60 to "1 min", 120 to "2 min", 180 to "3 min", 300 to "5 min",
)

/** Ce qui se passe quand le temps par tour s'écoule : jamais une défaite. */
const val STRICT_RULE = "Un mot qui n'existe pas n'est plus simplement refusé : la main passe à l'adversaire et le joueur marque 0 point."
const val TURN_RULE = "Quand le temps par tour s'écoule, le tour est passé et la main va à l'adversaire : la partie continue."

/** Participant en préparation : profil, invité (nom libre) ou ordinateur. */
data class Seat(val profileId: Long = 0, val name: String = "", val aiLevel: Int = 0)

@Composable
fun SeatEditor(title: String, seat: Seat, profiles: List<ProfileEntity>, allowAi: Boolean, onChange: (Seat) -> Unit) {
    Panel {
        Text(title, style = MaterialTheme.typography.titleMedium, color = LocalPalette.current.champagne)
        ChipRow {
            for (p in profiles) {
                Chip(p.name, seat.aiLevel == 0 && seat.profileId == p.id, { onChange(Seat(profileId = p.id, name = p.name)) })
            }
            Chip("Invité", seat.aiLevel == 0 && seat.profileId == 0L, { onChange(Seat()) })
            if (allowAi) Chip("Ordinateur", seat.aiLevel > 0, { onChange(Seat(aiLevel = 4)) })
        }
        if (seat.aiLevel > 0) {
            LevelChips(seat.aiLevel) { onChange(seat.copy(aiLevel = it)) }
        } else if (seat.profileId == 0L) {
            OutlinedTextField(
                value = seat.name,
                onValueChange = { onChange(seat.copy(name = it.take(20))) },
                label = { Text("Nom de l'invité") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

fun Seat.player(index: Int): PlayerState = when {
    aiLevel > 0 -> PlayerState("IA ${AiLevel.of(aiLevel).title}", aiLevel)
    name.isBlank() -> PlayerState("Joueur ${index + 1}", profileId = profileId)
    else -> PlayerState(name.trim(), profileId = profileId)
}

@Composable
fun SetupScreen(app: AppViewModel, vm: GameViewModel, mode: String) {
    var language by remember { mutableStateOf(Language.of(app.settings.language)) }
    var level by remember { mutableIntStateOf(app.settings.aiLevel) }
    var seconds by remember { mutableIntStateOf(if (mode == "TRAINING" || mode == SPECTATE_MODE) 0 else app.settings.turnSeconds) }
    var strict by remember { mutableStateOf(app.settings.strictWords) }
    // Deux ordinateurs à regarder : Grand Maître par défaut, jamais en dessous du niveau Maître.
    var masters by remember { mutableIntStateOf(9) }
    val active = app.profile
    val seats = remember {
        mutableStateListOf(
            Seat(profileId = active?.id ?: 0, name = active?.name ?: ""),
            Seat(),
        )
    }
    val title = when (mode) {
        "SOLO" -> "Solo contre l'IA"
        "DUEL" -> "Duel sur cet appareil"
        "MULTI" -> "Multijoueur local"
        SPECTATE_MODE -> "Deux Grands Maîtres"
        else -> "Entraînement au plateau"
    }

    Page(title, { app.back() }) {
        SectionTitle("Langue du jeu")
        LanguageChips(language) { language = it }

        if (mode == "SOLO") {
            SectionTitle("Niveau de l'IA")
            LevelChips(level) { level = it }
        }
        if (mode == SPECTATE_MODE) {
            Panel {
                Text(
                    "Deux ordinateurs jouent l'un contre l'autre : vous regardez et vous apprenez. Vous voyez le chevalet de celui qui va jouer, " +
                        "vous pouvez mettre la partie en pause, régler l'allure et demander pourquoi un coup a été choisi. " +
                        "Cette partie ne compte pas dans vos statistiques.",
                )
            }
            SectionTitle("Niveau des deux ordinateurs")
            LevelChips(masters, from = 8) { masters = it }
        }
        if (mode == "DUEL" || mode == "MULTI") {
            if (mode == "MULTI") {
                Panel {
                    Text("De 2 à 4 joueurs sur le même appareil, à tour de rôle. Pour jouer sur 2 à 4 téléphones, choisissez « Jouer par Bluetooth » à l'accueil (le Wi-Fi n'est pas inclus).")
                }
                SectionTitle("Nombre de joueurs")
                ChipRow {
                    for (n in 2..4) {
                        Chip("$n joueurs", seats.size == n, {
                            while (seats.size < n) seats.add(Seat())
                            while (seats.size > n) seats.removeAt(seats.lastIndex)
                        })
                    }
                }
            }
            for ((i, seat) in seats.withIndex()) {
                SeatEditor("Joueur ${i + 1}", seat, app.profiles, mode == "MULTI") { seats[i] = it }
            }
        }
        if (mode == "TRAINING") {
            Panel { Text("Jouez seul, sans adversaire : essayez des placements, demandez des indices au Génie KBS et analysez vos coups.") }
        }

        if (mode != "TRAINING" && mode != SPECTATE_MODE) {
            SectionTitle("Temps par tour")
            ChipRow {
                for ((value, label) in TURN_CHOICES) Chip(label, seconds == value, { seconds = value })
            }
            if (seconds > 0) Text(TURN_RULE, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodyMedium)
            SectionTitle("Mot inexistant")
            SwitchRow("Tour perdu (0 point)", STRICT_RULE, strict) { strict = it }
        }

        GoldButton(
            "Commencer",
            {
                val players = when (mode) {
                    "SOLO" -> listOf(
                        PlayerState(active?.name ?: "Joueur", profileId = active?.id ?: 0),
                        PlayerState("IA ${AiLevel.of(level).title}", level),
                    )
                    "TRAINING" -> listOf(PlayerState(active?.name ?: "Joueur", profileId = active?.id ?: 0))
                    SPECTATE_MODE -> listOf(
                        PlayerState("${AiLevel.of(masters).title} A", masters),
                        PlayerState("${AiLevel.of(masters).title} B", masters),
                    )
                    else -> seats.mapIndexed { i, s -> s.player(i) }
                }
                val strictNow = strict && mode != "TRAINING" && mode != SPECTATE_MODE
                if (mode == SPECTATE_MODE) app.update { it.copy(language = language.code) } else app.update { it.copy(language = language.code, aiLevel = level, strictWords = strict) }
                vm.start(MatchSetup(mode, language, players, seconds, strictWords = strictNow))
                app.replace(Screen.Play)
            },
            Modifier.fillMaxWidth(),
            enabled = mode != "DUEL" && mode != "MULTI" || seats.any { it.aiLevel == 0 } &&
                seats.filter { it.profileId != 0L && it.aiLevel == 0 }.map { it.profileId }.let { it.size == it.distinct().size },
        )
    }
}
