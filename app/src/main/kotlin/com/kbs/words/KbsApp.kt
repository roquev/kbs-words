package com.kbs.words

import android.app.Application
import com.kbs.words.audio.Sounds
import com.kbs.words.data.Dictionaries
import com.kbs.words.data.KbsDatabase
import com.kbs.words.data.Lexicons
import com.kbs.words.data.Repository
import com.kbs.words.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class KbsApp : Application() {
    /** Portée des écritures qui doivent survivre à l'écran qui les déclenche. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database by lazy { KbsDatabase.open(this) }
    val repository by lazy { Repository(database) }
    val settings by lazy { SettingsStore(this) }
    val lexicons by lazy { Lexicons(this) }
    val dictionaries by lazy { Dictionaries(this) }
    val sounds by lazy { Sounds(this) }
}
