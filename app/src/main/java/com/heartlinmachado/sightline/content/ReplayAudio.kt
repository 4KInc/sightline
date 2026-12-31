package com.heartlinmachado.sightline.content

import android.content.Context
import android.net.Uri
import android.util.Log
import com.heartlinmachado.sightline.R
import com.heartlinmachado.sightline.core.RoadUserKind
import com.heartlinmachado.sightline.core.SoundLevels
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AmbisonicsType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource

private const val TAG = "SightlineAudio"

/**
 * The replay's looping sounds, placed on the car and the two road user figures so they come from
 * where those are in the scene: the cyclist's freewheel, the walker's footsteps and the car's engine.
 * How loud each one is comes from core's replaySoundLevels; this class only adds a gain per sound,
 * because the loops are all normalised to the same peak.
 */
class ReplayAudio(context: Context, scene: JunctionScene) {
    /** One looping sound on one entity, with at most one player at a time. */
    private class Source(val name: String, val entity: Entity, val resource: AudioResource?, val gain: Float) {
        var player: AudioPlayerController? = null
    }

    private val sources: Map<Key, Source>

    private enum class Key { CYCLIST, WALKER, CAR }

    init {
        fun load(name: String, raw: Int): AudioResource? = runCatching {
            AudioResource.load(
                name,
                Uri.parse("android.resource://${context.packageName}/$raw"),
                context,
                AudioResourceConfig(mixerGroupID = "", ambisonicsType = AmbisonicsType.NONE, randomStart = false, loopEnable = true),
            )
        }.onFailure { Log.w(TAG, "could not load $name", it) }.getOrNull()

        sources = mapOf(
            // The figures are the main thing to hear. The engine sits a little under them: an idling
            // car at this speed is quieter than its peak-normalised loop suggests.
            Key.CYCLIST to Source("freewheel", scene.otherFigure(RoadUserKind.CYCLIST), load("freewheel", R.raw.freewheel), 1.0f),
            Key.WALKER to Source("footsteps", scene.otherFigure(RoadUserKind.PEDESTRIAN), load("footsteps", R.raw.footsteps), 1.0f),
            Key.CAR to Source("engine", scene.carEntity, load("engine", R.raw.engine), 0.7f),
        )
        for (s in sources.values) {
            s.entity.components.set(ObjectAudioComponent(distanceAttenuationMode = DistanceAttenuationMode.INVERSE_SQUARED))
        }
    }

    /**
     * Play, re-level or stop each loop. [levels] come from replaySoundLevels; the other road user's
     * level goes to the figure for [kind] only, so the hidden form is always silent. A repeat call
     * re-uses the running player, so loops never stack.
     */
    fun apply(levels: SoundLevels, kind: RoadUserKind) {
        val other = levels.other
        set(Key.CYCLIST, if (kind == RoadUserKind.CYCLIST) other else 0f)
        set(Key.WALKER, if (kind == RoadUserKind.PEDESTRIAN) other else 0f)
        set(Key.CAR, levels.car)
    }

    private fun set(key: Key, level: Float) {
        val s = sources.getValue(key)
        val volume = (level * s.gain).coerceIn(0f, 1f)
        if (volume <= 0f) {
            s.player?.let {
                it.stop(); it.close()
                Log.i(TAG, "stop ${s.name}")
            }
            s.player = null
            return
        }
        val res = s.resource ?: return
        val p = s.player
        // A loop never ends by itself, so a kept player is still playing (isPlaying can lag a fresh start).
        if (p != null) {
            p.setVolume(volume)
            return
        }
        s.player = runCatching { s.entity.playAudio(res) }
            .onFailure { Log.w(TAG, "could not play ${s.name}", it) }.getOrNull()
            ?.also { it.setVolume(volume); Log.i(TAG, "start ${s.name} volume=$volume") }
    }

    /** Stop every loop and free the sounds. */
    fun release() {
        for (s in sources.values) {
            s.player?.let { it.stop(); it.close() }
            s.player = null
            s.entity.stopAllAudio()
            s.resource?.close()
        }
    }
}
