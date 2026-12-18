package com.kbs.words

import com.kbs.words.ui.screens.LooksScreen
import com.kbs.words.ui.components.LocalAppearance
import com.kbs.words.ui.components.Appearance
import androidx.compose.runtime.CompositionLocalProvider
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.kbs.words.ui.AppViewModel
import com.kbs.words.ui.Screen
import com.kbs.words.ui.game.GameScreen
import com.kbs.words.ui.game.GameViewModel
import com.kbs.words.ui.screens.AboutScreen
import com.kbs.words.ui.screens.AnalysisScreen
import com.kbs.words.ui.screens.BluetoothScreen
import com.kbs.words.ui.screens.ChallengesScreen
import com.kbs.words.ui.screens.DictionaryScreen
import com.kbs.words.ui.screens.GeniusScreen
import com.kbs.words.ui.screens.HistoryScreen
import com.kbs.words.ui.screens.HomeScreen
import com.kbs.words.ui.screens.LicencesScreen
import com.kbs.words.ui.screens.MemoryScreen
import com.kbs.words.ui.screens.PantheonScreen
import com.kbs.words.ui.screens.ProfilesScreen
import com.kbs.words.ui.screens.PuzzleScreen
import com.kbs.words.ui.screens.PuzzleViewModel
import com.kbs.words.ui.screens.ReplayScreen
import com.kbs.words.ui.screens.ResultScreen
import com.kbs.words.ui.screens.RulesScreen
import com.kbs.words.ui.screens.SettingsScreen
import com.kbs.words.ui.screens.SetupScreen
import com.kbs.words.ui.screens.SplashScreen
import com.kbs.words.ui.screens.TournamentDetailScreen
import com.kbs.words.ui.screens.TournamentsScreen
import com.kbs.words.ui.screens.TrainingScreen
import com.kbs.words.ui.theme.KbsTheme
import com.kbs.words.ui.theme.paletteFor

class MainActivity : ComponentActivity() {
    private val appModel: AppViewModel by viewModels()
    private val gameModel: GameViewModel by viewModels()
    private val puzzleModel: PuzzleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings = appModel.settings
            gameModel.settings = settings
            KbsTheme(settings) {
                val light = paletteFor(settings).light
                LaunchedEffect(light) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = light
                    controller.isAppearanceLightNavigationBars = light
                }
                BackHandler(enabled = appModel.stack.size > 1) { appModel.back() }
                val screen = appModel.screen
                val background = if (screen == Screen.Splash) Color(0xFF050505) else paletteFor(settings).background
                val look = Appearance(settings.board, settings.tiles, settings.highContrast, settings.comfort)
                CompositionLocalProvider(LocalAppearance provides look) {
                    Box(Modifier.fillMaxSize().background(background)) {
                        if (appModel.ready) Content(screen)
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Content(screen: Screen) {
        val app = appModel
        when (screen) {
            Screen.Splash -> SplashScreen(app)
            Screen.Home -> HomeScreen(app, gameModel)
            is Screen.Setup -> SetupScreen(app, gameModel, screen.mode)
            Screen.Play -> GameScreen(app, gameModel)
            Screen.Bluetooth -> BluetoothScreen(app, gameModel)
            Screen.Result -> ResultScreen(app, gameModel)
            is Screen.Analysis -> AnalysisScreen(app, screen.recordId)
            is Screen.Replay -> ReplayScreen(app, screen.recordId)
            is Screen.Dictionary -> DictionaryScreen(app, screen.word)
            Screen.Memory -> MemoryScreen(app)
            Screen.Training -> TrainingScreen(app)
            Screen.Challenges -> ChallengesScreen(app, gameModel, puzzleModel)
            Screen.Puzzle -> PuzzleScreen(app, puzzleModel)
            Screen.Tournaments -> TournamentsScreen(app)
            is Screen.TournamentDetail -> TournamentDetailScreen(app, gameModel, screen.id)
            Screen.Profiles -> ProfilesScreen(app)
            Screen.Pantheon -> PantheonScreen(app)
            Screen.History -> HistoryScreen(app)
            Screen.Genius -> GeniusScreen(app)
            Screen.Settings -> SettingsScreen(app)
            Screen.Rules -> RulesScreen(app)
            Screen.Licences -> LicencesScreen(app)
            Screen.Looks -> LooksScreen(app)
            Screen.About -> AboutScreen(app)
        }
    }
}
