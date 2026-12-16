package com.kbs.dames.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.kbs.dames.data.TournamentEntity
import com.kbs.dames.engine.Competitor
import com.kbs.dames.engine.Game
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Searcher
import com.kbs.dames.engine.Side
import com.kbs.dames.engine.Stage
import com.kbs.dames.engine.TourMatch
import com.kbs.dames.engine.Tournament
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.MatchConfig
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.Confirm
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TournamentsScreen(app: AppViewModel) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(emptyList<TournamentEntity>()) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("Coupe KBS") }
    var variant by remember { mutableStateOf(Variant.valueOf(app.settings.variant)) }
    var groups by remember { mutableStateOf(false) }
    val humans = remember { mutableStateListOf<Long>() }
    var guests by remember { mutableStateOf("") }
    val bots = remember { mutableStateListOf<Int>() }
    LaunchedEffect(Unit) { list = app.app.repository.dao.tournaments() }

    Page("Arène et tournois KBS", app::back) {
        if (!creating) {
            GoldButton("Créer un tournoi", { creating = true }, Modifier.fillMaxWidth())
            SectionTitle("Historique")
            if (list.isEmpty()) Text("Aucun tournoi pour l'instant.", color = p.muted)
            for (t in list) {
                Panel(onClick = { app.go(Screen.TournamentDetail(t.id)) }) {
                    Text(t.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (t.champion.isEmpty()) "En cours · ${dateText(t.createdAt)}" else "Champion : ${t.champion} · ${dateText(t.createdAt)}",
                        color = p.champagne,
                    )
                }
            }
            return@Page
        }
        OutlinedTextField(name, { name = it.take(30) }, label = { Text("Nom du tournoi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SectionTitle("Variante")
        VariantPicker(variant) { variant = it }
        SectionTitle("Profils")
        Choices {
            for (profile in app.profiles) {
                Chip(profile.name, profile.id in humans, { if (!humans.remove(profile.id)) humans.add(profile.id) })
            }
        }
        OutlinedTextField(
            guests, { guests = it.take(200) }, label = { Text("Autres joueurs, séparés par des virgules") },
            modifier = Modifier.fillMaxWidth(),
        )
        SectionTitle("Joueurs IA (touchez un niveau pour l'ajouter ou le retirer)")
        Choices { for (l in Level.ALL) Chip("IA ${l.number}", l.number in bots, { if (!bots.remove(l.number)) bots.add(l.number) }) }

        val players = buildList {
            var id = 0
            for (profile in app.profiles) if (profile.id in humans) add(Competitor(id++, profile.name, profile.id))
            for (guest in guests.split(",").map { it.trim() }.filter { it.isNotEmpty() }) add(Competitor(id++, guest.take(20)))
            for (level in bots.sorted()) add(Competitor(id++, "IA ${Level.of(level).label}", 0, level))
        }
        SectionTitle("Système")
        Choices {
            Chip("Élimination directe", !groups, { groups = false })
            Chip("Groupes puis élimination", groups, { groups = true })
        }
        Text(
            if (groups) "De 6 à 16 participants. Les deux premiers de chaque groupe sont qualifiés."
            else "De 2 à 16 participants. Des exemptions complètent le premier tour.",
            color = p.muted, style = MaterialTheme.typography.bodyMedium,
        )
        Text("Participants : ${players.size}")
        val valid = players.size in (if (groups) 6 else 2)..16
        GoldButton(
            "Lancer le tournoi",
            {
                val now = System.currentTimeMillis()
                val title = name.ifBlank { "Coupe KBS" }
                val t = if (groups) Tournament.withGroups(title, variant, players, now) else Tournament.knockout(title, variant, players, now)
                scope.launch {
                    val id = app.app.repository.dao.saveTournament(TournamentEntity(name = title, data = t.encode(), champion = "", createdAt = now))
                    app.go(Screen.TournamentDetail(id))
                }
                creating = false
            },
            Modifier.fillMaxWidth(), valid,
        )
        FrameButton("Annuler", { creating = false }, Modifier.fillMaxWidth())
    }
}

/** Joue une rencontre entre deux IA, avec un temps de réflexion réduit. */
private fun simulate(variant: Variant, goldLevel: Int, blackLevel: Int, seed: Long): Side? {
    val game = Game(variant)
    val searchers = arrayOf(Searcher(variant), Searcher(variant))
    var plies = 0
    while (!game.over && plies < 160) {
        val gold = game.turn == Side.GOLD
        val level = Level.of(if (gold) goldLevel else blackLevel).let { it.copy(millis = minOf(it.millis, 150L)) }
        val r = searchers[if (gold) 0 else 1].search(game.position, level, game.hashes(), seed + plies) ?: break
        game.play(r.move)
        plies++
    }
    game.result?.let { return it.winner }
    // Partie trop longue : départage au matériel (une dame compte trois pions).
    val value = Side.entries.map { game.position.count(it) + 2 * game.position.kings(it).countOneBits() }
    return when {
        value[0] > value[1] + 1 -> Side.GOLD
        value[1] > value[0] + 1 -> Side.BLACK
        else -> null
    }
}

@Composable
fun TournamentDetailScreen(app: AppViewModel, vm: GameViewModel, id: Long) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var entity by remember { mutableStateOf<TournamentEntity?>(null) }
    var tournament by remember { mutableStateOf<Tournament?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    LaunchedEffect(id, reload, app.saved) {
        entity = app.app.repository.dao.tournament(id)
        tournament = entity?.let { Tournament.decode(it.data) }
    }
    val e = entity
    val t = tournament
    Page(e?.name ?: "Tournoi", app::back) {
        if (e == null || t == null) {
            Text("Chargement…", color = p.muted)
            return@Page
        }
        Text("${t.variant.label} · ${t.competitors.size} participants", color = p.muted)
        t.champion?.let {
            Panel {
                Text("♛  Champion : ${it.name}", style = MaterialTheme.typography.headlineSmall, color = p.bright)
            }
        }
        fun label(m: TourMatch): String {
            val a = if (m.a >= 0) t.competitor(m.a).name else "à déterminer"
            val b = if (m.b >= 0) t.competitor(m.b).name else "à déterminer"
            val outcome = when {
                !m.played -> if (m.draws > 0) "  (${m.draws} nulle(s), à rejouer)" else ""
                m.winner < 0 -> "  — nulle"
                else -> "  — ${t.competitor(m.winner).name} gagne"
            }
            return "$a  contre  $b$outcome"
        }

        val next = t.nextMatch
        if (next != null && t.champion == null) {
            val gold = t.competitor(next.goldPlayer)
            val black = t.competitor(next.blackPlayer)
            Panel {
                Text("Prochaine rencontre — ${next.stage.label}", color = p.champagne, style = MaterialTheme.typography.labelLarge)
                Text("${gold.name} (or) contre ${black.name} (noir)", style = MaterialTheme.typography.titleMedium)
                if (gold.aiLevel > 0 && black.aiLevel > 0) {
                    GoldButton(
                        if (busy) "Simulation en cours…" else "Simuler la rencontre",
                        {
                            busy = true
                            scope.launch {
                                val winner = withContext(Dispatchers.Default) {
                                    simulate(t.variant, gold.aiLevel, black.aiLevel, System.currentTimeMillis())
                                }
                                t.record(next.id, when (winner) { Side.GOLD -> gold.id; Side.BLACK -> black.id; null -> -1 })
                                val champion = t.champion
                                app.app.repository.dao.saveTournament(
                                    e.copy(data = t.encode(), champion = champion?.name ?: "", championProfile = champion?.profileId ?: 0),
                                )
                                busy = false
                                reload++
                            }
                        },
                        Modifier.fillMaxWidth(), !busy,
                    )
                } else {
                    val config = MatchConfig(
                        "TOURNAMENT", t.variant,
                        maxOf(gold.aiLevel, black.aiLevel),
                        if (gold.aiLevel > 0) Side.GOLD else if (black.aiLevel > 0) Side.BLACK else null,
                        gold.name, black.name, gold.profileId, black.profileId, app.settings.minutes, id, next.id,
                        app.settings.moveSeconds,
                    )
                    val pending = app.saved.firstOrNull { it.slot == config.slot }
                    GoldButton(
                        if (pending != null) "Reprendre la rencontre" else "Jouer la rencontre",
                        {
                            if (pending == null || !vm.resume(pending)) vm.start(config)
                            app.go(Screen.Play)
                        },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        for ((index, _) in t.groups.withIndex()) {
            SectionTitle("Groupe ${'A' + index}")
            Panel {
                t.standings(index).forEachIndexed { rank, s ->
                    Text("${rank + 1}. ${t.competitor(s.id).name} — ${s.points} pts (${s.wins} V, ${s.draws} N sur ${s.played})")
                }
            }
            for (m in t.matches.filter { it.stage == Stage.GROUP && it.slot == index }) {
                Text(label(m), style = MaterialTheme.typography.bodyMedium, color = if (m.played) p.muted else p.text)
            }
        }
        for (stage in Stage.entries.filter { it != Stage.GROUP }) {
            val round = t.matches.filter { it.stage == stage }.sortedBy { it.slot }
            if (round.isEmpty()) continue
            SectionTitle(stage.label)
            for (m in round) Panel { Text(label(m)) }
        }
        SectionTitle("Départage")
        Text(
            "Groupe : points (victoire 2, nulle 1), victoires, confrontation directe, Sonneborn-Berger, puis tirage.\n" +
                "Élimination : une nulle se rejoue couleurs inversées ; à la troisième nulle, le camp qui ne commençait pas est qualifié.",
            color = p.muted, style = MaterialTheme.typography.bodyMedium,
        )
        FrameButton("Supprimer le tournoi", { delete = true }, Modifier.fillMaxWidth())
    }
    if (delete) {
        Confirm("Supprimer ce tournoi ?", "Son tableau sera perdu.", "Supprimer", {
            delete = false
            scope.launch {
                app.app.repository.dao.deleteTournament(id)
                for (saved in app.app.repository.dao.savedGames().filter { it.slot.startsWith("TOUR-$id-") }) {
                    app.app.repository.dao.deleteSaved(saved.slot)
                }
                app.back()
            }
        }, { delete = false })
    }
}
