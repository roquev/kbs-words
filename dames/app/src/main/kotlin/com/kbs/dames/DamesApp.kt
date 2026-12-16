package com.kbs.dames

import android.app.Application
import com.kbs.dames.audio.Sounds
import com.kbs.dames.data.DamesDatabase
import com.kbs.dames.data.Repository
import com.kbs.dames.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DamesApp : Application() {
    /** Portée des écritures qui doivent survivre à l'écran qui les déclenche. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val database by lazy { DamesDatabase.open(this) }
    val repository by lazy { Repository(database) }
    val settings by lazy { SettingsStore(this) }
    val sounds by lazy { Sounds(this) }
}
