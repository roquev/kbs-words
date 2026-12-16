package com.kbs.dames.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kbs.dames.data.Backup
import com.kbs.dames.data.ProfileEntity
import com.kbs.dames.engine.Level
import com.kbs.dames.engine.Progress
import com.kbs.dames.engine.Record
import com.kbs.dames.engine.Trophy
import com.kbs.dames.engine.Variant
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.components.Chip
import com.kbs.dames.ui.components.Choices
import com.kbs.dames.ui.components.Confirm
import com.kbs.dames.ui.components.FrameButton
import com.kbs.dames.ui.components.GoldButton
import com.kbs.dames.ui.components.Page
import com.kbs.dames.ui.components.Panel
import com.kbs.dames.ui.components.SectionTitle
import com.kbs.dames.ui.theme.LocalPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun line(r: Record) = "${r.played} partie(s) · ${r.wins} V · ${r.draws} N · ${r.losses} D · ${r.winRate} %"

@Composable
fun ProfileScreen(app: AppViewModel) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val profile = app.profile ?: return
    var name by remember(profile.id, profile.name) { mutableStateOf(profile.name) }
    var newName by remember { mutableStateOf("") }
    var delete by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<String?>(null) }

    fun save(changed: ProfileEntity) {
        scope.launch {
            app.app.repository.dao.saveProfile(changed)
            app.refresh()
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = runCatching {
                    val text = Backup.export(app.app.database)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                    }
                }.isSuccess
                message = if (ok) "Sauvegarde enregistrée." else "La sauvegarde a échoué."
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                pending = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    }
                }.getOrNull()
                if (pending == null) message = "Fichier illisible."
            }
        }
    }

    Page("Profil et statistiques", app::back) {
        Choices { for (other in app.profiles) Chip(other.name, other.id == profile.id, { app.update { it.copy(activeProfile = other.id) } }) }
        Panel {
            Text("${avatarSymbol(profile.avatar)}  ${profile.name}", style = MaterialTheme.typography.headlineSmall, color = p.champagne)
            val next = Progress.nextRankAt(app.experience)
            Text("Rang : ${Progress.rank(app.experience)} · ${app.experience} points" + if (next != null) " (suivant à $next)" else "")
            OutlinedTextField(name, { name = it.take(20) }, label = { Text("Pseudonyme") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (name.isNotBlank() && name != profile.name) FrameButton("Enregistrer le nom", { save(profile.copy(name = name.trim())) })
            Text("Avatar", color = p.muted)
            Choices { for (i in 0 until AVATAR_COUNT) Chip(avatarSymbol(i), i == profile.avatar, { save(profile.copy(avatar = i)) }) }
            Text("Camp préféré", color = p.muted)
            Choices {
                Chip("Or", profile.side == "GOLD", { save(profile.copy(side = "GOLD")) })
                Chip("Noir", profile.side == "BLACK", { save(profile.copy(side = "BLACK")) })
            }
            Text("Variante favorite", color = p.muted)
            Choices {
                for (v in Variant.entries) {
                    Chip(v.label, profile.variant == v.name, {
                        save(profile.copy(variant = v.name))
                        app.update { it.copy(variant = v.name) }
                    })
                }
            }
        }

        SectionTitle("Statistiques")
        val s = app.stats
        if (s.total.played == 0) {
            Text("Elles apparaîtront après votre première partie terminée.", color = p.muted)
        } else {
            Panel {
                Text(line(s.total))
                Text("Série en cours : ${s.currentStreak} · meilleure série : ${s.bestStreak}")
                Text("Durée moyenne : ${durationText(s.averageDurationMs)}")
                Text("Plus grande prise : ${s.bestCapture} · dames obtenues : ${s.promotions}")
            }
            Panel {
                Text("Par variante", color = p.champagne)
                for ((variant, r) in s.byVariant) Text("${variant.label} : ${line(r)}", style = MaterialTheme.typography.bodyMedium)
            }
            if (s.byLevel.isNotEmpty()) {
                Panel {
                    Text("Contre l'IA", color = p.champagne)
                    for ((level, r) in s.byLevel.toSortedMap()) Text("Niveau $level (${Level.of(level).label}) : ${line(r)}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text("Académie : ${app.lessonsDone.size} leçon(s) · Défis réussis : ${app.solved.size}", color = p.muted)

        SectionTitle("Profils")
        OutlinedTextField(newName, { newName = it.take(20) }, label = { Text("Nouveau profil") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        FrameButton("Ajouter ce profil", {
            val value = newName.trim()
            newName = ""
            scope.launch {
                val id = app.app.repository.dao.saveProfile(ProfileEntity(name = value, createdAt = System.currentTimeMillis()))
                app.update { it.copy(activeProfile = id) }
                app.refresh()
            }
        }, Modifier.fillMaxWidth(), newName.isNotBlank())
        if (app.profiles.size > 1) FrameButton("Supprimer « ${profile.name} »", { delete = true }, Modifier.fillMaxWidth())

        SectionTitle("Sauvegarde")
        Text("Un fichier que vous choisissez, pour garder ou transférer vos données sans Internet.", color = p.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameButton("Exporter", { exporter.launch("kbs-dames-sauvegarde.json") }, Modifier.weight(1f))
            FrameButton("Restaurer", { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }, Modifier.weight(1f))
        }
        if (message.isNotEmpty()) Text(message, color = p.bright)
    }
    if (delete) {
        Confirm("Supprimer ce profil ?", "Ses trophées et sa progression seront effacés.", "Supprimer", {
            delete = false
            scope.launch {
                app.app.repository.deleteProfile(profile.id)
                app.update { it.copy(activeProfile = 0) }
                app.refresh()
            }
        }, { delete = false })
    }
    pending?.let { text ->
        Confirm("Restaurer cette sauvegarde ?", "Toutes les données actuelles seront remplacées.", "Restaurer", {
            pending = null
            scope.launch {
                val ok = runCatching { Backup.restore(app.app.database, text) }.getOrDefault(false)
                message = if (ok) "Données restaurées." else "Fichier refusé : ce n'est pas une sauvegarde valide."
                app.refresh()
            }
        }, { pending = null })
    }
}

/** Médaille originale dessinée pour chaque trophée : autant de branches que son rang. */
@Composable
private fun Medal(trophy: Trophy, unlocked: Boolean) {
    val p = LocalPalette.current
    Canvas(Modifier.size(56.dp)) {
        val gold = if (unlocked) p.bright else p.muted.copy(alpha = 0.45f)
        val dark = if (unlocked) Color(0xFF2A1D04) else p.background
        val r = size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(gold, gold.copy(alpha = 0.55f)), center - Offset(r * 0.3f, r * 0.3f), r * 1.6f), r * 0.96f)
        drawCircle(dark, r * 0.76f)
        drawCircle(gold, r * 0.76f, style = Stroke(r * 0.06f))
        val points = 3 + trophy.ordinal % 6
        val star = Path()
        for (i in 0 until points * 2) {
            val radius = r * if (i % 2 == 0) 0.62f else 0.28f
            val angle = -PI / 2 + i * PI / points
            val at = center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat())
            if (i == 0) star.moveTo(at.x, at.y) else star.lineTo(at.x, at.y)
        }
        star.close()
        drawPath(star, gold)
        repeat(1 + trophy.ordinal / 6) { drawCircle(dark, r * (0.14f - it * 0.07f), style = Stroke(r * 0.05f)) }
    }
}

@Composable
fun PantheonScreen(app: AppViewModel) {
    val p = LocalPalette.current
    var ranking by remember { mutableStateOf(emptyList<Pair<ProfileEntity, Int>>()) }
    LaunchedEffect(app.profiles) {
        ranking = app.profiles.map {
            it to Progress.experience(app.app.repository.summaries(it.id), app.app.repository.solved(it.id, "CHALLENGE").size)
        }.sortedByDescending { it.second }
    }
    Page("Panthéon des champions", app::back) {
        SectionTitle("Trophées de ${app.profile?.name ?: ""} — ${app.trophies.size}/${Trophy.entries.size}")
        for (t in Trophy.entries) {
            val date = app.trophies[t]
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Medal(t, date != null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(t.title, style = MaterialTheme.typography.titleMedium, color = if (date != null) p.champagne else p.muted)
                        Text(t.condition, style = MaterialTheme.typography.bodyMedium)
                        Text(if (date != null) "Obtenu le ${dateText(date)}" else "À conquérir", color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        SectionTitle("Classement sur cet appareil")
        ranking.forEachIndexed { i, (profile, points) ->
            Panel { Text("${i + 1}. ${avatarSymbol(profile.avatar)} ${profile.name} — ${Progress.rank(points)} · $points points") }
        }
        Text("Classement local uniquement : aucune donnée ne quitte le téléphone.", color = p.muted)
    }
}
