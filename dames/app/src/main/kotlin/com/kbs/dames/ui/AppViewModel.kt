package com.kbs.dames.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbs.dames.DamesApp
import com.kbs.dames.data.ProfileEntity
import com.kbs.dames.data.SavedEntity
import com.kbs.dames.data.Settings
import com.kbs.dames.engine.Progress
import com.kbs.dames.engine.Stats
import com.kbs.dames.engine.Trophy
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Splash : Screen
    data object Home : Screen
    /** « SOLO » ou « DUEL ». */
    data class Setup(val mode: String) : Screen
    /** Partie à deux téléphones. */
    data object Bluetooth : Screen
    data object Play : Screen
    data object Academy : Screen
    data class Lesson(val id: String) : Screen
    data object Challenges : Screen
    data class Puzzle(val id: String) : Screen
    data object Tournaments : Screen
    data class TournamentDetail(val id: Long) : Screen
    data object Library : Screen
    /** Relecture et analyse d'une partie enregistrée ; 0 = choisir dans la bibliothèque. */
    data class Review(val recordId: Long) : Screen
    data object Analyser : Screen
    data object Pantheon : Screen
    data object Profile : Screen
    data object Settings : Screen
    data object Rules : Screen
    data object Looks : Screen
    data object Licences : Screen
    data object About : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as DamesApp

    var settings by mutableStateOf(Settings())
        private set
    var ready by mutableStateOf(false)
        private set
    val stack = mutableStateListOf<Screen>(Screen.Splash)

    var profiles by mutableStateOf(emptyList<ProfileEntity>())
        private set
    var stats by mutableStateOf(Stats())
        private set
    var experience by mutableStateOf(0)
        private set
    var trophies by mutableStateOf(emptyMap<Trophy, Long>())
        private set
    var saved by mutableStateOf(emptyList<SavedEntity>())
        private set
    var solved by mutableStateOf(emptySet<String>())
        private set
    var lessonsDone by mutableStateOf(emptySet<String>())
        private set

    val screen: Screen get() = stack.last()

    val profile: ProfileEntity?
        get() = profiles.firstOrNull { it.id == settings.activeProfile } ?: profiles.firstOrNull()

    fun go(next: Screen) {
        stack.add(next)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        refresh()
    }

    fun replace(next: Screen) {
        stack[stack.lastIndex] = next
    }

    fun home() {
        stack.clear()
        stack.add(Screen.Home)
        refresh()
    }

    init {
        viewModelScope.launch {
            app.settings.flow.collect {
                val profileChanged = it.activeProfile != settings.activeProfile
                settings = it
                app.sounds.enabled = it.sound
                if (!ready || profileChanged) {
                    ready = true
                    refresh()
                }
            }
        }
    }

    fun update(change: (Settings) -> Settings) {
        viewModelScope.launch { app.settings.update(change) }
    }

    /** Relit profils, statistiques, trophées et parties en cours. */
    fun refresh() {
        viewModelScope.launch {
            profiles = app.repository.profiles()
            saved = app.repository.dao.savedGames()
            val active = profile ?: return@launch
            val summaries = app.repository.summaries(active.id)
            solved = app.repository.solved(active.id, "CHALLENGE")
            lessonsDone = app.repository.solved(active.id, "LESSON")
            stats = Progress.stats(summaries)
            experience = Progress.experience(summaries, solved.size)
            trophies = app.repository.dao.trophies().filter { it.profileId == active.id }.mapNotNull { entity ->
                Trophy.entries.firstOrNull { it.name == entity.trophy }?.let { it to entity.unlockedAt }
            }.toMap()
        }
    }
}
