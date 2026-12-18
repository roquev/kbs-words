package com.kbs.words.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kbs.words.KbsApp
import com.kbs.words.data.ProfileEntity
import com.kbs.words.data.SavedEntity
import com.kbs.words.data.Settings
import com.kbs.words.engine.Progress
import com.kbs.words.engine.Stats
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Splash : Screen
    data object Home : Screen
    data class Setup(val mode: String) : Screen
    data object Play : Screen
    data object Bluetooth : Screen
    data object Result : Screen
    data class Analysis(val recordId: Long) : Screen
    data class Replay(val recordId: Long) : Screen
    data class Dictionary(val word: String = "") : Screen
    data object Memory : Screen
    data object Training : Screen
    data object Challenges : Screen
    data object Puzzle : Screen
    data object Tournaments : Screen
    data class TournamentDetail(val id: Long) : Screen
    data object Profiles : Screen
    data object Pantheon : Screen
    data object History : Screen
    data object Genius : Screen
    data object Settings : Screen
    data object Rules : Screen
    data object Looks : Screen
    data object Licences : Screen
    data object About : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as KbsApp

    var settings by mutableStateOf(Settings())
        private set
    var ready by mutableStateOf(false)
        private set
    val stack = mutableStateListOf<Screen>(Screen.Splash)

    var profiles by mutableStateOf(emptyList<ProfileEntity>())
        private set
    var stats by mutableStateOf(Stats())
        private set
    var experience by mutableIntStateOf(0)
        private set
    var saved by mutableStateOf(emptyList<SavedEntity>())
        private set

    val screen: Screen get() = stack.last()

    val profile: ProfileEntity?
        get() = profiles.firstOrNull { it.id == settings.activeProfile } ?: profiles.firstOrNull()

    fun go(next: Screen) {
        stack.add(next)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun replace(next: Screen) {
        stack[stack.lastIndex] = next
    }

    fun home() {
        stack.clear()
        stack.add(Screen.Home)
    }

    init {
        viewModelScope.launch {
            app.settings.flow.collect {
                val profileChanged = it.activeProfile != settings.activeProfile
                app.lexicons.setMyWords(it.myWords)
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

    /** Relit profils, statistiques et parties sauvegardées. */
    fun refresh() {
        viewModelScope.launch {
            profiles = app.repository.profiles()
            val active = profile
            if (active != null) {
                val summaries = app.repository.summaries(active.id)
                stats = Progress.stats(summaries)
                experience = Progress.experience(summaries)
            }
            saved = app.repository.dao.savedGames()
        }
    }
}
