package com.kbs.words.ui.screens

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kbs.words.data.WordEntity
import com.kbs.words.engine.Anagram
import com.kbs.words.engine.BLANK
import com.kbs.words.engine.FoundWord
import com.kbs.words.engine.Language
import com.kbs.words.engine.Leitner
import com.kbs.words.engine.Quiz
import com.kbs.words.engine.QuizQuestion
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.components.Chip
import com.kbs.words.ui.components.FrameButton
import com.kbs.words.ui.components.GoldButton
import com.kbs.words.ui.components.Page
import com.kbs.words.ui.components.Panel
import com.kbs.words.ui.components.SectionTitle
import com.kbs.words.ui.theme.LocalPalette
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Questionnaire à choix multiples réutilisé par la mémoire et l'entraînement. */
@Composable
private fun QuizRunner(questions: List<QuizQuestion>, onAnswer: (QuizQuestion, Boolean) -> Unit, onClose: () -> Unit) {
    val palette = LocalPalette.current
    var index by remember(questions) { mutableIntStateOf(0) }
    var picked by remember(questions) { mutableIntStateOf(-1) }
    var good by remember(questions) { mutableIntStateOf(0) }
    if (index >= questions.size) {
        Panel {
            Text("Résultat : $good / ${questions.size}", color = palette.champagne, style = MaterialTheme.typography.headlineSmall)
            GoldButton("Terminer", onClose, Modifier.fillMaxWidth())
        }
        return
    }
    val q = questions[index]
    Panel {
        Text("Question ${index + 1} / ${questions.size}", color = palette.muted, style = MaterialTheme.typography.bodyMedium)
        Text(q.prompt)
    }
    for ((i, choice) in q.choices.withIndex()) {
        val label = when {
            picked < 0 -> choice
            i == q.answer -> "✓ $choice"
            i == picked -> "✗ $choice"
            else -> choice
        }
        FrameButton(label, {
            if (picked < 0) {
                picked = i
                if (i == q.answer) good++
                onAnswer(q, i == q.answer)
            }
        }, Modifier.fillMaxWidth())
    }
    if (picked >= 0) {
        GoldButton("Suivant", { index++; picked = -1 }, Modifier.fillMaxWidth())
    }
}

private enum class Study { LIST, REVIEW, QUIZ, SCRAMBLE }

