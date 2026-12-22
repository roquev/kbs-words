package com.kbs.dames.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class Settings(
    val theme: String = "OBSIDIENNE",
    val variant: String = "INTERNATIONAL",
    val aiLevel: Int = 3,
    val sound: Boolean = true,
    val vibration: Boolean = true,
    val animations: Boolean = true,
    /** Taille des pièces dans leur case : 0,7 à 0,95. */
    val pieceScale: Float = 0.84f,
    /** Plateau agrandi jusqu'aux bords de l'écran. */
    val largeBoard: Boolean = true,
    val coordinates: Boolean = false,
    val highContrast: Boolean = false,
    /** Cases jouables signalées et conseils pendant les parties non classées. */
    val aids: Boolean = true,
    /** Pendule : minutes par joueur, 0 = sans limite. */
    val minutes: Int = 0,
    /** Pendule : secondes par coup, 0 = pas de limite par coup (exclusif de [minutes]). */
    val moveSeconds: Int = 0,
    /** Duel : retourner le plateau vers le joueur au trait. */
    val flipDuel: Boolean = false,
    /** Duel : écran de passage entre les deux joueurs. */
    val handoff: Boolean = false,
    val activeProfile: Long = 0,
    val splash: Boolean = true,
    /** Décor du plateau et modèle de pions (voir ui/components/Looks.kt). */
    val board: String = "OBSIDIENNE",
    val pieces: String = "SCEAU",
    /** Couleurs des deux camps (voir PIECE_COLORS dans ui/components/Looks.kt). */
    val pieceColors: String = "OR_NOIR",
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val variant = stringPreferencesKey("variant")
        val aiLevel = intPreferencesKey("aiLevel")
        val sound = booleanPreferencesKey("sound")
        val vibration = booleanPreferencesKey("vibration")
        val animations = booleanPreferencesKey("animations")
        val pieceScale = floatPreferencesKey("pieceScale")
        val largeBoard = booleanPreferencesKey("largeBoard")
        val coordinates = booleanPreferencesKey("coordinates")
        val highContrast = booleanPreferencesKey("highContrast")
        val aids = booleanPreferencesKey("aids")
        val minutes = intPreferencesKey("minutes")
        val moveSeconds = intPreferencesKey("moveSeconds")
        val flipDuel = booleanPreferencesKey("flipDuel")
        val handoff = booleanPreferencesKey("handoff")
        val activeProfile = longPreferencesKey("activeProfile")
        val splash = booleanPreferencesKey("splash")
        val board = stringPreferencesKey("board")
        val pieces = stringPreferencesKey("pieces")
        val pieceColors = stringPreferencesKey("pieceColors")
    }

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            theme = p[Keys.theme] ?: d.theme,
            variant = p[Keys.variant] ?: d.variant,
            aiLevel = p[Keys.aiLevel] ?: d.aiLevel,
            sound = p[Keys.sound] ?: d.sound,
            vibration = p[Keys.vibration] ?: d.vibration,
            animations = p[Keys.animations] ?: d.animations,
            pieceScale = p[Keys.pieceScale] ?: d.pieceScale,
            largeBoard = p[Keys.largeBoard] ?: d.largeBoard,
            coordinates = p[Keys.coordinates] ?: d.coordinates,
            highContrast = p[Keys.highContrast] ?: d.highContrast,
            aids = p[Keys.aids] ?: d.aids,
            minutes = p[Keys.minutes] ?: d.minutes,
            moveSeconds = p[Keys.moveSeconds] ?: d.moveSeconds,
            flipDuel = p[Keys.flipDuel] ?: d.flipDuel,
            handoff = p[Keys.handoff] ?: d.handoff,
            activeProfile = p[Keys.activeProfile] ?: d.activeProfile,
            splash = p[Keys.splash] ?: d.splash,
            board = p[Keys.board] ?: d.board,
            pieces = p[Keys.pieces] ?: d.pieces,
            pieceColors = p[Keys.pieceColors] ?: d.pieceColors,
        )
    }

    val flow: Flow<Settings> = context.store.data.map(::read)

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { p ->
            val s = change(read(p))
            p[Keys.theme] = s.theme
            p[Keys.variant] = s.variant
            p[Keys.aiLevel] = s.aiLevel
            p[Keys.sound] = s.sound
            p[Keys.vibration] = s.vibration
            p[Keys.animations] = s.animations
            p[Keys.pieceScale] = s.pieceScale
            p[Keys.largeBoard] = s.largeBoard
            p[Keys.coordinates] = s.coordinates
            p[Keys.highContrast] = s.highContrast
            p[Keys.aids] = s.aids
            p[Keys.minutes] = s.minutes
            p[Keys.moveSeconds] = s.moveSeconds
            p[Keys.flipDuel] = s.flipDuel
            p[Keys.handoff] = s.handoff
            p[Keys.activeProfile] = s.activeProfile
            p[Keys.splash] = s.splash
            p[Keys.board] = s.board
            p[Keys.pieces] = s.pieces
            p[Keys.pieceColors] = s.pieceColors
        }
    }
}
