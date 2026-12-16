package com.kbs.words.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.kbs.words.data.TournamentEntity
import com.kbs.words.engine.Ai
import com.kbs.words.engine.AiDecision
import com.kbs.words.engine.AiLevel
import com.kbs.words.engine.Competitor
import com.kbs.words.engine.Game
import com.kbs.words.engine.Language
import com.kbs.words.engine.Lexicon
import com.kbs.words.engine.PlayerState
import com.kbs.words.engine.Stage
import com.kbs.words.engine.TourMatch
import com.kbs.words.engine.Tournament
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.game.MatchSetup
import com.kbs.words.ui.theme.LocalPalette
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TournamentsScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val dao = app.app.repository.dao
    var list by remember { mutableStateOf(emptyList<TournamentEntity>()) }
    var reload by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TournamentEntity?>(null) }

    var name by remember { mutableStateOf("Championnat KBS") }
    var language by remember { mutableStateOf(Language.of(app.settings.language)) }
    var grouped by remember { mutableStateOf(false) }
    var aiLevel by remember { mutableIntStateOf(app.settings.aiLevel) }
    var guest by remember { mutableStateOf("") }
    val entrants = remember { mutableStateListOf<Competitor>() }

    LaunchedEffect(reload) { list = dao.tournaments() }

    Page("Championnat KBS", { if (creating) creating = false else app.back() }) {
        if (!creating) {
            GoldButton("Nouveau championnat", { entrants.clear(); creating = true }, Modifier.fillMaxWidth())
            if (list.isEmpty()) Panel { Text("Aucun championnat. Créez-en un avec vos proches et l'IA.") }
            for (t in list) {
                Panel(onClick = { app.go(Screen.TournamentDetail(t.id)) }) {
                    Text(t.name, color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    Text(if (t.champion.isEmpty()) "En cours" else "Champion : ${t.champion}", color = palette.muted)
                    FrameButton("Supprimer", { deleting = t })
                }
            }
        } else {
            OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Nom") }, singleLine = true)
            SectionTitle("Langue")
            LanguageChips(language) { language = it }
            SectionTitle("Format")
            ChipRow {
                Chip("Élimination directe", !grouped, { grouped = false })
                Chip("Groupes puis finale", grouped, { grouped = true })
            }
            Panel {
                Text(
                    if (grouped) {
                        "De 6 à 16 participants. Les deux premiers de chaque groupe se qualifient. Départage : points " +
                            "(victoire 2, nul 1), écart de score, total marqué, confrontation directe, puis ordre du tirage."
                    } else {
                        "De 2 à 16 participants, tirage au sort, exemptions si nécessaire. Un nul se rejoue."
                    },
                )
            }
            SectionTitle("Participants (${entrants.size})")
            ChipRow {
                for (p in app.profiles) {
                    val inside = entrants.any { it.profileId == p.id }
                    Chip(p.name, inside, {
                        if (inside) {
                            entrants.removeAll { it.profileId == p.id }
                        } else if (entrants.size < 16) {
                            entrants.add(Competitor(0, p.name, p.id))
                        }
                    })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(guest, { guest = it.take(20) }, Modifier.weight(1f), label = { Text("Invité") }, singleLine = true)
                FrameButton("Ajouter", {
                    entrants.add(Competitor(0, guest.trim()))
                    guest = ""
                }, enabled = guest.isNotBlank() && entrants.size < 16 && entrants.none { it.name.equals(guest.trim(), true) })
            }
            SectionTitle("Ajouter une IA")
            LevelChips(aiLevel) { aiLevel = it }
            FrameButton("Ajouter l'IA ${AiLevel.of(aiLevel).title}", {
                val same = entrants.count { it.aiLevel == aiLevel }
                val label = "IA ${AiLevel.of(aiLevel).title}" + if (same > 0) " ${same + 1}" else ""
                entrants.add(Competitor(0, label, aiLevel = aiLevel))
            }, Modifier.fillMaxWidth(), entrants.size < 16)
            for ((i, e) in entrants.withIndex()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Panel(Modifier.weight(1f)) { Text(e.name) }
                    FrameButton("✕", { entrants.removeAt(i) })
                }
            }
            val enough = entrants.size >= if (grouped) 6 else 2
            GoldButton("Tirer au sort et commencer", {
                val players = entrants.mapIndexed { i, e -> e.copy(id = i) }
                val title = name.trim().ifEmpty { "Championnat KBS" }
                val seed = Random.nextLong()
                val tournament = if (grouped) {
                    Tournament.withGroups(title, language, players, seed)
                } else {
                    Tournament.knockout(title, language, players, seed)
                }
                scope.launch {
                    val id = dao.saveTournament(
                        TournamentEntity(name = title, data = tournament.encode(), champion = "", createdAt = System.currentTimeMillis()),
                    )
                    creating = false
                    reload++
                    app.go(Screen.TournamentDetail(id))
                }
            }, Modifier.fillMaxWidth(), enough)
        }
    }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${t.name} » ?") },
            text = { Text("Le tableau et ses résultats seront effacés définitivement.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        dao.deleteTournament(t.id)
                        dao.deleteSaved("TOURNAMENT-${t.id}")
                        reload++
                        app.refresh()
                    }
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}

/** Match entre deux ordinateurs, joué sans les recherches longues pour rester rapide. */
private fun simulate(language: Language, lexicon: Lexicon, a: Competitor, b: Competitor): Pair<Int, Int> {
    val game = Game.create(language, listOf(PlayerState(a.name, a.aiLevel), PlayerState(b.name, b.aiLevel)), Random.nextLong())
    val ai = Ai(lexicon, language)
    var turns = 0
    while (!game.isOver && turns < 200) {
        val level = AiLevel.of(game.currentPlayer.aiLevel).copy(candidates = 0, samples = 0, endgameDepth = 0, timeBudgetMs = 0)
        when (val decision = ai.decide(game.viewFor(game.current), level)) {
            is AiDecision.Play -> if (!game.play(decision.move.placements(), lexicon).ok) game.pass()
            is AiDecision.Exchange -> if (!game.exchange(decision.tiles)) game.pass()
            AiDecision.Pass -> game.pass()
        }
        turns++
    }
    return game.players[0].score to game.players[1].score
}

@Composable
fun TournamentDetailScreen(app: AppViewModel, game: GameViewModel, id: Long) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val dao = app.app.repository.dao
    var entity by remember { mutableStateOf<TournamentEntity?>(null) }
    var tournament by remember { mutableStateOf<Tournament?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(id, reload) {
        app.refresh()
        entity = dao.tournament(id)
        tournament = entity?.let { Tournament.decode(it.data) }
    }

    Page(tournament?.name ?: "Championnat", { app.back() }) {
        val t = tournament ?: return@Page
        val champion = t.champion
        if (champion != null) {
            Panel {
                Text("♛ Champion", color = palette.muted)
                Text(champion.name, color = palette.bright, style = MaterialTheme.typography.displaySmall)
            }
        }
        val next = t.nextMatch
        if (next != null) {
            val a = t.competitor(next.a)
            val b = t.competitor(next.b)
            val saved = app.saved.firstOrNull { it.slot == "TOURNAMENT-$id" }
            Panel {
                Text("Prochain match · ${next.stage.label}", color = palette.muted)
                Text("${a.name} contre ${b.name}", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                if (a.aiLevel > 0 && b.aiLevel > 0) {
                    GoldButton("Simuler le match", {
                        busy = true
                        scope.launch {
                            val lexicon = app.app.lexicons.get(t.language)
                            val (scoreA, scoreB) = withContext(Dispatchers.Default) { simulate(t.language, lexicon, a, b) }
                            if (t.record(next.id, scoreA, scoreB)) {
                                notice = "${a.name} $scoreA – $scoreB ${b.name}"
                                entity?.let {
                                    dao.saveTournament(it.copy(data = t.encode(), champion = t.champion?.name ?: ""))
                                }
                            } else {
                                notice = "Égalité : relancez le match."
                            }
                            busy = false
                            reload++
                        }
                    }, Modifier.fillMaxWidth(), !busy)
                    Text("Simulation rapide : l'IA joue sans ses recherches approfondies.", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                } else {
                    if (saved != null) {
                        GoldButton("Reprendre le match", {
                            game.resume(saved) { app.home() }
                            app.go(Screen.Play)
                        }, Modifier.fillMaxWidth())
                    } else {
                        GoldButton("Jouer le match", {
                            game.start(
                                MatchSetup(
                                    "TOURNAMENT",
                                    t.language,
                                    listOf(PlayerState(a.name, a.aiLevel, a.profileId), PlayerState(b.name, b.aiLevel, b.profileId)),
                                    app.settings.turnSeconds,
                                    tournamentId = id,
                                    matchId = next.id,
                                ),
                            )
                            app.go(Screen.Play)
                        }, Modifier.fillMaxWidth())
                    }
                }
                if (busy) CircularProgressIndicator(color = palette.primary)
            }
        }
        if (notice.isNotEmpty()) Text(notice, color = palette.bright)

        for ((index, _) in t.groups.withIndex()) {
            SectionTitle("Groupe ${'A' + index}")
            Panel {
                Text("Joueur · J · V · N · Pts · Écart", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                for ((rank, s) in t.standings(index).withIndex()) {
                    Text(
                        "${rank + 1}. ${t.competitor(s.id).name} · ${s.played} · ${s.wins} · ${s.draws} · ${s.points} · ${if (s.spread > 0) "+" else ""}${s.spread}",
                        color = if (rank < 2) palette.champagne else palette.text,
                    )
                }
            }
        }

        for (stage in Stage.entries) {
            val matches: List<TourMatch> = t.matches.filter { it.stage == stage }
            if (matches.isEmpty()) continue
            SectionTitle(stage.label)
            Panel {
                for (m in matches) {
                    val a = if (m.a >= 0) t.competitor(m.a).name else "à déterminer"
                    val b = if (m.b >= 0) t.competitor(m.b).name else "à déterminer"
                    Text(if (m.played) "$a  ${m.scoreA} – ${m.scoreB}  $b" else "$a — $b")
                }
            }
        }
    }
}