@Composable
fun MemoryScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val repository = app.app.repository
    var language by remember { mutableStateOf(Language.of(app.settings.language)) }
    var words by remember { mutableStateOf(emptyList<WordEntity>()) }
    var mode by remember { mutableStateOf(Study.LIST) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var queue by remember { mutableStateOf(emptyList<Pair<WordEntity, String>>()) }
    var quiz by remember { mutableStateOf(emptyList<QuizQuestion>()) }
    var position by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    val profile = app.profile

    LaunchedEffect(profile?.id, language, reload) {
        words = if (profile == null) emptyList() else repository.dao.words(profile.id, language.code)
    }

    suspend fun withClues(list: List<WordEntity>): List<Pair<WordEntity, String>> =
        list.map { it to app.app.dictionaries.clue(language, it.word) }

    fun leave() {
        mode = Study.LIST
        notice = ""
        reload++
    }

    Page("Mémoire des mots", { if (mode == Study.LIST) app.back() else leave() }) {
        if (mode == Study.LIST) {
            LanguageChips(language) { language = it }
            val now = System.currentTimeMillis()
            val due = words.filter { it.dueAt <= now }
            Panel {
                Text("${words.size} mot(s) mémorisé(s)", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                Text("À réviser : ${due.size} · Maîtrisés : ${words.count { it.box >= Leitner.MAX_BOX - 1 }}")
                val attempts = words.sumOf { it.attempts }
                if (attempts > 0) Text("Réussite aux révisions : ${words.sumOf { it.successes } * 100 / attempts} %", color = palette.muted)
            }
            if (words.isEmpty()) {
                Panel { Text("Ajoutez des mots depuis le dictionnaire ou depuis l'analyse d'une partie.") }
            } else {
                GoldButton(
                    "Réviser (${due.size})",
                    {
                        scope.launch {
                            queue = withClues(due.shuffled().take(15))
                            position = 0
                            shown = false
                            mode = Study.REVIEW
                        }
                    },
                    Modifier.fillMaxWidth(),
                    due.isNotEmpty(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameButton("Quiz", {
                        scope.launch {
                            val items = withClues(words.shuffled().take(40)).map { it.first.word to it.second }
                            quiz = Quiz.fromClues(items, 10)
                            if (quiz.isEmpty()) {
                                notice = "Il faut au moins quatre mots disposant d'une définition ou de synonymes."
                            } else {
                                mode = Study.QUIZ
                            }
                        }
                    }, Modifier.weight(1f))
                    FrameButton("Défi anagramme", {
                        scope.launch {
                            queue = withClues(words.shuffled().take(10))
                            position = 0
                            shown = false
                            answer = ""
                            mode = Study.SCRAMBLE
                        }
                    }, Modifier.weight(1f))
                }
                if (notice.isNotEmpty()) Text(notice, color = palette.bright)
                ChipRow {
                    Chip("Tous", !favoritesOnly, { favoritesOnly = false })
                    Chip("★ Favoris", favoritesOnly, { favoritesOnly = true })
                }
                for (w in words.filter { !favoritesOnly || it.favorite }.take(200)) {
                    Panel(onClick = { app.go(Screen.Dictionary(w.word)) }) {
                        Text(w.word, color = palette.champagne, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FrameButton(if (w.favorite) "★" else "☆", {
                                scope.launch {
                                    repository.dao.updateWord(w.copy(favorite = !w.favorite))
                                    reload++
                                }
                            }, Modifier.weight(1f))
                            FrameButton("Retirer", {
                                scope.launch {
                                    repository.dao.deleteWord(w.profileId, w.language, w.word)
                                    reload++
                                }
                            }, Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (mode == Study.QUIZ) {
            QuizRunner(quiz, { q, success ->
                val word = q.choices[q.answer]
                val entity = words.firstOrNull { it.word == word }
                if (entity != null) scope.launch { repository.review(entity, success) }
            }) { leave() }
        } else if (position >= queue.size) {
            Panel { Text("Séance terminée.") }
            GoldButton("Retour à mes mots", { leave() }, Modifier.fillMaxWidth())
        } else {
            val (entity, clue) = queue[position]
            fun next(success: Boolean) {
                scope.launch { repository.review(entity, success) }
                position++
                shown = false
                answer = ""
            }
            Text("${position + 1} / ${queue.size}", color = palette.muted)
            if (mode == Study.REVIEW) {
                Panel {
                    Text(clue.ifEmpty { "Pas d'indice disponible pour ce mot. Vous souvenez-vous de son sens ?" })
                    val hidden = clue.isNotEmpty() && !shown
                    Text(
                        if (hidden) "• ".repeat(entity.word.length) else entity.word,
                        color = palette.champagne,
                        style = MaterialTheme.typography.displaySmall,
                    )
                }
                if (!shown && clue.isNotEmpty()) {
                    GoldButton("Montrer le mot", { shown = true }, Modifier.fillMaxWidth())
                } else {
                    GoldButton("Je le savais", { next(true) }, Modifier.fillMaxWidth())
                    FrameButton("Pas encore", { next(false) }, Modifier.fillMaxWidth())
                }
            } else {
                val tiles = remember(entity.word) { language.encode(entity.word)?.toList() ?: emptyList() }
                val mixed = remember(entity.word, position) { tiles.shuffled(Random(entity.word.hashCode() + position)) }
                Panel {
                    Text("Remettez les lettres dans l'ordre.", color = palette.muted)
                    Text(mixed.joinToString(" ") { language.symbol(it) }, color = palette.champagne, style = MaterialTheme.typography.displaySmall)
                    if (clue.isNotEmpty()) Text(clue, style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it.take(20) },
                    label = { Text("Votre réponse") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (shown) {
                    Panel { Text("C'était ${entity.word}.") }
                    GoldButton("Suivant", { next(false) }, Modifier.fillMaxWidth())
                } else {
                    GoldButton("Vérifier", {
                        if (language.fold(answer) == entity.word) {
                            notice = "Bravo : ${entity.word} !"
                            next(true)
                        } else {
                            notice = "Ce n'est pas encore le mot recherché."
                        }
                    }, Modifier.fillMaxWidth(), answer.isNotBlank())
                    FrameButton("Donner la réponse", { shown = true; notice = "" }, Modifier.fillMaxWidth())
                }
                if (notice.isNotEmpty()) Text(notice, color = palette.bright)
            }
        }
    }
}

private enum class Exercise { MENU, ANAGRAM, TWO_LETTERS, LESSONS }

private fun drawRack(language: Language): List<Int> {
    val bag = ArrayList<Int>()
    for (i in 0 until language.size) repeat(language.counts[i]) { bag.add(i) }
    repeat(language.blanks) { bag.add(BLANK) }
    bag.shuffle()
    return bag.take(7)
}

/** Vrai si les lettres de [word] sont disponibles dans [rack] (les jokers complètent). */
private fun buildable(word: IntArray, rack: List<Int>): Boolean {
    val rest = rack.toMutableList()
    return word.all { rest.remove(it) || rest.remove(BLANK) }
}

@Composable
fun TrainingScreen(app: AppViewModel) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var language by remember { mutableStateOf(Language.of(app.settings.language)) }
    var exercise by remember { mutableStateOf(Exercise.MENU) }
    var rack by remember { mutableStateOf(emptyList<Int>()) }
    var all by remember { mutableStateOf(emptyList<FoundWord>()) }
    var mine by remember { mutableStateOf(emptyList<String>()) }
    var input by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var quiz by remember { mutableStateOf(emptyList<QuizQuestion>()) }

    fun newRack() {
        val fresh = drawRack(language)
        scope.launch {
            val lexicon = app.app.lexicons.get(language)
            all = withContext(Dispatchers.Default) { Anagram.find(lexicon, language, fresh, limit = 1000) }
            rack = fresh
            mine = emptyList()
            input = ""
            notice = ""
            reveal = false
            exercise = Exercise.ANAGRAM
        }
    }

    Page("Entraînement", { if (exercise == Exercise.MENU) app.back() else exercise = Exercise.MENU }) {
        when (exercise) {
            Exercise.MENU -> {
                LanguageChips(language) { language = it }
                Panel(onClick = { newRack() }) {
                    Text("Anagrammes", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    Text("Sept lettres tirées au hasard : trouvez un maximum de mots.")
                }
                Panel(onClick = {
                    scope.launch {
                        val lexicon = app.app.lexicons.get(language)
                        quiz = withContext(Dispatchers.Default) { Quiz.twoLetterWords(lexicon, language, 10) }
                        exercise = Exercise.TWO_LETTERS
                    }
                }) {
                    Text("Mots de deux lettres", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    Text("Les reconnaître ouvre les placements parallèles.")
                }
                Panel(onClick = { app.go(Screen.Setup("TRAINING")) }) {
                    Text("Placement sur le plateau", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    Text("Jouez seul avec les indices du Génie KBS.")
                }
                Panel(onClick = { exercise = Exercise.LESSONS }) {
                    Text("Leçons de stratégie", color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    Text("Cases bonus, reliquat, échange, défense et fin de partie.")
                }
            }
            Exercise.ANAGRAM -> {
                Panel {
                    Text(
                        rack.joinToString(" ") { language.symbol(it) },
                        color = palette.champagne,
                        style = MaterialTheme.typography.displaySmall,
                    )
                    Text("Trouvés : ${mine.size} sur ${all.size} mot(s) possibles. ? est un joker.")
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(15) },
                    label = { Text("Un mot") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                GoldButton("Proposer", {
                    val word = language.fold(input)
                    val tiles = language.encode(word)
                    notice = when {
                        tiles == null || tiles.size < 2 -> "Proposez au moins deux lettres."
                        word in mine -> "Déjà trouvé."
                        !buildable(tiles, rack) -> "Vous n'avez pas ces lettres."
                        all.none { it.text(language) == word } -> "$word n'est pas reconnu."
                        else -> {
                            mine = mine + word
                            input = ""
                            "✓ $word"
                        }
                    }
                }, Modifier.fillMaxWidth(), input.isNotBlank() && !reveal)
                if (notice.isNotEmpty()) Text(notice, color = palette.bright)
                if (mine.isNotEmpty()) Text(mine.joinToString(", "))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameButton("Solutions", { reveal = true }, Modifier.weight(1f))
                    FrameButton("Nouveau tirage", { newRack() }, Modifier.weight(1f))
                }
                if (reveal) {
                    SectionTitle("Les plus longs")
                    Text(all.take(80).joinToString(", ") { it.text(language) })
                }
            }
            Exercise.TWO_LETTERS -> QuizRunner(quiz, { _, _ -> }) { exercise = Exercise.MENU }
            Exercise.LESSONS -> for ((title, body) in LESSONS) {
                Panel {
                    Text(title, color = palette.champagne, style = MaterialTheme.typography.titleLarge)
                    Text(body)
                }
            }
        }
    }
}

val LESSONS = listOf(
    "Les cases bonus" to "Une lettre chère sur une case « lettre triple » vaut souvent plus qu'un long mot. " +
        "Les cases « mot » se cumulent : un mot couvrant deux cases mot double est multiplié par quatre.",
    "Jouer en parallèle" to "Posez votre mot le long d'un mot existant : chaque paire de lettres qui se touche " +
        "forme un mot et rapporte une seconde fois.",
    "Garder un bon reliquat" to "Ce que vous conservez prépare le tour suivant. Un mélange équilibré de voyelles " +
        "et de consonnes, sans doublons, facilite les longs mots. Le joker et le S sont précieux.",
    "Échanger au bon moment" to "Avec un chevalet bloqué, échanger vaut mieux que marquer quelques points " +
        "et garder les mauvaises lettres.",
    "Défendre" to "Évitez d'offrir une voyelle à côté d'une case mot triple, surtout quand vous menez.",
    "Terminer la partie" to "Quand le sac est vide, poser toutes ses lettres en premier rapporte la valeur " +
        "des lettres restantes chez l'adversaire : écoulez vos lettres chères.",
)
