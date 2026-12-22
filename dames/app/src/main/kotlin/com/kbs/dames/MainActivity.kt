package com.kbs.dames

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.kbs.dames.ui.AppViewModel
import com.kbs.dames.ui.GameViewModel
import com.kbs.dames.ui.Screen
import com.kbs.dames.ui.screens.AboutScreen
import com.kbs.dames.ui.screens.BluetoothScreen
import androidx.compose.runtime.CompositionLocalProvider
import com.kbs.dames.ui.components.Appearance
import com.kbs.dames.ui.components.LocalAppearance
import com.kbs.dames.ui.screens.AcademyScreen
import com.kbs.dames.ui.screens.LooksScreen
import com.kbs.dames.ui.screens.ChallengesScreen
import com.kbs.dames.ui.screens.HomeScreen
import com.kbs.dames.ui.screens.LessonScreen
import com.kbs.dames.ui.screens.LibraryScreen
import com.kbs.dames.ui.screens.LicencesScreen
import com.kbs.dames.ui.screens.PantheonScreen
import com.kbs.dames.ui.screens.PlayScreen
import com.kbs.dames.ui.screens.ProfileScreen
import com.kbs.dames.ui.screens.PuzzleScreen
import com.kbs.dames.ui.screens.ReviewScreen
import com.kbs.dames.ui.screens.RulesScreen
import com.kbs.dames.ui.screens.SettingsScreen
import com.kbs.dames.ui.screens.SetupScreen
import com.kbs.dames.ui.screens.SplashScreen
import com.kbs.dames.ui.screens.TournamentDetailScreen
import com.kbs.dames.ui.screens.TournamentsScreen
import com.kbs.dames.ui.theme.DamesTheme
import com.kbs.dames.ui.theme.paletteFor

class MainActivity : ComponentActivity() {
    private val appModel: AppViewModel by viewModels()
    private val gameModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = appModel.settings
            gameModel.settings = settings
            DamesTheme(settings) {
                val light = paletteFor(settings).light
                LaunchedEffect(light) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = light
                    controller.isAppearanceLightNavigationBars = light
                }
                BackHandler(enabled = appModel.stack.size > 1) { appModel.back() }
                val screen = appModel.screen
                val background = if (screen == Screen.Splash) Color(0xFF050505) else paletteFor(settings).background
                val look = Appearance(settings.board, settings.pieces, settings.highContrast, settings.pieceColors)
                CompositionLocalProvider(LocalAppearance provides look) {
                    Box(Modifier.fillMaxSize().background(background)) {
                        if (appModel.ready) Content(screen)
                    }
                }
            }
        }
    }

    @Composable
    private fun Content(screen: Screen) {
        val app = appModel
        when (screen) {
            Screen.Splash -> SplashScreen(app)
            Screen.Home -> HomeScreen(app, gameModel)
            is Screen.Setup -> SetupScreen(app, gameModel, screen.mode)
            Screen.Play -> PlayScreen(app, gameModel)
            Screen.Bluetooth -> BluetoothScreen(app, gameModel)
            Screen.Academy -> AcademyScreen(app)
            is Screen.Lesson -> LessonScreen(app, screen.id)
            Screen.Challenges -> ChallengesScreen(app)
            is Screen.Puzzle -> PuzzleScreen(app, screen.id)
            Screen.Tournaments -> TournamentsScreen(app)
            is Screen.TournamentDetail -> TournamentDetailScreen(app, gameModel, screen.id)
            Screen.Library -> LibraryScreen(app, gameModel, analyser = false)
            Screen.Analyser -> LibraryScreen(app, gameModel, analyser = true)
            is Screen.Review -> ReviewScreen(app, gameModel, screen.recordId)
            Screen.Pantheon -> PantheonScreen(app)
            Screen.Profile -> ProfileScreen(app)
            Screen.Settings -> SettingsScreen(app)
            Screen.Rules -> RulesScreen(app)
            Screen.Looks -> LooksScreen(app)
            Screen.Licences -> LicencesScreen(app)
            Screen.About -> AboutScreen(app)
        }
    }
}
