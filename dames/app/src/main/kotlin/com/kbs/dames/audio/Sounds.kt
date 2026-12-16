package com.kbs.dames.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.kbs.dames.R

/** Sons originaux synthétisés par tools/make_assets.py. */
enum class Sound(val resource: Int) {
    SELECT(R.raw.snd_select),
    MOVE(R.raw.snd_move),
    CAPTURE(R.raw.snd_capture),
    PROMOTE(R.raw.snd_promote),
    INVALID(R.raw.snd_invalid),
    WIN(R.raw.snd_win),
    LOSE(R.raw.snd_lose),
    TROPHY(R.raw.snd_trophy),
}

class Sounds(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids = Sound.entries.associateWith { pool.load(context, it.resource, 1) }

    var enabled = true

    fun play(sound: Sound) {
        if (!enabled) return
        val id = ids[sound] ?: return
        pool.play(id, 0.8f, 0.8f, 1, 0, 1f)
    }
}
