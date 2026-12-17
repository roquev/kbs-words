package com.kbs.words.ui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kbs.words.data.DictionaryEntry
import com.kbs.words.data.SearchEntity
import com.kbs.words.engine.Anagram
import com.kbs.words.engine.BLANK
import com.kbs.words.engine.FoundWord
import com.kbs.words.engine.Language
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Lookup(
    val key: String,
    val valid: Boolean,
    val points: Int,
    val entries: List<DictionaryEntry>,
    val favorite: Boolean,
)

@Composable
fun DictionaryScreen(app: AppViewModel, initial: String) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val dao = app.app.repository.dao
    var language by remember { mutableStateOf(Language.of(app.settings.language)) }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf(initial) }
    var searched by remember { mutableStateOf(initial) }
    var lookup by remember { mutableStateOf<Lookup?>(null) }
    var history by remember { mutableStateOf(emptyList<SearchEntity>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var family by remember { mutableStateOf<Pair<Long, List<String>>?>(null) }
    var added by remember { mutableStateOf("") }

    var letters by remember { mutableStateOf("") }
    var minLength by remember { mutableIntStateOf(2) }
    var found by remember { mutableStateOf<List<FoundWord>?>(null) }

    // Le clavier se range après une recherche : il cachait la définition.
    // Sur Android 7 et 8, « clearFocus » rend aussitôt le curseur au champ de saisie et le
    // clavier revient : le curseur est donc déplacé sur le bouton « Rechercher ».
    val elsewhere = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun submit() {
        elsewhere.requestFocus()
        keyboard?.hide()
        searched = query
    }

    fun search(word: String) {
        query = word
        searched = word
        tab = 0
    }

    val myWords = app.settings.myWords
    LaunchedEffect(searched, language, myWords) {
        family = null
        added = ""
        error = ""
        val key = language.fold(searched)
        if (key.length < 2) {
            lookup = null
            history = dao.searches(language.code)
            return@LaunchedEffect
        }
        busy = true
        try {
            val lexicon = app.app.lexicons.get(language)
            val tiles = language.encode(key)
            val valid = tiles != null && tiles.size <= 15 && lexicon.contains(tiles)
            val points = tiles?.sumOf { language.value(it) } ?: 0
            val entries = app.app.dictionaries.lookup(language, key)
            val favorite = dao.isFavorite(language.code, key) ?: false
            lookup = Lookup(key, valid, points, entries, favorite)
            if (valid || entries.isNotEmpty()) {
                dao.saveSearch(SearchEntity(language.code, key, System.currentTimeMillis(), favorite))
            }
        } catch (e: java.io.IOException) {
            error = "Le dictionnaire n'a pas pu être installé : vérifiez l'espace libre (environ 200 Mo)."
        }
        history = dao.searches(language.code)
        busy = false
    }

    Page("Dictionnaire", { app.back() }) {
        LanguageChips(language) { language = it; found = null }
        ChipRow {
            Chip("Chercher un mot", tab == 0, { tab = 0 })
            Chip("Mots avec mes lettres", tab == 1, { tab = 1 })
        }

        if (tab == 0) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(20) },
                label = { Text("Mot") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            GoldButton("Rechercher", { submit() }, Modifier.fillMaxWidth().focusRequester(elsewhere).focusable())
            if (busy) CircularProgressIndicator(color = palette.primary)
            if (error.isNotEmpty()) Panel { Text(error) }

            val result = lookup
            if (result != null && !busy) {
                val mine = "${language.code}:${result.key}"
                val length = language.encode(result.key)?.size ?: 0
                Panel {
                    Text(result.key, color = palette.champagne, style = MaterialTheme.typography.displaySmall)
                    Text(
                        if (result.valid) "✓ Mot accepté au jeu · ${result.points} points de lettres" else "✗ Mot non accepté au jeu",
                        color = if (result.valid) palette.bright else palette.muted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FrameButton(
                            if (result.favorite) "★ Favori" else "☆ Favori",
                            {
                                val on = !result.favorite
                                lookup = result.copy(favorite = on)
                                scope.launch {
                                    dao.saveSearch(SearchEntity(language.code, result.key, System.currentTimeMillis(), on))
                                    history = dao.searches(language.code)
                                }
                            },
                            Modifier.weight(1f),
                        )
                        FrameButton(
                            if (added == result.key) "✓ Mémorisé" else "Mémoriser",
                            {
                                val profile = app.profile
                                if (profile != null) {
                                    added = result.key
                                    scope.launch { app.app.repository.learn(profile.id, language.code, result.key) }
                                }
                            },
                            Modifier.weight(1f),
                            result.valid,
                        )
                    }
                    if (mine in myWords) {
                        FrameButton(
                            "Retirer de mes mots",
                            { app.update { it.copy(myWords = it.myWords - mine) } },
                            Modifier.fillMaxWidth(),
                        )
                    } else if (!result.valid && length in 2..15) {
                        GoldButton(
                            "Ajouter à mes mots",
                            { app.update { it.copy(myWords = it.myWords + mine) } },
                            Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (result.entries.isEmpty()) {
                    Panel { Text("Aucune information complémentaire sur ce mot dans les sources embarquées.") }
                }
                for (entry in result.entries.distinctBy { it.lemmaId }) {
                    Panel {
                        Text(entry.lemma, color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                        if (!entry.pos.isNullOrBlank()) Text(entry.pos, color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                        Text(entry.definition?.takeIf { it.isNotBlank() } ?: "Définition non disponible dans les sources embarquées.")
                        if (!entry.synonyms.isNullOrBlank()) Text("Synonymes : ${entry.synonyms}", style = MaterialTheme.typography.bodyMedium)
                        if (!entry.example.isNullOrBlank()) Text("Exemple : ${entry.example}", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                        val forms = family
                        if (forms != null && forms.first == entry.lemmaId) {
                            Text("Formes : ${forms.second.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            FrameButton(
                                "Voir les formes (pluriels, conjugaisons)",
                                { scope.launch { family = entry.lemmaId to app.app.dictionaries.family(language, entry.lemmaId) } },
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            val personal = myWords.filter { it.startsWith("${language.code}:") }.map { it.substringAfter(':') }.sorted()
            if (personal.isNotEmpty()) {
                SectionTitle("Mes mots (${personal.size})")
                for (row in personal.chunked(3)) {
                    ChipRow {
                        for (word in row) Chip(word, false, { search(word) })
                    }
                }
            }

            if (history.isNotEmpty()) {
                SectionTitle("Favoris et historique")
                for (row in history.take(30).chunked(3)) {
                    ChipRow {
                        for (h in row) Chip(if (h.favorite) "★ ${h.term}" else h.term, false, { search(h.term) })
                    }
                }
            }
        } else {
            Panel { Text("Saisissez jusqu'à 15 lettres ; utilisez ? pour un joker (2 au maximum).") }
            OutlinedTextField(
                value = letters,
                onValueChange = { letters = it.take(15) },
                label = { Text("Vos lettres") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth(),
            )
            SectionTitle("Longueur minimale")
            ChipRow {
                for (n in 2..8) Chip("$n", n == minLength, { minLength = n })
            }
            GoldButton(
                "Trouver les mots",
                {
                    val blanks = minOf(2, letters.count { it == '?' })
                    val tiles = language.encode(language.fold(letters)) ?: IntArray(0)
                    val rack = tiles.toList() + List(blanks) { BLANK }
                    busy = true
                    scope.launch {
                        val lexicon = app.app.lexicons.get(language)
                        found = withContext(Dispatchers.Default) {
                            Anagram.find(lexicon, language, rack, minLength = minLength, limit = 300)
                        }
                        busy = false
                    }
                },
                Modifier.fillMaxWidth(),
                enabled = letters.isNotBlank() && !busy,
            )
            if (busy) CircularProgressIndicator(color = palette.primary)
            val results = found
            if (results != null) {
                if (results.isEmpty()) Panel { Text("Aucun mot trouvé avec ces lettres.") }
                for ((length, group) in results.groupBy { it.tiles.size }) {
                    SectionTitle("$length lettres (${group.size})")
                    for (row in group.take(90).chunked(3)) {
                        ChipRow {
                            for (w in row) Chip("${w.text(language)} ${w.points}", false, { search(w.text(language)) })
                        }
                    }
                }
            }
        }
    }
}
