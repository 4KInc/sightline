package com.heartlinmachado.sightline.content

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.heartlinmachado.sightline.R

/** The seat-change whoosh and the reveal chime, with a mute setting that is remembered. */
class Sounds(context: Context) {
    private val prefs = context.getSharedPreferences("sightline", Context.MODE_PRIVATE)
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val seatChange = pool.load(context, R.raw.seat_change, 1)
    private val reveal = pool.load(context, R.raw.reveal, 1)

    var on: Boolean = prefs.getBoolean("sound_on", true)
        set(v) { field = v; prefs.edit().putBoolean("sound_on", v).apply() }

    fun seatChange() { if (on) pool.play(seatChange, 0.6f, 0.6f, 1, 0, 1f) }
    fun reveal() { if (on) pool.play(reveal, 0.7f, 0.7f, 1, 0, 1f) }
    fun release() = pool.release()
}
