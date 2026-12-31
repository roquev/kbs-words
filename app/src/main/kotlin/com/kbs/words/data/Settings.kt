package com.kbs.words.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class Settings(
    val theme: String = "OR_ROYAL",
    val language: String = "fr",
    val aiLevel: Int = 4,
    val sound: Boolean = true,
    val vibration: Boolean = true,
    val animations: Boolean = true,
    /** 0,5 = lent … 2 = rapide. */
    val animationSpeed: Float = 1f,
    val letterScale: Float = 1f,
    val comfort: Boolean = false,
    val highContrast: Boolean = false,
    /** Génie KBS et aperçu des aides pendant les parties non compétitives. */
    val aids: Boolean = true,
    /** Après chaque mot validé, montrer s'il y avait mieux à jouer (avec les aides). */
    val coach: Boolean = true,
    /** Étincelles et capture après un coup d'au moins 30 points ou des sept lettres. */
    val celebrate: Boolean = true,
    /** Durée par tour en secondes, 0 = sans chronomètre. */
    val turnSeconds: Int = 0,
    /** Règle choisie au lancement d'une partie : un mot qui n'existe pas fait perdre le tour (0 point). */
    val strictWords: Boolean = false,
    /** Entre téléphones : conseil « il y avait mieux » après son propre mot, choisi sur chaque téléphone (éteint au départ). */
    val linkCoach: Boolean = false,
    val activeProfile: Long = 0,
    /** Écran de lancement animé. */
    val splash: Boolean = true,
    /** Décor du plateau et style des tuiles (voir ui/components/Looks.kt). */
    val board: String = "ENCRE",
    val tiles: String = "OR",
    /** Mots ajoutés par le joueur, « langue:CLÉ ». */
    val myWords: Set<String> = emptySet(),
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val language = stringPreferencesKey("language")
        val aiLevel = intPreferencesKey("aiLevel")
        val sound = booleanPreferencesKey("sound")
        val vibration = booleanPreferencesKey("vibration")
        val animations = booleanPreferencesKey("animations")
        val animationSpeed = floatPreferencesKey("animationSpeed")
        val letterScale = floatPreferencesKey("letterScale")
        val comfort = booleanPreferencesKey("comfort")
        val highContrast = booleanPreferencesKey("highContrast")
        val aids = booleanPreferencesKey("aids")
        val coach = booleanPreferencesKey("coach")
        val celebrate = booleanPreferencesKey("celebrate")
        val turnSeconds = intPreferencesKey("turnSeconds")
        val strictWords = booleanPreferencesKey("strictWords")
        val linkCoach = booleanPreferencesKey("linkCoach")
        val activeProfile = longPreferencesKey("activeProfile")
        val splash = booleanPreferencesKey("splash")
        val board = stringPreferencesKey("board")
        val tiles = stringPreferencesKey("tiles")
        val myWords = stringSetPreferencesKey("myWords")
    }

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            theme = p[Keys.theme] ?: d.theme,
            language = p[Keys.language] ?: d.language,
            aiLevel = p[Keys.aiLevel] ?: d.aiLevel,
            sound = p[Keys.sound] ?: d.sound,
            vibration = p[Keys.vibration] ?: d.vibration,
            animations = p[Keys.animations] ?: d.animations,
            animationSpeed = p[Keys.animationSpeed] ?: d.animationSpeed,
            letterScale = p[Keys.letterScale] ?: d.letterScale,
            comfort = p[Keys.comfort] ?: d.comfort,
            highContrast = p[Keys.highContrast] ?: d.highContrast,
            aids = p[Keys.aids] ?: d.aids,
            coach = p[Keys.coach] ?: d.coach,
            celebrate = p[Keys.celebrate] ?: d.celebrate,
            turnSeconds = p[Keys.turnSeconds] ?: d.turnSeconds,
            strictWords = p[Keys.strictWords] ?: d.strictWords,
            linkCoach = p[Keys.linkCoach] ?: d.linkCoach,
            activeProfile = p[Keys.activeProfile] ?: d.activeProfile,
            splash = p[Keys.splash] ?: d.splash,
            board = p[Keys.board] ?: d.board,
            tiles = p[Keys.tiles] ?: d.tiles,
            myWords = p[Keys.myWords] ?: d.myWords,
        )
    }

    val flow: Flow<Settings> = context.store.data.map(::read)

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { p ->
            val s = change(read(p))
            p[Keys.theme] = s.theme
            p[Keys.language] = s.language
            p[Keys.aiLevel] = s.aiLevel
            p[Keys.sound] = s.sound
            p[Keys.vibration] = s.vibration
            p[Keys.animations] = s.animations
            p[Keys.animationSpeed] = s.animationSpeed
            p[Keys.letterScale] = s.letterScale
            p[Keys.comfort] = s.comfort
            p[Keys.highContrast] = s.highContrast
            p[Keys.aids] = s.aids
            p[Keys.coach] = s.coach
            p[Keys.celebrate] = s.celebrate
            p[Keys.turnSeconds] = s.turnSeconds
            p[Keys.strictWords] = s.strictWords
            p[Keys.linkCoach] = s.linkCoach
            p[Keys.activeProfile] = s.activeProfile
            p[Keys.splash] = s.splash
            p[Keys.board] = s.board
            p[Keys.tiles] = s.tiles
            p[Keys.myWords] = s.myWords
        }
    }
}
